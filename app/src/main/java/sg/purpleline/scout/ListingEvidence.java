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
    private static final int UNAVAILABLE = -1;
    private static final double MIN_ITEM_RATING = 4.5;
    private static final String COUNT = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?)[\\s\\p{Zs}]*([km])?\\+?";
    private static final String STARS = "([0-9]+(?:\\.[0-9]+)?)\\s*(?:stars?|★|/\\s*5)?";
    private static final String RATING_LABEL = "(?:(?:item|product)\\s+)?(?:ratings?|reviews?)";
    private static final Pattern ITEM_REVIEWS = Pattern.compile(STARS + "\\s*\\(\\s*" + COUNT
            + "\\s*(?:" + RATING_LABEL + ")?\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM_REVIEWS_WITH_LABEL = Pattern.compile(STARS
            + "(?:\\s+|\\s*[·•,]\\s*)(?:(?:from|based on)\\s+)?" + COUNT + "\\s*" + RATING_LABEL,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SALES = Pattern.compile(COUNT + "\\s+sold", Pattern.CASE_INSENSITIVE);
    private static final Pattern SALES_WITH_LABEL_FIRST = Pattern.compile(
            "sold(?:\\s*:\\s*|\\s+)" + COUNT, Pattern.CASE_INSENSITIVE);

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

    int itemReviewBonus() {
        String visible = itemRating.replace('\u00a0', ' ').replace('\u202f', ' ').trim();
        Matcher match = ITEM_REVIEWS.matcher(visible);
        if (!match.matches()) {
            match = ITEM_REVIEWS_WITH_LABEL.matcher(visible);
            if (!match.matches()) return UNAVAILABLE;
        }
        double rating = Double.parseDouble(match.group(1));
        double ratings = count(match.group(2), match.group(3));
        if (rating < 1 || rating > 5 || ratings == UNAVAILABLE) return UNAVAILABLE;
        if (rating < MIN_ITEM_RATING || ratings < 10) return 0;
        if (ratings >= 100) return 3;
        return ratings >= 50 ? 2 : 1;
    }

    int salesBonus() {
        String visible = sold.replace('\u00a0', ' ').replace('\u202f', ' ').trim();
        Matcher match = SALES.matcher(visible);
        if (!match.matches()) {
            match = SALES_WITH_LABEL_FIRST.matcher(visible);
            if (!match.matches()) return UNAVAILABLE;
        }
        double units = count(match.group(1), match.group(2));
        if (units == UNAVAILABLE) return UNAVAILABLE;
        if (units >= 1_000) return 2;
        return units >= 100 ? 1 : 0;
    }

    private static double count(String digits, String unit) {
        double amount = Double.parseDouble(digits.replace(",", ""));
        if (unit != null) amount *= unit.equalsIgnoreCase("k") ? 1_000 : 1_000_000;
        return Double.isFinite(amount) && (unit != null || amount == Math.floor(amount)) ? amount : UNAVAILABLE;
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
                itemSignal("Quantity sold", sold, salesBonus(), score, "Needs at least 100 sold"),
                itemSignal("Item reviews", itemRating, itemReviewBonus(), score,
                        "Needs 4.5 stars or more from at least 10 ratings"),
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
        if (points == UNAVAILABLE) {
            return new ScoreRow(label, NIL, value + ". Scout couldn't identify the required figures.");
        }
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
