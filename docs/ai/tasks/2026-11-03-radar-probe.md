# PR-1 纯服务端探针 Radar Probe

- 状态：待审 / 待构建
- 来源：用户 11-03（"单独写一个纯服务端用的探针 jar，专门输出一个日志到 radar 文件夹"）
- 执行：Claude（本会话）；构建：Grok 4.6（Windows，`.\gradlew.bat -p tools\probe\radarprobe reobfJar --offline`）
- 基线：`integrate-20261014@e788420e` ｜分支：`feat/radar-probe`
- 部署：只放**服务端** mods/；不进主 jar，不 seal，不改协议/Registry/NBT/SavedData
- 相关：[TC-1](../reviews/2026-11-03-terminal-cancel-audit.md)、[TK-012](../../../工作经验/tech/TK-012-own-ship-guard.md)

## 设计
独立 modid `radarprobe`，只依赖 Forge；VS / TAOV / Early Warning 全走反射（缺了只让对应字段为 null）。监听 EntityJoin/Leave、ServerTick、ProjectileImpact（HIGHEST+LOWEST receiveCanceled）、ExplosionEvent.Start（同上）、Detonate、LivingHurt（同上）、LivingDamage；log4j 只读 appender 转录 Early Warning 诊断行。只记录，不取消、不改伤害、不动实体。后台线程写 `<server>/radar/probe-*.jsonl`。说明见 `tools/probe/radarprobe/README.md`。

## 验收
- 构建出 jar；服务端启动日志有 `[radarprobe] recording to …`；客户端未装可进服。
- 打一发导弹/炸弹/炮弹：文件里有 spawn → impact/explosion_start → end（带 verdict）；`/radarprobe mark` 行出现。
- 打 AI 飞机：`taov_hp` 行给出前后血条。
- `python tools/ai/test_radar_probe.py` 通过（Json 实类、汇总脚本、只记录契约）。

## 结果
离线测试 14 项通过；Forge 编译未跑（容器无库），实机待验。
