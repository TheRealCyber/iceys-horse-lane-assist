package icey.laneassist.path;

import icey.laneassist.IceysHorseLaneAssist;
import icey.laneassist.LaneAssistConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the lane material under a horse. A horse is wider than a single path
 * block, so several points along its body are sampled instead of just one.
 */
public final class PathProbe {

    /** What kind of lane surface a block offers. */
    public enum Surface {
        /** Not part of a lane. */
        NONE,
        /** A path block: the actual lane. */
        PATH,
        /** A slab or stair: allowed as a short ramp between path blocks (inclines). */
        RAMP
    }

    public static final TagKey<Block> PATH_BLOCKS = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath(IceysHorseLaneAssist.MOD_ID, "path_blocks"));

    private static final double[] SAMPLES = {0.0D, 0.6D, -0.6D};

    // BlockState -> surface / collision-top caches. The junction scanner probes
    // tens of thousands of cells per scan; tag checks and collision-shape
    // queries dominate that cost, and both depend only on the block state, so
    // they are computed once per distinct state instead of once per cell.
    // Only the client tick thread probes blocks, so plain HashMaps are fine.
    private static final java.util.Map<BlockState, Surface> SURFACE_CACHE = new java.util.HashMap<>();
    private static final java.util.Map<BlockState, Double> TOP_CACHE = new java.util.HashMap<>();

    // Rider-configured road blocks (settings screen -> Road Blocks), resolved
    // from the config's id lists. Refreshed on config apply and lazily on
    // first use (the registry may not be populated yet at mod-init time).
    private static Set<Block> extraRoadBlocks = Set.of();
    private static Set<Block> excludedRoadBlocks = Set.of();
    private static boolean roadBlocksReady;

    private PathProbe() {}

    /**
     * Rebuild the resolved custom/excluded road-block sets from the live config
     * and invalidate the surface cache. Returns false while some configured id
     * cannot be resolved yet (registry not populated); callers may retry.
     */
    public static synchronized boolean refreshRoadBlocks() {
        LaneAssistConfig.Data cfg = LaneAssistConfig.get();
        boolean[] complete = {true};
        Set<Block> extra = resolveBlocks(cfg.extraPathBlocks, complete);
        Set<Block> excluded = resolveBlocks(cfg.excludedPathBlocks, complete);
        extraRoadBlocks = extra;
        excludedRoadBlocks = excluded;
        SURFACE_CACHE.clear();
        roadBlocksReady = complete[0];
        return complete[0];
    }

    private static Set<Block> resolveBlocks(List<String> ids, boolean[] complete) {
        Set<Block> resolved = new HashSet<>();
        if (ids == null) {
            return resolved;
        }
        for (String id : ids) {
            Identifier identifier = id == null ? null : Identifier.tryParse(id);
            Block block = identifier == null ? null
                    : BuiltInRegistries.BLOCK.getOptional(identifier).orElse(null);
            if (block == null) {
                complete[0] = false;
            } else {
                resolved.add(block);
            }
        }
        return resolved;
    }

    public static Surface surfaceAt(Level level, BlockPos pos) {
        if (!roadBlocksReady) {
            refreshRoadBlocks();
        }
        BlockState state = level.getBlockState(pos);
        Surface cached = SURFACE_CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        Block block = state.getBlock();
        Surface surface;
        if (excludedRoadBlocks.contains(block)) {
            surface = Surface.NONE;
        } else if (extraRoadBlocks.contains(block)) {
            surface = Surface.PATH;
        // dirt_path is checked directly as well: on a multiplayer server the
        // client-side mod's block tag is not sent to the client by the server.
        } else if (state.is(Blocks.DIRT_PATH) || state.is(PATH_BLOCKS)) {
            surface = Surface.PATH;
        } else if (block instanceof SlabBlock || block instanceof StairBlock) {
            surface = Surface.RAMP;
        } else {
            surface = Surface.NONE;
        }
        SURFACE_CACHE.put(state, surface);
        return surface;
    }

    /** Top of the block's collision shape in world coordinates. */
    public static double surfaceTop(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Double cached = TOP_CACHE.get(state);
        if (cached == null) {
            cached = state.getCollisionShape(level, pos).max(Direction.Axis.Y);
            TOP_CACHE.put(state, cached);
        }
        return pos.getY() + cached;
    }

    /** The lane block under the horse (path or ramp), or {@code null}. */
    public static @Nullable BlockPos pathUnder(AbstractHorse horse) {
        Level level = horse.level();
        double y = horse.getY() - 0.2D;
        double forwardX = -Math.sin(Math.toRadians(horse.getYRot()));
        double forwardZ = Math.cos(Math.toRadians(horse.getYRot()));

        for (double sample : SAMPLES) {
            BlockPos pos = BlockPos.containing(
                    horse.getX() + forwardX * sample, y, horse.getZ() + forwardZ * sample);
            if (surfaceAt(level, pos) != Surface.NONE) {
                return pos;
            }
            if (surfaceAt(level, pos.below()) != Surface.NONE) {
                return pos.below();
            }
        }
        return null;
    }

    /** Closest lane block within {@code radius} (used for a few ticks after a corner). */
    public static @Nullable BlockPos nearestPath(AbstractHorse horse, int radius) {
        Level level = horse.level();
        BlockPos center = horse.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (surfaceAt(level, pos) == Surface.NONE) {
                        continue;
                    }
                    double distance = pos.distSqr(center);
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }
}
