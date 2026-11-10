# Sable real API compilation probe

Independent Java21 / NeoForge21.1.228 source set. It does not include or replace any production Early Warning source, does not register a mod, and is not a playable jar. No stubs. CompileOnly common artifacts verify signatures, not loader/native/runtime integration. Create/Aeronautics runtime graph is a later slice.

Run with a verified Gradle9.2.1 distribution and explicit task-local JDK21:

    gradle -p probes/sable-api compileJava --no-daemon

Use a task-local GRADLE_USER_HOME. Do not run the repository's old Gradle8.1.1 wrapper under Java21. Result and dependency evidence belong in docs/migration/1.21.1-sable/DAILY.md. Successful compilation does not validate physics-thread safety, impulse units, UUID lifecycle, coordinates in a running world, or any existing feature migration.

Diagnostics are in diagnostics/. SelectorProbe and UnixSocketProbe reproduce the JDK/Windows failure without Gradle. compile-identity.ps1 verifies the two pinned official jar hashes and compiles only IdentityApiProbe. See ../../docs/migration/1.21.1-sable/BUILD-BLOCKER.md for dated results.

On the affected task environment, compile.ps1 provides a process-only compatibility option. Pass explicit JdkHome, GradleHome, GradleCache and SocketFallbackDirectory paths. The last path must be an absent child of your authorized task directory; do not create it. Actual JDK21 PipeImpl catches the failed AF_UNIX listener bind and falls back to TCP loopback. Both Selector providers pass with this configuration. This does not repair AF_UNIX or change OS permissions. The runner restores its environment variables in finally; do not save this setting globally.

Linux restricted identity check: `bash diagnostics/compile-identity.sh ARTIFACT_DIRECTORY OUTPUT_DIRECTORY`. JAVA_BIN may select an explicit Java 21 binary. Requires the real jdk.compiler and jdk.jdeps modules and sha256sum; verifies pinned jar hashes before compilation. Uses explicit classpath entries and Java 21 source/target against the current runtime modules, not --release/ct.sym. This is not a complete JDK/toolchain, NeoForge or runtime test.

## Linux full API compile runner

`compile.py` requires Python 3, a complete, previously SHA-256-verified JDK 21, and the previously verified Gradle 9.2.1 distribution. It does not download or install tools. Supply a task-local Gradle cache you trust: Gradle still reads that cache's properties and init scripts; this is an isolated probe project, not a hermetic build.

    python3 probes/sable-api/compile.py --jdk-home "$JDK_HOME" --gradle-home "$GRADLE_HOME" --cache "$TASK_ROOT/gradle-cache"

If the execution environment supplies an authorized HTTP proxy for HTTPS traffic, add `--proxy-from-env`. This reads the current `HTTPS_PROXY` (or `https_proxy`), rejects credentials and unsupported URL forms without echoing them, and passes process-local HTTP/HTTPS proxy properties to Gradle. It overrides stale proxy values inherited through GRADLE_OPTS; it does not invent a proxy, bypass restrictions, or change system settings. Do not save ephemeral proxy ports in this repository.

If that environment requires its existing authorized Java trust store, add `--trust-store "$JAVA_TRUST_STORE"`. No certificates are installed and TLS verification remains enabled. The explicit JDK is bound to both the Gradle JVM and the compiler toolchain, with automatic toolchain detection/download disabled. Global JAVA_HOME and the caller's environment are unchanged.

Add `--info` for diagnostic logs or `--offline` after dependencies/artifacts have already been resolved. The runner only requests `compileJava`; no mod registration, game launch, world load or deployment is performed.

Offline runner tests:

    python3 probes/sable-api/diagnostics/test_compile_runner.py -v

2026-11-10: a fresh cloud API compile passed in 2m46s (two tasks executed). Runner re-verification and remaining runtime gaps are recorded in the migration DAILY and dated evidence. This is not a migrated/playable Early Warning build.
