package com.fc.fc_ajdk.core.crypto;

import org.bitcoinj.core.Base58;
import org.bitcoinj.core.Bech32;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Locale;

/**
 * Bitcoin mainnet addresses and the output scripts they stand for: classic P2PKH ({@code 1…}),
 * P2SH ({@code 3…}) and native SegWit v0 ({@code bc1q…}, BIP173: P2WPKH with a 20-byte program,
 * P2WSH with 32). Taproot and later witness versions ({@code bc1p…}, Bech32m) are not
 * supported: {@link #outputScript} refuses them.
 */
public final class BtcAddress {

    public static final String HRP = "bc";
    private static final int P2PKH_VERSION = 0x00;
    private static final int P2SH_VERSION = 0x05;

    private BtcAddress() {}

    /** The output script paying {@code address}, or null if it isn't a supported BTC address. */
    public static byte[] outputScript(String address) {
        if (address == null) return null;
        String a = address.trim();
        if (a.isEmpty()) return null;
        if (a.toLowerCase(Locale.ROOT).startsWith(HRP + "1")) {
            byte[] program = decodeSegwitV0(a);
            if (program == null) return null;
            byte[] s = new byte[2 + program.length];
            s[0] = 0x00;
            s[1] = (byte) program.length;
            System.arraycopy(program, 0, s, 2, program.length);
            return s;
        }
        byte[] decoded;
        try {
            decoded = Base58.decodeChecked(a);
        } catch (Exception e) {
            return null;
        }
        if (decoded.length != 21) return null;
        byte[] hash = Arrays.copyOfRange(decoded, 1, 21);
        int version = decoded[0] & 0xff;
        if (version == P2PKH_VERSION) return p2pkh(hash);
        if (version == P2SH_VERSION) return p2sh(hash);
        return null;
    }

    /** The 20-byte key hash of a {@code bc1q…} P2WPKH address, or null for anything else. */
    public static byte[] p2wpkhHash(String address) {
        if (address == null) return null;
        byte[] program = decodeSegwitV0(address.trim());
        return program != null && program.length == 20 ? program : null;
    }

    /** The 20-byte key hash of a classic {@code 1…} address, or null for anything else. */
    public static byte[] p2pkhHash(String address) {
        if (address == null) return null;
        try {
            byte[] decoded = Base58.decodeChecked(address.trim());
            if (decoded.length == 21 && (decoded[0] & 0xff) == P2PKH_VERSION) return Arrays.copyOfRange(decoded, 1, 21);
        } catch (Exception ignored) {
            // not base58
        }
        return null;
    }

    /** The {@code bc1q…} address of a 20-byte key hash (P2WPKH) or 32-byte script hash (P2WSH). */
    public static String segwitV0(byte[] program) {
        if (program == null || (program.length != 20 && program.length != 32)) {
            throw new IllegalArgumentException("A v0 witness program is 20 or 32 bytes");
        }
        byte[] five = convertBits(program, 8, 5, true);
        byte[] data = new byte[five.length + 1];
        data[0] = 0;
        System.arraycopy(five, 0, data, 1, five.length);
        return Bech32.encode(HRP, data);
    }

    public static String p2pkhAddress(byte[] hash160) {
        return Base58.encodeChecked(P2PKH_VERSION, hash160);
    }

    public static String p2shAddress(byte[] hash160) {
        return Base58.encodeChecked(P2SH_VERSION, hash160);
    }

    /**
     * The address an output script pays: 1…, 3… or bc1q…; null for anything else, such as
     * OP_RETURN or a Taproot output (which Safe never makes).
     */
    public static String fromScript(byte[] s) {
        if (s == null) return null;
        if (s.length == 25 && (s[0] & 0xff) == 0x76 && (s[1] & 0xff) == 0xa9 && s[2] == 20
                && (s[23] & 0xff) == 0x88 && (s[24] & 0xff) == 0xac) {
            return p2pkhAddress(Arrays.copyOfRange(s, 3, 23));
        }
        if (s.length == 23 && (s[0] & 0xff) == 0xa9 && s[1] == 20 && (s[22] & 0xff) == 0x87) {
            return p2shAddress(Arrays.copyOfRange(s, 2, 22));
        }
        if ((s.length == 22 || s.length == 34) && s[0] == 0x00 && (s[1] & 0xff) == s.length - 2) {
            return segwitV0(Arrays.copyOfRange(s, 2, s.length));
        }
        return null;
    }

    /** Serialized size of an output paying {@code address}: 34 (1…), 32 (3…), 31 (bc1q P2WPKH), 43 (P2WSH). */
    public static long outputSize(String address) {
        byte[] script = outputScript(address);
        return script == null ? 34 : 8 + 1 + script.length;
    }

    /** The program of a valid mainnet v0 address (BIP173 checksum, 20 or 32 bytes), else null. */
    private static byte[] decodeSegwitV0(String address) {
        Bech32.Bech32Data d;
        try {
            d = Bech32.decode(address);
        } catch (Exception e) {
            return null; // a bad checksum, including every Bech32m (bc1p…) address
        }
        if (!HRP.equals(d.hrp) || d.data.length < 1) return null;
        if (d.data[0] != 0) return null; // witness v1+ (Taproot) is not supported
        byte[] program = convertBits(Arrays.copyOfRange(d.data, 1, d.data.length), 5, 8, false);
        if (program == null || (program.length != 20 && program.length != 32)) return null;
        return program;
    }

    /** Regroups bits (BIP173 reference); null if the padding is invalid. */
    static byte[] convertBits(byte[] in, int from, int to, boolean pad) {
        int acc = 0;
        int bits = 0;
        int maxv = (1 << to) - 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte b : in) {
            int value = b & 0xff;
            if ((value >>> from) != 0) return null;
            acc = (acc << from) | value;
            bits += from;
            while (bits >= to) {
                bits -= to;
                out.write((acc >>> bits) & maxv);
            }
        }
        if (pad) {
            if (bits > 0) out.write((acc << (to - bits)) & maxv);
        } else if (bits >= from || ((acc << (to - bits)) & maxv) != 0) {
            return null;
        }
        return out.toByteArray();
    }

    private static byte[] p2pkh(byte[] hash) {
        byte[] s = new byte[25];
        s[0] = 0x76;
        s[1] = (byte) 0xa9;
        s[2] = 20;
        System.arraycopy(hash, 0, s, 3, 20);
        s[23] = (byte) 0x88;
        s[24] = (byte) 0xac;
        return s;
    }

    private static byte[] p2sh(byte[] hash) {
        byte[] s = new byte[23];
        s[0] = (byte) 0xa9;
        s[1] = 20;
        System.arraycopy(hash, 0, s, 2, 20);
        s[22] = (byte) 0x87;
        return s;
    }
}
