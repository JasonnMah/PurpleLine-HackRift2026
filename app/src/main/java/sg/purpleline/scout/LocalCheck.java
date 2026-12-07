package sg.purpleline.scout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Offline check of the text Scout reads from the screen. It only looks for requests to pay or chat
 * outside the app. It can't judge prices or sellers, so it never returns green.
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

    private LocalCheck() {
    }

    static Verdict check(String screenText) {
        if (screenText == null || screenText.trim().isEmpty()) {
            return Verdict.cannotCheck("Scout couldn't read this screen",
                    "Scout couldn't find any words on this screen to check.");
        }
        List<Verdict.Flag> flags = new ArrayList<>();
        scan:
        for (String rawLine : screenText.split("\\n+")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            for (String sentence : SENTENCE_SPLIT.split(line)) {
                if (WARNING_TEXT.matcher(sentence).find()) continue;
                if (asksForOffAppPayment(sentence) || invitesOffAppChat(sentence)) {
                    addOnce(flags, VerdictParser.clip(sentence, 140));
                    if (flags.size() >= VerdictParser.MAX_FLAGS) break scan;
                }
            }
        }
        if (!flags.isEmpty()) {
            return new Verdict(Verdict.Level.RED,
                    "The seller wants you to pay or chat outside the app",
                    "Paying or chatting outside the shopping app takes away your buyer protection. Scammers often ask for this.",
                    "Don't pay. Stay in the app and use its checkout, or leave this seller.",
                    "", flags, Verdict.Source.BASIC, "", 0);
        }
        return new Verdict(Verdict.Level.YELLOW,
                "Scout could only do a basic check",
                "Scout didn't see a request to pay outside the app. It couldn't check the price or the seller.",
                "Before you pay, check the seller's ratings, and pay only inside the app's checkout.",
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
        for (Verdict.Flag flag : flags) if (flag.evidence.equals(evidence)) return;
        flags.add(new Verdict.Flag("off_platform", evidence));
    }
}
