package sg.purpleline.scout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Turns Gemini's JSON answer into a Verdict, failing towards caution. */
final class VerdictParser {
    static final int MAX_FLAGS = 4;

    private VerdictParser() {
    }

    /** Pulls the model's text out of an Interactions API response body. */
    static String modelText(String responseBody) throws JSONException {
        JSONObject root = new JSONObject(responseBody);
        String direct = string(root, "output_text");
        if (!direct.isEmpty()) return direct;
        StringBuilder text = new StringBuilder();
        JSONArray steps = root.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null || !"model_output".equals(step.optString("type"))) continue;
                JSONArray content = step.optJSONArray("content");
                if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject part = content.optJSONObject(j);
                    if (part != null && "text".equals(part.optString("type"))) text.append(string(part, "text"));
                }
            }
        }
        if (text.length() == 0) throw new JSONException("The response has no model output");
        return text.toString();
    }

    static Verdict parse(String modelText) throws JSONException {
        JSONObject answer = new JSONObject(stripFences(modelText));
        String screen = string(answer, "screen_type");
        String phishing = string(answer, "phishing_request");
        String giveaway = string(answer, "giveaway_link");
        if ("message".equals(screen) || !phishing.isEmpty()) {
            return MessageCheck.assess(phishing, giveaway, Verdict.Source.AI);
        }
        if (!"listing".equals(screen) && !"seller_chat".equals(screen) && !"checkout".equals(screen)) {
            return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Scout needs a clearer screen",
                    "Scout couldn't read a message, listing or checkout on this screen.",
                    "Open the message or listing and tap Check again.", List.of(), null);
        }

        ListingItem item = "listing".equals(screen)
                ? new ListingItem(fact(answer, "listing_kind"), fact(answer, "listed_item"),
                        fact(answer, "selected_option"), fact(answer, "item_evidence"))
                : null;
        List<Verdict.Flag> flags = new ArrayList<>();
        add(flags, "off_platform_payment", fact(answer, "payment_request"));
        add(flags, "off_platform_contact", fact(answer, "contact_request"));

        String price = fact(answer, "price");
        String seller = fact(answer, "seller_name");
        String badge = fact(answer, "store_badge");
        String productRating = fact(answer, "product_rating");
        String sold = fact(answer, "quantity_sold");
        Number sellerRating = number(answer, "seller_rating", 5);
        Number sellerCount = number(answer, "seller_rating_count", Integer.MAX_VALUE);

        if (item != null) {
            String reference = fact(answer, "price_reference");
            if (!price.isEmpty() && !reference.isEmpty() && !price.equalsIgnoreCase(reference)) {
                add(flags, "price_anomaly", "Listed at " + price + ". Comparable price shown: " + reference);
            }
            List<String> sellerConcerns = new ArrayList<>();
            if (sellerRating != null && sellerRating.doubleValue() < 3) {
                sellerConcerns.add("Shop rating " + sellerRating + " out of 5");
            }
            if (sellerCount != null && sellerCount.intValue() < 3) {
                int count = sellerCount.intValue();
                sellerConcerns.add(count + (count == 1 ? " shop rating" : " shop ratings"));
            }
            String recent = fact(answer, "seller_recent");
            if (!recent.isEmpty()) sellerConcerns.add(recent);
            add(flags, "seller_credibility", String.join(". ", sellerConcerns));
        }

        if (!flags.isEmpty()) {
            Verdict.Flag first = flags.get(0);
            switch (first.type) {
                case "off_platform_payment":
                    return result(Verdict.Level.RED, TrustScore.OFF_PLATFORM, "The seller asks for a separate payment",
                            "The seller wrote: “" + first.evidence + "”",
                            "Don't send money to the seller. Use the marketplace checkout or leave the deal.", flags, item);
                case "off_platform_contact":
                    return result(Verdict.Level.RED, TrustScore.OFF_PLATFORM, "The seller asks to move the conversation",
                            "The seller wrote: “" + first.evidence + "”",
                            "Keep the conversation in the marketplace. Don't follow the seller's link or number.", flags, item);
                case "price_anomaly":
                    boolean alsoSeller = flags.size() > 1;
                    String reason = first.evidence + (alsoSeller ? ". " + flags.get(1).evidence : "");
                    return result(alsoSeller ? Verdict.Level.RED : Verdict.Level.YELLOW,
                            alsoSeller ? TrustScore.PRICE_AND_SHOP : TrustScore.PRICE,
                            "This price needs a closer look", reason,
                            "Check the price of the same model and option in another shop before you pay.", flags, item);
                default:
                    return result(Verdict.Level.YELLOW, TrustScore.SHOP, "Check the shop's record",
                            first.evidence,
                            "Open the shop profile and read its recent reviews before you pay.", flags, item);
            }
        }

        if (item != null) {
            List<String> facts = new ArrayList<>();
            if (!seller.isEmpty()) facts.add("Shop: " + seller);
            if (!badge.isEmpty()) facts.add("Marketplace badge: " + badge);
            if (sellerRating != null) facts.add("Shop rating: " + sellerRating + " out of 5");
            if (sellerCount != null) facts.add("Shop ratings: " + sellerCount.intValue());
            if (!productRating.isEmpty()) facts.add("Item rating: " + productRating);
            if (!sold.isEmpty()) facts.add(sold);
            if (!price.isEmpty()) facts.add("Price: " + price);
            String visible = facts.isEmpty() ? "" : String.join(". ", facts) + ". ";

            if (price.isEmpty()) {
                return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Show Scout the price",
                        visible + "The current price for the item or selected option wasn't visible.",
                        "Scroll to the price for the option you want and tap Check again.", flags, item);
            }
            TrustScore score = TrustScore.listing(badge, sellerRating, sellerCount);
            if (!item.canConfirm()) {
                return result(Verdict.Level.YELLOW, score, "Check what's included",
                        visible + "Scout couldn't confirm exactly what the listing will send you.",
                        item.guidance(), flags, item);
            }
            if (score == TrustScore.LIMITED) {
                String shopEvidence = sellerRating == null || sellerCount == null
                        ? "Scout couldn't read a marketplace badge or both the shop rating and rating count."
                        : "The visible shop rating and rating count give Scout limited evidence about the seller.";
                return result(Verdict.Level.YELLOW, score, "Limited shop evidence",
                        visible + shopEvidence,
                        "Open the shop profile and check the shop's ratings and recent reviews before paying.", flags, item);
            }
            return result(Verdict.Level.GREEN, score, Verdict.defaultHeadline(Verdict.Level.GREEN),
                    visible + "Scout didn't see a request to move the deal outside the marketplace.",
                    Verdict.defaultNextStep(Verdict.Level.GREEN), flags, item);
        }

        String view = "checkout".equals(screen) ? "checkout" : "chat";
        return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Only the " + view + " was checked",
                "Scout saw no request to move the deal in this view. The listing and shop record still need checking.",
                "Open the item listing and tap Check before you pay.", flags, null);
    }

    private static Verdict result(Verdict.Level level, TrustScore trustScore, String headline, String reason, String next,
                                  List<Verdict.Flag> flags, ListingItem item) {
        return new Verdict(level, trustScore, headline, reason, next, "", flags, Verdict.Source.AI, "", 0, item);
    }

    private static void add(List<Verdict.Flag> flags, String type, String evidence) {
        if (!evidence.isEmpty()) flags.add(new Verdict.Flag(type, evidence));
    }

    private static String fact(JSONObject answer, String key) {
        return clip(string(answer, key), 160);
    }

    private static Number number(JSONObject answer, String key, double max) {
        Object value = answer.opt(key);
        if (!(value instanceof Number)) return null;
        Number number = (Number) value;
        double n = number.doubleValue();
        return n >= 0 && n <= max && (!"seller_rating_count".equals(key) || n == number.intValue()) ? number : null;
    }

    private static String string(JSONObject object, String key) {
        if (!object.has(key) || object.isNull(key)) return "";
        Object value = object.opt(key);
        return value instanceof String ? ((String) value).trim() : "";
    }

    static String stripFences(String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        if (firstLine < 0 || lastFence <= firstLine) return trimmed;
        return trimmed.substring(firstLine + 1, lastFence).trim();
    }

    static String clip(String text, int max) {
        String single = text.replaceAll("\\s+", " ").trim();
        if (single.length() <= max) return single;
        return single.substring(0, max - 1).trim() + "…";
    }
}
