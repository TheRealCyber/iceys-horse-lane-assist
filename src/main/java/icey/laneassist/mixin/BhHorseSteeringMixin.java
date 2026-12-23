package icey.laneassist.mixin;

import icey.laneassist.IceysHorseLaneAssist;
import icey.laneassist.LaneAssistController;
import icy.betterhorses.net.BhHorseSteering;
import icy.betterhorses.net.IHorseData;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Takes over the horse's ridden rotation while lane assist is steering.
 * Injecting into BhHorseSteering.riddenRotation (rather than into
 * AbstractHorse.getRiddenRotation) means we run inside Icy's own rotation
 * logic, so free look and the rest of its steering rules keep working.
 *
 * <p>{@code require = 0}: if a future Icy's Better Horses renames this method,
 * lane assist simply stops steering instead of crashing the game.</p>
 */
@Mixin(BhHorseSteering.class)
public abstract class BhHorseSteeringMixin {

    @Unique private static boolean laneAssist$hooked;
    @Unique private static boolean laneAssist$steered;

    @Inject(method = "riddenRotation", at = @At("HEAD"), cancellable = true, require = 0)
    private static void laneAssist$overrideRotation(AbstractHorse horse, IHorseData data, Player player,
                                                   CallbackInfoReturnable<Vec2> cir) {
        if (!laneAssist$hooked) {
            laneAssist$hooked = true;
            IceysHorseLaneAssist.LOGGER.info("[lane] steering hook is active");
        }
        if (!horse.level().isClientSide() || data.bh_isFreeLook()) {
            return;
        }
        Float yaw = LaneAssistController.INSTANCE.steerYaw(horse);
        if (yaw != null) {
            if (!laneAssist$steered) {
                laneAssist$steered = true;
                IceysHorseLaneAssist.LOGGER.info("[lane] first steering override: yaw={}", yaw);
            }
            cir.setReturnValue(new Vec2(0.0F, yaw));
        }
    }
}
