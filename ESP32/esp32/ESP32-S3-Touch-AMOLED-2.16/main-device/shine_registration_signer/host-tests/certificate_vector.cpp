#include "certificate_v1.h"
#include <cassert>
#include <cstdio>

int main(){
    using namespace regv1;
    assert(sodium_init()>=0);
    uint8_t seed[32],pub[32],secret[64];Bytes r(32),b(32),c(32),e(32);
    for(int i=0;i<32;i++){seed[i]=i;r[i]=i+32;b[i]=i+64;c[i]=i+96;e[i]=i+128;}
    assert(crypto_sign_seed_keypair(pub,secret,seed)==0);
    auto fields=identity("Example@free",r,b,c);
    auto raw=issue(fields,e,pub,secret);
    assert(matches(raw,fields,e,pub));
    assert(tags("Example@free")==tags("example@free"));
    assert(tags("Example@free")!=tags("Other@free"));
    assert(loginFromIdentity(fields)=="Example@free");
    auto other=identity("Other@free",r,b,c),otherRaw=issue(other,e,pub,secret);
    assert(matches(otherRaw,other,e,pub));
    assert(!matches(otherRaw,fields,e,pub));
    auto bad=raw;bad[2]^=1;assert(!matches(bad,fields,e,pub));
    bad=raw;bad.back()^=1;assert(!matches(bad,fields,e,pub));
    bad=raw;bad[116+tags("Example@free").size()-2]^=1;assert(!matches(bad,fields,e,pub));
    // Старый тег Protocol: обе подписи правильные, формат больше не допускается.
    Bytes oldTags;avro(oldTags,3);avroString(oldTags,"App");avroString(oldTags,"SHiNE");avroString(oldTags,"t");avroString(oldTags,"reg");avroString(oldTags,"Protocol");avroString(oldTags,"SHiNE-Free-Registration-V1");avro(oldTags,0);
    Bytes data=fields;append(data,sign(innerMessage(fields),secret));append(data,e);
    Bytes owner(pub,pub+32),oldRaw={2,0};append(oldRaw,sign(outerMessage(owner,data,oldTags),secret));append(oldRaw,owner);oldRaw.push_back(0);oldRaw.push_back(0);integer(oldRaw,3,8,true);integer(oldRaw,oldTags.size(),8,true);append(oldRaw,oldTags);append(oldRaw,data);
    assert(!matches(oldRaw,fields,e,pub));
    assert(!validLogin("../evil@free"));assert(!validLogin("Example@Free"));
    for(auto v:raw)printf("%02x",v);
    puts("");
}
