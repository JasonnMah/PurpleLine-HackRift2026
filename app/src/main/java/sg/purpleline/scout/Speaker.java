package sg.purpleline.scout;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/** Reads verdicts aloud. Speech requests made before the engine is ready are kept and spoken once it is. */
final class Speaker {
    private final TextToSpeech tts;
    private boolean ready;
    private boolean failed;
    private String pending;

    Speaker(Context context) {
        tts = new TextToSpeech(context.getApplicationContext(), this::onInit);
    }

    private void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            failed = true;
            return;
        }
        for (Locale locale : new Locale[] { new Locale("en", "SG"), Locale.UK, Locale.US }) {
            if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                tts.setLanguage(locale);
                break;
            }
        }
        tts.setSpeechRate(0.9f);
        ready = true;
        String waiting = pending;
        pending = null;
        if (waiting != null) speak(waiting);
    }

    /** Returns false when the phone has no working text-to-speech engine. */
    boolean speak(String text) {
        if (failed) return false;
        if (!ready) {
            pending = text;
            return true;
        }
        return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scout-verdict") == TextToSpeech.SUCCESS;
    }

    void stop() {
        pending = null;
        if (ready) tts.stop();
    }

    void shutdown() {
        pending = null;
        tts.shutdown();
    }
}
