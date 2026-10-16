# AI 联合作战设计手册（给 Grok 的一本书）

2026-10-16，Claude Fable 5.1 编。事实按整合线 `integrate-20261014@e3956777` 读代码核过，路径相对 `src/main/java/com/yourname/radaraddon/`；代码会变，**行号冲突时以代码为准并回来改书**（第 7 章 §5）。技术卡登记：[TK-003](../../../../工作经验/tech/TK-003-ai-joint-ops.md)。配套策划卡：[PL-006](../../plans/PL-006-joint-ops-20261016.md)；上游 [PL-004](../../plans/PL-004-ai-strike-20261015.md)。

## 这本书怎么用
你（Grok）每接到一个"设计一型 AI 机 / AI 驱逐舰"的任务，按下面顺序：
1. 读 [第 1 章 战场与单位](01-world.md)：这型单位能装什么、AI 认得什么、不许碰什么。
2. 读 [第 2 章 脑子怎么转](02-brain.md)：它每拍在做什么决定，你改的东西会在哪一行生效，能看什么日志。
3. 对照 [第 3 章 脚本参考](03-script.md) 写程序：今天写 V1 工坊程序和船策略；积木版同时写好放 `examples/`。
4. 用 [第 4 章 联合作战思维](04-tactics.md) 决定套路，把战术翻译成格、拍、kind，并写成验收。
5. 按 [第 5 章 工作流](05-workflow.md) 建蓝图、入 jar、建场景、跑数、交付。
6. 从 [第 6 章 套路库](06-cookbook.md) 抄配置；交付前过 [第 7 章 坑与清单](07-pitfalls.md)。

一型敌人没有"改前改后各 10 轮基准数字"不算做完；写了"玩家会看到 X"却没有日志或截图证据也不算。

## 三句真相（2026-10-16，决定你能做什么）
1. **积木脚本 `.blk` 还没接进游戏。** 编译器、虚拟机、162 项测试都在（`deadlystrike/v2/blocks/`），但没有任何游戏代码调用它。今天能让飞机"按你的逻辑"飞的，只有 **V1 工坊程序**（脑方块 `prog` 里的节点图）和 V2 脑资产里的内置模块 + 旧图；而且只有飞机在跑。
2. **水面船没有脚本。** TAOV 负责开船；我们的船脑每 10 拍做一件事：选最近合法目标 → 锁够拍数 → 把策略允许的、装填好的挂架按 `salvo` 数打出去，不分武器种类、没有包线（`deadlystrike/DsShipBrain.java:84-121`）。给船挂 V2 脑等于让它什么都不做（`:67`）。
3. **多机协同今天只有"目标预约"。** 同队对一个目标最多 2（小）/ 4（大）架追（`ai/TacticalConfig.java:16-19`）。没有长机僚机、没有齐射同步、没有互保、没有队友位置输入。双机互保、饱和齐射、鱼雷扇面、野鼬 + 打击机、布雷线都需要 PL-006 的原语；在那之前只能做"近似版"（第 6 章每条都写了近似版怎么配）。

## 真相表（设计前核对）
| 问题 | 现状 | 证据 |
|---|---|---|
| 敌机谁在飞 | `ai/FighterAirPilot`（七阶段空战 + 轰炸航线 + AGM/直升机）；脑方块或"幽灵驾驶员"都调它 | `block/entity/BvrAirBrainBlockEntity.java:144-176`、`ai/BvrAirGhost.java:34-80` |
| 敌机的程序从哪来 | 脑方块 `prog`；没有就按蓝图名字选默认程序（il28→轰炸、noxes+fox2→FOX2、noxes+bvr/fox3→BVR、rseji→直升机） | `BvrAirBrainBlockEntity.java:94-118, 260-335`、`deadlystrike/DsNoxesSpar.java:50-98`、`DsBomberAirframe.java:28-74`、`DsHeliAirframe.java:33-48` |
| 随 jar 的 10 份蓝图带不带程序 | **一份都不带**（无 `prog/pol/custom/dsBrainV2`）；只有 il-28 两份带 `dsBomber/dsAgm` 标记。它们跑的全是默认程序，策略难度被夹成 **1** | 蓝图 NBT 扫描；`deadlystrike/DsEngagePolicy.java:79-80` |
| 敌船谁在开 | TAOV（`ai_helm`、`naval_navigator`、`ai_manager`）；我们只加开火 | `munitions/AiCombatMass.java:322-350`、`DsShipBrain.java` 全文 |
| 导弹驱逐舰专用脑 | 只对原理图 `xgetl`：3 发虚拟弹齐射、30 秒冷却、烟幕扇 | `deadlystrike/DsMissileShipAirframe.java:29-43`、`ai/AiMissileShip.java:49-60, 317-411` |
| AI 感知 | 目标=最近合法船；火控锁、来袭导弹；RWR 已按玩家同款采样进 V2 快照但**没有节点读** | `FighterAirPilot.java:2941-2983`、`v2/blocks/DsBlockSense.java:8-18` |
| 新武器 AI 会用吗 | 反舰/反辐射/水雷/鱼雷/精确制导：**飞机一律不会**；船只会在"打最近目标"时把装填的挂架一股脑放掉 | `LaserPodRackScan.fire :869-1045`、`FighterAirPilot.java:3079` |
| 机动参数生效吗 | 旧图/积木的转弯度数、爬升秒数到执行器被丢掉，航迹和"飞向目标"一样 | `v2/DsActionProposal.java:7-15`、`FighterAirPilot.java:3069-3071` |
| 能看什么日志 | `[ai-rwr]`（`/radar_diag airwr on`）、`[radar-evade]`、`[AamSeeker] LOST`、`[bench]`；**飞行脑本身不打日志**，没有 `/radar_diag ai` | 第 2 章 §5 |
| 基准 | `/radar_bench run <场景> [轮] [种子]`（权限 2），场景在 jar 内；三个现成场景单位 `unset` | `bench/BenchCommands.java:17-96` |

## 目录
- [01 战场与单位](01-world.md)
- [02 脑子怎么转](02-brain.md)
- [03 脚本参考](03-script.md)
- [04 联合作战思维](04-tactics.md)
- [05 设计工作流](05-workflow.md)
- [06 套路库](06-cookbook.md)
- [07 坑、清单、术语](07-pitfalls.md)
- [示例脚本](examples/README.md)
