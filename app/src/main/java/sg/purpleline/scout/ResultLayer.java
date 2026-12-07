package sg.purpleline.scout;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * A full-screen dimmed layer with the verdict card at the bottom. It pauses whatever the shopper
 * was doing, so they read the warning before carrying on. Back closes it.
 */
final class ResultLayer extends FrameLayout {
    private Runnable onBack;

    ResultLayer(Context context) {
        super(context);
        setBackgroundColor(Color.parseColor("#E6140C26"));
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    void show(View content, Runnable onBack) {
        this.onBack = onBack;
        removeAllViews();
        int margin = Ui.dp(getContext(), 10);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        params.setMargins(margin, Ui.dp(getContext(), 40), margin, margin);
        addView(content, params);
        requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && onBack != null) {
            if (event.getAction() == KeyEvent.ACTION_UP) onBack.run();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
