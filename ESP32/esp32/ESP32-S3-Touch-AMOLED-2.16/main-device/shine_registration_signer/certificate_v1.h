#pragma once
#include <vector>
#include <string>
#include <cstring>
#include <stdint.h>
#include <sodium.h>
#include <mbedtls/sha512.h>

// Точное соответствие FreeRegistrationCertificateV1.java / Ans104DataItem.java.
namespace regv1 {
using Bytes=std::vector<uint8_t>;
inline Bytes bytes(const std::string &s){return Bytes(s.begin(),s.end());}
inline void append(Bytes &a,const Bytes &b){a.insert(a.end(),b.begin(),b.end());}
inline void append(Bytes &a,const uint8_t *p,size_t n){a.insert(a.end(),p,p+n);}
inline void integer(Bytes &a,uint64_t n,unsigned count,bool little){for(unsigned i=0;i<count;i++)a.push_back(uint8_t(n>>(8*(little?i:count-1-i))));}
inline Bytes sha384(const Bytes &a){uint8_t digest[64]={};mbedtls_sha512(a.data(),a.size(),digest,1);return Bytes(digest,digest+48);}
inline Bytes combineHash(const Bytes &a,const Bytes &b){Bytes t=a;append(t,b);return sha384(t);}
inline Bytes blob(const Bytes &a){return combineHash(sha384(bytes("blob"+std::to_string(a.size()))),sha384(a));}
inline void avro(Bytes &a,uint64_t n){n*=2;while(n>127){a.push_back((n&127)|128);n>>=7;}a.push_back(n);}
inline void avroString(Bytes &a,const std::string &s){avro(a,s.size());append(a,bytes(s));}
inline bool validLogin(const std::string &login){auto at=login.find('@');if(login.size()>30||at==0||at==std::string::npos||at+1==login.size())return false;for(size_t i=0;i<login.size();i++){if(i==at)continue;char c=login[i];if(!((c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='_'||(i<at&&c>='A'&&c<='Z')))return false;}return true;}
// Логин берётся из подписываемой бинарной идентичности, а не из отдельного параметра.
inline std::string loginFromIdentity(const Bytes &fields){
    if(fields.size()<3||fields[0]!=1||fields[1]!=0||fields.size()!=size_t(3+fields[2]+96))return {};
    std::string login(fields.begin()+3,fields.begin()+3+fields[2]);
    return validLogin(login)?login:std::string{};
}
inline Bytes tags(const std::string &login){
    if(!validLogin(login))return {};
    std::string normalized=login;for(char &c:normalized)if(c>='A'&&c<='Z')c=char(c-'A'+'a');
    Bytes a;avro(a,3);avroString(a,"App");avroString(a,"SHiNE");avroString(a,"t");avroString(a,"reg");avroString(a,"Login");avroString(a,normalized);avro(a,0);return a;
}
inline Bytes outerMessage(const Bytes &owner,const Bytes &data,const Bytes &t){Bytes a=sha384(bytes("list8"));for(const auto &v:std::vector<Bytes>{bytes("dataitem"),bytes("1"),bytes("2"),owner,{}, {},t,data})a=combineHash(a,blob(v));return a;}
inline Bytes identity(const std::string &login,const Bytes &root,const Bytes &chain,const Bytes &client){if(!validLogin(login)||root.size()!=32||chain.size()!=32||client.size()!=32)return {};Bytes a={1,0,uint8_t(login.size())};append(a,bytes(login));append(a,root);append(a,chain);append(a,client);return a;}
inline Bytes innerMessage(const Bytes &fields){Bytes a=bytes("SHiNE_FREE_REG_V1");a.push_back(0);append(a,fields);return a;}
inline Bytes sign(const Bytes &msg,const uint8_t secret[64]){Bytes sig(64);if(crypto_sign_detached(sig.data(),nullptr,msg.data(),msg.size(),secret)!=0)return {};return sig;}
inline Bytes issue(const Bytes &fields,const Bytes &emailHash,const uint8_t owner[32],const uint8_t secret[64]){Bytes t=tags(loginFromIdentity(fields));if(t.empty()||emailHash.size()!=32)return {};Bytes inner=sign(innerMessage(fields),secret);if(inner.size()!=64)return {};Bytes data=fields;append(data,inner);append(data,emailHash);Bytes pub(owner,owner+32),outer=sign(outerMessage(pub,data,t),secret);if(outer.size()!=64)return {};Bytes result={2,0};append(result,outer);append(result,pub);result.push_back(0);result.push_back(0);integer(result,3,8,true);integer(result,t.size(),8,true);append(result,t);append(result,data);return result;}
inline bool matches(const Bytes &raw,const Bytes &fields,const Bytes &emailHash,const uint8_t owner[32]){Bytes t=tags(loginFromIdentity(fields));size_t off=116+t.size();if(t.empty()||emailHash.size()!=32||raw.size()!=off+fields.size()+96||raw[0]!=2||raw[1]!=0||memcmp(raw.data()+66,owner,32))return false;Bytes head={0,0};integer(head,3,8,true);integer(head,t.size(),8,true);append(head,t);if(memcmp(raw.data()+98,head.data(),head.size())||memcmp(raw.data()+off,fields.data(),fields.size())||memcmp(raw.data()+off+fields.size()+64,emailHash.data(),32))return false;Bytes inner=innerMessage(fields),data(raw.begin()+off,raw.end()),pub(owner,owner+32),outer=outerMessage(pub,data,t);return crypto_sign_verify_detached(raw.data()+off+fields.size(),inner.data(),inner.size(),owner)==0&&crypto_sign_verify_detached(raw.data()+2,outer.data(),outer.size(),owner)==0;}
}
