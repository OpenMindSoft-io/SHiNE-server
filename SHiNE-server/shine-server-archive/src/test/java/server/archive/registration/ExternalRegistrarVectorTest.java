package server.archive.registration;

import org.junit.jupiter.api.Test;
import blockchain.Ans104DataItem;
import blockchain.ShineProtocolTags;
import java.util.HexFormat;
import static org.junit.jupiter.api.Assertions.*;

class ExternalRegistrarVectorTest {
    @Test void firmwareReferenceVector() {
        byte[] seed=new byte[32],root=new byte[32],chain=new byte[32],client=new byte[32],email=new byte[32];
        for(int i=0;i<32;i++){seed[i]=(byte)i;root[i]=(byte)(i+32);chain[i]=(byte)(i+64);client[i]=(byte)(i+96);email[i]=(byte)(i+128);}
        try(var signer=new LocalRegistrarSigner(seed)) {
            byte[] item=FreeRegistrationCertificateV1.issueWithEmailHash("Example@free",root,chain,client,email,signer);
            assertTrue(item.length > 200);
            assertEquals(ShineProtocolTags.registrationTags("Example@free"), new Ans104DataItem(item).tags());
            if (ShineProtocolTags.CORE_NAMESPACE.equals("SHiNE")) assertEquals(EXPECTED, HexFormat.of().formatHex(item));
            assertArrayEquals(email,FreeRegistrationCertificateV1.verify(item,signer.publicKey32()).emailSha256());
            item[item.length-1]^=1;
            assertThrows(IllegalArgumentException.class,()->FreeRegistrationCertificateV1.verify(item,signer.publicKey32()));
        }
    }
    // Synthetic public test vector; never use its seed for a real namespace.
    private static final String EXPECTED = "0200e6fafa87d7cd06a4b1c3d88396223c91fd72f926e0aadfa83c39529f57ce05485a24158c91b8577d489f75e9df807320918fffb444eca9b57284603545d01c0f03a107bff3ce10be1d70dd18e74bc09967e4d6309ba50d5f1ddc8664125531b800000300000000000000250000000000000006064170700a5348694e450274067265670a4c6f67696e186578616d706c6540667265650001000c4578616d706c654066726565202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f404142434445464748494a4b4c4d4e4f505152535455565758595a5b5c5d5e5f606162636465666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f779d957dfe14d4d4097cfcb567944a1a3b4ee04024b71c189d95cfe15ed1bba8a5cf7b7a314e264437a0361f7422c287da24e70d785a0e7c2b1f8cc7073e6d05808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f";
}
