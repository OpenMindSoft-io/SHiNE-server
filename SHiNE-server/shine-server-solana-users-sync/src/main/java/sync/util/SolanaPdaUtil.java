package sync.util;

import org.bouncycastle.jcajce.provider.digest.SHA256;
import org.bouncycastle.math.ec.rfc8032.Ed25519;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class SolanaPdaUtil {

    private static final byte[] PROGRAM_DERIVED_ADDRESS_DOMAIN =
            "ProgramDerivedAddress"
                    .getBytes(StandardCharsets.UTF_8);

    private SolanaPdaUtil() {
    }

    public static String findProgramAddress(
            List<byte[]> seeds,
            String programIdBase58
    ) {

        byte[] programId =
                Base58Util.decode(
                        programIdBase58
                );

        if (programId.length != 32) {
            throw new IllegalArgumentException(
                    "Program id must decode to 32 bytes"
            );
        }

        for (int bump = 255; bump >= 0; bump--) {

            List<byte[]> attemptSeeds =
                    new ArrayList<>(
                            seeds
                    );

            attemptSeeds.add(
                    new byte[]{(byte) bump}
            );

            byte[] address =
                    createProgramAddress(
                            attemptSeeds,
                            programId
                    );

            if (!isOnCurve(address)) {
                return Base58Util.encode(
                        address
                );
            }
        }

        throw new IllegalStateException(
                "Unable to find viable program address"
        );
    }

    /** Новый v2 PDA. Старый двух-seed вариант оставлен только для legacy accounts. */
    public static String findUserPdaV2(String fullLogin, String programId) {
        if (fullLogin == null || !fullLogin.matches("[A-Za-z0-9_]+@[a-z0-9_]+") || fullLogin.length() > 30) {
            throw new IllegalArgumentException("Invalid full login");
        }
        return findHashedPda("user_login=" + fullLogin.toLowerCase(java.util.Locale.ROOT), programId);
    }

    public static String findNamespacePda(String namespace, String programId) {
        if (namespace == null || !namespace.matches("[a-z0-9_]+")) {
            throw new IllegalArgumentException("Invalid namespace");
        }
        return findHashedPda("namespace=" + namespace, programId);
    }

    private static String findHashedPda(String preimage, String programId) {
        SHA256.Digest digest = new SHA256.Digest();
        byte[] seed = digest.digest(preimage.getBytes(StandardCharsets.UTF_8));
        return findProgramAddress(List.of(seed), programId);
    }

    private static byte[] createProgramAddress(
            List<byte[]> seeds,
            byte[] programId
    ) {

        SHA256.Digest digest =
                new SHA256.Digest();

        for (byte[] seed : seeds) {
            digest.update(seed);
        }

        digest.update(programId);
        digest.update(PROGRAM_DERIVED_ADDRESS_DOMAIN);

        return digest.digest();
    }

    private static boolean isOnCurve(
            byte[] publicKey
    ) {

        if (publicKey.length != 32) {
            return false;
        }

        return Ed25519.validatePublicKeyPartial(
                publicKey,
                0
        );
    }
}
