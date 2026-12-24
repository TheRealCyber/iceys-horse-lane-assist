# Changelog

## 0.5.0

- Intersection handling reworked into a separate scanner, ending the false "Intersection detected" popups:
  - A junction is only reported when the lane around a chain cell, after cutting a small bubble out, splits into
    at least two outgoing arms besides the incoming road. Straight roads, wide roads (tested up to 7 wide), plain
    bends and slab/ramp markers are never junctions; T, Y and crossroads are.
  - Each outgoing arm is followed by a bounded breadth-first search (default 64 blocks / 4096 cells) for the
    longest continuous road, following bends and slab/stair ramps, stopping at same-level slab markers and
    bridging short gaps. Loops terminate and wide-road parallel columns cannot inflate an arm's length.
  - The longest road is auto-picked only when it beats the runner-up by `intersectionDecisionMargin` (default 6
    blocks) and no open-ended arm could still be longer. Ties, scan-limit ties and unloaded chunk edges are
    treated as genuinely unknown and ask the rider, never guessed.
- New approach / commit / manual flow:
  - On a real junction the horse slows to walk and keeps following the lane toward it while rescanning (no
    popup yet). A clear winner becomes a commit: the horse walks through the junction steering along the chosen
    arm, restores the remembered gear once `intersectionClearBlocks` past it, and ignores that junction until
    well clear so it cannot retrigger.
  - If the junction is still ambiguous when reached (within 2.5 blocks), the horse halts (gear 0), shows
    `Intersection detected - manual input required` once, and hands complete control to WASD. Look-to-decide and
    the auto-resume timeout were removed; there are no repeated prompts.
  - While manual, gear 0 is a Better Horses pass-through (no steering override or gear management), `S` backs up
    instead of cancelling, free look/inventory do not cancel the wait, and `L` still disarms and restores gear.
  - `Path detected` appears once the horse is clear of the junction, has a valid forward chain of at least
    `manualPathMinBlocks`, and the junction is no longer ahead (so nudging back toward the junction cannot
    resume). After WASD has been released for `manualReleaseTicks` (default 3) the junction is resolved, the
    remembered gear is restored and lane assist re-engages without a duplicate "on the path" message; losing the
    lane clears the flag so it can be detected again.
- Config: removed the obsolete 0.4.0 junction keys (`continuityProbeBlocks`, `continuityTolerance`,
  `ambiguityMargin`, `intersectionHold`, `intersectionLookaheadBlocks`, `intersectionTimeoutTicks`,
  `intersectionAlignDegrees`); old config files still load, those keys are ignored. Added `intersectionsEnabled`,
  `intersectionApproachBlocks` (10), `intersectionScanBlocks` (64), `intersectionScanCells` (4096),
  `intersectionDecisionMargin` (6.0), `intersectionMinArmBlocks` (2), `intersectionClearBlocks` (5.0),
  `manualPathMinBlocks` (4) and `manualReleaseTicks` (3).
- Debug logging (`debugLog: true`) now records each junction scan (position, each arm's heading/length/truncated
  flag, pick or doubt reason), `APPROACH`, `COMMIT`, `MANUAL`, path detected/lost/resume and `RUN` phases.
- Tests expanded to 31 synthetic-grid cases covering straight/wide/bend/ramp/slab-bump non-junctions, T/Y/cross,
  wide crossroads, longest-road selection, tie and scan-limit ties, unloaded-chunk ambiguity, loops and manual
  path gating.
- Docs: README and `docs/path-following.md` rewritten for the scanner and manual flow.

## 0.4.0

- Fixed the ramp regression from 0.3.0: the continuity probe now follows slab/stair ramps (monotonic height change) instead of treating them as interruptions, so a straight ramp is no longer abandoned and the horse stops circling at it.
- Junction choice reworked: a branch must continue nearly as far as the best road to be considered, then the straightest one wins. Bump-like slab rows (same level before and after) count as offshoot markers, not ramps.
- Intersection hold is less eager: it will not re-trigger within 3 blocks of the last hold, and junctions are ignored for 60 ticks after resuming.
- Stuck release: if the horse makes no progress for 40 ticks while lane assist is steering, it lets go instead of pushing forever.
- Much more logging with `debugLog: true`: arm/disarm, engage/release reasons, hold start/end, corner shifts, and a once-a-second snapshot with the chain, target, yaw error, junction and every branch (position, yaw, continuity).

## 0.3.0

- Junction branch choice now probes each branch for continuity: a road that keeps going as path beats one that is interrupted by slab/plank markers or a dead end. Branch score combines continuity and straightness.
- Intersection hold: when the two best branches are too close to call, the horse slows to a halt, shows "Intersection detected - look towards a road", turns toward the rider's view, and resumes automatically once the look direction lines up with a branch (or after a timeout / when the rider presses forward).
- New config options: `continuityProbeBlocks`, `continuityWeight`, `straightnessWeight`, `ambiguityMargin`, `intersectionHold`, `intersectionLookaheadBlocks`, `intersectionTimeoutTicks`, `intersectionAlignDegrees`.

## 0.2.0

- Roads may now change elevation through slab/stair ramps: the trace follows ramp blocks between path blocks, checking the real collision-shape surface height (max 1.0 up, 2.0 down per step) and a configurable ramp budget.
- Fixed the horse snapping to yaw 0 ("u-turn") when the traced target landed under the horse - the current heading is kept instead.
- New config options: `rampBudgetBlocks`, `maxStepUp`, `maxStepDown`.

## 0.1.1

- Fixed lane detection on multiplayer servers: `minecraft:dirt_path` is now recognised directly, because a client-only mod's block tag is not available on a server. The `#iceys-horse-lane-assist:path_blocks` tag still works as an extension (singleplayer/modpacks).
- Added action bar feedback when lane assist locks on and when the path is lost.
- Added `debugLog` config option: logs gait, traced chain, target point and yaw error once a second while engaged.
- The steering hook logs when it activates and on its first steering override, to make troubleshooting possible from `latest.log`.

## 0.1.0 - first release

- Lane keeping on path blocks (`#iceys-horse-lane-assist:path_blocks`, default `minecraft:dirt_path`).
- Greedy lane tracing with junction straight-preference, +/-1 block slopes, and gap bridging.
- Cross-section centring for wide roads.
- Speed-aware steering with per-gait turn limits (walk 10/7/5/3.5 deg per tick).
- Automatic gait gear-down through sharp bends and restore on straights.
- Keybind (`L`) arming, brake/free-look/manual-gear overrides, action bar feedback.
- JSON config, debug particle overlay.
- Unit tests for path tracing and steering maths.
