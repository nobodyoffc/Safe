package com.fc.safe.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.zxing.common.BitMatrix;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Codes item by item, the splitter that recovers from a lost code, and codes
 * that read back with ZXing — what Safe for Mac and iOS do the same way.
 */
public class QrPagesTest {

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    @Test
    public void splitNeverCutsACharacter() {
        String text = "x" + repeat("长𠀀😀", 300);
        for (QrPages.Density d : QrPages.Density.values()) {
            List<String> chunks = QrPages.split(text, d.maxBytes);
            assertEquals(text, String.join("", chunks));
            for (String c : chunks) {
                assertTrue(c.getBytes(StandardCharsets.UTF_8).length <= d.maxBytes);
                assertFalse(Character.isLowSurrogate(c.charAt(0)));
                assertFalse(Character.isHighSurrogate(c.charAt(c.length() - 1)));
            }
        }
    }

    private static List<QrPages.Item> items() {
        return Arrays.asList(
                new QrPages.Item("{\"hint\":\"h\"}", "Password hint", null, false),
                new QrPages.Item("{\"time\":\"t\",\"items\":3,\"tClass\":\"Secret\"}", "Backup header", null, true),
                new QrPages.Item("{\"id\":\"A\",\"content\":\"a\"}", "A", "FA", false),
                new QrPages.Item("{\"id\":\"B\",\"content\":\"" + repeat("密", 400) + "\"}", "B", "FB", false),
                new QrPages.Item("{\"id\":\"C\",\"content\":\"c\"}", "C", "FC", false));
    }

    private static final QrPages.HeaderJson HEADER =
            n -> "{\"time\":\"t\",\"items\":3,\"qrCodes\":" + n + ",\"tClass\":\"Secret\"}";

    @Test
    public void everyItemStartsOnItsOwnCode() {
        for (QrPages.Density d : QrPages.Density.values()) {
            List<QrPages.Page> pages = QrPages.itemPages(items(), HEADER, d.maxBytes);
            for (int i = 1; i < pages.size(); i++) {
                if (pages.get(i).item != pages.get(i - 1).item) assertEquals(0, pages.get(i).part);
            }
            String header = "";
            for (QrPages.Page p : pages) if (p.item == 1) header += p.text;
            assertEquals(HEADER.withQrCodes(pages.size()), header);
        }
    }

    @Test
    public void lostOrReorderedCodesCostOnlyTheirItem() {
        List<QrPages.Page> pages = QrPages.itemPages(items(), HEADER, 400);
        StringBuilder withoutB = new StringBuilder();
        StringBuilder bFirstPartOnly = new StringBuilder();
        for (QrPages.Page p : pages) {
            if (p.item != 3) withoutB.append(p.text);
            if (p.item != 3 || p.part == 0) bFirstPartOnly.append(p.text);
        }
        assertEquals(4, BackupJson.splitJsonObjects(withoutB.toString()).size());
        assertEquals(4, BackupJson.splitJsonObjects(bFirstPartOnly.toString()).size());

        BackupJson.ScanProgress progress = BackupJson.scanProgress(bFirstPartOnly.toString());
        assertEquals(2, progress.items);
        assertEquals(Integer.valueOf(3), progress.declared);

        StringBuilder upToB = new StringBuilder();
        for (QrPages.Page p : pages) {
            if (p.item < 3 || (p.item == 3 && p.part == 0)) upToB.append(p.text);
        }
        assertTrue(BackupJson.scanProgress(upToB.toString()).partial);

        List<QrPages.Page> reversed = new ArrayList<>(pages);
        Collections.reverse(reversed);
        // Reverse the items, keeping each item's parts in order.
        StringBuilder byItemReversed = new StringBuilder();
        for (int item = 4; item >= 0; item--) {
            for (QrPages.Page p : pages) if (p.item == item) byItemReversed.append(p.text);
        }
        assertEquals(5, BackupJson.splitJsonObjects(byItemReversed.toString()).size());
    }

    @Test
    public void splitterIgnoresBracesInStrings() {
        String a = "{\"id\":\"A\",\"label\":\"一{二}\"}";
        String b = "{\"id\":\"B\",\"note\":\"say \\\"}\\\"\"}";
        assertEquals(Arrays.asList(a, b), BackupJson.splitJsonObjects(a + "\n\n" + b));
        assertEquals(Collections.singletonList(b), BackupJson.splitJsonObjects(a.substring(0, 10) + b));
    }

    @Test
    public void appendScanned() {
        assertEquals("{\"a\":1ab", BackupJson.appendScanned("{\"a\":1", "ab"));
        assertEquals("L1abc", BackupJson.appendScanned("FX", "  L1abc "));
    }

    @Test
    public void fileNamesSortInScanOrder() {
        List<QrPages.Item> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            many.add(new QrPages.Item("{\"n\":\"" + repeat("x", i == 3 ? 900 : 10) + "\"}", "L" + i, "F" + i, false));
        }
        List<String> names = QrPages.fileNames(QrPages.itemPages(many, null, 400), "keys");
        List<String> sorted = new ArrayList<>(names);
        Collections.sort(sorted);
        assertEquals(sorted, names);
        assertEquals("keys_01_F0.png", names.get(0));
        assertTrue(names.contains("keys_04_F3_p3.png"));
    }

    /** Every chunk of a long Chinese backup, at every density, reads back with ZXing. */
    @Test
    public void codesReadBack() {
        String text = repeat("{\"title\":\"银行卡密码\",\"content\":\"长密码𠀀😀 1234\"}", 40);
        int fixed = 0;
        for (QrPages.Density d : QrPages.Density.values()) {
            for (int offset = 0; offset < 3; offset++) {
                for (String chunk : QrPages.split(text.substring(offset), d.maxBytes)) {
                    BitMatrix m = QrPages.encode(chunk);
                    assertNotNull(m);
                    assertTrue(d + " chunk reads back", QrPages.readsBack(m, chunk));
                    fixed++;
                }
            }
        }
        assertTrue(fixed > 10);
    }
}
