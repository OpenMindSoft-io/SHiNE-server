#include <Arduino.h>
#include <Wire.h>
#include <WiFi.h>
#include <Preferences.h>
#include <SD_MMC.h>
#include <WebSocketsClient.h>
#include <ArduinoJson.h>
#include <Arduino_GFX_Library.h>
#include <TouchDrvCSTXXX.hpp>
#include <lvgl.h>
#include <mbedtls/base64.h>
#include <mbedtls/sha256.h>
#include <sdkconfig.h>
#include <esp_flash_encrypt.h>
#include <esp_secure_boot.h>
#include <driver/gpio.h>
#include <time.h>
#include <sys/time.h>
#include <algorithm>
#define XPOWERS_CHIP_AXP2101
#include "XPowersLib.h"
#include "certificate_v1.h"
#include "registrar_ca.h"
#include "base58_key.h"

enum Screen {HOME,MENU,WIFI_OVERVIEW,WIFI_SCAN,EDITOR,KEYS};
enum EditKind {EDIT_WIFI,EDIT_URL,EDIT_NAMESPACE,EDIT_SECRET};
using regv1::Bytes;
static constexpr uint64_t WINDOW_MS=5ULL*60*60*1000;
static constexpr size_t LIMIT=10;
static Preferences prefs;
static WebSocketsClient ws;
static String ssid,wifiPass,endpoint,ns,host,path,lastLogin="-",lastError="";
static uint16_t port=443;
static uint8_t seed[32]={},owner[32]={},secret[64]={};
static bool uiReady=false,keyReady=false,sdReady=false,paused=false,authorized=false,connecting=false,secureStorage=false;
static uint32_t seq=0,pingAt=0,pingSent=0,authAt=0,wifiAt=0,refreshAt=0;
static String pingId,authId,serverReason="Waiting for Wi-Fi";
static uint32_t lastPingAckAt=0,wsAttemptAt=0;
static std::vector<uint64_t> recent;
static uint64_t total=0,lastRecorded=0;
static Arduino_DataBus *bus=new Arduino_ESP32QSPI(12,38,4,5,6,7);
static Arduino_CO5300 *gfx=new Arduino_CO5300(bus,2,0,480,480,0,0,0,0);
static TouchDrvCST92xx touch;
static XPowersPMU power;
static bool powerReady=false;
static lv_disp_draw_buf_t drawBuf;

static String b64(const uint8_t *p,size_t n){size_t len=0;std::vector<uint8_t> b(4*((n+2)/3)+1);if(mbedtls_base64_encode(b.data(),b.size(),&len,p,n))return "";b[len]=0;return String((char*)b.data());}
static bool decode(const String &s,Bytes &b,size_t expected){if(s.length()>4*((expected+2)/3))return false;b.resize(expected);size_t n=0;return !mbedtls_base64_decode(b.data(),b.size(),&n,(const uint8_t*)s.c_str(),s.length())&&n==expected;}
static uint64_t nowMs(){struct timeval tv;gettimeofday(&tv,nullptr);return tv.tv_sec>1700000000LL?uint64_t(tv.tv_sec)*1000+tv.tv_usec/1000:0;}
static bool safeTime(){uint64_t t=nowMs();return t&&t>=lastRecorded;}
static bool validNamespace(const String &s){return regv1::validLogin(std::string("x@")+s.c_str());}
static String filename(const String &login){String f=login;f.toLowerCase();f.replace('@','.');return "/registrations/"+f+".txt";}
static uint64_t readInt(const Bytes &b,size_t off,size_t n){uint64_t v=0;for(size_t i=0;i<n;i++)v=(v<<8)|b[off+i];return v;}
static void keepTime(uint64_t t){recent.push_back(t);std::sort(recent.begin(),recent.end());if(recent.size()>LIMIT)recent.erase(recent.begin());lastRecorded=std::max(lastRecorded,t);}
static size_t used(){uint64_t t=nowMs();size_t n=0;for(auto v:recent)if(v>t||t-v<WINDOW_MS)n++;return n;}
static bool readRecord(const String &path,String &login,uint64_t &when,Bytes &raw){
  File f=SD_MMC.open(path,FILE_READ);if(!f||f.isDirectory()||f.size()<16||f.size()>8192)return false;
  Bytes b(f.size());if(f.read(b.data(),b.size())!=b.size())return false;f.close();
  size_t n=b[2];if(b[0]!=1||b[1]!=0||n==0||n>30||b.size()<15+n)return false;
  login="";for(size_t i=0;i<n;i++)login+=(char)b[3+i];if(!regv1::validLogin(login.c_str())||filename(login)!=path)return false;
  when=readInt(b,3+n,8);size_t len=readInt(b,11+n,4);if(when<1700000000000ULL||len==0||len>4096||b.size()!=15+n+len)return false;
  raw.assign(b.begin()+15+n,b.end());return true;
}
static bool loadHistory(){
  recent.clear();total=0;lastRecorded=prefs.getULong64("lastIssue",0);
  if(!SD_MMC.exists("/registrations")&&!SD_MMC.mkdir("/registrations"))return false;
  File dir=SD_MMC.open("/registrations");if(!dir||!dir.isDirectory())return false;
  for(File f=dir.openNextFile();f;f=dir.openNextFile()){
    String name=f.name();bool isDir=f.isDirectory();f.close();if(isDir)continue;
    if(name.endsWith(".tmp")){lastError="Interrupted SD write; inspect card";return false;}
    if(!name.endsWith(".txt"))continue;
    String p=name.startsWith("/")?name:String("/registrations/")+name;
    String login;uint64_t t;Bytes raw;if(!readRecord(p,login,t,raw))return false;keepTime(t);total++;
  }
  // При запуске проверяем доступность и целостность файлов, но не их количество в NVS.
  if(lastRecorded!=prefs.getULong64("lastIssue",0)&&prefs.putULong64("lastIssue",lastRecorded)!=8)return false;
  return true;
}
static bool storeRecord(const String &login,uint64_t when,const Bytes &raw){
  String target=filename(login),tmp=target+".tmp";if(SD_MMC.exists(target)||SD_MMC.exists(tmp))return false;
  Bytes b={1,0,uint8_t(login.length())};regv1::append(b,regv1::bytes(login.c_str()));regv1::integer(b,when,8,false);regv1::integer(b,raw.size(),4,false);regv1::append(b,raw);
  File f=SD_MMC.open(tmp,FILE_WRITE);if(!f)return false;bool ok=f.write(b.data(),b.size())==b.size();f.flush();f.close();
  if(!ok||!SD_MMC.rename(tmp,target))return false;
  String check;uint64_t t;Bytes data;if(!readRecord(target,check,t,data)||check!=login||t!=when||data!=raw)return false;
  keepTime(when);total++;lastLogin=login;
  return prefs.putULong64("lastIssue",lastRecorded)==8&&
         prefs.putULong64("issued",prefs.getULong64("issued",0)+1)==8;
}
static String nextId(){return "esp-"+String(++seq);}
static void sendJson(JsonDocument &d){String s;serializeJson(d,s);if(!ws.sendTXT(s))ws.disconnect();}
static void request(const char *op,const String &id,JsonDocument &d){d["op"]=op;d["requestId"]=id;sendJson(d);}
static void result(const String &id,int status,const Bytes &raw={}){JsonDocument d;d["status"]=status;d["payload"].to<JsonObject>();if(status==200)d["payload"]["dataItemB64"]=b64(raw.data(),raw.size());request("RegistrarSignResult",id,d);}
static void signRegistration(const String &id,JsonObjectConst p){
  if(!authorized||!keyReady||!sdReady){result(id,503);return;}
  String login=p["login"]|"";if(!regv1::validLogin(login.c_str())){result(id,400);return;}
  if(login.substring(login.indexOf('@')+1)!=ns){result(id,403);return;}
  Bytes root,chain,client,email;
  if(!decode(p["rootPublicKey"]|"",root,32)||!decode(p["blockchainPublicKey"]|"",chain,32)||!decode(p["clientPublicKey"]|"",client,32)||!decode(p["emailSha256"]|"",email,32)){result(id,400);return;}
  if(!loadHistory()){sdReady=false;lastError="SD history unavailable";result(id,500);return;}
  Bytes identity=regv1::identity(login.c_str(),root,chain,client);String file=filename(login);
  if(SD_MMC.exists(file)){
    String old;uint64_t when;Bytes raw;if(!readRecord(file,old,when,raw)){sdReady=false;result(id,500);return;}
    if(old!=login||!regv1::matches(raw,identity,email,owner)){result(id,409);return;}
    result(id,200,raw);return;
  }
  uint64_t issuedAt=nowMs();if(!issuedAt||issuedAt<lastRecorded){result(id,503);return;}if(used()>=LIMIT){result(id,429);return;}
  // Проверка SD перед подписанием: карта не должна быть извлечена или заменена незаметно.
  if(!SD_MMC.exists("/registrations")){sdReady=false;result(id,500);return;}
  Bytes raw=regv1::issue(identity,email,owner,secret);
  if(raw.empty()||!storeRecord(login,issuedAt,raw)){sdReady=false;lastError="SD/NVS commit failed";result(id,500);return;}
  result(id,200,raw);
}
static void event(WStype_t type,uint8_t *payload,size_t len){
  if(type==WStype_DISCONNECTED){authorized=false;pingId="";if(WiFi.status()==WL_CONNECTED&&(serverReason.startsWith("Connecting")||serverReason=="Connected and authorized"))serverReason="WebSocket disconnected; retrying";return;}
  if(type==WStype_ERROR){authorized=false;serverReason="TLS/WebSocket connection error";return;}
  if(type==WStype_CONNECTED){authorized=false;pingId="";authAt=millis();serverReason="Requesting registrar challenge";authId=nextId();JsonDocument d;d["payload"]["namespace"]=ns;request("RegistrarChallenge",authId,d);return;}
  if(type!=WStype_TEXT||len>8192)return;
  JsonDocument d;if(deserializeJson(d,payload,len))return;
  String op=d["op"]|"",id=d["requestId"]|"";int status=d["status"]|0;JsonObjectConst p=d["payload"].as<JsonObjectConst>();
  if(op=="RegistrarChallenge"&&id==authId&&!authorized){
    String nonce=p["nonce"]|"",server=p["serverLogin"]|"";if(status!=200||nonce.length()!=43||server.isEmpty()||server.length()>128||!safeTime()){serverReason=status!=200?"Challenge rejected: "+String(status):"Invalid server challenge";ws.disconnect();return;}
    for(size_t i=0;i<nonce.length();i++){char c=nonce[i];if(!isalnum((unsigned char)c)&&c!='_'&&c!='-'){ws.disconnect();return;}}
    uint64_t t=nowMs();String msg="SHINE_REGISTRAR_CONNECT_V1_1:"+server+":"+ns+":"+String((unsigned long long)t)+":"+nonce;
    Bytes sig=regv1::sign(regv1::bytes(msg.c_str()),secret);if(sig.size()!=64){ws.disconnect();return;}
    JsonDocument out;out["payload"]["version"]="1.1";out["payload"]["namespace"]=ns;out["payload"]["timeMs"]=t;out["payload"]["signatureB64"]=b64(sig.data(),sig.size());authId=nextId();serverReason="Authenticating registrar";request("RegistrarConnect",authId,out);
  }else if(op=="RegistrarConnect"&&id==authId){if(status!=200){serverReason="Registrar auth rejected: "+String(status);lastError=serverReason;ws.disconnect();return;}authorized=true;pingAt=millis();serverReason="Connected and authorized";lastError="";}
  else if(op=="Ping"&&authorized&&id==pingId){if(status==200){pingId="";lastPingAckAt=millis();serverReason="Connected and authorized";}else{serverReason="Ping rejected: "+String(status);ws.disconnect();}}
  else if(op=="RegistrarSignRegistration"&&authorized&&!id.isEmpty())signRegistration(id,p);
}
static bool parseEndpoint(){if(!endpoint.startsWith("wss://"))return false;int slash=endpoint.indexOf('/',6);String authority=slash<0?endpoint.substring(6):endpoint.substring(6,slash);path=slash<0?"/ws":endpoint.substring(slash);if(path!="/ws"||authority.isEmpty())return false;int colon=authority.indexOf(':');host=colon<0?authority:authority.substring(0,colon);long n=colon<0?443:authority.substring(colon+1).toInt();if(n<1||n>65535||host.isEmpty())return false;for(size_t i=0;i<host.length();i++){char c=host[i];if(!isalnum((unsigned char)c)&&c!='.'&&c!='-')return false;}port=n;return true;}
static void stopNetwork(){ws.disconnect();connecting=false;authorized=false;pingId="";serverReason="Reconnecting after settings change";}
static constexpr int MAX_WIFI_PROFILES=8;
static String knownSsids[MAX_WIFI_PROFILES],knownPasswords[MAX_WIFI_PROFILES];
static uint32_t wifiScanAt=0,wifiConnectAt=0;
static bool wifiScanning=false,wifiTrying=false;
static int wifiCandidate=-1,wifiOrder[MAX_WIFI_PROFILES],wifiOrderCount=0,wifiOrderPos=0;
static void saveWifiProfiles(){
  bool ok=true;
  for(int i=0;i<MAX_WIFI_PROFILES;i++){
    String a="net"+String(i),b="pass"+String(i);
    ok=prefs.putString(a.c_str(),knownSsids[i])==knownSsids[i].length()&&ok;
    ok=prefs.putString(b.c_str(),knownPasswords[i])==knownPasswords[i].length()&&ok;
  }
  if(!ok)lastError="Wi-Fi storage failed";
}
static void rememberWifi(const String &name,const String &pass){
  if(name.isEmpty())return;
  int slot=-1;
  for(int i=0;i<MAX_WIFI_PROFILES;i++)if(knownSsids[i]==name){slot=i;break;}
  if(slot<0)for(int i=0;i<MAX_WIFI_PROFILES;i++)if(knownSsids[i].isEmpty()){slot=i;break;}
  if(slot<0){for(int i=0;i<MAX_WIFI_PROFILES-1;i++){knownSsids[i]=knownSsids[i+1];knownPasswords[i]=knownPasswords[i+1];}slot=MAX_WIFI_PROFILES-1;}
  knownSsids[slot]=name;knownPasswords[slot]=pass;saveWifiProfiles();
}
static void beginWifiCandidate(int index){
  wifiCandidate=index;wifiTrying=true;wifiConnectAt=millis();
  WiFi.disconnect(false,false);WiFi.begin(knownSsids[index].c_str(),knownPasswords[index].c_str());
}
static void manageWifi(){
  if(WiFi.status()==WL_CONNECTED){if(wifiTrying&&wifiCandidate>=0){ssid=knownSsids[wifiCandidate];wifiPass=knownPasswords[wifiCandidate];prefs.putString("ssid",ssid);prefs.putString("wifiPass",wifiPass);}wifiTrying=false;wifiScanning=false;return;}
  if(wifiTrying){
    if(millis()-wifiConnectAt<12000)return;
    wifiTrying=false;WiFi.disconnect(false,false);
    if(++wifiOrderPos<wifiOrderCount){beginWifiCandidate(wifiOrder[wifiOrderPos]);return;}
    WiFi.scanDelete();wifiScanAt=millis();return;
  }
  if(wifiScanning){
    int count=WiFi.scanComplete();if(count==WIFI_SCAN_RUNNING)return;
    wifiScanning=false;
    wifiOrderCount=0;wifiOrderPos=0;
    if(count>0){
      for(int pass=0;pass<2;pass++)for(int i=0;i<MAX_WIFI_PROFILES;i++){
        if(knownSsids[i].isEmpty()||(pass==0)!=(knownSsids[i]==ssid))continue;
        for(int j=0;j<count;j++)if(knownSsids[i]==WiFi.SSID(j)){wifiOrder[wifiOrderCount++]=i;break;}
      }
    }
    WiFi.scanDelete();wifiScanAt=millis();
    if(wifiOrderCount)beginWifiCandidate(wifiOrder[0]);return;
  }
  if(wifiScanAt&&millis()-wifiScanAt<15000)return;
  bool any=false;for(int i=0;i<MAX_WIFI_PROFILES;i++)if(!knownSsids[i].isEmpty())any=true;
  if(!any)return;
  WiFi.mode(WIFI_STA);WiFi.scanNetworks(true);wifiScanning=true;wifiScanAt=millis();
}
static void manageNetwork(){
  manageWifi();
  if(WiFi.status()!=WL_CONNECTED){if(connecting){ws.disconnect();connecting=false;}authorized=false;serverReason="Waiting for Wi-Fi";return;}
  if(!keyReady||!validNamespace(ns)||!parseEndpoint()||!safeTime()){if(connecting){ws.disconnect();connecting=false;}authorized=false;serverReason=!keyReady?"Registration key missing":!validNamespace(ns)?"Invalid namespace":!parseEndpoint()?"Invalid server address":"Waiting for network time (NTP)";return;}
  if(!connecting){serverReason="Connecting to "+host+":"+String(port)+" (TLS)";wsAttemptAt=millis();ws.beginSslWithCA(host.c_str(),port,path.c_str(),REGISTRAR_CA);ws.onEvent(event);ws.setReconnectInterval(5000);connecting=true;}
  ws.loop();
  if(!ws.isConnected()&&millis()-wsAttemptAt>15000&&(serverReason.startsWith("Connecting")||serverReason.startsWith("WebSocket disconnected")))serverReason="Cannot reach "+host+" (DNS/TLS/port)";
  if(ws.isConnected()&&!authorized&&millis()-authAt>12000){serverReason="Registrar auth timed out";ws.disconnect();return;}
  if(authorized&&!pingId.isEmpty()&&millis()-pingSent>10000){serverReason="Ping timed out";ws.disconnect();return;}
  if(authorized&&pingId.isEmpty()&&millis()-pingAt>=45000){JsonDocument d;d["payload"]["ts"]=nowMs();pingId=nextId();pingAt=pingSent=millis();request("Ping",pingId,d);}
}
static void flushDisplay(lv_disp_drv_t *d,const lv_area_t *a,lv_color_t *c){
#if LV_COLOR_16_SWAP
  gfx->draw16bitBeRGBBitmap(a->x1,a->y1,(uint16_t*)&c->full,a->x2-a->x1+1,a->y2-a->y1+1);
#else
  gfx->draw16bitRGBBitmap(a->x1,a->y1,(uint16_t*)&c->full,a->x2-a->x1+1,a->y2-a->y1+1);
#endif
  lv_disp_flush_ready(d);
}
static void readTouch(lv_indev_drv_t *,lv_indev_data_t *d){int16_t x=0,y=0;d->state=touch.getPoint(&x,&y,1)>0?LV_INDEV_STATE_PR:LV_INDEV_STATE_REL;d->point.x=x;d->point.y=y;}
static void tick(void *){lv_tick_inc(2);}
static void home();
static void settings();
static lv_obj_t *button(lv_obj_t *parent,const char *label,lv_event_cb_t cb){lv_obj_t *b=lv_btn_create(parent);lv_obj_t *l=lv_label_create(b);lv_label_set_text(l,label);lv_obj_center(l);lv_obj_add_event_cb(b,cb,LV_EVENT_CLICKED,nullptr);return b;}
static Screen screen=HOME;
static EditKind editKind=EDIT_URL;
static int menuIndex=0,scanCount=0,keyboardPage=0;
static String scanNames[20],selectedWifi,editValue,uiMessage;
static bool keyboardSymbols=false,keyboardShift=false;
static lv_obj_t *editorInput=nullptr,*keyboard=nullptr,*statusLabel=nullptr,*editorHint=nullptr;
static void drawScreen();
static void baseScreen(Screen next){screen=next;lv_obj_clean(lv_scr_act());statusLabel=nullptr;editorInput=nullptr;keyboard=nullptr;editorHint=nullptr;lv_obj_set_style_bg_color(lv_scr_act(),lv_color_hex(0x101820),0);lv_obj_set_style_text_color(lv_scr_act(),lv_color_hex(0xe4f0ef),0);}
static void title(const char *s){auto l=lv_label_create(lv_scr_act());lv_label_set_text(l,s);lv_obj_align(l,LV_ALIGN_TOP_MID,0,14);}
static void message(const String &s,int y){auto l=lv_label_create(lv_scr_act());lv_obj_set_width(l,440);lv_label_set_long_mode(l,LV_LABEL_LONG_WRAP);lv_label_set_text(l,s.c_str());lv_obj_set_pos(l,20,y);}
static void updateHome();
static void sendPingNow(){
  if(!authorized||!ws.isConnected()){serverReason="Ping unavailable: server offline";updateHome();return;}
  if(!pingId.isEmpty()){serverReason="Ping already pending";updateHome();return;}
  JsonDocument d;d["payload"]["ts"]=nowMs();pingId=nextId();pingAt=pingSent=millis();serverReason="Ping sent; awaiting reply";request("Ping",pingId,d);updateHome();
}
static void updateHome(){
  if(!statusLabel)return;
  bool wifiOnline=WiFi.status()==WL_CONNECTED,serverOnline=authorized&&ws.isConnected();
  String s="Wi-Fi: "+String(wifiOnline?"#28B463 ONLINE#":"#E74C3C OFFLINE#");
  if(wifiOnline)s+=" ("+WiFi.SSID()+")";
  s+="\nServer: "+String(serverOnline?"#28B463 ONLINE#":"#E74C3C OFFLINE#");
  s+="\n"+serverReason;
  s+="\nLast ping: "+String(lastPingAckAt?String((millis()-lastPingAckAt)/1000)+"s ago":"never");
  s+="\nSD card: "+String(sdReady?"OK":"ERROR")+"\nNamespace: @"+ns;
  s+="\nKey: "+String(keyReady?"SET":"NOT SET")+"\nIssued: "+String((unsigned long long)total);
  s+="\nLast 5 hours: "+String(used())+"/10\nLast: "+lastLogin;
  s+="\n"+String(serverOnline&&sdReady&&safeTime()?"READY":"NOT READY");
  if(!lastError.isEmpty())s+="\n"+lastError;
  if(powerReady&&power.isBatteryConnect())s+="\nBattery: "+String(power.getBatteryPercent())+"%";
  lv_label_set_text(statusLabel,s.c_str());
}
static void home(){
  baseScreen(HOME);title("SHiNE REGISTRAR 1.1");statusLabel=lv_label_create(lv_scr_act());
  lv_obj_set_width(statusLabel,440);lv_label_set_long_mode(statusLabel,LV_LABEL_LONG_WRAP);lv_obj_set_pos(statusLabel,20,60);
  lv_label_set_recolor(statusLabel,true);lv_obj_set_style_text_font(statusLabel,&lv_font_montserrat_16,0);
  lv_obj_set_style_text_line_space(statusLabel,3,0);
  auto b=button(lv_scr_act(),"SETTINGS",[](lv_event_t*){settings();});lv_obj_set_size(b,190,54);lv_obj_align(b,LV_ALIGN_BOTTOM_LEFT,20,-20);
  b=button(lv_scr_act(),"PING",[](lv_event_t*){sendPingNow();});lv_obj_set_size(b,190,54);lv_obj_align(b,LV_ALIGN_BOTTOM_RIGHT,-20,-20);updateHome();
}
static void menuItem(lv_obj_t *parent,const char *label,int y,lv_event_cb_t cb){auto b=button(parent,label,cb);lv_obj_set_size(b,436,96);lv_obj_set_pos(b,22,y);lv_obj_set_style_bg_color(b,lv_color_hex(0x355C7D),0);}
static void openEditor(EditKind kind,const String &value){editKind=kind;editValue=value;uiMessage="";keyboardSymbols=false;keyboardShift=false;keyboardPage=0;drawScreen();}
static void settings(){screen=MENU;menuIndex=0;drawScreen();}
static void wifiOverview(){screen=WIFI_OVERVIEW;drawScreen();}
static void wifiScan(){
  uiMessage="Scanning networks...";scanCount=0;
  wifiScanning=false;wifiTrying=false;WiFi.scanDelete();WiFi.mode(WIFI_STA);int count=WiFi.scanNetworks();
  for(int i=0;i<count&&scanCount<20;i++){String name=WiFi.SSID(i);if(name.isEmpty())continue;bool duplicate=false;for(int j=0;j<scanCount;j++)if(scanNames[j]==name)duplicate=true;if(!duplicate)scanNames[scanCount++]=name;}
  WiFi.scanDelete();uiMessage=scanCount?String("Found ")+scanCount+" networks":"No networks found";drawScreen();
}
static void editorError(const String &error){uiMessage=error;if(editorHint)lv_label_set_text(editorHint,uiMessage.c_str());}
static void saveEditor(){
  String value=lv_textarea_get_text(editorInput);
  if(editKind==EDIT_WIFI){
    if(selectedWifi.isEmpty()){editorError("Select a network first");return;}
    wifiScanning=false;wifiTrying=false;WiFi.scanDelete();WiFi.disconnect(false,false);WiFi.begin(selectedWifi.c_str(),value.c_str());
    uint32_t started=millis();while(WiFi.status()!=WL_CONNECTED&&millis()-started<12000)delay(100);
    if(WiFi.status()!=WL_CONNECTED){WiFi.disconnect(false,false);editorError("Connection failed; check password");return;}
    ssid=selectedWifi;wifiPass=value;rememberWifi(ssid,wifiPass);bool saved=prefs.putString("ssid",ssid)==ssid.length()&&prefs.putString("wifiPass",wifiPass)==wifiPass.length();bool profileSaved=false;for(int i=0;i<MAX_WIFI_PROFILES;i++)if(knownSsids[i]==ssid){String a="net"+String(i),b="pass"+String(i);profileSaved=prefs.getString(a.c_str(),"")==ssid&&prefs.getString(b.c_str(),"")==wifiPass;}if(!saved||!profileSaved||prefs.getString("ssid","")!=ssid||prefs.getString("wifiPass","")!=wifiPass){editorError("Wi-Fi connected but storage failed");return;}wifiTrying=false;wifiScanning=false;wifiScanAt=0;uiMessage="Connected: "+WiFi.localIP().toString();wifiOverview();return;
  }
  if(editKind==EDIT_URL){value.trim();String normalized=value.startsWith("wss://")?value:String("wss://")+value+"/ws";String previous=endpoint;endpoint=normalized;bool valid=parseEndpoint();endpoint=previous;parseEndpoint();if(!valid){editorError("Enter host, e.g. t2.shineup.me");return;}if(prefs.putString("endpoint",normalized)!=normalized.length()){editorError("Server storage failed");return;}endpoint=normalized;stopNetwork();uiMessage="Server address saved";settings();return;}
  if(editKind==EDIT_NAMESPACE){if(!validNamespace(value)){editorError("Invalid namespace");return;}if(prefs.putString("namespace",value)!=value.length()){editorError("Namespace storage failed");return;}ns=value;stopNetwork();uiMessage="Namespace saved";settings();return;}
  uint8_t newSeed[32]={},newOwner[32]={},newSecret[64]={};
  if(!regkey::decode32(value.c_str(),newSeed)){editorError("Enter a 32-byte Base58 seed");return;}
  if(crypto_sign_seed_keypair(newOwner,newSecret,newSeed)!=0){
    sodium_memzero(newSeed,32);editorError("Key generation failed");return;
  }
  if(prefs.putBytes("seed",newSeed,32)!=32||prefs.getBytesLength("seed")!=32){
    sodium_memzero(newSeed,32);sodium_memzero(newSecret,64);editorError("Key storage failed");return;
  }
  stopNetwork();memcpy(seed,newSeed,32);memcpy(secret,newSecret,64);memcpy(owner,newOwner,32);
  sodium_memzero(newSeed,32);sodium_memzero(newSecret,64);prefs.remove("secretKey");prefs.remove("keyPassword");keyReady=true;
  uiMessage="Registration key saved";settings();
}
static void keyCb(lv_event_t *e){const char *token=(const char*)lv_event_get_user_data(e);if(!token||!editorInput)return;String key=token;if(key=="<SAVE>"){saveEditor();return;}if(key=="<CANCEL>"){if(editKind==EDIT_WIFI)wifiOverview();else settings();return;}if(key=="<DEL>"){lv_textarea_del_char(editorInput);return;}if(key=="<CLR>"){lv_textarea_set_text(editorInput,"");return;}if(key=="<MODE>"){editValue=lv_textarea_get_text(editorInput);keyboardSymbols=!keyboardSymbols;keyboardPage=0;drawScreen();return;}if(key=="<SHIFT>"){editValue=lv_textarea_get_text(editorInput);keyboardShift=!keyboardShift;drawScreen();return;}if(key=="<PAGE>"){editValue=lv_textarea_get_text(editorInput);keyboardPage=1-keyboardPage;drawScreen();return;}if(key=="<SPACE>")key=" ";if(keyboardShift&&!keyboardSymbols)key.toUpperCase();lv_textarea_set_cursor_pos(editorInput,LV_TEXTAREA_CURSOR_LAST);lv_textarea_add_text(editorInput,key.c_str());}
static void keyButton(const char *label,const char *token,int x,int y,int w,int h){auto b=lv_btn_create(lv_scr_act());lv_obj_set_pos(b,x,y);lv_obj_set_size(b,w,h);lv_obj_set_style_bg_color(b,lv_color_hex(0x2A6F97),0);auto l=lv_label_create(b);lv_label_set_text(l,label);lv_obj_center(l);lv_obj_add_event_cb(b,keyCb,LV_EVENT_CLICKED,(void*)token);}
static void keyRow(const char *const *tokens,int count,int y){for(int i=0;i<count;i++){String label=tokens[i];if(label=="<SPACE>")label="SPACE";if(keyboardShift&&!keyboardSymbols)label.toUpperCase();keyButton(label.c_str(),tokens[i],20+i*92,y,84,62);}}
static void drawKeyboard(){
  static const char *a0[]={"q","w","e","r","t"},*a1[]={"a","s","d","f","g"},*a2[]={"z","x","c","v","b"};
  static const char *b0[]={"y","u","i","o","p"},*b1[]={"h","j","k","l"},*b2[]={"n","m",".","-"};
  static const char *s0[]={"1","2","3","4","5"},*s1[]={"://","/",":","_","@"},*s2[]={".com",".net",".org",".me",".io"};
  static const char *t0[]={"6","7","8","9","0"},*t1[]={"?","!","=","+","-"},*t2[]={"<SPACE>","#","~",":","/"};
  if(!keyboardSymbols){if(!keyboardPage){keyRow(a0,5,120);keyRow(a1,5,188);keyRow(a2,5,256);}else{keyRow(b0,5,120);keyRow(b1,4,188);keyRow(b2,4,256);}}
  else{if(!keyboardPage){keyRow(s0,5,120);keyRow(s1,5,188);keyRow(s2,5,256);}else{keyRow(t0,5,120);keyRow(t1,5,188);keyRow(t2,5,256);}}
  keyButton(keyboardSymbols?"ABC":"123","<MODE>",20,328,84,62);keyButton(keyboardShift?"SHIFT*":"SHIFT","<SHIFT>",112,328,84,62);keyButton("DEL","<DEL>",204,328,76,62);keyButton("SAVE","<SAVE>",288,328,76,62);keyButton("CANCEL","<CANCEL>",372,328,88,62);
  keyButton("OTHER KEYS", "<PAGE>",20,400,150,55);
  editorHint=lv_label_create(lv_scr_act());lv_obj_set_width(editorHint,280);lv_obj_set_pos(editorHint,185,405);lv_label_set_text(editorHint,uiMessage.isEmpty()?"Page 1 / 2":uiMessage.c_str());
}
static void menuSelectCb(lv_event_t *e){
  int item=(int)(intptr_t)lv_event_get_user_data(e);
  if(item==0){screen=WIFI_OVERVIEW;drawScreen();}
  else if(item==1){String display=endpoint;if(display.startsWith("wss://"))display.remove(0,6);if(display.endsWith("/ws"))display.remove(display.length()-3);screen=EDITOR;openEditor(EDIT_URL,display);}
  else if(item==2){screen=EDITOR;openEditor(EDIT_NAMESPACE,ns);}
  else if(item==3){screen=EDITOR;openEditor(EDIT_SECRET,keyReady?String(regkey::encode(seed,32).c_str()):String(""));}
  else {screen=KEYS;drawScreen();}
}
static void wifiSelectCb(lv_event_t *e){
  int i=(int)(intptr_t)lv_event_get_user_data(e);
  if(i<0||i>=scanCount)return;
  selectedWifi=scanNames[i];String saved;
  for(int j=0;j<MAX_WIFI_PROFILES;j++)if(knownSsids[j]==selectedWifi)saved=knownPasswords[j];
  screen=EDITOR;openEditor(EDIT_WIFI,saved);
}
static void drawScreen(){
  if(screen==HOME){home();return;}
  if(screen==MENU){
    baseScreen(MENU);title("SETTINGS");message(uiMessage.isEmpty()?"Select an item":uiMessage,55);
    const char *labels[]={"WI-FI","SERVER URL","NAMESPACE","SECRET KEY BASE58","VIEW KEYS"};
    for(int i=0;i<2;i++){
      int index=menuIndex+i;auto b=lv_btn_create(lv_scr_act());lv_obj_set_size(b,300,104);lv_obj_set_pos(b,20,115+i*122);lv_obj_set_style_bg_color(b,lv_color_hex(0x355C7D),0);
      auto l=lv_label_create(b);lv_label_set_text(l,labels[index]);lv_obj_center(l);lv_obj_add_event_cb(b,menuSelectCb,LV_EVENT_CLICKED,(void*)(intptr_t)index);
    }
    auto up=button(lv_scr_act(),"UP",[](lv_event_t*){if(menuIndex>0){menuIndex--;drawScreen();}});lv_obj_set_size(up,115,96);lv_obj_set_pos(up,345,120);
    auto down=button(lv_scr_act(),"DOWN",[](lv_event_t*){if(menuIndex<3){menuIndex++;drawScreen();}});lv_obj_set_size(down,115,96);lv_obj_set_pos(down,345,246);
    message(String("Items ")+String(menuIndex+1)+"-"+String(menuIndex+2)+" of 5",365);
    auto back=button(lv_scr_act(),"BACK",[](lv_event_t*){home();});lv_obj_set_size(back,200,60);lv_obj_align(back,LV_ALIGN_BOTTOM_MID,0,-8);return;
  }
  if(screen==WIFI_OVERVIEW){
    baseScreen(WIFI_OVERVIEW);title("WI-FI");message(WiFi.status()==WL_CONNECTED?String("ONLINE: ")+WiFi.SSID():"OFFLINE",65);
    int saved=0;for(int i=0;i<MAX_WIFI_PROFILES;i++)if(!knownSsids[i].isEmpty())saved++;
    message("Saved networks: "+String(saved),100);message(uiMessage,135);
    auto b=button(lv_scr_act(),"SELECT NETWORK",[](lv_event_t*){screen=WIFI_SCAN;wifiScan();});lv_obj_set_size(b,436,68);lv_obj_set_pos(b,22,195);
    b=button(lv_scr_act(),"BACK",[](lv_event_t*){settings();});lv_obj_set_size(b,200,65);lv_obj_align(b,LV_ALIGN_BOTTOM_MID,0,-25);return;
  }
  if(screen==WIFI_SCAN){
    baseScreen(WIFI_SCAN);title("SELECT NETWORK");message(uiMessage,55);
    auto list=lv_obj_create(lv_scr_act());lv_obj_set_pos(list,15,90);lv_obj_set_size(list,450,280);lv_obj_set_flex_flow(list,LV_FLEX_FLOW_COLUMN);
    for(int i=0;i<scanCount;i++){
      auto b=lv_btn_create(list);lv_obj_set_width(b,LV_PCT(100));auto l=lv_label_create(b);lv_label_set_text(l,scanNames[i].c_str());lv_obj_center(l);
      lv_obj_add_event_cb(b,wifiSelectCb,LV_EVENT_CLICKED,(void*)(intptr_t)i);
    }
    auto b=button(lv_scr_act(),"SCAN AGAIN",[](lv_event_t*){wifiScan();});lv_obj_set_size(b,210,65);lv_obj_set_pos(b,20,390);
    b=button(lv_scr_act(),"BACK",[](lv_event_t*){wifiOverview();});lv_obj_set_size(b,210,65);lv_obj_set_pos(b,250,390);return;
  }
  if(screen==EDITOR){
    baseScreen(EDITOR);title(editKind==EDIT_WIFI?"ENTER WI-FI PASSWORD":editKind==EDIT_URL?"SERVER URL":editKind==EDIT_NAMESPACE?"NAMESPACE":"SECRET KEY BASE58");
    editorInput=lv_textarea_create(lv_scr_act());lv_obj_set_size(editorInput,436,58);lv_obj_set_pos(editorInput,22,48);lv_textarea_set_one_line(editorInput,true);
    lv_textarea_set_max_length(editorInput,editKind==EDIT_URL?250:128);lv_textarea_set_password_mode(editorInput,false);
    lv_textarea_set_text(editorInput,editValue.c_str());lv_textarea_set_cursor_pos(editorInput,LV_TEXTAREA_CURSOR_LAST);drawKeyboard();return;
  }
  if(screen==KEYS){
    baseScreen(KEYS);title("REGISTRATION KEYS");auto panel=lv_obj_create(lv_scr_act());lv_obj_set_pos(panel,12,55);lv_obj_set_size(panel,456,340);
    String pub=keyReady?String(regkey::encode(owner,32).c_str()):"Not set",priv=keyReady?String(regkey::encode(seed,32).c_str()):"Not set";
    auto l=lv_label_create(panel);lv_obj_set_width(l,LV_PCT(100));lv_label_set_long_mode(l,LV_LABEL_LONG_WRAP);
    lv_label_set_text(l,(String("Public key (Base58):\n")+pub+"\n\nSecret seed (Base58, 32 bytes):\n"+priv).c_str());
    auto b=button(lv_scr_act(),"BACK",[](lv_event_t*){settings();});lv_obj_set_size(b,200,65);lv_obj_align(b,LV_ALIGN_BOTTOM_MID,0,-12);return;
  }
}
void setup(){Serial.begin(115200);sodium_init();Wire.begin(15,14);powerReady=power.begin(Wire,AXP2101_SLAVE_ADDRESS,15,14);if(powerReady){power.disableIRQ(XPOWERS_AXP2101_ALL_IRQ);power.setChargeTargetVoltage(3);power.enableBattDetection();power.enableBattVoltageMeasure();}
  gfx->begin();bus->writeC8D8(0x36,0xA0);gfx->setBrightness(180);gfx->fillScreen(0);touch.setPins(11,-1);touch.begin(Wire,CST92XX_SLAVE_ADDRESS,15,14);touch.setMaxCoordinates(480,480);touch.setSwapXY(true);touch.setMirrorXY(true,false);
  lv_init();const uint32_t count=480*40;auto a=(lv_color_t*)heap_caps_malloc(count*sizeof(lv_color_t),MALLOC_CAP_DMA);auto b=(lv_color_t*)heap_caps_malloc(count*sizeof(lv_color_t),MALLOC_CAP_DMA);if(!a||!b)return;lv_disp_draw_buf_init(&drawBuf,a,b,count);static lv_disp_drv_t disp;lv_disp_drv_init(&disp);disp.hor_res=480;disp.ver_res=480;disp.flush_cb=flushDisplay;disp.draw_buf=&drawBuf;lv_disp_drv_register(&disp);static lv_indev_drv_t input;lv_indev_drv_init(&input);input.type=LV_INDEV_TYPE_POINTER;input.read_cb=readTouch;lv_indev_drv_register(&input);const esp_timer_create_args_t args={.callback=tick,.name="registrar_tick"};esp_timer_handle_t timer;esp_timer_create(&args,&timer);esp_timer_start_periodic(timer,2000);
  #if defined(CONFIG_NVS_ENCRYPTION) && CONFIG_NVS_ENCRYPTION
  secureStorage=esp_flash_encryption_enabled()&&esp_secure_boot_enabled();
#else
  secureStorage=false;
#endif
  if(!prefs.begin("shine-reg-v1",false)){home();lastError="NVS unavailable";uiReady=true;return;}ssid=prefs.getString("ssid","");wifiPass=prefs.getString("wifiPass","");endpoint=prefs.getString("endpoint","");ns=prefs.getString("namespace","free");paused=false;prefs.remove("paused");for(int i=0;i<MAX_WIFI_PROFILES;i++){String a="net"+String(i),b="pass"+String(i);knownSsids[i]=prefs.getString(a.c_str(),"");knownPasswords[i]=prefs.getString(b.c_str(),"");}if(!ssid.isEmpty()){bool found=false;for(int i=0;i<MAX_WIFI_PROFILES;i++)if(knownSsids[i]==ssid)found=true;if(!found){knownSsids[0]=ssid;knownPasswords[0]=wifiPass;}}
  if(prefs.getBytesLength("seed")==32&&prefs.getBytes("seed",seed,32)==32){
    keyReady=crypto_sign_seed_keypair(owner,secret,seed)==0;
  }else if(prefs.getBytesLength("secretKey")==64&&prefs.getBytes("secretKey",secret,64)==64){
    uint8_t checkSecret[64];memcpy(seed,secret,32);
    keyReady=crypto_sign_seed_keypair(owner,checkSecret,seed)==0&&sodium_memcmp(secret,checkSecret,64)==0;
    sodium_memzero(checkSecret,64);
  }
  gpio_reset_pin(GPIO_NUM_2);pinMode(1,INPUT_PULLUP);pinMode(3,INPUT_PULLUP);SD_MMC.setPins(2,1,3);sdReady=SD_MMC.begin("/sdcard",true)&&loadHistory();if(!sdReady&&lastError.isEmpty())lastError="SD history unavailable";
  WiFi.mode(WIFI_STA);WiFi.setAutoReconnect(true);configTime(0,0,"pool.ntp.org","time.cloudflare.com");home();uiReady=true;}
void loop(){if(!uiReady){delay(1000);return;}lv_timer_handler();manageNetwork();if(millis()-refreshAt>1000){refreshAt=millis();updateHome();}delay(5);}
