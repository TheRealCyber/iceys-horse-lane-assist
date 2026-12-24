# Compatibility

## Minecraft versions

| Minecraft | Status | Notes |
|---|---|---|
| **26.3** | Primary target | Built and tested against 26.3 (`fabric.mod.json` declares `>=26.3 <26.5`) |
| **26.4** | Supported | Same mixin surface; recompile against the 26.4 branch of the dependencies if Better Horses changes internals |
| **26.4.1** | Supported | Patch release of 26.4 - the version range accepts it |

The mod jar is compiled once against 26.3. Fabric's version range (`>=26.3 <26.5`) lets it load on 26.4/26.4.1.
Mixin surfaces used: `BhHorseSteering.riddenRotation` (Better Horses, steering), `AbstractHorse.getRiddenSpeed`
(vanilla, manual speed cap), `BhEquineGait.advanceFor` (Better Horses, gait animation) and Better Horses'
`BhGears.riddenSpeed`, `IHorseData`, `BhHorseKind` and `HorseGearController` at runtime. All mixins use
`require = 0`.
If Icy's Better Horses changes the classes this add-on hooks into between branches, a 26.4 build may be needed:

1. In `gradle.properties`, set `minecraft_version=26.4`, `loader_version=0.20.1`, `loom_version=1.20.2`,
   `fabric_api_version=0.169.4+26.4`.
2. Point `better_horses_version` at a Better Horses 26.4 build (and, if Mod Menu's API changes there, set
   `modmenu_version` to the matching release).
3. `./gradlew build`.

## Dependencies

| Mod | Required | Version |
|---|---|---|
| Fabric API | yes | matching your Minecraft version |
| Icy's Better Horses | yes | 2.1.8+ |
| Icy's Lib | yes (through Better Horses) | 1.2.0+ |
| Mod Menu | no | optional settings screen; compile-time API 21.0.3 for MC 26.3 |

## Loader support

Fabric only. The add-on is client-side (`"environment": "client"`), which means it works in singleplayer and
on multiplayer servers - the server does not need it installed. The HUD badge, settings screen, junction memory
and manual speed cap are all client-side as well.
