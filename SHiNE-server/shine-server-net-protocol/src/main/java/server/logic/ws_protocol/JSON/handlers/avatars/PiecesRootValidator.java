package server.logic.ws_protocol.JSON.handlers.avatars;

import java.math.BigInteger;
import java.util.regex.Pattern;

/** Canonical 32-byte BitTorrent v2 pieces root encoded as Bitcoin Base58. */
public final class PiecesRootValidator {
    private static final String ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static final Pattern B58 = Pattern.compile("^[1-9A-HJ-NP-Za-km-z]{32,44}$");
    private PiecesRootValidator() {}
    public static boolean valid(String root) {
        if (root == null || !B58.matcher(root).matches()) return false;
        int leadingZeros = 0;
        while (leadingZeros < root.length() && root.charAt(leadingZeros) == '1') leadingZeros++;
        BigInteger value = BigInteger.ZERO;
        for (int i = leadingZeros; i < root.length(); i++) {
            int digit = ALPHABET.indexOf(root.charAt(i));
            if (digit < 0) return false;
            value = value.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(digit));
        }
        int dataBytes = value.signum() == 0 ? 0 : (value.bitLength() + 7) / 8;
        return leadingZeros + dataBytes == 32;
    }
}
