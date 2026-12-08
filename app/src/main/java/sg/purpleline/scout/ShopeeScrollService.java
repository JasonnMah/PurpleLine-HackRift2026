package sg.purpleline.scout;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;

import java.util.ArrayList;
import java.util.List;

/** Scrolls a visible Shopee Singapore listing only when the Check pill asks. */
public final class ShopeeScrollService extends AccessibilityService {
    static final String SHOPEE = "com.shopee.sg";
    static final int NO_WINDOW = -1;
    private static final int MAX_NODES = 400;

    private static ShopeeScrollService connected;
    private int lastScrolledWindow = NO_WINDOW;
    private long lastScrollAt;

    static ShopeeScrollService active() {
        return connected;
    }

    @Override
    protected void onServiceConnected() {
        connected = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence pkg = event.getPackageName();
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED && pkg != null && SHOPEE.contentEquals(pkg)) {
            lastScrolledWindow = event.getWindowId();
            lastScrollAt = event.getEventTime();
        }
    }

    @Override
    public void onInterrupt() {
        lastScrollAt = 0;
    }

    @Override
    public void onDestroy() {
        if (connected == this) connected = null;
        super.onDestroy();
    }

    boolean sawScroll(int windowId, long since) {
        return connected == this && lastScrolledWindow == windowId && lastScrollAt >= since;
    }

    int listingWindow() {
        return inspectListing(NO_WINDOW, false);
    }

    @SuppressWarnings("deprecation")
    boolean isCurrentWindow(int windowId) {
        if (connected != this) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            return isShopeeWindow(root, windowId);
        } finally {
            root.recycle();
        }
    }

    boolean scrollDown(int windowId) {
        lastScrollAt = 0;
        return inspectListing(windowId, true) == windowId;
    }

    @SuppressWarnings("deprecation") // Recycling still releases pooled nodes on older Android versions.
    private int inspectListing(int expectedWindowId, boolean scroll) {
        if (connected != this) return NO_WINDOW;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return NO_WINDOW;
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        nodes.add(root);
        try {
            int windowId = root.getWindowId();
            if (!isShopeeWindow(root, expectedWindowId)) return NO_WINDOW;

            Rect rootBounds = new Rect();
            Rect bounds = new Rect();
            root.getBoundsInScreen(rootBounds);
            boolean buyNow = false;
            boolean addToCart = false;
            AccessibilityNodeInfo target = null;
            AccessibilityAction action = null;
            long targetArea = 0;
            for (int i = 0; i < nodes.size(); i++) {
                AccessibilityNodeInfo node = nodes.get(i);
                if (node.isVisibleToUser()) {
                    String viewId = node.getViewIdResourceName();
                    CharSequence text = node.getText();
                    CharSequence description = node.getContentDescription();
                    buyNow |= isBuyControl(viewId, text) || isBuyControl(null, description);
                    addToCart |= isCartControl(viewId, text) || isCartControl(null, description);
                    if (scroll && node.isScrollable()) {
                        node.getBoundsInScreen(bounds);
                        AccessibilityAction down = scrollAction(node);
                        long area = (long) bounds.width() * bounds.height();
                        if (down != null && area > targetArea && bounds.width() >= rootBounds.width() * 2 / 3
                                && bounds.height() >= rootBounds.height() / 2) {
                            target = node;
                            action = down;
                            targetArea = area;
                        }
                    }
                    for (int childIndex = 0; childIndex < node.getChildCount() && nodes.size() < MAX_NODES; childIndex++) {
                        AccessibilityNodeInfo child = node.getChild(childIndex);
                        if (child != null) nodes.add(child);
                    }
                }
            }
            if (!buyNow || !addToCart) return NO_WINDOW;
            if (scroll && (target == null || !target.performAction(action.getId()))) return NO_WINDOW;
            return windowId;
        } finally {
            for (AccessibilityNodeInfo node : nodes) node.recycle();
        }
    }

    private static boolean isShopeeWindow(AccessibilityNodeInfo root, int expectedWindowId) {
        CharSequence pkg = root.getPackageName();
        return pkg != null && SHOPEE.contentEquals(pkg)
                && (expectedWindowId == NO_WINDOW || root.getWindowId() == expectedWindowId);
    }

    static boolean isBuyControl(String viewId, CharSequence text) {
        return matchesViewId(viewId, "buttonProductBuyNow")
                || equalsLabel(text, "Buy Now") || equalsLabel(text, "Buy with Voucher");
    }

    static boolean isCartControl(String viewId, CharSequence text) {
        return matchesViewId(viewId, "buttonProductAddCart") || equalsLabel(text, "Add to Cart");
    }

    private static boolean matchesViewId(String viewId, String name) {
        return viewId != null && (viewId.equals(name) || viewId.equals(SHOPEE + ":id/" + name));
    }

    private static boolean equalsLabel(CharSequence text, String label) {
        return text != null && label.equalsIgnoreCase(text.toString().trim());
    }

    private static AccessibilityAction scrollAction(AccessibilityNodeInfo node) {
        List<AccessibilityAction> actions = node.getActionList();
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN)) return AccessibilityAction.ACTION_SCROLL_DOWN;
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_LEFT) || actions.contains(AccessibilityAction.ACTION_SCROLL_RIGHT)) {
            return null;
        }
        return actions.contains(AccessibilityAction.ACTION_SCROLL_FORWARD) ? AccessibilityAction.ACTION_SCROLL_FORWARD : null;
    }
}
