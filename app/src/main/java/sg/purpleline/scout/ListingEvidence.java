package sg.purpleline.scout;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Visible listing facts used in both the verdict summary and its score breakdown. */
record ListingEvidence(ListingItem item, String seller, String badge, Number shopRating, Number shopCount,
                       String itemRating, String sold, String price, String priceReference,
                       PriceComparison.Query priceQuery) {
    record ScoreRow(String label, String effect, String evidence) {}

    static final int MIN_SHOP_RATINGS = 10;
    private static final String NIL = "NIL";
    private static final double MIN_ITEM_RATING = 4.5;
    private static final int MIN_ITEM_RATINGS = 100;
    private static final int MIN_SALES = 1_000;
    private static final String COUNT = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?)\\s*([km])?\\+?";
    private static final Pattern ITEM_REVIEWS = Pattern.compile(
            "^(\\d+(?:\\.\\d+)?)\\s*(?:stars?|★|/\\s*5)?\\s*(?:\\(\\s*|from\\s+)" + COUNT
                    + "\\s*(?:(?:item|product)\\s+)?(?:ratings?|reviews?)?\\s*\\)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SALES = Pattern.compile("^" + COUNT + "\\s+sold$", Pattern.CASE_INSENSITIVE);

    boolean hasClearPrice() {
        return PriceComparison.parseCents(price) > 0;
    }

    boolean hasShopHistory() {
        return !seller.isEmpty() && shopCount != null && shopCount.intValue() >= MIN_SHOP_RATINGS;
    }

    boolean hasUnusuallyLowPrice() {
        // Apply the same numerical threshold as the independent price comparison.
        long current = PriceComparison.parseCents(price);
        long reference = PriceComparison.parseCents(priceReference);
        return item.canConfirm() && current > 0 && current * 10 <= reference * 7;
    }

    boolean hasStrongItemReviews() {
        Matcher match = ITEM_REVIEWS.matcher(itemRating);
        if (!match.matches()) return false;
        double rating = Double.parseDouble(match.group(1));
        return rating >= MIN_ITEM_RATING && rating <= 5 && count(match.group(2), match.group(3)) >= MIN_ITEM_RATINGS;
    }

    boolean hasManySales() {
        Matcher match = SALES.matcher(sold);
        return match.matches() && count(match.group(1), match.group(2)) >= MIN_SALES;
    }

    private static double count(String digits, String unit) {
        double amount = Double.parseDouble(digits.replace(",", ""));
        if (unit == null) return amount == Math.floor(amount) ? amount : 0;
        return amount * (unit.equalsIgnoreCase("k") ? 1_000 : 1_000_000);
    }

    String summary() {
        List<String> facts = new ArrayList<>();
        if (!seller.isEmpty()) facts.add("Shop: " + seller);
        if (!badge.isEmpty()) facts.add("Marketplace badge: " + badge);
        facts.add("Shop rating: " + shopRatingText());
        if (shopCount != null) facts.add("Shop ratings: " + shopCount.intValue());
        if (!itemRating.isEmpty()) facts.add("Item rating: " + itemRating);
        if (!sold.isEmpty()) facts.add(sold);
        if (!price.isEmpty()) facts.add("Price: " + price);
        return String.join(". ", facts) + ". ";
    }

    List<ScoreRow> scoreBreakdown(TrustScore score, List<Verdict.Flag> flags) {
        return List.of(
                shopRow(score, warning(flags, "seller_credibility")),
                priceRow(score, warning(flags, "price_anomaly")),
                itemSignal("Quantity sold", sold, score.salesPoints, score, "Needs at least 1,000 sold"),
                itemSignal("Item reviews", itemRating, score.itemReviewPoints, score,
                        "Needs 4.5 stars or more from at least 100 ratings"),
                new ScoreRow("Marketplace badge", badge.isEmpty() ? NIL : bonus(score.badgePoints, score),
                        badge));
    }

    private String shopRatingText() {
        return shopRating == null ? NIL : shopRating + " out of 5";
    }

    private ScoreRow shopRow(TrustScore score, String warning) {
        String ratingCount = shopCount == null ? "Rating count: NIL"
                : shopCount.intValue() + (shopCount.intValue() == 1 ? " shop rating" : " shop ratings");
        String effect = !warning.isEmpty() ? warningEffect(score)
                : shopRating == null || shopCount == null ? NIL : bonus(score.reviewPoints, score);
        return new ScoreRow("Shop ratings", effect, "Shop rating: " + shopRatingText() + " · " + ratingCount);
    }

    private ScoreRow priceRow(TrustScore score, String warning) {
        if (!warning.isEmpty()) return new ScoreRow("Price", warningEffect(score), warning);
        if (price.isEmpty()) return new ScoreRow("Price", NIL, "");
        return new ScoreRow("Price", "NIL · No comparison", price + " shown. Scout needs a comparable price to score it.");
    }

    private ScoreRow itemSignal(String label, String value, int points, TrustScore score, String requirement) {
        if (value.isEmpty()) return new ScoreRow(label, NIL, "");
        String effect = bonus(points, score);
        String evidence = points == 0 && score.percent >= TrustScore.LIMITED.percent
                ? value + ". " + requirement + " to add points." : value;
        return new ScoreRow(label, effect, evidence);
    }

    private static String bonus(int points, TrustScore score) {
        if (score.percent < TrustScore.LIMITED.percent) return "Warning takes priority";
        return points(points);
    }

    private static String warningEffect(TrustScore score) {
        if (score == TrustScore.OFF_PLATFORM) return "Off-platform warning takes priority";
        if (score == TrustScore.PRICE_AND_SHOP) return "Combined warning";
        return points(score.percent - TrustScore.LIMITED.percent);
    }

    private static String points(int change) {
        return (change > 0 ? "+" : "") + change + " points";
    }

    private static String warning(List<Verdict.Flag> flags, String type) {
        for (Verdict.Flag flag : flags) {
            if (flag.type.equals(type)) return flag.evidence;
        }
        return "";
    }
}
