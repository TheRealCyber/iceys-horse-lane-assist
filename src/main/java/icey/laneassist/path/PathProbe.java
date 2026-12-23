package icey.laneassist.path;

import icey.laneassist.IceysHorseLaneAssist;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    private PathProbe() {}

    public static Surface surfaceAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // dirt_path is checked directly as well: on a multiplayer server the
        // client-side mod's block tag is not sent to the client by the server.
        if (state.is(Blocks.DIRT_PATH) || state.is(PATH_BLOCKS)) {
            return Surface.PATH;
        }
        if (state.getBlock() instanceof SlabBlock || state.getBlock() instanceof StairBlock) {
            return Surface.RAMP;
        }
        return Surface.NONE;
    }

    /** Top of the block's collision shape in world coordinates. */
    public static double surfaceTop(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return pos.getY() + state.getCollisionShape(level, pos).max(Direction.Axis.Y);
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
