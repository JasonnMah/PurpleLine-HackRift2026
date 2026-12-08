package sg.purpleline.scout;

import java.text.Normalizer;
import java.util.Locale;

/** Extracted facts for one view that the shopper may explicitly add to a listing check. */
record ListingCapture(ListingEvidence evidence, String title, String marketplace, String selection,
                      String payment, String contact, String recent, boolean shopProfile) {
    enum Match { LINKED, CONFIRM_SELLER, DIFFERENT, INCOMPLETE }

    boolean canStart() {
        return !shopProfile && evidence.item().canConfirm();
    }

    Match match(ListingCapture next) {
        if (next == null || next == this) return Match.INCOMPLETE;
        if (different(marketplace, next.marketplace) || different(evidence.seller(), next.evidence.seller())
                || different(title, next.title) || different(selection, next.selection)
                || (!next.shopProfile && differentPrices(evidence.price(), next.evidence.price()))
                || (evidence.item().canConfirm() && next.evidence.item().canConfirm()
                        && evidence.item().accessory != next.evidence.item().accessory)) {
            return Match.DIFFERENT;
        }
        if (next.evidence.seller().isEmpty() || !next.hasShopDetails()) return Match.INCOMPLETE;
        boolean sameSeller = same(evidence.seller(), next.evidence.seller());
        if (sameSeller && (next.shopProfile ? same(marketplace, next.marketplace) : same(title, next.title))) {
            return Match.LINKED;
        }
        return Match.CONFIRM_SELLER;
    }

    private boolean hasShopDetails() {
        return evidence.shopRating() != null || evidence.shopCount() != null
                || !evidence.badge().isEmpty() || !recent.isEmpty();
    }

    ListingCapture withShopDetails(ListingCapture next) {
        ListingEvidence added = next.evidence;
        String seller = firstVisible(evidence.seller(), added.seller());
        PriceComparison.Query priceQuery = evidence.priceQuery();
        if (priceQuery != null && priceQuery.seller().isEmpty()) {
            priceQuery = new PriceComparison.Query(priceQuery.model(), priceQuery.variant(), seller,
                    priceQuery.listingCents(), priceQuery.optionUnclear());
        }
        ListingEvidence combined = new ListingEvidence(evidence.item(), seller,
                firstVisible(evidence.badge(), added.badge()), lower(evidence.shopRating(), added.shopRating()),
                lower(evidence.shopCount(), added.shopCount()), evidence.itemRating(), evidence.sold(),
                evidence.price(), evidence.priceReference(), priceQuery);
        return new ListingCapture(combined, title, firstVisible(marketplace, next.marketplace), selection,
                firstVisible(payment, next.payment), firstVisible(contact, next.contact),
                firstVisible(recent, next.recent), false);
    }

    private static Number lower(Number first, Number second) {
        if (first == null) return second;
        if (second == null) return first;
        return first.doubleValue() <= second.doubleValue() ? first : second;
    }

    private static String firstVisible(String first, String second) {
        return first.isEmpty() ? second : first;
    }

    private static boolean differentPrices(String first, String second) {
        if (!different(first, second)) return false;
        long firstCents = PriceComparison.parseCents(first);
        long secondCents = PriceComparison.parseCents(second);
        return firstCents == 0 || firstCents != secondCents;
    }

    private static boolean different(String first, String second) {
        return !first.isEmpty() && !second.isEmpty() && !same(first, second);
    }

    private static boolean same(String first, String second) {
        return !first.isEmpty() && !second.isEmpty() && normalise(first).equals(normalise(second));
    }

    private static String normalise(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }
}
