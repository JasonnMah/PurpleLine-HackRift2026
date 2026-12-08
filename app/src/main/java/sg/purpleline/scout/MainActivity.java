package sg.purpleline.scout;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Setup screen: turn the pill on, save a family contact, and check screenshots or practice examples. */
public final class MainActivity extends Activity {
    private static final int PICK_SCREENSHOT = 1;
    private static final int SCREEN_CAPTURE = 2;
    private static final int NOTIFICATIONS = 3;
    private static final int PICK_CONTACT = 4;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private ScamAnalyzer analyzer;
    private Speaker speaker;

    private FrameLayout root;
    private ResultLayer results;
    private TextView pillStatus;
    private Button pillButton;
    private Button scrollButton;
    private EditText familyNameField;
    private EditText familyPhoneField;
    private boolean waitingForOverlayPermission;
    private Bitmap lastShot;
    private int checkId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        analyzer = new ScamAnalyzer(this);
        speaker = new Speaker(this);
        if (!PillService.running) FamilyShare.clear(this);
        buildScreen();
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingForOverlayPermission && Settings.canDrawOverlays(this)) {
            waitingForOverlayPermission = false;
            startPill();
        }
        // The service updates its flag right after it starts, so check again shortly.
        refreshPillStatus();
        main.postDelayed(this::refreshPillStatus, 600);
    }

    private void buildScreen() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.PAPER);
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        page.setPadding(pad, Ui.dp(this, 28), pad, Ui.dp(this, 32));
        scroll.addView(page);
        root.addView(scroll);
        setContentView(root);

        page.addView(Ui.text(this, "Scout", 34, Ui.PURPLE, true));
        page.addView(Ui.text(this, "Check for scams and fraud", 21, Ui.INK, true), Ui.fullWidth(this, 2));
        page.addView(Ui.text(this, "Unsure about a message, giveaway link, listing or payment request? "
                + "Tap the purple Check pill to check what’s visible. Scroll to check details farther down.", 19, Ui.MUTED, false),
                Ui.fullWidth(this, 10));

        LinearLayout pillCard = section(page, "1. Turn on the Check pill");
        pillStatus = Ui.text(this, "", 19, Ui.INK, false);
        pillCard.addView(pillStatus, Ui.fullWidth(this, 6));
        pillButton = Ui.button(this, "", true);
        pillButton.setOnClickListener(view -> {
            if (PillService.running) {
                PillService.stop(this);
                main.postDelayed(this::refreshPillStatus, 300);
            } else {
                startPill();
            }
        });
        pillCard.addView(pillButton, Ui.fullWidth(this, 12));
        Button shopee = Ui.button(this, "Open Shopee", false);
        shopee.setOnClickListener(view -> openShopee());
        pillCard.addView(shopee, Ui.fullWidth(this, 10));
        scrollButton = Ui.button(this, "Set up Shopee scrolling", false);
        scrollButton.setOnClickListener(view -> openScrollingSettings());
        pillCard.addView(scrollButton, Ui.fullWidth(this, 10));

        LinearLayout family = section(page, "2. Who should check with you?");
        family.addView(Ui.text(this, "Scout can send a warning and the screenshot to this person on WhatsApp.",
                18, Ui.MUTED, false), Ui.fullWidth(this, 4));
        Button contact = Ui.button(this, "Choose from contacts", false);
        contact.setOnClickListener(view -> pickContact());
        family.addView(contact, Ui.fullWidth(this, 12));

        familyNameField = field("Name, for example Mei Ling",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        familyNameField.setText(FamilyShare.name(this));
        family.addView(familyNameField, Ui.fullWidth(this, 12));
        familyPhoneField = field("Mobile number, for example 9123 4567", InputType.TYPE_CLASS_PHONE);
        familyPhoneField.setText(FamilyShare.phone(this));
        family.addView(familyPhoneField, Ui.fullWidth(this, 10));
        Button save = Ui.button(this, "Save", false);
        save.setOnClickListener(view -> {
            String number = familyPhoneField.getText().toString();
            if (!number.trim().isEmpty() && FamilyMessage.whatsAppNumber(number).isEmpty()) {
                Toast.makeText(this, "Check the mobile number. Use 8 digits, or add the country code.", Toast.LENGTH_LONG).show();
                return;
            }
            FamilyShare.save(this, familyNameField.getText().toString(), number);
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        });
        family.addView(save, Ui.fullWidth(this, 10));

        LinearLayout practice = section(page, "3. Practise or check a screenshot");
        for (int i = 0; i < DemoSamples.TITLES.length; i++) {
            int which = i;
            Button sample = Ui.button(this, DemoSamples.TITLES[i], false);
            sample.setOnClickListener(view -> check(DemoSamples.render(which)));
            practice.addView(sample, Ui.fullWidth(this, i == 0 ? 4 : 10));
        }
        Button pick = Ui.button(this, "Choose a screenshot", false);
        pick.setOnClickListener(view -> pickScreenshot());
        practice.addView(pick, Ui.fullWidth(this, 10));

        String ai = ScamAnalyzer.hasAiKey()
                ? "AI check is on (" + BuildConfig.GEMINI_MODEL + ")."
                : "AI check is off, so Scout only does a basic check. Add GEMINI_API_KEY to .env and rebuild.";
        page.addView(Ui.text(this, ai + "\n\nWhen you tap Check, Scout sends a picture of your screen to Google's "
                + "Gemini AI. Don't tap it on screens that show card numbers, passwords or OTPs.\n\n"
                + "Scout checks what's visible. Verify unexpected messages or payment requests independently.",
                15, Ui.MUTED, false), Ui.fullWidth(this, 24));

        results = new ResultLayer(this);
        results.setVisibility(View.GONE);
        root.addView(results, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private LinearLayout section(LinearLayout page, String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.outlined(this, Ui.SURFACE, Ui.LINE, 20));
        int pad = Ui.dp(this, 16);
        card.setPadding(pad, pad, pad, pad);
        card.addView(Ui.text(this, title, 22, Ui.INK, true));
        page.addView(card, Ui.fullWidth(this, 20));
        return card;
    }

    private EditText field(String hint, int type) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(type);
        field.setTextSize(20);
        field.setTextColor(Ui.INK);
        field.setHintTextColor(Ui.MUTED);
        field.setSingleLine(true);
        field.setMinHeight(Ui.dp(this, 60));
        int pad = Ui.dp(this, 14);
        field.setPadding(pad, 0, pad, 0);
        field.setBackground(Ui.outlined(this, Ui.SURFACE, Ui.LINE, 14));
        return field;
    }

    private void refreshPillStatus() {
        if (scrollButton != null) {
            scrollButton.setText(ShopeeScrollService.active() == null
                    ? "Set up Shopee scrolling" : "Manage Shopee scrolling");
        }
        if (isDestroyed()) return;
        boolean on = PillService.running;
        pillStatus.setText(on
                ? "The pill is on. Open the message or listing, then tap Check."
                : "The pill is off. Turn it on, then open Shopee, Carousell or WhatsApp.");
        pillButton.setText(on ? "Turn off the Check pill" : "Turn on the Check pill");
    }

    private void openScrollingSettings() {
        new AlertDialog.Builder(this)
                .setTitle("Scroll during Shopee checks")
                .setMessage("If you enable Scout Shopee scrolling in Android settings, Scout will look for "
                        + "listing controls in Shopee Singapore when you tap Check. It can scroll down twice "
                        + "and send up to three screenshots to Gemini for the check. The listing may stay scrolled. "
                        + "You can turn this off anytime in Android settings.")
                .setPositiveButton("Open settings", (dialog, button) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (ActivityNotFoundException error) {
                        Toast.makeText(this, "Accessibility settings are unavailable on this device.", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // Turning the pill on takes three Android permissions, asked one at a time.
    private void startPill() {
        if (!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Allow Scout to show the pill")
                    .setMessage("On the next screen, find Scout and switch on \"Display over other apps\". Then come back here.")
                    .setPositiveButton("Continue", (dialog, which) -> {
                        waitingForOverlayPermission = true;
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                        } catch (ActivityNotFoundException error) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                        }
                    })
                    .setNegativeButton("Not now", null)
                    .show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("asked_notifications", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked_notifications", true).apply();
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, NOTIFICATIONS);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Let Scout see your screen")
                .setMessage("Scout captures the screen only when you tap Check. Shopee scrolling can capture up to three views. "
                        + "If Android asks, choose \"Entire screen\", then tap Start.")
                .setPositiveButton("Continue", (dialog, which) -> requestScreenCapture())
                .setNegativeButton("Not now", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private void requestScreenCapture() {
        MediaProjectionManager projection = getSystemService(MediaProjectionManager.class);
        Intent consent = Build.VERSION.SDK_INT >= 34
                ? projection.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : projection.createScreenCaptureIntent();
        startActivityForResult(consent, SCREEN_CAPTURE);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == NOTIFICATIONS) startPill();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SCREEN_CAPTURE) {
            if (result != RESULT_OK || data == null) {
                Toast.makeText(this, "The pill needs to see the screen to check it. Try again when you're ready.", Toast.LENGTH_LONG).show();
                return;
            }
            startForegroundService(new Intent(this, PillService.class)
                    .setAction(PillService.ACTION_START)
                    .putExtra(PillService.EXTRA_RESULT_CODE, result)
                    .putExtra(PillService.EXTRA_PROJECTION, data));
            Toast.makeText(this, "The Check pill is on.", Toast.LENGTH_SHORT).show();
            main.postDelayed(this::refreshPillStatus, 600);
        } else if (request == PICK_CONTACT && result == RESULT_OK) {
            fillFamilyContact(data == null ? null : data.getData());
        } else if (request == PICK_SCREENSHOT && result == RESULT_OK && data != null && data.getData() != null) {
            checkUri(data.getData());
        }
    }

    @SuppressWarnings("deprecation")
    private void handleShare(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        Uri uri = Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                : intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri != null) checkUri(uri);
    }

    @SuppressWarnings("deprecation")
    private void pickContact() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE), PICK_CONTACT);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "The contacts picker is unavailable. Enter the mobile number below.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void fillFamilyContact(Uri uri) {
        if (uri != null && "content".equals(uri.getScheme())) {
            String[] columns = { Phone.DISPLAY_NAME, Phone.NUMBER };
            try (Cursor contact = getContentResolver().query(uri, columns, null, null, null)) {
                if (contact != null && contact.moveToFirst()) {
                    String name = contact.getString(contact.getColumnIndexOrThrow(Phone.DISPLAY_NAME));
                    String number = contact.getString(contact.getColumnIndexOrThrow(Phone.NUMBER));
                    if (number != null && !number.trim().isEmpty()) {
                        familyNameField.setText(name);
                        familyPhoneField.setText(number.trim());
                        Toast.makeText(this, "Contact selected. Tap Save to confirm.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
            } catch (IllegalArgumentException | SecurityException error) {
                // Some pickers can return an entry the app can no longer access.
            }
        }
        Toast.makeText(this, "Scout couldn't read that number. Choose another contact or enter it below.",
                Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private void pickScreenshot() {
        Intent picker = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(picker, PICK_SCREENSHOT);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "No photo picker found. Share a screenshot to Scout instead.", Toast.LENGTH_LONG).show();
        }
    }

    private void checkUri(Uri uri) {
        if (!"content".equals(uri.getScheme())) {
            Toast.makeText(this, "Share or choose a picture from your phone.", Toast.LENGTH_LONG).show();
            return;
        }
        int id = ++checkId;
        showLoading();
        worker.execute(() -> {
            try {
                Bitmap bitmap = Images.decode(getContentResolver(), uri);
                runCheck(id, bitmap);
            } catch (IOException | RuntimeException error) {
                main.post(() -> {
                    if (id == checkId && !isDestroyed()) {
                        showVerdict(null, Verdict.cannotCheck("Scout couldn't open this picture",
                                "Choose another screenshot and try again."));
                    }
                });
            }
        });
    }

    private void check(Bitmap screen) {
        int id = ++checkId;
        showLoading();
        worker.execute(() -> runCheck(id, screen));
    }

    private void runCheck(int id, Bitmap screen) {
        Verdict verdict = analyzer.analyze(screen);
        main.post(() -> {
            if (id == checkId && !isDestroyed()) showVerdict(screen, verdict);
        });
    }

    private void showLoading() {
        speaker.stop();
        results.setVisibility(View.VISIBLE);
        results.show(VerdictPanel.loading(this, "Checking this screen…", this::closeResults), this::closeResults);
    }

    private void showVerdict(Bitmap screen, Verdict verdict) {
        lastShot = screen;
        results.setVisibility(View.VISIBLE);
        results.show(VerdictPanel.verdict(this, verdict, FamilyShare.name(this), new VerdictPanel.Actions() {
            @Override
            public void onReadAgain() {
                speaker.speak(verdict.spokenText());
            }

            @Override
            public void onAskFamily() {
                FamilyShare.send(MainActivity.this, lastShot, verdict);
            }

            @Override
            public void onClose() {
                closeResults();
            }
        }, worker, null), this::closeResults);
        if (!speaker.speak(verdict.spokenText())) {
            Toast.makeText(this, "This phone can't read text aloud.", Toast.LENGTH_SHORT).show();
        }
    }

    private void closeResults() {
        checkId++;
        speaker.stop();
        results.removeAllViews();
        results.setVisibility(View.GONE);
    }

    private void openShopee() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(ShopeeScrollService.SHOPEE);
        if (launch == null) {
            Toast.makeText(this, "Shopee isn't on this phone. You can still use the practice examples.", Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(launch);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (results.getVisibility() == View.VISIBLE) closeResults();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        analyzer.close();
        speaker.shutdown();
        super.onDestroy();
    }
}
