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
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;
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
        LinearLayout card = card(context);
        int strong = Ui.strong(verdict.level);

        TextView badge = Ui.text(context, Ui.symbol(verdict.level) + "  " + verdict.levelLabel(), 22, Color.WHITE, true);
        badge.setBackground(Ui.rounded(context, strong, 14));
        int pad = Ui.dp(context, 14);
        badge.setPadding(pad, pad, pad, pad);
        badge.setContentDescription(verdict.levelLabel());
        card.addView(badge, Ui.fullWidth(context, 0));

        card.addView(Ui.text(context, verdict.trustScore.label(), 22, Ui.INK, true), Ui.fullWidth(context, 14));
        if (!verdict.note.isEmpty()) {
            card.addView(Ui.text(context, verdict.note, 17, Ui.MUTED, false), Ui.fullWidth(context, 8));
        }
        if (addShopScreenshot != null) {
            Button add = Ui.button(context, "Add shop screenshot", false);
            add.setOnClickListener(view -> addShopScreenshot.run());
            card.addView(add, Ui.fullWidth(context, 12));
        }
        if (verdict.item != null && verdict.level != Verdict.Level.RED) {
            card.addView(itemConfirmation(context, verdict.item, pad, actions::onClose), Ui.fullWidth(context, 12));
        }
        card.addView(Ui.text(context, verdict.headline, 26, Ui.INK, true), Ui.fullWidth(context, 16));
        card.addView(Ui.text(context, verdict.reason, 20, Ui.INK, false), Ui.fullWidth(context, 8));

        boolean hasMoreEvidence = verdict.flags.stream().anyMatch(flag -> !verdict.reason.contains(flag.evidence));
        if (hasMoreEvidence) {
            card.addView(Ui.text(context, "Other warning signs", 19, Ui.INK, true), Ui.fullWidth(context, 16));
            for (Verdict.Flag flag : verdict.flags) {
                if (verdict.reason.contains(flag.evidence)) continue;
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 12));
                row.setPadding(pad, pad * 3 / 4, pad, pad * 3 / 4);
                row.addView(Ui.text(context, "•  " + flag.label(), 18, strong, true));
                row.addView(Ui.text(context, flag.type.startsWith("off_platform") ? "“" + flag.evidence + "”" : flag.evidence, 18, Ui.MUTED, false), Ui.fullWidth(context, 4));
                card.addView(row, Ui.fullWidth(context, 8));
            }
        }

        LinearLayout next = new LinearLayout(context);
        next.setOrientation(LinearLayout.VERTICAL);
        next.setBackground(Ui.rounded(context, Ui.pale(verdict.level), 14));
        next.setPadding(pad, pad, pad, pad);
        next.addView(Ui.text(context, "What to do", 19, strong, true));
        next.addView(Ui.text(context, verdict.nextStep, 20, Ui.INK, false), Ui.fullWidth(context, 4));
        card.addView(next, Ui.fullWidth(context, 16));

        if (verdict.item != null && verdict.level == Verdict.Level.RED) {
            card.addView(itemConfirmation(context, verdict.item, pad, actions::onClose), Ui.fullWidth(context, 12));
        }
        if (verdict.level != Verdict.Level.RED && verdict.priceQuery != null) {
            card.addView(priceComparison(context, verdict.priceQuery, actions::onClose, worker, pad),
                    Ui.fullWidth(context, 12));
        } else if (verdict.level != Verdict.Level.RED && verdict.item != null && !verdict.item.accessory) {
            card.addView(Ui.text(context, "To check online prices, show the brand and exact model of the new item.",
                    17, Ui.MUTED, false), Ui.fullWidth(context, 12));
        }
        card.addView(Ui.text(context, verdict.trustScore.explanation, 18, Ui.MUTED, false), Ui.fullWidth(context, 10));
        if (!verdict.scoreBreakdown.isEmpty()) {
            card.addView(scoreBreakdown(context, verdict, pad), Ui.fullWidth(context, 12));
        }

        if (verdict.suggestsFamilyCheck()) {
            String who = familyName == null || familyName.trim().isEmpty() ? "family" : familyName.trim();
            Button family = Ui.button(context, "Ask " + who + " to check", true);
            family.setOnClickListener(view -> actions.onAskFamily());
            card.addView(family, Ui.fullWidth(context, 18));
        }
        Button again = Ui.button(context, "Read it to me again", false);
        again.setOnClickListener(view -> actions.onReadAgain());
        card.addView(again, Ui.fullWidth(context, 10));
        Button close = Ui.button(context, verdict.level == Verdict.Level.RED ? "Close and go back" : "Close", false);
        close.setOnClickListener(view -> actions.onClose());
        card.addView(close, Ui.fullWidth(context, 10));

        StringBuilder footer = new StringBuilder(
                "Scout checks what is visible on the screen. Verify unexpected requests independently.");
        footer.append("\n").append(sourceLabel(verdict));
        card.addView(Ui.text(context, footer.toString(), 15, Ui.MUTED, false), Ui.fullWidth(context, 16));
        return scroll(context, card);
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
        section.addView(Ui.text(context, "Singapore price comparison", 19, Ui.INK, true));
        String listingPrice = query.listingCents() > 0 ? PriceComparison.sgd(query.listingCents()) : "NIL";
        section.addView(Ui.text(context, query.product() + " · Your price " + listingPrice,
                18, Ui.INK, false), Ui.fullWidth(context, 4));
        boolean canCompare = ShoppingSearch.available() || OfficialPrices.hasDirectPage(query);
        TextView summary = Ui.text(context, canCompare
                ? "Scout checks the brand's Singapore price first."
                : "Open Google Shopping to compare offers for this model.", 17, Ui.MUTED, false);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        section.addView(summary, Ui.fullWidth(context, 6));

        Button openShopping = Ui.button(context, "Open Google Shopping", false);
        openShopping.setOnClickListener(view -> openShoppingLink(context, query.googleShoppingUrl(), onClose));
        if (canCompare) {
            Button check = Ui.button(context, "Compare online prices", false);
            section.addView(check, Ui.fullWidth(context, 10));
            LinearLayout offers = new LinearLayout(context);
            offers.setOrientation(LinearLayout.VERTICAL);
            section.addView(offers, Ui.fullWidth(context, 0));
            Handler main = new Handler(Looper.getMainLooper());
            check.setOnClickListener(view -> {
                check.setEnabled(false);
                offers.removeAllViews();
                summary.setText("Checking the brand price, then retailer offers if needed…");
                worker.execute(() -> {
                    PriceComparison comparison = ShoppingSearch.compare(query);
                    main.post(() -> {
                        if (!section.isAttachedToWindow()) return;
                        check.setEnabled(true);
                        check.setText("Compare again");
                        showOnlinePrices(context, comparison, summary, offers, onClose);
                    });
                });
            });
        }
        section.addView(openShopping, Ui.fullWidth(context, 10));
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
            Button source = Ui.button(context, "View official product page", false);
            boolean separateRangeSources = officialPrice.referenceOnly()
                    && officialPrice.highestCents() != official.cents()
                    && !officialPrice.upper().sourceUrl().equals(official.sourceUrl());
            if (separateRangeSources) source.setText("View lower-priced official option");
            source.setOnClickListener(view -> openShoppingLink(context, official.sourceUrl(), onClose));
            offers.addView(source, Ui.fullWidth(context, 8));
            if (separateRangeSources) {
                Button upper = Ui.button(context, "View higher-priced official option", false);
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
            Button link = Ui.button(context, offer.seller() + " · " + PriceComparison.sgd(offer.cents()), false);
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
        Button toggle = Ui.button(context, "Show score breakdown", false);
        section.addView(toggle, Ui.fullWidth(context, 0));

        LinearLayout details = new LinearLayout(context);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 14));
        details.setPadding(pad, 0, pad, pad);
        details.addView(Ui.text(context, "NIL means Scout could not assess that detail.", 17, Ui.MUTED, false),
                Ui.fullWidth(context, 12));
        for (ListingEvidence.ScoreRow row : verdict.scoreBreakdown) {
            details.addView(Ui.text(context, row.label() + " · " + row.effect(), 18, Ui.INK, true),
                    Ui.fullWidth(context, 12));
            if (!row.evidence().isEmpty()) {
                details.addView(Ui.text(context, row.evidence(), 17, Ui.MUTED, false), Ui.fullWidth(context, 4));
            }
        }
        details.setVisibility(View.GONE);
        section.addView(details, Ui.fullWidth(context, 8));
        toggle.setOnClickListener(view -> {
            boolean expanded = details.getVisibility() == View.VISIBLE;
            details.setVisibility(expanded ? View.GONE : View.VISIBLE);
            toggle.setText(expanded ? "Show score breakdown" : "Hide score breakdown");
        });
        return section;
    }

    private static View itemConfirmation(Context context, ListingItem item, int pad, Runnable onClose) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackground(Ui.outlined(context, Ui.SURFACE, Ui.LINE, 14));
        section.setPadding(pad, pad, pad, pad);
        section.addView(Ui.text(context, "What Scout sees", 18, Ui.PURPLE, true));
        section.addView(Ui.text(context, item.title(), 24, Ui.INK, true), Ui.fullWidth(context, 4));
        if (!item.option.isEmpty()) {
            section.addView(Ui.text(context, "Selected option: " + item.option, 19, Ui.INK, false),
                    Ui.fullWidth(context, 4));
        }
        if (!item.evidence.isEmpty() && !item.evidence.equalsIgnoreCase(item.name)) {
            section.addView(Ui.text(context, "Listing says “" + item.evidence + "”", 17, Ui.MUTED, false),
                    Ui.fullWidth(context, 4));
        }
        section.addView(Ui.text(context, item.guidance(), 18, Ui.INK, false), Ui.fullWidth(context, 6));
        if (!item.canConfirm()) return section;

        Button yes = Ui.button(context, "Yes, that's what I wanted", false);
        Button other = Ui.button(context, "I wanted something else", false);
        yes.setOnClickListener(view -> onClose.run());
        other.setOnClickListener(view -> {
            onClose.run();
            Toast.makeText(context, "Find the item you wanted and check it before paying.", Toast.LENGTH_LONG).show();
        });
        section.addView(yes, Ui.fullWidth(context, 10));
        section.addView(other, Ui.fullWidth(context, 8));
        return section;
    }

    static String sourceLabel(Verdict verdict) {
        String seconds = String.format(Locale.ROOT, "%.1f s", verdict.latencyMs / 1000.0);
        switch (verdict.source) {
            case AI: return "AI check · " + seconds;
            case BASIC: return "Basic check on this phone · " + seconds;
            default: return "Not checked";
        }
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
