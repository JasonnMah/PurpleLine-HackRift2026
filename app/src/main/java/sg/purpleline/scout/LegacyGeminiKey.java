package sg.purpleline.scout;

import android.content.Context;
import android.util.Log;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

/** Removes the local credential left by the previous debug build. */
final class LegacyGeminiKey {
    private static final String NAME = "scout_debug_gemini";

    private LegacyGeminiKey() {}

    static synchronized void remove(Context context) {
        if (context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getAll().isEmpty()) return;
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            store.deleteEntry(NAME);
        } catch (GeneralSecurityException | IOException | RuntimeException error) {
            Log.w("ScoutAnalyzer", "Could not remove the old debug encryption key");
        }
        context.deleteSharedPreferences(NAME);
    }
}
