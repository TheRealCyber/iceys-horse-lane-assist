package icey.laneassist.path;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure path tracing for lane assist. No Minecraft types, so it can be unit
 * tested on a synthetic grid.
 *
 * <p>The chain follows the connected lane ahead of the horse, preferring to
 * keep going straight at junctions and turning when the lane turns. Short
 * sections of ramp blocks (slabs, stairs) and missing blocks can be crossed
 * (inclines, bridges, gates, road material changes).</p>
 *
 * <p>At a junction each branch is probed for how far it continues. Branches
 * that fall well short of the best one are dropped (slab/plank-marked
 * offshoots, dead ends, bumps that are not ramps), and among the remaining
 * roads the straightest one wins. If two equally good roads are equally
 * straight the junction is flagged as ambiguous so the rider can be asked.</p>
 */
public final class LanePath {

    public record GridPos(int x, int y, int z) {
        public GridPos offset(int dx, int dy, int dz) {
            return new GridPos(x + dx, y + dy, z + dz);
        }

        public double centerX() {
            return x + 0.5D;
        }

        public double centerZ() {
            return z + 0.5D;
        }
    }

    /** A continuous point in world space (block centres, not block indices). */
    public record Point(double x, double z) {}

    public interface PathView {
        boolean isPath(GridPos pos);

        /** Slab/stair style blocks usable as a ramp between path blocks. */
        default boolean isRamp(GridPos pos) {
            return false;
        }

        /** Top of the block's collision shape, in world Y. */
        default double surfaceTop(GridPos pos) {
            return pos.y() + 1.0D;
        }
    }

    /** Limits for one trace. */
    public record TraceOptions(int maxSteps, int gapBridgeBlocks, int rampBudget,
                               double maxStepUp, double maxStepDown,
                               int continuityProbe, double continuityTolerance,
                               double ambiguityMargin) {}

    /** One way out of a junction. */
    public record Branch(GridPos pos, float yaw, int continuity) {}

    /** The first junction that needed a decision, if any. */
    public record Junction(int chainIndex, GridPos at, List<Branch> branches, boolean ambiguous) {}

    public record TraceResult(List<GridPos> chain, Junction junction) {}

    private static final int[][] DIRS = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}
    };

    private LanePath() {}

    /**
     * Walk forward from {@code start} along the lane, following the corridor.
     * The chain always starts with {@code start}.
     */
    public static TraceResult trace(PathView view, GridPos start, float yawDeg, TraceOptions options) {
        List<GridPos> chain = new ArrayList<>();
        chain.add(start);
        Set<GridPos> visited = new HashSet<>();
        visited.add(start);

        double dirX = -Math.sin(Math.toRadians(yawDeg));
        double dirZ = Math.cos(Math.toRadians(yawDeg));

        Junction junction = null;
        GridPos current = start;
        int rampRun = 0;
        for (int step = 0; step < options.maxSteps(); step++) {
            double currentTop = view.surfaceTop(current);
            List<Branch> branches = branches(view, current, currentTop, visited, dirX, dirZ, rampRun, options);
            GridPos next;
            if (branches.isEmpty()) {
                next = jumpGap(view, current, currentTop, visited, dirX, dirZ, options);
                if (next == null) {
                    break;
                }
            } else {
                if (branches.size() >= 2) {
                    Branch best = null;
                    double bestStraight = -2.0D;
                    double secondStraight = -2.0D;
                    int maxContinuity = 0;
                    for (Branch branch : branches) {
                        maxContinuity = Math.max(maxContinuity, branch.continuity());
                    }
                    for (Branch branch : branches) {
                        if (branch.continuity() < maxContinuity - options.continuityTolerance()) {
                            continue;
                        }
                        double straight = straightnessOf(branch.yaw(), dirX, dirZ);
                        if (straight > bestStraight) {
                            secondStraight = bestStraight;
                            bestStraight = straight;
                            best = branch;
                        } else if (straight > secondStraight) {
                            secondStraight = straight;
                        }
                    }

                    long viable = branches.stream().filter(branch -> branch.continuity() >= 1).count();
                    if (viable >= 2 && best != null) {
                        boolean ambiguous = bestStraight - secondStraight < options.ambiguityMargin();
                        // Keep looking until an actually ambiguous junction is found.
                        if (junction == null || (!junction.ambiguous() && ambiguous)) {
                            junction = new Junction(chain.size() - 1, current, branches, ambiguous);
                        }
                    }
                    next = best != null ? best.pos() : branches.getFirst().pos();
                } else {
                    next = branches.getFirst().pos();
                }
            }

            double stepX = next.x() - current.x();
            double stepZ = next.z() - current.z();
            double length = Math.hypot(stepX, stepZ);
            if (length > 1.0E-6D) {
                dirX = stepX / length;
                dirZ = stepZ / length;
            }

            rampRun = view.isPath(next) ? 0 : rampRun + 1;
            chain.add(next);
            visited.add(next);
            current = next;
        }
        return new TraceResult(chain, junction);
    }

    private static List<Branch> branches(PathView view, GridPos current, double currentTop,
                                         Set<GridPos> visited, double dirX, double dirZ,
                                         int rampRun, TraceOptions options) {
        List<Branch> result = new ArrayList<>();
        for (int[] dir : DIRS) {
            GridPos best = null;
            double bestStraight = Double.NEGATIVE_INFINITY;
            for (int dy : new int[]{0, 1, -1}) {
                GridPos candidate = current.offset(dir[0], dy, dir[1]);
                if (visited.contains(candidate)) {
                    continue;
                }
                boolean path = view.isPath(candidate);
                boolean ramp = view.isRamp(candidate);
                if (!path && !ramp) {
                    continue;
                }
                if (!path && rampRun >= options.rampBudget()) {
                    continue;
                }
                double delta = view.surfaceTop(candidate) - currentTop;
                if (delta > options.maxStepUp() || delta < -options.maxStepDown()) {
                    continue;
                }
                double length = Math.hypot(dir[0], dir[1]);
                double straightness = (dir[0] * dirX + dir[1] * dirZ) / length;
                if (straightness < -0.5D) {
                    continue;
                }
                if (straightness > bestStraight) {
                    bestStraight = straightness;
                    best = candidate;
                }
            }
            if (best != null) {
                double branchX = -Math.sin(Math.toRadians(yawOf(dir[0], dir[1])));
                double branchZ = Math.cos(Math.toRadians(yawOf(dir[0], dir[1])));
                int continuity = continuityRun(view, best, branchX, branchZ, options);
                result.add(new Branch(best, yawOf(dir[0], dir[1]), continuity));
            }
        }
        return result;
    }

    /**
     * How far a branch continues before hitting anything that is not a plain
     * path block (slabs, planks, air...) or bending away by more than 45
     * degrees per step. Slabs/stairs count as part of the run only while they
     * lead to a path at a different height (a real ramp) - a bump that returns
     * to the same level is treated as an interruption (an offshoot marker).
     *
     * <p>The 45 degree limit keeps a probe from turning at the junction and
     * "borrowing" continuity from a neighbouring branch.</p>
     */
    private static int continuityRun(PathView view, GridPos from, double dirX, double dirZ,
                                     TraceOptions options) {
        int run = 0;
        GridPos current = from;
        Set<GridPos> seen = new HashSet<>();
        seen.add(current);
        double cx = dirX;
        double cz = dirZ;

        int rampSteps = 0;
        int rampSign = 0;
        double lastPathTop = view.surfaceTop(from);
        if (!view.isPath(from)) {
            rampSteps = 1;
        }

        for (int i = 0; i < options.continuityProbe(); i++) {
            double bestScore = Double.NEGATIVE_INFINITY;
            GridPos next = null;
            for (int[] dir : DIRS) {
                for (int dy : new int[]{0, 1, -1}) {
                    GridPos candidate = current.offset(dir[0], dy, dir[1]);
                    if (seen.contains(candidate)) {
                        continue;
                    }
                    boolean path = view.isPath(candidate);
                    boolean ramp = view.isRamp(candidate);
                    if (!path && !ramp) {
                        continue;
                    }
                    if (!path && rampSteps >= options.rampBudget()) {
                        continue;
                    }
                    double delta = view.surfaceTop(candidate) - view.surfaceTop(current);
                    if (delta > options.maxStepUp() || delta < -options.maxStepDown()) {
                        continue;
                    }
                    double length = Math.hypot(dir[0], dir[1]);
                    double score = (dir[0] * cx + dir[1] * cz) / length;
                    if (score > bestScore) {
                        bestScore = score;
                        next = candidate;
                    }
                }
            }
            if (next == null || bestScore < 0.5D) {
                break;
            }

            double top = view.surfaceTop(next);
            if (view.isPath(next)) {
                if (rampSteps > 0) {
                    int sign = (int) Math.signum(top - lastPathTop);
                    if (rampSign != 0 && sign * rampSign <= 0) {
                        break; // bump or marker, not a ramp
                    }
                    rampSteps = 0;
                    rampSign = 0;
                }
                lastPathTop = top;
            } else {
                if (rampSteps == 0) {
                    rampSign = (int) Math.signum(top - lastPathTop);
                }
                rampSteps++;
            }
            run++;
            seen.add(next);

            double stepX = next.x() - current.x();
            double stepZ = next.z() - current.z();
            double length = Math.hypot(stepX, stepZ);
            if (length > 1.0E-6D) {
                cx = stepX / length;
                cz = stepZ / length;
            }
            current = next;
        }
        return run;
    }

    private static double straightnessOf(float yaw, double dirX, double dirZ) {
        double x = -Math.sin(Math.toRadians(yaw));
        double z = Math.cos(Math.toRadians(yaw));
        return x * dirX + z * dirZ;
    }

    private static GridPos jumpGap(PathView view, GridPos current, double currentTop,
                                   Set<GridPos> visited, double dirX, double dirZ,
                                   TraceOptions options) {
        if (options.gapBridgeBlocks() <= 0) {
            return null;
        }
        for (int distance = 2; distance <= options.gapBridgeBlocks() + 1; distance++) {
            int dx = (int) Math.round(dirX * distance);
            int dz = (int) Math.round(dirZ * distance);
            if (dx == 0 && dz == 0) {
                continue;
            }
            for (int dy : new int[]{0, 1, -1}) {
                GridPos candidate = current.offset(dx, dy, dz);
                if (visited.contains(candidate) || !view.isPath(candidate)) {
                    continue;
                }
                double delta = view.surfaceTop(candidate) - currentTop;
                if (delta <= options.maxStepUp() && delta >= -options.maxStepDown()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /**
     * Pick the point {@code lookahead} steps along the chain and re-centre it on
     * the lane's cross-section, so the horse aims at the middle of wide roads.
     */
    public static Point corridorCenter(PathView view, List<GridPos> chain, int lookahead) {
        if (chain.isEmpty()) {
            return new Point(0.0D, 0.0D);
        }
        int index = Math.min(Math.max(lookahead, 0), chain.size() - 1);
        GridPos point = chain.get(index);
        GridPos prev = chain.get(Math.max(0, index - 1));

        double dx = point.x() - prev.x();
        double dz = point.z() - prev.z();
        double length = Math.hypot(dx, dz);
        if (length < 1.0E-6D) {
            return new Point(point.centerX(), point.centerZ());
        }

        double perpX = -dz / length;
        double perpZ = dx / length;

        double sum = 0.0D;
        int count = 0;
        for (int offset = -2; offset <= 2; offset++) {
            int bx = (int) Math.floor(point.centerX() + perpX * offset);
            int bz = (int) Math.floor(point.centerZ() + perpZ * offset);
            if (view.isPath(new GridPos(bx, point.y(), bz))) {
                sum += offset;
                count++;
            }
        }

        double centerOffset = count == 0 ? 0.0D : sum / count;
        return new Point(point.centerX() + perpX * centerOffset,
                point.centerZ() + perpZ * centerOffset);
    }

    private static float yawOf(int dx, int dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }
}
