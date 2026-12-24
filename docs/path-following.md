# How lane assist drives your horse

Everything here is client-side. The player's client is authoritative for the ridden horse's yaw, so the add-on
only has to steer - the server accepts the resulting vehicle movement.

## The pieces

| Class | Role |
|---|---|
| `LaneAssistController` | Per-tick state machine: arming, path probing, approach/commit/manual phases, W/A/S/D yield, junction memory, gear management, Dangerous Mode cap, messages, last-scan capture |
| `GaitPolicy` | Pure gear rules for Dangerous Mode and the manual speed cap (unit tested) |
| `path.PathProbe` | Finds path blocks under/around the horse (block tag `#iceys-horse-lane-assist:path_blocks`) |
| `path.LanePath` | Pure lane tracing and target selection (unit tested) |
| `path.IntersectionScanner` | Pure junction detection, obstacle-split arm merging, longest-road search and remembered-straight override (unit tested) |
| `path.ManualPathPolicy` | Pure rules for when manual riding counts as a chosen road (unit tested) |
| `path.LaneFollower` | Pure steering maths: target yaw, wrap-around, turn clamping (unit tested) |
| `mixin.BhHorseSteeringMixin` | Overrides the horse's ridden rotation while lane assist is steering |
| `mixin.AbstractHorseSpeedMixin` | Caps `AbstractHorse.getRiddenSpeed` to the last selected gait gear for manual W/A/S/D riding (`require = 0`) |
| `mixin.BhGaitAnimationMixin` | Restores the selected gait gear in Better Horses' animation render state while manually riding with the speed cap on, so the walk cycle matches the capped speed (`require = 0`) |
| `LaneAssistHud` | Fabric API HUD element after the hotbar: Armed / Active / Manual / Gallop / Capped - canter badge |
| `IceysHorseLaneAssistClient` | Key mappings (`L` toggle, `J` remember junction), HUD registration and client tick hook |
| `ModMenuIntegration` / `IceysHorseLaneAssistConfigScreen` | Optional Mod Menu entrypoint and the vanilla-widget settings screen (visible titles, search, Reset Tab, copy last scan, clear junctions) |
| `JunctionListScreen` | Saved-junctions list opened from the settings screen: view each junction's decision, change it, or remove it |

## Engagement

- `L` toggles *armed*. `J` remembers the current/nearby junction as "always go straight"; pressing it again
  cycles that junction's decision through the scanned arms' headings and back to straight. If both keys are
  bound to the same physical key, the toggle wins and no remember attempt is made.
- While armed, lane assist engages when:
  - you are riding a horse managed by Icy's Better Horses,
  - no screen is open, free look is not held, no movement key is held, you are not braking,
  - and (`requireCruise` is off or) a gait gear is selected.
- While following a path or committing through a junction, it disengages on any of `W`, `A`, `S`, `D`, free
  look, dismount, horse change, a rider gear change, or when the horse has been off the path for
  `pathGraceTicks`. Pressing a movement key hands control straight back to the rider (`Manual control - lane
  assist yielded`), restores the remembered gear, marks an in-progress approach/commit junction resolved, and
  leaves lane assist armed; releasing the keys lets it re-engage once a lane is caught. Manual junction mode
  has its own rules (see [Intersections](#intersections)).
- Chat and the inventory screens are *passive*: lane following (including rolling manual mode) simply
  continues while they are open - the player inventory, the horse/mount inventory the inventory key opens
  while riding (`AbstractMountInventoryScreen`), and the creative inventory. Toggle/remember keys and the
  movement-key yield are ignored while any screen is open, so typing in chat cannot disarm lane assist or hand
  control back. Every other screen still pauses steering as before.
- While armed, the top gear (gallop) is checked every tick. With `dangerousMode` off (the default), a gait at
  or above `BhGears.TOP_GEAR` is shifted down to canter and
  `Max Speed not allowed with Dangerous Mode off` is shown. With Dangerous Mode on, gallop is left alone.

The horse's rotation is only overridden while engaged. Otherwise Icy's own rotation logic (free look, rigid
turning, etc.) runs untouched. The movement-key check reads the raw `W/A/S/D` key mappings, not the post-Better
Horses input, because Better Horses forces forward input while geared.

## Path probing

Path blocks are recognised through the `#iceys-horse-lane-assist:path_blocks` block tag, so datapacks and other
mods can extend what counts as a lane (default: `minecraft:dirt_path`). Riders can also pick their own road
blocks in the settings screen (Lane Keeping -> Road Blocks): additions go to `extraPathBlocks` and count as
path, exclusions go to `excludedPathBlocks` and never count, whatever the tag says. `PathProbe` resolves both
id lists to blocks (`refreshRoadBlocks`, retried lazily until the registry is populated) and the per-block-state
surface cache is invalidated whenever they change, so custom roads cost nothing per tick after that.

A horse is wider than a path block, so three points along its body (centre, +/-0.6 blocks) are sampled, each
checked at the horse's feet and one block below.

## Tracing

`LanePath.trace` walks a chain forward from the path block under the horse:

1. Start with the horse's heading.
2. At each step, look at the 8 horizontal neighbours (same height first, then one up, then one down) and pick
   the path block whose direction best matches the current direction.
3. Update the direction to the step just taken and repeat up to `scanLengthBlocks`.

Why this shape:

- **Lane following only**: the trace does not try to judge forks. It keeps to the straightest continuation so
  it can follow the road under the horse, and junction decisions are left to `IntersectionScanner`. This keeps
  steering predictable and means a wide road or a bend can never be misread as a fork.
- **Corners**: when the straight neighbour disappears, the only continuation is around the bend, so the chain
  turns with the path and the direction updates with it.
- **Gaps**: if no neighbour exists, the trace tries to jump 2..`gapBridgeBlocks + 1` blocks straight ahead, which
  carries it over bridges, gates, or a change of road material.
- **Inclines**: slabs and stairs count as *ramp* blocks. The trace may cross up to `rampBudgetBlocks` of them
  in a row between path blocks, and every step is checked against the real collision-shape surface height
  (at most `maxStepUp` climbing, `maxStepDown` dropping). A path -> slab -> higher path staircase is followed;
  a slab that is too high, or a ramp that never returns to a path, is not.

`LanePath.corridorCenter` then takes the chain point at the lookahead distance and re-centres it on the path's
cross-section (sampling 2 blocks either side, perpendicular to travel). On a 2-wide road this puts the target in
the middle instead of on the edge the chain happened to follow.

## Steering

The target is a point, so the desired yaw is simply the angle from the horse to it, in Minecraft's yaw
convention (0 = +Z, 90 = -X). The horse's yaw is then turned toward it by at most a per-gait maximum:

| Gait | Max turn per tick |
|---|---|
| walk | 10 deg |
| trot | 7 deg |
| canter | 5 deg |
| gallop | 3.5 deg |

That's what keeps a gallop from pivoting on a coin and gives it a realistic arc into bends.

Lookahead grows with the gait (`lookaheadBlocks + max(0, gait - 2)`), so fast riding looks further down the
road, which both stabilises the loop and makes it start turning earlier. If the target lands within half a
block of the horse (very short chain), the current heading is kept instead of computing an angle from a
near-zero vector - that used to snap the horse to yaw 0 and look like a u-turn.

## Intersections

Junction handling is separate from lane following and runs only while cruising (or walking up to a junction).
It is evaluated roughly four times a second, up to `intersectionApproachBlocks` ahead along the chain.

### Detecting a real junction

For each chain cell in range, `IntersectionScanner` cuts a small bubble out of the lane around that cell
(trying radius 1.5 first, then larger bubbles only if the road is wider) and groups the remaining lane into
connected pieces ("arms"). The incoming arm is the one the chain came from. A junction exists only when there
are **at least two outgoing arms**:

- straight road, 3-wide or 7-wide road, plain 90° bend, Y-free ramp/slab marker: the lane outside the bubble
  forms only the incoming and one outgoing arm, so nothing triggers;
- T-junction, Y-fork, crossroads: two or three outgoing arms, so a junction is reported.

Lateral and diagonal cells of the same wide road stay in one arm; parallel columns of a wide road do not count
as separate roads.

### Obstacle splitting

A road that splits into two lanes around an obstacle (a stall, post, small island) can look like two outgoing
arms even though it is one road. After each arm's breadth-first search, arms whose explored regions meet again
are merged when the meeting cell is within `intersectionMergeBlocks` (default 16; 0 disables merging) of the
junction *and* is within that distance of both searches' starts. The merged arm keeps the longest route's length,
route, heading and start, and is open-ended if any part was. If only one outgoing arm remains after merging, the
place is not a junction at all. Requiring both search distances stops a long loop that rejoins far away from
being merged just because each search eventually walks back up the other arm.

### Remembered junctions ("always go straight")

Pressing `J` saves the junction currently being scanned (or the last scanned junction within about 32 blocks,
or an on-demand scan when none is recent) as a `JunctionMark` in the config's `straightJunctions` list:
dimension id plus block position. A junction matches when the dimension is the same, the Y difference is at most
2 and the horizontal distance is within 3 blocks.

Each mark may carry a `preferredYaw` (absolute arm heading in degrees). The first `J` press saves the junction
as always straight (`preferredYaw` null); further presses cycle the decision straight -> arm 1 -> arm 2 ... ->
straight using the arms of the current/last/on-demand scan, announcing each choice in the action bar. At a
remembered junction, after scanning: with a preferred yaw, `preferHeading` picks the arm closest to that
absolute heading; without one, `preferStraight` picks the arm whose heading is closest to the incoming travel
direction (computed from the chain step just before the junction). Either way it wins regardless of arm length,
decision margin, ties or open ends, and the scan reason records the chosen arm and angular difference.

Remembered junctions are kept across sessions. While riding they are visualised with particle markers when
`showJunctionMarkers` is on, and they can all be viewed, re-decided or removed individually on the
**Saved junctions** screen (Junctions tab -> Saved junctions), which edits the settings draft (straight <->
first scanned arm heading, using the controller's last seen scan) - or cleared wholesale there.

### Picking the longest road

Each outgoing arm is followed from its first block by a bounded breadth-first search (`intersectionScanBlocks`
default 64, `intersectionScanCells` default 2048) using the same lane rules as the follower: slab/stair ramps
must change height monotonically, a slab row that returns to the same level is a marker and interrupts the road,
and short gaps can be bridged. Breadth-first distance makes loops terminate and stops a wide road's parallel
columns from inflating a score.

An arm is marked **truncated** when it reaches the scan limit with road still ahead, runs out of search budget,
or touches an unloaded chunk. The arm lengths are compared:

- the longest arm wins when it beats the runner-up by at least `intersectionDecisionMargin` (default 6 blocks)
  and both ends are known - or when the leader is open-ended but already ahead by the margin and no other
  arm could still be longer;
- otherwise the junction is **ambiguous**: the top two are within the margin, or an open-ended arm could still
  overtake the leader, or several arms are open-ended (for example tied roads at the scan limit or at an
  unloaded chunk edge). Ties are genuinely unknown, so the rider is asked instead of guessing.

### Approach, commit and manual hand-over

1. **Approach** - when a junction is detected as ambiguous, the horse remembers `resumeGear`, drops to walk
   (gear 1) and keeps following the lane toward the junction while rescanning as chunks load. There is no
   popup yet. If a clear winner emerges while walking, it becomes a commit.
2. **Commit** - on a clear winner (directly or from approach) the horse walks through the junction steering
   along the chosen arm's route (generated from the scanner's search). Once it is at least
   `intersectionClearBlocks` past the junction and has spent at least 10 ticks in the commit, the junction is
   marked resolved, the remembered gear is restored, and cruise resumes. Resolved junctions are ignored until
   the horse is at least `intersectionClearBlocks + 3` blocks away, so they cannot retrigger.
3. **Manual (rolling)** - when an ambiguous junction is reached (within 2.5 blocks of its centre), the horse
   does not stop: it stays in walk gear (gear 1), shows `Manual mode - steer onto a road` once, and steering is
   left completely to the rider (no steering override, no gear management). An open inventory or free look does
   not cancel manual mode. Gear 0 is Better Horses' pass-through (holding `W` or `S`, shifting down, or closing
   a screen); manual mode treats it as part of manual control, so braking/backing up does not cancel anything.
   Selecting trot or a higher gear, or pressing `L` (which also restores the remembered gear), hands control
   back to the rider and exits manual mode. If the rider does nothing the horse simply keeps walking straight
   through the junction.
4. **Path detected / snap-back** - while manual, the forward lane is traced each tick. As soon as the horse is
   at least `intersectionClearBlocks` from the junction, the chain has at least `manualPathMinBlocks` lane
   blocks ahead, and the junction is no longer ahead of the horse (auto-steer follows the forward chain, so
   resuming while still facing the junction would drive straight back into it), `Path detected` is shown, the
   junction is marked resolved, the remembered gear is restored and lane assist snaps back into control. There
   is no WASD-release settle delay and no repeated prompt; resolved junctions stay suppressed until the horse
   is at least `intersectionClearBlocks + 3` blocks away.

Every junction scan's formatted `[lane] SCAN ...` line (junction position, every arm's heading, length and
truncation, the pick or doubt reason) is always kept as the controller's last-scan line, even when debug logging
is off, so the Feedback tab's **Copy last scan** button can put it on the clipboard. `debugLog: true` additionally
writes that line and `[lane]` `APPROACH`, `COMMIT`, `MANUAL`, `REMEMBER` and `RUN` lines to the log.

Older 0.4.0 keys (`continuityProbeBlocks`, `continuityTolerance`, `ambiguityMargin`, `intersectionHold`,
`intersectionLookaheadBlocks`, `intersectionTimeoutTicks`, `intersectionAlignDegrees`) and 0.5.0's
`manualReleaseTicks` were removed; Gson ignores them in old config files and the defaults for the current
keys apply.

## Dangerous Mode

Better Horses' top gear is gallop. With `dangerousMode` off (default), lane assist acts as a speed cap while
armed: any tick that sees the gait at or above `TOP_GEAR` shifts it down through Better Horses'
`HorseGearController` to canter and shows `Max Speed not allowed with Dangerous Mode off`. The check runs before
manual mode and cruising, so it applies whenever lane assist is armed. Turning Dangerous Mode on in the settings
screen (or setting `dangerousMode: true`) allows gallop again. `GaitPolicy` holds the pure rules.

## Gear management

Better Horses gears are fixed speeds, so a sharp bend at a gallop would simply overshoot. When the yaw error
stays above `cornerGearDownAngle`, the controller shifts the gait down through Better Horses' own
`HorseGearController`, at most two steps and with a cooldown between shifts. After `cornerRestoreTicks` of
straight riding the shift is undone. If you press V/Z yourself in the meantime, the controller stops managing
the gear so it never fights you.

### Manual speed cap

Better Horses treats held `W`/`S` as a gear-0 pass-through, which lets manual riding reach full vanilla speed
even when a lower gear such as canter is selected. With `capManualSpeedToGear` on (default), `GaitPolicy`
returns the selected gait gear (`IHorseData.bh_getGaitGear()`, which Better Horses keeps at the selected gear
while `W`/`S` are held), and `AbstractHorseSpeedMixin` injects at the return of
`AbstractHorse.getRiddenSpeed(Player)` to cap the result with `BhGears.riddenSpeed(gear, original)`. Because it
only reads the horse's selected gait gear and the config option, it works with lane assist armed or completely
off. The hook uses `require = 0` so a renamed vanilla method degrades quietly; because it composes with Better
Horses' own `getRiddenSpeed` hook (it caps whatever speed is currently returned), it does not depend on mixin
ordering. The Gears tab toggles the option.

The animation follows the same gear: while `W`/`S` are held, Better Horses applies gear 0 (pass-through) and
copies it into the render state's `gear`, so the gait weights fall back to speed-derived values - a gallop
cycle even at a trot-capped speed. `BhGaitAnimationMixin` injects into `BhEquineGait.advanceFor` just before
`sense(...)` (after the applied gear is copied in, before weights advance) and, for the player's own ridden
horse with the cap on, restores `state.gear = gaitGear` whenever the applied gear is 0. Stride frequency then
follows the (capped) forward speed as usual. `require = 0`, same gate as the speed cap.

## HUD badge

`LaneAssistHud` registers a Fabric API HUD element after `VanillaHudElements.HOTBAR`. While riding a Better
Horses horse it shows a compact badge to the right of the hotbar (or left/above when space is tight):

- `Armed` (white) when armed but not steering, `Active` (green) while actually steering along the lane - both
  with `Gallop capped` below while Dangerous Mode is off, or `Gallop` (green) when the top gear is selected;
- `Manual` (with `Auto steering off` below, or `Capped - canter` while manual `W/A/S/D` speed is capped, or
  `Gallop` at max gear);
- `Capped - canter` (and other gait names) when lane assist is off but the manual speed cap is active while
  holding a movement key - or just `Gallop` in green at max gear, where nothing is capped.

Disable it with `showHudBadge: false`.

## Known limits

- Steering is applied once per client tick with a one-tick control delay - fine at these speeds, but very tight
  switchbacks at gallop can still be missed.
- Only ridden horses of the local player are handled. AI horses, other players' horses and carts are out of scope.
- The add-on follows path blocks; it does not pathfind around obstacles. A fence across the road stops the horse
  (and lane assist keeps pointing down the road until you release it).
- The junction scanner reads only loaded chunks on the client. Roads that run past the scan limit or into an
  unloaded chunk are treated as unknown rather than guessed, which is why those junctions hand over to rolling
  manual mode instead of guessing.
- In manual mode the horse keeps walking at walk gear; it does not stop on its own. Chat and the inventory
  screens no longer pause it (lane following continues while they are open) - use free look or another
  screen to pause the game-side steering, select another gait gear to take over, or press `L` to disarm.
- The settings screen only appears when Mod Menu is installed. Without it, edit the JSON config file; it is
  re-read on startup (the settings screen is the quickest way to write a fresh file with every key).
- If Icy's Better Horses or vanilla renames a method a mixin targets, the steering, speed cap or gait
  animation degrades quietly instead of crashing (`require = 0`).
- Remembered junctions match by dimension, Y within 2 blocks and horizontal distance within 3 blocks; a
  remembered junction overrides the scan even if the straight arm is shorter than a side road.
