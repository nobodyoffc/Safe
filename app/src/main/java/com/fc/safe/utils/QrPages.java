package com.fc.safe.utils;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What goes on each QR code, kept free of Android so it runs in unit tests.
 *
 * <p>An export is shown item by item: every item starts on a code of its own,
 * so a lost or misordered code costs only its own item. The codes carry the
 * export's text and nothing else, so Safe for Mac and iOS read them, and these
 * read theirs. Item and part numbers are only shown under the codes.
 */
public final class QrPages {

    private QrPages() {}

    /** Bytes per code. Fewer make larger modules; more make fewer codes. Same steps as Mac and iOS. */
    public enum Density {
        EASY(200), STANDARD(400), DENSE(800);

        public final int maxBytes;

        Density(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        public static Density ofBytes(int bytes) {
            for (Density d : values()) if (d.maxBytes == bytes) return d;
            return STANDARD;
        }
    }

    /** One object of an export. {@code label} and {@code fileTag} never enter a code. */
    public static final class Item {
        public final String json;
        public final String label;
        /** An FID, for saved file names. Never a secret's title. */
        public final String fileTag;
        /** The backup header, whose {@code qrCodes} is filled in once the codes are counted. */
        public final boolean header;

        public Item(String json, String label, String fileTag, boolean header) {
            this.json = json;
            this.label = label;
            this.fileTag = fileTag;
            this.header = header;
        }
    }

    /** Writes the header with a given {@code qrCodes}. */
    public interface HeaderJson {
        String withQrCodes(int qrCodes);
    }

    public static final class Page {
        public final String text;
        public final int item;
        public final int itemCount;
        public final String label;
        public final String fileTag;
        public final int part;
        public final int partCount;

        Page(String text, int item, int itemCount, String label, String fileTag, int part, int partCount) {
            this.text = text;
            this.item = item;
            this.itemCount = itemCount;
            this.label = label;
            this.fileTag = fileTag;
            this.part = part;
            this.partCount = partCount;
        }
    }

    /**
     * {@code text} in chunks of at most {@code maxBytes} UTF-8 bytes, cut only
     * between code points: half a surrogate pair (an emoji, a CJK Extension B
     * character) would encode as replacement bytes and the rejoined text would
     * no longer match. A Chinese character is one code point, so never cut.
     */
    public static List<String> split(String text, int maxBytes) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) return chunks;
        if (text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            chunks.add(text);
            return chunks;
        }
        int start = 0;
        while (start < text.length()) {
            int end = start;
            int bytes = 0;
            while (end < text.length()) {
                int cp = text.codePointAt(end);
                int width = utf8Length(cp);
                if (bytes + width > maxBytes) break;
                bytes += width;
                end += Character.charCount(cp);
            }
            if (end == start) end = start + Character.charCount(text.codePointAt(start));
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    /**
     * The export's items as codes, each item starting on a new one. The
     * header's {@code qrCodes} is the total, as before; its own length depends
     * on that number, so the count is settled by running again until it holds
     * (once, in practice).
     */
    public static List<Page> itemPages(List<Item> items, HeaderJson header, int maxBytes) {
        List<Page> pages = build(items, header, null, maxBytes);
        if (header == null) return pages;
        for (int i = 0; i < 4; i++) {
            List<Page> next = build(items, header, pages.size(), maxBytes);
            if (next.size() == pages.size()) return next;
            pages = next;
        }
        return pages;
    }

    private static List<Page> build(List<Item> items, HeaderJson header, Integer qrCodes, int maxBytes) {
        List<Page> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            String json = item.header && header != null && qrCodes != null ? header.withQrCodes(qrCodes) : item.json;
            List<String> parts = split(json, maxBytes);
            for (int p = 0; p < parts.size(); p++) {
                out.add(new Page(parts.get(p), i, items.size(), item.label, item.fileTag, p, parts.size()));
            }
        }
        return out;
    }

    /** {@code keys_03_FID.png}, {@code keys_03_FID_p2.png}: a folder sorted by name is in scan order. */
    public static List<String> fileNames(List<Page> pages, String base) {
        int last = pages.isEmpty() ? 1 : pages.get(pages.size() - 1).item + 1;
        int width = String.valueOf(last).length();
        List<String> out = new ArrayList<>();
        for (Page page : pages) {
            StringBuilder name = new StringBuilder(base).append('_')
                    .append(String.format(java.util.Locale.ROOT, "%0" + width + "d", page.item + 1));
            if (page.fileTag != null) {
                String tag = page.fileTag.replaceAll("[^A-Za-z0-9]", "");
                if (!tag.isEmpty()) name.append('_').append(tag);
            }
            if (page.partCount > 1) name.append("_p").append(page.part + 1);
            out.add(name.append(".png").toString());
        }
        return out;
    }

    private static Map<EncodeHintType, Object> hints(Integer mask) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 2);
        if (mask != null) hints.put(EncodeHintType.QR_MASK_PATTERN, mask);
        return hints;
    }

    /**
     * {@code text} as a QR module matrix, one cell per module, or null when it
     * can't be encoded. ZXing's own pick of mask pattern can, rarely, lay out
     * modules its finder-pattern detector then cannot locate (a 398-byte
     * Chinese chunk did), and this app scans with ZXing. The mask changes only
     * the layout, never the data, and every reader handles all eight, so a code
     * that does not read back is made again with the first mask that does.
     */
    public static BitMatrix encode(String text) {
        BitMatrix first = encodeWith(text, null);
        if (first == null || readsBack(first, text)) return first;
        for (int mask = 0; mask < 8; mask++) {
            BitMatrix m = encodeWith(text, mask);
            if (m != null && readsBack(m, text)) return m;
        }
        return first;
    }

    private static BitMatrix encodeWith(String text, Integer mask) {
        try {
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints(mask));
        } catch (Exception e) {
            return null;
        }
    }

    /** The matrix, drawn at 4 pixels a module, decodes to {@code text}. */
    static boolean readsBack(BitMatrix matrix, String text) {
        int scale = 4;
        int w = matrix.getWidth() * scale;
        int h = matrix.getHeight() * scale;
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                pixels[y * w + x] = matrix.get(x / scale, y / scale) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        try {
            LuminanceSource source = new RGBLuminanceSource(w, h, pixels);
            Result result = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)));
            return text.equals(result.getText());
        } catch (Exception e) {
            return false;
        }
    }

    private static int utf8Length(int cp) {
        if (cp < 0x80) return 1;
        if (cp < 0x800) return 2;
        if (cp < 0x10000) return 3;
        return 4;
    }
}
