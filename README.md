# Icey's Horse Lane Assist

A client-side Fabric add-on for **[Icy's Better Horses](https://github.com/Icywhenhot/Icy-s-Better-Horses)**.

Better Horses turns the horse walk cycle into fixed-speed gears (walk, trot, canter, gallop). Lane Assist takes the reins from there: while you cruise on a path-block road, your horse keeps itself centred on the lane and turns with it, so a long road becomes an actual drive instead of constant mouse corrections.

## Links

- Original mod: [Icy's Better Horses on GitHub](https://github.com/Icywhenhot/Icy-s-Better-Horses) · [Modrinth](https://modrinth.com/mod/icys-better-horses) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/icys-better-horses)
- This add-on: [GitHub](https://github.com/TheRealCyber/iceys-horse-lane-assist)

> This is an unofficial add-on. It is not affiliated with or endorsed by Icywhenhot.

## Features

- **Lane keeping** - the horse steers itself along path blocks, staying centred on 1-wide paths and on the middle of wide roads.
- **Turns with the road** - 90° corners, diagonals, slopes and small gaps (bridges, gates, material changes) are followed.
- **Junction manners** - at a T-junction or crossroads the horse prefers the road that keeps going as continuous path, and keeps going straight when branches are equal.
- **Intersection hold** - if two roads are genuinely too close to call, the horse stops and asks you to look toward the one you want, then takes over again.
- **Speed-aware steering** - the turn rate is capped per gait, so a walk can pivot tightly and a gallop takes a wide line.
- **Automatic gear-down in bends** - sharp turns shift the gait down for you (visible in the gait HUD), and the gear comes back once the road straightens.
- **Manual override** - brake (S) or press the toggle to release instantly.
- **Fully client-side** - works in singleplayer and on servers that only have Better Horses installed.

## Requirements

| | |
|---|---|
| Minecraft | **26.3** (primary), **26.4 / 26.4.1** (supported) |
| Loader | Fabric Loader **0.19.5+** |
| Java | **25+** |
| Required | Fabric API, [Icy's Better Horses](https://modrinth.com/mod/icys-better-horses) **2.1.8+**, Icy's Lib |
| Optional | Mod Menu (settings screen) |

## Installation

1. Install Fabric Loader and Fabric API for your Minecraft version.
2. Drop Icy's Better Horses, Icy's Lib and this mod into your `mods` folder.
3. Ride a horse, gear up with **V**, and press **L**.

## Controls

| Key | Action |
|---|---|
| `L` (rebindable) | Arm / disarm lane assist |

While armed, lane assist engages by itself when the horse is cruising on a path. Pressing `S` releases it while held; pressing `L` disarms it.

## Configuration

`config/iceys-horse-lane-assist.json`:

| Option | Default | Meaning |
|---|---|---|
| `requireCruise` | `true` | Only steer while a gait gear is selected |
| `lookaheadBlocks` | `4` | How far ahead the horse aims |
| `scanLengthBlocks` | `12` | How far the path is traced each tick |
| `pathGraceTicks` | `15` | Ticks the horse may leave the path before releasing |
| `gapBridgeBlocks` | `2` | Missing path blocks that can be bridged in a straight line |
| `rampBudgetBlocks` | `4` | Slab/stair blocks in a row that may be crossed as a ramp |
| `maxStepUp` | `1.0` | Tallest climb accepted between two lane blocks |
| `maxStepDown` | `2.0` | Deepest drop accepted between two lane blocks |
| `cornerGearDown` | `true` | Shift the gait down through sharp bends |
| `cornerGearDownAngle` | `18.0` | Bend angle that triggers a gear-down |
| `cornerStraightenAngle` | `8.0` | Bend angle considered straight for restoring |
| `cornerRestoreTicks` | `30` | Straight ticks before restoring the gear |
| `cornerShiftCooldownTicks` | `8` | Ticks between automatic shifts |
| `continuityProbeBlocks` | `8` | How far each junction branch is probed for continuous path |
| `continuityTolerance` | `2.0` | How much shorter than the best road a branch may be and still be considered |
| `ambiguityMargin` | `0.15` | Straightness gap under which a junction is ambiguous |
| `intersectionHold` | `true` | Stop and ask the rider at ambiguous junctions |
| `intersectionLookaheadBlocks` | `3` | How close an ambiguous junction must be to trigger the hold |
| `intersectionTimeoutTicks` | `100` | Ticks to wait before picking the best road |
| `intersectionAlignDegrees` | `25.0` | How closely the rider must look at a road to pick it |
| `stuckReleaseTicks` | `40` | Ticks without progress before lane assist lets go |
| `debugParticles` | `false` | Draw the traced path in the world |
| `debugLog` | `false` | Log lane state once a second while engaged |
| `showMessages` | `true` | Show action bar feedback |

What counts as a path is data-driven through the block tag
`#iceys-horse-lane-assist:path_blocks` (default: `minecraft:dirt_path`). Modpacks and other mods can add
blocks to it, for example:

```json
{
  "replace": false,
  "values": ["minecraft:dirt_path", "minecraft:gravel"]
}
```

## How it works

Each tick, while you are riding a Better Horses horse:

1. The blocks under the horse are probed for the path tag.
2. A chain is walked forward from the horse along connected path blocks, preferring to go straight at junctions, bridging small gaps, and re-centring on the path's cross-section.
3. The horse's target yaw is computed toward a lookahead point on that chain, and the yaw is turned toward it with a per-gait turn limit.
4. The yaw override is injected into Better Horses' own ridden-rotation logic, so free look and the rest of its riding features keep working.
5. If the bend is sharper than the configured angle, the gait is shifted down through Better Horses' gear controller and restored later.

More detail in [docs/path-following.md](docs/path-following.md).

## Building from source

```bash
./gradlew build
```

The jar lands in `build/libs/`. See [docs/development.md](docs/development.md) for the dev environment setup.
Tests for the path and steering maths:

```bash
./gradlew test
```

## Compatibility

See [docs/compatibility.md](docs/compatibility.md) for the full version matrix. Short version: built against Minecraft 26.3;
26.4 and 26.4.1 are supported through the same mixin surface, but if Better Horses changes its internals between
branches, recompile against the matching branch.

## License

MIT - see [LICENSE](LICENSE). Icy's Better Horses is licensed separately under the Bare Minimum License; this add-on
ships no code or assets from it.
