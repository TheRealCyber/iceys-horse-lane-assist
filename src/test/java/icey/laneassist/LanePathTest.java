package icey.laneassist;

import icey.laneassist.path.LanePath;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanePathTest {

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

    private static final float EAST = -90.0F; // facing +X
    private static final float NORTH = 180.0F; // facing -Z

    @Test
    void followsAStraightLine() {
        LanePath.PathView view = grid("#######");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, 6, 0);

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
                view, new LanePath.GridPos(0, 0, 0), EAST, 8, 0);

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
                view, new LanePath.GridPos(2, 0, 4), NORTH, 8, 0);

        assertTrue(chain.contains(new LanePath.GridPos(2, 0, 1)));
        assertFalse(chain.contains(new LanePath.GridPos(1, 0, 2)));
        assertFalse(chain.contains(new LanePath.GridPos(3, 0, 2)));
    }

    @Test
    void bridgesSmallGaps() {
        LanePath.PathView view = grid("##..##");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, 8, 2);

        assertTrue(chain.contains(new LanePath.GridPos(4, 0, 0)));
    }

    @Test
    void doesNotBridgeWithoutBudget() {
        LanePath.PathView view = grid("##..##");
        List<LanePath.GridPos> chain = LanePath.trace(
                view, new LanePath.GridPos(0, 0, 0), EAST, 8, 0);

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
                view, new LanePath.GridPos(0, 0, 0), 0.0F, 4, 0);
        LanePath.Point target = LanePath.corridorCenter(view, chain, 2);

        assertEquals(1.0D, target.x(), 1.0E-6D);
        assertEquals(2.5D, target.z(), 1.0E-6D);
    }
}
