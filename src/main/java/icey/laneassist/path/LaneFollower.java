package icey.laneassist.path;

/**
 * Pure steering maths: where to point, and how fast the horse may turn.
 */
public final class LaneFollower {

    private LaneFollower() {}

    /** Minecraft yaw that points from the horse to the target (0 = +Z, 90 = -X). */
    public static float desiredYaw(double fromX, double fromZ, double targetX, double targetZ) {
        return (float) Math.toDegrees(Math.atan2(-(targetX - fromX), targetZ - fromZ));
    }

    /** Bring an angle difference into [-180, 180). */
    public static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    /** Turn toward {@code target} by at most {@code maxStep} degrees. */
    public static float approachYaw(float current, float target, float maxStep) {
        float delta = wrapDegrees(target - current);
        return current + clamp(delta, -maxStep, maxStep);
    }

    /**
     * Turn budget per tick by gait: slower gaits can pivot tightly, faster ones
     * need a wider arc. Gears match {@code icy.betterhorses.net.BhGears}.
     */
    public static float maxTurnPerTick(int gaitGear) {
        return switch (gaitGear) {
            case 1 -> 10.0F; // walk
            case 2 -> 7.0F;  // trot
            case 3 -> 5.0F;  // canter
            case 4 -> 3.5F;  // gallop
            default -> 8.0F;
        };
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }
}
