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
}
