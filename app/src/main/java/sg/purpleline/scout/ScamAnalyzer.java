package sg.purpleline.scout;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Checks one or more views together. If Gemini can't be reached, Scout runs the on-device
 * text check on the first view. Call analyze off the main thread.
 */
final class ScamAnalyzer implements AutoCloseable {
    private static final String TAG = "ScoutAnalyzer";

    private final TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    private final GeminiClient gemini;
    private final LastAiCheck lastAiCheck = new LastAiCheck();

    ScamAnalyzer(Context context) {
        GeminiClient client = null;
        try {
            client = new GeminiClient(BuildConfig.GEMINI_API_KEY, BuildConfig.GEMINI_MODEL,
                    BuildConfig.GEMINI_THINKING_LEVEL, asset(context, "scam_check.json"));
        } catch (IOException | JSONException error) {
            Log.e(TAG, "Can't load scam_check.json", error);
        }
        gemini = client;
    }

    static boolean hasAiKey() {
        return !BuildConfig.GEMINI_API_KEY.trim().isEmpty();
    }

    Verdict analyze(Bitmap screen) {
        return analyze(List.of(screen));
    }

    Verdict analyze(List<Bitmap> screens) {
        long start = SystemClock.elapsedRealtime();
        Bitmap screen = screens.get(0);
        if (Images.looksBlank(screen)) {
            return Verdict.cannotCheck("Scout can't see this screen",
                    "This app hides its screen from other apps, so Scout can't check it.");
        }
        Bitmap upload = Images.fit(screen, Images.UPLOAD_EDGE);
        String note = GeminiClient.Failure.NO_KEY.note;
        if (gemini != null && hasAiKey()) {
            try {
                List<byte[]> payload = new ArrayList<>(screens.size());
                payload.add(Images.jpeg(upload, 82));
                for (int i = 1; i < screens.size(); i++) {
                    payload.add(Images.jpeg(Images.fit(screens.get(i), Images.UPLOAD_EDGE), 82));
                }
                byte[] fingerprint = LastAiCheck.fingerprint(payload);
                String coverage = screens.size() > 1 ? "Scout checked " + screens.size() + " views of this listing." : "";
                Verdict previous = lastAiCheck.find(fingerprint, SystemClock.elapsedRealtime());
                if (previous != null) {
                    return previous.withSource(Verdict.Source.AI,
                            coverage.isEmpty() ? "Reused the check for this same screen." : coverage + " Reused the same check.",
                            SystemClock.elapsedRealtime() - start);
                }
                Verdict verdict = VerdictParser.parse(gemini.check(payload), screens.size());
                long finished = SystemClock.elapsedRealtime();
                lastAiCheck.remember(fingerprint, verdict, finished);
                return verdict.withSource(Verdict.Source.AI, coverage, finished - start);
            } catch (GeminiClient.GeminiException error) {
                Log.w(TAG, "Gemini check failed", error);
                note = error.failure.note;
            } catch (JSONException error) {
                Log.w(TAG, "Gemini answer wasn't valid JSON", error);
                note = GeminiClient.Failure.FAILED.note;
            }
        } else if (gemini == null) {
            note = GeminiClient.Failure.FAILED.note;
        }
        if (screens.size() > 1) note += " The basic check used the first view.";
        try {
            Text read = Tasks.await(recognizer.process(InputImage.fromBitmap(upload, 0)), 10, TimeUnit.SECONDS);
            Verdict basic = LocalCheck.check(paragraphs(read));
            return basic.withSource(basic.source, note, SystemClock.elapsedRealtime() - start);
        } catch (Exception error) {
            Log.w(TAG, "On-device text check failed", error);
            return Verdict.cannotCheck("Scout couldn't check this screen", "Scout couldn't read the words on this screen.")
                    .withSource(Verdict.Source.NONE, note, SystemClock.elapsedRealtime() - start);
        }
    }

    /** One line per text block, so a sentence or phone number that wraps on screen stays together. */
    private static String paragraphs(Text read) {
        StringBuilder text = new StringBuilder();
        for (Text.TextBlock block : read.getTextBlocks()) {
            text.append(block.getText().replace('\n', ' ')).append('\n');
        }
        return text.toString();
    }

    @Override
    public void close() {
        recognizer.close();
    }

    private static String asset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
