package sg.purpleline.scout;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.Executor;

/** The card that shows a verdict. Used by the floating pill and inside the app. */
final class VerdictPanel {
    interface Actions {
        void onReadAgain();

        void onAskFamily();

        void onClose();
    }

    private VerdictPanel() {
    }

    static View loading(Context context, String message, Runnable onCancel) {
        LinearLayout card = card(context);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        card.addView(spinner, new LinearLayout.LayoutParams(Ui.dp(context, 56), Ui.dp(context, 56)));
        TextView title = Ui.text(context, message, 24, Ui.INK, true);
        title.setGravity(Gravity.CENTER);
        card.addView(title, Ui.fullWidth(context, 14));
        TextView detail = Ui.text(context, "This takes a few seconds. Wait for the result before acting.", 18, Ui.MUTED, false);
        detail.setGravity(Gravity.CENTER);
        card.addView(detail, Ui.fullWidth(context, 8));
        if (onCancel != null) {
            Button cancel = Ui.button(context, "Cancel", false);
            cancel.setOnClickListener(view -> onCancel.run());
            card.addView(cancel, Ui.fullWidth(context, 18));
        }
        return scroll(context, card);
    }

    static View verdict(Context context, Verdict verdict, String familyName, Actions actions, Executor worker,
                        Runnable addShopScreenshot) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.rounded(context, Ui.PAPER, 24));
        int pad = Ui.dp(context, 14);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad, pad, Ui.dp(context, 10));
        int strong = Ui.strong(verdict.level);

        TextView badge = Ui.text(context, Ui.symbol(verdict.level) + "  " + verdict.levelLabel(), 20, Color.WHITE, true);
        badge.setBackground(Ui.rounded(context, strong, 12));
        badge.setPadding(pad, Ui.dp(context, 8), pad, Ui.dp(context, 8));
        badge.setContentDescription(verdict.levelLabel());
        content.addView(badge, Ui.fullWidth(context, 0));

        content.addView(Ui.text(context, verdict.trustScore.label(), 19, Ui.INK, true), Ui.fullWidth(context, 8));
        if (!verdict.note.isEmpty()) {
            content.addView(Ui.text(context, verdict.note, 14, Ui.MUTED, false), Ui.fullWidth(context, 2));
        }
        if (addShopScreenshot != null) {
            Button add = compactButton(context, "Add shop screenshot", false);
            add.setOnClickListener(view -> addShopScreenshot.run());
            content.addView(add, Ui.fullWidth(context, 10));
        }
        if (verdict.item != null && verdict.level != Verdict.Level.RED) {
            content.addView(itemConfirmation(context, verdict.item, actions::onClose), Ui.fullWidth(context, 10));
        }

        LinearLayout next = new LinearLayout(context);
        next.setOrientation(LinearLayout.VERTICAL);
        next.setBackground(Ui.rounded(context, Ui.pale(verdict.level), 12));
        int sectionPad = Ui.dp(context, 11);
        next.setPadding(sectionPad, sectionPad, sectionPad, sectionPad);
        next.addView(Ui.text(context, "What to do", 17, strong, true));
        next.addView(Ui.text(context, verdict.nextStep, 17, Ui.INK, false), Ui.fullWidth(context, 3));
        if (verdict.level != Verdict.Level.GREEN) {
            if (verdict.item == null || verdict.flags.isEmpty()) {
                next.addView(Ui.text(context, verdict.headline, 15, Ui.INK, true), Ui.fullWidth(context, 7));
            }
            if (verdict.item == null || !verdict.flags.isEmpty()) {
                next.addView(Ui.text(context, verdict.reason, 15, Ui.MUTED, false), Ui.fullWidth(context, 5));
            }
            for (Verdict.Flag flag : verdict.flags) {
                if (verdict.reason.contains(flag.evidence)) continue;
                next.addView(Ui.text(context, flag.label() + " · " + flag.evidence, 15, Ui.MUTED, false),
                        Ui.fullWidth(context, 4));
            }
        }
        content.addView(next, Ui.fullWidth(context, 10));
        if (verdict.level != Verdict.Level.RED && verdict.priceQuery != null) {
            content.addView(priceComparison(context, verdict.priceQuery, actions::onClose, worker, sectionPad),
                    Ui.fullWidth(context, 10));
        } else if (verdict.level != Verdict.Level.RED && verdict.item != null && !verdict.item.accessory) {
            content.addView(Ui.text(context, "To check online prices, show the brand and exact model of the new item.",
                    15, Ui.MUTED, false), Ui.fullWidth(context, 10));
        }
        content.addView(Ui.text(context, verdict.trustScore.explanation, 16, Ui.MUTED, false), Ui.fullWidth(context, 10));
        if (!verdict.scoreBreakdown.isEmpty()) {
            content.addView(scoreBreakdown(context, verdict, sectionPad), Ui.fullWidth(context, 10));
        }
        panel.addView(scroll(context, content), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View divider = new View(context);
        divider.setBackgroundColor(Ui.LINE);
        panel.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 1)));
        panel.addView(verdictActions(context, verdict, familyName, actions, pad), Ui.fullWidth(context, 0));
        return panel;
    }

    private static View verdictActions(Context context, Verdict verdict, String familyName, Actions actions, int pad) {
        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(pad, Ui.dp(context, 8), pad, pad);
        if (verdict.suggestsFamilyCheck()) {
            String who = familyName == null || familyName.trim().isEmpty() ? "family" : familyName.trim();
            Button family = compactButton(context, "Ask " + who + " to check", true);
            family.setOnClickListener(view -> actions.onAskFamily());
            footer.addView(family, Ui.fullWidth(context, 0));
        }
        LinearLayout shortcuts = new LinearLayout(context);
        Button again = compactButton(context, "Read again", false);
        again.setOnClickListener(view -> actions.onReadAgain());
        shortcuts.addView(again, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        Button close = compactButton(context, "Close", false);
        close.setOnClickListener(view -> actions.onClose());
        LinearLayout.LayoutParams closeSize = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        closeSize.setMarginStart(Ui.dp(context, 8));
        shortcuts.addView(close, closeSize);
        footer.addView(shortcuts, Ui.fullWidth(context, verdict.suggestsFamilyCheck() ? 6 : 0));
        return footer;
    }

    static View confirmShopScreenshot(Context context, ListingCapture first, ListingCapture second,
                                      Runnable combine, Runnable keepSeparate) {
        LinearLayout card = card(context);
        card.addView(Ui.text(context, "Is this the seller on the first listing?", 24, Ui.INK, true));
        card.addView(Ui.text(context, "First listing: " + first.evidence().item().title()
                + "\nShop in the second screenshot: " + second.evidence().seller(), 20, Ui.INK, false),
                Ui.fullWidth(context, 12));
        card.addView(Ui.text(context, "Confirm only if you opened this seller from the first listing.", 18, Ui.MUTED, false),
                Ui.fullWidth(context, 8));
        Button useShop = Ui.button(context, "Use these shop details", true);
        useShop.setOnClickListener(view -> combine.run());
        card.addView(useShop, Ui.fullWidth(context, 14));
        Button separate = Ui.button(context, "Keep the checks separate", false);
        separate.setOnClickListener(view -> keepSeparate.run());
        card.addView(separate, Ui.fullWidth(context, 8));
        return scroll(context, card);
    }

    private static View priceComparison(Context context, PriceComparison.Query query, Runnable onClose,
                                        Executor worker, int pad) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 14));
        section.setPadding(pad, pad, pad, pad);
        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(Ui.text(context, "Singapore price comparison", 17, Ui.INK, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String listingPrice = query.listingCents() > 0 ? PriceComparison.sgd(query.listingCents()) : "NIL";
        TextView price = Ui.text(context, listingPrice, 15, Ui.MUTED, false);
        price.setContentDescription(query.listingCents() > 0 ? "Listing price " + listingPrice : "Listing price unavailable");
        heading.addView(price);
        section.addView(heading, Ui.fullWidth(context, 0));
        section.addView(Ui.text(context, query.product(), 15, Ui.MUTED, false), Ui.fullWidth(context, 4));
        boolean canCompare = ShoppingSearch.available() || OfficialPrices.hasDirectPage(query);
        TextView summary = Ui.text(context, "", 16, Ui.MUTED, false);
        summary.setVisibility(View.GONE);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        section.addView(summary, Ui.fullWidth(context, 6));

        Button openShopping = compactButton(context, "Open Google Shopping", false);
        openShopping.setOnClickListener(view -> openShoppingLink(context, query.googleShoppingUrl(), onClose));
        if (canCompare) {
            openShopping.setVisibility(View.GONE);
            Button check = compactButton(context, "Compare online prices", false);
            section.addView(check, Ui.fullWidth(context, 7));
            LinearLayout offers = new LinearLayout(context);
            offers.setOrientation(LinearLayout.VERTICAL);
            section.addView(offers, Ui.fullWidth(context, 0));
            Handler main = new Handler(Looper.getMainLooper());
            check.setOnClickListener(view -> {
                check.setEnabled(false);
                offers.removeAllViews();
                summary.setVisibility(View.VISIBLE);
                summary.setText("Checking online prices…");
                worker.execute(() -> {
                    PriceComparison comparison = ShoppingSearch.compare(query);
                    main.post(() -> {
                        if (!section.isAttachedToWindow()) return;
                        check.setEnabled(true);
                        check.setText("Compare again");
                        showOnlinePrices(context, comparison, summary, offers, onClose);
                        openShopping.setVisibility(View.VISIBLE);
                    });
                });
            });
        }
        section.addView(openShopping, Ui.fullWidth(context, 7));
        return section;
    }

    private static void showOnlinePrices(Context context, PriceComparison comparison, TextView summary,
                                         LinearLayout offers, Runnable onClose) {
        summary.setTextColor(comparison.unusuallyLow() ? Ui.strong(Verdict.Level.YELLOW) : Ui.MUTED);
        PriceComparison.OfficialPrice officialPrice = comparison.officialPrice();
        if (officialPrice != null) {
            PriceComparison.Offer official = officialPrice.reference();
            if (officialPrice.referenceOnly()) {
                String lowest = PriceComparison.sgd(official.cents());
                String reference = officialPrice.highestCents() == official.cents()
                        ? "Official reference price: " + lowest + " from " + official.seller() + "\n" + official.title()
                        : "Official " + official.seller() + " prices: " + lowest + " to "
                                + PriceComparison.sgd(officialPrice.highestCents());
                summary.setText(reference
                        + "\nShow the selected option and listing price for an exact comparison.");
            } else {
                long percent = comparison.percentBelowOfficial();
                String difference = percent == 0 ? "Your listing is close to the brand price."
                        : "Your listing is " + Math.abs(percent) + "% " + (percent > 0 ? "below" : "above")
                                + " the brand price.";
                summary.setText("Official brand price: " + PriceComparison.sgd(official.cents()) + " from "
                        + official.seller() + "\n" + official.title() + "\n" + difference + (comparison.unusuallyLow()
                        ? " Check that the listing includes the complete item and correct option before paying." : ""));
            }
            Button source = compactButton(context, "View official product page", false);
            boolean separateRangeSources = officialPrice.referenceOnly()
                    && officialPrice.highestCents() != official.cents()
                    && !officialPrice.upper().sourceUrl().equals(official.sourceUrl());
            if (separateRangeSources) source.setText("View lower-priced official option");
            source.setOnClickListener(view -> openShoppingLink(context, official.sourceUrl(), onClose));
            offers.addView(source, Ui.fullWidth(context, 8));
            if (separateRangeSources) {
                Button upper = compactButton(context, "View higher-priced official option", false);
                upper.setOnClickListener(view -> openShoppingLink(context, officialPrice.upper().sourceUrl(), onClose));
                offers.addView(upper, Ui.fullWidth(context, 8));
            }
            return;
        }
        if (!comparison.error().isEmpty()) {
            summary.setText(comparison.error());
        } else if (!comparison.hasEstimate()) {
            summary.setText("No official brand price confirmed. Scout needs at least 3 matching sellers to estimate a typical price.");
        } else if (comparison.query().referenceOnly()) {
            summary.setText("Price range from " + comparison.offers().size() + " matching sellers: "
                    + PriceComparison.sgd(comparison.lowestCents()) + " to "
                    + PriceComparison.sgd(comparison.highestCents())
                    + "\nShow the selected option and listing price for an exact comparison.");
        } else {
            String gap = comparison.unusuallyLow()
                    ? "Unusually low asking price. This listing is " + comparison.percentBelowMedian()
                            + "% below the middle offer. Check the item and seller before paying.\n"
                    : "";
            summary.setText(gap + "No matching official brand price confirmed.\nAverage from "
                    + comparison.offers().size() + " sellers: "
                    + PriceComparison.sgd(comparison.averageCents()) + "\nMiddle price: "
                    + PriceComparison.sgd(comparison.medianCents()) + "\nOffer range: "
                    + PriceComparison.sgd(comparison.lowestCents()) + " to "
                    + PriceComparison.sgd(comparison.highestCents()));
        }
        for (PriceComparison.Offer offer : comparison.offers()) {
            Button link = compactButton(context, offer.seller() + " · " + PriceComparison.sgd(offer.cents()), false);
            link.setContentDescription(link.getText() + ". " + offer.title() + ". Open offer.");
            link.setOnClickListener(view -> openShoppingLink(context, offer.sourceUrl(), onClose));
            offers.addView(link, Ui.fullWidth(context, 8));
        }
    }

    private static void openShoppingLink(Context context, String url, Runnable onClose) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            onClose.run();
        } catch (ActivityNotFoundException error) {
            Toast.makeText(context, "No browser is available to open this offer.", Toast.LENGTH_LONG).show();
        }
    }

    private static View scoreBreakdown(Context context, Verdict verdict, int pad) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        Button toggle = compactButton(context, "Show score breakdown", false);
        section.addView(toggle, Ui.fullWidth(context, 0));

        LinearLayout details = new LinearLayout(context);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 14));
        details.setPadding(pad, 0, pad, pad);
        details.addView(Ui.text(context, "NIL means Scout could not assess that detail.", 15, Ui.MUTED, false),
                Ui.fullWidth(context, 10));
        for (ListingEvidence.ScoreRow row : verdict.scoreBreakdown) {
            details.addView(Ui.text(context, row.label() + " · " + row.effect(), 16, Ui.INK, true),
                    Ui.fullWidth(context, 10));
            if (!row.evidence().isEmpty()) {
                details.addView(Ui.text(context, row.evidence(), 15, Ui.MUTED, false), Ui.fullWidth(context, 4));
            }
        }
        details.setVisibility(View.GONE);
        section.addView(details, Ui.fullWidth(context, 7));
        toggle.setOnClickListener(view -> {
            boolean expanded = details.getVisibility() == View.VISIBLE;
            details.setVisibility(expanded ? View.GONE : View.VISIBLE);
            toggle.setText(expanded ? "Show score breakdown" : "Hide score breakdown");
        });
        return section;
    }

    private static View itemConfirmation(Context context, ListingItem item, Runnable onClose) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 14));
        int pad = Ui.dp(context, 11);
        section.setPadding(pad, pad, pad, pad);
        section.addView(Ui.text(context, "What is this?", 17, Ui.PURPLE, true));
        section.addView(Ui.text(context, item.title(), 19, Ui.INK, true), Ui.fullWidth(context, 3));
        if (!item.option.isEmpty() && !item.option.equalsIgnoreCase(item.title())) {
            section.addView(Ui.text(context, "Selected option: " + item.option, 15, Ui.MUTED, false),
                    Ui.fullWidth(context, 3));
        }
        if (item.accessory) {
            section.addView(Ui.text(context, "Accessory", 15, Ui.MUTED, false), Ui.fullWidth(context, 3));
        }
        if (!item.canConfirm()) return section;

        Button yes = compactButton(context, "Yes, that's what I wanted", false);
        Button other = compactButton(context, "I wanted something else", false);
        yes.setOnClickListener(view -> onClose.run());
        other.setOnClickListener(view -> {
            onClose.run();
            Toast.makeText(context, "Find the item you wanted and check it before paying.", Toast.LENGTH_LONG).show();
        });
        section.addView(yes, Ui.fullWidth(context, 7));
        section.addView(other, Ui.fullWidth(context, 5));
        return section;
    }

    private static Button compactButton(Context context, String label, boolean primary) {
        Button button = Ui.button(context, label, primary);
        button.setTextSize(16);
        button.setMinHeight(Ui.dp(context, 48));
        int horizontal = Ui.dp(context, 10);
        int vertical = Ui.dp(context, 6);
        button.setPadding(horizontal, vertical, horizontal, vertical);
        return button;
    }

    private static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(context, Ui.PAPER, 24));
        int pad = Ui.dp(context, 20);
        card.setPadding(pad, pad, pad, pad);
        return card;
    }

    private static ScrollView scroll(Context context, View card) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.addView(card);
        return scroll;
    }
}
