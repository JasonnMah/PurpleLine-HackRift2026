package sg.purpleline.scout;

import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/** Sends one to three screenshots to Scout's backend and receives structured evidence. */
final class RelayClient {
    private static final int MAX_RESPONSE_BYTES = 256_000;

    enum Failure {
        NOT_CONFIGURED("Basic check only. Scout's AI service isn't set up."),
        OFFLINE("Basic check only. Scout couldn't reach its online service."),
        TIMEOUT("Basic check only. The AI check took too long."),
        BUSY("Basic check only. Scout's AI service is busy. Try again shortly."),
        QUOTA("Basic check only. The AI service reached a usage limit."),
        UNAVAILABLE("Basic check only. The AI service is temporarily unavailable."),
        FAILED("Basic check only. The AI check didn't work this time.");

        final String note;

        Failure(String note) {
            this.note = note;
        }
    }

    static final class CheckException extends Exception {
        final Failure failure;

        CheckException(Failure failure) {
            super(failure.name());
            this.failure = failure;
        }
    }

    private final String baseUrl;

    RelayClient(String configuredUrl, boolean debug) {
        this.baseUrl = baseUrl(configuredUrl, debug);
    }

    boolean isConfigured() {
        return !baseUrl.isEmpty();
    }

    static String baseUrl(String configuredUrl, boolean debug) {
        try {
            URI uri = URI.create(configuredUrl.trim());
            boolean secure = "https".equalsIgnoreCase(uri.getScheme());
            boolean usb = debug && "http".equalsIgnoreCase(uri.getScheme()) && "127.0.0.1".equals(uri.getHost());
            if ((secure || usb) && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null) {
                return uri.toASCIIString().replaceAll("/+$", "");
            }
        } catch (IllegalArgumentException ignored) {
            // Invalid configuration keeps basic checks available.
        }
        return "";
    }

    static JSONObject requestBody(List<byte[]> screens) throws JSONException {
        JSONArray images = new JSONArray();
        Base64.Encoder encoder = Base64.getEncoder();
        for (byte[] screen : screens) images.put(encoder.encodeToString(screen));
        return new JSONObject().put("images", images);
    }

    String check(List<byte[]> screens) throws CheckException {
        if (!isConfigured()) throw new CheckException(Failure.NOT_CONFIGURED);
        HttpURLConnection connection = null;
        try {
            byte[] body = requestBody(screens).toString().getBytes(StandardCharsets.UTF_8);
            connection = (HttpURLConnection) URI.create(baseUrl + "/v1/check").toURL().openConnection();
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(24_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("User-Agent",
                    "Scout/" + BuildConfig.VERSION_NAME + " (Android " + Build.VERSION.RELEASE + ")");
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            if (status == 200) return read(connection.getInputStream());
            String response = read(connection.getErrorStream());
            throw new CheckException(failureFor(status, response));
        } catch (SocketTimeoutException error) {
            throw new CheckException(Failure.TIMEOUT);
        } catch (IOException error) {
            throw new CheckException(Failure.OFFLINE);
        } catch (JSONException error) {
            throw new CheckException(Failure.FAILED);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static Failure failureFor(int status, String response) {
        if (status == 429) {
            try {
                if ("quota".equals(new JSONObject(response).optString("error"))) return Failure.QUOTA;
            } catch (JSONException ignored) {}
            return Failure.BUSY;
        }
        if (status == 503) return Failure.UNAVAILABLE;
        if (status == 504) return Failure.TIMEOUT;
        return Failure.FAILED;
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1; ) {
                if (output.size() + count > MAX_RESPONSE_BYTES) throw new IOException("Response too large");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }
}
