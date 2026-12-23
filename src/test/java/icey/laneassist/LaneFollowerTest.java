package icey.laneassist;

import icey.laneassist.path.LaneFollower;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaneFollowerTest {

    private static final double EPSILON = 1.0E-3D;

    @Test
    void yawUsesMinecraftConventions() {
        // Straight ahead is +Z at yaw 0.
        assertEquals(0.0F, LaneFollower.desiredYaw(0, 0, 0, 5), EPSILON);
        // +X is yaw -90.
        assertEquals(-90.0F, LaneFollower.desiredYaw(0, 0, 5, 0), EPSILON);
        // -X is yaw +90.
        assertEquals(90.0F, LaneFollower.desiredYaw(0, 0, -5, 0), EPSILON);
        // -Z is yaw 180 (or -180).
        assertEquals(180.0F, Math.abs(LaneFollower.desiredYaw(0, 0, 0, -5)), EPSILON);
    }

    @Test
    void wrapsAngles() {
        assertEquals(-10.0F, LaneFollower.wrapDegrees(350.0F), EPSILON);
        assertEquals(170.0F, LaneFollower.wrapDegrees(-190.0F), EPSILON);
        assertEquals(0.0F, LaneFollower.wrapDegrees(360.0F), EPSILON);
    }

    @Test
    void approachesYawWithAClamp() {
        assertEquals(5.0F, LaneFollower.approachYaw(0, 90, 5), EPSILON);
        assertEquals(-5.0F, LaneFollower.approachYaw(0, -90, 5), EPSILON);
        assertEquals(3.0F, LaneFollower.approachYaw(0, 3, 5), EPSILON);
        // Shortest way around the wrap: 170 -> -170 is +20, not -340.
        assertEquals(175.0F, LaneFollower.approachYaw(170, -170, 5), EPSILON);
    }

    @Test
    void slowerGaitsTurnTighter() {
        assertTrue(LaneFollower.maxTurnPerTick(1) > LaneFollower.maxTurnPerTick(2));
        assertTrue(LaneFollower.maxTurnPerTick(2) > LaneFollower.maxTurnPerTick(3));
        assertTrue(LaneFollower.maxTurnPerTick(3) > LaneFollower.maxTurnPerTick(4));
    }
}
