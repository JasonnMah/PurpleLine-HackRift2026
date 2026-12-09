package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class TrustScoreTest {
    private static JSONObject listing() throws Exception {
        return new JSONObject().put("screen_type", "listing").put("price", "S$129")
                .put("listing_kind", "product").put("listed_item", "JBL Flip 7 speaker")
                .put("item_evidence", "JBL Flip 7 Portable Bluetooth Speaker")
                .put("seller_name", "Gain City");
    }

    private static int score(JSONObject evidence) throws Exception {
        return VerdictParser.parse(evidence.toString()).trustScore.percent;
    }

    @Test public void sellerEvidenceUsesInclusiveRatingAndCountThresholds() throws Exception {
        JSONObject item = listing();
        assertEquals(50, score(item));
        item.put("seller_rating", 4.5).put("seller_rating_count", 9);
        assertEquals(50, score(item));
        assertEquals(70, score(item.put("seller_rating_count", 10)));
        assertEquals(70, score(item.put("seller_rating_count", 99)));
        assertEquals(75, score(item.put("seller_rating_count", 100)));
        assertEquals(90, score(item.put("store_badge", "Shopee Mall")));
        assertEquals(65, score(item.put("seller_rating", 4.49)));
        assertEquals(65, score(item.put("seller_rating", 6)));
        assertEquals(50, score(item.put("price", "")));
    }

    @Test public void shopSignalsCannotCancelWarnings() throws Exception {
        JSONObject item = listing().put("store_badge", "Shopee Mall")
                .put("seller_rating", 4.9).put("seller_rating_count", 200);
        assertEquals(30, score(item.put("price_reference", "S$450")));
        assertEquals(20, score(item.put("seller_rating", 2.5)));
        assertEquals(35, score(item.put("price_reference", "")));
        assertEquals(0, score(item.put("contact_request", "Order through my Telegram")));
        assertEquals(0, score(item.put("contact_request", "").put("payment_request", "Pay me directly")));
    }

    @Test public void breakdownShowsActualBonusesAndTheEvidenceThatWasScored() throws Exception {
        JSONObject item = listing().put("seller_rating", 4.8).put("seller_rating_count", 250)
                .put("store_badge", "Shopee Mall").put("product_rating", "4.9 stars (507 ratings)")
                .put("quantity_sold", "1k+ sold");
        Verdict verdict = VerdictParser.parse(item.toString());

        assertEquals(95, verdict.trustScore.percent);
        assertEquals("+25 points", row(verdict, "Shop ratings").effect());
        assertTrue(row(verdict, "Shop ratings").evidence().contains("250 shop ratings"));
        assertEquals("+15 points", row(verdict, "Marketplace badge").effect());
        assertEquals("NIL · No comparison", row(verdict, "Price").effect());
        assertTrue(row(verdict, "Price").evidence().contains("S$129"));
        assertEquals("+2 points", row(verdict, "Quantity sold").effect());
        assertEquals("1k+ sold", row(verdict, "Quantity sold").evidence());
        assertEquals("+3 points", row(verdict, "Item reviews").effect());
        assertEquals("4.9 stars (507 ratings)", row(verdict, "Item reviews").evidence());
        assertEquals(verdict.scoreBreakdown, verdict.withSource(Verdict.Source.AI, "Reused", 2).scoreBreakdown);
    }

    @Test public void listingActivityAddsSmallBonusesWithoutReplacingSellerEvidence() throws Exception {
        JSONObject item = listing().put("product_rating", "4.9 stars (507 ratings)").put("quantity_sold", "1k+ sold");
        Verdict activityOnly = VerdictParser.parse(item.toString());
        assertEquals(55, activityOnly.trustScore.percent);
        assertEquals(Verdict.Level.YELLOW, activityOnly.level);
        assertEquals(70, score(item.put("store_badge", "Shopee Mall")));
        assertEquals(0, score(item.put("payment_request", "Pay me directly")));

        JSONObject thresholds = listing().put("product_rating", "4.5 stars (100 ratings)").put("quantity_sold", "1,000 sold");
        assertEquals(55, score(thresholds));
        thresholds.put("product_rating", "4.5 stars (99 ratings)").put("quantity_sold", "999+ sold");
        assertEquals(53, score(thresholds));
        thresholds.put("product_rating", "1,000 sold").put("quantity_sold", "507 ratings");
        assertEquals(50, score(thresholds));
    }

    @Test public void listingWithOnlyAPriceShowsInsufficientEvidenceInsteadOfFiftyPercent() throws Exception {
        JSONObject item = listing().put("listing_kind", "product").put("listed_item", "JBL Go 4")
                .put("item_evidence", "JBL Go 4").put("price", "S$39.13");
        Verdict verdict = VerdictParser.parse(item.toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals("Trust score unavailable", verdict.trustScore.label());
        assertEquals("NIL", row(verdict, "Shop ratings").effect());
        assertTrue(verdict.nextStep.contains("Tap the Check pill again"));
        assertFalse(verdict.spokenText().contains("50%"));
    }

    @Test public void activityUsesSeparateTiersAndIgnoresAmbiguousCounts() throws Exception {
        JSONObject item = listing().put("product_rating", "4.8 stars from 262 reviews")
                .put("quantity_sold", "Sold: 1.2K+");
        Verdict verdict = VerdictParser.parse(item.toString());
        assertEquals("+3 points", row(verdict, "Item reviews").effect());
        assertEquals("+2 points", row(verdict, "Quantity sold").effect());
        assertEquals("NIL", row(verdict, "Shop ratings").effect());

        item.put("product_rating", "4.8/5 (10)").put("quantity_sold", "100 sold");
        assertEquals(52, score(item));
        item.put("product_rating", "4.8/5 (50)").put("quantity_sold", "99 sold");
        assertEquals(52, score(item));
        item.put("product_rating", "4.8/5 (9)");
        assertEquals("0 points", row(VerdictParser.parse(item.toString()), "Item reviews").effect());
        item.put("product_rating", "4.4/5 (262)");
        assertEquals("0 points", row(VerdictParser.parse(item.toString()), "Item reviews").effect());

        item.put("product_rating", "4.8 stars").put("quantity_sold", "4.8K sold. 8 sold");
        verdict = VerdictParser.parse(item.toString());
        assertEquals("NIL", row(verdict, "Item reviews").effect());
        assertEquals("NIL", row(verdict, "Quantity sold").effect());
    }

    @Test public void equivalentItemReviewFormatsEarnTheSamePoints() throws Exception {
        JSONObject item = listing().put("quantity_sold", "1.2K sold");
        for (String reviews : new String[]{"4.9 stars (820 ratings)", "4.90/5 (820 product ratings)",
                "4.9 from 820 item reviews"}) {
            assertEquals(reviews, 55, score(item.put("product_rating", reviews)));
        }
    }

    @Test public void breakdownDistinguishesMissingEvidenceAndWarningOverrides() throws Exception {
        JSONObject item = listing().put("seller_rating", 4.8).put("seller_rating_count", 250)
                .put("price_reference", "S$450");
        Verdict priceWarning = VerdictParser.parse(item.toString());
        assertEquals("-20 points", row(priceWarning, "Price").effect());
        assertEquals("Warning takes priority", row(priceWarning, "Shop ratings").effect());
        assertEquals("NIL", row(priceWarning, "Quantity sold").effect());

        Verdict bothWarnings = VerdictParser.parse(item.put("seller_rating", 2.5).toString());
        assertEquals(20, bothWarnings.trustScore.percent);
        assertEquals("Combined warning", row(bothWarnings, "Price").effect());
        assertEquals("Combined warning", row(bothWarnings, "Shop ratings").effect());

        Verdict offPlatform = VerdictParser.parse(item.put("payment_request", "Pay me directly").toString());
        assertEquals("Off-platform warning takes priority", row(offPlatform, "Price").effect());

        Verdict limited = VerdictParser.parse(listing().put("price", "").put("store_badge", "Shopee Mall").toString());
        assertEquals("NIL", row(limited, "Price").effect());
        assertEquals("0 points", row(limited, "Marketplace badge").effect());
        assertEquals("NIL", row(limited, "Shop ratings").effect());
        assertTrue(VerdictParser.parse("{\"screen_type\":\"checkout\"}").scoreBreakdown.isEmpty());
    }

    private static ListingEvidence.ScoreRow row(Verdict verdict, String label) {
        return verdict.scoreBreakdown.stream().filter(row -> row.label().equals(label)).findFirst().orElseThrow();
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
        Verdict second = VerdictParser.parse("{\"trust_score\":2,\"store_badge\":\"shopee mall\","
                + "\"price\":\"$129.00\",\"seller_name\":\"Gain City\",\"screen_type\":\"listing\","
                + "\"listing_kind\":\"product\",\"listed_item\":\"JBL Flip 7 speaker\",\"item_evidence\":\"JBL Flip 7\"}");
        assertEquals(65, first.trustScore.percent);
        assertEquals(first.trustScore.percent, second.trustScore.percent);
        Verdict cached = second.withSource(Verdict.Source.AI, "Reused", 12);
        assertEquals(first.trustScore.explanation, cached.trustScore.explanation);
        assertTrue(cached.spokenText().contains("Trust score 65%"));
    }
}
