package icey.laneassist.path;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure path tracing for lane assist. No Minecraft types, so it can be unit
 * tested on a synthetic grid.
 *
 * <p>The chain follows the connected path blocks ahead of the horse, preferring
 * to keep going straight at junctions and turning when the path turns. Missing
 * path blocks can be bridged in a straight line (bridges, gates, road material
 * changes) up to {@code gapBridgeBlocks}.</p>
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
    }

    private static final int[][] DIRS = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}
    };

    private LanePath() {}

    /**
     * Walk forward from {@code start} along path blocks, following the corridor.
     * The first element is always {@code start}.
     */
    public static List<GridPos> trace(PathView view, GridPos start, float yawDeg,
                                      int maxSteps, int gapBridgeBlocks) {
        List<GridPos> chain = new ArrayList<>();
        chain.add(start);
        Set<GridPos> visited = new HashSet<>();
        visited.add(start);

        double dirX = -Math.sin(Math.toRadians(yawDeg));
        double dirZ = Math.cos(Math.toRadians(yawDeg));

        GridPos current = start;
        for (int step = 0; step < maxSteps; step++) {
            GridPos next = bestNeighbour(view, current, visited, dirX, dirZ);
            if (next == null) {
                next = jumpGap(view, current, visited, dirX, dirZ, gapBridgeBlocks);
                if (next == null) {
                    break;
                }
            }

            double stepX = next.x() - current.x();
            double stepZ = next.z() - current.z();
            double length = Math.hypot(stepX, stepZ);
            if (length > 1.0E-6D) {
                dirX = stepX / length;
                dirZ = stepZ / length;
            }

            chain.add(next);
            visited.add(next);
            current = next;
        }
        return chain;
    }

    private static GridPos bestNeighbour(PathView view, GridPos current, Set<GridPos> visited,
                                         double dirX, double dirZ) {
        GridPos best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int[] dir : DIRS) {
            GridPos found = pathAt(view, current, dir[0], dir[1]);
            if (found == null || visited.contains(found)) {
                continue;
            }
            double length = Math.hypot(dir[0], dir[1]);
            double score = (dir[0] * dirX + dir[1] * dirZ) / length;
            if (score > bestScore) {
                bestScore = score;
                best = found;
            }
        }
        // Never double back onto the path we came from.
        return bestScore < -0.5D ? null : best;
    }

    private static GridPos jumpGap(PathView view, GridPos current, Set<GridPos> visited,
                                   double dirX, double dirZ, int gapBridgeBlocks) {
        if (gapBridgeBlocks <= 0) {
            return null;
        }
        for (int distance = 2; distance <= gapBridgeBlocks + 1; distance++) {
            int dx = (int) Math.round(dirX * distance);
            int dz = (int) Math.round(dirZ * distance);
            if (dx == 0 && dz == 0) {
                continue;
            }
            GridPos found = pathAt(view, current, dx, dz);
            if (found != null && !visited.contains(found)) {
                return found;
            }
        }
        return null;
    }

    /** Try the same height first, then one block up (climbing), then one down. */
    private static GridPos pathAt(PathView view, GridPos from, int dx, int dz) {
        for (int dy : new int[]{0, 1, -1}) {
            GridPos candidate = from.offset(dx, dy, dz);
            if (view.isPath(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Pick the point {@code lookahead} steps along the chain and re-centre it on
     * the path's cross-section, so the horse aims at the middle of wide roads.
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
}
