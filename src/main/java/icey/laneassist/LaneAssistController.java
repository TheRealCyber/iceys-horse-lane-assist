package icey.laneassist;

import icy.betterhorses.net.BhGears;
import icy.betterhorses.net.BhHorseKind;
import icy.betterhorses.net.IHorseData;
import icy.betterhorses.net.client.HorseGearController;
import icey.laneassist.path.IntersectionScanner;
import icey.laneassist.path.LaneFollower;
import icey.laneassist.path.LanePath;
import icey.laneassist.path.ManualPathPolicy;
import icey.laneassist.path.PathProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side lane assist state machine.
 *
 * <p>Cruise follows the lane. Real junctions are handed to
 * {@link IntersectionScanner}: the horse slows to walk, commits to the longest
 * road when there is a clear winner, or - when the roads stay tied - keeps
 * walking in manual mode so the rider can steer onto a road; lane assist snaps
 * back on as soon as it picks the lane up again.</p>
 *
 * <p>With Dangerous Mode off, lane assist never allows the top gear (gallop):
 * it drops the horse to canter and shows a short message instead.</p>
 */
public final class LaneAssistController {

    public static final LaneAssistController INSTANCE = new LaneAssistController();

    private static final int NO_HORSE = Integer.MIN_VALUE;
    private static final int WALK_GEAR = 1;
    /** How close (blocks) the horse walks to a doubtful junction before handing steering over. */
    private static final double STOP_DISTANCE = 2.5D;
    /** How far from a scanned junction the remember-junction key still applies. */
    private static final double JUNCTION_REMEMBER_RANGE = 32.0D;

    private enum Phase { NONE, APPROACH, COMMITTED, MANUAL }

    private int horseId = NO_HORSE;
    private boolean armed;
    private boolean engaged;
    private boolean hasSteerYaw;
    private float steerYaw;
    private int graceTicks;

    // Corner gear management.
    private int cornerShiftDown;
    private int cornerTicks;
    private int straightTicks;
    private int shiftCooldown;
    private int expectedGait = -1;

    // Intersection handling.
    private Phase phase = Phase.NONE;
    private IntersectionScanner.Scan activeScan;
    private IntersectionScanner.Scan approachScan;
    private LanePath.GridPos approachJunction;
    private IntersectionScanner.Junction manualJunction;
    private int resumeGear = -1;
    private int approachGear = -1;
    private int walkTicks;
    private double resolvedX;
    private double resolvedZ;
    private boolean hasResolved;
    private boolean suppressLockedMessage;

    // Rider manual control and diagnostics.
    private boolean riderControl;
    private IntersectionScanner.Scan lastSeenScan;
    private String lastScanLine;

    // Stuck detection.
    private double lastMoveX;
    private double lastMoveZ;
    private int stillTicks;

    private LaneAssistController() {}

    /** Yaw override for the mixin, or {@code null} when lane assist is not steering. */
    public @Nullable Float steerYaw(AbstractHorse horse) {
        if (!engaged || phase == Phase.MANUAL || horse.getId() != horseId || !hasSteerYaw) {
            return null;
        }
        return steerYaw;
    }

    public boolean isArmed() {
        return armed;
    }

    public boolean isManualMode() {
        return phase == Phase.MANUAL;
    }

    /** True while steering was handed back to the rider by pressing W/A/S/D. */
    public boolean isRiderControl() {
        return riderControl;
    }

    /** True while lane assist is actively steering along the lane (HUD "Active"). */
    public boolean isSteering() {
        return engaged && phase != Phase.MANUAL && hasSteerYaw;
    }

    /** Most recent junction scan, for the saved-junctions screen. */
    public @Nullable IntersectionScanner.Scan lastSeenScan() {
        return lastSeenScan;
    }

    /** Last junction scan line, even when debug logging is off (for the settings screen). */
    public @Nullable String lastScanLine() {
        return lastScanLine;
    }

    public void tick(Minecraft mc) {
        boolean toggled = false;
        while (IceysHorseLaneAssistClient.LANE_KEY.consumeClick()) {
            toggled = true;
        }
        boolean rememberPressed = false;
        while (IceysHorseLaneAssistClient.MEMORY_KEY.consumeClick()) {
            rememberPressed = true;
        }
        // Keys typed into an open screen (chat, inventory, ...) must not toggle
        // or remember anything. When both keys share one physical key the
        // toggle wins, so disarming never also tries to remember a junction.
        if (mc.gui.screen() != null) {
            toggled = false;
            rememberPressed = false;
        } else if (IceysHorseLaneAssistClient.LANE_KEY.same(IceysHorseLaneAssistClient.MEMORY_KEY)) {
            rememberPressed = false;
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
            reset();
            horseId = horse.getId();
            lastMoveX = horse.getX();
            lastMoveZ = horse.getZ();
        }

        IHorseData data = IHorseData.of(horse);
        LaneAssistConfig.Data cfg = LaneAssistConfig.get();

        drawJunctionMarkers(mc, horse, cfg, level);

        if (toggled) {
            if (armed) {
                log("DISARM horse={} phase={} gait={}", horseId, phase, data.bh_getGaitGear());
                disengage(horse, data, "toggle", true);
                armed = false;
                message(mc, "message.iceys-horse-lane-assist.disarmed");
            } else {
                armed = true;
                message(mc, "message.iceys-horse-lane-assist.armed");
                log("ARM horse={}", horseId);
            }
        }

        if (rememberPressed && mc.gui.screen() == null) {
            rememberJunction(mc, horse, cfg, level);
        }

        // Dangerous Mode off: gallop (top gear) is never allowed while lane
        // assist is armed. Drop one gear and tell the rider once per attempt.
        if (GaitPolicy.mustDropFromTopGear(armed, cfg.dangerousMode, data.bh_getGaitGear(),
                BhGears.TOP_GEAR)) {
            int before = data.bh_getGaitGear();
            int guard = 0;
            while (data.bh_getGaitGear() > GaitPolicy.maxAllowedGear(cfg.dangerousMode, BhGears.TOP_GEAR)
                    && guard++ < 8) {
                HorseGearController.INSTANCE.shift(horse, -1);
            }
            log("MAX_SPEED blocked with Dangerous Mode off fromGear={} toGear={}", before,
                    data.bh_getGaitGear());
            message(mc, "message.iceys-horse-lane-assist.max_speed_blocked");
        }

        if (phase == Phase.MANUAL) {
            tickManual(mc, horse, data, cfg, level);
            return;
        }

        // Pressing any movement key hands control back to the rider immediately.
        // Releasing the keys lets armed lane assist pick the path up again.
        // Chat and the player inventory are passive screens: lane following
        // simply continues while they are open (typed keys are ignored above).
        boolean passiveScreen = isPassiveScreen(mc);
        boolean manuallyRiding = mc.gui.screen() == null && manualInputDown(mc);
        if ((mc.gui.screen() != null && !passiveScreen) || data.bh_isFreeLook() || manuallyRiding) {
            if (manuallyRiding) {
                boolean wasActive = engaged || phase != Phase.NONE;
                boolean wasRiderControl = riderControl;
                boolean announce = wasActive && !wasRiderControl;
                if (phase == Phase.COMMITTED && activeScan != null) {
                    markResolved(activeScan.junction().at());
                } else if (phase == Phase.APPROACH && approachJunction != null) {
                    markResolved(approachJunction);
                }
                disengage(horse, data, "manual input", true);
                if (wasActive || wasRiderControl) {
                    riderControl = true;
                }
                if (announce) {
                    message(mc, "message.iceys-horse-lane-assist.manual_control");
                }
            } else {
                disengage(horse, data, "screen/free-look", true);
            }
            return;
        }

        if (cornerShiftDown > 0 && expectedGait >= 0 && data.bh_getGaitGear() != expectedGait) {
            cornerShiftDown = 0;
            expectedGait = -1;
        }
        if ((phase == Phase.APPROACH || phase == Phase.COMMITTED)
                && approachGear >= 0 && data.bh_getGaitGear() != approachGear) {
            if (phase == Phase.COMMITTED && activeScan != null) {
                markResolved(activeScan.junction().at());
            } else if (phase == Phase.APPROACH && approachJunction != null) {
                markResolved(approachJunction);
            }
            log("{} end reason=rider gear change gait={}", phase, data.bh_getGaitGear());
            disengage(horse, data, "rider gear change", false);
            return;
        }

        BlockPos path = PathProbe.pathUnder(horse);
        if (path != null) {
            graceTicks = cfg.pathGraceTicks;
        } else if (graceTicks > 0) {
            graceTicks--;
        }
        boolean cruise = data.bh_getGaitGear() > 0;
        boolean ready = armed && (!cfg.requireCruise || cruise) && graceTicks > 0;
        if (!ready) {
            boolean wasEngaged = engaged;
            disengage(horse, data, path == null ? "path lost" : "not cruising", true);
            if (wasEngaged) {
                message(mc, "message.iceys-horse-lane-assist.lost");
            }
            return;
        }

        BlockPos start = path != null ? path : PathProbe.nearestPath(horse, 3);
        if (start == null) {
            disengage(horse, data, "no lane nearby", true);
            return;
        }
        LanePath.PathView view = view(level);
        List<LanePath.GridPos> chain = LanePath.trace(view, grid(start), horse.getYRot(),
                traceOptions(cfg)).chain();
        if (chain.size() < 2) {
            disengage(horse, data, "no chain", true);
            return;
        }

        if (phase == Phase.NONE && cfg.intersectionsEnabled) {
            double resolveRadius = cfg.intersectionClearBlocks + 3.0D;
            if (hasResolved && horizontalDistance(horse.getX(), horse.getZ(), resolvedX, resolvedZ) >= resolveRadius) {
                hasResolved = false;
            }
            // Junction detection is the expensive part: evaluate four times a
            // second instead of every tick. Approach distance leaves plenty of
            // time to slow down at any gait.
            if (level.getGameTime() % 4L == 0L) {
                IntersectionScanner.Options options = scannerOptions(cfg);
                IntersectionScanner.Scan scan = IntersectionScanner.scan(view, chain, horse.getYRot(),
                        cfg.intersectionApproachBlocks, options);
                if (scan != null) {
                    lastSeenScan = scan;
                }
                boolean oldJunction = scan != null && hasResolved
                        && horizontalDistance(scan.junction().at().centerX(), scan.junction().at().centerZ(),
                        resolvedX, resolvedZ) < resolveRadius;
                if (scan != null && !oldJunction) {
                    scan = applyJunctionMemory(level, scan, chain, horse.getYRot());
                    logScan(scan, horse);
                    if (scan.ambiguous()) {
                        startApproach(horse, data, scan);
                    } else {
                        beginCommit(horse, data, scan);
                    }
                }
            }
        }

        int gait = data.bh_getGaitGear();
        int lookahead = Math.max(2, cfg.lookaheadBlocks + Math.max(0, gait - 2));
        LanePath.Point target = phase == Phase.COMMITTED
                ? committedTarget(view, chain, horse, activeScan, lookahead, cfg)
                : LanePath.corridorCenter(view, chain, lookahead);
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
            riderControl = false;
            if (suppressLockedMessage) {
                suppressLockedMessage = false;
            } else {
                message(mc, "message.iceys-horse-lane-assist.locked");
            }
            log("ENGAGE horse={} gait={} path={} chain={}", horseId, gait, start.toShortString(), chain.size());
            lastMoveX = horse.getX();
            lastMoveZ = horse.getZ();
            stillTicks = 0;
        }

        float error = Math.abs(LaneFollower.wrapDegrees(desired - horse.getYRot()));
        if (phase == Phase.APPROACH) {
            tickApproach(mc, horse, data, cfg, level, view, chain);
            if (phase == Phase.MANUAL) {
                return;
            }
        }
        if (phase == Phase.COMMITTED) {
            walkTicks++;
            IntersectionScanner.Junction junction = activeScan.junction();
            double fromJunction = horizontalDistance(horse.getX(), horse.getZ(),
                    junction.at().centerX(), junction.at().centerZ());
            if (fromJunction >= cfg.intersectionClearBlocks && walkTicks >= 10) {
                log("COMMIT clear at={} ticks={} fromJunction={}", shortPos(junction.at()), walkTicks, fmt(fromJunction));
                markResolved(junction.at());
                shiftTo(horse, data, resumeGear);
                log("COMMIT resume gear={}", data.bh_getGaitGear());
                phase = Phase.NONE;
                activeScan = null;
                approachGear = -1;
                resumeGear = -1;
                walkTicks = 0;
                gait = data.bh_getGaitGear();
            }
        } else if (phase == Phase.NONE) {
            updateCornerGears(mc, horse, data, cfg, error);
        }

        double movedX = horse.getX() - lastMoveX;
        double movedZ = horse.getZ() - lastMoveZ;
        if (movedX * movedX + movedZ * movedZ > 0.25D) {
            lastMoveX = horse.getX();
            lastMoveZ = horse.getZ();
            stillTicks = 0;
        } else if (++stillTicks > cfg.stuckReleaseTicks) {
            log("RELEASE stuck horse={} at={}", horseId, horse.blockPosition().toShortString());
            message(mc, "message.iceys-horse-lane-assist.stuck");
            disengage(horse, data, "stuck", true);
            return;
        }

        if (cfg.debugLog && level.getGameTime() % 20L == 0L) {
            LanePath.GridPos aim = chain.get(Math.min(lookahead, chain.size() - 1));
            log("RUN phase={} gait={} path={} chain={} aim={} target=({}, {}) yaw={} desired={} err={} resolved={}",
                    phase, gait, start.toShortString(), chain.size(), shortPos(aim),
                    fmt(target.x()), fmt(target.z()), fmt(horse.getYRot()), fmt(desired), fmt(error), hasResolved);
            if (phase == Phase.COMMITTED && activeScan != null) {
                log("  COMMIT at={} chosenYaw={} length={} reason={}", shortPos(activeScan.junction().at()),
                        fmt(activeScan.chosen().yaw()), activeScan.chosen().length(), activeScan.reason());
            }
        }
        if (cfg.debugParticles) {
            debugParticles(mc, chain, target, horse.getY());
        }
    }

    private void enterManual(Minecraft mc, AbstractHorse horse, IHorseData data, IntersectionScanner.Scan scan) {
        if (cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        if (phase == Phase.NONE || resumeGear < 0) {
            resumeGear = data.bh_getGaitGear();
        }
        // Keep rolling at the lowest moving gear: the rider steers, lane assist
        // lets go of the reins, and takes them back as soon as a lane is caught.
        if (data.bh_getGaitGear() != WALK_GEAR) {
            shiftTo(horse, data, WALK_GEAR);
        }
        phase = Phase.MANUAL;
        manualJunction = scan.junction();
        activeScan = null;
        approachScan = null;
        approachJunction = null;
        approachGear = -1;
        engaged = false;
        hasSteerYaw = false;
        cornerShiftDown = 0;
        cornerTicks = 0;
        straightTicks = 0;
        stillTicks = 0;
        expectedGait = -1;
        message(mc, "message.iceys-horse-lane-assist.manual_mode");
        log("MANUAL begin at={} fromGear={} manualGear={} horse=({}, {}) dist={} reason={} arms={}",
                shortPos(scan.junction().at()), resumeGear, data.bh_getGaitGear(),
                fmt(horse.getX()), fmt(horse.getZ()),
                fmt(horizontalDistance(horse.getX(), horse.getZ(),
                        scan.junction().at().centerX(), scan.junction().at().centerZ())),
                scan.reason(), armSummary(scan.arms()));
    }

    /**
     * A junction is real but the longest road is not clear yet. Remember the
     * rider's gear, drop to walk and keep following the lane toward the
     * junction while rescanning; once it is close, steering is handed to the
     * rider at walk.
     */
    private void startApproach(AbstractHorse horse, IHorseData data, IntersectionScanner.Scan scan) {
        if (cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        resumeGear = data.bh_getGaitGear();
        approachGear = WALK_GEAR;
        shiftTo(horse, data, approachGear);
        phase = Phase.APPROACH;
        approachScan = scan;
        approachJunction = scan.junction().at();
        walkTicks = 0;
        log("APPROACH junction at={} fromGear={} slowGear={} horse=({}, {}) dist={} reason={} arms={}",
                shortPos(scan.junction().at()), resumeGear, data.bh_getGaitGear(),
                fmt(horse.getX()), fmt(horse.getZ()),
                fmt(horizontalDistance(horse.getX(), horse.getZ(),
                        scan.junction().at().centerX(), scan.junction().at().centerZ())),
                scan.reason(), armSummary(scan.arms()));
    }

    private void beginCommit(AbstractHorse horse, IHorseData data, IntersectionScanner.Scan scan) {
        if (cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        resumeGear = data.bh_getGaitGear();
        approachGear = WALK_GEAR;
        shiftTo(horse, data, approachGear);
        phase = Phase.COMMITTED;
        activeScan = scan;
        approachScan = null;
        approachJunction = null;
        walkTicks = 0;
        log("COMMIT junction at={} chainIndex={} fromGear={} slowGear={} chosenYaw={} length={} reason={} arms={}",
                shortPos(scan.junction().at()), scan.junction().chainIndex(), resumeGear,
                data.bh_getGaitGear(), fmt(scan.chosen().yaw()), scan.chosen().length(),
                scan.reason(), armSummary(scan.arms()));
    }

    private void tickApproach(Minecraft mc, AbstractHorse horse, IHorseData data,
                              LaneAssistConfig.Data cfg, Level level, LanePath.PathView view,
                              List<LanePath.GridPos> chain) {
        if (approachJunction == null) {
            phase = Phase.NONE;
            return;
        }
        // Rescan as the horse walks closer: unloaded chunks may have loaded or
        // the arm lengths may have become clearer. Every 12 ticks is plenty at
        // walk speed and keeps the expensive junction plans off most ticks
        // (rescanning every 4 ticks caused visible frame hitches on approach).
        if (level.getGameTime() % 12L == 0L) {
            IntersectionScanner.Scan scan = IntersectionScanner.scan(view, chain, horse.getYRot(),
                    cfg.intersectionApproachBlocks, scannerOptions(cfg));
            if (scan != null) {
                lastSeenScan = scan;
                double moved = horizontalDistance(scan.junction().at().centerX(),
                        scan.junction().at().centerZ(), approachJunction.centerX(), approachJunction.centerZ());
                if (moved <= 3.5D) {
                    scan = applyJunctionMemory(level, scan, chain, horse.getYRot());
                    if (!scan.ambiguous()) {
                        logScan(scan, horse);
                        log("APPROACH resolved while walking");
                        phase = Phase.COMMITTED;
                        activeScan = scan;
                        approachScan = null;
                        approachJunction = null;
                        walkTicks = 0;
                        log("COMMIT junction at={} chainIndex={} fromGear={} slowGear={} chosenYaw={} length={} reason={} arms={}",
                                shortPos(scan.junction().at()), scan.junction().chainIndex(), resumeGear,
                                data.bh_getGaitGear(), fmt(scan.chosen().yaw()), scan.chosen().length(),
                                scan.reason(), armSummary(scan.arms()));
                        return;
                    }
                    approachScan = scan;
                    approachJunction = scan.junction().at();
                }
            }
        }
        double distance = horizontalDistance(horse.getX(), horse.getZ(),
                approachJunction.centerX(), approachJunction.centerZ());
        if (distance <= STOP_DISTANCE && approachScan != null) {
            enterManual(mc, horse, data, approachScan);
        }
    }

    /**
     * Rolling manual mode: the horse keeps walking at gear 1 with steering left
     * to the rider. No prompt loop and no halting - as soon as the rider is
     * clear of the junction and heading down a lane, lane assist snaps back on
     * and restores the remembered gear.
     */
    private void tickManual(Minecraft mc, AbstractHorse horse, IHorseData data,
                            LaneAssistConfig.Data cfg, Level level) {
        if (manualJunction == null) {
            phase = Phase.NONE;
            return;
        }
        if (mc.gui.screen() != null && !isPassiveScreen(mc)) {
            return;
        }
        int gait = data.bh_getGaitGear();
        if (gait > WALK_GEAR) {
            // Gear 0 is Better Horses' pass-through (holding W/S, shifting down,
            // or closing a screen) and stays part of manual control. Picking a
            // real gait above walk is the rider taking over: leave it to them.
            log("MANUAL end reason=rider gear gait={}", gait);
            markResolved(manualJunction.at());
            disengage(horse, data, "rider gear in manual", false);
            return;
        }

        LanePath.GridPos at = manualJunction.at();
        double junctionX = at.centerX();
        double junctionZ = at.centerZ();
        double distance = horizontalDistance(horse.getX(), horse.getZ(), junctionX, junctionZ);
        double towardJunction = ManualPathPolicy.forwardDot(horse.getYRot(), horse.getX(), horse.getZ(),
                junctionX, junctionZ);

        boolean detected = false;
        int chainCells = 0;
        if (distance >= cfg.intersectionClearBlocks) {
            BlockPos start = PathProbe.pathUnder(horse);
            if (start != null) {
                LanePath.PathView view = view(level);
                chainCells = LanePath.trace(view, grid(start), horse.getYRot(), traceOptions(cfg)).chain().size();
                detected = ManualPathPolicy.usable(chainCells, cfg.manualPathMinBlocks, distance,
                        towardJunction, cfg.intersectionClearBlocks);
            }
        }

        if (detected) {
            int gear = Math.max(0, resumeGear);
            log("MANUAL resume at={} junction={} dist={} chain={} gear={}",
                    shortPos(horse.blockPosition()), shortPos(at), fmt(distance), chainCells, gear);
            message(mc, "message.iceys-horse-lane-assist.path_detected");
            markResolved(at);
            shiftTo(horse, data, gear);
            phase = Phase.NONE;
            manualJunction = null;
            resumeGear = -1;
            suppressLockedMessage = true;
            engaged = false;
            hasSteerYaw = false;
        }
    }

    private LanePath.Point committedTarget(LanePath.PathView view, List<LanePath.GridPos> chain,
                                           AbstractHorse horse, IntersectionScanner.Scan scan,
                                           int lookahead, LaneAssistConfig.Data cfg) {
        List<LanePath.GridPos> route = scan.chosen().route();
        int nearest = -1;
        double best = 4.0D;
        for (int i = 0; i < route.size(); i++) {
            LanePath.GridPos pos = route.get(i);
            double d = horizontalDistance(horse.getX(), horse.getZ(), pos.centerX(), pos.centerZ());
            if (d < best) {
                best = d;
                nearest = i;
            }
        }
        double toJunction = horizontalDistance(horse.getX(), horse.getZ(),
                scan.junction().at().centerX(), scan.junction().at().centerZ());
        if (nearest < 0 && toJunction > cfg.lookaheadBlocks + 1.5D) {
            return LanePath.corridorCenter(view, chain, lookahead);
        }
        int step = Math.max(2, Math.min(3, lookahead - 1));
        int index = Math.min(route.size() - 1, Math.max(0, nearest) + step);
        return LanePath.corridorCenter(view, route, index);
    }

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
            if (cornerTicks >= 4 && shiftCooldown == 0 && cornerShiftDown < 2
                    && data.bh_getGaitGear() > icy.betterhorses.net.BhGears.WALK_GEAR) {
                HorseGearController.INSTANCE.shift(horse, -1);
                cornerShiftDown++;
                shiftCooldown = cfg.cornerShiftCooldownTicks;
                expectedGait = data.bh_getGaitGear();
                log("CORNER gear down gait={} error={}", expectedGait, fmt(error));
                gaitMessage(mc, expectedGait);
            }
        } else if (error < cfg.cornerStraightenAngle) {
            straightTicks++;
            cornerTicks = 0;
            if (straightTicks >= cfg.cornerRestoreTicks && shiftCooldown == 0 && cornerShiftDown > 0) {
                HorseGearController.INSTANCE.shift(horse, 1);
                cornerShiftDown--;
                shiftCooldown = cfg.cornerShiftCooldownTicks;
                expectedGait = data.bh_getGaitGear();
                log("CORNER gear restore gait={}", expectedGait);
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

    /** Shift through Better Horses' own gear controller until the gait reaches {@code target}. */
    private void shiftTo(AbstractHorse horse, IHorseData data, int target) {
        int guard = 0;
        while (data.bh_getGaitGear() > target && guard++ < 12) {
            HorseGearController.INSTANCE.shift(horse, -1);
        }
        while (data.bh_getGaitGear() < target && guard++ < 24) {
            HorseGearController.INSTANCE.shift(horse, 1);
        }
    }

    private void disengage(AbstractHorse horse, IHorseData data, String reason, boolean restoreGear) {
        Phase before = phase;
        if (engaged || before != Phase.NONE) {
            log("RELEASE reason={} phase={} gait={}", reason, before, data.bh_getGaitGear());
        }
        if (before == Phase.COMMITTED || before == Phase.APPROACH || before == Phase.MANUAL) {
            if (restoreGear && resumeGear >= 0) {
                shiftTo(horse, data, resumeGear);
            }
            activeScan = null;
            approachScan = null;
            approachJunction = null;
            approachGear = -1;
            walkTicks = 0;
        } else if (restoreGear && engaged && cornerShiftDown > 0) {
            restoreCornerGears(horse);
        }
        phase = Phase.NONE;
        manualJunction = null;
        suppressLockedMessage = false;
        riderControl = false;
        engaged = false;
        hasSteerYaw = false;
        cornerShiftDown = 0;
        cornerTicks = 0;
        straightTicks = 0;
        stillTicks = 0;
        expectedGait = -1;
        resumeGear = -1;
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
        phase = Phase.NONE;
        activeScan = null;
        approachScan = null;
        approachJunction = null;
        manualJunction = null;
        resumeGear = -1;
        approachGear = -1;
        walkTicks = 0;
        hasResolved = false;
        resolvedX = 0.0D;
        resolvedZ = 0.0D;
        suppressLockedMessage = false;
        riderControl = false;
        lastSeenScan = null;
        stillTicks = 0;
    }

    private void markResolved(LanePath.GridPos pos) {
        hasResolved = true;
        resolvedX = pos.centerX();
        resolvedZ = pos.centerZ();
    }

    private void logScan(IntersectionScanner.Scan scan, AbstractHorse horse) {
        String line = String.format("[lane] SCAN junction=%s chainIndex=%d horse=(%s, %s) arms=%s outcome=%s reason=%s",
                shortPos(scan.junction().at()), scan.junction().chainIndex(),
                fmt(horse.getX()), fmt(horse.getZ()), armSummary(scan.arms()),
                scan.ambiguous() ? "MANUAL" : "PICK", scan.reason());
        lastScanLine = line;
        if (LaneAssistConfig.get().debugLog) {
            IceysHorseLaneAssist.LOGGER.info("{}", line);
        }
    }

    private static boolean manualInputDown(Minecraft mc) {
        return mc.options.keyUp.isDown() || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
    }

    /**
     * The key the rider pressed to remember the current/nearby junction.
     * First press saves it as "always go straight"; further presses cycle the
     * decision through the scanned arms' headings (and back to straight), so
     * the rider can pick exactly which road to take at that junction.
     */
    private void rememberJunction(Minecraft mc, AbstractHorse horse, LaneAssistConfig.Data cfg, Level level) {
        LanePath.GridPos target = resolveJunctionTarget(horse, cfg, level);
        if (target == null) {
            message(mc, "message.iceys-horse-lane-assist.junction_none");
            log("REMEMBER no junction nearby horse=({}, {})", fmt(horse.getX()), fmt(horse.getZ()));
            return;
        }
        String dimension = dimensionId(level);
        LaneAssistConfig.JunctionMark mark = LaneAssistConfig.findStraightMark(
                dimension, target.x(), target.y(), target.z());
        boolean existed = mark != null;
        if (!existed) {
            LaneAssistConfig.rememberStraight(dimension, target.x(), target.y(), target.z());
            mark = LaneAssistConfig.findStraightMark(dimension, target.x(), target.y(), target.z());
        }
        List<IntersectionScanner.Arm> arms = armsForTarget(horse, cfg, level, target);
        if (mark == null || arms.isEmpty()) {
            log("REMEMBER junction={} dimension={} existed={} arms=0", shortPos(target), dimension, existed);
            message(mc, existed ? "message.iceys-horse-lane-assist.junction_already_saved"
                    : "message.iceys-horse-lane-assist.junction_saved");
            return;
        }
        // Cycle: straight -> arm 1 -> arm 2 -> ... -> straight.
        List<Float> choices = new ArrayList<>();
        choices.add(null);
        for (IntersectionScanner.Arm arm : arms) {
            choices.add(arm.yaw());
        }
        int index = 0;
        if (mark.preferredYaw != null) {
            for (int i = 1; i < choices.size(); i++) {
                if (Math.abs(LaneFollower.wrapDegrees(choices.get(i) - mark.preferredYaw)) <= 1.0F) {
                    index = i;
                    break;
                }
            }
        }
        Float next = choices.get((index + 1) % choices.size());
        LaneAssistConfig.setPreferredYaw(mark, next);
        log("REMEMBER junction={} dimension={} existed={} preferredYaw={} arms={}",
                shortPos(target), dimension, existed, next, arms.size());
        if (next == null) {
            message(mc, "message.iceys-horse-lane-assist.junction_mode_straight");
        } else {
            message(mc, "message.iceys-horse-lane-assist.junction_mode_yaw",
                    String.format(java.util.Locale.ROOT, "%.0f", next.doubleValue()));
        }
    }

    /** The junction the remember key should apply to: current scan, recent scan, or an on-demand scan. */
    private LanePath.GridPos resolveJunctionTarget(AbstractHorse horse, LaneAssistConfig.Data cfg, Level level) {
        if (phase == Phase.COMMITTED && activeScan != null) {
            return activeScan.junction().at();
        }
        if (phase == Phase.APPROACH && approachScan != null) {
            return approachScan.junction().at();
        }
        if (phase == Phase.MANUAL && manualJunction != null) {
            return manualJunction.at();
        }
        if (lastSeenScan != null && horizontalDistance(horse.getX(), horse.getZ(),
                lastSeenScan.junction().at().centerX(), lastSeenScan.junction().at().centerZ())
                <= JUNCTION_REMEMBER_RANGE) {
            return lastSeenScan.junction().at();
        }
        // No recent scan nearby: do one on demand so the key also works right after mounting.
        BlockPos start = PathProbe.pathUnder(horse);
        if (start != null) {
            LanePath.PathView view = view(level);
            List<LanePath.GridPos> chain = LanePath.trace(view, grid(start), horse.getYRot(),
                    traceOptions(cfg)).chain();
            if (chain.size() >= 2) {
                IntersectionScanner.Scan scan = IntersectionScanner.scan(view, chain, horse.getYRot(),
                        cfg.intersectionApproachBlocks, scannerOptions(cfg));
                if (scan != null) {
                    lastSeenScan = scan;
                    if (horizontalDistance(horse.getX(), horse.getZ(),
                            scan.junction().at().centerX(), scan.junction().at().centerZ())
                            <= JUNCTION_REMEMBER_RANGE) {
                        return scan.junction().at();
                    }
                }
            }
        }
        return null;
    }

    /** Arms of the scan at {@code target} (current phase scan, last seen scan, or a fresh on-demand scan). */
    private List<IntersectionScanner.Arm> armsForTarget(AbstractHorse horse, LaneAssistConfig.Data cfg,
                                                         Level level, LanePath.GridPos target) {
        if (phase == Phase.COMMITTED && activeScan != null
                && sameJunction(activeScan.junction().at(), target)) {
            return activeScan.arms();
        }
        if (phase == Phase.APPROACH && approachScan != null
                && sameJunction(approachScan.junction().at(), target)) {
            return approachScan.arms();
        }
        if (phase == Phase.MANUAL && manualJunction != null
                && sameJunction(manualJunction.at(), target)) {
            return manualJunction.arms();
        }
        if (lastSeenScan != null && sameJunction(lastSeenScan.junction().at(), target)) {
            return lastSeenScan.arms();
        }
        BlockPos start = PathProbe.pathUnder(horse);
        if (start != null) {
            LanePath.PathView view = view(level);
            List<LanePath.GridPos> chain = LanePath.trace(view, grid(start), horse.getYRot(),
                    traceOptions(cfg)).chain();
            if (chain.size() >= 2) {
                IntersectionScanner.Scan scan = IntersectionScanner.scan(view, chain, horse.getYRot(),
                        cfg.intersectionApproachBlocks, scannerOptions(cfg));
                if (scan != null) {
                    lastSeenScan = scan;
                    if (sameJunction(scan.junction().at(), target)) {
                        return scan.arms();
                    }
                }
            }
        }
        return List.of();
    }

    private static boolean sameJunction(LanePath.GridPos a, LanePath.GridPos b) {
        double dx = a.x() - b.x();
        double dz = a.z() - b.z();
        return Math.abs(a.y() - b.y()) <= LaneAssistConfig.JUNCTION_MATCH_Y
                && dx * dx + dz * dz <= LaneAssistConfig.JUNCTION_MATCH_RADIUS * LaneAssistConfig.JUNCTION_MATCH_RADIUS;
    }

    /**
     * True for screens where lane following simply continues: chat and every
     * inventory screen - including the horse/mount inventory that the
     * inventory key opens while riding (missing that one made the horse drive
     * off straight ahead under cruise while its inventory was open).
     */
    private static boolean isPassiveScreen(Minecraft mc) {
        return mc.gui.screen() instanceof ChatScreen
                || mc.gui.screen() instanceof InventoryScreen
                || mc.gui.screen() instanceof AbstractMountInventoryScreen
                || mc.gui.screen() instanceof CreativeModeInventoryScreen;
    }

    /** Small particle markers over saved junctions near the horse (the visualise toggle). */
    private void drawJunctionMarkers(Minecraft mc, AbstractHorse horse, LaneAssistConfig.Data cfg, Level level) {
        if (!cfg.showJunctionMarkers || cfg.straightJunctions == null || level.getGameTime() % 4L != 0L) {
            return;
        }
        String dimension = dimensionId(level);
        for (LaneAssistConfig.JunctionMark mark : cfg.straightJunctions) {
            if (mark == null || !dimension.equals(mark.dimension)) {
                continue;
            }
            double distSq = horizontalDistance(horse.getX(), horse.getZ(),
                    mark.x + 0.5D, mark.z + 0.5D);
            if (distSq > 64.0D || Math.abs(mark.y - horse.getY()) > 8.0D) {
                continue;
            }
            mc.level.addParticle(ParticleTypes.END_ROD,
                    mark.x + 0.5D, mark.y + 1.8D, mark.z + 0.5D, 0.0D, 0.0D, 0.0D);
            mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER,
                    mark.x + 0.5D, mark.y + 1.2D, mark.z + 0.5D, 0.0D, 0.0D, 0.0D);
        }
    }

    private static String dimensionId(Level level) {
        return level.dimension().identifier().toString();
    }

    /** Apply a remembered "go straight" choice to a scan of that junction. */
    private static IntersectionScanner.Scan applyJunctionMemory(Level level, IntersectionScanner.Scan scan,
                                                                List<LanePath.GridPos> chain, float horseYaw) {
        if (scan == null) {
            return null;
        }
        LanePath.GridPos at = scan.junction().at();
        String dimension = dimensionId(level);
        Float preferredYaw = LaneAssistConfig.preferredYawFor(dimension, at.x(), at.y(), at.z());
        if (preferredYaw != null) {
            return IntersectionScanner.preferHeading(scan, preferredYaw, "remembered heading");
        }
        if (!LaneAssistConfig.isRememberedStraight(dimension, at.x(), at.y(), at.z())) {
            return scan;
        }
        float travelYaw = incomingYaw(chain, scan.junction().chainIndex(), horseYaw);
        return IntersectionScanner.preferStraight(scan, travelYaw);
    }

    private static float incomingYaw(List<LanePath.GridPos> chain, int chainIndex, float fallbackYaw) {
        int index = Math.max(0, Math.min(chainIndex, chain.size() - 1));
        if (index > 0) {
            LanePath.GridPos from = chain.get(index - 1);
            LanePath.GridPos to = chain.get(index);
            double dx = to.x() - from.x();
            double dz = to.z() - from.z();
            if (dx * dx + dz * dz > 1.0E-9D) {
                return (float) Math.toDegrees(Math.atan2(-dx, dz));
            }
        }
        return fallbackYaw;
    }

    private static String armSummary(List<IntersectionScanner.Arm> arms) {
        StringBuilder builder = new StringBuilder();
        for (IntersectionScanner.Arm arm : arms) {
            builder.append(String.format("[yaw=%.0f len=%d%s] ", arm.yaw(), arm.length(),
                    arm.truncated() ? "+" : ""));
        }
        return builder.toString().trim();
    }

    private LanePath.PathView view(Level level) {
        return new CachedView(level);
    }

    /**
     * Lane view with a per-tick cache. Trace and junction scan look at the same
     * blocks many times in one tick; each block is read from the world once.
     */
    private static final class CachedView implements LanePath.PathView {
        private final Level level;
        private final java.util.Map<LanePath.GridPos, PathProbe.Surface> surfaces = new java.util.HashMap<>();
        private final java.util.Map<LanePath.GridPos, Double> tops = new java.util.HashMap<>();
        private final java.util.Map<LanePath.GridPos, Boolean> known = new java.util.HashMap<>();

        private CachedView(Level level) {
            this.level = level;
        }

        private PathProbe.Surface surface(LanePath.GridPos pos) {
            return surfaces.computeIfAbsent(pos, p -> {
                BlockPos block = block(p);
                if (!level.hasChunkAt(block)) {
                    return PathProbe.Surface.NONE;
                }
                return PathProbe.surfaceAt(level, block);
            });
        }

        @Override
        public boolean isPath(LanePath.GridPos pos) {
            return surface(pos) == PathProbe.Surface.PATH;
        }

        @Override
        public boolean isRamp(LanePath.GridPos pos) {
            return surface(pos) == PathProbe.Surface.RAMP;
        }

        @Override
        public double surfaceTop(LanePath.GridPos pos) {
            return tops.computeIfAbsent(pos, p -> {
                BlockPos block = block(p);
                if (!level.hasChunkAt(block)) {
                    return (double) block.getY();
                }
                return PathProbe.surfaceTop(level, block);
            });
        }

        @Override
        public boolean isKnown(LanePath.GridPos pos) {
            return known.computeIfAbsent(pos, p -> level.hasChunkAt(block(p)));
        }
    }

    private static LanePath.GridPos grid(BlockPos pos) {
        return new LanePath.GridPos(pos.getX(), pos.getY(), pos.getZ());
    }

    private static LanePath.TraceOptions traceOptions(LaneAssistConfig.Data cfg) {
        return new LanePath.TraceOptions(cfg.scanLengthBlocks, cfg.gapBridgeBlocks,
                cfg.rampBudgetBlocks, cfg.maxStepUp, cfg.maxStepDown);
    }

    private static IntersectionScanner.Options scannerOptions(LaneAssistConfig.Data cfg) {
        return new IntersectionScanner.Options(
                Math.max(4, cfg.intersectionScanBlocks),
                Math.max(64, cfg.intersectionScanCells),
                Math.max(0.0D, cfg.intersectionDecisionMargin),
                cfg.gapBridgeBlocks, cfg.rampBudgetBlocks, cfg.maxStepUp, cfg.maxStepDown,
                Math.max(1, cfg.intersectionMinArmBlocks),
                Math.max(0, cfg.intersectionMergeBlocks));
    }

    private static double horizontalDistance(double x1, double z1, double x2, double z2) {
        double dx = x1 - x2;
        double dz = z1 - z2;
        return Math.hypot(dx, dz);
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
        if (phase == Phase.COMMITTED && activeScan != null && activeScan.chosen() != null) {
            for (LanePath.GridPos pos : activeScan.chosen().route()) {
                mc.level.addParticle(ParticleTypes.END_ROD,
                        pos.centerX(), pos.y() + 1.4D, pos.centerZ(), 0.0D, 0.0D, 0.0D);
            }
        }
        mc.level.addParticle(ParticleTypes.END_ROD,
                target.x(), horseY + 1.2D, target.z(), 0.0D, 0.0D, 0.0D);
    }

    private static String fmt(double value) {
        return String.format("%.1f", value);
    }

    private static String shortPos(LanePath.GridPos pos) {
        return pos.x() + "," + pos.y() + "," + pos.z();
    }

    private static String shortPos(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static void log(String format, Object... args) {
        if (!LaneAssistConfig.get().debugLog) {
            return;
        }
        IceysHorseLaneAssist.LOGGER.info("[lane] " + format, args);
    }

    private static BlockPos block(LanePath.GridPos pos) {
        return new BlockPos(pos.x(), pos.y(), pos.z());
    }

    private static void message(Minecraft mc, String key, Object... args) {
        if (!LaneAssistConfig.get().showMessages) {
            return;
        }
        mc.gui.chatListener().handleOverlay(Component.translatable(key, args));
    }

    private static void gaitMessage(Minecraft mc, int gear) {
        if (!LaneAssistConfig.get().showMessages) {
            return;
        }
        mc.gui.chatListener().handleOverlay(
                Component.translatable("message.icys-better-horses.gait." + GaitPolicy.gaitName(gear)));
    }
}
