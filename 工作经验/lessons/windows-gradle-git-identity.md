# Windows Gradle 产物显示 commit=unknown

- Owner：Codex；日期：2026-12-01；状态：本机复现并验证。
- 适用：Windows、Java 17/Gradle、本机命令能读取Git但构建内 `ProcessBuilder` 读取失败。
- 症状：完整编译封存成功，`radaraddon/build.properties` 和manifest却没有源码提交号。
- 证据：构建内执行 `git rev-parse --short=12 HEAD` 返回128，报 `missing config value GIT_CONFIG_VALUE_0`；Git配置计数仍存在，但空值没有传递给子进程。不是源码仓库损坏。
- 本次修复：仅当前构建进程设 `GIT_CONFIG_COUNT=0` 后以 `--no-daemon` 构建；本地Git读取恢复，包内提交为 `8eced90839ea` 且 `dirty=false`。没有改全局Git配置或用于远程认证的设置。
- 无效试法：单独换新daemon未解决；不能将unknown包直接命名为某提交后当成已核验。
- 回归：确认工作树状态，完整编译/reobf/seal；检查包内build.properties与manifest的提交号、dirty、三项封存，最后记录SHA256。只改版本资源时可复用已确认同提交的编译类再reobf/seal。
- 来源：[本轮记录](../../docs/ai/tasks/2026-12-01-hmg-stands-ammo-box.md)。环境修复不表示游戏功能已验收。
