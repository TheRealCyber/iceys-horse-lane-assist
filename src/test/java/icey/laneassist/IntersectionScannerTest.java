package icey.laneassist;

import icey.laneassist.path.IntersectionScanner;
import icey.laneassist.path.LanePath;
import icey.laneassist.path.ManualPathPolicy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntersectionScannerTest {

    private static final float NORTH = 180.0F; // facing -Z
    private static final float EAST = -90.0F;  // facing +X
    private static final LanePath.TraceOptions TRACE =
            new LanePath.TraceOptions(12, 0, 4, 1.0D, 2.0D);
    private static final int MERGE_BLOCKS = 16;
    private static final IntersectionScanner.Options SCAN =
            new IntersectionScanner.Options(64, 2048, 2.0D, 0, 4, 1.0D, 2.0D, 2, MERGE_BLOCKS);

    /** Synthetic lane grid with path, slab-ramp and "unloaded" cells. */
    private static final class TestView implements LanePath.PathView {
        final Set<LanePath.GridPos> paths = new HashSet<>();
        final Set<LanePath.GridPos> ramps = new HashSet<>();
        final Set<LanePath.GridPos> unknown = new HashSet<>();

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

        @Override
        public boolean isKnown(LanePath.GridPos pos) {
            return !unknown.contains(pos);
        }

        void horizontal(int x1, int x2, int z) {
            horizontal(x1, x2, 0, z);
        }

        void horizontal(int x1, int x2, int y, int z) {
            for (int x = x1; x <= x2; x++) {
                paths.add(new LanePath.GridPos(x, y, z));
            }
        }

        void vertical(int x, int z1, int z2) {
            vertical(x, 0, z1, z2);
        }

        void vertical(int x, int y, int z1, int z2) {
            for (int z = z1; z <= z2; z++) {
                paths.add(new LanePath.GridPos(x, y, z));
            }
        }
    }

    private static IntersectionScanner.Scan scan(TestView view, int x, int z, float yaw) {
        return scan(view, x, z, yaw, SCAN);
    }

    private static IntersectionScanner.Scan scan(TestView view, int x, int z, float yaw,
                                                 IntersectionScanner.Options options) {
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(x, 0, z), yaw, TRACE).chain();
        return IntersectionScanner.scan(view, chain, yaw, 10, options);
    }

    private static IntersectionScanner.Options withBlocks(int maxBlocks) {
        return new IntersectionScanner.Options(maxBlocks, 2048, 2.0D, 0, 4, 1.0D, 2.0D, 2, MERGE_BLOCKS);
    }

    private static IntersectionScanner.Options withMerge(int mergeBlocks) {
        return new IntersectionScanner.Options(64, 2048, 2.0D, 0, 4, 1.0D, 2.0D, 2, mergeBlocks);
    }

    @Test
    void straightAndWideRoadsHaveNoIntersection() {
        TestView narrow = new TestView();
        narrow.vertical(2, 0, 12);
        assertNull(scan(narrow, 2, 11, NORTH));

        TestView wide = new TestView();
        for (int z = 0; z <= 12; z++) {
            wide.horizontal(1, 3, z);
        }
        assertNull(scan(wide, 2, 11, NORTH));
    }

    @Test
    void wideBendHasNoIntersection() {
        TestView view = new TestView();
        for (int z = 1; z <= 12; z++) {
            view.horizontal(1, 3, z);
        }
        for (int x = 1; x <= 12; x++) {
            for (int z = 1; z <= 3; z++) {
                view.paths.add(new LanePath.GridPos(x, 0, z));
            }
        }
        assertNull(scan(view, 2, 11, NORTH));
    }

    @Test
    void tJunctionHasTwoOutgoingArmsAndPicksTheLongerRoad() {
        TestView view = new TestView();
        view.horizontal(0, 14, 2);
        view.vertical(4, 3, 11);
        IntersectionScanner.Scan scan = scan(view, 4, 11, NORTH);

        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().length() >= 8);
        assertTrue(scan.arms().get(1).length() <= 3);
        assertEquals(2, scan.chosen().start().z());
    }

    @Test
    void symmetricTJunctionIsAmbiguous() {
        TestView view = new TestView();
        view.horizontal(0, 14, 2);
        view.vertical(7, 3, 11);
        IntersectionScanner.Scan scan = scan(view, 7, 11, NORTH);

        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        assertTrue(scan.ambiguous());
        assertNull(scan.chosen());
        assertEquals(scan.arms().get(0).length(), scan.arms().get(1).length());
    }

    @Test
    void crossroadsHasThreeOutgoingArms() {
        TestView view = new TestView();
        view.vertical(5, 0, 18);
        view.horizontal(0, 10, 12);
        IntersectionScanner.Scan scan = scan(view, 5, 18, NORTH);

        assertNotNull(scan);
        assertEquals(3, scan.arms().size());
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().length() > scan.arms().get(1).length());
    }

    @Test
    void wideCrossroadsStillHasThreeOutgoingArms() {
        TestView view = new TestView();
        for (int x = 4; x <= 6; x++) {
            view.vertical(x, 0, 18);
        }
        for (int z = 11; z <= 13; z++) {
            view.horizontal(0, 12, z);
        }
        IntersectionScanner.Scan scan = scan(view, 5, 18, NORTH);

        assertNotNull(scan);
        assertEquals(3, scan.arms().size());
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().length() >= 9);
        assertTrue(scan.chosen().start().z() < 11);
    }

    @Test
    void slabMarkedOffshootIsNotTheLongRoad() {
        TestView view = new TestView();
        view.vertical(2, 0, 16);
        view.paths.add(new LanePath.GridPos(3, 0, 8));
        view.paths.add(new LanePath.GridPos(4, 0, 8));
        view.ramps.add(new LanePath.GridPos(5, 0, 8)); // same-level slab bump
        view.horizontal(6, 14, 8);
        IntersectionScanner.Scan scan = scan(view, 2, 16, NORTH);

        assertNotNull(scan);
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().length() >= 6);
        assertTrue(scan.arms().get(1).length() <= 3);
        assertTrue(scan.chosen().start().z() < 8);
    }

    @Test
    void equalRoadsAtScanLimitAreAmbiguous() {
        TestView view = new TestView();
        view.horizontal(0, 20, 2);
        view.vertical(10, 3, 11);
        IntersectionScanner.Scan scan = scan(view, 10, 11, NORTH, withBlocks(8));

        assertNotNull(scan);
        assertTrue(scan.ambiguous());
        assertNull(scan.chosen());
        assertTrue(scan.arms().get(0).truncated());
        assertTrue(scan.arms().get(1).truncated());
        assertEquals(8, scan.arms().get(0).length());
        assertEquals(8, scan.arms().get(1).length());
    }

    @Test
    void openEndedLeaderWinsWhenItAlreadyBeatsTheOtherRoad() {
        TestView tView = new TestView();
        tView.horizontal(0, 20, 2);
        tView.vertical(10, 3, 11);
        // Cut the right arm short: only x=11..14 on the cross road.
        for (int x = 15; x <= 20; x++) {
            tView.paths.remove(new LanePath.GridPos(x, 0, 2));
        }
        IntersectionScanner.Scan scan = scan(tView, 10, 11, NORTH, withBlocks(8));

        assertNotNull(scan);
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().truncated());
        assertEquals(8, scan.chosen().length());
        assertEquals(3, scan.arms().get(1).length());
    }

    @Test
    void openEndedRunnerUpMakesTheResultAmbiguous() {
        TestView view = new TestView();
        view.horizontal(0, 12, 10);
        view.vertical(5, 11, 16);
        for (int z = 9; z <= 11; z++) {
            view.unknown.add(new LanePath.GridPos(9, 0, z)); // chunk edge beyond x=8
        }
        IntersectionScanner.Scan scan = scan(view, 5, 16, NORTH);

        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        assertTrue(scan.arms().get(1).truncated());
        assertTrue(scan.ambiguous());
        assertNull(scan.chosen());
    }

    @Test
    void rampBranchCountsAsContinuingRoad() {
        TestView view = new TestView();
        view.vertical(2, 9, 14);
        view.horizontal(-1, 5, 8);
        view.ramps.add(new LanePath.GridPos(6, 1, 8));
        view.horizontal(7, 12, 1, 8);
        IntersectionScanner.Scan scan = scan(view, 2, 14, NORTH);

        assertNotNull(scan);
        assertFalse(scan.ambiguous());
        assertNotNull(scan.chosen());
        assertTrue(scan.chosen().route().contains(new LanePath.GridPos(6, 1, 8)));
        assertTrue(scan.chosen().length() > scan.arms().get(1).length());
    }

    @Test
    void loopTerminatesAndStaysBounded() {
        TestView view = new TestView();
        view.vertical(2, 9, 14);     // stem
        view.vertical(2, 3, 7);      // north arm
        view.horizontal(2, 8, 3);    // top of loop
        view.vertical(8, 3, 8);      // east side of loop
        view.horizontal(3, 8, 8);    // bottom of loop
        // Loop merging is off so the two sides of the loop stay separate arms
        // and the search itself is what has to stay bounded.
        IntersectionScanner.Scan scan = scan(view, 2, 14, NORTH, withMerge(0));

        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        for (IntersectionScanner.Arm arm : scan.arms()) {
            assertTrue(arm.length() > 2 && arm.length() < 20);
        }
    }

    @Test
    void armsThatRejoinAroundAnObstacleCountAsOneRoad() {
        TestView view = new TestView();
        view.vertical(0, 12, 18);    // stem, horse faces north from z=18
        // Road ahead splits around an obstacle at x=0, z=4..11 and rejoins at z=3.
        view.vertical(-1, 4, 11);
        view.vertical(1, 4, 11);
        view.paths.add(new LanePath.GridPos(0, 0, 3));
        view.vertical(0, 0, 3);

        IntersectionScanner.Scan unmerged = scan(view, 0, 18, NORTH, withMerge(0));
        assertNotNull(unmerged);
        assertEquals(2, unmerged.arms().size());
        assertTrue(unmerged.ambiguous());

        // The two halves are one road split around the obstacle, so with
        // merging on there is only one way out and no junction at all.
        assertNull(scan(view, 0, 18, NORTH, withMerge(MERGE_BLOCKS)));
    }

    @Test
    void rejoinFartherThanMergeDistanceStaysAJunction() {
        TestView view = new TestView();
        view.vertical(0, 22, 28);
        view.vertical(-1, 14, 21);
        view.vertical(1, 14, 21);
        view.paths.add(new LanePath.GridPos(0, 0, 13));
        view.vertical(0, 0, 13);

        IntersectionScanner.Scan scan = scan(view, 0, 28, NORTH, withMerge(4));
        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        assertTrue(scan.ambiguous());
    }

    @Test
    void rememberedStraightPicksClosestHeadingOverLongerArms() {
        LanePath.GridPos at = new LanePath.GridPos(0, 0, 0);
        IntersectionScanner.Arm straight =
                new IntersectionScanner.Arm(at, NORTH, 5, false, List.of());
        IntersectionScanner.Arm east =
                new IntersectionScanner.Arm(at, EAST, 30, false, List.of());
        IntersectionScanner.Arm west =
                new IntersectionScanner.Arm(at, 90.0F, 20, false, List.of());
        IntersectionScanner.Junction junction =
                new IntersectionScanner.Junction(3, at, List.of(east, west, straight));
        IntersectionScanner.Scan scan =
                new IntersectionScanner.Scan(junction, junction.arms(), null, true, "tie");

        IntersectionScanner.Scan straightScan = IntersectionScanner.preferStraight(scan, NORTH);
        assertFalse(straightScan.ambiguous());
        assertEquals(straight, straightScan.chosen());
        assertEquals(NORTH, straightScan.chosen().yaw());
        assertTrue(straightScan.reason().contains("remembered straight"));

        IntersectionScanner.Scan eastScan = IntersectionScanner.preferStraight(scan, EAST + 5.0F);
        assertFalse(eastScan.ambiguous());
        assertEquals(east, eastScan.chosen());

        assertNull(IntersectionScanner.preferStraight(null, NORTH));
    }

    @Test
    void rememberedHeadingPicksClosestAbsoluteYawOverLongerArms() {
        LanePath.GridPos at = new LanePath.GridPos(0, 0, 0);
        IntersectionScanner.Arm north =
                new IntersectionScanner.Arm(at, NORTH, 5, false, List.of());
        IntersectionScanner.Arm east =
                new IntersectionScanner.Arm(at, EAST, 30, false, List.of());
        IntersectionScanner.Junction junction =
                new IntersectionScanner.Junction(3, at, List.of(east, north));
        IntersectionScanner.Scan scan =
                new IntersectionScanner.Scan(junction, junction.arms(), null, true, "tie");

        IntersectionScanner.Scan headed =
                IntersectionScanner.preferHeading(scan, NORTH, "remembered heading");
        assertFalse(headed.ambiguous());
        assertEquals(north, headed.chosen());
        assertEquals(NORTH, headed.chosen().yaw());
        assertTrue(headed.reason().startsWith("remembered heading"));

        assertNull(IntersectionScanner.preferHeading(null, NORTH, "x"));
    }

    @Test
    void narrowBendAndSlabBumpAreNotIntersections() {
        TestView bend = new TestView();
        bend.vertical(2, 1, 12);
        bend.horizontal(2, 12, 1);
        assertNull(scan(bend, 2, 12, NORTH));

        TestView marker = new TestView();
        marker.vertical(2, 0, 16);
        marker.paths.remove(new LanePath.GridPos(2, 0, 8));
        marker.ramps.add(new LanePath.GridPos(2, 0, 8)); // same-level slab bump in the lane
        assertNull(scan(marker, 2, 16, NORTH));
    }

    @Test
    void sevenWideStraightRoadIsNotAnIntersection() {
        TestView view = new TestView();
        for (int x = 0; x < 7; x++) {
            view.vertical(x, 0, 16);
        }
        assertNull(scan(view, 3, 16, NORTH));
    }

    @Test
    void yForkHasTwoEqualOutgoingArms() {
        TestView view = new TestView();
        view.vertical(0, 0, 12);
        for (int i = 1; i <= 8; i++) {
            view.paths.add(new LanePath.GridPos(i, 0, -i));
            view.paths.add(new LanePath.GridPos(-i, 0, -i));
        }
        IntersectionScanner.Scan scan = scan(view, 0, 12, NORTH);

        assertNotNull(scan);
        assertEquals(2, scan.arms().size());
        assertEquals(scan.arms().get(0).length(), scan.arms().get(1).length());
        assertTrue(scan.ambiguous());
        assertNull(scan.chosen());
    }

    @Test
    void manualPathMustLeaveTheJunctionAndHeadAwayFromIt() {
        // Facing the held junction: auto-steer would drive straight back into it.
        assertFalse(ManualPathPolicy.usable(6, 4, 8.0D, 1.0D, 5.0D));
        assertFalse(ManualPathPolicy.usable(6, 4, 20.0D, 1.0D, 5.0D));
        // Too close to the junction.
        assertFalse(ManualPathPolicy.usable(6, 4, 4.0D, -1.0D, 5.0D));
        // Past the junction on an arm (junction behind) counts.
        assertTrue(ManualPathPolicy.usable(6, 4, 6.0D, -1.0D, 5.0D));
        // Standing sideways at a junction: neither toward nor away yet is fine
        // once the lane ahead is long enough and the horse is clear.
        assertTrue(ManualPathPolicy.usable(6, 4, 6.0D, 0.0D, 5.0D));
        // Chain includes the starting block, so minBlocks needs minBlocks + 1 cells.
        assertFalse(ManualPathPolicy.usable(4, 4, 8.0D, -1.0D, 5.0D));
        assertTrue(ManualPathPolicy.usable(5, 4, 8.0D, -1.0D, 5.0D));
    }

    @Test
    void forwardDotTellsWhetherTheJunctionIsAhead() {
        assertEquals(1.0D, ManualPathPolicy.forwardDot(NORTH, 0.0D, 0.0D, 0.0D, -5.0D), 1.0E-6D);
        assertEquals(-1.0D, ManualPathPolicy.forwardDot(NORTH, 0.0D, 0.0D, 0.0D, 5.0D), 1.0E-6D);
        assertEquals(1.0D, ManualPathPolicy.forwardDot(EAST, 0.0D, 0.0D, 5.0D, 0.0D), 1.0E-6D);
    }
}
