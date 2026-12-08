package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PriceComparisonTest {
    private static final String TITLE = "DJI Osmo Action 4 Adventure Combo";
    private static final String URL = "https://www.google.com/shopping/product/123";

    private static JSONObject listing() throws Exception {
        return new JSONObject().put("screen_type", "listing").put("listing_kind", "product")
                .put("listed_item", TITLE).put("item_evidence", TITLE)
                .put("price_search_model", "DJI Osmo Action 4").put("price_search_variant", "Adventure Combo")
                .put("price_search_new", true).put("seller_name", "Listing Shop").put("price", "$271.15");
    }

    private static JSONObject offer(String seller, String title, String price) throws Exception {
        return new JSONObject().put("seller", seller).put("title", title).put("price", price)
                .put("product_link", URL);
    }

    @Test public void usesComparableOffersToCalculateAnAverageMedianAndLowPriceWarning() throws Exception {
        Verdict verdict = VerdictParser.parse(listing().toString());
        PriceComparison.Query query = verdict.priceQuery;
        assertNotNull(query);
        assertEquals(27_115, query.listingCents());
        assertEquals(TITLE, query.product());
        assertTrue(ShoppingSearch.requestUrl(query).contains("gl=sg&hl=en&condition=new"));
        assertTrue(ShoppingSearch.requestUrl(query).endsWith("q=DJI+Osmo+Action+4+Adventure+Combo"));
        assertFalse(ShoppingSearch.requestUrl(query).contains("Listing+Shop"));

        JSONArray offers = new JSONArray().put(offer("Camera Shop", TITLE, "S$400"))
                .put(offer("Second Shop", TITLE, "SGD 420.00"))
                .put(offer("Third Shop", TITLE, "$500.00"))
                .put(offer("Camera-Shop", TITLE, "S$200"))
                .put(offer("Listing Shop", TITLE, "S$271.15"))
                .put(offer("Different model", "DJI Osmo Action 5 Adventure Combo", "S$350"))
                .put(offer("Different bundle", "DJI Osmo Action 4 Standard Combo", "S$260"))
                .put(offer("Different model suffix", "DJI Osmo Action 4 Pro Adventure Combo", "S$260"))
                .put(offer("Accessory shop", TITLE + " replacement case", "S$21"))
                .put(offer("Used shop", "Used " + TITLE, "S$350"))
                .put(offer("Foreign currency", TITLE, "US$250"))
                .put(offer("Financing", TITLE, "$90").put("installment", new JSONObject()))
                .put(offer("Unusable source", TITLE, "$800").put("product_link", "https://untrusted.test/"));
        PriceComparison result = PriceComparison.fromShoppingResults(query,
                new JSONObject().put("shopping_results", offers));

        assertEquals(3, result.offers().size());
        assertEquals(44_000, result.averageCents());
        assertEquals(42_000, result.medianCents());
        assertEquals(40_000, result.lowestCents());
        assertEquals(50_000, result.highestCents());
        assertEquals(35, result.percentBelowMedian());
        assertTrue(result.unusuallyLow());
    }

    @Test public void leavesSparseResultsAndPricesInsideTheOfferRangeUnflagged() throws Exception {
        PriceComparison.Query query = VerdictParser.parse(listing().toString()).priceQuery;
        JSONArray offers = new JSONArray().put(offer("One", TITLE, "$250"))
                .put(offer("Two", TITLE, "$420"));
        PriceComparison sparse = PriceComparison.fromShoppingResults(query,
                new JSONObject().put("shopping_results", offers));
        assertFalse(sparse.hasEstimate());
        assertFalse(sparse.unusuallyLow());

        offers.put(offer("Three", TITLE, "$450"));
        PriceComparison inRange = PriceComparison.fromShoppingResults(query,
                new JSONObject().put("shopping_results", offers));
        assertTrue(inRange.hasEstimate());
        assertFalse(inRange.unusuallyLow());
    }

    @Test public void aReadableNewModelCanHaveAnUnclearPriceOrVariant() throws Exception {
        JSONObject answer = listing().put("price_search_new", false);
        assertNull(VerdictParser.parse(answer.toString()).priceQuery);
        answer.put("price_search_new", true).put("price_search_model", "DJI Osmo Action 5");
        assertNull(VerdictParser.parse(answer.toString()).priceQuery);
        answer.put("price_search_model", "DJI Osmo Action 4").put("price", "$120–$350");
        PriceComparison.Query query = VerdictParser.parse(answer.toString()).priceQuery;
        assertTrue(query.referenceOnly());
        assertEquals(0, query.listingCents());
        answer.put("price", "$19").put("listing_kind", "accessory");
        assertNull(VerdictParser.parse(answer.toString()).priceQuery);

        answer.put("listing_kind", "option_unclear").put("listing_title", "DJI Osmo Action 4")
                .put("price_search_variant", "").put("price_search_variant_unclear", true);
        assertTrue(VerdictParser.parse(answer.toString()).priceQuery.referenceOnly());
    }

    @Test public void retailerRangeCanCoverAnUnclearOptionWithoutMakingAPriceWarning() throws Exception {
        PriceComparison.Query query = new PriceComparison.Query("Crocs Classic Clog", "", "", 600, true);
        JSONArray offers = new JSONArray().put(offer("One", "Crocs Classic Clog Black", "$50"))
                .put(offer("Two", "Crocs Classic Clog White", "$60"))
                .put(offer("Three", "Crocs Classic Clog Pink", "$70"))
                .put(offer("Different model", "Crocs Classic Clog Platform", "$90"));
        PriceComparison result = PriceComparison.fromShoppingResults(query,
                new JSONObject().put("shopping_results", offers));
        assertTrue(result.hasEstimate());
        assertEquals(5_000, result.lowestCents());
        assertEquals(7_000, result.highestCents());
        assertFalse(result.unusuallyLow());
    }
}
