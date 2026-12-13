# Required full build attempt

Status: **BLOCKED before Gradle starts**. This is not a Java compilation result.

From the feature checkout, the exact baseline wrapper and build scripts were used:

```sh
JAVA_HOME=/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 bash gradlew reobfJar --offline --no-daemon
```

The wrapper requires Gradle 8.1.1, which is not cached in this environment. Its download failed with `java.net.SocketException: Network is unreachable`; see `reobfJar.log`. `--offline` governs Gradle dependency resolution after startup and does not provide a missing wrapper distribution. The checked wrapper binary has Git blob `e6441136f3d4ba8a0da8d277868979cfbc8ad796`, matching task baseline `863789e6b86a354ce432184222c224ae12f94d29`.

`sealCores`, a release jar, deployment into the user's installation, Mixin runtime application, dedicated server/client multiplayer and in-game acceptance were **NOT_RUN**. The separate `api` checks compile the listed production sources against real MC/Forge with documented external signature boundaries; they do not replace this full build or claim a working edited CBC/TAOV/VS installation.
