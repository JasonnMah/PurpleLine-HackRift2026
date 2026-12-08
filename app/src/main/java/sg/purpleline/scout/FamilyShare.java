package sg.purpleline.scout;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Saves the family contact and sends the risk brief through WhatsApp. */
final class FamilyShare {
    private static final String PREFS = "scout";
    private static final String NAME = "family_name";
    private static final String PHONE = "family_phone";
    private static final String[] WHATSAPP = { "com.whatsapp", "com.whatsapp.w4b" };

    private FamilyShare() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String name(Context context) {
        return prefs(context).getString(NAME, "");
    }

    static String phone(Context context) {
        return prefs(context).getString(PHONE, "");
    }

    static void save(Context context, String name, String phone) {
        prefs(context).edit().putString(NAME, name.trim()).putString(PHONE, phone.trim()).apply();
    }

    /** Opens WhatsApp with the message and screenshot. Starts a new task, so it works from the overlay too. */
    static void send(Context context, Bitmap screenshot, Verdict verdict) {
        Uri image = screenshot == null ? null : saveScreenshot(context, screenshot);
        String text = FamilyMessage.build(verdict, name(context), image != null);
        Intent share = new Intent(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (image != null) {
            share.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, image).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            share.setType("text/plain");
        }

        String number = FamilyMessage.whatsAppNumber(phone(context));
        for (String app : WHATSAPP) {
            Intent whatsApp = new Intent(share).setPackage(app);
            // Undocumented WhatsApp extra. When it works, the chat opens without picking a contact.
            if (!number.isEmpty()) whatsApp.putExtra("jid", number + "@s.whatsapp.net");
            try {
                context.startActivity(whatsApp);
                if (number.isEmpty()) toast(context, "Choose your family member in WhatsApp. You can save them in Scout to skip this.");
                return;
            } catch (ActivityNotFoundException ignored) {
                // Try the next WhatsApp app, then the share sheet.
            }
        }
        try {
            context.startActivity(Intent.createChooser(share, "Send to family").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException error) {
            toast(context, "No messaging app found on this phone.");
        }
    }

    /** Removes the shared screenshot left from the last time. */
    static void clear(Context context) {
        File[] files = new File(context.getCacheDir(), "shared").listFiles();
        if (files == null) return;
        for (File file : files) //noinspection ResultOfMethodCallIgnored
            file.delete();
    }

    private static Uri saveScreenshot(Context context, Bitmap screenshot) {
        File folder = new File(context.getCacheDir(), "shared");
        if (!folder.isDirectory() && !folder.mkdirs()) return null;
        File file = new File(folder, "scout-check.jpg");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(Images.jpeg(Images.fit(screenshot, Images.UPLOAD_EDGE), 85));
        } catch (IOException error) {
            return null;
        }
        return FileProvider.getUriForFile(context, context.getPackageName() + ".files", file);
    }

    private static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }
}
