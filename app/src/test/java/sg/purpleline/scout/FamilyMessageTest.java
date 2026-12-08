package sg.purpleline.scout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

public class FamilyMessageTest {
    private static Verdict red(String familyMessage) {
        List<Verdict.Flag> flags = Collections.singletonList(new Verdict.Flag("off_platform", "PayNow me direct"));
        return new Verdict(Verdict.Level.RED, TrustScore.OFF_PLATFORM, "The seller wants you to pay outside the app", "Reason text.",
                "Don't pay.", familyMessage, flags, Verdict.Source.AI, "", 1200);
    }

    @Test
    public void messageNamesTheFamilyMemberAndListsWarningSigns() {
        String message = FamilyMessage.build(red("Can you check this iPhone listing for me?"), "Mei Ling", true);
        assertTrue(message.contains("The screenshot is attached."));
        assertTrue(message.startsWith("Hi Mei Ling, can you help me check this before I pay?"));
        assertTrue(message.contains("Stop. This looks like a scam. The seller wants you to pay outside the app."));
        assertTrue(message.contains("Can you check this iPhone listing for me?"));
        assertTrue(message.contains("• Asks you to pay or chat outside the app: PayNow me direct"));
    }

    @Test
    public void fallsBackToTheReasonWithoutAName() {
        String message = FamilyMessage.build(red(""), " ", false);
        assertFalse(message.contains("attached"));
        assertTrue(message.startsWith("Hi, can you help me"));
        assertTrue(message.contains("Reason text."));
    }

    @Test
    public void singaporeNumbersGetTheCountryCode() {
        assertEquals("6591234567", FamilyMessage.whatsAppNumber("9123 4567"));
        assertEquals("6581234567", FamilyMessage.whatsAppNumber("+65 8123-4567"));
        assertEquals("60123456789", FamilyMessage.whatsAppNumber("+60 12-345 6789"));
        assertEquals("", FamilyMessage.whatsAppNumber("6123 4567"));
        assertEquals("", FamilyMessage.whatsAppNumber(""));
    }
}
