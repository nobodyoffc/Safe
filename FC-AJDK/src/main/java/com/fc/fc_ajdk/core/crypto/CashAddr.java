package com.fc.fc_ajdk.core.crypto;

import java.io.ByteArrayOutputStream;
import java.util.Locale;

/**
 * Bitcoin Cash CashAddr (mainnet {@code bitcoincash:}) for 20-byte hashes: P2PKH ({@code q…})
 * and P2SH ({@code p…}). Decoding checks the 40-bit checksum, the version byte and the
 * padding, so a mistyped or foreign address is refused instead of yielding a wrong hash.
 * Spec: https://github.com/bitcoincashorg/bitcoincash.org/blob/master/spec/cashaddr.md
 */
public final class CashAddr {

    public static final String MAINNET_PREFIX = "bitcoincash";
    public static final int TYPE_P2PKH = 0;
    public static final int TYPE_P2SH = 1;

    private static final String CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l";

    private CashAddr() {}

    /** A decoded address: its type and its 20-byte hash. */
    public static final class Decoded {
        public final int type;
        public final byte[] hash;

        Decoded(int type, byte[] hash) {
            this.type = type;
            this.hash = hash;
        }
    }

    /** {@code bitcoincash:q…} for a 20-byte hash. */
    public static String encode(int type, byte[] hash20) {
        if (hash20 == null || hash20.length != 20) throw new IllegalArgumentException("hash must be 20 bytes");
        if (type != TYPE_P2PKH && type != TYPE_P2SH) throw new IllegalArgumentException("bad type");
        byte[] payload = new byte[21];
        payload[0] = (byte) (type << 3); // size code 0 = 160 bits
        System.arraycopy(hash20, 0, payload, 1, 20);
        byte[] words = convertBits(payload, 8, 5, true);
        long checksum = polymod(concat(prefixWords(MAINNET_PREFIX), new byte[]{0}, words, new byte[8]));
        StringBuilder sb = new StringBuilder(MAINNET_PREFIX).append(':');
        for (byte w : words) sb.append(CHARSET.charAt(w));
        for (int i = 0; i < 8; i++) sb.append(CHARSET.charAt((int) ((checksum >> (5 * (7 - i))) & 31)));
        return sb.toString();
    }

    /**
     * The type and hash of a mainnet CashAddr, with or without the {@code bitcoincash:} prefix,
     * or null when it is not one (wrong checksum, mixed case, other prefix, other hash size).
     */
    public static Decoded decode(String address) {
        if (address == null || address.isEmpty()) return null;
        if (!address.equals(address.toLowerCase(Locale.ROOT)) && !address.equals(address.toUpperCase(Locale.ROOT))) {
            return null;
        }
        String addr = address.toLowerCase(Locale.ROOT);
        String prefix = MAINNET_PREFIX;
        int colon = addr.indexOf(':');
        if (colon >= 0) {
            prefix = addr.substring(0, colon);
            addr = addr.substring(colon + 1);
            if (!MAINNET_PREFIX.equals(prefix)) return null;
        }
        if (addr.length() != 42) return null; // 34 payload chars + 8 checksum chars for 160-bit hashes
        byte[] data = new byte[addr.length()];
        for (int i = 0; i < addr.length(); i++) {
            int v = CHARSET.indexOf(addr.charAt(i));
            if (v < 0) return null;
            data[i] = (byte) v;
        }
        if (polymod(concat(prefixWords(prefix), new byte[]{0}, data)) != 0) return null;

        byte[] words = new byte[data.length - 8];
        System.arraycopy(data, 0, words, 0, words.length);
        byte[] payload = convertBits(words, 5, 8, false);
        if (payload == null || payload.length != 21) return null;
        int version = payload[0] & 0xff;
        if ((version & 0x80) != 0 || (version & 0x07) != 0) return null; // reserved bit / not 160 bits
        int type = version >> 3;
        if (type != TYPE_P2PKH && type != TYPE_P2SH) return null;
        byte[] hash = new byte[20];
        System.arraycopy(payload, 1, hash, 0, 20);
        return new Decoded(type, hash);
    }

    private static byte[] prefixWords(String prefix) {
        byte[] out = new byte[prefix.length()];
        for (int i = 0; i < prefix.length(); i++) out[i] = (byte) (prefix.charAt(i) & 0x1f);
        return out;
    }

    static long polymod(byte[] values) {
        long c = 1;
        for (byte value : values) {
            long c0 = c >>> 35;
            c = ((c & 0x07ffffffffL) << 5) ^ (value & 0xff);
            if ((c0 & 0x01) != 0) c ^= 0x98f2bc8e61L;
            if ((c0 & 0x02) != 0) c ^= 0x79b76d99e2L;
            if ((c0 & 0x04) != 0) c ^= 0xf33e5fb3c4L;
            if ((c0 & 0x08) != 0) c ^= 0xae2eabe2a8L;
            if ((c0 & 0x10) != 0) c ^= 0x1e4f43e470L;
        }
        return c ^ 1;
    }

    /** Regroups bits; without padding, leftover bits must be zero and fewer than {@code from}. */
    private static byte[] convertBits(byte[] data, int from, int to, boolean pad) {
        int acc = 0;
        int bits = 0;
        int maxv = (1 << to) - 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte b : data) {
            int value = b & 0xff;
            if ((value >> from) != 0) return null;
            acc = (acc << from) | value;
            bits += from;
            while (bits >= to) {
                bits -= to;
                out.write((acc >> bits) & maxv);
            }
        }
        if (pad) {
            if (bits > 0) out.write((acc << (to - bits)) & maxv);
        } else if (bits >= from || ((acc << (to - bits)) & maxv) != 0) {
            return null;
        }
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        int len = 0;
        for (byte[] p : parts) len += p.length;
        byte[] out = new byte[len];
        int pos = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, pos, p.length);
            pos += p.length;
        }
        return out;
    }
}
