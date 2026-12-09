package sg.purpleline.scout;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.RippleDrawable;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Switch;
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
    private Switch pillSwitch;
    private Switch scrollSwitch;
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
        int pad = Ui.dp(this, 16);
        page.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 24));
        scroll.addView(page);
        root.addView(scroll);
        setContentView(root);

        page.addView(homeHeader(), Ui.fullWidth(this, 0));

        LinearLayout controls = homeCard(Ui.PURPLE_PALE);
        controls.setPadding(pad, Ui.dp(this, 13), pad, Ui.dp(this, 4));
        controls.addView(homeHeading("Check controls", 21));
        pillSwitch = new Switch(this);
        controls.addView(switchRow("Floating Check", "Show over other apps", pillSwitch, () -> {
            if (PillService.running) {
                PillService.stop(this);
                main.postDelayed(this::refreshPillStatus, 300);
            } else {
                startPill();
            }
        }), Ui.fullWidth(this, 3));
        if (BuildConfig.SCOUT_AUTO_SCROLL) {
            addDivider(controls);
            scrollSwitch = new Switch(this);
            controls.addView(switchRow("Auto-scroll screenshots", "Shopee only · up to 3 views", scrollSwitch,
                    this::openScrollingSettings), Ui.fullWidth(this, 0));
        }
        page.addView(controls, Ui.fullWidth(this, 12));

        LinearLayout upload = homeCard(Ui.SURFACE);
        upload.addView(homeAction("Upload screenshot", "Choose from your photos", R.drawable.ic_home_photo,
                this::pickScreenshot), Ui.fullWidth(this, 0));
        page.addView(upload, Ui.fullWidth(this, 12));

        LinearLayout family = homeCard(Ui.SURFACE);
        family.addView(homeAction("Trusted contact", "Choose from contacts", R.drawable.ic_home_contact,
                this::pickContact), Ui.fullWidth(this, 0));
        addDivider(family);
        familyNameField = field("Mei Ling",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        familyNameField.setText(FamilyShare.name(this));
        addField(family, "Contact name", familyNameField);
        familyPhoneField = field("+65 9123 4567", InputType.TYPE_CLASS_PHONE);
        familyPhoneField.setText(FamilyShare.phone(this));
        addField(family, "Phone number", familyPhoneField);
        Button save = Ui.button(this, "Save contact", false);
        save.setTextSize(16);
        save.setMinHeight(Ui.dp(this, 48));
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
        family.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 13), Ui.dp(this, 12));
        page.addView(family, Ui.fullWidth(this, 12));

        refreshPillStatus();
        results = new ResultLayer(this);
        results.setVisibility(View.GONE);
        root.addView(results, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private LinearLayout homeHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_scout);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        title.setMarginStart(Ui.dp(this, 10));
        header.addView(homeHeading("Scout", 30), title);
        Button more = Ui.button(this, "⋮", false);
        more.setTextSize(24);
        more.setMinHeight(Ui.dp(this, 48));
        more.setMinimumHeight(Ui.dp(this, 48));
        more.setMinWidth(Ui.dp(this, 48));
        more.setMinimumWidth(Ui.dp(this, 48));
        more.setPadding(0, 0, 0, 0);
        more.setContentDescription("More options");
        more.setOnClickListener(this::showHomeOptions);
        header.addView(more);
        return header;
    }

    private LinearLayout homeCard(int fill) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.outlined(this, fill, Ui.LINE, 18));
        int pad = Ui.dp(this, 13);
        card.setPadding(pad, 0, pad, 0);
        return card;
    }

    private TextView homeHeading(String title, int size) {
        TextView heading = Ui.text(this, title, size, Ui.INK, true);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private LinearLayout homeRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 60));
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x195630CC), null,
                Ui.rounded(this, Ui.SURFACE, 10)));
        return row;
    }

    private void addRowLabels(LinearLayout row, String title, String detail) {
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        labels.addView(Ui.text(this, title, 17, Ui.INK, true));
        labels.addView(Ui.text(this, detail, 14, Ui.MUTED, false), Ui.fullWidth(this, 1));
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    private View switchRow(String title, String detail, Switch control, Runnable action) {
        LinearLayout row = homeRow();
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addRowLabels(row, title, detail);
        control.setContentDescription(title + ". " + detail);
        control.setTextSize(14);
        control.setTextColor(Ui.PURPLE);
        control.setMinHeight(Ui.dp(this, 48));
        control.setSwitchPadding(Ui.dp(this, 5));
        control.setThumbTintList(ColorStateList.valueOf(Ui.SURFACE));
        control.setTrackTintList(new ColorStateList(
                new int[][] { { android.R.attr.state_checked }, {} },
                new int[] { Ui.PURPLE, Ui.MUTED }));
        control.setOnClickListener(view -> {
            // Reflect the service state while any permission dialog is open.
            refreshPillStatus();
            action.run();
        });
        row.setOnClickListener(view -> control.performClick());
        row.addView(control);
        return row;
    }

    private View homeAction(String title, String detail, int icon, Runnable action) {
        LinearLayout row = homeRow();
        row.setContentDescription(title + ". " + detail);
        row.setFocusable(true);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.setClassName(Button.class.getName());
            }
        });
        ImageView tile = new ImageView(this);
        tile.setImageResource(icon);
        tile.setImageTintList(ColorStateList.valueOf(Ui.PURPLE));
        tile.setBackground(Ui.rounded(this, Ui.PURPLE_PALE, 10));
        tile.setScaleType(ImageView.ScaleType.CENTER);
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams tileSize = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        tileSize.setMarginEnd(Ui.dp(this, 10));
        row.addView(tile, tileSize);
        addRowLabels(row, title, detail);
        TextView next = Ui.text(this, "›", 23, Ui.PURPLE, false);
        next.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(next);
        row.setOnClickListener(view -> action.run());
        return row;
    }

    private void addDivider(LinearLayout card) {
        View divider = new View(this);
        divider.setBackgroundColor(Ui.LINE);
        card.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
    }

    private void addField(LinearLayout card, String title, EditText field) {
        field.setId(View.generateViewId());
        TextView label = Ui.text(this, title, 15, Ui.INK, true);
        label.setLabelFor(field.getId());
        card.addView(label, Ui.fullWidth(this, 9));
        card.addView(field, Ui.fullWidth(this, 3));
    }

    private EditText field(String hint, int type) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(type);
        field.setTextSize(17);
        field.setTextColor(Ui.INK);
        field.setHintTextColor(Ui.MUTED);
        field.setSingleLine(true);
        field.setMinHeight(Ui.dp(this, 48));
        int pad = Ui.dp(this, 11);
        field.setPadding(pad, 0, pad, 0);
        field.setBackground(Ui.outlined(this, Ui.SURFACE, Ui.LINE, 10));
        return field;
    }

    private void refreshPillStatus() {
        if (isDestroyed()) return;
        showSwitchState(pillSwitch, PillService.running);
        if (scrollSwitch != null) showSwitchState(scrollSwitch, ShopeeScrollService.active() != null);
    }

    private void showSwitchState(Switch control, boolean on) {
        control.setChecked(on);
        control.setText(on ? "On" : "Off");
    }

    private void showHomeOptions(View anchor) {
        PopupMenu options = new PopupMenu(this, anchor);
        options.getMenu().add("Open Shopee").setOnMenuItemClickListener(item -> {
            openShopee();
            return true;
        });
        for (int i = 0; i < DemoSamples.TITLES.length; i++) {
            int which = i;
            options.getMenu().add(DemoSamples.TITLES[i]).setOnMenuItemClickListener(item -> {
                check(DemoSamples.render(which));
                return true;
            });
        }
        options.getMenu().add("About screen checks").setOnMenuItemClickListener(item -> {
            showCheckInfo();
            return true;
        });
        options.show();
    }

    private void showCheckInfo() {
        String ai = analyzer.hasAiService()
                ? "AI checks use Scout's online service."
                : "AI check is off, so Scout only does a basic check.";
        new AlertDialog.Builder(this)
                .setTitle("About screen checks")
                .setMessage(ai + "\n\nFor an AI check, Scout sends the captured images through its service to Google's "
                        + "Gemini AI. Don't tap Check on screens that show card numbers, passwords or OTPs.\n\n"
                        + "Scout checks what's visible. Verify unexpected messages or payment requests independently.")
                .setPositiveButton("Done", null)
                .show();
    }

    private void openScrollingSettings() {
        new AlertDialog.Builder(this)
                .setTitle("Scroll during Shopee checks")
                .setMessage("If you enable Scout Shopee scrolling in Android settings, Scout will look for "
                        + "listing controls in Shopee Singapore when you tap Check. It can scroll down twice "
                        + "and send up to three screenshots through Scout's online service for the check. The listing may stay scrolled. "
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
