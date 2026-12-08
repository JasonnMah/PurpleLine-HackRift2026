package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocalCheckTest {
    private static Verdict check(String text) {
        return LocalCheck.check(text);
    }

    @Test
    public void paynowToTheSellerIsRed() {
        Verdict verdict = check("Monitor 24-inch\nS$149\nPayNow the seller directly to get this price.");
        assertEquals(Verdict.Level.RED, verdict.level);
        assertEquals("PayNow the seller directly to get this price", verdict.flags.get(0).evidence);
        assertEquals("off_platform", verdict.flags.get(0).type);
    }

    @Test
    public void bankTransferAndDepositRequestsAreRed() {
        assertEquals(Verdict.Level.RED, check("Please transfer the payment to our bank account.").level);
        assertEquals(Verdict.Level.RED, check("Pay deposit first then I send").level);
        assertEquals(Verdict.Level.RED, check("Direct transfer requested").level);
    }

    @Test
    public void invitationsToChatOutsideTheAppAreRed() {
        assertEquals(Verdict.Level.RED, check("For faster deal PM me on WhatsApp 9123 4567").level);
        assertEquals(Verdict.Level.RED, check("Or add my Telegram @fastdeal_sg, faster reply.").level);
        assertEquals(Verdict.Level.RED, check("Order here: wa.me/6591234567").level);
        assertEquals(Verdict.Level.RED, check("Call me +65 8123 4567 for best price").level);
    }

    @Test
    public void theBuiltInScamExamplesAreRed() {
        Verdict listing = check("100% original. For faster deal PM me on WhatsApp 9123 4567. "
                + "PayNow to me directly and get extra S$50 off.");
        assertEquals(Verdict.Level.RED, listing.level);
        assertEquals(2, listing.flags.size());
        assertEquals("For faster deal PM me on WhatsApp 9123 4567", listing.flags.get(0).evidence);
        assertEquals("PayNow to me directly and get extra S$50 off", listing.flags.get(1).evidence);
        assertEquals(Verdict.Level.RED, check("App fee very high. You PayNow me direct to 8123 4567 first, "
                + "I send by courier tomorrow.").level);
    }

    @Test
    public void warningsAndNormalCheckoutPaymentsAreNotFlagged() {
        Verdict warning = check("Monitor\nS$189.\nDo not pay the seller directly.");
        assertTrue(warning.flags.isEmpty());
        Verdict checkout = check("Pay at checkout by card, PayNow or e-wallet. 2-year local warranty.");
        assertTrue(checkout.flags.isEmpty());
        assertTrue(check("Order ID 2401 9123 4567 shipped").flags.isEmpty());
    }

    @Test
    public void theBasicCheckIsNeverGreen() {
        Verdict verdict = check("Philips Air Fryer\nS$119\n4.9 from 12.4k ratings");
        assertEquals(Verdict.Level.YELLOW, verdict.level);
        assertEquals(Verdict.Source.BASIC, verdict.source);
        Verdict empty = check("  ");
        assertEquals(Verdict.Level.YELLOW, empty.level);
        assertFalse(empty.suggestsFamilyCheck() && empty.level == Verdict.Level.GREEN);
    }

    @Test
    public void prizeAndGiveawayLinksHaveMessageAdviceOffline() {
        Verdict prize = check("Claim your prize now! https://example.test/claim");
        assertEquals(Verdict.Level.RED, prize.level);
        assertEquals("phishing_request", prize.flags.get(0).type);
        assertTrue(prize.reason.contains("[link hidden]"));
        assertFalse(prize.nextStep.contains("seller"));

        Verdict giveaway = check("Join our giveaway: https://chat.whatsapp.com/example");
        assertEquals(Verdict.Level.YELLOW, giveaway.level);
        assertEquals("giveaway_link", giveaway.flags.get(0).type);
        assertTrue(check("You won the match. Watch https://sports.example/highlights").flags.isEmpty());
    }
}
