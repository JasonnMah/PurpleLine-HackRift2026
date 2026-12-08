package sg.purpleline.scout;

import java.util.Collections;
import java.util.List;

/** One scam check result, shown to the shopper and sent to family. */
public final class Verdict {
    public enum Level { GREEN, YELLOW, RED }

    /** Where the verdict came from. BASIC is the offline text check. NONE means nothing could be checked. */
    public enum Source { AI, BASIC, NONE }

    public static final class Flag {
        public final String type;
        public final String evidence;

        public Flag(String type, String evidence) {
            this.type = type;
            this.evidence = evidence;
        }

        public String label() {
            switch (type) {
                case "off_platform_payment": return "Payment outside the marketplace";
                case "off_platform_contact": return "Move the conversation outside the marketplace";
                case "off_platform": return "Asks you to pay or chat outside the app";
                case "phishing_request": return "Possible phishing request";
                case "giveaway_link": return "Unverified giveaway link";
                case "price_anomaly": return "Price looks too good to be true";
                case "seller_credibility": return "Shop record needs a closer look";
                default: return "Other warning sign";
            }
        }
    }

    public final Level level;
    final TrustScore trustScore;
    final ListingItem item;
    final List<ListingEvidence.ScoreRow> scoreBreakdown;
    final PriceComparison.Query priceQuery;
    final ListingCapture listingCapture;
    public final String headline;
    public final String reason;
    public final String nextStep;
    public final String familyMessage;
    public final List<Flag> flags;
    public final Source source;
    /** Why the check was limited, or empty. */
    public final String note;
    public final long latencyMs;

    Verdict(Level level, TrustScore trustScore, String headline, String reason, String nextStep, String familyMessage,
                   List<Flag> flags, Source source, String note, long latencyMs) {
        this(level, trustScore, headline, reason, nextStep, familyMessage, flags, source, note, latencyMs,
                null, List.of(), null, null);
    }

    Verdict(Level level, TrustScore trustScore, String headline, String reason, String nextStep, String familyMessage,
            List<Flag> flags, Source source, String note, long latencyMs, ListingItem item,
            List<ListingEvidence.ScoreRow> scoreBreakdown, PriceComparison.Query priceQuery) {
        this(level, trustScore, headline, reason, nextStep, familyMessage, flags, source, note, latencyMs,
                item, scoreBreakdown, priceQuery, null);
    }

    private Verdict(Level level, TrustScore trustScore, String headline, String reason, String nextStep, String familyMessage,
                    List<Flag> flags, Source source, String note, long latencyMs, ListingItem item,
                    List<ListingEvidence.ScoreRow> scoreBreakdown, PriceComparison.Query priceQuery,
                    ListingCapture listingCapture) {
        this.level = level;
        this.trustScore = trustScore;
        this.item = item;
        this.scoreBreakdown = scoreBreakdown;
        this.priceQuery = priceQuery;
        this.listingCapture = listingCapture;
        this.headline = headline;
        this.reason = reason;
        this.nextStep = nextStep;
        this.familyMessage = familyMessage;
        this.flags = Collections.unmodifiableList(flags);
        this.source = source;
        this.note = note;
        this.latencyMs = latencyMs;
    }

    public Verdict withSource(Source source, String note, long latencyMs) {
        return new Verdict(level, trustScore, headline, reason, nextStep, familyMessage, flags, source, note,
                latencyMs, item, scoreBreakdown, priceQuery, listingCapture);
    }

    Verdict withListingCapture(ListingCapture capture) {
        return new Verdict(level, trustScore, headline, reason, nextStep, familyMessage, flags, source, note,
                latencyMs, item, scoreBreakdown, priceQuery, capture);
    }

    public String levelLabel() {
        switch (level) {
            case GREEN: return "Shop details support trust";
            case RED: return "Stop. This looks like a scam";
            default: return "Be careful";
        }
    }

    public String spokenText() {
        String assessment = headline + ". " + reason + " " + nextStep;
        String itemText = item == null ? "" : item.spokenText() + " ";
        return levelLabel() + ". "
                + (level == Level.RED ? assessment + " " + itemText : itemText + assessment + " ")
                + trustScore.label() + ". " + trustScore.explanation;
    }

    public boolean suggestsFamilyCheck() {
        return level != Level.GREEN;
    }

    public static String defaultHeadline(Level level) {
        switch (level) {
            case GREEN: return "Review the item and shop details";
            case RED: return "This looks like a scam";
            default: return "Some things need a closer look";
        }
    }

    public static String defaultNextStep(Level level) {
        switch (level) {
            case GREEN: return "Confirm the item and option. Use the marketplace checkout if you decide to buy.";
            case RED: return "Don't pay. Go back and leave this listing or chat.";
            default: return "Don't pay yet. Ask someone you trust to check it with you.";
        }
    }

    /** A cautious result for when Scout can't see or read the screen. Never green. */
    public static Verdict cannotCheck(String headline, String reason) {
        return new Verdict(Level.YELLOW, TrustScore.LIMITED, headline, reason,
                "Don't pay yet. Ask someone you trust to check it with you.",
                "", Collections.emptyList(), Source.NONE, "", 0);
    }
}
