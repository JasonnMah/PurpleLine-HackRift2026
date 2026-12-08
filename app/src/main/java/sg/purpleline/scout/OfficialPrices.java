package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads product prices from known Singapore brand sites, never from search snippets. */
final class OfficialPrices {
    private static final String JBL_FLIP_7_BLACK = "https://www.jbl.com.sg/bluetooth-portables/FLIP-7.html"
            + "?dwvar_FLIP-7_color=Black-GLOBAL-Current";
    private static final Pattern JSON_LD = Pattern.compile(
            "<script\\b[^>]*\\btype\\s*=\\s*['\"]application/ld\\+json['\"][^>]*>(.*?)</script\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern JBL_TITLE = Pattern.compile(
            "<h1\\b[^>]*\\bitemprop=\"name\"[^>]*>\\s*([^<]+)</h1>", Pattern.CASE_INSENSITIVE);
    private static final Pattern JBL_PRICE = Pattern.compile(
            "<span\\b[^>]*\\bclass=\"price-sales\"[^>]*>\\s*([^<]+)</span>", Pattern.CASE_INSENSITIVE);
    private static final Pattern APPLE_VARIANTS = Pattern.compile(
            "<script\\b[^>]*\\bid\\s*=\\s*['\"]metrics['\"][^>]*>(.*?)</script\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern SAMSUNG_STORAGE_AND_MEMORY = Pattern.compile(
            "(\\d+\\s*(?:GB|TB))\\s*[｜|]\\s*(\\d+\\s*GB)", Pattern.CASE_INSENSITIVE);

    private OfficialPrices() {}

    private enum Brand {
        JBL("JBL Singapore", "www.jbl.com.sg", "/",
                "(?:jbl|flip 7)\\b.*"),
        SONY("Sony Store Singapore", "store.sony.com.sg", "/products/",
                "(?:sony\\b|wh [0-9]|wf [0-9]).*"),
        APPLE("Apple Singapore", "www.apple.com", "/sg/shop/buy-",
                "(?:apple|iphone|ipad|airpods|macbook)\\b.*"),
        SAMSUNG("Samsung Singapore", "www.samsung.com", "/sg/",
                "(?:samsung|galaxy)\\b.*");

        final String label;
        final String host;
        final String productPath;
        final Pattern models;

        Brand(String label, String host, String productPath, String models) {
            this.label = label;
            this.host = host;
            this.productPath = productPath;
            this.models = Pattern.compile(models);
        }

        boolean accepts(String url) {
            try {
                URI uri = URI.create(url);
                String path = uri.getPath();
                return "https".equalsIgnoreCase(uri.getScheme()) && host.equalsIgnoreCase(uri.getHost())
                        && uri.getPort() == -1 && uri.getUserInfo() == null
                        && path != null && path.startsWith(productPath) && !path.contains("..")
                        && (this != JBL || path.endsWith(".html"));
            } catch (IllegalArgumentException error) {
                return false;
            }
        }
    }

    static boolean hasDirectPage(PriceComparison.Query query) {
        return PriceComparison.normalise(query.model())
                .matches("(?:jbl )?flip 7(?: portable bluetooth speaker)?(?: black)?")
                && (query.variant().isEmpty() || "black".equals(PriceComparison.normalise(query.variant())));
    }

    static PriceComparison.Offer find(PriceComparison.Query query, boolean canSearch, ShoppingSearch.PageFetcher fetch) {
        String model = PriceComparison.normalise(query.model());
        Brand brand = null;
        for (Brand candidate : Brand.values()) {
            if (candidate.models.matcher(model).matches()) {
                brand = candidate;
                break;
            }
        }
        if (brand == null) return null;
        if (hasDirectPage(query)) {
            PriceComparison.Offer direct = read(query, brand, JBL_FLIP_7_BLACK, fetch);
            if (direct != null) return direct;
        }
        if (!canSearch) return null;

        try {
            String searchPath = brand == Brand.APPLE ? "/sg/shop/" : brand.productPath;
            JSONArray results = new JSONObject(fetch.get(ShoppingSearch.officialRequestUrl(
                    brand.host + searchPath, query))).optJSONArray("organic_results");
            if (results == null) return null;
            int visited = 0;
            for (int i = 0; i < results.length() && visited < 2; i++) {
                JSONObject result = results.optJSONObject(i);
                if (result == null) continue;
                String link = result.optString("link");
                if (!brand.accepts(link) || !brandQuery(query, brand).matchesModel(result.optString("title"))) continue;
                if (hasDirectPage(query) && link.equals(JBL_FLIP_7_BLACK)) continue;
                visited++;
                PriceComparison.Offer offer = read(query, brand, link, fetch);
                if (offer != null) return offer;
            }
        } catch (IOException | JSONException ignored) {
            // A failed official lookup leaves the market search available.
        }
        return null;
    }

    private static PriceComparison.Offer read(PriceComparison.Query query, Brand brand, String url,
                                              ShoppingSearch.PageFetcher fetch) {
        if (!brand.accepts(url)) return null;
        try {
            String html = fetch.get(url);
            if (url.equals(JBL_FLIP_7_BLACK) && hasDirectPage(query)) {
                Matcher title = JBL_TITLE.matcher(html);
                Matcher price = JBL_PRICE.matcher(html);
                if (title.find() && "jbl flip 7".equals(PriceComparison.normalise(title.group(1)))
                        && html.contains("data-product-id=\"JBLFLIP7BLK\"") && price.find()) {
                    long cents = PriceComparison.parseCents(price.group(1));
                    if (cents > 0 && !price.find()) {
                        return new PriceComparison.Offer(brand.label, "JBL Flip 7 (Black)", cents, url);
                    }
                }
            }
            List<PriceComparison.Offer> offers = new ArrayList<>();
            if (brand == Brand.APPLE) collectApplePrices(html, query, url, offers);
            if (!offers.isEmpty()) return matchingPrice(offers);

            Matcher scripts = JSON_LD.matcher(html);
            while (scripts.find()) {
                try {
                    collectProductPrices(new JSONTokener(scripts.group(1)).nextValue(), query, brand, url, offers, 0);
                } catch (JSONException ignored) {
                    // An unrelated malformed script shouldn't discard valid product metadata.
                }
            }
            return matchingPrice(offers);
        } catch (IOException ignored) {
            // A blocked or unavailable brand page is not a price source.
        }
        return null;
    }

    private static PriceComparison.Offer matchingPrice(List<PriceComparison.Offer> offers) {
        if (offers.isEmpty()) return null;
        PriceComparison.Offer first = offers.get(0);
        if (offers.stream().anyMatch(offer -> offer.cents() != first.cents())) return null;
        return first;
    }

    private static void collectApplePrices(String html, PriceComparison.Query query, String url,
                                           List<PriceComparison.Offer> offers) {
        Matcher script = APPLE_VARIANTS.matcher(html);
        if (!script.find()) return;
        try {
            JSONObject data = new JSONObject(script.group(1)).optJSONObject("data");
            if (data == null || !"SGD".equalsIgnoreCase(data.optString("currency"))) return;
            JSONArray variants = data.optJSONArray("products");
            if (variants == null) return;
            for (int i = 0; i < variants.length(); i++) {
                JSONObject variant = variants.optJSONObject(i);
                if (variant == null) continue;
                String name = variant.optString("name");
                JSONObject price = variant.optJSONObject("price");
                if (price == null || !matches(query, Brand.APPLE, name)) continue;
                long cents = PriceComparison.parseCents("SGD " + price.optString("fullPrice"));
                if (cents > 0) offers.add(new PriceComparison.Offer(Brand.APPLE.label, name, cents, url));
            }
        } catch (JSONException ignored) {
            // Use the standard Product offer markup when the store's variant data is unavailable.
        }
    }

    private static void collectProductPrices(Object value, PriceComparison.Query query, Brand brand, String url,
                                             List<PriceComparison.Offer> offers, int depth) {
        if (depth > 8) return;
        if (value instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++) {
                collectProductPrices(array.opt(i), query, brand, url, offers, depth + 1);
            }
        } else if (value instanceof JSONObject product) {
            String name = product.optString("name");
            String details = name + " " + product.optString("color") + " " + product.optString("size");
            if ("Product".equals(product.optString("@type")) && matches(query, brand, details)) {
                Object offerData = product.opt("offers");
                if (offerData instanceof JSONArray array) {
                    for (int i = 0; i < array.length(); i++) addOffer(array.optJSONObject(i), brand, url, name, offers);
                } else if (offerData instanceof JSONObject offer) {
                    addOffer(offer, brand, url, name, offers);
                }
            }
            collectProductPrices(product.opt("@graph"), query, brand, url, offers, depth + 1);
            collectProductPrices(product.opt("hasVariant"), query, brand, url, offers, depth + 1);
        }
    }

    private static boolean matches(PriceComparison.Query query, Brand brand, String title) {
        PriceComparison.Query officialQuery = brandQuery(query, brand);
        if (brand == Brand.SAMSUNG) {
            Matcher capacity = SAMSUNG_STORAGE_AND_MEMORY.matcher(title);
            if (capacity.find() && !PriceComparison.normalise(query.product()).contains(
                    PriceComparison.normalise(capacity.group(2)))) {
                // The capacity before the separator is storage. Compare RAM only when it was selected.
                title = title.substring(0, capacity.start()) + capacity.group(1) + title.substring(capacity.end());
            }
        }
        return officialQuery.matchesOfficialVariant(title);
    }

    private static PriceComparison.Query brandQuery(PriceComparison.Query query, Brand brand) {
        String model = PriceComparison.normalise(query.model());
        String variant = query.variant();
        String prefix = brand.name().toLowerCase(Locale.ROOT) + " ";
        if (model.startsWith(prefix)) model = model.substring(prefix.length());
        // Brand sites often shorten their own product title or omit their brand name.
        if (hasDirectPage(query)) {
            if (model.endsWith(" black")) variant = "Black";
            model = "flip 7";
        }
        return new PriceComparison.Query(model, variant, query.seller(), query.listingCents());
    }

    private static void addOffer(JSONObject offer, Brand brand, String url, String name,
                                 List<PriceComparison.Offer> offers) {
        if (offer == null || !"Offer".equals(offer.optString("@type"))
                || !"SGD".equalsIgnoreCase(offer.optString("priceCurrency"))) return;
        String condition = offer.optString("itemCondition");
        if (!condition.isEmpty() && !"NewCondition".equals(condition)
                && !"https://schema.org/NewCondition".equals(condition)
                && !"http://schema.org/NewCondition".equals(condition)) return;
        String validUntil = offer.optString("priceValidUntil");
        if (!validUntil.isEmpty()) {
            try {
                if (LocalDate.parse(validUntil).isBefore(LocalDate.now(ZoneId.of("Asia/Singapore")))) return;
            } catch (DateTimeParseException error) {
                return;
            }
        }
        long cents = PriceComparison.parseCents("SGD " + offer.optString("price"));
        String variantUrl = offer.optString("url");
        if (cents > 0) offers.add(new PriceComparison.Offer(brand.label, VerdictParser.clip(name, 180), cents,
                brand.accepts(variantUrl) ? variantUrl : url));
    }
}
