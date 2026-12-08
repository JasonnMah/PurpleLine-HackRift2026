package sg.purpleline.scout;

/** What the screenshot shows for sale. Purchase intent belongs to the shopper. */
final class ListingItem {
    final String name;
    final String option;
    final String evidence;
    final boolean accessory;
    final boolean optionUnclear;

    ListingItem(String kind, String name, String option, String evidence) {
        this.optionUnclear = "option_unclear".equals(kind);
        this.accessory = "accessory".equals(kind);
        boolean identified = (accessory || "product".equals(kind)) && !name.isEmpty() && !evidence.isEmpty();
        this.name = identified ? name : "";
        this.option = identified ? option : "";
        this.evidence = identified ? evidence : "";
    }

    boolean canConfirm() {
        return !name.isEmpty();
    }

    String title() {
        if (canConfirm()) return name;
        return optionUnclear ? "Selected option unclear" : "Item unclear";
    }

    String guidance() {
        if (canConfirm()) {
            return accessory
                    ? "This is an accessory. Check that you meant to buy the accessory itself."
                    : "Check that this is the item you wanted.";
        }
        return optionUnclear
                ? "Open the listing's options, select the one you want, and tap Check again."
                : "Show the full listing title and selected option, then tap Check again.";
    }

    String spokenText() {
        String text = "What Scout sees. " + title() + ". ";
        if (!option.isEmpty()) text += "Selected option. " + option + ". ";
        return text + guidance();
    }
}
