package icey.laneassist;

/**
 * Pure gear rules for lane assist. Kept free of Minecraft types so the edge
 * cases can be unit tested.
 */
public final class GaitPolicy {

    private GaitPolicy() {}

    /**
     * Whether the horse is in the top gear (gallop) while it must not be.
     *
     * <p>With Dangerous Mode off, lane assist never allows the top gear: the
     * controller drops the horse one gear (to canter) and tells the rider.</p>
     */
    public static boolean mustDropFromTopGear(boolean armed, boolean dangerousMode,
                                              int gaitGear, int topGear) {
        return armed && !dangerousMode && gaitGear >= topGear;
    }

    /**
     * Highest gear lane assist allows. With Dangerous Mode off the top gear is
     * reserved, so the cap is one below it (canter when gallop is top gear).
     */
    public static int maxAllowedGear(boolean dangerousMode, int topGear) {
        return dangerousMode ? topGear : Math.max(0, topGear - 1);
    }
}
