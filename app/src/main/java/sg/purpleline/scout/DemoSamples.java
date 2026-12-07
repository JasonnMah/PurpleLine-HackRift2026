package sg.purpleline.scout;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

/**
 * Draws practice screens so the demo works without real scam screenshots. The shop name is
 * made up, so the samples don't copy any real marketplace's design.
 */
final class DemoSamples {
    static final String[] TITLES = {
            "Example: very cheap phone",
            "Example: seller chat",
            "Example: official store",
    };

    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2100;
    private static final int MARGIN = 48;
    private static final int TEAL = Color.parseColor("#0F766E");

    private DemoSamples() {
    }

    static Bitmap render(int which) {
        Bitmap bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.parseColor("#F4F4F4"));
        switch (which) {
            case 0: cheapPhone(canvas); break;
            case 1: sellerChat(canvas); break;
            default: officialStore(canvas); break;
        }
        return bitmap;
    }

    private static void cheapPhone(Canvas canvas) {
        int y = appBar(canvas, "ShopLane", "Product details");
        y = photo(canvas, y, "iPhone");
        y = block(canvas, y, Color.WHITE, new Line[] {
                new Line("Apple iPhone 15 Pro Max 256GB Brand New Sealed", 46, Color.BLACK, true),
                new Line("S$299   S$1,899   -84%", 58, Color.parseColor("#D0011B"), true),
                new Line("Only 2 left! Offer ends in 09:58", 38, Color.parseColor("#D0011B"), false),
        });
        y = block(canvas, y + 20, Color.WHITE, new Line[] {
                new Line("Seller: gadgetdeals_sg88", 40, Color.BLACK, true),
                new Line("Joined 3 days ago · 0 ratings · 0 sold", 38, Color.DKGRAY, false),
        });
        block(canvas, y + 20, Color.WHITE, new Line[] {
                new Line("Description", 40, Color.BLACK, true),
                new Line("100% original. For faster deal PM me on WhatsApp 9123 4567. "
                        + "PayNow to me directly and get extra S$50 off.", 38, Color.DKGRAY, false),
        });
        bottomBar(canvas, "Chat now", "Buy now");
    }

    private static void sellerChat(Canvas canvas) {
        int y = appBar(canvas, "ShopLane chat", "gadgetdeals_sg88 · Active now");
        y += 30;
        y = bubble(canvas, y, false, "Hi, the air fryer still available? Can I checkout in the app?");
        y = bubble(canvas, y, true, "Yes still have. Many people asking, last one.");
        y = bubble(canvas, y, true, "App fee very high. You PayNow me direct to 8123 4567 first, I send by courier tomorrow.");
        y = bubble(canvas, y, true, "Or add my Telegram @fastdeal_sg, faster reply.");
        bubble(canvas, y, false, "Ok how much?");
        bottomBar(canvas, "Type a message…", "Send");
    }

    private static void officialStore(Canvas canvas) {
        int y = appBar(canvas, "ShopLane", "Product details");
        y = photo(canvas, y, "Air fryer");
        y = block(canvas, y, Color.WHITE, new Line[] {
                new Line("Philips Essential Air Fryer HD9200, 4.1L", 46, Color.BLACK, true),
                new Line("S$119   S$169   -30%", 58, Color.parseColor("#D0011B"), true),
                new Line("4.9 ★  (12.4k ratings)  ·  35k sold", 38, Color.DKGRAY, false),
        });
        y = block(canvas, y + 20, Color.WHITE, new Line[] {
                new Line("✓ Official Store", 40, TEAL, true),
                new Line("Philips Official Store · Joined 6 years ago · 98% chat response", 38, Color.DKGRAY, false),
        });
        block(canvas, y + 20, Color.WHITE, new Line[] {
                new Line("Shipping and payment", 40, Color.BLACK, true),
                new Line("Ships from Singapore. Free returns within 15 days. "
                        + "Pay at checkout by card, PayNow or e-wallet. 2-year local warranty.", 38, Color.DKGRAY, false),
        });
        bottomBar(canvas, "Add to cart", "Buy now");
    }

    private static final class Line {
        final String text;
        final int size;
        final int color;
        final boolean bold;

        Line(String text, int size, int color, boolean bold) {
            this.text = text;
            this.size = size;
            this.color = color;
            this.bold = bold;
        }
    }

    private static int appBar(Canvas canvas, String title, String subtitle) {
        Paint bar = new Paint();
        bar.setColor(TEAL);
        canvas.drawRect(0, 0, WIDTH, 220, bar);
        draw(canvas, title, 52, Color.WHITE, true, MARGIN, 70, WIDTH - 2 * MARGIN);
        draw(canvas, subtitle, 36, Color.parseColor("#D8F3EF"), false, MARGIN, 145, WIDTH - 2 * MARGIN);
        return 220;
    }

    private static int photo(Canvas canvas, int top, String label) {
        Paint fill = new Paint();
        fill.setColor(Color.parseColor("#DCDCE2"));
        canvas.drawRect(0, top, WIDTH, top + 640, fill);
        draw(canvas, label + " photo", 44, Color.GRAY, false, MARGIN, top + 290, WIDTH - 2 * MARGIN);
        return top + 640;
    }

    private static int block(Canvas canvas, int top, int background, Line[] lines) {
        int height = 36;
        StaticLayout[] layouts = new StaticLayout[lines.length];
        for (int i = 0; i < lines.length; i++) {
            layouts[i] = layout(lines[i].text, lines[i].size, lines[i].color, lines[i].bold, WIDTH - 2 * MARGIN);
            height += layouts[i].getHeight() + 18;
        }
        Paint fill = new Paint();
        fill.setColor(background);
        canvas.drawRect(0, top, WIDTH, top + height, fill);
        int y = top + 30;
        for (StaticLayout layout : layouts) {
            canvas.save();
            canvas.translate(MARGIN, y);
            layout.draw(canvas);
            canvas.restore();
            y += layout.getHeight() + 18;
        }
        return top + height;
    }

    private static int bubble(Canvas canvas, int top, boolean fromSeller, String text) {
        int maxWidth = 720;
        StaticLayout layout = layout(text, 40, Color.BLACK, false, maxWidth - 60);
        int width = (int) Math.ceil(widest(layout)) + 60;
        int left = fromSeller ? MARGIN : WIDTH - MARGIN - width;
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(fromSeller ? Color.WHITE : Color.parseColor("#CDEFE9"));
        canvas.drawRoundRect(new RectF(left, top, left + width, top + layout.getHeight() + 50), 34, 34, fill);
        canvas.save();
        canvas.translate(left + 30, top + 25);
        layout.draw(canvas);
        canvas.restore();
        return top + layout.getHeight() + 50 + 28;
    }

    private static void bottomBar(Canvas canvas, String left, String right) {
        Paint fill = new Paint();
        fill.setColor(Color.WHITE);
        canvas.drawRect(0, HEIGHT - 170, WIDTH, HEIGHT, fill);
        fill.setColor(TEAL);
        canvas.drawRect(WIDTH / 2f, HEIGHT - 170, WIDTH, HEIGHT, fill);
        draw(canvas, left, 42, TEAL, true, MARGIN, HEIGHT - 110, WIDTH / 2 - 2 * MARGIN);
        draw(canvas, right, 42, Color.WHITE, true, WIDTH / 2 + MARGIN, HEIGHT - 110, WIDTH / 2 - 2 * MARGIN);
    }

    private static void draw(Canvas canvas, String text, int size, int color, boolean bold, int x, int y, int width) {
        StaticLayout layout = layout(text, size, color, bold, width);
        canvas.save();
        canvas.translate(x, y);
        layout.draw(canvas);
        canvas.restore();
    }

    private static StaticLayout layout(String text, int size, int color, boolean bold, int width) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0, 1.12f)
                .build();
    }

    private static float widest(StaticLayout layout) {
        float widest = 0;
        for (int i = 0; i < layout.getLineCount(); i++) widest = Math.max(widest, layout.getLineWidth(i));
        return widest;
    }
}
