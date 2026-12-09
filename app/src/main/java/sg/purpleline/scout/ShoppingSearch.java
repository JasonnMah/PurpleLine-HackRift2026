package sg.purpleline.scout;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** Checks the official brand price first, then compares Singapore shopping offers if needed. */
final class ShoppingSearch {
    private static final String PRICE_ROUTE = "/v1/prices";
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    private static final int MAX_BRAND_PAGE_BYTES = 5_000_000;

    private ShoppingSearch() {}

    interface PageFetcher {
        String get(String url) throws IOException;
    }

    static boolean available() {
        return BuildConfig.SCOUT_PRICE_SEARCH && !RelayClient.baseUrl(BuildConfig.SCOUT_RELAY_URL, BuildConfig.DEBUG).isEmpty();
    }

    static String requestUrl(PriceComparison.Query query) {
        return PRICE_ROUTE + "?engine=google_shopping&gl=sg&hl=en&condition=new&q=" + query.encodedProduct();
    }

    static String officialRequestUrl(String brandScope, PriceComparison.Query query) {
        return PRICE_ROUTE + "?engine=google&gl=sg&hl=en&q="
                + PriceComparison.encode("site:" + brandScope + " " + query.product() + " buy");
    }

    static PriceComparison compare(PriceComparison.Query query) {
        return compare(query, available(), ShoppingSearch::download);
    }

    static PriceComparison compare(PriceComparison.Query query, boolean canSearch, PageFetcher fetch) {
        PriceComparison.OfficialPrice official = OfficialPrices.find(query, canSearch, fetch);
        if (official != null) return PriceComparison.official(query, official);
        if (!canSearch) return failed(query, "Scout couldn't verify an official price. Open Google Shopping to compare offers.");

        try {
            return PriceComparison.fromShoppingResults(query, new JSONObject(fetch.get(requestUrl(query))));
        } catch (IOException | JSONException error) {
            return failed(query, "Scout couldn't load online prices. Try again or open Google Shopping.");
        }
    }

    private static String download(String url) throws IOException {
        HttpURLConnection connection = null;
        boolean searchApi = url.startsWith(PRICE_ROUTE + "?");
        try {
            String endpoint = searchApi ? RelayClient.baseUrl(BuildConfig.SCOUT_RELAY_URL, BuildConfig.DEBUG) + url : url;
            connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setConnectTimeout(searchApi ? 6_000 : 3_000);
            connection.setReadTimeout(searchApi ? 15_000 : 5_000);
            connection.setInstanceFollowRedirects(false);
            if (searchApi) {
                connection.setRequestProperty("Accept", "application/json");
            } else {
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            }
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Price source unavailable");
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int limit = searchApi ? MAX_RESPONSE_BYTES : MAX_BRAND_PAGE_BYTES;
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (bytes.size() + count > limit) throw new IOException("Price response too large");
                    bytes.write(buffer, 0, count);
                }
                return bytes.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static PriceComparison failed(PriceComparison.Query query, String message) {
        return new PriceComparison(query, null, Collections.emptyList(), message);
    }
}
