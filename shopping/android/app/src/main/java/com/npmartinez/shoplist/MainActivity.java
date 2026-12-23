package com.npmartinez.shoplist;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.WebView;
import androidx.exifinterface.media.ExifInterface;
import com.getcapacitor.BridgeActivity;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.json.JSONObject;

// Handles Share -> Shopping List: a recipe link goes to the page's onShared(),
// an image (screenshot of an ingredient list) goes to onSharedImage() for text recognition.
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction()) || getBridge() == null) return;
        String type = intent.getType();
        if (type != null && type.startsWith("image/")) {
            Uri uri = streamUri(intent);
            if (uri == null) return;
            new Thread(() -> {
                String b64 = loadImage(uri);
                if (b64 != null) runOnUiThread(() -> deliver("onSharedImage", b64));
            }).start();
            return;
        }
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text != null) deliver("onShared", text);
    }

    @SuppressWarnings("deprecation")
    private Uri streamUri(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        return intent.getParcelableExtra(Intent.EXTRA_STREAM);
    }

    // Downscale to at most 2000 px on the long side, apply EXIF rotation, return JPEG as base64.
    private String loadImage(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, bounds); }
            int longSide = Math.max(bounds.outWidth, bounds.outHeight), sample = 1;
            while (longSide / (sample * 2) >= 2000) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) { bmp = BitmapFactory.decodeStream(in, null, opts); }
            if (bmp == null) return null;
            int rot = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                rot = o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            } catch (Exception ignored) { }
            float scale = Math.min(1f, 2000f / Math.max(bmp.getWidth(), bmp.getHeight()));
            if (rot != 0 || scale < 1f) {
                Matrix m = new Matrix();
                m.postScale(scale, scale);
                m.postRotate(rot);
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private void deliver(String fn, String payload) {
        final WebView wv = getBridge().getWebView();
        final String js = "(typeof window." + fn + "==='function'&&window.appReady)?(" + fn + "(" + JSONObject.quote(payload) + "),'ok'):'wait'";
        wv.post(new Runnable() {
            int tries = 0;
            @Override public void run() {
                wv.evaluateJavascript(js, v -> {
                    if (!"\"ok\"".equals(v) && tries++ < 60) wv.postDelayed(this, 250);
                });
            }
        });
    }
}
