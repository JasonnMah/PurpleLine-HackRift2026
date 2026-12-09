package sg.purpleline.scout;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the floating Check pill on screen over other apps and captures the evidence for a check.
 */
public final class PillService extends Service {
    static final String ACTION_START = "sg.purpleline.scout.START_PILL";
    static final String ACTION_STOP = "sg.purpleline.scout.STOP_PILL";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_PROJECTION = "projection";

    private static final String TAG = "ScoutPill";
    private static final String CHANNEL = "pill";
    private static final int NOTIFICATION_ID = 7;
    private static final int CAPTURE_EDGE = 1600;
    private static final long HIDE_SETTLE_MS = 300;
    private static final long SCROLL_SETTLE_MS = 650;
    private static final long SCROLL_RETRY_MS = 150;
    private static final int MAX_SCROLL_RETRIES = 4;
    private static final int MAX_CHECK_SCREENS = 3;

    static volatile boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object frameLock = new Object();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private WindowManager windows;
    private TextView pill;
    private WindowManager.LayoutParams pillParams;
    private ResultLayer sheet;
    private boolean sheetShown;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread captureThread;
    private Image latestFrame;
    private long latestFrameAt;

    private ScamAnalyzer analyzer;
    private Speaker speaker;
    private boolean busy;
    private int checkId;
    private Bitmap lastShot;
    private Verdict lastVerdict;
    private ListingCapture pendingListing;

    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            main.post(() -> {
                Toast.makeText(PillService.this, "Scout pill stopped. Open Scout to turn it on again.", Toast.LENGTH_LONG).show();
                stopSelf();
            });
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windows = getSystemService(WindowManager.class);
        analyzer = new ScamAnalyzer(this);
        speaker = new Speaker(this);
        captureThread = new HandlerThread("ScoutCapture");
        captureThread.start();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startInForeground();
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent consent = Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(EXTRA_PROJECTION, Intent.class)
                : intent.getParcelableExtra(EXTRA_PROJECTION);
        if (consent == null || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        releaseCapture();
        try {
            projection = getSystemService(MediaProjectionManager.class).getMediaProjection(resultCode, consent);
        } catch (RuntimeException error) {
            Log.e(TAG, "Screen capture permission was refused", error);
        }
        if (projection == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        projection.registerCallback(projectionCallback, main);
        startCapture();
        showPill();
        running = true;
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Scout pill", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, PillService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_check_lens)
                .setContentTitle("Scout pill is on")
                .setContentText("Tap the purple Check pill to check a listing or chat.")
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Turn off", stop).build())
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    @SuppressWarnings("deprecation")
    private void startCapture() {
        int width;
        int height;
        if (Build.VERSION.SDK_INT >= 30) {
            Rect bounds = windows.getMaximumWindowMetrics().getBounds();
            width = bounds.width();
            height = bounds.height();
        } else {
            DisplayMetrics real = new DisplayMetrics();
            windows.getDefaultDisplay().getRealMetrics(real);
            width = real.widthPixels;
            height = real.heightPixels;
        }
        float scale = Math.min(1f, (float) CAPTURE_EDGE / Math.max(width, height));
        width = Math.max(1, Math.round(width * scale));
        height = Math.max(1, Math.round(height * scale));
        Handler captureHandler = new Handler(captureThread.getLooper());
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);
        reader.setOnImageAvailableListener(source -> {
            Image frame;
            try {
                frame = source.acquireLatestImage();
            } catch (IllegalStateException error) {
                return;
            }
            if (frame == null) return;
            synchronized (frameLock) {
                if (latestFrame != null) latestFrame.close();
                latestFrame = frame;
                latestFrameAt = SystemClock.uptimeMillis();
            }
        }, captureHandler);
        display = projection.createVirtualDisplay("ScoutCapture", width, height,
                getResources().getDisplayMetrics().densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.getSurface(), null, captureHandler);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showPill() {
        if (pill != null) {
            pill.setVisibility(View.VISIBLE);
            return;
        }
        pill = new TextView(this);
        pill.setText("Check");
        pill.setTextColor(Color.WHITE);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        pill.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        pill.setGravity(Gravity.CENTER);
        pill.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_check_lens, 0, 0, 0);
        pill.setCompoundDrawablePadding(Ui.dp(this, 6));
        int padH = Ui.dp(this, 18);
        pill.setPadding(padH, 0, padH + Ui.dp(this, 4), 0);
        pill.setMinHeight(Ui.dp(this, 60));
        pill.setBackground(Ui.outlined(this, Ui.PURPLE, Color.WHITE, 30));
        pill.setElevation(Ui.dp(this, 8));
        pill.setContentDescription("Check this screen for scams. Drag to move.");

        pillParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        pillParams.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        pillParams.x = metrics.widthPixels - Ui.dp(this, 150);
        pillParams.y = Math.round(metrics.heightPixels * 0.62f);

        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        pill.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;
            private boolean dragged;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = pillParams.x;
                        startY = pillParams.y;
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!dragged && Math.hypot(dx, dy) < slop) return true;
                        dragged = true;
                        pillParams.x = Math.round(startX + dx);
                        pillParams.y = Math.round(startY + dy);
                        windows.updateViewLayout(pill, pillParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragged) snapToEdge();
                        else view.performClick();
                        return true;
                    default:
                        return false;
                }
            }
        });
        pill.setOnClickListener(view -> checkScreen());
        windows.addView(pill, pillParams);
    }

    private void snapToEdge() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int margin = Ui.dp(this, 8);
        int width = pill.getWidth();
        pillParams.x = pillParams.x + width / 2 < metrics.widthPixels / 2 ? margin : metrics.widthPixels - width - margin;
        pillParams.y = Math.max(Ui.dp(this, 24), Math.min(metrics.heightPixels - pill.getHeight() - Ui.dp(this, 24), pillParams.y));
        windows.updateViewLayout(pill, pillParams);
    }

    private void checkScreen() {
        if (busy) return;
        busy = true;
        speaker.stop();
        pill.setVisibility(View.INVISIBLE);
        int id = ++checkId;
        long hiddenAt = SystemClock.uptimeMillis();
        main.postDelayed(() -> grabFrame(id, hiddenAt, 0), HIDE_SETTLE_MS);
    }

    private void grabFrame(int id, long hiddenAt, int attempt) {
        if (id != checkId) return;
        // Use a frame drawn after the pill was hidden, so the pill isn't in the picture.
        Bitmap shot = frameSince(hiddenAt);
        boolean fresh = shot != null;
        if (shot == null && attempt < 4) {
            main.postDelayed(() -> grabFrame(id, hiddenAt, attempt + 1), 150);
            return;
        }
        if (shot == null) shot = frameSince(0);
        if (shot == null) {
            pendingListing = null;
            showVerdict(null, Verdict.cannotCheck("Scout couldn't see the screen",
                    "Scout didn't get a picture of the screen. Turn the pill off and on again in Scout."));
            return;
        }
        ListingCapture followUp = pendingListing;
        pendingListing = null;
        List<Bitmap> screens = new ArrayList<>(MAX_CHECK_SCREENS);
        screens.add(shot);
        if (followUp != null) {
            analyzeFrames(id, screens, followUp);
            return;
        }
        ShopeeScrollService scroll = ShopeeScrollService.active();
        int window = fresh && scroll != null && !Images.looksBlank(shot) && analyzer.hasAiService()
                ? scroll.listingWindow() : ShopeeScrollService.NO_WINDOW;
        if (window == ShopeeScrollService.NO_WINDOW) analyzeFrames(id, screens, null);
        else captureNextScreen(id, screens, scroll, window);
    }

    private Bitmap frameSince(long earliest) {
        synchronized (frameLock) {
            return latestFrame != null && latestFrameAt >= earliest ? toBitmap(latestFrame) : null;
        }
    }

    private void captureNextScreen(int id, List<Bitmap> screens, ShopeeScrollService scroll, int window) {
        long start = SystemClock.uptimeMillis();
        if (screens.size() == MAX_CHECK_SCREENS || !scroll.scrollDown(window)) {
            analyzeFrames(id, screens, null);
            return;
        }
        main.postDelayed(() -> grabScrolledFrame(id, screens, scroll, window, start, 0), SCROLL_SETTLE_MS);
    }

    private void grabScrolledFrame(int id, List<Bitmap> screens, ShopeeScrollService scroll, int window,
                                   long start, int attempt) {
        if (id != checkId) return;
        if (!scroll.isCurrentWindow(window)) {
            analyzeFrames(id, screens, null);
            return;
        }
        Bitmap next = scroll.sawScroll(window, start) ? frameSince(start) : null;
        if (next != null && !Images.looksBlank(next) && !next.sameAs(screens.get(screens.size() - 1))) {
            screens.add(next);
            captureNextScreen(id, screens, scroll, window);
            return;
        }
        if (next != null) next.recycle();
        if (attempt < MAX_SCROLL_RETRIES) {
            main.postDelayed(() -> grabScrolledFrame(id, screens, scroll, window, start, attempt + 1), SCROLL_RETRY_MS);
        } else {
            analyzeFrames(id, screens, null);
        }
    }

    private void analyzeFrames(int id, List<Bitmap> screens, ListingCapture followUp) {
        Bitmap first = screens.get(0);
        String loading = screens.size() == 1 ? "Checking this screen…" : "Checking " + screens.size() + " views of this listing…";
        if (followUp != null) loading = "Reading the shop screenshot…";
        showSheet(VerdictPanel.loading(this, loading, this::closeSheet));
        worker.execute(() -> {
            try {
                Verdict verdict = analyzer.analyze(screens);
                main.post(() -> {
                    if (id == checkId && sheetShown) finishCheck(first, verdict, followUp);
                });
            } finally {
                for (int i = 1; i < screens.size(); i++) screens.get(i).recycle();
            }
        });
    }

    private static Bitmap toBitmap(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int width = image.getWidth();
        int height = image.getHeight();
        int pixelStride = plane.getPixelStride();
        int rowPadding = plane.getRowStride() - pixelStride * width;
        Bitmap padded = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888);
        buffer.rewind();
        padded.copyPixelsFromBuffer(buffer);
        if (padded.getWidth() == width) return padded;
        Bitmap cropped = Bitmap.createBitmap(padded, 0, 0, width, height);
        padded.recycle();
        return cropped;
    }

    private void finishCheck(Bitmap shot, Verdict verdict, ListingCapture first) {
        if (first == null) {
            showVerdict(shot, verdict);
            return;
        }
        ListingCapture next = verdict.listingCapture;
        switch (first.match(next)) {
            case LINKED:
                showCombinedCheck(shot, verdict, first, next, false);
                break;
            case CONFIRM_SELLER:
                if (verdict.level == Verdict.Level.RED) {
                    showSeparateCheck(shot, verdict, "Scout could not match the two screenshots. This check covers the latest view.");
                    break;
                }
                showSheet(VerdictPanel.confirmShopScreenshot(this, first, next,
                        () -> showCombinedCheck(shot, verdict, first, next, true),
                        () -> showSeparateCheck(shot, verdict, "This check covers the latest view.")));
                speaker.speak("Is this the seller on the first listing? " + first.evidence().item().title()
                        + ". The second screenshot shows " + next.evidence().seller() + ".");
                break;
            case DIFFERENT:
                showSeparateCheck(shot, verdict, "The screenshots show different listing details. This check covers the latest view.");
                break;
            case INCOMPLETE:
                showVerdict(shot, verdict.withSource(verdict.source,
                        "Scout needs a different view showing the seller name and shop details to combine the checks.",
                        verdict.latencyMs), verdict.level == Verdict.Level.RED ? null : () -> addShopScreenshot(first));
                break;
        }
    }

    private void showCombinedCheck(Bitmap shot, Verdict latest, ListingCapture first, ListingCapture next,
                                   boolean sellerConfirmed) {
        Verdict combined = VerdictParser.combineListingViews(first, next, sellerConfirmed);
        showVerdict(shot, combined.withSource(Verdict.Source.AI,
                "Combined two screenshots. Item details are from the first view, with shop evidence added from the second.",
                latest.latencyMs));
    }

    private void showSeparateCheck(Bitmap shot, Verdict verdict, String note) {
        showVerdict(shot, verdict.withSource(verdict.source, note, verdict.latencyMs));
    }

    private void addShopScreenshot(ListingCapture first) {
        closeSheet();
        pendingListing = first;
        Toast.makeText(this, "Show the seller name and shop rating for this listing, then tap Check again.",
                Toast.LENGTH_LONG).show();
    }

    private void showVerdict(Bitmap shot, Verdict verdict) {
        ListingCapture capture = verdict.listingCapture;
        Runnable add = verdict.level != Verdict.Level.RED && capture != null && capture.canStart()
                ? () -> addShopScreenshot(capture) : null;
        showVerdict(shot, verdict, add);
    }

    private void showVerdict(Bitmap shot, Verdict verdict, Runnable add) {
        lastShot = shot;
        lastVerdict = verdict;
        showSheet(VerdictPanel.verdict(this, verdict, FamilyShare.name(this), new VerdictPanel.Actions() {
            @Override
            public void onReadAgain() {
                speak(verdict);
            }

            @Override
            public void onAskFamily() {
                Bitmap screenshot = lastShot;
                Verdict current = lastVerdict;
                closeSheet();
                FamilyShare.send(PillService.this, screenshot, current);
            }

            @Override
            public void onClose() {
                closeSheet();
            }
        }, worker, add));
        speak(verdict);
    }

    private void speak(Verdict verdict) {
        if (!speaker.speak(verdict.spokenText())) {
            Toast.makeText(this, "This phone can't read text aloud.", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSheet(View content) {
        if (sheet == null) sheet = new ResultLayer(this);
        sheet.show(content, this::closeSheet);
        if (sheetShown) return;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT);
        windows.addView(sheet, params);
        sheetShown = true;
    }

    private void closeSheet() {
        checkId++;
        pendingListing = null;
        lastShot = null;
        lastVerdict = null;
        speaker.stop();
        if (sheetShown) {
            windows.removeView(sheet);
            sheet.removeAllViews();
            sheetShown = false;
        }
        busy = false;
        if (pill != null) pill.setVisibility(View.VISIBLE);
    }

    private void releaseCapture() {
        if (display != null) display.release();
        display = null;
        if (reader != null) reader.close();
        reader = null;
        synchronized (frameLock) {
            if (latestFrame != null) latestFrame.close();
            latestFrame = null;
        }
        if (projection != null) {
            projection.unregisterCallback(projectionCallback);
            projection.stop();
        }
        projection = null;
    }

    @Override
    public void onDestroy() {
        running = false;
        main.removeCallbacksAndMessages(null);
        if (sheetShown) windows.removeView(sheet);
        sheetShown = false;
        if (pill != null) windows.removeView(pill);
        pill = null;
        releaseCapture();
        worker.shutdownNow();
        analyzer.close();
        speaker.shutdown();
        captureThread.quitSafely();
        FamilyShare.clear(this);
        super.onDestroy();
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, PillService.class));
    }
}
