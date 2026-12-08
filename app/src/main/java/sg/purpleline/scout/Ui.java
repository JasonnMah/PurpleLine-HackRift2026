package sg.purpleline.scout;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared colours and large, high-contrast widgets for older users. */
final class Ui {
    static final int INK = Color.parseColor("#1D1530");
    static final int MUTED = Color.parseColor("#4F4763");
    static final int PAPER = Color.parseColor("#F7F5FD");
    static final int SURFACE = Color.WHITE;
    static final int LINE = Color.parseColor("#DDD4EE");
    static final int PURPLE = Color.parseColor("#5630CC");
    static final int PURPLE_PALE = Color.parseColor("#EDE5FF");
    static final int GREEN = Color.parseColor("#176449");
    static final int GREEN_PALE = Color.parseColor("#E1F4EB");
    static final int AMBER = Color.parseColor("#7A4E00");
    static final int AMBER_PALE = Color.parseColor("#FFF1D6");
    static final int RED = Color.parseColor("#A11D33");
    static final int RED_PALE = Color.parseColor("#FFEBEE");

    private Ui() {
    }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    static GradientDrawable rounded(Context context, int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }

    static GradientDrawable outlined(Context context, int fill, int stroke, float radiusDp) {
        GradientDrawable shape = rounded(context, fill, radiusDp);
        shape.setStroke(dp(context, 1.5f), stroke);
        return shape;
    }

    static TextView text(Context context, String value, float sp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.18f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    static Button button(Context context, String label, boolean primary) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? Color.WHITE : PURPLE);
        button.setMinHeight(dp(context, 64));
        button.setGravity(Gravity.CENTER);
        button.setStateListAnimator(null);
        int pad = dp(context, 14);
        button.setPadding(pad, pad / 2, pad, pad / 2);
        GradientDrawable shape = primary ? rounded(context, PURPLE, 16) : outlined(context, SURFACE, Color.parseColor("#BDA9EE"), 16);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33000000")), shape, null));
        return button;
    }

    static LinearLayout.LayoutParams fullWidth(Context context, float topMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, topMarginDp);
        return params;
    }

    static int strong(Verdict.Level level) {
        switch (level) {
            case GREEN: return GREEN;
            case RED: return RED;
            default: return AMBER;
        }
    }

    static int pale(Verdict.Level level) {
        switch (level) {
            case GREEN: return GREEN_PALE;
            case RED: return RED_PALE;
            default: return AMBER_PALE;
        }
    }

    static String symbol(Verdict.Level level) {
        switch (level) {
            case GREEN: return "●";
            case RED: return "✕";
            default: return "!";
        }
    }
}
