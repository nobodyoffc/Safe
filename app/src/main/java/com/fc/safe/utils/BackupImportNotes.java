package com.fc.safe.utils;

import android.content.Context;

import com.fc.safe.R;

/** What the import screens say about a backup scanned code by code. */
public final class BackupImportNotes {

    private BackupImportNotes() {}

    /** "9 of 10 items read", and whether the last waits for its next code; null for no backup. */
    public static String progressLine(Context context, String text) {
        BackupJson.ScanProgress p = BackupJson.scanProgress(text);
        String line = null;
        if (p.declared != null) line = context.getString(R.string.qr_scan_progress, p.items, p.declared);
        if (p.partial) {
            String partial = context.getString(R.string.qr_scan_partial);
            line = line == null ? partial : line + " · " + partial;
        }
        return line;
    }

    /** Warns when the header promised more items than came in. */
    public static void warnShortfall(Context context, String text, int imported) {
        if (text == null) return;
        Integer declared = BackupJson.declaredItems(text);
        if (declared != null && declared > imported) {
            ToastUtils.showWarning(context, context.getString(R.string.import_shortfall, imported, declared));
        }
    }
}
