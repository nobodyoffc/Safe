package com.fc.safe.utils;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.fc.safe.R;
import com.fc.safe.models.BackupHeader;

import java.util.ArrayList;
import java.util.List;

/**
 * An export as QR codes, item by item: "Item 3 of 12 · label" under each code,
 * "Part 1 of 2" when an item spans codes, and a density choice that is kept.
 * Every item starts on a code of its own, so a lost or misordered code costs
 * only its own item. The codes hold the export's text and nothing else.
 */
public final class BackupQrDialog {

    private static final String PREFS = "qr_prefs";
    private static final String DENSITY_KEY = "density";

    private BackupQrDialog() {}

    /**
     * Collects an export's items as they are made, beside the JSON list the
     * export screens already keep for Copy.
     */
    public static final class Items {
        private final List<QrPages.Item> items = new ArrayList<>();

        public void clear() {
            items.clear();
        }

        public void add(String json, String label, String fileTag) {
            items.add(new QrPages.Item(json, label == null ? "" : label, fileTag, false));
        }

        public void addHeader(String json, Context context) {
            items.add(new QrPages.Item(json, context.getString(R.string.qr_backup_header), null, true));
        }

        public void addHint(String json, Context context) {
            items.add(new QrPages.Item(json, context.getString(R.string.qr_password_hint), null, false));
        }

        public List<QrPages.Item> list() {
            return items;
        }

        public boolean isEmpty() {
            return items.isEmpty();
        }
    }

    /** "label · FID", or just whichever is there. */
    public static String fidLabel(String label, String fid) {
        boolean hasLabel = label != null && !label.trim().isEmpty();
        boolean hasFid = fid != null && !fid.isEmpty();
        if (hasLabel && hasFid) return label.trim() + " · " + fid;
        return hasLabel ? label.trim() : hasFid ? fid : "";
    }

    public static QrPages.Density density(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return QrPages.Density.ofBytes(prefs.getInt(DENSITY_KEY, QrPages.Density.STANDARD.maxBytes));
    }

    private static void saveDensity(Context context, QrPages.Density density) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(DENSITY_KEY, density.maxBytes).apply();
    }

    /**
     * @param header      the export's header, whose {@code qrCodes} is set to the count shown; may be null
     * @param unencrypted the export has no password: warn when an item has to be split
     * @param fileBase    saved PNGs are named after it: "keys", "secrets"
     */
    public static void show(Context context, Items items, BackupHeader header, boolean unencrypted, String fileBase) {
        if (items == null || items.isEmpty()) {
            ToastUtils.showWarning(context, context.getString(R.string.no_data_to_make_qr_code));
            return;
        }
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_backup_qr, null);
        TextView summary = view.findViewById(R.id.qrSummary);
        RadioGroup densityGroup = view.findViewById(R.id.qrDensity);
        TextView warning = view.findViewById(R.id.qrWarning);
        ViewPager2 pager = view.findViewById(R.id.qrViewPager);
        TextView itemLine = view.findViewById(R.id.qrItem);
        TextView partLine = view.findViewById(R.id.qrPart);
        TextView indicator = view.findViewById(R.id.pageIndicator);

        int textColor = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES ? 0xFFFFFFFF : 0xFF000000;
        itemLine.setTextColor(textColor);
        indicator.setTextColor(textColor);

        QrPages.HeaderJson headerJson = header == null ? null : n -> {
            header.setQrCodes(n);
            return header.toNiceJson();
        };

        int[] ids = {R.id.qrDensityEasy, R.id.qrDensityStandard, R.id.qrDensityDense};
        int[] names = {R.string.qr_density_easy, R.string.qr_density_standard, R.string.qr_density_dense};
        QrPages.Density[] densities = QrPages.Density.values();
        for (int i = 0; i < ids.length; i++) {
            RadioButton b = view.findViewById(ids[i]);
            b.setText(context.getString(names[i], densities[i].maxBytes));
            b.setTextColor(textColor);
        }

        final List<QrPages.Page>[] pages = new List[]{new ArrayList<>()};
        PageAdapter adapter = new PageAdapter();
        pager.setAdapter(adapter);

        Runnable describe = () -> {
            int position = pager.getCurrentItem();
            List<QrPages.Page> ps = pages[0];
            if (position < 0 || position >= ps.size()) return;
            QrPages.Page page = ps.get(position);
            itemLine.setText(context.getString(R.string.qr_item_line, page.item + 1, page.itemCount, page.label));
            if (page.partCount > 1) {
                partLine.setVisibility(View.VISIBLE);
                partLine.setText(context.getString(R.string.qr_part_line, page.part + 1, page.partCount));
            } else {
                partLine.setVisibility(View.GONE);
            }
            indicator.setText(context.getString(R.string.qr_code_line, position + 1, ps.size()));
        };

        java.util.function.Consumer<QrPages.Density> apply = density -> {
            List<QrPages.Page> ps = QrPages.itemPages(items.list(), headerJson, density.maxBytes);
            pages[0] = ps;
            adapter.setPages(ps);
            summary.setText(context.getString(R.string.qr_items_summary, items.list().size(), ps.size()));
            boolean split = false;
            for (QrPages.Page p : ps) if (p.partCount > 1) { split = true; break; }
            warning.setVisibility(unencrypted && split ? View.VISIBLE : View.GONE);
            pager.setCurrentItem(0, false);
            describe.run();
        };

        QrPages.Density initial = density(context);
        densityGroup.check(ids[initial.ordinal()]);
        apply.accept(initial);
        densityGroup.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < ids.length; i++) {
                if (ids[i] == checkedId) {
                    saveDensity(context, densities[i]);
                    apply.accept(densities[i]);
                }
            }
        });
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                describe.run();
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(view)
                .setPositiveButton(android.R.string.ok, (d, w) -> d.dismiss())
                .setNeutralButton(R.string.save, (d, w) -> {
                    List<Bitmap> bitmaps = new ArrayList<>();
                    for (QrPages.Page p : pages[0]) {
                        Bitmap b = QRCodeGenerator.makeBitmap(p.text);
                        if (b != null) bitmaps.add(b);
                    }
                    QRCodeGenerator.saveQRCodes(context, bitmaps, QrPages.fileNames(pages[0], fileBase));
                })
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(textColor);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(textColor);
    }

    /** Draws each code when its page is shown: a long backup has many. */
    private static final class PageAdapter extends RecyclerView.Adapter<PageAdapter.Holder> {
        private List<QrPages.Page> pages = new ArrayList<>();

        @SuppressWarnings("NotifyDataSetChanged")
        void setPages(List<QrPages.Page> pages) {
            this.pages = pages;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_qr_display, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.image.setImageBitmap(QRCodeGenerator.makeBitmap(pages.get(position).text));
        }

        @Override
        public int getItemCount() {
            return pages.size();
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ImageView image;

            Holder(@NonNull View v) {
                super(v);
                image = v.findViewById(R.id.qrImageView);
            }
        }
    }
}
