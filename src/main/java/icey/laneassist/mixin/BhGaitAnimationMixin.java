package icey.laneassist.mixin;

import icy.betterhorses.net.BhGears;
import icy.betterhorses.net.BhHorseKind;
import icy.betterhorses.net.IHorseData;
import icy.betterhorses.net.client.render.BhEquineGait;
import icy.betterhorses.net.client.render.BhHorseRenderState;
import icey.laneassist.GaitPolicy;
import icey.laneassist.LaneAssistConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Makes the walk-cycle animation match the capped manual speed. While the
 * rider holds W/A/S/D, Better Horses passes the applied gear through as 0 and
 * the animation falls back to speed-derived gait weights (a gallop cycle even
 * at a trot-capped speed). When the manual speed cap is on, the render state's
 * gear is restored to the last selected gait gear - the same gear the speed
 * cap uses - so the animation, like the speed, stays at that gear.
 *
 * <p>Injected just before {@code sense(...)} in {@code advanceFor}, after
 * Better Horses has copied the applied gear into the render state and before
 * the gait weights are advanced. {@code require = 0} so a Better Horses
 * update degrades quietly.</p>
 */
@Mixin(BhEquineGait.class)
public abstract class BhGaitAnimationMixin {

    @Inject(method = "advanceFor(Lnet/minecraft/world/entity/Entity;"
            + "Licy/betterhorses/net/client/render/BhHorseRenderState;)V",
            at = @At(value = "INVOKE",
                    target = "Licy/betterhorses/net/client/render/BhEquineGait;->sense("
                            + "Lnet/minecraft/world/entity/Entity;"
                            + "Licy/betterhorses/net/client/render/BhHorseRenderState;)V"),
            require = 0)
    // Static because advanceFor is a static method; Mixin requires matching modifiers.
    private static void laneAssist$matchAnimationToCappedSpeed(Entity entity, BhHorseRenderState state,
                                                              CallbackInfo ci) {
        if (state.gear > 0 || !(entity instanceof AbstractHorse horse) || !BhHorseKind.managed(horse)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || horse.getControllingPassenger() != mc.player) {
            return;
        }
        int gear = GaitPolicy.manualSpeedCapGear(LaneAssistConfig.get().capManualSpeedToGear,
                IHorseData.of(horse).bh_getGaitGear(), BhGears.TOP_GEAR);
        if (gear > 0) {
            state.gear = gear;
        }
    }
}
