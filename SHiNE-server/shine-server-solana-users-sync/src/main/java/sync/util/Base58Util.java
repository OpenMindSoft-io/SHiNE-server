package sync.util;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class Base58Util {

    private static final char[] ALPHABET =
            "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
                    .toCharArray();

    private static final int[] INDEXES =
            new int[128];

    static {
        Arrays.fill(
                INDEXES,
                -1
        );

        for (int i = 0; i < ALPHABET.length; i++) {
            INDEXES[ALPHABET[i]] = i;
        }
    }

    private Base58Util() {
    }

    public static String encode(
            byte[] input
    ) {

        if (input == null
                || input.length == 0) {
            return "";
        }

        byte[] copy =
                Arrays.copyOf(
                        input,
                        input.length
                );

        int zeros =
                0;

        while (zeros < copy.length
                && copy[zeros] == 0) {
            zeros++;
        }

        byte[] encoded =
                new byte[copy.length * 2];

        int outputStart =
                encoded.length;

        int inputStart =
                zeros;

        while (inputStart < copy.length) {

            int remainder =
                    divMod58(
                            copy,
                            inputStart
                    );

            if (copy[inputStart] == 0) {
                inputStart++;
            }

            encoded[--outputStart] =
                    (byte) ALPHABET[remainder];
        }

        while (outputStart < encoded.length
                && encoded[outputStart] == ALPHABET[0]) {
            outputStart++;
        }

        while (--zeros >= 0) {
            encoded[--outputStart] =
                    (byte) ALPHABET[0];
        }

        return new String(
                encoded,
                outputStart,
                encoded.length - outputStart,
                StandardCharsets.US_ASCII
        );
    }

    public static byte[] decode(
            String input
    ) {

        if (input == null
                || input.isBlank()) {
            return new byte[0];
        }

        char[] chars =
                input.trim()
                        .toCharArray();

        byte[] input58 =
                new byte[chars.length];

        for (int i = 0; i < chars.length; i++) {

            char c = chars[i];

            if (c >= INDEXES.length
                    || INDEXES[c] < 0) {
                throw new IllegalArgumentException(
                        "Invalid Base58 character: " + c
                );
            }

            input58[i] =
                    (byte) INDEXES[c];
        }

        int zeros =
                0;

        while (zeros < input58.length
                && input58[zeros] == 0) {
            zeros++;
        }

        byte[] decoded =
                new byte[chars.length];

        int outputStart =
                decoded.length;

        int inputStart =
                zeros;

        while (inputStart < input58.length) {

            int remainder =
                    divMod256(
                            input58,
                            inputStart
                    );

            if (input58[inputStart] == 0) {
                inputStart++;
            }

            decoded[--outputStart] =
                    (byte) remainder;
        }

        while (outputStart < decoded.length
                && decoded[outputStart] == 0) {
            outputStart++;
        }

        return Arrays.copyOfRange(
                decoded,
                outputStart - zeros,
                decoded.length
        );
    }

    private static int divMod58(
            byte[] number,
            int startAt
    ) {

        int remainder =
                0;

        for (int i = startAt; i < number.length; i++) {

            int digit256 =
                    number[i] & 0xFF;

            int temp =
                    remainder * 256
                            + digit256;

            number[i] =
                    (byte) (temp / 58);

            remainder =
                    temp % 58;
        }

        return remainder;
    }

    private static int divMod256(
            byte[] number58,
            int startAt
    ) {

        int remainder =
                0;

        for (int i = startAt; i < number58.length; i++) {

            int digit58 =
                    number58[i] & 0xFF;

            int temp =
                    remainder * 58
                            + digit58;

            number58[i] =
                    (byte) (temp / 256);

            remainder =
                    temp % 256;
        }

        return remainder;
    }
}
