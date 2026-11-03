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

## Windows 构建复核（GPT，2026-11-03）
- 源码：整合线 f1f391c6；Java 17、Forge 47.2.0、离线 reobfJar 成功，无需修改接口。
- 独立产物：tools/probe/radarprobe/build/libs/radar-probe-1.0.0.jar，33606 字节；SHA256 843B8D03EBC26F8041DB1A6A9E5B0979720C68079839A788767E653E1B59B26A。CRC、版本1.0.0、客户端可缺省元数据与主包隔离检查通过。
- test_radar_probe.py：14 项通过。主包单独 reobf/seal 成功，未包含探针类。
- 用户指定探针只复制桌面：C:/Users/3k9s/Desktop/radar-probe-1.0.0.jar，已复制并核对哈希，未部署。服务端启动、客户端不装入服、实际弹药时间线及血量回执均运行待验。海猴仅替换主模组。
