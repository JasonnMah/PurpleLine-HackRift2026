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
    private static final String RED = "{\"verdict\":\"red\",\"headline\":\"The seller wants you to pay outside the app\","
            + "\"reason\":\"The seller asks for PayNow to a phone number.\",\"next_step\":\"Don't pay.\","
            + "\"red_flags\":[{\"type\":\"off_platform\",\"evidence\":\"PayNow me direct to 8123 4567\"},"
            + "{\"type\":\"made_up\",\"evidence\":\"Only 2 left\"},{\"type\":\"price_anomaly\",\"evidence\":\"  \"}],"
            + "\"family_message\":\"Can you check this phone listing?\"}";

    @Test
    public void readsAFullAnswer() throws JSONException {
        Verdict verdict = VerdictParser.parse(RED);
        assertEquals(Verdict.Level.RED, verdict.level);
        assertEquals("The seller wants you to pay outside the app", verdict.headline);
        assertEquals(2, verdict.flags.size());
        assertEquals("off_platform", verdict.flags.get(0).type);
        assertEquals("other", verdict.flags.get(1).type);
        assertEquals(Verdict.Source.AI, verdict.source);
        assertTrue(verdict.suggestsFamilyCheck());
    }

    @Test
    public void missingFieldsGetCautiousDefaults() throws JSONException {
        Verdict verdict = VerdictParser.parse("{\"verdict\":\"maybe\"}");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(Verdict.defaultHeadline(Verdict.Level.YELLOW), verdict.headline);
        assertEquals(Verdict.defaultNextStep(Verdict.Level.YELLOW), verdict.nextStep);
        assertTrue(verdict.flags.isEmpty());
    }

    @Test
    public void greenWithWarningSignsBecomesYellow() throws JSONException {
        Verdict verdict = VerdictParser.parse("{\"verdict\":\"green\",\"headline\":\"Looks fine\",\"reason\":\"ok\","
                + "\"next_step\":\"ok\",\"red_flags\":[{\"type\":\"seller_credibility\",\"evidence\":\"0 ratings\"}],"
                + "\"family_message\":\"\"}");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
    }

    @Test
    public void plainGreenStaysGreenAndDoesNotAskFamily() throws JSONException {
        Verdict verdict = VerdictParser.parse("```json\n{\"verdict\":\"GREEN\",\"headline\":\"No warning signs\","
                + "\"reason\":\"Official store with many ratings.\",\"next_step\":\"Pay in the app.\","
                + "\"red_flags\":[],\"family_message\":\"\"}\n```");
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
        assertEquals(GeminiClient.Failure.KEY_REJECTED, GeminiClient.failureFor(403, ""));
        assertEquals(GeminiClient.Failure.KEY_REJECTED, GeminiClient.failureFor(400, "API key not valid"));
        assertEquals(GeminiClient.Failure.FAILED, GeminiClient.failureFor(500, ""));
    }
}
