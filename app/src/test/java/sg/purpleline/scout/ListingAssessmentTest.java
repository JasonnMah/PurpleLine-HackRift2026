package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class ListingAssessmentTest {
    private static JSONObject retailerListing() throws JSONException {
        return new JSONObject()
                .put("screen_type", "listing")
                .put("listing_kind", "product")
                .put("listed_item", "JBL Flip 7 speaker")
                .put("item_evidence", "JBL Flip 7 Portable Bluetooth Speaker")
                .put("seller_name", "Gain City")
                .put("store_badge", "Shopee Mall")
                .put("product_rating", "4.9 stars")
                .put("quantity_sold", "1.2k sold")
                .put("price", "S$129");
    }

    @Test
    public void brandAndRetailerCanDifferWithoutTriggeringAWarning() throws Exception {
        JSONObject answer = retailerListing()
                .put("verdict", "yellow")
                .put("headline", "Check the retailer")
                .put("reason", "This isn't JBL's own store.")
                .put("red_flags", new JSONArray().put(new JSONObject()
                        .put("type", "seller_credibility").put("evidence", "JBL sold by Gain City")));
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.GREEN, verdict.level);
        assertTrue(verdict.flags.isEmpty());
        assertTrue(verdict.reason.contains("Gain City"));
        assertTrue(verdict.reason.contains("1.2k sold"));
        assertTrue(verdict.item.canConfirm());
    }

    @Test
    public void establishedRetailerDoesNotNeedAMallBadge() throws Exception {
        JSONObject answer = retailerListing();
        answer.remove("store_badge");
        answer.put("seller_rating", 4.8).put("seller_rating_count", 240);
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.GREEN, verdict.level);
        assertTrue(verdict.flags.isEmpty());
        assertTrue(verdict.reason.contains("Gain City"));
        assertTrue(verdict.reason.contains("240"));
    }

    @Test
    public void promotionalBadgeAndUnidentifiedShopDoNotEarnSellerCredit() throws Exception {
        JSONObject answer = retailerListing().put("store_badge", "Official JBL Store");
        Verdict marketing = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, marketing.level);
        assertEquals(52, marketing.trustScore.percent);
        answer.put("store_badge", "Shopee Mall").remove("seller_name");
        Verdict unidentified = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, unidentified.level);
        assertEquals(52, unidentified.trustScore.percent);
    }

    @Test
    public void priceFormattingAndSmallDifferencesDoNotCreateWarnings() throws Exception {
        JSONObject answer = retailerListing();
        for (String reference : List.of("$129.00", "SGD 129", "S$99", "S$149", "S$499 before voucher")) {
            Verdict verdict = VerdictParser.parse(answer.put("price_reference", reference).toString());
            assertTrue(reference, verdict.flags.isEmpty());
            assertEquals(reference, Verdict.Level.GREEN, verdict.level);
        }
        Verdict largeDifference = VerdictParser.parse(answer.put("price_reference", "S$499").toString());
        assertEquals(Verdict.Level.YELLOW, largeDifference.level);
        assertEquals("price_anomaly", largeDifference.flags.get(0).type);
    }

    @Test
    public void cheapAccessoryIsComparedOnlyIfTheOfferIsClear() throws Exception {
        JSONObject answer = retailerListing().put("listing_kind", "option_unclear").put("price", "S$9.90")
                .put("price_reference", "S$499");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertTrue(verdict.flags.isEmpty());
        assertTrue(verdict.nextStep.contains("select the one you want"));
        assertEquals(52, verdict.trustScore.percent);

        answer.put("listing_kind", "product").put("price", "S$9.90 – S$129");
        Verdict range = VerdictParser.parse(answer.toString());
        assertTrue(range.flags.isEmpty());
        assertEquals("Show Scout the price", range.headline);
        assertEquals(52, range.trustScore.percent);
    }

    @Test
    public void fewRatingsMeanLimitedHistoryEvenWhenTheAverageIsLow() throws Exception {
        JSONObject answer = retailerListing().put("seller_rating", 2.5).put("seller_rating_count", 2)
                .put("seller_recent", "Joined 3 days ago").put("price_reference", "S$499");
        answer.remove("store_badge");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(1, verdict.flags.size());
        assertEquals("price_anomaly", verdict.flags.get(0).type);
        assertTrue(verdict.reason.contains("2 shop ratings"));
    }

    @Test
    public void paymentExplanationComesFromTheQuoteAndHasPriority() throws Exception {
        JSONObject answer = retailerListing()
                .put("payment_request", "PayNow me directly")
                .put("contact_request", "Message me on Telegram")
                .put("seller_rating_count", 0)
                .put("reason", "The seller seems unproven.");
        Verdict first = VerdictParser.parse(answer.toString());
        Verdict second = VerdictParser.parse(answer.put("reason", "It's a price issue.").toString());

        assertEquals(Verdict.Level.RED, first.level);
        assertEquals(first.reason, second.reason);
        assertEquals("PayNow me directly", first.flags.get(0).evidence);
        assertTrue(first.spokenText().contains("PayNow me directly"));
    }

    @Test
    public void missingDetailsSayWhatToShowNext() throws Exception {
        Verdict verdict = VerdictParser.parse(new JSONObject().put("screen_type", "listing")
                .put("price", "S$129").toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertFalse(verdict.reason.contains("unproven"));
        assertTrue(verdict.nextStep.contains("full listing title"));
        assertTrue(verdict.nextStep.contains("Tap the Check pill again to take a new screenshot."));
    }

    @Test
    public void productRatingAndSalesAlonePromptANewScreenshot() throws Exception {
        JSONObject answer = retailerListing();
        answer.remove("store_badge");
        Verdict verdict = VerdictParser.parse(answer.toString());

        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(52, verdict.trustScore.percent);
        assertTrue(verdict.nextStep.contains("scroll to the shop details"));
        assertTrue(verdict.spokenText().contains("Tap the Check pill again to take a new screenshot."));

        answer.remove("price");
        Verdict missingPrice = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, missingPrice.level);
        assertEquals(52, missingPrice.trustScore.percent);
        assertTrue(missingPrice.nextStep.contains("show the price"));
        assertTrue(missingPrice.nextStep.contains("Tap the Check pill again to take a new screenshot."));
    }

    @Test
    public void itemReviewsArePreservedWhenModelFillsMissingShopStatsWithZeros() throws Exception {
        JSONObject answer = new JSONObject().put("screen_type", "listing")
                .put("listing_kind", "product").put("listed_item", "Example speaker")
                .put("item_evidence", "Example speaker").put("price", "S$129")
                .put("product_rating", "4.8 stars (262 reviews)")
                .put("seller_rating", 0).put("seller_rating_count", 0);
        Verdict verdict = VerdictParser.parse(answer.toString());

        assertFalse(verdict.reason.contains("0 out of 5"));
        assertTrue(verdict.reason.contains("Shop rating: NIL"));
        assertTrue(verdict.reason.contains("Item rating: 4.8 stars (262 reviews)"));
        assertTrue(verdict.flags.isEmpty());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(53, verdict.trustScore.percent);
        assertTrue(verdict.scoreBreakdown.stream().anyMatch(row -> row.label().equals("Shop ratings")
                && row.effect().equals("NIL") && row.evidence().contains("Rating count: NIL")));

        answer.remove("seller_rating");
        answer.remove("seller_rating_count");
        Verdict hiddenShopRatings = VerdictParser.parse(answer.toString());
        assertEquals(verdict.trustScore.percent, hiddenShopRatings.trustScore.percent);
        assertEquals(verdict.scoreBreakdown, hiddenShopRatings.scoreBreakdown);
    }

    @Test
    public void zeroShopRatingsNeedAnExplicitQuoteAndMeanLimitedHistory() throws Exception {
        JSONObject answer = retailerListing().put("seller_rating", 0).put("seller_rating_count", 0)
                .put("seller_rating_count_evidence", "0 shop ratings");
        answer.remove("store_badge");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertTrue(verdict.flags.isEmpty());
        assertTrue(verdict.nextStep.contains("0 shop ratings"));
        Verdict missingCount = VerdictParser.parse(answer.put("seller_rating_count_evidence", "").toString());
        assertFalse(missingCount.nextStep.contains("0 shop ratings"));
    }

    @Test
    public void aComparablePriceWithWeakSellerEvidenceShowsBothReasons() throws Exception {
        Verdict verdict = VerdictParser.parse(retailerListing()
                .put("price_reference", "S$499")
                .put("seller_rating", 2.5).put("seller_rating_count", 20).toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertTrue(verdict.reason.contains("S$129"));
        assertTrue(verdict.reason.contains("S$499"));
        assertTrue(verdict.reason.contains("2.5 out of 5 from 20 shop ratings"));
    }

    @Test
    public void scrollCaptureDoesNotLowerTheScoreUsingAReferenceFromTheScroll() throws Exception {
        String extraction = retailerListing().put("price_reference", "S$499 beside a recommended item").toString();
        Verdict verdict = VerdictParser.parse(extraction, 3);
        assertEquals("", verdict.listingCapture.evidence().priceReference());
        assertTrue(verdict.flags.isEmpty());
        assertEquals(67, verdict.trustScore.percent);
    }

    @Test
    public void repeatCheckUsesOnlyIdenticalImagesAndExpires() throws Exception {
        LastAiCheck cache = new LastAiCheck();
        byte[] first = {1, 2, 3};
        byte[] second = {4, 5};
        byte[] original = LastAiCheck.fingerprint(List.of(first, second));
        Verdict result = VerdictParser.parse(retailerListing().toString());
        assertNull(cache.find(original, 1_000));
        cache.remember(original, result, 1_000);
        assertEquals(result, cache.find(LastAiCheck.fingerprint(
                List.of(new byte[]{1, 2, 3}, new byte[]{4, 5})), 1_001));
        assertNull(cache.find(LastAiCheck.fingerprint(List.of(first)), 1_002));
        assertNull(cache.find(LastAiCheck.fingerprint(List.of(second, first)), 1_002));
        assertNull(cache.find(LastAiCheck.fingerprint(List.of(first, new byte[]{4, 6})), 1_002));
        assertNull(cache.find(original, 31_000));
    }

    @Test
    public void identifiesACoverAndItsSelectedOptionWithLimitedShopEvidence() throws Exception {
        JSONObject answer = retailerListing();
        answer.remove("store_badge");
        answer.put("listing_kind", "accessory")
                .put("listed_item", "Protective cover for JBL Flip 7")
                .put("selected_option", "Black")
                .put("item_evidence", "Silicone cover for JBL Flip 7")
                .put("price", "S$9.90");
        Verdict verdict = VerdictParser.parse(answer.toString());

        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(52, verdict.trustScore.percent);
        assertEquals("Limited shop evidence", verdict.headline);
        assertTrue(verdict.reason.contains("shop rating and rating count"));
        assertTrue(verdict.item.accessory);
        assertTrue(verdict.item.canConfirm());
        assertEquals("Protective cover for JBL Flip 7", verdict.item.title());
        assertEquals("Black", verdict.item.option);
        assertTrue(verdict.spokenText().contains("This is an accessory"));
        assertEquals(verdict.item, verdict.withSource(Verdict.Source.AI, "Reused", 25).item);
    }

    @Test
    public void mixedOptionsNeedAnExplicitSelectionBeforeConfirmation() throws Exception {
        JSONObject answer = retailerListing().put("listing_kind", "option_unclear")
                .put("listed_item", "JBL Flip 7").put("selected_option", "Black case");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(52, verdict.trustScore.percent);
        assertFalse(verdict.item.canConfirm());
        assertEquals("Selected option unclear", verdict.item.title());
        assertTrue(verdict.nextStep.contains("select the one you want"));

        answer.put("listing_kind", "accessory").put("item_evidence", "");
        Verdict ungrounded = VerdictParser.parse(answer.toString());
        assertFalse(ungrounded.item.canConfirm());
        assertEquals("Item unclear", ungrounded.item.title());
    }

    @Test
    public void identifyingAnItemKeepsPaymentWarningsFirst() throws Exception {
        JSONObject answer = retailerListing().put("payment_request", "PayNow me directly");
        Verdict verdict = VerdictParser.parse(answer.toString());
        assertEquals(Verdict.Level.RED, verdict.level);
        assertTrue(verdict.item.canConfirm());
        String readAloud = verdict.spokenText();
        assertTrue(readAloud.indexOf("Don't send money") < readAloud.indexOf("What Scout sees"));
    }
}
