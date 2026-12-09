package sg.purpleline.scout;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Turns Gemini's JSON answer into a Verdict, failing towards caution. */
final class VerdictParser {
    static final int MAX_FLAGS = 4;
    private static final Pattern NO_SHOP_RATINGS = Pattern.compile(
            "(?<![\\p{L}\\d.,])(?:0|no)\\s+(?:(?:shop|seller)\\s+)?(?:ratings|reviews)\\b"
                    + "|\\b(?:ratings|reviews)\\s*[:(]\\s*0\\b(?![.,]\\d)",
            Pattern.CASE_INSENSITIVE);

    private VerdictParser() {
    }

    static Verdict parse(String modelText) throws JSONException {
        return parse(modelText, 1);
    }

    static Verdict parse(String modelText, int imageCount) throws JSONException {
        JSONObject answer = new JSONObject(stripFences(modelText));
        String screen = string(answer, "screen_type");
        String phishing = string(answer, "phishing_request");
        String giveaway = string(answer, "giveaway_link");
        if ("message".equals(screen) || !phishing.isEmpty()) {
            return MessageCheck.assess(phishing, giveaway, Verdict.Source.AI);
        }
        boolean shopProfile = "shop_profile".equals(screen);
        if (!shopProfile && !"listing".equals(screen) && !"seller_chat".equals(screen) && !"checkout".equals(screen)) {
            return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Scout needs a clearer screen",
                    "Scout couldn't read a message, listing or checkout on this screen.",
                    retryWithScreenshot("Open the product page or message you want to check."), List.of(), null);
        }

        String payment = fact(answer, "payment_request");
        String contact = fact(answer, "contact_request");
        if (!shopProfile && !"listing".equals(screen)) {
            return assessShopping(screen, null, payment, contact, "");
        }
        String priceReference = imageCount == 1 && !shopProfile ? fact(answer, "price_reference") : "";
        ListingCapture capture = new ListingCapture(listingEvidence(answer, priceReference), string(answer, "listing_title"),
                fact(answer, "marketplace"), fact(answer, "selected_option"), payment, contact,
                fact(answer, "seller_recent"), shopProfile);
        return assessShopping(screen, capture.evidence(), payment, contact, capture.recent()).withListingCapture(capture);
    }

    static Verdict combineListingViews(ListingCapture first, ListingCapture next, boolean sellerConfirmed) {
        ListingCapture.Match match = first.match(next);
        if (match != ListingCapture.Match.LINKED && (match != ListingCapture.Match.CONFIRM_SELLER || !sellerConfirmed)) {
            throw new IllegalArgumentException("The screenshots could not be linked");
        }
        ListingCapture combined = first.withShopDetails(next);
        return assessShopping("listing", combined.evidence(), combined.payment(), combined.contact(), combined.recent());
    }

    private static Verdict assessShopping(String screen, ListingEvidence listing, String payment, String contact,
                                          String recent) {
        boolean shopProfile = "shop_profile".equals(screen);
        List<Verdict.Flag> flags = new ArrayList<>();
        add(flags, "off_platform_payment", payment);
        add(flags, "off_platform_contact", contact);

        String limitedHistory = "";
        if (listing != null) {
            if (listing.hasUnusuallyLowPrice()) {
                add(flags, "price_anomaly", "Listed at " + listing.price()
                        + ". Comparable price shown: " + listing.priceReference() + ".");
            }
            Number sellerRating = listing.shopRating();
            Number sellerCount = listing.shopCount();
            if (listing.hasShopHistory() && sellerRating != null && sellerRating.doubleValue() < 3) {
                add(flags, "seller_credibility", "Shop rating " + sellerRating + " out of 5 from "
                        + sellerCount.intValue() + " shop ratings.");
            }
            if (!listing.seller().isEmpty() && sellerCount != null && !listing.hasShopHistory()) {
                int count = sellerCount.intValue();
                limitedHistory = "Scout saw " + count + (count == 1 ? " shop rating." : " shop ratings.");
            }
        }

        if (!flags.isEmpty()) {
            Verdict.Flag first = flags.get(0);
            ListingEvidence resultListing = shopProfile ? null : listing;
            switch (first.type) {
                case "off_platform_payment":
                    return result(Verdict.Level.RED, TrustScore.OFF_PLATFORM, "The seller asks for a separate payment",
                            "The seller wrote: “" + first.evidence + "”",
                            "Don't send money to the seller. Use the marketplace checkout or leave the deal.", flags, resultListing);
                case "off_platform_contact":
                    return result(Verdict.Level.RED, TrustScore.OFF_PLATFORM, "The seller asks to move the conversation",
                            "The seller wrote: “" + first.evidence + "”",
                            "Keep the conversation in the marketplace. Don't follow the seller's link or number.", flags, resultListing);
                case "price_anomaly":
                    boolean alsoSeller = flags.size() > 1;
                    String detail = alsoSeller ? flags.get(1).evidence : limitedHistory;
                    String reason = detail.isEmpty() ? first.evidence : first.evidence + " " + detail;
                    return result(Verdict.Level.YELLOW,
                            alsoSeller ? TrustScore.PRICE_AND_SHOP : TrustScore.PRICE,
                            "This price needs a closer look", reason,
                            "Check the price of the same model and option in another shop before you pay.", flags, resultListing);
                default:
                    return result(Verdict.Level.YELLOW, TrustScore.SHOP, "Check the shop's record",
                            first.evidence,
                            "Open the shop profile and read its recent reviews before you pay.", flags, resultListing);
            }
        }

        if (shopProfile) {
            return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Only the shop was checked",
                    listingSummary(listing, recent) + "The item's price and details still need checking.",
                    "Open the item listing and tap Check before you pay.", flags, null);
        }

        if (listing != null) {
            String visible = listingSummary(listing, recent);
            TrustScore score = TrustScore.listing(listing);

            ListingItem item = listing.item();
            if (!item.canConfirm()) {
                return result(Verdict.Level.YELLOW, score, "Check what's included",
                        visible + "Scout couldn't confirm exactly what the listing will send you.",
                        retryWithScreenshot(item.guidance()), flags, listing);
            }
            if (!listing.hasClearPrice()) {
                return result(Verdict.Level.YELLOW, score, "Show Scout the price",
                        visible + "The current price for the item or selected option wasn't clear.",
                        retryWithScreenshot("On the product page, show the price for the option you want."), flags, listing);
            }
            if (score.badgePoints == 0 && score.reviewPoints == 0) {
                String shopEvidence = "Scout couldn't read the shop name alongside a Shopee Mall badge or a strong shop rating and rating count.";
                String next = retryWithScreenshot("On the product page, scroll to the shop details. "
                        + "Show the shop name and its rating and number of ratings.");
                if (!limitedHistory.isEmpty()) {
                    shopEvidence = limitedHistory + " The shop has limited review history.";
                    next = limitedHistory + " Open the shop and read its reviews before you pay.";
                } else if (listing.hasShopHistory() && listing.shopRating() != null) {
                    shopEvidence = "The shop is rated " + listing.shopRating() + " out of 5 from "
                            + listing.shopCount().intValue() + " ratings.";
                    next = shopEvidence + " Read its recent reviews before you pay.";
                }
                return result(Verdict.Level.YELLOW, score, "Limited shop evidence",
                        visible + shopEvidence, next, flags, listing);
            }
            return result(Verdict.Level.GREEN, score, Verdict.defaultHeadline(Verdict.Level.GREEN),
                    visible + "Scout didn't see a request to move the deal outside the marketplace.",
                    Verdict.defaultNextStep(Verdict.Level.GREEN), flags, listing);
        }

        String view = "checkout".equals(screen) ? "checkout" : "chat";
        return result(Verdict.Level.YELLOW, TrustScore.LIMITED, "Only the " + view + " was checked",
                "Scout saw no request to move the deal in this view. The listing and shop record still need checking.",
                "Open the item listing and tap Check before you pay.", flags, null);
    }

    private static String retryWithScreenshot(String whatToShow) {
        return "Close this result. " + whatToShow + " Tap the Check pill again to take a new screenshot.";
    }

    private static String listingSummary(ListingEvidence listing, String recent) {
        return listing.summary() + (recent.isEmpty() ? "" : "Shop history: " + recent + ". ");
    }

    private static ListingEvidence listingEvidence(JSONObject answer, String priceReference) {
        ListingItem item = new ListingItem(fact(answer, "listing_kind"), fact(answer, "listed_item"),
                fact(answer, "selected_option"), fact(answer, "item_evidence"));
        String seller = fact(answer, "seller_name");
        String price = fact(answer, "price");
        String badge = fact(answer, "store_badge");
        PriceComparison.Query priceQuery = PriceComparison.Query.from(item, fact(answer, "listing_title"),
                fact(answer, "price_search_model"), fact(answer, "price_search_variant"), seller, price,
                Boolean.TRUE.equals(answer.opt("price_search_new")),
                Boolean.TRUE.equals(answer.opt("price_search_variant_unclear")));
        Number shopRating = number(answer, "seller_rating", 1, 5);
        Number shopCount = number(answer, "seller_rating_count", 0, Integer.MAX_VALUE);
        if (shopCount != null && shopCount.intValue() == 0
                && !NO_SHOP_RATINGS.matcher(fact(answer, "seller_rating_count_evidence")).find()) {
            shopCount = null;
        }
        return new ListingEvidence(item, seller, "Shopee Mall".equalsIgnoreCase(badge) ? "Shopee Mall" : "",
                shopRating, shopCount, fact(answer, "product_rating"), fact(answer, "quantity_sold"), price,
                priceReference, priceQuery);
    }

    private static Verdict result(Verdict.Level level, TrustScore trustScore, String headline, String reason, String next,
                                  List<Verdict.Flag> flags, ListingEvidence listing) {
        if (listing == null) {
            return new Verdict(level, trustScore, headline, reason, next, "", flags, Verdict.Source.AI, "", 0);
        }
        return new Verdict(level, trustScore, headline, reason, next, "", flags, Verdict.Source.AI, "", 0,
                listing.item(), listing.scoreBreakdown(trustScore, flags), listing.priceQuery());
    }

    private static void add(List<Verdict.Flag> flags, String type, String evidence) {
        if (!evidence.isEmpty()) flags.add(new Verdict.Flag(type, evidence));
    }

    private static String fact(JSONObject answer, String key) {
        return clip(string(answer, key), 160);
    }

    private static Number number(JSONObject answer, String key, double min, double max) {
        Object value = answer.opt(key);
        if (!(value instanceof Number)) return null;
        Number number = (Number) value;
        double n = number.doubleValue();
        return n >= min && n <= max && (!"seller_rating_count".equals(key) || n == number.intValue()) ? number : null;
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
