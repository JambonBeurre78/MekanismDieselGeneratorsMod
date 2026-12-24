<!-- banner placeholder -->

# Mekanism Diesel Generators

Big, loud, realistic engine generators for **NeoForge 1.21.1** (a Forge 1.20.1 port lives on the `port/1.20.1` branch of
the main project), built to sit next to Mekanism and Create.

- CurseForge: https://www.curseforge.com/minecraft/mc-mods/mekanism-diesel-generator
- Modrinth: https://modrinth.com/mod/mekanism-diesel-generators
- Discord: https://discord.gg/s3vz8nFWxE

## What it adds

- **Multiblock gensets**: inline-6, V8, V12 and V16 diesels, a petrol V8, a helicopter turboshaft, a gas turbine with a
  heat recovery boiler and a 777-block marine two-stroke. Every engine has its own sounds, smoke, control panel and real
  fuel consumption.
- **Create drive**: a 1.9 TDI, three-phase motors and generators, small engines driving Create shafts.
- **Process machines**: oil pumpjack, oil press, biodiesel reactor, engine oil blender and fuel production machines.
- **Refinery and offshore platform**: a full generated refinery site and an offshore platform with their own plumbing.
- **Cooling towers, exhaust lines** and the pipes, cables and high voltage lines to tie it all together.
- **Ponder scenes** (English only) and an in-game guide book.
- **Integration API**: MachineInfo, ComputerCraft: Tweaked peripherals and KubeJS support.

## Requirements

- Minecraft 1.21.1, **NeoForge 21.1.x**, Java 21.
- **Create** is required.
- Optional, supported when present: Mekanism (and Mekanism Generators), Modern Industrialization, PneumaticCraft,
  CC: Tweaked, Jade, EMI / JEI, GuideME, AE2, KubeJS.

## Building from source

Java 21.

```bash
./gradlew build                 # build/libs/mekanismdieselgenerators-<version>.jar
./gradlew runGameTestServer     # in-game tests, all must pass
./gradlew test                  # unit tests, if present
./gradlew runData               # regenerates the recipes (src/generated) after a recipe change
./gradlew runClient
```

Optional mods for the dev client are set in `gradle.properties`; `-Pcompat_mods=true` and `-Pcreate_only=true` run the
game tests with other mod sets.

This repository contains the mod's source code only. The generated models, textures and sounds under
`src/main/resources` are produced by the author's asset pipeline, which is not part of this repository.

## Translating

Language files are in `src/main/resources/assets/mekanismdieselgenerators/lang/`. Copy `en_us.json`, translate the
values and open a pull request. Ponder scenes stay English only.

## Contributing and forks

Pull requests and forks are welcome: read [CONTRIBUTING](.github/CONTRIBUTING.md). See also
[CHANGELOG.md](CHANGELOG.md), [SECURITY.md](SECURITY.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).

## License

Apache License 2.0 (`LICENSE`), Copyright 2026 JambonBeurre78. Forks, ports and reused code must keep the license and
notices and credit "Based on Mekanism Diesel Generators by JambonBeurre78". Releases up to 1.3.1 were MIT.

## Credits

Some textures are derived from Mekanism and Mekanism: More Machine (MIT) and the fluid pipe textures from GregTech CEu
Modern (LGPL-3.0): see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Thanks to the players whose ideas and bug reports shaped the mod.
