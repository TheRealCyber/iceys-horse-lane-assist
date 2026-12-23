# Changelog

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
