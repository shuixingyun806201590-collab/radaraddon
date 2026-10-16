# seal tool

`sealtool.SealJar` encrypts the three kernel `*Work.class` files after `reobfJar`.

Key: 32-byte file **outside git**, path from Gradle property `ewSealKeyFile` in `$GRADLE_USER_HOME/gradle.properties`. Not an environment variable. On Windows use forward slashes (`C:/Users/...`), because `\` is an escape in Java properties.

Nonce: 12 random bytes (`SecureRandom`) per `.dat` on every build.

Missing key: `compileJava` still works; `sealCores` fails with `缺 ewSealKeyFile，不能出可部署包`.

Do not commit the key file. Do not write key bytes into docs, tests, or logs — fingerprint only (SHA-256 first 8 hex).
