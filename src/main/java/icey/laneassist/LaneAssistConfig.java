package icey.laneassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Simple JSON config. Values are plain fields on {@link Data} so Gson can
 * round-trip them without any registry.
 */
public final class LaneAssistConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("iceys-horse-lane-assist.json");

    private static Data data = new Data();

    private LaneAssistConfig() {}

    public static Data get() {
        return data;
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE)) {
                    Data loaded = GSON.fromJson(reader, Data.class);
                    if (loaded != null) {
                        data = loaded;
                        if (data.straightJunctions == null) {
                            data.straightJunctions = new ArrayList<>();
                        }
                        if (data.extraPathBlocks == null) {
                            data.extraPathBlocks = new ArrayList<>();
                        }
                        if (data.excludedPathBlocks == null) {
                            data.excludedPathBlocks = new ArrayList<>();
                        }
                    }
                }
            } else {
                save();
            }
        } catch (Exception exception) {
            IceysHorseLaneAssist.LOGGER.warn("Could not read {}, using defaults", FILE, exception);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(data, writer);
            }
        } catch (Exception exception) {
            IceysHorseLaneAssist.LOGGER.warn("Could not write {}", FILE, exception);
        }
    }

    /** Deep copy through Gson so new config fields are never missed. */
    public static Data copyOf(Data source) {
        Data copy = GSON.fromJson(GSON.toJson(source), Data.class);
        return copy != null ? copy : new Data();
    }

    /** Replace the live config with a copy of {@code updated} and write it to disk. */
    public static void apply(Data updated) {
        data = copyOf(updated);
        if (data.extraPathBlocks == null) {
            data.extraPathBlocks = new ArrayList<>();
        }
        if (data.excludedPathBlocks == null) {
            data.excludedPathBlocks = new ArrayList<>();
        }
        save();
        // Custom road blocks may have changed: rebuild the probe's resolved sets.
        icey.laneassist.path.PathProbe.refreshRoadBlocks();
    }

    /** Horizontal radius (blocks) within which two junction centres are the same junction. */
    public static final double JUNCTION_MATCH_RADIUS = 3.0D;
    /** Vertical tolerance (blocks) for matching a remembered junction. */
    public static final int JUNCTION_MATCH_Y = 2;

    /** Remember the junction at {@code pos} as "always go straight". Returns false if already saved. */
    public static boolean rememberStraight(String dimension, int x, int y, int z) {
        if (data.straightJunctions == null) {
            data.straightJunctions = new ArrayList<>();
        }
        if (findStraight(dimension, x, y, z) != null) {
            return false;
        }
        data.straightJunctions.add(new JunctionMark(dimension, x, y, z));
        save();
        return true;
    }

    public static boolean isRememberedStraight(String dimension, int x, int y, int z) {
        return findStraight(dimension, x, y, z) != null;
    }

    /** The saved mark near a position, or {@code null} when the junction is not remembered. */
    public static JunctionMark findStraightMark(String dimension, int x, int y, int z) {
        return findStraight(dimension, x, y, z);
    }

    /**
     * Preferred absolute arm heading (degrees) for a remembered junction, or
     * {@code null} when it should simply go straight (or is not remembered).
     */
    public static Float preferredYawFor(String dimension, int x, int y, int z) {
        JunctionMark mark = findStraight(dimension, x, y, z);
        return mark == null ? null : mark.preferredYaw;
    }

    /** Set (or clear, with {@code null}) the preferred heading of a saved junction and persist it. */
    public static void setPreferredYaw(JunctionMark mark, Float preferredYaw) {
        if (mark == null) {
            return;
        }
        mark.preferredYaw = preferredYaw;
        save();
    }

    /** Forget one saved junction and persist the change. */
    public static boolean removeStraight(JunctionMark mark) {
        if (mark == null || data.straightJunctions == null) {
            return false;
        }
        boolean removed = data.straightJunctions.remove(mark);
        if (removed) {
            save();
        }
        return removed;
    }

    private static JunctionMark findStraight(String dimension, int x, int y, int z) {
        if (data.straightJunctions == null) {
            return null;
        }
        for (JunctionMark mark : data.straightJunctions) {
            if (mark == null || !dimension.equals(mark.dimension) || Math.abs(mark.y - y) > JUNCTION_MATCH_Y) {
                continue;
            }
            double dx = mark.x - x;
            double dz = mark.z - z;
            if (dx * dx + dz * dz <= JUNCTION_MATCH_RADIUS * JUNCTION_MATCH_RADIUS) {
                return mark;
            }
        }
        return null;
    }

    /**
     * One junction the rider asked lane assist to remember. A {@code null}
     * {@link #preferredYaw} means "always go straight" (the arm closest to the
     * incoming travel direction); a value means "take the arm closest to this
     * absolute heading".
     */
    public static final class JunctionMark {
        public String dimension = "";
        public int x;
        public int y;
        public int z;
        public Float preferredYaw;

        public JunctionMark() {}

        public JunctionMark(String dimension, int x, int y, int z) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static final class Data {

        /**
         * Allow the top gear (gallop) while lane assist is armed. Off by
         * default: gallop is blocked and the horse drops to canter.
         */
        public boolean dangerousMode = false;

        /** Only steer while a gait gear is selected (the cruise control is on). */
        public boolean requireCruise = true;

        /** How many path blocks ahead the horse aims for. */
        public int lookaheadBlocks = 4;

        /** How far the path is traced every tick. */
        public int scanLengthBlocks = 12;

        /** Ticks the horse may stay off the path (corner cutting, gaps) before releasing. */
        public int pathGraceTicks = 15;

        /**
         * How many blocks of missing path the trace may bridge in a straight line
         * (for example across a bridge deck that is not made of path blocks).
         */
        public int gapBridgeBlocks = 8;

        /** How many slab/stair blocks in a row may be crossed as a ramp between paths. */
        public int rampBudgetBlocks = 4;

        /** Tallest climb (in blocks) the trace accepts between two lane blocks. */
        public double maxStepUp = 1.0D;

        /** Deepest drop (in blocks) the trace accepts between two lane blocks. */
        public double maxStepDown = 2.0D;

        /** Shift the gait down when a bend is sharper than this. */
        public boolean cornerGearDown = true;

        public double cornerGearDownAngle = 18.0D;
        public double cornerStraightenAngle = 8.0D;

        /** Ticks of straight riding before the gear shifted down in a bend is restored. */
        public int cornerRestoreTicks = 30;

        /** Ticks between automatic gear shifts. */
        public int cornerShiftCooldownTicks = 8;

        /**
         * Handle real intersections: slow to walk, pick the longest road, or
         * roll on in manual mode at walk until a road is picked up again.
         */
        public boolean intersectionsEnabled = true;

        /** How far (in blocks) before a junction the horse slows to walk and evaluates it. */
        public int intersectionApproachBlocks = 10;

        /** How far along each outgoing arm the longest-road search looks (blocks). */
        public int intersectionScanBlocks = 64;

        /** Maximum lane cells explored per arm while searching. */
        public int intersectionScanCells = 2048;

        /** The longest road must beat the runner-up by at least this many blocks to be chosen. */
        public double intersectionDecisionMargin = 6.0D;

        /** Outgoing arms shorter than this many blocks are not treated as a road choice. */
        public int intersectionMinArmBlocks = 6;

        /** Distance (in blocks) from the junction that counts as clear of it. */
        public double intersectionClearBlocks = 5.0D;

        /**
         * Outgoing arms that reconnect within this many blocks of the junction
         * are one road split around an obstacle, not two choices. 0 disables merging.
         */
        public int intersectionMergeBlocks = 16;

        /** Lane blocks ahead needed before manual riding counts as a road again. */
        public int manualPathMinBlocks = 4;

        /** Ticks without progress before lane assist releases the horse. */
        public int stuckReleaseTicks = 40;

        /**
         * Cap manual W/A/S/D riding speed to the last selected gear (for example
         * canter stays canter instead of full vanilla speed). Also applies while
         * lane assist is disarmed.
         */
        public boolean capManualSpeedToGear = true;

        /** Show the small state badge next to the hotbar (Armed / Active / Manual / Capped). */
        public boolean showHudBadge = true;

        /** Mark saved junctions nearby with particles while riding (visualise remembered junctions). */
        public boolean showJunctionMarkers = true;

        /** Junctions the rider marked with the remember-junction key (always go straight). */
        public List<JunctionMark> straightJunctions = new ArrayList<>();

        /**
         * Extra block ids (for example {@code minecraft:stone_bricks}) counted as
         * road/path blocks, on top of the built-in path tag. Managed with the
         * Road Blocks selector in the settings screen.
         */
        public List<String> extraPathBlocks = new ArrayList<>();

        /** Built-in road block ids the rider excluded (never counted as road). */
        public List<String> excludedPathBlocks = new ArrayList<>();

        /** Spawn particles along the traced path (dev aid). */
        public boolean debugParticles = false;

        /** Log lane state once a second while engaged (dev aid). */
        public boolean debugLog = false;

        public boolean showMessages = true;
    }
}
