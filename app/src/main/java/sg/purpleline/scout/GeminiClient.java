package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Sends the screens for one check to Gemini and returns the model's JSON text. */
final class GeminiClient {
    static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions";
    static final String API_REVISION = "2026-05-20";
    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 20_000;

    enum Failure {
        NO_KEY("Basic check only. The AI key isn't set up."),
        OFFLINE("Basic check only. There's no internet connection."),
        TIMEOUT("Basic check only. The AI check took too long."),
        RATE_LIMIT("Basic check only. The AI service is busy. Try again in a minute."),
        KEY_REJECTED("Basic check only. The AI key was rejected."),
        FAILED("Basic check only. The AI check didn't work this time.");

        final String note;

        Failure(String note) {
            this.note = note;
        }
    }

    static final class GeminiException extends Exception {
        final Failure failure;

        GeminiException(Failure failure, String detail) {
            super(failure + ": " + detail);
            this.failure = failure;
        }
    }

    private final String apiKey;
    private final String model;
    private final String thinkingLevel;
    private final JSONObject spec;

    GeminiClient(String apiKey, String model, String thinkingLevel, String specJson) throws JSONException {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.thinkingLevel = thinkingLevel == null ? "" : thinkingLevel.trim();
        this.spec = new JSONObject(specJson);
    }

    static JSONObject requestBody(JSONObject spec, String model, String thinkingLevel, List<String> images)
            throws JSONException {
        String prompt = spec.getString("user_prompt");
        if (images.size() > 1) prompt += "\n\n" + spec.getString("multiple_images_prompt");
        JSONArray input = new JSONArray().put(new JSONObject().put("type", "text").put("text", prompt));
        for (String image : images) {
            input.put(new JSONObject().put("type", "image").put("mime_type", "image/jpeg").put("data", image));
        }
        JSONObject body = new JSONObject()
                .put("model", model)
                .put("system_instruction", spec.getString("system_instruction"))
                .put("input", input)
                .put("response_format", new JSONObject()
                        .put("type", "text")
                        .put("mime_type", "application/json")
                        .put("schema", spec.getJSONObject("schema")))
                // Screenshots can contain personal details, so ask the API not to keep them.
                .put("store", false);
        if (thinkingLevel != null && !thinkingLevel.isEmpty()) {
            body.put("generation_config", new JSONObject().put("thinking_level", thinkingLevel));
        }
        return body;
    }

    /** Blocking network call. Returns the model's JSON text. */
    String check(List<byte[]> screens) throws GeminiException {
        if (apiKey.isEmpty()) throw new GeminiException(Failure.NO_KEY, "GEMINI_API_KEY is empty");
        byte[] body;
        try {
            List<String> images = new ArrayList<>(screens.size());
            Base64.Encoder encoder = Base64.getEncoder();
            for (byte[] screen : screens) images.add(encoder.encodeToString(screen));
            body = requestBody(spec, model, thinkingLevel, images)
                    .toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException error) {
            throw new GeminiException(Failure.FAILED, "Bad prompt file: " + error.getMessage());
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("x-goog-api-key", apiKey);
            connection.setRequestProperty("Api-Revision", API_REVISION);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }
            int status = connection.getResponseCode();
            String response = read(status < 400 ? connection.getInputStream() : connection.getErrorStream());
            if (status >= 200 && status < 300) {
                try {
                    return VerdictParser.modelText(response);
                } catch (JSONException error) {
                    throw new GeminiException(Failure.FAILED, "Unreadable response: " + error.getMessage());
                }
            }
            throw new GeminiException(failureFor(status, response), "HTTP " + status + " " + errorMessage(response));
        } catch (SocketTimeoutException error) {
            throw new GeminiException(Failure.TIMEOUT, String.valueOf(error.getMessage()));
        } catch (IOException error) {
            throw new GeminiException(Failure.OFFLINE, error.getClass().getSimpleName() + " " + error.getMessage());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static Failure failureFor(int status, String response) {
        if (status == 429 || status == 503) return Failure.RATE_LIMIT;
        if (status == 401 || status == 403) return Failure.KEY_REJECTED;
        if (status == 400 && response != null && response.toLowerCase().contains("api key")) return Failure.KEY_REJECTED;
        return Failure.FAILED;
    }

    private static String errorMessage(String response) {
        try {
            JSONObject error = new JSONObject(response).optJSONObject("error");
            if (error != null) return error.optString("message");
        } catch (JSONException ignored) {
            // Fall through to a short raw excerpt.
        }
        return response == null ? "" : VerdictParser.clip(response, 200);
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) != -1; ) out.write(buffer, 0, count);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
