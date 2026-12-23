# How lane assist drives your horse

Everything here is client-side. The player's client is authoritative for the ridden horse's yaw, so the add-on
only has to steer - the server accepts the resulting vehicle movement.

## The pieces

| Class | Role |
|---|---|
| `LaneAssistController` | Per-tick state machine: arming, path probing, gear management, messages |
| `path.PathProbe` | Finds path blocks under/around the horse (block tag `#iceys-horse-lane-assist:path_blocks`) |
| `path.LanePath` | Pure path tracing and target selection (unit tested) |
| `path.LaneFollower` | Pure steering maths: target yaw, wrap-around, turn clamping (unit tested) |
| `mixin.BhHorseSteeringMixin` | Overrides the horse's ridden rotation while lane assist is steering |

## Engagement

- `L` toggles *armed*.
- While armed, lane assist engages when:
  - you are riding a horse managed by Icy's Better Horses,
  - no screen is open, free look is not held, you are not braking,
  - and (`requireCruise` is off or) a gait gear is selected.
- It disengages on brake, free look, dismount, horse change, or when the horse has been off the path for
  `pathGraceTicks`.

The horse's rotation is only overridden while engaged. Otherwise Icy's own rotation logic (free look, rigid
turning, etc.) runs untouched.

## Path probing

Path blocks are recognised through the `#iceys-horse-lane-assist:path_blocks` block tag, so datapacks and other
mods can extend what counts as a lane (default: `minecraft:dirt_path`).

A horse is wider than a path block, so three points along its body (centre, +/-0.6 blocks) are sampled, each
checked at the horse's feet and one block below.

## Tracing

`LanePath.trace` walks a chain forward from the path block under the horse:

1. Start with the horse's heading.
2. At each step, look at the 8 horizontal neighbours (same height first, then one up, then one down) and pick
   the path block whose direction best matches the current direction.
3. Update the direction to the step just taken and repeat up to `scanLengthBlocks`.

Why this shape:

- **Junctions**: each branch is probed for continuity (how far it keeps going as path, up to
  `continuityProbeBlocks`). Branches more than `continuityTolerance` blocks shorter
  than the best one are dropped - that removes slab/plank-marked offshoots and dead ends. Among the remaining
  roads the straightest one (dot product with the current heading) wins. Slab/stair rows are crossed by the
  probe only while the height keeps changing in one direction (a real ramp); a bump that returns to the same
  level is an offshoot marker and interrupts continuity.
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

## Intersection hold

If the two best branches at a junction within `intersectionLookaheadBlocks` score within `ambiguityMargin`
of each other, the trace marks the junction ambiguous. The controller then:

1. Shifts the gait down to a halt and remembers the gear.
2. Shows `Intersection detected - look towards a road` in the action bar.
3. Turns the horse toward the rider's camera (the rider steers the *look*, not the horse).
4. Resumes - restoring the gear and ignoring junctions for a moment - when:
   - the look direction and the horse both line up with a branch (within `intersectionAlignDegrees`),
   - the rider presses forward/back (manual override), or
   - `intersectionTimeoutTicks` elapses; the best-scoring road is taken.

Roads marked with slabs/planks are still selectable by hand at a hold - the continuity score only decides
what is preferred automatically.

## Gear management

Better Horses gears are fixed speeds, so a sharp bend at a gallop would simply overshoot. When the yaw error
stays above `cornerGearDownAngle`, the controller shifts the gait down through Better Horses' own
`HorseGearController`, at most two steps and with a cooldown between shifts. After `cornerRestoreTicks` of
straight riding the shift is undone. If you press V/Z yourself in the meantime, the controller stops managing
the gear so it never fights you.

## Known limits

- Steering is applied once per client tick with a one-tick control delay - fine at these speeds, but very tight
  switchbacks at gallop can still be missed.
- Only ridden horses of the local player are handled. AI horses, other players' horses and carts are out of scope.
- The add-on follows path blocks; it does not pathfind around obstacles. A fence across the road stops the horse
  (and lane assist keeps pointing down the road until you release it).
- If Icy's Better Horses renames the internal method the mixin targets, lane assist degrades to "no steering"
  instead of crashing (`require = 0`).
