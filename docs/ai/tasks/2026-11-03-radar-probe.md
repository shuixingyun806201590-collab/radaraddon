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

## HF-1 热补丁（1.1.0，用户 11-03"先用纯服务端 jar 打个补丁，继续检测"）
- 分支 `feat/probe-hotfix-wp1`。线上 Early Warning（a9742c93 起）`BlastWorldPoint.worldOrNull` 与 WP-1 修前相同、未 seal/混淆。
- 探针加 Mixin（字符串目标、HEAD、remap=false、require=0、配置 required=false），反射调 `ProbeHotfix.blastPoint`：点不在被点名船的船坞盒（2 格余量）内 → 原样返回（世界点不再被甩到 2.7e7）；真船坞点 / 无船 / 无盒 / 开关关 → 原方法。每次拦下写 `hotfix_blast_point`；`/radarprobe status` 显示 checked/caught；`hotfixBlastPoint=false` 关闭。
- 本模组爆炸的结论改为 `BURST_EW_SERVICE`（拆块看 `[weapon-destruction]` 行），不再误报"没见效果"。
- 验收：服务端只换探针 1.1.0；打防空弹空爆，`hotfix_blast_point` 行出现且对应 `[weapon-destruction] blast` 坐标正常。Early Warning 部署 WP-1 后补丁不再触发，可关。
- 离线：`test_radar_probe.py` 25 项通过（真实 ProbeHotfix + 桩）；Forge 编译未跑。

## Windows 1.1.0 构建交付（GPT，2026-11-03）
- 源码0c481632；Java17/Forge47.2.0，独立离线reobfJar成功，无代码修正。test_radar_probe.py共25项通过；CRC、1.1.0版本、MixinConfigs入口及ProbeHotfix/目标Mixin类检查通过。
- 产物38739字节，SHA256 45CD0E2A83E895ADBE6710DE6BB4541789B2645C3365BAED73C6527C9F26ED4A；已复制C:/Users/3k9s/Desktop/radar-probe-1.1.0.jar，未装入mods。旧桌面1.0.0保留。
- 用户随后要求构建主包：0.1.5.4@0c481632已覆盖海猴，含WP1正式修复；主包未混入探针。专用服未同步；探针实际织入、checked/caught计数、联机与爆炸行为仍运行待验。

## Windows 1.1.3 构建交付（GPT，2026-11-04）
- 源码：integrate-20261014@5226c679；Java17/Forge47.2.0，独立 reobfJar --offline 成功，无源码修改。
- test_radar_probe.py：46 项通过（含 HF-1/HF-2、TAOV 识别、近炸扫掠/起爆距离）；测试脚本末尾 Forge NOT_RUN 仅指脚本自身，独立 Forge 构建已通过。
- 产物 radar-probe-1.1.3.jar，50157 字节；SHA256 6902EFC32005BDA9FF1A5A16DE0703ECC627144CE62C5D14A9894D36B8D748CE。CRC、版本、两个 Mixin 入口、近炸观察类及主包隔离检查通过。
- 已复制到 C:/Users/3k9s/Desktop/radar-probe-1.1.3.jar 并核对哈希。保留桌面旧版本；未部署、未重建或替换主包。服务端重启、热补丁织入、fuze_watch 实际回执仍运行待验。
