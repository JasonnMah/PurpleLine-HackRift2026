package sg.purpleline.scout;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String SCOUT_PAGE = "https://appassets.androidplatform.net/assets/scout/index.html";
    private static final String SHOPEE = "com.shopee.sg";
    private static final int PICK_SCREENSHOT = 1;
    private static final int MAX_IMAGE_EDGE = 1920;

    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();
    private final TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    private WebView webView;
    private Uri pendingScreenshot;
    private boolean ready;
    private int scanRequest;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pendingScreenshot = sharedScreenshot(getIntent());

        webView = new WebView(this);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.getSettings().setAllowFileAccess(false);
        webView.addJavascriptInterface(new AndroidBridge(), "ScoutAndroid");
        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assets.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!SCOUT_PAGE.equals(url)) return;
                ready = true;
                if (pendingScreenshot != null) {
                    readScreenshot(pendingScreenshot);
                    pendingScreenshot = null;
                }
            }
        });
        setContentView(webView);
        webView.loadUrl(SCOUT_PAGE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Uri screenshot = sharedScreenshot(intent);
        if (screenshot == null) return;
        if (ready) readScreenshot(screenshot);
        else pendingScreenshot = screenshot;
    }

    @SuppressWarnings("deprecation")
    private static Uri sharedScreenshot(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return null;
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        }
        return intent.getParcelableExtra(Intent.EXTRA_STREAM);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_SCREENSHOT && result == RESULT_OK && data != null && data.getData() != null) {
            readScreenshot(data.getData());
        }
    }

    private void readScreenshot(Uri uri) {
        if (!"content".equals(uri.getScheme())) {
            showError("Share or choose an image from your phone.");
            return;
        }
        int request = ++scanRequest;
        webView.evaluateJavascript("window.scoutNative.imageLoading()", null);
        imageWorker.execute(() -> {
            try {
                Bitmap bitmap = decodeScreenshot(uri);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 84, bytes);
                String image = "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                runOnUiThread(() -> {
                    if (request != scanRequest || isDestroyed()) return;
                    recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener(task -> {
                        if (request != scanRequest || isDestroyed()) return;
                        if (!task.isSuccessful()) {
                            showError("Scout couldn't read this image. Try a clear screenshot of a Shopee listing.");
                            return;
                        }
                        showScreenshot(image, task.getResult(), bitmap.getWidth(), bitmap.getHeight());
                    });
                });
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (request == scanRequest && !isDestroyed()) {
                        showError("Scout couldn't open this screenshot. Choose another image.");
                    }
                });
            }
        });
    }

    private Bitmap decodeScreenshot(Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth < 1 || options.outHeight < 1) throw new IOException("Invalid image");
        options.inSampleSize = 1;
        int longEdge = Math.max(options.outWidth, options.outHeight);
        while (longEdge / options.inSampleSize > MAX_IMAGE_EDGE * 2) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            if (bitmap == null) throw new IOException("Unreadable image");
            int decodedEdge = Math.max(bitmap.getWidth(), bitmap.getHeight());
            if (decodedEdge <= MAX_IMAGE_EDGE) return bitmap;
            float ratio = (float) MAX_IMAGE_EDGE / decodedEdge;
            return Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * ratio)),
                    Math.max(1, Math.round(bitmap.getHeight() * ratio)), true);
        }
    }

    private void showScreenshot(String image, Text read, int width, int height) {
        JSONArray lines = new JSONArray();
        try {
            for (Text.TextBlock block : read.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect box = line.getBoundingBox();
                    if (box == null) continue;
                    lines.put(new JSONObject()
                            .put("text", line.getText())
                            .put("left", (double) box.left / width)
                            .put("top", (double) box.top / height)
                            .put("right", (double) box.right / width)
                            .put("bottom", (double) box.bottom / height));
                }
            }
        } catch (JSONException error) {
            showError("Scout couldn't prepare the screenshot. Try another image.");
            return;
        }
        webView.evaluateJavascript("window.scoutNative.imageReady(" + JSONObject.quote(image)
                + ", JSON.parse(" + JSONObject.quote(lines.toString()) + "))", null);
    }

    private void showError(String message) {
        webView.evaluateJavascript("window.scoutNative.showError(" + JSONObject.quote(message) + ")", null);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        webView.evaluateJavascript("window.scoutNative.back()", handled -> {
            if (!"true".equals(handled)) finish();
        });
    }

    @Override
    protected void onDestroy() {
        imageWorker.shutdownNow();
        recognizer.close();
        webView.removeJavascriptInterface("ScoutAndroid");
        webView.destroy();
        super.onDestroy();
    }

    private final class AndroidBridge {
        @JavascriptInterface
        public void openShopee() {
            runOnUiThread(() -> {
                Intent launch = getPackageManager().getLaunchIntentForPackage(SHOPEE);
                if (launch == null) {
                    showError("Shopee Singapore isn't available on this phone. You can still try the demo.");
                    return;
                }
                try {
                    startActivity(launch);
                } catch (ActivityNotFoundException error) {
                    showError("Shopee couldn't open. You can still try the demo.");
                }
            });
        }

        @JavascriptInterface
        @SuppressWarnings("deprecation")
        public void pickScreenshot() {
            runOnUiThread(() -> {
                Intent picker = new Intent(Intent.ACTION_GET_CONTENT)
                        .setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(picker, PICK_SCREENSHOT);
                } catch (ActivityNotFoundException error) {
                    showError("An image picker isn't available. Share a screenshot to Scout instead.");
                }
            });
        }
    }
}
