package sg.purpleline.scout;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ListingCaptureTest {
    private static JSONObject listing(String seller) throws Exception {
        return new JSONObject().put("screen_type", "listing").put("marketplace", "shopee")
                .put("listing_kind", "product").put("listed_item", "JBL Flip 7")
                .put("listing_title", "JBL Flip 7 Portable Bluetooth Speaker")
                .put("item_evidence", "JBL Flip 7 Portable Bluetooth Speaker")
                .put("selected_option", "Black").put("price", "S$129")
                .put("seller_name", seller).put("product_rating", "4.8 stars (262 ratings)")
                .put("quantity_sold", "1k+ sold");
    }

    private static JSONObject shop(String seller) throws Exception {
        return new JSONObject().put("screen_type", "shop_profile").put("marketplace", "shopee")
                .put("seller_name", seller).put("seller_rating", 4.9).put("seller_rating_count", 310);
    }

    private static Verdict check(JSONObject screen) throws Exception {
        return VerdictParser.parse(screen.toString());
    }

    @Test public void linkedShopScreenAddsRatingsWithoutReplacingTheFirstProductFacts() throws Exception {
        Verdict first = check(listing("Example Store"));
        ListingCapture second = check(shop("example store")).listingCapture;
        assertEquals(55, first.trustScore.percent);
        assertEquals(ListingCapture.Match.LINKED, first.listingCapture.match(second));
        assertFalse(second.canStart());

        Verdict combined = VerdictParser.combineListingViews(first.listingCapture, second, false);
        assertEquals(80, combined.trustScore.percent);
        assertEquals(Verdict.Level.GREEN, combined.level);
        assertTrue(combined.reason.contains("4.8 stars (262 ratings)"));
        assertTrue(combined.reason.contains("1k+ sold"));
        assertTrue(combined.reason.contains("Price: S$129"));
        assertTrue(combined.reason.contains("Shop rating: 4.9 out of 5"));
        assertEquals("Black", combined.item.option);
        assertNull(combined.listingCapture);
    }

    @Test public void confirmationIsRequiredWhenOnlyTheSecondViewNamesTheSeller() throws Exception {
        ListingCapture first = check(listing("")).listingCapture;
        ListingCapture second = check(shop("Example Store")).listingCapture;
        assertEquals(ListingCapture.Match.CONFIRM_SELLER, first.match(second));
        assertThrows(IllegalArgumentException.class, () -> VerdictParser.combineListingViews(first, second, false));
        assertEquals(80, VerdictParser.combineListingViews(first, second, true).trustScore.percent);
    }

    @Test public void differentSellersPlatformsOptionsOrPricesCannotBeCombined() throws Exception {
        ListingCapture first = check(listing("Example Store")).listingCapture;
        ListingCapture otherSeller = check(shop("Another Store")).listingCapture;
        assertEquals(ListingCapture.Match.DIFFERENT, first.match(otherSeller));
        assertThrows(IllegalArgumentException.class, () -> VerdictParser.combineListingViews(first, otherSeller, true));
        assertEquals(ListingCapture.Match.DIFFERENT,
                first.match(check(shop("Example Store").put("marketplace", "lazada")).listingCapture));
        assertEquals(ListingCapture.Match.DIFFERENT,
                first.match(check(listing("Example Store").put("selected_option", "Blue")).listingCapture));
        assertEquals(ListingCapture.Match.DIFFERENT,
                first.match(check(listing("Example Store").put("price", "$139")).listingCapture));
        assertEquals(ListingCapture.Match.INCOMPLETE, first.match(first));
    }

    @Test public void warningsFromTheAddedViewTakePriority() throws Exception {
        ListingCapture first = check(listing("Example Store")
                .put("seller_rating", 4.9).put("seller_rating_count", 200)).listingCapture;
        ListingCapture second = check(shop("Example Store").put("seller_rating", 2.5)).listingCapture;
        assertEquals(35, VerdictParser.combineListingViews(first, second, false).trustScore.percent);

        ListingCapture payment = check(shop("Example Store")
                .put("payment_request", "PayNow me directly")).listingCapture;
        Verdict combined = VerdictParser.combineListingViews(first, payment, false);
        assertEquals(Verdict.Level.RED, combined.level);
        assertEquals(0, combined.trustScore.percent);
    }
}
