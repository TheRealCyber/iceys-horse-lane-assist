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
- **Real intersection detection** - straight roads, wide roads, plain bends and slab bumps are never mistaken for junctions; only a road that actually branches into two or more ways (T, Y, crossroads) counts.
- **Longest-road pick** - at a junction the horse slows to walk, follows each outgoing arm as far as it can (`intersectionScanBlocks`, default 64) and automatically takes the longest continuous road when it wins clearly.
- **Rolling manual mode** - if the roads are tied, still running at the scan limit, or run into an unloaded chunk, the horse does **not** stop. It keeps walking at the lowest gear, shows `Manual mode - steer onto a road`, and leaves steering to you. As soon as you are clear of the junction and heading down a lane, `Path detected` appears and lane assist snaps straight back on, restoring your gear. If you never touch the controls on a straight road, it simply walks through and picks the lane up on the other side.
- **Dangerous Mode (off by default)** - while lane assist is armed, gallop (the top gear) is not allowed. Shifting to gallop drops the horse to canter automatically and shows `Max Speed not allowed with Dangerous Mode off`. Turn Dangerous Mode on in the settings screen to allow gallop again.
- **Settings screen** - with [Mod Menu](https://modrinth.com/mod/modmenu) installed, all options are available in a tabbed config screen (Overview, Junctions, Lane Keeping, Gears, Feedback). Done saves, Cancel/Esc reverts, and tooltips explain each setting.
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

While armed, lane assist engages by itself when the horse is cruising on a path. Pressing `S` releases it while held; pressing `L` disarms it. In manual mode at an intersection the horse keeps walking at walk gear while you steer onto a road (`S` brakes/backs up rather than cancelling, and `L` disarms and restores your previous gear). Choosing trot or a higher gear during manual mode also counts as taking over.

## Configuration

With Mod Menu installed, open the mod list and click the settings button next to Icey's Horse Lane Assist. Otherwise edit
`config/iceys-horse-lane-assist.json` (or use the settings screen once to write a fresh file with every key):

| Option | Default | Meaning |
|---|---|---|
| `dangerousMode` | `false` | Allow gallop (top gear) while lane assist is armed; off blocks it and drops to canter |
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
| `intersectionsEnabled` | `true` | Handle real intersections (slow to walk, pick the longest road, or roll on in manual mode) |
| `intersectionApproachBlocks` | `10` | How far before a junction the horse slows to walk and evaluates it |
| `intersectionScanBlocks` | `64` | How far each outgoing arm is followed while looking for the longest road |
| `intersectionScanCells` | `4096` | Maximum lane cells explored per arm |
| `intersectionDecisionMargin` | `6.0` | Blocks the winning road must beat the runner-up by |
| `intersectionMinArmBlocks` | `2` | Outgoing arms shorter than this are not a road choice |
| `intersectionClearBlocks` | `5.0` | Distance from the junction that counts as clear of it |
| `manualPathMinBlocks` | `4` | Lane blocks ahead needed before manual riding counts as a road and lane assist snaps back on |
| `stuckReleaseTicks` | `40` | Ticks without progress before lane assist lets go |
| `debugParticles` | `false` | Draw the traced path in the world |
| `debugLog` | `false` | Log `[lane]` state, scan and junction lines (turn on when reporting an issue) |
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
2. A chain is walked forward from the horse along connected path blocks, bridging small gaps, and re-centring on the path's cross-section.
3. Real junctions ahead are detected separately: a small bubble is cut out of the lane and the remaining lane is grouped into arms - a straight road, wide road or bend leaves one outgoing arm, while a T, Y or crossroads leaves two or more. Each outgoing arm is followed by a bounded breadth-first search for the longest continuous road (following ramps, stopping at slab markers and ignoring loops/wide-road parallel columns).
4. On a clear winner the horse drops to walk, steers through the junction along the chosen arm, records the junction as resolved so it cannot retrigger, and restores the remembered gear once clear.
5. On a tie, scan limit or unloaded chunk the horse walks up to the junction, shows `Manual mode - steer onto a road` and keeps walking at walk gear with steering left to the rider. As soon as it is clear of the junction, has a lane ahead and is not heading back at the junction, `Path detected` appears and lane assist snaps back on, restoring the remembered gear. Resolved junctions stay suppressed until well clear.
6. The horse's target yaw is computed toward a lookahead point on the chain, and the yaw is turned toward it with a per-gait turn limit. The override is injected into Better Horses' own ridden-rotation logic, so free look and the rest of its riding features keep working.
7. If the bend is sharper than the configured angle, the gait is shifted down through Better Horses' gear controller and restored later.
8. With Dangerous Mode off (the default), shifting to gallop while lane assist is armed is immediately undone to canter with `Max Speed not allowed with Dangerous Mode off`.

Older config files load fine: missing keys use defaults and removed keys (the 0.4.0 junction keys `continuityProbeBlocks`, `continuityTolerance`, `ambiguityMargin`, `intersectionHold`, `intersectionLookaheadBlocks`, `intersectionTimeoutTicks`, `intersectionAlignDegrees`, and 0.5.0's `manualReleaseTicks`) are ignored.

More detail in [docs/path-following.md](docs/path-following.md).

## Building from source

```bash
./gradlew build
```

The jar lands in `build/libs/`. See [docs/development.md](docs/development.md) for the dev environment setup.
Tests for the path, junction, manual-mode and gear logic:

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
