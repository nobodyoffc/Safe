package com.fc.fc_ajdk.core.eth;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Recursive Length Prefix (Ethereum yellow paper, appendix B). An item is a {@code byte[]}
 * or a {@code List<Object>} of items. Decoding is strict: one item that uses the whole input,
 * each length in its shortest form, so every byte string has one encoding.
 */
public final class Rlp {

    private Rlp() {}

    public static byte[] encode(Object item) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, item);
        return out.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static void write(ByteArrayOutputStream out, Object item) {
        if (item instanceof byte[]) {
            byte[] b = (byte[]) item;
            if (b.length == 1 && (b[0] & 0xff) < 0x80) {
                out.write(b[0]);
            } else {
                header(out, 0x80, b.length);
                out.write(b, 0, b.length);
            }
        } else if (item instanceof List) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            for (Object o : (List<Object>) item) write(body, o);
            header(out, 0xc0, body.size());
            byte[] bytes = body.toByteArray();
            out.write(bytes, 0, bytes.length);
        } else {
            throw new IllegalArgumentException("RLP items are byte[] or List");
        }
    }

    private static void header(ByteArrayOutputStream out, int offset, int length) {
        if (length < 56) {
            out.write(offset + length);
            return;
        }
        byte[] len = minimal(length);
        out.write(offset + 55 + len.length);
        out.write(len, 0, len.length);
    }

    private static byte[] minimal(long v) {
        int n = 0;
        for (long x = v; x != 0; x >>>= 8) n++;
        byte[] b = new byte[n];
        for (int i = n - 1; i >= 0; i--, v >>>= 8) b[i] = (byte) v;
        return b;
    }

    /** The one item {@code data} encodes; throws IllegalArgumentException for anything else. */
    public static Object decode(byte[] data) {
        int[] pos = {0};
        Object item = read(data, pos, data.length);
        if (pos[0] != data.length) throw new IllegalArgumentException("Extra bytes after the RLP item");
        return item;
    }

    private static Object read(byte[] d, int[] pos, int end) {
        if (pos[0] >= end) throw new IllegalArgumentException("RLP item is incomplete");
        int b = d[pos[0]] & 0xff;
        if (b < 0x80) {
            return new byte[]{d[pos[0]++]};
        }
        boolean list = b >= 0xc0;
        int base = list ? 0xc0 : 0x80;
        int length;
        pos[0]++;
        if (b - base < 56) {
            length = b - base;
        } else {
            int n = b - base - 55;
            if (n > 4 || pos[0] + n > end) throw new IllegalArgumentException("RLP length is too long");
            if ((d[pos[0]] & 0xff) == 0) throw new IllegalArgumentException("RLP length has a leading zero");
            long l = 0;
            for (int i = 0; i < n; i++) l = (l << 8) | (d[pos[0]++] & 0xff);
            if (l < 56 || l > Integer.MAX_VALUE) throw new IllegalArgumentException("RLP length is not minimal");
            length = (int) l;
        }
        if (length < 0 || pos[0] + length > end) throw new IllegalArgumentException("RLP item is incomplete");
        int itemEnd = pos[0] + length;
        if (!list) {
            byte[] s = new byte[length];
            System.arraycopy(d, pos[0], s, 0, length);
            if (length == 1 && (s[0] & 0xff) < 0x80) throw new IllegalArgumentException("RLP byte is not minimal");
            pos[0] = itemEnd;
            return s;
        }
        List<Object> items = new ArrayList<>();
        while (pos[0] < itemEnd) items.add(read(d, pos, itemEnd));
        return items;
    }
}
