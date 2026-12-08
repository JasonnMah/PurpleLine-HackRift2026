package sg.purpleline.scout;

/** Fixed overall transaction score based only on signals visible in this check. */
final class TrustScore {
    static final TrustScore LIMITED = new TrustScore(50,
            "50% is the starting point. Scout has too little evidence to judge this purchase.");
    static final TrustScore OFF_PLATFORM = new TrustScore(0,
            "A request to pay or move the deal outside the marketplace overrides shop ratings.");
    static final TrustScore PRICE_AND_SHOP = new TrustScore(20,
            "Both the price difference and the shop's record lower the score.");
    static final TrustScore PRICE = new TrustScore(30,
            "The same item is shown at a much higher price elsewhere on this screen.");
    static final TrustScore SHOP = new TrustScore(35,
            "The shop's rating, review count or age raises a concern.");

    final int percent;
    final String explanation;

    private TrustScore(int percent, String explanation) {
        this.percent = percent;
        this.explanation = explanation;
    }

    /** Used for priced listings after the existing warning rules have cleared. */
    static TrustScore listing(String badge, Number shopRating, Number shopRatings) {
        boolean strongReviews = shopRating != null && shopRating.doubleValue() >= 4.5
                && shopRatings != null && shopRatings.intValue() >= 10;
        if (badge.isEmpty() && !strongReviews) return LIMITED;

        int points = 50;
        StringBuilder why = new StringBuilder("Starts at 50%.");
        if (!badge.isEmpty()) {
            points += 20;
            why.append(" The marketplace shop badge adds 20 points.");
        }
        if (strongReviews) {
            int reviewPoints = shopRatings.intValue() >= 100 ? 30 : 20;
            points += reviewPoints;
            why.append(" The shop's ").append(shopRating).append(" out of 5 from ")
                    .append(shopRatings.intValue()).append(" ratings adds ").append(reviewPoints)
                    .append(" points.");
        }
        why.append(" A high score can't guarantee a safe purchase.");
        return new TrustScore(points, why.toString());
    }

    String label() {
        return "Overall trust score " + percent + "%";
    }
}
