# Icey's Horse Lane Assist

A client-side Fabric add-on for **[Icy's Better Horses](https://github.com/Icywhenhot/Icy-s-Better-Horses)**.

Better Horses turns the horse walk cycle into fixed-speed gears (walk, trot, canter, gallop). Lane Assist takes the reins from there: while you cruise on a path-block road, your horse keeps itself centred on the lane and turns with it, so a long road becomes an actual drive instead of constant mouse corrections.

## Links

- Original mod: [Icy's Better Horses on GitHub](https://github.com/Icywhenhot/Icy-s-Better-Horses) · [Modrinth](https://modrinth.com/mod/icys-better-horses) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/icys-better-horses)
- This add-on: [GitHub](https://github.com/TheRealCyber/iceys-horse-lane-assist)

> This is an unofficial add-on. It is not affiliated with or endorsed by Icywhenhot.

## Features

- **Lane keeping** - the horse steers itself along path blocks, staying centred on 1-wide paths and on the middle of wide roads.
- **Custom road blocks** - in the settings screen (Lane Keeping tab -> **Road blocks**) search every block by name and add the ones that should count as road on your server (stone bricks, gravel, your town's favourite paving), or exclude a default. Applied client-side, so it works in multiplayer.
- **Turns with the road** - 90° corners, diagonals, slopes and small gaps (bridges, gates, material changes) are followed.
- **Real intersection detection** - straight roads, wide roads, plain bends and slab bumps are never mistaken for junctions; only a road that actually branches into two or more ways (T, Y, crossroads) counts.
- **Obstacle-split merging** - outgoing arms that rejoin within `intersectionMergeBlocks` (default 16 blocks) count as one road split around an obstacle such as a stall, post or small island, instead of two tied choices. A simple split that rejoins is not a junction at all. Set to 0 to disable merging.
- **Longest-road pick** - at a junction the horse slows to walk, follows each outgoing arm as far as it can (`intersectionScanBlocks`, default 64) and automatically takes the longest continuous road when it wins clearly.
- **Junction memory ("always go straight")** - press `J` near a scanned junction to remember it as always straight; press `J` again to cycle the decision through the scanned arms (take a specific yaw) and back. At a remembered junction lane assist takes that arm even if the roads are tied or another road is longer. Saved junctions show as particle markers nearby (toggleable), are listed with their decision on the **Saved junctions** screen (Junctions tab) where you can change or remove them one by one, and persist in the config per dimension.
- **Rolling manual mode** - if the roads are tied, still running at the scan limit, or run into an unloaded chunk, the horse does **not** stop. It keeps walking at the lowest gear, shows `Manual mode - steer onto a road`, and leaves steering to you. As soon as you are clear of the junction and heading down a lane, `Path detected` appears and lane assist snaps straight back on, restoring your gear. If you never touch the controls on a straight road, it simply walks through and picks the lane up on the other side.
- **Dangerous Mode (off by default)** - while lane assist is armed, gallop (the top gear) is not allowed. Shifting to gallop drops the horse to canter automatically and shows `Max Speed not allowed with Dangerous Mode off`. Turn Dangerous Mode on in the settings screen to allow gallop again.
- **Manual W/A/S/D yield** - pressing `W`, `A`, `S` or `D` while lane assist is steering hands control straight back to you (`Manual control - lane assist yielded`), restores your gear and keeps lane assist armed. Release the keys and it re-engages once a lane is caught. An approach/commit junction is marked resolved when you take over, so it does not immediately grab the reins again.
- **Gear speed cap for manual riding** - with `capManualSpeedToGear` on (default), manual `W/A/S/D` riding never exceeds the speed of the last selected gait gear: if you picked canter, holding `W` stays at canter instead of full vanilla speed - and the walk-cycle animation matches the capped gait instead of galloping in place. Works whether lane assist is armed or off (Gears tab).
- **Keeps driving with chat/inventory open** - opening chat or your inventory no longer stops lane following; the horse keeps going while you type or manage items (keys typed into those screens are ignored). Other screens still pause steering.
- **HUD state badge** - a small badge next to the hotbar shows the lane assist state: `Armed` when ready, `Active` (green) while actually steering, `Manual` after a yield, `Gallop` (green) at max gear, `Gallop capped` with Dangerous Mode off, or `Capped - canter` while manual speed is capped with lane assist off. Toggle in the Feedback tab.
- **Settings screen** - with [Mod Menu](https://modrinth.com/mod/modmenu) installed, all options are available in a tabbed config screen (Overview, Junctions, Lane Keeping, Gears, Feedback). Every setting's title is always visible, a search box filters across all tabs, **Reset Tab** resets just one category, **Copy last scan** copies the latest junction scan line, and **Clear saved junctions** removes remembered junctions. Done saves, Cancel/Esc reverts.
- **Speed-aware steering** - the turn rate is capped per gait, so a walk can pivot tightly and a gallop takes a wide line.
- **Automatic gear-down in bends** - sharp turns shift the gait down for you (visible in the gait HUD), and the gear comes back once the road straightens.
- **Manual override** - press `W/A/S/D` to take over, brake (S) or press the toggle to release instantly.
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
| `J` (rebindable) | Remember the current/nearby junction; press again to cycle which arm it takes |

While armed, lane assist engages by itself when the horse is cruising on a path. Pressing `W`, `A`, `S` or `D` while it is steering immediately hands control back to you and restores your gear; releasing the keys lets armed lane assist re-engage once a lane is caught. Pressing `L` disarms it. With lane assist off, `capManualSpeedToGear` still caps manual `W/A/S/D` speed to the last selected gait gear. In manual mode at an intersection the horse keeps walking at walk gear while you steer onto a road (`S` brakes/backs up rather than cancelling, and `L` disarms and restores your previous gear). Choosing trot or a higher gear during manual mode also counts as taking over.

Press `J` when a junction is being scanned (or within about 32 blocks of the last scan) to save it as always straight. Press `J` again at the same junction to cycle the decision through the scanned arms' headings (the action bar shows e.g. `Junction decision: take yaw -146°`), and once more to return to always straight. At a remembered junction lane assist takes that arm regardless of arm length, ties or open ends. Saved junctions are stored in the config's `straightJunctions` list, marked with particles nearby while riding, and can be viewed, changed or removed individually on the **Saved junctions** screen (Junctions tab) - or all cleared there. If both lane-assist keys are bound to the same physical key, the toggle wins and no remember attempt is made.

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
| `gapBridgeBlocks` | `8` | Missing path blocks that can be bridged in a straight line (e.g. across a bridge deck); slider goes to 16 |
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
| `intersectionScanCells` | `2048` | Maximum lane cells explored per arm (lower = cheaper junction scans) |
| `intersectionDecisionMargin` | `6.0` | Blocks the winning road must beat the runner-up by |
| `intersectionMinArmBlocks` | `6` | Outgoing arms shorter than this are not a road choice |
| `intersectionClearBlocks` | `5.0` | Distance from the junction that counts as clear of it |
| `intersectionMergeBlocks` | `16` | Outgoing arms reconnecting within this many blocks of the junction count as one road split around an obstacle; 0 disables merging |
| `manualPathMinBlocks` | `4` | Lane blocks ahead needed before manual riding counts as a road and lane assist snaps back on |
| `stuckReleaseTicks` | `40` | Ticks without progress before lane assist lets go |
| `capManualSpeedToGear` | `true` | Cap manual W/A/S/D speed to the last selected gear (works with lane assist on or off) |
| `showHudBadge` | `true` | Show the state badge next to the hotbar |
| `showJunctionMarkers` | `true` | Mark saved junctions nearby with particles while riding |
| `extraPathBlocks` | `[]` | Extra block ids counted as road (Road Blocks selector, Lane Keeping tab) |
| `excludedPathBlocks` | `[]` | Built-in road block ids switched off (Road Blocks selector) |
| `debugParticles` | `false` | Draw the traced path in the world |
| `debugLog` | `false` | Log `[lane]` state, scan and junction lines (turn on when reporting an issue) |
| `showMessages` | `true` | Show action bar feedback |

The last junction scan line is always kept in memory for the Feedback tab's **Copy last scan** button, even when
`debugLog` is off. Saved junctions live in the same JSON under `straightJunctions`.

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
3. Real junctions ahead are detected separately: a small bubble is cut out of the lane and the remaining lane is grouped into arms - a straight road, wide road or bend leaves one outgoing arm, while a T, Y or crossroads leaves two or more. Each outgoing arm is followed by a bounded breadth-first search for the longest continuous road (following ramps, stopping at slab markers and ignoring loops/wide-road parallel columns). Arms that reconnect within `intersectionMergeBlocks` of the junction are merged, so a road split around an obstacle counts once instead of as a tie.
4. Remembered junctions override the pick: with no preferred heading, the arm closest to the incoming travel direction wins even if it is shorter or the scan was ambiguous; with one (set by pressing `J` repeatedly, or on the Saved junctions screen), the arm closest to that absolute yaw wins. Pressing `J` saves the current/nearby junction into the config. Saved junctions are marked with particles while you ride.
5. On a clear winner the horse drops to walk, steers through the junction along the chosen arm, records the junction as resolved so it cannot retrigger, and restores the remembered gear once clear.
6. On a tie, scan limit or unloaded chunk the horse walks up to the junction, shows `Manual mode - steer onto a road` and keeps walking at walk gear with steering left to the rider. As soon as it is clear of the junction, has a lane ahead and is not heading back at the junction, `Path detected` appears and lane assist snaps back on, restoring the remembered gear. Resolved junctions stay suppressed until well clear.
7. The horse's target yaw is computed toward a lookahead point on the chain, and the yaw is turned toward it with a per-gait turn limit. The override is injected into Better Horses' own ridden-rotation logic, so free look and the rest of its riding features keep working.
8. Pressing `W`, `A`, `S` or `D` while steering yields immediately, restores gear and keeps lane assist armed; releasing the keys lets it re-engage.
9. If the bend is sharper than the configured angle, the gait is shifted down through Better Horses' gear controller and restored later.
10. With Dangerous Mode off (the default), shifting to gallop while lane assist is armed is immediately undone to canter with `Max Speed not allowed with Dangerous Mode off`.
11. Riding manually with `W/A/S/D`, a small hook on `AbstractHorse.getRiddenSpeed` caps the ridden speed to the last selected Better Horses gait gear when `capManualSpeedToGear` is on, whether lane assist is armed or off, and a second hook restores that gear in the animation render state so the walk cycle matches the capped speed.
12. A HUD element after the hotbar shows the state badge (`Armed` / `Manual` / `Gallop capped` / `Capped - canter`).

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
