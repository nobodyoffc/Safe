package com.fc.fc_ajdk.core.crypto;

import org.bitcoinj.core.Base58;

import java.util.Arrays;

/**
 * Dogecoin mainnet addresses and the output scripts they stand for: P2PKH ({@code D…},
 * version 0x1e) and P2SH ({@code 9…}/{@code A…}, version 0x16). Dogecoin has no SegWit.
 */
public final class DogeAddress {

    private static final int P2PKH_VERSION = 0x1e;
    private static final int P2SH_VERSION = 0x16;

    private DogeAddress() {}

    /** The output script paying {@code address}, or null if it isn't a Dogecoin address. */
    public static byte[] outputScript(String address) {
        byte[] decoded = decode(address);
        if (decoded == null) return null;
        byte[] hash = Arrays.copyOfRange(decoded, 1, 21);
        int version = decoded[0] & 0xff;
        if (version == P2PKH_VERSION) return BtcAddress.p2pkh(hash);
        if (version == P2SH_VERSION) return BtcAddress.p2sh(hash);
        return null;
    }

    /** The 20-byte key hash of a {@code D…} address, or null for anything else. */
    public static byte[] p2pkhHash(String address) {
        byte[] decoded = decode(address);
        return decoded != null && (decoded[0] & 0xff) == P2PKH_VERSION ? Arrays.copyOfRange(decoded, 1, 21) : null;
    }

    public static String p2pkhAddress(byte[] hash160) {
        return Base58.encodeChecked(P2PKH_VERSION, hash160);
    }

    public static String p2shAddress(byte[] hash160) {
        return Base58.encodeChecked(P2SH_VERSION, hash160);
    }

    /** The address a P2PKH or P2SH output script pays; null for anything else, such as OP_RETURN. */
    public static String fromScript(byte[] s) {
        if (s == null) return null;
        if (s.length == 25 && (s[0] & 0xff) == 0x76 && (s[1] & 0xff) == 0xa9 && s[2] == 20
                && (s[23] & 0xff) == 0x88 && (s[24] & 0xff) == 0xac) {
            return p2pkhAddress(Arrays.copyOfRange(s, 3, 23));
        }
        if (s.length == 23 && (s[0] & 0xff) == 0xa9 && s[1] == 20 && (s[22] & 0xff) == 0x87) {
            return p2shAddress(Arrays.copyOfRange(s, 2, 22));
        }
        return null;
    }

    /** Version byte + 20-byte hash with a good checksum, else null. */
    private static byte[] decode(String address) {
        if (address == null) return null;
        try {
            byte[] decoded = Base58.decodeChecked(address.trim());
            return decoded.length == 21 ? decoded : null;
        } catch (Exception e) {
            return null;
        }
    }
}
