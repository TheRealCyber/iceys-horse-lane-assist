package icey.laneassist;

import icey.laneassist.path.LanePath;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanePathTest {

    private static final LanePath.TraceOptions OPTIONS =
            new LanePath.TraceOptions(8, 0, 4, 1.0D, 2.0D, 8, 2.0D, 0.15D);

    /** Rows are z, characters are x, '#' is a path block, all at y = 0. */
    private static LanePath.PathView grid(String... rows) {
        Set<LanePath.GridPos> blocks = new HashSet<>();
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows[z].length(); x++) {
                if (rows[z].charAt(x) == '#') {
                    blocks.add(new LanePath.GridPos(x, 0, z));
                }
            }
        }
        return blocks::contains;
    }

    /** View with explicit path and ramp blocks and realistic surface heights. */
    private static final class TestView implements LanePath.PathView {
        final Set<LanePath.GridPos> paths = new HashSet<>();
        final Set<LanePath.GridPos> ramps = new HashSet<>();

        @Override
        public boolean isPath(LanePath.GridPos pos) {
            return paths.contains(pos);
        }

        @Override
        public boolean isRamp(LanePath.GridPos pos) {
            return ramps.contains(pos);
        }

        @Override
        public double surfaceTop(LanePath.GridPos pos) {
            if (paths.contains(pos)) {
                return pos.y() + 0.9375D; // dirt path is 15/16 high
            }
            if (ramps.contains(pos)) {
                return pos.y() + 0.5D; // bottom slab
            }
            return pos.y();
        }
    }

    private static final float EAST = -90.0F; // facing +X
    private static final float NORTH = 180.0F; // facing -Z

    @Test
    void followsAStraightLine() {
        LanePath.PathView view = grid("#######");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, OPTIONS).chain();

        assertEquals(7, chain.size());
        assertEquals(new LanePath.GridPos(6, 0, 0), chain.get(chain.size() - 1));
    }

    @Test
    void turnsAroundACorner() {
        LanePath.PathView view = grid(
                "###",
                "..#",
                "..#");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, OPTIONS).chain();

        assertTrue(chain.contains(new LanePath.GridPos(2, 0, 1)));
        assertEquals(new LanePath.GridPos(2, 0, 2), chain.get(chain.size() - 1));
    }

    @Test
    void prefersStraightAtJunction() {
        LanePath.PathView view = grid(
                "..#..",
                "..#..",
                "#####",
                "..#..",
                "..#..");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(2, 0, 4), NORTH, OPTIONS).chain();

        assertTrue(chain.contains(new LanePath.GridPos(2, 0, 1)));
        assertFalse(chain.contains(new LanePath.GridPos(1, 0, 2)));
        assertFalse(chain.contains(new LanePath.GridPos(3, 0, 2)));
    }

    @Test
    void bridgesSmallGaps() {
        LanePath.PathView view = grid("##..##");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST,
                new LanePath.TraceOptions(8, 2, 4, 1.0D, 2.0D, 8, 2.0D, 0.15D)).chain();

        assertTrue(chain.contains(new LanePath.GridPos(4, 0, 0)));
    }

    @Test
    void doesNotBridgeWithoutBudget() {
        LanePath.PathView view = grid("##..##");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, OPTIONS).chain();

        assertEquals(new LanePath.GridPos(1, 0, 0), chain.get(chain.size() - 1));
    }

    @Test
    void centresOnAWideRoad() {
        LanePath.PathView view = grid(
                "##",
                "##",
                "##",
                "##",
                "##");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), 0.0F, OPTIONS).chain();
        LanePath.Point target = LanePath.corridorCenter(view, chain, 2);

        assertEquals(1.0D, target.x(), 1.0E-6D);
        assertEquals(2.5D, target.z(), 1.0E-6D);
    }

    @Test
    void climbsASlabRamp() {
        TestView view = new TestView();
        for (int x = 0; x <= 2; x++) {
            view.paths.add(new LanePath.GridPos(x, 0, 0));
        }
        view.ramps.add(new LanePath.GridPos(3, 1, 0));
        for (int x = 4; x <= 6; x++) {
            view.paths.add(new LanePath.GridPos(x, 1, 0));
        }

        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, OPTIONS).chain();

        assertTrue(chain.contains(new LanePath.GridPos(3, 1, 0)));
        assertTrue(chain.contains(new LanePath.GridPos(5, 1, 0)));
    }

    @Test
    void refusesATooSteepRamp() {
        TestView view = new TestView();
        for (int x = 0; x <= 2; x++) {
            view.paths.add(new LanePath.GridPos(x, 0, 0));
        }
        view.ramps.add(new LanePath.GridPos(3, 2, 0)); // +1.5625 from the path top
        for (int x = 4; x <= 6; x++) {
            view.paths.add(new LanePath.GridPos(x, 2, 0));
        }

        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, OPTIONS).chain();

        assertEquals(new LanePath.GridPos(2, 0, 0), chain.get(chain.size() - 1));
    }

    @Test
    void rampBudgetLimitsRampRun() {
        TestView view = new TestView();
        view.paths.add(new LanePath.GridPos(0, 0, 0));
        for (int x = 1; x <= 5; x++) {
            view.ramps.add(new LanePath.GridPos(x, 0, 0));
        }
        view.paths.add(new LanePath.GridPos(6, 0, 0));

        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST,
                new LanePath.TraceOptions(8, 0, 2, 1.0D, 2.0D, 8, 2.0D, 0.15D)).chain();

        assertEquals(3, chain.size());
    }

    @Test
    void prefersContinuousBranchOverMarkedOne() {
        TestView view = new TestView();
        // Straight ahead: two path blocks, then a slab marker, then more path.
        view.paths.add(new LanePath.GridPos(1, 0, 1));
        view.paths.add(new LanePath.GridPos(2, 0, 1));
        view.ramps.add(new LanePath.GridPos(3, 0, 1));
        view.paths.add(new LanePath.GridPos(4, 0, 1));
        // Diagonal branch: uninterrupted path.
        for (int x = 1; x <= 6; x++) {
            view.paths.add(new LanePath.GridPos(x, 0, 0));
        }

        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 1), EAST, OPTIONS).chain();

        assertTrue(chain.contains(new LanePath.GridPos(5, 0, 0)));
        assertFalse(chain.contains(new LanePath.GridPos(3, 0, 1)));
    }

    @Test
    void keepsStraightRampOnAWideRoad() {
        TestView view = new TestView();
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
                view.paths.add(new LanePath.GridPos(x, 0, z));
            }
        }
        view.ramps.add(new LanePath.GridPos(3, 1, 1));
        for (int x = 4; x <= 6; x++) {
            view.paths.add(new LanePath.GridPos(x, 1, 1));
        }

        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 1), EAST, OPTIONS).chain();

        assertTrue(chain.contains(new LanePath.GridPos(3, 1, 1)));
    }

    @Test
    void flagsAmbiguousJunction() {
        LanePath.PathView view = grid(
                ".....",
                ".....",
                "#####",
                "..#..",
                "..#..");
        LanePath.TraceResult trace = LanePath.trace(
                view, new LanePath.GridPos(2, 0, 4), NORTH, OPTIONS);

        assertNotNull(trace.junction());
        assertTrue(trace.junction().ambiguous());
        assertTrue(trace.junction().branches().size() >= 2);
    }

    @Test
    void wideRoadJunctionIsNotAmbiguous() {
        LanePath.PathView view = grid(
                "###",
                "###",
                "###",
                "###",
                "###");
        LanePath.TraceResult trace = LanePath.trace(
                view, new LanePath.GridPos(1, 0, 0), 0.0F, OPTIONS);

        if (trace.junction() != null) {
            assertFalse(trace.junction().ambiguous());
        }
    }
}
