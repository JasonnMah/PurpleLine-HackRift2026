package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class TrustScoreTest {
    private static JSONObject listing() throws Exception {
        return new JSONObject().put("screen_type", "listing").put("price", "S$129")
                .put("seller_name", "Gain City");
    }

    private static int score(JSONObject evidence) throws Exception {
        return VerdictParser.parse(evidence.toString()).trustScore.percent;
    }

    @Test public void sellerEvidenceUsesInclusiveRatingAndCountThresholds() throws Exception {
        JSONObject item = listing().put("product_rating", "5 stars (400 ratings)").put("quantity_sold", "2k sold");
        assertEquals(50, score(item));
        item.put("seller_rating", 4.5).put("seller_rating_count", 9);
        assertEquals(50, score(item));
        assertEquals(70, score(item.put("seller_rating_count", 10)));
        assertEquals(70, score(item.put("seller_rating_count", 99)));
        assertEquals(80, score(item.put("seller_rating_count", 100)));
        assertEquals(100, score(item.put("store_badge", "Shopee Mall")));
        assertEquals(70, score(item.put("seller_rating", 4.49)));
        assertEquals(70, score(item.put("seller_rating", 6)));
        assertEquals(50, score(item.put("price", "")));
    }

    @Test public void shopSignalsCannotCancelWarnings() throws Exception {
        JSONObject item = listing().put("store_badge", "Shopee Mall")
                .put("seller_rating", 4.9).put("seller_rating_count", 200);
        assertEquals(30, score(item.put("price_reference", "S$450 at another shop")));
        assertEquals(20, score(item.put("seller_recent", "Joined yesterday")));
        assertEquals(35, score(item.put("price_reference", "")));
        assertEquals(0, score(item.put("contact_request", "Order through my Telegram")));
        assertEquals(0, score(item.put("contact_request", "").put("payment_request", "Pay me directly")));
    }

    @Test public void offlineAndUnreadableScreensExplainTheirScore() throws Exception {
        assertEquals(0, LocalCheck.check("PayNow the seller directly").trustScore.percent);
        Verdict[] limited = {
                LocalCheck.check("Pay at checkout"), LocalCheck.check(""),
                Verdict.cannotCheck("Blocked", "Scout couldn't see the screen."),
                VerdictParser.parse("{\"screen_type\":\"unreadable\"}"),
                VerdictParser.parse("{\"screen_type\":\"checkout\"}"),
                VerdictParser.parse("{\"screen_type\":\"seller_chat\"}")
        };
        for (Verdict verdict : limited) {
            assertEquals(50, verdict.trustScore.percent);
            assertTrue(verdict.spokenText().contains("too little evidence"));
        }
    }

    @Test public void modelOpinionFieldOrderAndCacheMetadataCannotChangeTheScore() throws Exception {
        JSONObject item = listing().put("store_badge", "Shopee Mall");
        Verdict first = VerdictParser.parse(item.toString());
        Verdict second = VerdictParser.parse("{\"trust_score\":2,\"store_badge\":\"Shopee Mall\","
                + "\"price\":\"S$129\",\"seller_name\":\"Gain City\",\"screen_type\":\"listing\"}");
        assertEquals(70, first.trustScore.percent);
        assertEquals(first.trustScore.percent, second.trustScore.percent);
        Verdict cached = second.withSource(Verdict.Source.AI, "Reused", 12);
        assertEquals(first.trustScore.explanation, cached.trustScore.explanation);
        assertTrue(cached.spokenText().contains("Overall trust score 70%"));
    }
}
