# seal tool

`sealtool.SealJar` encrypts the three kernel `*Work.class` files after `reobfJar`.

Key: 32-byte file **outside git**, path from Gradle property `ewSealKeyFile` in `$GRADLE_USER_HOME/gradle.properties`. Not an environment variable. On Windows use forward slashes (`C:/Users/...`), because `\` is an escape in Java properties.

Nonce: 12 random bytes (`SecureRandom`) per `.dat` on every build.

Missing key: `compileJava` still works; `sealCores` fails with `缺 ewSealKeyFile，不能出可部署包`.

Do not commit the key file. Do not write key bytes into docs, tests, or logs — fingerprint only (SHA-256 first 8 hex).

## core obfuscation (B2, opt-in)

`obftool.ObfuscateCores` (source set `obftool`, `tools/seal/obf/`) renames the
**private** members of the core packages and strips debug info, so a decompiled
release jar does not read back as source. It is **off by default**.

Enable per build:

    gradlew reobfJar --offline -PewObfuscate=true

Without `-PewObfuscate=true` the task is never wired into the graph and the deploy
flow stays exactly `reobfJar -> sealCores` (byte-for-byte as today). When enabled it
runs **after `reobfJar`** (SRG names present) and **before `sealCores`** (so the sealed
`*Work` classes are obfuscated then encrypted). Add `-PewObfuscateLines=true` to also
drop `LineNumberTable`; by default line numbers are kept so release crash lines stay
readable.

Scope (see `obfuscate-keep.txt`):

- **Core packages:** `radar`, `sensor`, `flight` (+`prediction`), `guidance` (+`aam`),
  `aam`, `ew`.
- **Renamed:** private fields and private methods only.
- **Stripped:** `LocalVariableTable`, `LocalVariableTypeTable`, `SourceFile`,
  `SourceDebugExtension`, `MethodParameters` names (and `LineNumberTable` only with
  `-PewObfuscateLines=true`).
- **Never touched:** anything public/protected/package-private (API, cross-package
  callers, Mixin targets, reflection targets), `@SubscribeEvent` /
  `@Mod.EventBusSubscriber` handlers, Forge-registered classes (packets, block
  entities, menus, entities), record components, enum constants, `serialVersionUID`,
  synthetic / `lambda$*` / `access$*` members, the three sealed `*Work` class names,
  and the kernel `findStatic` entry points (public, so kept automatically). Class names
  are never renamed at all.

**Mapping file:** written next to the jar as `<jar>.obfmap.txt` under `build/` (never
inside the jar). Keep this per-release to decode release stack traces.

**ASM:** taken offline from ForgeGradle's own classpath (it already loads ASM for
reobf) via the class' code-source location — no new remote dependency. If ASM is not
found, `obfuscateCores` fails loudly; the default (non-obfuscated) build is unaffected.

**Deterministic:** same input jar -> same renames and same mapping file (rewritten
entries use a fixed timestamp). Sealing itself still uses a random GCM nonce per
`.dat`, as before.
