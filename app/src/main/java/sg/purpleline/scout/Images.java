package sg.purpleline.scout;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class Images {
    /** Long edge sent to Gemini. Large enough for small listing text, small enough to upload quickly. */
    static final int UPLOAD_EDGE = 1600;

    private Images() {
    }

    static Bitmap decode(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth < 1 || options.outHeight < 1) throw new IOException("Invalid image");
        options.inSampleSize = 1;
        int longEdge = Math.max(options.outWidth, options.outHeight);
        while (longEdge / options.inSampleSize > UPLOAD_EDGE * 2) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try (InputStream input = resolver.openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            if (bitmap == null) throw new IOException("Unreadable image");
            return fit(bitmap, UPLOAD_EDGE);
        }
    }

    static Bitmap fit(Bitmap bitmap, int maxEdge) {
        int edge = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (edge <= maxEdge) return bitmap;
        float ratio = (float) maxEdge / edge;
        return Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * ratio)),
                Math.max(1, Math.round(bitmap.getHeight() * ratio)), true);
    }

    static byte[] jpeg(Bitmap bitmap, int quality) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, bytes);
        return bytes.toByteArray();
    }

    /** True when the frame is almost all black, which is what apps that block screen capture produce. */
    static boolean looksBlank(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        for (int y = 1; y < 12; y++) {
            for (int x = 1; x < 12; x++) {
                int pixel = bitmap.getPixel(width * x / 12, height * y / 12);
                if (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel) > 36) return false;
            }
        }
        return true;
    }
}
