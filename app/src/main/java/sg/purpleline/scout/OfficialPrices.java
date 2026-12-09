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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads product prices from known Singapore brand sites, never from search snippets. */
final class OfficialPrices {
    private static final String JBL_PORTABLES = "https://www.jbl.com.sg/bluetooth-portables/";
    private static final JblPage FLIP_7 = new JblPage("flip 7",
            JBL_PORTABLES + "FLIP-7.html?dwvar_FLIP-7_color=Black-GLOBAL-Current", "JBLFLIP7BLK", false);
    private static final JblPage GO_4 = new JblPage("go 4", JBL_PORTABLES + "GO-4.html", "JBLGO4BLK", true);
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
    private static final Pattern APPLE_IPHONE_PAGE = Pattern.compile(
            "(/sg/shop/buy-iphone/iphone-[a-z0-9-]+)(?:/.*)?");
    private static final Pattern STORAGE = Pattern.compile("\\b\\d+[\\s\\p{Zs}]*(?:GB|TB)\\b",
            Pattern.CASE_INSENSITIVE);
    private record JblPage(String model, String url, String sku, boolean requireExplicitBlack) {}
    private record MatchedOffer(PriceComparison.Offer offer, boolean exactOption) {}

    private OfficialPrices() {}

    private enum Brand {
        JBL("JBL Singapore", "www.jbl.com.sg", "/",
                "(?:jbl|flip 7|go ?4)\\b.*"),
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
        return directJblPage(query) != null;
    }

    private static JblPage directJblPage(PriceComparison.Query query) {
        if (!query.variant().isEmpty() && !"black".equals(PriceComparison.normalise(query.variant()))) return null;
        String model = PriceComparison.normalise(query.model());
        if (model.matches("(?:jbl )?flip 7(?: portable bluetooth speaker)?(?: black)?")) return FLIP_7;
        if (model.matches("(?:jbl )?go ?4(?: (?:ultra )?portable bluetooth speaker)?(?: black)?")) return GO_4;
        return null;
    }

    static PriceComparison.OfficialPrice find(PriceComparison.Query query, boolean canSearch,
                                              ShoppingSearch.PageFetcher fetch) {
        String model = PriceComparison.normalise(query.model());
        Brand brand = null;
        for (Brand candidate : Brand.values()) {
            if (candidate.models.matcher(model).matches()) {
                brand = candidate;
                break;
            }
        }
        if (brand == null) return null;
        PriceComparison.OfficialPrice reference = null;
        JblPage direct = directJblPage(query);
        if (direct != null) {
            reference = read(query, brand, direct.url(), fetch);
            if (reference != null && !reference.referenceOnly()) return reference;
        }
        if (!canSearch) return reference;

        try {
            String searchPath = brand == Brand.APPLE ? "/sg/shop/" : brand.productPath;
            JSONArray results = new JSONObject(fetch.get(ShoppingSearch.officialRequestUrl(
                    brand.host + searchPath, query))).optJSONArray("organic_results");
            if (results == null) return reference;
            Set<String> visited = new HashSet<>();
            for (int i = 0; i < results.length() && visited.size() < 3; i++) {
                JSONObject result = results.optJSONObject(i);
                if (result == null) continue;
                String link = result.optString("link");
                if (!brand.accepts(link) || !matchesSearchTitle(query, brand, result.optString("title"))) continue;
                if (direct != null && link.equals(direct.url())) continue;
                String modelPage = brand == Brand.APPLE ? appleIPhoneModelPage(link) : link;
                if (visited.add(modelPage)) {
                    PriceComparison.OfficialPrice resultPrice = read(query, brand, modelPage, fetch);
                    if (exactMatchPreferred(reference, resultPrice)) return resultPrice;
                    reference = combineReferences(reference, resultPrice);
                }
                if (visited.size() < 3 && visited.add(link)) {
                    PriceComparison.OfficialPrice resultPrice = read(query, brand, link, fetch);
                    if (exactMatchPreferred(reference, resultPrice)) return resultPrice;
                    reference = combineReferences(reference, resultPrice);
                }
            }
        } catch (IOException | JSONException ignored) {
            // A failed official lookup leaves the market search available.
        }
        return reference;
    }

    private static boolean exactMatchPreferred(PriceComparison.OfficialPrice reference,
                                               PriceComparison.OfficialPrice candidate) {
        return reference == null && candidate != null && !candidate.referenceOnly();
    }

    private static PriceComparison.OfficialPrice combineReferences(PriceComparison.OfficialPrice first,
                                                                   PriceComparison.OfficialPrice second) {
        if (first == null) return second;
        if (second == null) return first;
        PriceComparison.Offer lower = first.reference().cents() <= second.reference().cents()
                ? first.reference() : second.reference();
        PriceComparison.Offer upper = first.highestCents() >= second.highestCents() ? first.upper() : second.upper();
        return new PriceComparison.OfficialPrice(lower, upper, true);
    }

    private static PriceComparison.OfficialPrice read(PriceComparison.Query query, Brand brand, String url,
                                                       ShoppingSearch.PageFetcher fetch) {
        if (!brand.accepts(url)) return null;
        try {
            String html = fetch.get(url);
            JblPage direct = directJblPage(query);
            if (direct != null && url.equals(direct.url())) {
                Matcher title = JBL_TITLE.matcher(html);
                Matcher price = JBL_PRICE.matcher(html);
                if (title.find() && ("jbl " + direct.model()).equals(PriceComparison.normalise(title.group(1)))
                        && html.contains("data-product-id=\"" + direct.sku() + "\"") && price.find()) {
                    long cents = PriceComparison.parseCents(price.group(1));
                    if (cents > 0 && !price.find()) {
                        PriceComparison.Offer offer = new PriceComparison.Offer(brand.label,
                                title.group(1).trim() + " (Black)", cents, url);
                        boolean blackSelected = !query.variant().isEmpty()
                                || PriceComparison.normalise(query.model()).endsWith(" black");
                        return new PriceComparison.OfficialPrice(offer, offer,
                                query.referenceOnly() || (direct.requireExplicitBlack() && !blackSelected));
                    }
                }
            }
            List<MatchedOffer> offers = new ArrayList<>();
            if (brand == Brand.APPLE) collectApplePrices(html, query, url, offers);
            if (!offers.isEmpty()) return priceFromMatches(query, brand, offers);

            Matcher scripts = JSON_LD.matcher(html);
            while (scripts.find()) {
                try {
                    collectProductPrices(new JSONTokener(scripts.group(1)).nextValue(), query, brand, url, offers, 0);
                } catch (JSONException ignored) {
                    // An unrelated malformed script shouldn't discard valid product metadata.
                }
            }
            return priceFromMatches(query, brand, offers);
        } catch (IOException ignored) {
            // A blocked or unavailable brand page is not a price source.
        }
        return null;
    }

    private static PriceComparison.OfficialPrice priceFromMatches(PriceComparison.Query query, Brand brand,
                                                                  List<MatchedOffer> offers) {
        if (offers.isEmpty()) return null;
        PriceComparison.Offer lowest = offers.get(0).offer();
        PriceComparison.Offer highest = lowest;
        boolean referenceOnly = query.referenceOnly() || missingIPhoneStorage(query, brand);
        for (MatchedOffer match : offers) {
            PriceComparison.Offer offer = match.offer();
            if (offer.cents() < lowest.cents()) lowest = offer;
            if (offer.cents() > highest.cents()) highest = offer;
            referenceOnly |= !match.exactOption();
        }
        return new PriceComparison.OfficialPrice(lowest, highest, referenceOnly || lowest.cents() != highest.cents());
    }

    private static boolean missingIPhoneStorage(PriceComparison.Query query, Brand brand) {
        return brand == Brand.APPLE && brandQuery(query, brand).model().startsWith("iphone ")
                && !STORAGE.matcher(query.product()).find();
    }

    private static String appleIPhoneModelPage(String url) {
        Matcher path = APPLE_IPHONE_PAGE.matcher(URI.create(url).getPath());
        return path.matches() ? "https://www.apple.com" + path.group(1) : url;
    }

    private static boolean matchesSearchTitle(PriceComparison.Query query, Brand brand, String title) {
        PriceComparison.Query officialQuery = brandQuery(query, brand);
        if (officialQuery.matchesModel(title)) return true;
        String model = officialQuery.model();
        // Apple puts Pro and Pro Max on the same purchase page.
        if (brand != Brand.APPLE || !model.startsWith("iphone ") || !model.endsWith(" pro max")) return false;
        String family = model.substring(0, model.length() - " max".length());
        return new PriceComparison.Query(family, "", "", query.listingCents()).matchesModel(title);
    }

    private static void collectApplePrices(String html, PriceComparison.Query query, String url,
                                           List<MatchedOffer> offers) {
        Matcher script = APPLE_VARIANTS.matcher(html);
        if (!script.find()) return;
        boolean storageUnspecified = missingIPhoneStorage(query, Brand.APPLE);
        try {
            JSONObject data = new JSONObject(script.group(1)).optJSONObject("data");
            if (data == null || !"SGD".equalsIgnoreCase(data.optString("currency"))) return;
            JSONArray variants = data.optJSONArray("products");
            if (variants == null) return;
            for (int i = 0; i < variants.length(); i++) {
                JSONObject variant = variants.optJSONObject(i);
                if (variant == null) continue;
                String name = variant.optString("name");
                Matcher storage = STORAGE.matcher(name);
                if (storageUnspecified && !storage.find()) continue;
                JSONObject price = variant.optJSONObject("price");
                if (price == null || !matches(query, Brand.APPLE, name, true)) continue;
                long cents = PriceComparison.parseCents("SGD " + price.optString("fullPrice"));
                if (cents > 0) offers.add(new MatchedOffer(new PriceComparison.Offer(Brand.APPLE.label, name, cents, url),
                        matches(query, Brand.APPLE, name, false)));
            }
        } catch (JSONException ignored) {
            // Use the standard Product offer markup when the store's variant data is unavailable.
        }
    }

    private static void collectProductPrices(Object value, PriceComparison.Query query, Brand brand, String url,
                                             List<MatchedOffer> offers, int depth) {
        if (depth > 8) return;
        if (value instanceof JSONArray array) {
            for (int i = 0; i < array.length(); i++) {
                collectProductPrices(array.opt(i), query, brand, url, offers, depth + 1);
            }
        } else if (value instanceof JSONObject product) {
            String name = product.optString("name");
            String details = name + " " + product.optString("color") + " " + product.optString("size");
            if ("Product".equals(product.optString("@type")) && matches(query, brand, details, true)) {
                boolean exact = matches(query, brand, details, false);
                Object offerData = product.opt("offers");
                if (offerData instanceof JSONArray array) {
                    for (int i = 0; i < array.length(); i++) addOffer(array.optJSONObject(i), brand, url, name, exact, offers);
                } else if (offerData instanceof JSONObject offer) {
                    addOffer(offer, brand, url, name, exact, offers);
                }
            }
            collectProductPrices(product.opt("@graph"), query, brand, url, offers, depth + 1);
            collectProductPrices(product.opt("hasVariant"), query, brand, url, offers, depth + 1);
        }
    }

    private static boolean matches(PriceComparison.Query query, Brand brand, String title, boolean range) {
        PriceComparison.Query officialQuery = brandQuery(query, brand);
        if (brand == Brand.SAMSUNG) {
            Matcher capacity = SAMSUNG_STORAGE_AND_MEMORY.matcher(title);
            if (capacity.find() && !PriceComparison.normalise(query.product()).contains(
                    PriceComparison.normalise(capacity.group(2)))) {
                // The capacity before the separator is storage. Compare RAM only when it was selected.
                title = title.substring(0, capacity.start()) + capacity.group(1) + title.substring(capacity.end());
            }
        }
        return officialQuery.matchesOfficialVariant(title, range);
    }

    private static PriceComparison.Query brandQuery(PriceComparison.Query query, Brand brand) {
        String model = PriceComparison.normalise(query.model());
        String variant = query.variant();
        String prefix = brand.name().toLowerCase(Locale.ROOT) + " ";
        if (model.startsWith(prefix)) model = model.substring(prefix.length());
        // Brand sites often shorten their own product title or omit their brand name.
        JblPage direct = brand == Brand.JBL ? directJblPage(query) : null;
        if (direct != null) {
            if (model.endsWith(" black")) variant = "Black";
            model = direct.model();
        }
        return new PriceComparison.Query(model, variant, query.seller(), query.listingCents(), query.optionUnclear());
    }

    private static void addOffer(JSONObject offer, Brand brand, String url, String name, boolean exact,
                                 List<MatchedOffer> offers) {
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
        if (cents > 0) offers.add(new MatchedOffer(new PriceComparison.Offer(brand.label,
                VerdictParser.clip(name, 180), cents, brand.accepts(variantUrl) ? variantUrl : url), exact));
    }
}
