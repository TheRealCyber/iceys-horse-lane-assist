package icey.laneassist;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GaitPolicyTest {

    private static final int TOP = 4;

    @Test
    void topGearIsBlockedOnlyWhenArmedAndDangerousModeIsOff() {
        assertTrue(GaitPolicy.mustDropFromTopGear(true, false, TOP, TOP));
        assertTrue(GaitPolicy.mustDropFromTopGear(true, false, TOP + 1, TOP));
        assertFalse(GaitPolicy.mustDropFromTopGear(true, false, TOP - 1, TOP));
        assertFalse(GaitPolicy.mustDropFromTopGear(true, true, TOP, TOP));
        assertFalse(GaitPolicy.mustDropFromTopGear(false, false, TOP, TOP));
    }

    @Test
    void dangerousModeOffCapsGearOneStepBelowTop() {
        assertEquals(3, GaitPolicy.maxAllowedGear(false, TOP));
        assertEquals(TOP, GaitPolicy.maxAllowedGear(true, TOP));
        assertEquals(0, GaitPolicy.maxAllowedGear(false, 0));
        assertEquals(0, GaitPolicy.maxAllowedGear(true, 0));
    }

    @Test
    void manualSpeedCapUsesTheSelectedGaitGear() {
        assertEquals(3, GaitPolicy.manualSpeedCapGear(true, 3, TOP));
        assertEquals(TOP, GaitPolicy.manualSpeedCapGear(true, TOP, TOP));
        assertEquals(0, GaitPolicy.manualSpeedCapGear(false, 3, TOP));
        assertEquals(0, GaitPolicy.manualSpeedCapGear(true, 0, TOP));
        assertEquals(0, GaitPolicy.manualSpeedCapGear(true, -1, TOP));
        assertEquals(0, GaitPolicy.manualSpeedCapGear(true, TOP + 1, TOP));
    }

    @Test
    void gaitNamesMatchBetterHorsesTranslationKeys() {
        assertEquals("walk", GaitPolicy.gaitName(1));
        assertEquals("trot", GaitPolicy.gaitName(2));
        assertEquals("canter", GaitPolicy.gaitName(3));
        assertEquals("gallop", GaitPolicy.gaitName(4));
        assertEquals("halt", GaitPolicy.gaitName(0));
        assertEquals("halt", GaitPolicy.gaitName(-3));
    }
}
