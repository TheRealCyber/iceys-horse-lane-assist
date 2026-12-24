package icey.laneassist.path;

/**
 * Pure rules for when manual riding after an intersection hold counts as
 * "back on a road". Kept out of the controller so the edge cases can be tested.
 */
public final class ManualPathPolicy {

    private ManualPathPolicy() {}

    /**
     * Dot product of the horse's current heading with the direction to a point.
     * Positive means the point is ahead of the horse.
     */
    public static double forwardDot(float horseYawDeg, double horseX, double horseZ,
                                    double pointX, double pointZ) {
        double dx = pointX - horseX;
        double dz = pointZ - horseZ;
        double length = Math.hypot(dx, dz);
        if (length < 1.0E-6D) {
            return 0.0D;
        }
        double radians = Math.toRadians(horseYawDeg);
        return (-Math.sin(radians) * dx + Math.cos(radians) * dz) / length;
    }

    /**
     * Whether a traced forward chain counts as a chosen road while waiting in
     * manual mode.
     *
     * <p>The horse must be clear of the junction and no longer heading toward
     * it: auto-steer follows the forward chain, so resuming while the chain
     * still points at the unresolved junction would just drive back into it.
     * Backing away while still facing the junction therefore does not count
     * until the rider turns onto the road away from it.</p>
     *
     * @param chainCells  cells in the forward trace, including the block under the horse
     * @param minBlocks   lane blocks required ahead of the horse
     * @param distance    horizontal distance from the horse to the held junction
     * @param forwardDot  {@link #forwardDot} toward the held junction
     * @param clearBlocks distance the horse must be from the junction
     */
    public static boolean usable(int chainCells, int minBlocks, double distance, double forwardDot,
                                 double clearBlocks) {
        if (chainCells < minBlocks + 1) {
            return false;
        }
        if (distance < clearBlocks) {
            return false;
        }
        return forwardDot <= 0.2D;
    }
}
