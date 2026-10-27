# Sable real API compilation probe

Independent Java21 / NeoForge21.1.228 source set. It does not include or replace any production Early Warning source, does not register a mod, and is not a playable jar. No stubs. CompileOnly common artifacts verify signatures, not loader/native/runtime integration. Create/Aeronautics runtime graph is a later slice.

Run with a verified Gradle9.2.1 distribution and explicit task-local JDK21:

    gradle -p probes/sable-api compileJava --no-daemon

Use a task-local GRADLE_USER_HOME. Do not run the repository's old Gradle8.1.1 wrapper under Java21. Result and dependency evidence belong in docs/migration/1.21.1-sable/DAILY.md. Successful compilation does not validate physics-thread safety, impulse units, UUID lifecycle, coordinates in a running world, or any existing feature migration.

Diagnostics are in diagnostics/. SelectorProbe and UnixSocketProbe reproduce the JDK/Windows failure without Gradle. compile-identity.ps1 verifies the two pinned official jar hashes and compiles only IdentityApiProbe; this restricted check passes, while the full NeoForge compile remains blocked. See ../../docs/migration/1.21.1-sable/BUILD-BLOCKER.md.
