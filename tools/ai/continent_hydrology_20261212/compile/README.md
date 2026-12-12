# Joint continent-consumer compilation

`compile_consumers.py` performs one `javac --release 17` invocation over 49 real production source files: every continent implementation except the unchanged global pack-registration entry point; the zone/snapshot dependencies; the real campaign zone configuration and saved spec; DH continent water, colour and mesh consumers; and four real Mixins (three changed in this task, plus the existing noise-wrapper Mixin).

This covers `ContinentTerrainEvents`, `ContinentWorldOverlay`, `ContinentField`, `ContinentSurface`, the early chunk-generation helpers and `DhGroundContinent` together. Implicit source compilation and annotation processing are disabled. Minecraft, Forge, Mixin and transitive dependency types come from real jars; no Minecraft, density, water, persistence or chunk-generation class is replaced.

## Reproduce

From the repository root, with the task's prepared runtime directories:

```sh
python tools/ai/continent_hydrology_20261212/compile/compile_consumers.py
```

For another machine:

```sh
python tools/ai/continent_hydrology_20261212/compile/compile_consumers.py \
  --runtime /absolute/path/to/minecraft-runtime \
  --jdk /absolute/path/to/jdk17 \
  --forge-runtime /absolute/path/to/forge-runtime \
  --extra-classpath /absolute/path/to/night-config-core-3.6.4.jar
```

The Minecraft runtime directory must contain `classpath.txt`, whose single line is the platform-separated classpath of the real mapped Minecraft 1.20.1 jar and its dependencies. Without `--jdk`, it also supplies `jdk-home.txt`. The Forge directory must contain `eventbus.jar`, `fmlcore.jar`, `fmlloader.jar`, `forge-universal.jar`, `javafmllanguage.jar` and `mixin.jar`; real optional dependency jars placed in its `dependencies/` directory are also used. `--extra-classpath` is repeatable and accepts a platform-separated list.

The required Night Config core artifact used here is `com.electronwill.night-config:core:3.6.4`, downloaded unchanged from `https://repo.maven.apache.org/maven2/com/electronwill/night-config/core/3.6.4/core-3.6.4.jar`. The Forge runtime is the prepared Forge 47.2.0/Mixin 0.8.5 classpath. The Forge loader's official POM also names `net.minecraftforge:mergetool:1.1.5:api`; its unchanged 2,572-byte jar in `dependencies/` supplies `Dist` and `OnlyIn`, avoiding missing-annotation warnings. Exact SHA-256 hashes for every jar are in the generated manifest.

## Explicit scope limits

Three sources in `facades/` expose only these APIs of unrelated global registration entry points:

| Facade | Exposed API | Excluded work |
| --- | --- | --- |
| `RadarAddonMod` | Actual `MOD_ID` value and a real SLF4J logger | Whole-mod global registration |
| `ContinentTerrainSetup` | `PACK_ID`, delegated to the real `TerrainPackPolicy` | Unchanged Forge pack discovery/registration |
| `ZoneTerrainSetup` | `PACK_ID`, delegated to the real `TerrainPackPolicy` | Unchanged Forge pack discovery/registration |

These classes are never part of the mod deliverable. No generation, persisted-world or configuration logic is implemented in a facade. This check is **not** a full mod build, reobfuscation, Forge startup, Mixin transformation or behavioral test; those have separate evidence. The main mod's unchanged pack registration relies on Forge-patched runtime APIs and is not validated by this mapped-vanilla compile.

## Exact-base dependency sources

The sparse workspace needed these unchanged production files from repository `shuixingyun806201590-collab/radaraddon`, commit `0ff48850d43c8dd5793fec512f799ece2b5016e8`. In a complete checkout they already exist. Their Git blob hashes were verified after download:

| Relative to `src/main/java/com/yourname/radaraddon/` | Git blob SHA-1 |
| --- | --- |
| `campaign/CampaignZoneConfig.java` | `937d3af0b03921e709cf53d8a20931300fe2c412` |
| `dhground/DhGroundColours.java` | `8e090d46cba7cc79671f8872ce41e48da3d7667f` |
| `dhground/DhGroundMeshMath.java` | `4a1aa3a27409a2d3e399c2cee3362bf7f434e443` |
| `dhground/DhGroundFineSurface.java` | `9e8e579994801a2de12ba3e85c8f76bf37f5f988` |
| `dhground/DhGroundSplit.java` | `adcd14bf3eb02db5d24b5370d13e3aaccbc5a7a5` |

## Recorded output

`javac.log` and `result.json` beside this document preserve the final compiler output and compact scope/result record outside ignored build directories. `build/command.json` records the complete argument array. `build/manifest.json` records all 49 production source SHA-256 hashes, facade hashes and reasons, real dependency-jar hashes, compiler exit status and generated class count. It refuses a passing result if any production source changes during compilation. The observed run generated 75 class files with no compilation errors or missing-type warnings. Compiler deprecation notes are retained as emitted by the real APIs.
