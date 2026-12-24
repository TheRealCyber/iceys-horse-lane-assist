# Development

## Prerequisites

- JDK 25 (Gradle can download one through the foojay toolchain resolver if missing)
- The Gradle wrapper handles Gradle itself (9.6.1)

## Build and test

```bash
./gradlew build    # jar in build/libs/
./gradlew test     # pure logic tests
```

## Dependencies

- **Fabric API** and **Fabric Loader** come from Loom (`gradle.properties`).
- **Icy's Better Horses** is pulled from the Modrinth Maven repository
  (`maven.modrinth:icys-better-horses:<version id>`); the version id lives in `better_horses_version`.
- **Icy's Lib** is not on a public Maven. For `runClient`, drop `icys_lib-...jar` (and the Better Horses jar if
  Loom does not add it) into `run/mods` after the first launch creates the folder.
- **Mod Menu** (`com.terraformersmc:modmenu`, version in `modmenu_version`) is a TerraformersMC Maven
  `compileOnly` dependency for the optional settings screen. It is not bundled or required at runtime; without
  it the `modmenu` entrypoint is simply never loaded. The screen itself uses only vanilla widgets.

## Running in-game

```bash
./gradlew runClient
```

Then, in a creative world:

1. `/give @s minecraft:dirt_path 64` and lay a road with a few corners.
2. Spawn/tame a horse, ride it, press `V` to gear up, then `L`.
3. Set `debugParticles: true` in `config/iceys-horse-lane-assist.json` to see the traced lane.

## Where things live

- `LaneAssistController` - engagement rules, per-tick loop, approach/commit/manual phases, gear management,
  feedback messages.
- `path/LanePath` - path chain walking, gap bridging and centre-line targeting. Pure Java; test it first if you
  change the algorithm.
- `path/IntersectionScanner` - junction detection (bubble + arm components) and bounded longest-road search
  (breadth-first, truncation-aware). Pure Java with synthetic-grid tests in `IntersectionScannerTest`.
- `path/ManualPathPolicy` - pure gating rules for "Path detected" while riding manually.
- `GaitPolicy` - pure Dangerous Mode gear rules (top gear capped unless Dangerous Mode is on).
- `path/LaneFollower` - yaw maths and per-gait turn limits. Pure Java.
- `path/PathProbe` - block tag probing under the horse.
- `mixin/BhHorseSteeringMixin` - the single hook into Icy's Better Horses
  (`BhHorseSteering.riddenRotation`, HEAD, cancellable).
- `LaneAssistConfig` - JSON config in the Fabric config dir (`copyOf`/`apply` used by the settings screen).
- `ModMenuIntegration` - Mod Menu entrypoint; only loaded when Mod Menu is installed.
- `IceysHorseLaneAssistConfigScreen` - tabbed vanilla-widget settings screen (draft copy, Done/Cancel/Reset).

## Conventions

- Every class/method that touches Better Horses is prefixed or named after the feature (`laneAssist$...` for
  mixin handlers).
- Keep the pure logic free of Minecraft types so it stays unit-testable.
- The mixin uses `require = 0` so a Better Horses update cannot crash the game - just disable steering.
