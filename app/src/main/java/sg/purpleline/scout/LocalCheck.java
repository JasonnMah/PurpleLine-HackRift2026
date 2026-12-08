package sg.purpleline.scout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Offline check for direct payment, contact and basic giveaway lures in visible text.
 * It can't confirm the sender or judge prices or shops, so it never returns green.
 */
final class LocalCheck {
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[!?;]|[.](?=\\s|$)");
    private static final Pattern WARNING_TEXT = Pattern.compile(
            "\\b(?:do not|don't|dont|never|avoid|decline|report|protect|warning|beware)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIRECT_REQUEST = Pattern.compile(
            "\\b(?:direct transfer requested|direct payment required)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAYMENT_ACTION = Pattern.compile(
            "\\b(?:pay|paynow|paylah|transfer|send (?:the )?(?:money|payment)|scan)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAYMENT_DESTINATION = Pattern.compile(
            "\\b(?:(?:the|this|your) seller directly|directly (?:to|via|by)|me directly"
                    + "|(?:to|paynow|paylah)\\s+(?:the seller|seller|us|me|my account)"
                    + "|(?:paylah|transfer|pay)\\s+(?:to\\s+)?(?:my|our)\\b"
                    + "|(?:outside|off)[ -](?:the\\s+)?(?:shopee|lazada|carousell|platform|app)"
                    + "|personal\\s+(?:paynow|account|qr)|our (?:bank account|paynow|payment qr)"
                    + "|bank transfer|deposit first|payment first|pay first|pay (?:a |the )?deposit)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_APP = Pattern.compile(
            "\\b(?:whats\\s?app|watsapp|wechat|telegram|tele|signal)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_INVITE = Pattern.compile(
            "\\b(?:(?:whats\\s?app|watsapp|wechat|telegram|signal)\\s*(?:me|us|at|id|number|no\\.?|:)"
                    + "|(?:my|our)\\s+(?:whats\\s?app|watsapp|wechat|telegram|tele|signal)"
                    + "|(?:add|contact|pm|dm|text|msg|message|chat with|call|reach)\\s+(?:me|us)\\s+(?:on|via|at|through|in))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHAT_LINK = Pattern.compile(
            "\\b(?:wa\\.me|t\\.me|api\\.whatsapp\\.com|chat\\.whatsapp\\.com)/", Pattern.CASE_INSENSITIVE);
    private static final Pattern SG_PHONE = Pattern.compile("(?<!\\d)(?:\\+?65[\\s-]?)?[89]\\d{3}[\\s-]?\\d{4}(?!\\d)");
    private static final Pattern CONTACT_VERB = Pattern.compile(
            "\\b(?:call|text|sms|msg|message|contact|pm|dm|add|whats\\s?app)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern GIVEAWAY = Pattern.compile(
            "\\b(?:giveaway|prize|lucky draw|raffle)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PRIZE_CLAIM = Pattern.compile(
            "\\b(?:you(?: have|'ve)? won (?:a prize|a gift|our giveaway)|claim (?:your|the) prize|pay (?:a|the) fee to claim)\\b",
            Pattern.CASE_INSENSITIVE);

    private LocalCheck() {
    }

    static Verdict check(String screenText) {
        if (screenText == null || screenText.trim().isEmpty()) {
            return Verdict.cannotCheck("Scout couldn't read this screen",
                    "Scout couldn't find any words on this screen to check.");
        }
        List<Verdict.Flag> flags = new ArrayList<>();
        String giveaway = "";
        for (String rawLine : screenText.split("\\n+")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            boolean giveawayLine = false;
            if (!WARNING_TEXT.matcher(line).find() && MessageCheck.hasLink(line)) {
                if (PRIZE_CLAIM.matcher(line).find()) {
                    return MessageCheck.assess(line, "", Verdict.Source.BASIC);
                }
                giveawayLine = GIVEAWAY.matcher(line).find();
                if (giveaway.isEmpty() && giveawayLine) giveaway = line;
            }
            for (String sentence : SENTENCE_SPLIT.split(line)) {
                if (WARNING_TEXT.matcher(sentence).find()) continue;
                if (flags.size() < VerdictParser.MAX_FLAGS
                        && (asksForOffAppPayment(sentence) || (!giveawayLine && invitesOffAppChat(sentence)))) {
                    addOnce(flags, VerdictParser.clip(sentence, 140));
                }
            }
        }
        if (!flags.isEmpty()) {
            return new Verdict(Verdict.Level.RED, TrustScore.DIRECT_REQUEST,
                    "This text asks for a direct payment or contact",
                    "Scout read: “" + flags.get(0).evidence + "”",
                    "Don't send money or follow the contact details. Verify the request through a channel you already trust.",
                    "", flags, Verdict.Source.BASIC, "", 0);
        }
        if (!giveaway.isEmpty()) return MessageCheck.assess("", giveaway, Verdict.Source.BASIC);
        return new Verdict(Verdict.Level.YELLOW, TrustScore.LIMITED,
                "Scout could only do a basic check",
                "Scout looked for direct payment, contact and prize requests in the visible text.",
                "Verify unexpected requests independently before opening links, paying or sharing details.",
                "", Collections.emptyList(), Verdict.Source.BASIC, "", 0);
    }

    static boolean asksForOffAppPayment(String sentence) {
        if (DIRECT_REQUEST.matcher(sentence).find()) return true;
        return PAYMENT_ACTION.matcher(sentence).find() && PAYMENT_DESTINATION.matcher(sentence).find();
    }

    static boolean invitesOffAppChat(String sentence) {
        if (CHAT_LINK.matcher(sentence).find() || CHAT_INVITE.matcher(sentence).find()) return true;
        return SG_PHONE.matcher(sentence).find()
                && (CHAT_APP.matcher(sentence).find() || CONTACT_VERB.matcher(sentence).find());
    }

    private static void addOnce(List<Verdict.Flag> flags, String evidence) {
        String safeEvidence = MessageCheck.hideLinks(evidence);
        for (Verdict.Flag flag : flags) if (flag.evidence.equals(safeEvidence)) return;
        flags.add(new Verdict.Flag("off_platform", safeEvidence));
    }
}
