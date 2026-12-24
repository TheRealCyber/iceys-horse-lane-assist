# Changelog

## 0.7.3

- Road block selector (Mod Menu settings -> Lane Keeping -> **Road blocks**):
  - Search every registered block by name or id (typing "stone" shows stone, stone bricks, smooth stone, ...),
    with mouse-wheel scrolling through the results.
  - Each row shows the block's current state - Road (built-in default), Ramp (slab/stair), Not road, Custom
    road, or Excluded - with an Add / Remove / Exclude / Restore button. Changes are listed in the config as
    `extraPathBlocks` (your additions) and `excludedPathBlocks` (defaults switched off) and take effect on
    Done, client-side, so custom road materials work on any server. Reset Tab on Lane Keeping clears both lists.
  - Resolved blocks are cached like the rest of `PathProbe`, so custom roads cost nothing per tick.

## 0.7.2

- Performance: junction scans no longer hitch the frame rate on approach.
  - Block surface/collision lookups are cached per block state (`PathProbe`), instead of re-checking tags and
    shapes for every probed cell of every scan.
  - The longest-road search now defaults to `intersectionScanCells` 2048 (was 4096): a junction plan measured
    ~4x cheaper in a synthetic benchmark (43 ms -> 11 ms of pure logic at gap bridging 8).
  - The search's gap jumping only probes forward-ish directions and memoises misses, instead of probing
    backwards into the junction it came from.
  - APPROACH rescans now run every 12 ticks instead of every 4 (plenty at walk speed); previously the full
    junction plan re-ran ~5x/second all the way down the approach, which was the visible lag spikes.
- Fixed lane following stopping (and driving straight ahead) when the inventory opened while riding: the
  inventory key opens the *horse/mount* inventory screen in that case, which was missing from the passive-screen
  list. Player inventory, horse/mount inventory and creative inventory now all keep lane following running;
  chat already did.
- Your instance config's `intersectionScanCells` was set to the new 2048 default along with this release.

## 0.7.1

- Hotfix: the gait-animation mixin handler was not `static` while its target (`BhEquineGait.advanceFor`) is
  static, so Mixin failed to apply it and the game crashed on startup. The handler is now static. Sorry about
  that - 0.7.0 should not be used.

## 0.7.0

- Junction memory is now fully manageable:
  - Pressing `J` near a junction saves it as "always go straight"; pressing `J` again cycles the decision through
    the scanned arms' headings (take yaw X°) and back to straight, shown in the action bar each time.
  - New **Saved junctions** screen (Junctions tab): lists every remembered junction with its dimension, position
    and decision; per junction you can change the decision (straight / scanned heading) or remove just that one.
  - New `showJunctionMarkers` option (default on): saved junctions near you are marked with particles while
    riding, so you can see which junctions have a remembered decision.
- Fixed a spurious "No junction nearby to remember" message when disarming: if the toggle and remember keys share
  one physical key, the toggle now wins and no remember attempt is made. Keys typed into any open screen are
  likewise ignored for both keys.
- Keeps driving with chat or the player inventory open: lane following (including rolling manual mode) continues
  while those passive screens are open; keys typed into them are ignored, and all other screens still pause
  steering as before.
- HUD badge states: `Active` (green) while actually steering, `Armed` (white) when armed but not on a lane,
  `Manual`, and - at the top gear - `Gallop` in green instead of "Capped - gallop" (at max gear nothing is
  capped). Below-top manual caps still read `Capped - canter` etc.
- Manual speed cap now also matches the animation: while holding W/A/S/D with the cap on, the walk cycle uses the
  selected gait gear instead of Better Horses' gear-0 pass-through gallop cycle (`BhGaitAnimationMixin`,
  `require = 0`).
- Longer bridges: `gapBridgeBlocks` slider now goes to 16 and defaults to 8 (was 2, slider max 4), so bridges
  whose deck is not made of path blocks are crossed instead of skipped.
- Defaults adopted from a real-world config review: `gapBridgeBlocks` 8 and `intersectionMinArmBlocks` 6
  (short stub arms are not treated as road choices).
- New mod icon.
- Tests: 40 passing - added remembered-heading override and long bridge-deck tracing tests.

## 0.6.1

- Settings screen polish:
  - Every option title is always visible above (or beside, on very short windows) its slider/toggle, so nothing
    needs hovering to understand. Tooltips still explain the details.
  - Added a search box that filters settings across every tab (with a match count and mouse-wheel scrolling for
    long results), plus a **Reset Tab** button that resets only the current tab. **Reset All** keeps saved
    junctions.
  - Feedback tab: **Copy last scan** copies the most recent `[lane] SCAN ...` line to the clipboard. The line is
    now always recorded while playing, even when `debugLog` is off.
  - Junctions tab: **Clear saved junctions** removes every remembered "always go straight" junction.
- Junction memory ("always go straight"):
  - New rebindable key (`J`, category `Iceys Horse Lane Assist`) remembers the current/nearby scanned junction
    as always straight. Saved junctions persist in the config (`straightJunctions`) with dimension and position;
    matches within 3 blocks horizontally / 2 vertically.
  - At a remembered junction the scan automatically chooses the arm closest to the incoming travel direction,
    even when the roads are tied, open-ended or a different road is longer.
  - Config option: none needed; manage saved junctions from the Junctions tab.
- Obstacle splitting:
  - Outgoing arms that reconnect within `intersectionMergeBlocks` (default 16, 0 disables) of the junction are
    merged into one road, so a lane split around a stall, post or small island is no longer treated as two
    choices (and a simple split that rejoins is not a junction at all). Merge distance is checked from both
    searches so a long loop that rejoins far away stays a real junction.
  - New config option `intersectionMergeBlocks` (Junctions tab).
- Manual W/A/S/D yield and gear speed cap:
  - Pressing `W`, `A`, `S` or `D` while lane assist is steering immediately hands control back to the rider
    (`Manual control - lane assist yielded`), restores the remembered gear, keeps lane assist armed, and marks
    an in-progress approach/commit junction resolved. Releasing the keys lets armed lane assist re-engage once a
    lane is caught. Manual junction mode keeps its own rules.
  - New `capManualSpeedToGear` option (default on, Gears tab): while riding manually with W/A/S/D, top speed is
    capped to the last selected Better Horses gait gear (for example canter stays canter instead of full vanilla
    speed). Works whether lane assist is armed or off, via a `require = 0` hook on
    `AbstractHorse.getRiddenSpeed`.
- HUD state badge (`showHudBadge`, default on, Feedback tab): a small badge beside the hotbar shows `Armed`,
  `Manual`, `Gallop capped` (Dangerous Mode off), and `Capped - canter` (etc.) when manual W/A/S/D speed is
  being capped with lane assist off.
- Tests: 38 passing - added tests for obstacle-split merging (near merge vs far rejoin), remembered-straight arm
  override, manual speed-cap gear policy and gait names.
- Docs: updated README, `docs/path-following.md`, `docs/development.md` and `docs/compatibility.md`.

## 0.6.0

- Rolling manual mode at junctions (replaces the 0.5.0 halt):
  - When a junction is still ambiguous at the hand-over point, the horse no longer stops at gear 0. It stays
    in walk gear (gear 1), shows `Manual mode - steer onto a road` once, and leaves steering to the rider.
    If the rider does nothing on a straight road the horse simply keeps walking through the junction.
  - Lane assist snaps straight back on as soon as the junction is clear and a forward lane is caught (no
    WASD-release settle wait, no repeated prompts). `Path detected` is shown and the remembered gear is
    restored; the junction is marked resolved so it cannot retrigger until well clear.
  - Gear 0 (Better Horses pass-through: holding `W` or `S`, shifting down, or closing a screen) no longer counts
    as a gear change in manual mode, so braking/backing up still works without cancelling it. Selecting trot or
    a higher gear hands control to the rider and ends manual mode; `L` still disarms and restores the
    remembered gear.
  - Removed the `manualReleaseTicks` config option (old config files still load; the key is ignored).
- Dangerous Mode (new `dangerousMode` option, off by default):
  - While lane assist is armed, the top gear (gallop) is not allowed with Dangerous Mode off. Shifting up to
    gallop immediately drops the horse one gear to canter and shows
    `Max Speed not allowed with Dangerous Mode off`.
  - Turn Dangerous Mode on to allow gallop while lane assist is armed.
- Mod Menu settings screen (`ModMenuIntegration` + `IceysHorseLaneAssistConfigScreen`):
  - Optional [Mod Menu](https://modrinth.com/mod/modmenu) integration; Mod Menu is compile-only and not
    bundled, and the screen uses vanilla widgets only (no Cloth Config).
  - Tabbed categories: Overview (Dangerous Mode, intersections, cruise requirement), Junctions, Lane Keeping,
    Gears and Feedback & Debug, with sliders/toggles for every option and tooltips explaining each setting.
  - Edits are made on a draft copy: Done applies and saves, Cancel/Esc reverts, Reset Defaults restores all
    defaults. Changes take effect on the next client tick.
- Tests: added `GaitPolicyTest` for Dangerous Mode gear rules; manual policy and junction tests remain (33 in
  total).
- Docs: updated README, `docs/path-following.md`, `docs/development.md` and `docs/compatibility.md`.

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
