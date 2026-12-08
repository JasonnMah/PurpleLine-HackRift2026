package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Compares Singapore dollar asking prices for identifiable new retail products. */
record PriceComparison(Query query, OfficialPrice officialPrice, List<Offer> offers, String error) {
    private static final int MIN_OFFERS = 3;
    private static final int MAX_OFFERS = 8;
    private static final Pattern MONEY = Pattern.compile(
            "(?:SGD\\s*\\$?|(?:SG|S)?\\$)\\s*(\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})(\\.\\d{1,2})?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QUERY_TEXT = Pattern.compile("[\\p{L}\\p{N} .&+()/–-]{1,100}");
    private static final Pattern NON_NEW = Pattern.compile(
            "\\b(?:used|refurbished|renewed|pre owned|preowned|second hand|open box|display set|out of stock|sold out|for parts)\\b");
    private static final String FINISHES = "black|white|blue|green|red|pink|silver|gold|grey|gray"
            + "|purple|yellow|orange|brown|lavender|sage|violet|sand|titanium";
    private static final Pattern FINISH = Pattern.compile("\\b(?:" + FINISHES + ")\\b");
    private static final Pattern OPTION_MEASUREMENT = Pattern.compile("\\b\\d+\\s*(?:gb|tb|ml|mm|cm|inch)\\b");
    private static final Pattern VARIANT_MARKER = Pattern.compile(
            "\\b(?:pro|max|plus|ultra|mini|lite|slim|fe|se|digital|disc|edition|combo|bundle|kit"
                    + "|case|cover|protector|strap|mount|spare|replacement|accessory|accessories|compatible with|for"
                    + "|platform|lined|kids|junior|toddler|warranty|sanrio|tomorrowland"
                    + "|" + FINISHES
                    + "|\\d+\\s*(?:gb|tb|ml|mm|cm|inch|pack|pcs)|(?:gen|generation)\\s*\\d+)\\b");

    record Query(String model, String variant, String seller, long listingCents, boolean optionUnclear) {
        Query(String model, String variant, String seller, long listingCents) {
            this(model, variant, seller, listingCents, false);
        }

        static Query from(ListingItem item, String title, String model, String variant, String seller, String price,
                          boolean isNew, boolean optionUnclear) {
            String modelWords = normalise(model);
            if (!isNew || item.accessory || (!item.canConfirm() && !item.optionUnclear)
                    || !QUERY_TEXT.matcher(model).matches() || !modelWords.contains(" ")
                    || !hasPhrase(normalise(item.evidence + " " + title), modelWords)) return null;
            if (!variant.isEmpty() && (!QUERY_TEXT.matcher(variant).matches() || !hasPhrase(
                    normalise(item.option + " " + item.evidence + " " + title), normalise(variant)))) {
                variant = "";
                optionUnclear = true;
            }
            return new Query(model, variant, seller, parseCents(price), optionUnclear || item.optionUnclear);
        }

        boolean referenceOnly() {
            return optionUnclear || listingCents <= 0;
        }

        String product() {
            return variant.isEmpty() ? model : model + " " + variant;
        }

        String encodedProduct() {
            return encode(product());
        }

        String googleShoppingUrl() {
            return "https://www.google.com/search?udm=28&gl=sg&hl=en&q=" + encodedProduct();
        }

        boolean matches(String title) {
            String words = normalise(title);
            if (!matchesModel(title)) return false;
            if (!variant.isEmpty() && !hasPhrase(words, normalise(variant))) return false;
            Set<String> expected = markers(normalise(product()));
            return expected.containsAll(markers(words));
        }

        boolean matchesModel(String title) {
            String words = normalise(title);
            return hasPhrase(words, normalise(model)) && !NON_NEW.matcher(words).find();
        }

        boolean matchesOfficialVariant(String title, boolean allowUnspecifiedOptions) {
            if (!matchesModel(title)) return false;
            String words = normalise(title);
            if (!variant.isEmpty()) {
                String option = normalise(variant);
                if (option.isEmpty()) return false;
                for (String part : option.split(" ")) {
                    if (!hasPhrase(words, part)) return false;
                }
            }
            String requested = normalise(product());
            Set<String> actual = markers(words);
            if (allowUnspecifiedOptions) {
                if (!FINISH.matcher(requested).find()) actual.removeIf(word -> FINISH.matcher(word).matches());
                if (!OPTION_MEASUREMENT.matcher(requested).find()) {
                    actual.removeIf(word -> OPTION_MEASUREMENT.matcher(word).matches());
                }
            }
            return markers(requested).containsAll(actual);
        }
    }

    record Offer(String seller, String title, long cents, String sourceUrl) {}

    record OfficialPrice(Offer reference, Offer upper, boolean referenceOnly) {
        long highestCents() {
            return upper.cents();
        }
    }

    static PriceComparison official(Query query, OfficialPrice price) {
        return new PriceComparison(query, price, Collections.emptyList(), "");
    }

    Offer officialOffer() {
        return officialPrice == null ? null : officialPrice.reference();
    }

    static PriceComparison fromShoppingResults(Query query, JSONObject response) {
        Map<String, Offer> bySeller = new LinkedHashMap<>();
        JSONArray rows = response.optJSONArray("shopping_results");
        if (rows != null) {
            for (int i = 0; i < rows.length() && bySeller.size() < MAX_OFFERS; i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || row.has("installment")) continue;
                String seller = VerdictParser.clip(row.optString("seller"), 80);
                String sellerKey = normalise(seller);
                if (sellerKey.isEmpty() || sellerKey.equals(normalise(query.seller()))) continue;
                String title = row.optString("title");
                boolean matches = query.referenceOnly() ? query.matchesOfficialVariant(title, true) : query.matches(title);
                if (!matches || NON_NEW.matcher(normalise(row.optString("condition"))).find()) continue;
                String url = shoppingLink(row.optString("product_link"));
                long cents = parseCents(row.optString("price"));
                if (url.isEmpty() || cents <= 0) continue;
                bySeller.putIfAbsent(sellerKey, new Offer(seller, VerdictParser.clip(title, 180), cents, url));
            }
        }
        return new PriceComparison(query, null, Collections.unmodifiableList(new ArrayList<>(bySeller.values())), "");
    }

    boolean hasEstimate() {
        return offers.size() >= MIN_OFFERS;
    }

    long averageCents() {
        return Math.round(offers.stream().mapToLong(Offer::cents).average().orElse(0));
    }

    long medianCents() {
        List<Long> prices = offers.stream().map(Offer::cents).sorted().collect(Collectors.toList());
        if (prices.isEmpty()) return 0;
        int middle = prices.size() / 2;
        return prices.size() % 2 == 0 ? Math.round((prices.get(middle - 1) + prices.get(middle)) / 2.0)
                : prices.get(middle);
    }

    long lowestCents() {
        return offers.stream().mapToLong(Offer::cents).min().orElse(0);
    }

    long highestCents() {
        return offers.stream().mapToLong(Offer::cents).max().orElse(0);
    }

    long percentBelowMedian() {
        return hasEstimate() && !query.referenceOnly() ? percentBelow(medianCents()) : 0;
    }

    long percentBelowOfficial() {
        return officialPrice == null || officialPrice.referenceOnly()
                ? 0 : percentBelow(officialPrice.reference().cents());
    }

    private long percentBelow(long referenceCents) {
        return Math.round(100.0 * (referenceCents - query.listingCents()) / referenceCents);
    }

    boolean unusuallyLow() {
        if (query.referenceOnly()) return false;
        if (officialPrice != null) return !officialPrice.referenceOnly()
                && query.listingCents() * 10 <= officialPrice.reference().cents() * 7;
        return hasEstimate() && query.listingCents() < lowestCents()
                && query.listingCents() * 10 <= medianCents() * 7;
    }

    static long parseCents(String text) {
        Matcher match = MONEY.matcher(text.trim());
        return match.matches() ? new BigDecimal(match.group().replaceAll("[^\\d.]", ""))
                .movePointRight(2).longValueExact() : 0;
    }

    static String sgd(long cents) {
        return String.format(Locale.US, "S$%,d.%02d", cents / 100, cents % 100);
    }

    private static String shoppingLink(String value) {
        try {
            URI url = URI.create(value);
            String host = url.getHost();
            boolean google = "www.google.com".equalsIgnoreCase(host) || "www.google.com.sg".equalsIgnoreCase(host);
            if ("https".equalsIgnoreCase(url.getScheme()) && google && url.getUserInfo() == null && url.getPort() == -1
                    && ("/search".equals(url.getPath()) || url.getPath().startsWith("/shopping/product/"))) return value;
        } catch (IllegalArgumentException ignored) {
            // Prices without a usable Google Shopping result link are excluded.
        }
        return "";
    }

    private static boolean hasPhrase(String text, String phrase) {
        return !phrase.isEmpty() && (" " + text + " ").contains(" " + phrase + " ");
    }

    static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8");
        } catch (UnsupportedEncodingException error) {
            throw new AssertionError("UTF-8 is unavailable", error);
        }
    }

    static String normalise(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace("+", " plus ").replaceAll("(\\d)\\s+(gb|tb|ml|mm|cm)\\b", "$1$2")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static Set<String> markers(String words) {
        Set<String> result = new LinkedHashSet<>();
        Matcher matches = VARIANT_MARKER.matcher(words);
        while (matches.find()) result.add(matches.group());
        return result;
    }
}
