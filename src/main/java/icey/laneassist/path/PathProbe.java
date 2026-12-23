package icey.laneassist.path;

import icey.laneassist.IceysHorseLaneAssist;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the path block(s) under a horse. A horse is wider than a single path
 * block, so several points along its body are sampled instead of just one.
 */
public final class PathProbe {

    public static final TagKey<Block> PATH_BLOCKS = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath(IceysHorseLaneAssist.MOD_ID, "path_blocks"));

    private static final double[] SAMPLES = {0.0D, 0.6D, -0.6D};

    private PathProbe() {}

    public static boolean isPath(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        // dirt_path is checked directly as well: on a multiplayer server the
        // client-side mod's block tag is not sent to the client by the server.
        return state.is(Blocks.DIRT_PATH) || state.is(PATH_BLOCKS);
    }

    /** The path block under the horse, or {@code null} when it is not on a path. */
    public static @Nullable BlockPos pathUnder(AbstractHorse horse) {
        Level level = horse.level();
        double y = horse.getY() - 0.2D;
        double forwardX = -Math.sin(Math.toRadians(horse.getYRot()));
        double forwardZ = Math.cos(Math.toRadians(horse.getYRot()));

        for (double sample : SAMPLES) {
            BlockPos pos = BlockPos.containing(
                    horse.getX() + forwardX * sample, y, horse.getZ() + forwardZ * sample);
            if (isPath(level, pos)) {
                return pos;
            }
            if (isPath(level, pos.below())) {
                return pos.below();
            }
        }
        return null;
    }

    /** Closest path block within {@code radius} (used for a few ticks after a corner). */
    public static @Nullable BlockPos nearestPath(AbstractHorse horse, int radius) {
        Level level = horse.level();
        BlockPos center = horse.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!isPath(level, pos)) {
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
