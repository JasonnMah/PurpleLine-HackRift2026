package sg.purpleline.scout;

/** Builds the WhatsApp message a shopper sends to a family member. */
final class FamilyMessage {
    private FamilyMessage() {
    }

    /** Digits for WhatsApp, with Singapore's 65 added to 8-digit mobile numbers. Empty if unusable. */
    static String whatsAppNumber(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("\\D", "");
        if (digits.length() == 8 && (digits.charAt(0) == '8' || digits.charAt(0) == '9')) return "65" + digits;
        // Anything else must already include a country code, so it is at least 10 digits.
        return digits.length() >= 10 && digits.length() <= 15 ? digits : "";
    }

    static String build(Verdict verdict, String familyName, boolean hasScreenshot) {
        String name = familyName == null ? "" : familyName.trim();
        StringBuilder message = new StringBuilder();
        message.append(name.isEmpty() ? "Hi" : "Hi " + name).append(", can you help me check this before I pay?\n\n");
        message.append("Scout says: ").append(verdict.levelLabel()).append(". ").append(verdict.headline);
        if (!verdict.headline.endsWith(".")) message.append('.');
        message.append('\n');
        message.append(verdict.familyMessage.isEmpty() ? verdict.reason : verdict.familyMessage).append('\n');
        if (!verdict.flags.isEmpty()) {
            message.append("\nWarning signs:\n");
            for (Verdict.Flag flag : verdict.flags) {
                message.append("• ").append(flag.label()).append(": ").append(flag.evidence).append('\n');
            }
        }
        message.append('\n');
        if (hasScreenshot) message.append("The screenshot is attached. ");
        message.append("(Sent from Scout)");
        return message.toString();
    }
}
