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
import java.util.List;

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
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertTrue(verdict.flags.isEmpty());
    }

    @Test
    public void checkoutWithoutOffPlatformRequestsStillNeedsAListingCheck() throws JSONException {
        Verdict verdict = VerdictParser.parse("```json\n{\"screen_type\":\"checkout\"}\n```");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(50, verdict.trustScore.percent);
        assertTrue(verdict.reason.contains("listing and shop record still need checking"));
        assertTrue(verdict.suggestsFamilyCheck());
    }

    @Test
    public void suspiciousPrizeClaimGetsMessageAdviceAndHidesTheLink() throws JSONException {
        JSONObject answer = new JSONObject().put("screen_type", "message")
                .put("phishing_request", "You won a prize! Claim it now at https://claim-prize.example/login");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.RED, verdict.level);
        assertEquals(0, verdict.trustScore.percent);
        assertEquals("Possible phishing message", verdict.headline);
        assertTrue(verdict.reason.contains("You won a prize"));
        assertFalse(verdict.spokenText().contains("marketplace"));
        String family = FamilyMessage.build(verdict, "", true);
        assertTrue(family.contains("[link hidden]"));
        assertFalse(family.contains("claim-prize.example"));
    }

    @Test
    public void giveawayInviteWithNoOtherEvidenceNeedsVerification() throws JSONException {
        JSONObject answer = new JSONObject().put("screen_type", "message")
                .put("giveaway_link", "Join our giveaway at https://raffle.example/join")
                .put("contact_request", "Join our giveaway");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals("Check this giveaway link", verdict.headline);
        assertTrue(verdict.nextStep.contains("organiser"));
        assertFalse(verdict.spokenText().contains("seller"));
    }

    @Test
    public void ordinaryMessageDoesNotInheritSellerAdvice() throws JSONException {
        Verdict verdict = VerdictParser.parse("{\"screen_type\":\"message\"}");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(50, verdict.trustScore.percent);
        assertTrue(verdict.flags.isEmpty());
        assertTrue(verdict.reason.contains("couldn't verify the sender"));
        assertFalse(verdict.spokenText().contains("listing"));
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
        JSONObject body = GeminiClient.requestBody(new JSONObject(spec), "gemini-3.5-flash-lite", "", List.of("AAAA"));
        assertEquals("gemini-3.5-flash-lite", body.getString("model"));
        assertEquals("application/json", body.getJSONObject("response_format").getString("mime_type"));
        assertEquals("image", body.getJSONArray("input").getJSONObject(1).getString("type"));
        assertFalse(body.getBoolean("store"));
        assertFalse(body.has("generation_config"));
        JSONObject withThinking = GeminiClient.requestBody(new JSONObject(spec), "gemini-4-hydrogen", "low", List.of("AAAA"));
        assertEquals("low", withThinking.getJSONObject("generation_config").getString("thinking_level"));
    }

    @Test
    public void scrollingCheckSendsOrderedImagesAsOneRequest() throws Exception {
        String spec = new String(Files.readAllBytes(Paths.get("src/main/assets/scam_check.json")), StandardCharsets.UTF_8);
        JSONObject body = GeminiClient.requestBody(new JSONObject(spec), "gemini-3.5-flash-lite", "",
                List.of("AAAA", "BBBB", "CCCC"));
        assertEquals(4, body.getJSONArray("input").length());
        assertTrue(body.getJSONArray("input").getJSONObject(0).getString("text").contains("same listing and option"));
        assertEquals("AAAA", body.getJSONArray("input").getJSONObject(1).getString("data"));
        assertEquals("BBBB", body.getJSONArray("input").getJSONObject(2).getString("data"));
        assertEquals("CCCC", body.getJSONArray("input").getJSONObject(3).getString("data"));
        assertFalse(body.getBoolean("store"));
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
