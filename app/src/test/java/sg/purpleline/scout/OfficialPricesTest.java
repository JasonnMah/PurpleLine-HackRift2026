package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class OfficialPricesTest {
    private static final String SONY_URL = "https://store.sony.com.sg/products/wh-1000xm6";
    private static final String SONY_TITLE = "WH-1000XM6 Black";

    @Test public void iphoneProMaxWithoutStorageUsesTheOfficialModelRange() throws Exception {
        String family = "https://www.apple.com/sg/shop/buy-iphone/iphone-18-pro";
        String selected = family + "/6.9-inch-display-256gb-black";
        String search = new JSONObject().put("organic_results", new JSONArray().put(
                new JSONObject().put("title", "Buy iPhone 18 Pro Max 256GB Black - Apple (SG)")
                        .put("link", selected))).toString();
        String productPage = product("iPhone 18 Pro Max 256GB Black", "Offer", "SGD", "2099.00");
        String familyPage = """
                <script type="application/json" id="metrics">
                {"data":{"currency":"SGD","products":[
                  {"name":"iPhone 18 Pro 256GB Black","price":{"fullPrice":1899}},
                  {"name":"iPhone 18 Pro Max 256GB Black","price":{"fullPrice":2099}},
                  {"name":"iPhone 18 Pro Max 512GB Black","price":{"fullPrice":2399}},
                  {"name":"iPhone 18 Pro Max 2TB Burgundy","price":{"fullPrice":3899}}
                ]}}
                </script>
                """;
        PriceComparison.Query query = new PriceComparison.Query("Apple iPhone 18 Pro Max", "", "", 197_900);
        List<String> requests = new ArrayList<>();
        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            requests.add(url);
            if (url.contains("engine=google&")) return search;
            if (family.equals(url)) return familyPage;
            if (selected.equals(url)) return productPage;
            return "{}";
        });

        assertNotNull("An official Pro Max model reference should be shown", result.officialOffer());
        assertEquals(209_900, result.officialOffer().cents());
        assertEquals(389_900, result.officialPrice().highestCents());
        assertTrue(result.officialPrice().referenceOnly());
        assertEquals(family, result.officialOffer().sourceUrl());
        assertFalse(result.unusuallyLow());
        assertTrue(requests.stream().noneMatch(url -> url.contains("engine=google_shopping&")));
    }

    @Test public void oneOfficialJblPriceIsEnoughForTheUsersListing() throws Exception {
        JSONObject screenshot = new JSONObject()
                .put("screen_type", "listing").put("listing_kind", "product")
                .put("listed_item", "Flip 7 Portable Bluetooth Speaker")
                .put("item_evidence", "Flip 7 Portable Bluetooth Speaker")
                .put("price_search_model", "Flip 7 Portable Bluetooth Speaker")
                .put("price_search_new", true).put("price", "S$22.90");
        PriceComparison.Query query = VerdictParser.parse(screenshot.toString()).priceQuery;
        assertNotNull(query);
        List<String> requests = new ArrayList<>();
        PriceComparison result = ShoppingSearch.compare(query, false, url -> {
            requests.add(url);
            return "<h1 itemprop=\"name\">JBL Flip 7 </h1><span class=\"price-sales\">S$ 209.00</span>"
                    + "<div data-product-id=\"JBLFLIP7BLK\"></div>";
        });

        assertEquals(1, requests.size());
        assertTrue(requests.get(0).startsWith("https://www.jbl.com.sg/bluetooth-portables/FLIP-7.html"));
        assertNotNull(result.officialOffer());
        assertEquals(20_900, result.officialOffer().cents());
        assertEquals(89, result.percentBelowOfficial());
        assertTrue(result.unusuallyLow());
        assertTrue(result.offers().isEmpty());
        assertFalse(result.hasEstimate());
    }

    @Test public void fetchesTheOfficialPageAndSkipsTheRetailerSearchOnSuccess() throws Exception {
        PriceComparison.Query query = new PriceComparison.Query("Sony WH-1000XM6", "Black", "Listing Shop", 20_000);
        List<String> requests = new ArrayList<>();
        String searchResult = searchResults().toString();
        String brandPage = product(SONY_TITLE, "Offer", "SGD", "479.00");

        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            requests.add(url);
            if (url.contains("engine=google&")) return searchResult;
            if (SONY_URL.equals(url)) return brandPage;
            fail("Unexpected lookup: " + url);
            return "";
        });

        assertEquals(2, requests.size());
        assertTrue(requests.get(0).contains("site%3Astore.sony.com.sg%2Fproducts%2F"));
        assertEquals(SONY_URL, requests.get(1));
        assertEquals("Sony Store Singapore", result.officialOffer().seller());
        assertEquals(47_900, result.officialOffer().cents());
    }

    @Test public void go4UsesTheBrandPageBeforeTheRetailerFallback() throws Exception {
        String brandPage = "https://www.jbl.com.sg/bluetooth-portables/GO-4.html";
        String html = "<h1 itemprop=\"name\">JBL Go 4</h1>"
                + "<span class=\"price-sales\">S$ 89.00</span><div data-product-id=\"JBLGO4BLK\"></div>";
        List<String> requests = new ArrayList<>();
        ShoppingSearch.PageFetcher fetch = url -> {
            requests.add(url);
            if (brandPage.equals(url)) return html;
            throw new IOException("Unexpected lookup");
        };

        PriceComparison reference = ShoppingSearch.compare(new PriceComparison.Query("JBL Go 4", "", "", 3_913),
                false, fetch);
        assertEquals(List.of(brandPage), requests);
        assertNotNull(reference.officialOffer());
        assertEquals(8_900, reference.officialOffer().cents());
        assertTrue(reference.officialPrice().referenceOnly());
        assertFalse(reference.unusuallyLow());

        requests.clear();
        PriceComparison.Query black = new PriceComparison.Query("JBL Go 4", "Black", "", 3_913);
        PriceComparison exact = ShoppingSearch.compare(black, true, fetch);
        assertEquals(List.of(brandPage), requests);
        assertEquals(56, exact.percentBelowOfficial());
        assertTrue(exact.unusuallyLow());
        assertFalse(OfficialPrices.hasDirectPage(new PriceComparison.Query("JBL Go 4", "Red", "", 3_913)));
        assertNull(ShoppingSearch.compare(black, false, url -> html.replace("JBLGO4BLK", "JBLGO4RED")).officialOffer());
    }

    @Test public void requiresThreeMatchingRetailersWhenOfficialPricesCannotBeVerified() throws Exception {
        PriceComparison.Query query = new PriceComparison.Query("Sony WH-1000XM6", "Black", "Listing Shop", 20_000);
        JSONArray retailerRows = new JSONArray();
        for (String seller : List.of("Shop One", "Shop Two", "Shop Three")) {
            retailerRows.put(new JSONObject().put("title", "Sony " + SONY_TITLE).put("seller", seller).put("price", "S$400")
                    .put("product_link", "https://www.google.com/shopping/product/45"));
        }
        String searchResult = searchResults().toString();
        String wrongVariant = product("WH-1000XM6 White", "Offer", "SGD", "479.00");
        String aggregate = product(SONY_TITLE, "AggregateOffer", "SGD", "479.00");
        String shoppingResult = new JSONObject().put("shopping_results", retailerRows).toString();
        List<String> requests = new ArrayList<>();
        PriceComparison fallback = ShoppingSearch.compare(query, true, url -> {
            requests.add(url);
            if (url.contains("engine=google&")) return searchResult;
            if (SONY_URL.equals(url)) return wrongVariant + aggregate;
            if (url.contains("engine=google_shopping&")) return shoppingResult;
            throw new IOException("Untrusted URL");
        });

        assertEquals(3, requests.size());
        assertTrue(requests.get(2).contains("engine=google_shopping&"));
        assertNull(fallback.officialOffer());
        assertTrue(fallback.hasEstimate());
        assertEquals(40_000, fallback.medianCents());
    }

    @Test public void opensAnAppleModelPageAndUsesTheExactStoragePrice() throws Exception {
        String page = "https://www.apple.com/sg/shop/buy-iphone/iphone-17";
        String search = new JSONObject().put("organic_results", new JSONArray().put(
                new JSONObject().put("title", "Buy iPhone 17 - Apple (SG)").put("link", page))).toString();
        String html = """
                <script type="application/json" id="metrics">
                {"data":{"currency":"SGD","products":[
                  {"name":"iPhone 17 256GB Black","price":{"fullPrice":1299}},
                  {"name":"iPhone 17 512GB Black","price":{"fullPrice":1599}},
                  {"name":"iPhone 17 512GB Lavender","price":{"fullPrice":1599}}
                ]}}
                </script>
                """;
        PriceComparison.Query query = new PriceComparison.Query("Apple iPhone 17", "Black 512GB", "", 80_000);
        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            if (url.contains("engine=google&")) return search;
            if (page.equals(url)) return html;
            throw new AssertionError("Unexpected fallback: " + url);
        });

        assertEquals("iPhone 17 512GB Black", result.officialOffer().title());
        assertEquals(159_900, result.officialOffer().cents());
        assertFalse(result.officialPrice().referenceOnly());
    }

    @Test public void usesSamsungStorageAndFinishToSelectTheOfficialSku() throws Exception {
        String page = "https://www.samsung.com/sg/smartphones/galaxy-s26-ultra/buy/";
        String offerPage = page + "?SM-S948BZKBXSP";
        String search = new JSONObject().put("organic_results", new JSONArray().put(
                new JSONObject().put("title", "Buy Samsung Galaxy S26 Ultra | Samsung Singapore")
                        .put("link", page))).toString();
        String html = """
                <script type="application/ld+json">
                {"@type":"ProductGroup","name":"Galaxy S26 Ultra","hasVariant":[
                  {"@type":"Product","name":"Galaxy S26 Ultra 256 GB｜12 GB Black",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"2028","url":"%s"}},
                  {"@type":"Product","name":"Galaxy S26 Ultra 512 GB｜12 GB Black",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"2328"}}
                ]}
                </script>
                """.formatted(offerPage);
        PriceComparison.Query query = new PriceComparison.Query("Samsung Galaxy S26 Ultra", "Black 256GB", "", 80_000);
        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            if (url.contains("engine=google&")) return search;
            if (page.equals(url)) return html;
            throw new AssertionError("Unexpected fallback: " + url);
        });

        assertEquals(202_800, result.officialOffer().cents());
        assertEquals(offerPage, result.officialOffer().sourceUrl());
        assertFalse(result.officialPrice().referenceOnly());
    }

    @Test public void unclearStorageReturnsASamsungRangeWithoutIncludingDifferentModels() throws Exception {
        String page = "https://www.samsung.com/sg/smartphones/galaxy-s26-ultra/buy/";
        String search = new JSONObject().put("organic_results", new JSONArray().put(
                new JSONObject().put("title", "Buy Samsung Galaxy S26 Ultra | Samsung Singapore")
                        .put("link", page))).toString();
        String html = """
                <script type="application/ld+json">
                {"@type":"ProductGroup","name":"Galaxy S26 Ultra","hasVariant":[
                  {"@type":"Product","name":"Galaxy S26 Ultra 256 GB｜12 GB Black",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"2028"}},
                  {"@type":"Product","name":"Galaxy S26 Ultra 512 GB｜12 GB Black",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"2328"}},
                  {"@type":"Product","name":"Galaxy S26 Ultra 1 TB｜16 GB White",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"2628"}},
                  {"@type":"Product","name":"Galaxy S26 Ultra 256 GB Case",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"48"}},
                  {"@type":"Product","name":"Galaxy S26 Plus 256 GB",
                   "offers":{"@type":"Offer","priceCurrency":"SGD","price":"1598"}}
                ]}
                </script>
                """;
        PriceComparison.Query query = new PriceComparison.Query("Samsung Galaxy S26 Ultra", "", "", 60_000, true);
        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            if (url.contains("engine=google&")) return search;
            if (page.equals(url)) return html;
            throw new AssertionError("Unexpected market fallback: " + url);
        });
        assertTrue(result.officialPrice().referenceOnly());
        assertEquals(202_800, result.officialOffer().cents());
        assertEquals(262_800, result.officialPrice().highestCents());
        assertFalse(result.unusuallyLow());
    }

    @Test public void combinesVerifiedSonyOptionsFromSeparateOfficialPages() throws Exception {
        String black = SONY_URL + "-black";
        String white = SONY_URL + "-white";
        String search = new JSONObject().put("organic_results", new JSONArray()
                .put(new JSONObject().put("title", "WH-1000XM6 Black").put("link", black))
                .put(new JSONObject().put("title", "WH-1000XM6 White").put("link", white))).toString();
        String blackPage = product("WH-1000XM6 Black", "Offer", "SGD", "479.00");
        String whitePage = product("WH-1000XM6 White", "Offer", "SGD", "509.00");
        PriceComparison.Query query = new PriceComparison.Query("Sony WH-1000XM6", "", "", 20_000, true);
        PriceComparison result = ShoppingSearch.compare(query, true, url -> {
            if (url.contains("engine=google&")) return search;
            if (black.equals(url)) return blackPage;
            if (white.equals(url)) return whitePage;
            throw new AssertionError("Unexpected market fallback: " + url);
        });
        assertTrue(result.officialPrice().referenceOnly());
        assertEquals(47_900, result.officialOffer().cents());
        assertEquals(50_900, result.officialPrice().highestCents());
        assertEquals(black, result.officialOffer().sourceUrl());
        assertEquals(white, result.officialPrice().upper().sourceUrl());
        assertFalse(result.unusuallyLow());
    }

    private static JSONObject searchResults() throws Exception {
        return new JSONObject().put("organic_results", new JSONArray()
                .put(new JSONObject().put("title", SONY_TITLE).put("link", "https://store.sony.com.sg.example.com/products/wh-1000xm6"))
                .put(new JSONObject().put("title", SONY_TITLE).put("link", SONY_URL)));
    }

    private static String product(String name, String offerType, String currency, String price) throws Exception {
        JSONObject data = new JSONObject().put("@type", "Product").put("name", name)
                .put("offers", new JSONObject().put("@type", offerType)
                        .put("priceCurrency", currency).put("price", price));
        return "<script type=\"application/ld+json\">" + data + "</script>";
    }
}
