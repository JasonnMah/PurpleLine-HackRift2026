package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public class VerdictParserTest {
    private static final String RED = "{\"screen_type\":\"seller_chat\","
            + "\"payment_request\":\"PayNow me direct to 8123 4567\"}";

    @Test
    public void readsAFullAnswer() throws JSONException {
        Verdict verdict = VerdictParser.parse(RED);
        assertEquals(Verdict.Level.RED, verdict.level);
        assertEquals("The seller asks for a separate payment", verdict.headline);
        assertEquals(1, verdict.flags.size());
        assertEquals("off_platform_payment", verdict.flags.get(0).type);
        assertEquals(Verdict.Source.AI, verdict.source);
        assertTrue(verdict.suggestsFamilyCheck());
    }

    @Test
    public void missingFieldsGetCautiousDefaults() throws JSONException {
        Verdict verdict = VerdictParser.parse("{}");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals("Scout needs a clearer screen", verdict.headline);
        assertTrue(verdict.flags.isEmpty());
    }

    @Test
    public void productReviewAndSalesCountsAreNotSellerRatings() throws JSONException {
        Verdict verdict = VerdictParser.parse("{\"screen_type\":\"listing\",\"price\":\"S$129\","
                + "\"product_rating\":\"0 ratings\",\"quantity_sold\":\"0 sold\"}");
        assertEquals(Verdict.Level.GREEN, verdict.level);
        assertTrue(verdict.flags.isEmpty());
    }

    @Test
    public void plainGreenStaysGreenAndDoesNotAskFamily() throws JSONException {
        Verdict verdict = VerdictParser.parse("```json\n{\"screen_type\":\"checkout\"}\n```");
        assertEquals(Verdict.Level.GREEN, verdict.level);
        assertFalse(verdict.suggestsFamilyCheck());
    }

    @Test
    public void brokenJsonIsRejected() {
        assertThrows(JSONException.class, () -> VerdictParser.parse("{\"verdict\":\"red\",\"headline\":"));
        assertThrows(JSONException.class, () -> VerdictParser.parse("I think this is a scam."));
    }

    @Test
    public void readsModelTextFromAnInteractionsResponse() throws JSONException {
        String response = "{\"status\":\"completed\",\"steps\":[{\"type\":\"thought\",\"signature\":\"x\"},"
                + "{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":" + JSONObject.quote(RED) + "}]}]}";
        assertEquals(RED, VerdictParser.modelText(response));
        assertThrows(JSONException.class, () -> VerdictParser.modelText("{\"steps\":[]}"));
    }

    @Test
    public void requestUsesThePromptFileAndAsksForJson() throws Exception {
        String spec = new String(Files.readAllBytes(Paths.get("src/main/assets/scam_check.json")), StandardCharsets.UTF_8);
        JSONObject body = GeminiClient.requestBody(new JSONObject(spec), "gemini-3.5-flash-lite", "", "AAAA");
        assertEquals("gemini-3.5-flash-lite", body.getString("model"));
        assertEquals("application/json", body.getJSONObject("response_format").getString("mime_type"));
        assertEquals("image", body.getJSONArray("input").getJSONObject(1).getString("type"));
        assertFalse(body.getBoolean("store"));
        assertFalse(body.has("generation_config"));
        JSONObject withThinking = GeminiClient.requestBody(new JSONObject(spec), "gemini-4-hydrogen", "low", "AAAA");
        assertEquals("low", withThinking.getJSONObject("generation_config").getString("thinking_level"));
    }

    @Test
    public void httpFailuresMapToPlainNotes() {
        assertEquals(GeminiClient.Failure.RATE_LIMIT, GeminiClient.failureFor(429, ""));
        assertEquals(GeminiClient.Failure.RATE_LIMIT, GeminiClient.failureFor(503, ""));
        assertEquals(GeminiClient.Failure.KEY_REJECTED, GeminiClient.failureFor(403, ""));
        assertEquals(GeminiClient.Failure.KEY_REJECTED, GeminiClient.failureFor(400, "API key not valid"));
        assertEquals(GeminiClient.Failure.FAILED, GeminiClient.failureFor(500, ""));
    }
}
