package com.fc.safe.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads a backup's concatenated JSON objects, stepping over damage instead of
 * stopping at it.
 *
 * <p>A backup scanned code by code arrives as the codes' text joined in scan
 * order. When a code is lost, the item it belonged to is cut short; the brace
 * counter of {@code JsonUtils.readOneJsonFromInputStream} then lets the cut item
 * swallow the next one, or every one after it. Here each candidate {@code {…}} is
 * matched with strings and escapes honoured and then parsed strictly; one that
 * fails is dropped and the search restarts at the next {@code {}, which is where
 * the following item begins. So a missing code costs only its own item, and
 * whole items read in any order. Safe for Mac and iOS do the same.
 */
public final class BackupJson {

    private BackupJson() {}

    /** Every well-formed object in {@code text}, in order. */
    public static List<String> splitJsonObjects(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (int[] r : objectRanges(text)) out.add(text.substring(r[0], r[1] + 1));
        return out;
    }

    /** How far a backup being scanned code by code has got. */
    public static final class ScanProgress {
        /** Whole entries: the header and the password hint don't count, as in the header's own {@code items}. */
        public final int items;
        /** What the header declares, or null without one. */
        public final Integer declared;
        /** Text after the last whole object opens another: an item waiting for its next code. */
        public final boolean partial;

        ScanProgress(int items, Integer declared, boolean partial) {
            this.items = items;
            this.declared = declared;
            this.partial = partial;
        }
    }

    public static ScanProgress scanProgress(String text) {
        if (text == null) text = "";
        List<int[]> ranges = objectRanges(text);
        Integer declared = null;
        int items = 0;
        for (int[] r : ranges) {
            String json = text.substring(r[0], r[1] + 1);
            Integer h = headerItems(json);
            if (h != null) {
                if (declared == null) declared = h;
            } else if (!isBackupKey(json)) {
                items++;
            }
        }
        int tail = ranges.isEmpty() ? 0 : ranges.get(ranges.size() - 1)[1] + 1;
        return new ScanProgress(items, declared, text.indexOf('{', tail) >= 0);
    }

    /** The {@code items} a backup's header declares, or null when it has none. */
    public static Integer declaredItems(String text) {
        for (String json : splitJsonObjects(text)) {
            Integer h = headerItems(json);
            if (h != null) return h;
        }
        return null;
    }

    /**
     * A scanned code added to a backup being put together, or, when the box
     * holds something else, put in its place.
     */
    public static String appendScanned(String current, String scanned) {
        if (scanned == null) return current;
        if (current != null && current.trim().startsWith("{")) return current + scanned;
        return scanned.trim();
    }

    private static List<int[]> objectRanges(String text) {
        List<int[]> out = new ArrayList<>();
        int from = 0;
        while (true) {
            int start = text.indexOf('{', from);
            if (start < 0) break;
            int end = matchingBrace(text, start);
            if (end >= 0 && isJsonObject(text.substring(start, end + 1))) {
                out.add(new int[]{start, end});
                from = end + 1;
            } else {
                from = start + 1;
            }
        }
        return out;
    }

    private static int matchingBrace(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        return -1;
    }

    /** Strict parse: one JSON object and nothing after it. */
    private static boolean isJsonObject(String candidate) {
        try {
            JsonReader reader = new JsonReader(new StringReader(candidate));
            reader.setLenient(false);
            JsonElement element = JsonParser.parseReader(reader);
            return element.isJsonObject() && reader.peek() == JsonToken.END_DOCUMENT;
        } catch (Exception e) {
            return false;
        }
    }

    private static JsonObject object(String json) {
        try {
            JsonElement e = JsonParser.parseString(json);
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static Integer headerItems(String json) {
        JsonObject o = object(json);
        if (o == null || !o.has("tClass") || !o.has("time") || !o.has("items")) return null;
        try {
            return o.get("items").getAsInt();
        } catch (Exception e) {
            return null;
        }
    }

    private static final Set<String> BACKUP_KEY_FIELDS =
            new HashSet<>(Arrays.asList("password", "symkey", "time", "hint"));

    /** Only BackupKey's fields: {@code password}, {@code symkey}, {@code time}, {@code hint}. */
    private static boolean isBackupKey(String json) {
        JsonObject o = object(json);
        if (o == null || o.keySet().isEmpty()) return false;
        if (!BACKUP_KEY_FIELDS.containsAll(o.keySet())) return false;
        return !(o.keySet().size() == 1 && o.has("time"));
    }
}
