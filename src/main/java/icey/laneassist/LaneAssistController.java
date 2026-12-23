package icey.laneassist;

import icy.betterhorses.net.BhHorseKind;
import icy.betterhorses.net.IHorseData;
import icy.betterhorses.net.client.HorseGearController;
import icey.laneassist.path.LaneFollower;
import icey.laneassist.path.LanePath;
import icey.laneassist.path.PathProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Client-side lane assist state machine.
 *
 * <p>Armed with a keybind; engages automatically while the horse is cruising
 * (a gait gear is selected) on path blocks. The mixin asks {@link #steerYaw}
 * for a yaw override every time the horse's ridden rotation is computed.</p>
 */
public final class LaneAssistController {

    public static final LaneAssistController INSTANCE = new LaneAssistController();

    private static final int NO_HORSE = Integer.MIN_VALUE;

    private int horseId = NO_HORSE;
    private boolean armed;
    private boolean engaged;
    private boolean hasSteerYaw;
    private float steerYaw;
    private int graceTicks;

    // Corner gear management: how many gait steps we shifted down and expect to restore.
    private int cornerShiftDown;
    private int cornerTicks;
    private int straightTicks;
    private int shiftCooldown;
    private int expectedGait = -1;

    // Intersection hold: stopped at a junction waiting for the rider to pick a road.
    private boolean intersectionHold;
    private int holdTicks;
    private int holdShiftDown;
    private int holdExpectedGait = -1;
    private long ignoreJunctionUntil;

    private LaneAssistController() {}

    /** Yaw override for the mixin, or {@code null} when lane assist is not steering. */
    public @Nullable Float steerYaw(AbstractHorse horse) {
        if (!engaged || horse.getId() != horseId || !hasSteerYaw) {
            return null;
        }
        return steerYaw;
    }

    public void tick(Minecraft mc) {
        boolean toggled = false;
        while (IceysHorseLaneAssistClient.LANE_KEY.consumeClick()) {
            toggled = true;
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        Level level = mc.level;

        Entity vehicle = player.getControlledVehicle();
        if (!(vehicle instanceof AbstractHorse horse) || !BhHorseKind.managed(horse)
                || horse.getControllingPassenger() != player) {
            reset();
            return;
        }

        if (horse.getId() != horseId) {
            horseId = horse.getId();
            armed = false;
            engaged = false;
            hasSteerYaw = false;
            graceTicks = 0;
            cornerShiftDown = 0;
            cornerTicks = 0;
            straightTicks = 0;
            shiftCooldown = 0;
            expectedGait = -1;
            intersectionHold = false;
            holdTicks = 0;
            holdShiftDown = 0;
            holdExpectedGait = -1;
        }

        IHorseData data = IHorseData.of(horse);
        LaneAssistConfig.Data cfg = LaneAssistConfig.get();

        if (toggled) {
            armed = !armed;
            if (armed) {
                message(mc, "message.iceys-horse-lane-assist.armed");
            } else {
                restoreCornerGears(horse);
                endHold(horse, data);
                message(mc, "message.iceys-horse-lane-assist.disarmed");
            }
        }

        boolean braking = player.zza < 0.0F;
        if (mc.gui.screen() != null || data.bh_isFreeLook() || braking) {
            disengage(horse);
            return;
        }

        // The rider changed gait by hand: stop managing it.
        if (cornerShiftDown > 0 && expectedGait >= 0 && data.bh_getGaitGear() != expectedGait) {
            cornerShiftDown = 0;
            expectedGait = -1;
        }
        if (holdShiftDown > 0 && holdExpectedGait >= 0 && data.bh_getGaitGear() != holdExpectedGait) {
            holdShiftDown = 0;
            holdExpectedGait = -1;
        }

        BlockPos path = PathProbe.pathUnder(horse);
        if (path != null) {
            graceTicks = cfg.pathGraceTicks;
        } else if (graceTicks > 0) {
            graceTicks--;
        }

        boolean cruise = data.bh_getGaitGear() > 0;
        boolean ready = armed && (!cfg.requireCruise || cruise || intersectionHold) && graceTicks > 0;
        if (!ready) {
            boolean wasEngaged = engaged;
            disengage(horse);
            if (wasEngaged) {
                message(mc, "message.iceys-horse-lane-assist.lost");
            }
            return;
        }

        BlockPos start = path != null ? path : PathProbe.nearestPath(horse, 3);
        if (start == null) {
            disengage(horse);
            return;
        }

        LanePath.PathView view = new LanePath.PathView() {
            @Override
            public boolean isPath(LanePath.GridPos pos) {
                return PathProbe.surfaceAt(level, block(pos)) == PathProbe.Surface.PATH;
            }

            @Override
            public boolean isRamp(LanePath.GridPos pos) {
                return PathProbe.surfaceAt(level, block(pos)) == PathProbe.Surface.RAMP;
            }

            @Override
            public double surfaceTop(LanePath.GridPos pos) {
                return PathProbe.surfaceTop(level, block(pos));
            }
        };
        LanePath.GridPos gridStart = new LanePath.GridPos(start.getX(), start.getY(), start.getZ());
        LanePath.TraceResult trace = LanePath.trace(view, gridStart, horse.getYRot(),
                new LanePath.TraceOptions(cfg.scanLengthBlocks, cfg.gapBridgeBlocks,
                        cfg.rampBudgetBlocks, cfg.maxStepUp, cfg.maxStepDown,
                        cfg.continuityProbeBlocks, cfg.continuityWeight,
                        cfg.straightnessWeight, cfg.ambiguityMargin));
        List<LanePath.GridPos> chain = trace.chain();
        if (chain.size() < 2) {
            disengage(horse);
            return;
        }

        LanePath.Junction junction = trace.junction();
        boolean junctionNear = junction != null
                && junction.chainIndex() <= cfg.intersectionLookaheadBlocks;
        if (cfg.intersectionHold && junctionNear && junction.ambiguous()
                && level.getGameTime() >= ignoreJunctionUntil) {
            if (!intersectionHold) {
                beginHold(horse, data);
            }
            intersectionHold = true;
            holdTicks++;
            engaged = true;
            hasSteerYaw = true;
            // Turn the horse toward the rider's view so they can pick a road.
            steerYaw = LaneFollower.approachYaw(horse.getYRot(), player.getYRot(), 8.0F);
            if (holdTicks == 1 || holdTicks % 20 == 0) {
                message(mc, "message.iceys-horse-lane-assist.intersection");
            }
            boolean chose = branchAligned(junction, player.getYRot(), (float) cfg.intersectionAlignDegrees)
                    && branchAligned(junction, horse.getYRot(), (float) cfg.intersectionAlignDegrees);
            if (chose || player.zza != 0.0F || holdTicks > cfg.intersectionTimeoutTicks) {
                endHold(horse, data);
                ignoreJunctionUntil = level.getGameTime() + 40L;
            }
            return;
        }
        if (intersectionHold) {
            endHold(horse, data);
        }

        int gait = data.bh_getGaitGear();
        int lookahead = Math.max(2, cfg.lookaheadBlocks + Math.max(0, gait - 2));
        LanePath.Point target = LanePath.corridorCenter(view, chain, lookahead);
        double targetDx = target.x() - horse.getX();
        double targetDz = target.z() - horse.getZ();
        float desired = targetDx * targetDx + targetDz * targetDz < 0.25D
                ? horse.getYRot()
                : LaneFollower.desiredYaw(horse.getX(), horse.getZ(), target.x(), target.z());
        float maxStep = LaneFollower.maxTurnPerTick(gait);
        boolean wasEngaged = engaged;
        steerYaw = LaneFollower.approachYaw(horse.getYRot(), desired, maxStep);
        hasSteerYaw = true;
        engaged = true;
        if (!wasEngaged) {
            message(mc, "message.iceys-horse-lane-assist.locked");
        }

        float error = Math.abs(LaneFollower.wrapDegrees(desired - horse.getYRot()));
        updateCornerGears(mc, horse, data, cfg, error);

        if (cfg.debugLog && level.getGameTime() % 20L == 0L) {
            IceysHorseLaneAssist.LOGGER.info(
                    "[lane] gait={} chain={} start={} target=({}, {}) yaw={} desired={} error={} junction={}",
                    gait, chain.size(), start.toShortString(),
                    String.format("%.1f", target.x()), String.format("%.1f", target.z()),
                    String.format("%.1f", horse.getYRot()), String.format("%.1f", desired),
                    String.format("%.1f", error),
                    junction == null ? "none" : junction.ambiguous() ? "ambiguous@" + junction.chainIndex() : "clear");
        }

        if (cfg.debugParticles) {
            debugParticles(mc, chain, target, horse.getY());
        }
    }

    private void beginHold(AbstractHorse horse, IHorseData data) {
        if (cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        holdTicks = 0;
        holdShiftDown = 0;
        holdExpectedGait = -1;
        int safety = 0;
        while (data.bh_getGaitGear() > 0 && safety++ <= 8) {
            HorseGearController.INSTANCE.shift(horse, -1);
            holdShiftDown++;
        }
        holdExpectedGait = data.bh_getGaitGear();
    }

    private void endHold(AbstractHorse horse, IHorseData data) {
        if (!intersectionHold) {
            return;
        }
        intersectionHold = false;
        int shifts = holdShiftDown;
        holdShiftDown = 0;
        if (shifts > 0 && (holdExpectedGait < 0 || data.bh_getGaitGear() == holdExpectedGait)) {
            for (int i = 0; i < shifts; i++) {
                HorseGearController.INSTANCE.shift(horse, 1);
            }
        }
        holdExpectedGait = -1;
        holdTicks = 0;
    }

    private static boolean branchAligned(LanePath.Junction junction, float yaw, float tolerance) {
        for (LanePath.Branch branch : junction.branches()) {
            if (Math.abs(LaneFollower.wrapDegrees(branch.yaw() - yaw)) <= tolerance) {
                return true;
            }
        }
        return false;
    }

    /**
     * Through sharp bends the gait is shifted down so the fixed gear speeds stay
     * ridable, then restored once the path straightens out.
     */
    private void updateCornerGears(Minecraft mc, AbstractHorse horse, IHorseData data,
                                   LaneAssistConfig.Data cfg, float error) {
        if (shiftCooldown > 0) {
            shiftCooldown--;
        }
        if (!cfg.cornerGearDown || data.bh_getGaitGear() <= 0) {
            return;
        }

        if (error > cfg.cornerGearDownAngle) {
            cornerTicks++;
            straightTicks = 0;
            if (cornerTicks >= 4 && shiftCooldown == 0
                    && cornerShiftDown < 2 && data.bh_getGaitGear() > icy.betterhorses.net.BhGears.WALK_GEAR) {
                HorseGearController.INSTANCE.shift(horse, -1);
                cornerShiftDown++;
                shiftCooldown = cfg.cornerShiftCooldownTicks;
                expectedGait = data.bh_getGaitGear();
                gaitMessage(mc, expectedGait);
            }
        } else if (error < cfg.cornerStraightenAngle) {
            straightTicks++;
            cornerTicks = 0;
            if (straightTicks >= cfg.cornerRestoreTicks
                    && shiftCooldown == 0 && cornerShiftDown > 0) {
                HorseGearController.INSTANCE.shift(horse, 1);
                cornerShiftDown--;
                shiftCooldown = cfg.cornerShiftCooldownTicks;
                expectedGait = data.bh_getGaitGear();
                gaitMessage(mc, expectedGait);
                straightTicks = 0;
            }
        }
    }

    private void restoreCornerGears(AbstractHorse horse) {
        int shifts = cornerShiftDown;
        cornerShiftDown = 0;
        expectedGait = -1;
        for (int i = 0; i < shifts; i++) {
            HorseGearController.INSTANCE.shift(horse, 1);
        }
    }

    private void disengage(AbstractHorse horse) {
        if (intersectionHold) {
            endHold(horse, IHorseData.of(horse));
        }
        if (engaged && cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        engaged = false;
        hasSteerYaw = false;
        cornerTicks = 0;
        straightTicks = 0;
    }

    private void reset() {
        horseId = NO_HORSE;
        armed = false;
        engaged = false;
        hasSteerYaw = false;
        graceTicks = 0;
        cornerShiftDown = 0;
        cornerTicks = 0;
        straightTicks = 0;
        shiftCooldown = 0;
        expectedGait = -1;
        intersectionHold = false;
        holdTicks = 0;
        holdShiftDown = 0;
        holdExpectedGait = -1;
    }

    private void debugParticles(Minecraft mc, List<LanePath.GridPos> chain,
                                LanePath.Point target, double horseY) {
        if (mc.level == null) {
            return;
        }
        for (int i = 0; i < chain.size(); i += 2) {
            LanePath.GridPos pos = chain.get(i);
            mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER,
                    pos.centerX(), pos.y() + 1.0D, pos.centerZ(), 0.0D, 0.0D, 0.0D);
        }
        mc.level.addParticle(ParticleTypes.END_ROD,
                target.x(), horseY + 1.2D, target.z(), 0.0D, 0.0D, 0.0D);
    }

    private static BlockPos block(LanePath.GridPos pos) {
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }

    private static void message(Minecraft mc, String key) {
        if (!LaneAssistConfig.get().showMessages) {
            return;
        }
        mc.gui.chatListener().handleOverlay(Component.translatable(key));
    }

    private static void gaitMessage(Minecraft mc, int gear) {
        if (!LaneAssistConfig.get().showMessages) {
            return;
        }
        String gait = switch (gear) {
            case 1 -> "walk";
            case 2 -> "trot";
            case 3 -> "canter";
            case 4 -> "gallop";
            default -> "halt";
        };
        mc.gui.chatListener().handleOverlay(
                Component.translatable("message.icys-better-horses.gait." + gait));
    }
}
