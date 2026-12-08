package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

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
    }

    @Test
    public void lowShopRatingsRequireAnExplicitShopCount() throws Exception {
        Verdict verdict = VerdictParser.parse(retailerListing()
                .put("seller_rating_count", 0).toString());
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals("0 shop ratings", verdict.flags.get(0).evidence);
    }

    @Test
    public void aComparablePriceWithWeakSellerEvidenceShowsBothReasons() throws Exception {
        Verdict verdict = VerdictParser.parse(retailerListing()
                .put("price_reference", "S$499 at another shop")
                .put("seller_recent", "Joined 3 days ago").toString());
        assertEquals(Verdict.Level.RED, verdict.level);
        assertTrue(verdict.reason.contains("S$129"));
        assertTrue(verdict.reason.contains("S$499"));
        assertTrue(verdict.reason.contains("Joined 3 days ago"));
    }

    @Test
    public void repeatCheckUsesOnlyIdenticalImagesAndExpires() throws Exception {
        LastAiCheck cache = new LastAiCheck();
        byte[] original = LastAiCheck.fingerprint(new byte[]{1, 2, 3});
        Verdict result = VerdictParser.parse(retailerListing().toString());
        assertNull(cache.find(original, 1_000));
        cache.remember(original, result, 1_000);
        assertEquals(result, cache.find(LastAiCheck.fingerprint(new byte[]{1, 2, 3}), 1_001));
        assertNull(cache.find(LastAiCheck.fingerprint(new byte[]{1, 2, 4}), 1_002));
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
        assertEquals(50, verdict.trustScore.percent);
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
        assertEquals(70, verdict.trustScore.percent);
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
