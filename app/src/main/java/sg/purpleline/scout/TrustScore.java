package sg.purpleline.scout;

/** Fixed overall transaction score based only on signals visible in this check. */
final class TrustScore {
    static final TrustScore LIMITED = new TrustScore(50,
            "50% is the starting point. Scout has too little evidence to judge this screen.");
    static final TrustScore PHISHING = new TrustScore(0,
            "The message asks you to do something that could expose your money or personal details.");
    static final TrustScore GIVEAWAY = new TrustScore(30,
            "Scout saw a giveaway link whose sender and destination need checking.");
    static final TrustScore DIRECT_REQUEST = new TrustScore(0,
            "Scout found a request for a direct payment or contact.");
    static final TrustScore OFF_PLATFORM = new TrustScore(0,
            "A request to pay or move the deal outside the marketplace overrides shop ratings.");
    static final TrustScore PRICE_AND_SHOP = new TrustScore(20,
            "The comparable price and the shop's low rating both need checking.");
    static final TrustScore PRICE = new TrustScore(30,
            "The same item is shown at a much higher price elsewhere on this screen.");
    static final TrustScore SHOP = new TrustScore(35,
            "The shop has a low average across enough ratings to raise a concern.");

    final int percent;
    final String explanation;
    final int reviewPoints;
    final int badgePoints;
    final int itemReviewPoints;
    final int salesPoints;

    private TrustScore(int percent, String explanation) {
        this(percent, explanation, 0, 0, 0, 0);
    }

    private TrustScore(int percent, String explanation, int reviewPoints, int badgePoints, int itemReviewPoints,
                       int salesPoints) {
        this.percent = percent;
        this.explanation = explanation;
        this.reviewPoints = reviewPoints;
        this.badgePoints = badgePoints;
        this.itemReviewPoints = itemReviewPoints;
        this.salesPoints = salesPoints;
    }

    /** Scores visible listing evidence after the warning rules have cleared. */
    static TrustScore listing(ListingEvidence listing) {
        Number shopRating = listing.shopRating();
        Number shopRatings = listing.shopCount();
        boolean canScoreShop = listing.item().canConfirm() && listing.hasClearPrice() && !listing.seller().isEmpty();
        boolean strongReviews = canScoreShop && listing.hasShopHistory()
                && shopRating != null && shopRating.doubleValue() >= 4.5;

        int badgePoints = canScoreShop && !listing.badge().isEmpty() ? 15 : 0;
        int reviewPoints = strongReviews ? (shopRatings.intValue() >= 100 ? 25 : 20) : 0;
        int itemReviewPoints = listing.hasStrongItemReviews() ? 3 : 0;
        int salesPoints = listing.hasManySales() ? 2 : 0;
        int extraPoints = badgePoints + reviewPoints + itemReviewPoints + salesPoints;
        if (extraPoints == 0) return LIMITED;

        StringBuilder why = new StringBuilder("Starts at 50%.");
        if (badgePoints > 0) {
            why.append(" The marketplace shop badge adds ").append(badgePoints).append(" points.");
        }
        if (reviewPoints > 0) {
            why.append(" The shop's ").append(shopRating).append(" out of 5 from ")
                    .append(shopRatings.intValue()).append(" ratings adds ").append(reviewPoints)
                    .append(" points.");
        }
        if (itemReviewPoints > 0) {
            why.append(" The item reviews add ").append(itemReviewPoints).append(" points.");
        }
        if (salesPoints > 0) {
            why.append(" The quantity sold adds ").append(salesPoints).append(" points.");
        }
        if (badgePoints == 0 && reviewPoints == 0) {
            why.append(" Scout still needs enough details about this offer and shop.");
        }
        why.append(" A high score can't guarantee a safe purchase.");
        return new TrustScore(LIMITED.percent + extraPoints, why.toString(), reviewPoints, badgePoints,
                itemReviewPoints, salesPoints);
    }

    String label() {
        return "Trust score " + percent + "%";
    }
}
