package com.fc.safe.utils;

import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.widget.TextView;
import androidx.viewpager2.widget.ViewPager2;

import com.fc.safe.R;
import com.fc.safe.qr.QRPagerAdapter;
import com.google.zxing.common.BitMatrix;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import com.fc.safe.utils.ToastUtils;

/**
 * Utility class for generating and displaying QR codes.
 * This class can be used across multiple activities to avoid code duplication.
 */
public class QRCodeGenerator {

    /** Bytes per code for plain content; the same 400 as Safe for Mac and iOS. */
    public static final int DEFAULT_CAPACITY = 400;

    /** Pixel side the codes are drawn toward. */
    private static final int IMAGE_SIDE = 461;

    /**
     * Generates QR codes from the given content and displays them in a dialog.
     *
     * @param context The context to use for creating the dialog
     * @param content The content to encode in the QR code
     */
    public static void generateAndShowQRCode(Context context, String content) {
        List<Bitmap> qrBitmaps = generateQRBitmaps(content);

        if (!qrBitmaps.isEmpty()) {
            showQRDialog(context, qrBitmaps);
        } else {
            ToastUtils.showError(context, context.getString(R.string.error_creating_qr));
        }
    }

    /**
     * QR code bitmaps for {@code content}: one, or several when it is longer
     * than {@link #DEFAULT_CAPACITY} bytes, cut between characters only.
     * Scanning appends each code, so the parts join back into the content.
     */
    public static List<Bitmap> generateQRBitmaps(String content) {
        List<Bitmap> qrBitmaps = new ArrayList<>();
        for (String chunk : QrPages.split(content, DEFAULT_CAPACITY)) {
            Bitmap bitmap = makeBitmap(chunk);
            if (bitmap == null) return new ArrayList<>();
            qrBitmaps.add(bitmap);
        }
        return qrBitmaps;
    }

    /** One code, checked to read back with ZXing (see {@link QrPages#encode}), or null. */
    public static Bitmap makeBitmap(String text) {
        BitMatrix matrix = QrPages.encode(text);
        return matrix == null ? null : createBitmapFromBitMatrix(matrix);
    }

    /**
     * Converts a BitMatrix to a Bitmap.
     * 
     * @param bitMatrix The BitMatrix to convert
     * @return A Bitmap representation of the BitMatrix
     */
    private static Bitmap createBitmapFromBitMatrix(BitMatrix bitMatrix) {
        // One cell per module from the encoder; whole pixels per module here,
        // so the modules stay crisp.
        int scale = Math.max(1, IMAGE_SIDE / bitMatrix.getWidth());
        int width = bitMatrix.getWidth() * scale;
        int height = bitMatrix.getHeight() * scale;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int offset = y * width;
            for (int x = 0; x < width; x++) {
                pixels[offset + x] = bitMatrix.get(x / scale, y / scale) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    /**
     * Shows a dialog with the QR code bitmaps.
     * 
     * @param context The context to use for creating the dialog
     * @param qrBitmaps The QR code bitmaps to display
     */
    public static void showQRDialog(Context context, List<Bitmap> qrBitmaps) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        View dialogView = View.inflate(context, R.layout.dialog_qr_display, null);
        
        ViewPager2 viewPager = dialogView.findViewById(R.id.qrViewPager);
        TextView pageIndicator = dialogView.findViewById(R.id.pageIndicator);
        
        viewPager.setOffscreenPageLimit(1);
        viewPager.setUserInputEnabled(true);
        
        QRPagerAdapter adapter = new QRPagerAdapter(qrBitmaps);
        viewPager.setAdapter(adapter);
        
        // Get the text color based on the current theme
        int textColor;
        int nightModeFlags = context.getResources().getConfiguration().uiMode & 
                             Configuration.UI_MODE_NIGHT_MASK;
        if (nightModeFlags == Configuration.UI_MODE_NIGHT_YES) {
            // Night mode is active, use white text
            textColor = 0xFFFFFFFF;
        } else {
            // Day mode is active, use black text
            textColor = 0xFF000000;
        }
        
        if (qrBitmaps.size() > 1) {
            pageIndicator.setVisibility(View.VISIBLE);
            pageIndicator.setText(String.format("1/%d", qrBitmaps.size()));
            pageIndicator.setTextColor(textColor);
            
            viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override
                public void onPageSelected(int position) {
                    pageIndicator.setText(String.format("%d/%d", position + 1, qrBitmaps.size()));
                }
            });
        } else {
            pageIndicator.setVisibility(View.GONE);
        }
        
        builder.setView(dialogView)
               .setPositiveButton(android.R.string.ok, (dialog, which) -> dialog.dismiss())
               .setNeutralButton(R.string.save, (dialog, which) -> {
                   saveQRCodes(context, qrBitmaps);
               });
        
        AlertDialog dialog = builder.create();
        dialog.show();
        
        // Set the button text color
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(textColor);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(textColor);
    }

    /**
     * Saves the QR code bitmaps to the device's gallery.
     * 
     * @param context The context to use for saving the QR codes
     * @param qrBitmaps The QR code bitmaps to save
     */
    private static void saveQRCodes(Context context, List<Bitmap> qrBitmaps) {
        saveQRCodes(context, qrBitmaps, null);
    }

    /** As above, under the given file names when there are any. */
    public static void saveQRCodes(Context context, List<Bitmap> qrBitmaps, List<String> names) {
        int savedCount = 0;
        int index = 0;
        for (Bitmap bitmap : qrBitmaps) {
            String fileName = names != null && index < names.size()
                    ? names.get(index)
                    : "QR_" + System.currentTimeMillis() + "_" + index + ".png";

            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES);
            }

            Uri imageUri = context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (imageUri != null) {
                try (OutputStream out = context.getContentResolver().openOutputStream(imageUri)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    savedCount++;
                } catch (IOException e) {
                    // Continue with next image if one fails
                }
            }
            index++;
        }

        if (savedCount > 0) {
            ToastUtils.showInfo(context, context.getString(R.string.qr_saved_count, savedCount));
        } else {
            ToastUtils.showError(context, context.getString(R.string.error_saving_qr));
        }
    }
}
