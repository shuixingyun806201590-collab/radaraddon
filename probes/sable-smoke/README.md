# Isolated Sable smoke-test skeleton

Status on 2026-11-11: **source prepared; Java/API compilation and startup NOT RUN**. The actual offline Gradle attempt failed before Java compilation because ModDevGradle was not cached. This project is not Early Warning, not a migrated production jar, and not ready to put in a modpack.

## What is implemented

- Separate `sable_smoke` mod ID, NeoForge registration, Java 21, Minecraft 1.21.1, NeoForge 21.1.228 and exact Sable 2.0.6 / Companion 1.6.0 declarations.
- `/sable_smoke plot <x> <y> <z>` requires permission level 2. The input is a **plot-space point in the command source's dimension**, not an ordinary world position. It queries only a loaded sublevel, reads its UUID, copies one logical pose and checks numerical forward/inverse transformation of that point. No body is `NOT_RUN`, not a passing test. The tolerance is squared Euclidean error <= 1e-12 (distance <= 1e-6 blocks).
- No world writes, force-load tickets, impulses, registrations of game content, deployment or existing-save access. No launch configuration is provided until dependency bytes and a fresh disposable world setup are verified.

A later `PASS_READ_ONLY` message means only a non-null UUID and numerical round trip for that one pose/point. It does not prove world-space correctness, UUID lookup/lifecycle stability, synchronization, nested structures, native physics, client behavior or gameplay. The command itself has not been executed in Minecraft.

## Dependency boundary

`runtime-candidates.json` is explicitly **UNRESOLVED**, not a lockfile. The official Sable source bundles Companion, Veil and Rapier via JarJar. Create and Flywheel are optional/client-side in Sable's mod metadata, so the minimal Sable probe must not blindly pull every POM item as a required game mod. This does not remove Create/Aeronautics from the full migration: their integration remains required and unverified in a later profile.

The platform runtime dependency is exact and non-transitive. This is a candidate for inspection, not proof that JarJar contains the entire runtime closure. Validate the actual NeoForge release jar, every embedded jar and any external requirements before creating a launch task. Do not silently substitute `sable-common` or add another Companion runtime copy.

## Byte inventory

Python 3.11+ is required for the standard-library TOML parser. With a local jar obtained through an authorized official download:

    python3 diagnostics/inspect_runtime.py /task/artifacts/sable-neoforge-1.21.1-2.0.6.jar --expect-mod sable --expect-version 2.0.6

This reads ZIP entries in memory, checks root mod ID/version, rejects duplicate entries/mod IDs and malformed/missing nested JarJar identities, and reports SHA-256 for actual bytes. It does not download, extract or execute jars. Output stays `INSPECTED_NOT_RESOLVED`: hashes are byte identity, not upstream authenticity, licensing, full external dependency resolution or startup proof. A package named `common` can itself contain mod metadata (Companion does); the tool checks the supplied identity, not filename classifiers.

    python3 diagnostics/test_inspect_runtime.py -v

The unit tests use synthetic ZIP fixtures only. Separately, the real cached Companion 1.6.0 inventory and the rejection of the real Sable 2.0.6 common jar are recorded in the dated migration evidence.

## Next validation

1. Restore access to an authorized official JDK/runtime source, or recover the previously verified toolchain on its original executor. Current task workspace retains the November 9 Gradle distribution but not the November 10 JDK/complete dependency cache. Do not assume a path from another task exists here.
2. With a complete verified JDK 21 and Gradle 9.2.1, compile this project using `-p probes/sable-smoke compileJava`, explicitly binding both Gradle JVM and toolchain as in `../sable-api/compile.py`. That runner itself always targets `sable-api`; do not call it and report a smoke-project pass.
3. Obtain and inspect actual runtime/JarJar bytes, record licenses and SHA-256, resolve a complete Gradle graph, and add dependency verification/locking before a server run. Official downloads returned HTTP 403 today; no bypass was attempted.
4. Add a temporary server run directory and check startup in a newly created disposable world only. Do not automatically accept new legal terms, open an existing world, or deploy this jar.
5. Prepare a known Sable sublevel, invoke the command in its plot coordinates, then expand to actual UUID lookup/lifecycle, independent coordinate oracles, physics, client and Create/Aeronautics tests. Preserve all original migration acceptance cases.
