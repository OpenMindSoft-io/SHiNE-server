package server.archive;

import server.archive.registration.*;
import blockchain.Ans104DataItem;
import blockchain.ShineProtocolTags;
import utils.crypto.Ed25519Util;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Standalone test (no legacy signed fixture): certificate issue/verify for CURRENT App tag. */
public final class FreeRegistrationCertificateV1Check {
    static final HexFormat HEX = HexFormat.of();
    private static void rejectSignedTags(RegistrarSigner signer, Ans104DataItem item, List<Ans104DataItem.Tag> tags) {
        byte[] owner = signer.publicKey32();
        byte[] raw = Ans104DataItem.serializeEd25519(signer.sign(Ans104DataItem.buildSigningMessage(owner, tags, item.data())), owner, tags, item.data());
        if (!new Ans104DataItem(raw).verifySignature()) throw new AssertionError("Negative vector signature invalid");
        try { FreeRegistrationCertificateV1.verify(raw, owner); throw new AssertionError("Accepted invalid tags: " + tags); }
        catch (IllegalArgumentException expected) {}
    }
    private static void acceptSignedTags(RegistrarSigner signer, Ans104DataItem item, List<Ans104DataItem.Tag> tags) {
        byte[] owner = signer.publicKey32();
        byte[] raw = Ans104DataItem.serializeEd25519(signer.sign(Ans104DataItem.buildSigningMessage(owner, tags, item.data())), owner, tags, item.data());
        if (!FreeRegistrationCertificateV1.verify(raw, owner).login().equals("SuperMan@free"))
            throw new AssertionError("Rejected valid registration tags: " + tags);
    }
    public static byte[] firmwareVector() {
        byte[] seed=new byte[32],root=new byte[32],chain=new byte[32],client=new byte[32],email=new byte[32];
        for(int i=0;i<32;i++){seed[i]=(byte)i;root[i]=(byte)(i+32);chain[i]=(byte)(i+64);client[i]=(byte)(i+96);email[i]=(byte)(i+128);}
        try(var signer=new LocalRegistrarSigner(seed)) {
            return FreeRegistrationCertificateV1.issueWithEmailHash("Example@free",root,chain,client,email,signer);
        }
    }
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--firmware-vector")) { System.out.println(HEX.formatHex(firmwareVector())); return; }
        byte[] seed = Ed25519Util.generatePrivateKeyFromString("TEST-only-reg-v1-check");
        byte[] root = HEX.parseHex("03a107bff3ce10be1d70dd18e74bc09967e4d6309ba50d5f1ddc8664125531b8");
        byte[] chain = HEX.parseHex("29acbae141bccaf0b22e1a94d34d0bc7361e526d0bfe12c89794bc9322966dd7");
        byte[] client = HEX.parseHex("2543b92ff1095511476adc8369db6ddc933665a11978dda1404ee1066ca9559d");
        try (var signer = new LocalRegistrarSigner(seed)) {
            byte[] cert = FreeRegistrationCertificateV1.issue("SuperMan@free", root, chain, client,
                    " Alice.Example+Tag@Example.COM ", signer);
            var item = new Ans104DataItem(cert);
            if (!item.hasTag(ShineProtocolTags.APP_TAG_NAME, ShineProtocolTags.CORE_NAMESPACE))
                throw new AssertionError("Current App tag missing");
            var result = FreeRegistrationCertificateV1.verify(cert, signer.publicKey32());
            var tags = List.of(new Ans104DataItem.Tag("App", ShineProtocolTags.CORE_NAMESPACE),
                    new Ans104DataItem.Tag("t", "reg"), new Ans104DataItem.Tag("Login", "superman@free"));
            if (!item.tags().equals(tags)) throw new AssertionError("Expected normalized Login tag");
            for (String badLogin : List.of("SuperMan@free", "other@free", "superman@other"))
                rejectSignedTags(signer, item, List.of(tags.get(0), tags.get(1), new Ans104DataItem.Tag("Login", badLogin)));
            var oldTags = List.of(tags.get(0), tags.get(1), new Ans104DataItem.Tag("Protocol", "SHiNE-Free-Registration-V1"));
            acceptSignedTags(signer, item, oldTags);
            acceptSignedTags(signer, item, List.of(tags.get(0), tags.get(1), oldTags.get(2), tags.get(2)));
            acceptSignedTags(signer, item, List.of(tags.get(1), oldTags.get(2), tags.get(2)));
            rejectSignedTags(signer, item, List.of(tags.get(1), oldTags.get(2), new Ans104DataItem.Tag("Login", "other@free")));
            byte[] oldRaw = Ans104DataItem.serializeEd25519(
                    signer.sign(Ans104DataItem.buildSigningMessage(signer.publicKey32(), oldTags, item.data())),
                    signer.publicKey32(), oldTags, item.data());
            if (!FreeRegistrationCertificateV1.verifyStoredHistorical(oldRaw, signer.publicKey32()).login().equals("SuperMan@free"))
                throw new AssertionError("Historical certificate audit rejected signed identity");
            rejectSignedTags(signer, item, List.of(tags.get(0), tags.get(1)));
            rejectSignedTags(signer, item, List.of(tags.get(0), tags.get(1), tags.get(2), tags.get(2)));
            rejectSignedTags(signer, item, List.of(tags.get(0), tags.get(2), tags.get(1)));
            rejectSignedTags(signer, item, List.of(new Ans104DataItem.Tag("App", ShineProtocolTags.CORE_NAMESPACE.equals("SHiNE") ? "test5570" : "SHiNE"), tags.get(1), tags.get(2)));
            if (!"SuperMan@free".equals(result.login()) || !Arrays.equals(result.rootKey(), root)
                || !Arrays.equals(result.blockchainKey(), chain) || !Arrays.equals(result.clientKey(), client))
                throw new AssertionError("Certificate identity corrupted");
            if (!Arrays.equals(result.emailSha256(), HEX.parseHex(
                 "cbc605c49fd774ff4d9ea789d8f6bffa719e9774cb86f62d11fd244121150956")))
                throw new AssertionError("Email normalization differs");
            byte[] bad = cert.clone(); bad[bad.length - 1] ^= 1;
            try { FreeRegistrationCertificateV1.verify(bad, signer.publicKey32());
                  throw new AssertionError("Email bit flip accepted"); }
            catch (IllegalArgumentException expected) {}
            bad = cert.clone(); bad[bad.length - 40] ^= 1;
            try { FreeRegistrationCertificateV1.verify(bad, signer.publicKey32());
                  throw new AssertionError("Inner signature tampering accepted"); }
            catch (IllegalArgumentException expected) {}
        }
        System.out.println("PASS: current App=" + ShineProtocolTags.CORE_NAMESPACE
                + ", Java registrar inner+outer Ed25519, original case, email, tamper rejection");
    }
}
