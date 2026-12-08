package sg.purpleline.scout;

import java.util.List;
import java.util.regex.Pattern;

/** Turns visible message evidence into advice suitable for a chat, text or email. */
final class MessageCheck {
    private static final Pattern WEB_LINK = Pattern.compile(
            "(?:https?://|www\\.)\\S+|\\b(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:[/:?#]\\S*)?",
            Pattern.CASE_INSENSITIVE);

    private MessageCheck() {
    }

    static boolean hasLink(String text) {
        return WEB_LINK.matcher(text).find();
    }

    static String hideLinks(String text) {
        return WEB_LINK.matcher(text).replaceAll("[link hidden]");
    }

    static Verdict assess(String phishing, String giveaway, Verdict.Source source) {
        if (!phishing.isEmpty()) {
            return warning(Verdict.Level.RED, TrustScore.PHISHING, "Possible phishing message",
                    "phishing_request", phishing,
                    "Don't open the link, send money or share personal details or codes. "
                            + "Verify the claim through an official app or a contact you already trust.", source);
        }
        if (!giveaway.isEmpty()) {
            return warning(Verdict.Level.YELLOW, TrustScore.GIVEAWAY, "Check this giveaway link",
                    "giveaway_link", giveaway,
                    "Leave the link unopened. Look for the giveaway on the organiser's official app or website.", source);
        }
        return new Verdict(Verdict.Level.YELLOW, TrustScore.LIMITED, "Check who sent this message",
                "Scout couldn't verify the sender or where any link leads from this screenshot.",
                "If the request is unexpected, check with the sender using a contact you already trust.",
                "", List.of(), source, "", 0);
    }

    private static Verdict warning(Verdict.Level level, TrustScore score, String headline, String kind,
                                   String quote, String nextStep, Verdict.Source source) {
        String safeQuote = VerdictParser.clip(hideLinks(quote), 160);
        return new Verdict(level, score, headline, "The message says: “" + safeQuote + "”", nextStep,
                "", List.of(new Verdict.Flag(kind, safeQuote)), source, "", 0);
    }
}
