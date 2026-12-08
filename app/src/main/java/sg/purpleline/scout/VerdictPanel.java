package sg.purpleline.scout;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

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

    static View verdict(Context context, Verdict verdict, String familyName, Actions actions) {
        LinearLayout card = card(context);
        int strong = Ui.strong(verdict.level);

        TextView badge = Ui.text(context, Ui.symbol(verdict.level) + "  " + verdict.levelLabel(), 22, Color.WHITE, true);
        badge.setBackground(Ui.rounded(context, strong, 14));
        int pad = Ui.dp(context, 14);
        badge.setPadding(pad, pad, pad, pad);
        badge.setContentDescription(verdict.levelLabel());
        card.addView(badge, Ui.fullWidth(context, 0));

        card.addView(Ui.text(context, verdict.trustScore.label(), 22, Ui.INK, true), Ui.fullWidth(context, 14));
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
        card.addView(Ui.text(context, verdict.trustScore.explanation, 18, Ui.MUTED, false), Ui.fullWidth(context, 10));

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
        if (!verdict.note.isEmpty()) footer.append("\n").append(verdict.note);
        footer.append("\n").append(sourceLabel(verdict));
        card.addView(Ui.text(context, footer.toString(), 15, Ui.MUTED, false), Ui.fullWidth(context, 16));
        return scroll(context, card);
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
