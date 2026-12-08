package sg.purpleline.scout;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShopeeScrollServiceTest {
    @Test
    public void recognizesVoucherListingWithAnIconOnlyCartControl() {
        assertTrue(ShopeeScrollService.isBuyControl(null, "Buy with Voucher"));
        assertTrue(ShopeeScrollService.isCartControl("buttonProductAddCart", null));
    }

    @Test
    public void recognizesPurchaseControlsByLabelOrQualifiedId() {
        assertTrue(ShopeeScrollService.isBuyControl(null, " Buy Now "));
        assertTrue(ShopeeScrollService.isBuyControl("com.shopee.sg:id/buttonProductBuyNow", null));
        assertTrue(ShopeeScrollService.isCartControl(null, "Add to Cart"));
        assertTrue(ShopeeScrollService.isCartControl("com.shopee.sg:id/buttonProductAddCart", null));
    }

    @Test
    public void genericPageTextIsNotAPurchaseControl() {
        assertFalse(ShopeeScrollService.isBuyControl(null, "Collect Voucher"));
        assertFalse(ShopeeScrollService.isCartControl(null, "Cart"));
        assertFalse(ShopeeScrollService.isBuyControl("buttonProductChatNow", "Chat"));
        assertFalse(ShopeeScrollService.isCartControl("other.app:id/buttonProductAddCart", null));
    }
}
