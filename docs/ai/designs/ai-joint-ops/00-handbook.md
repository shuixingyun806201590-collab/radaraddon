# AI 联合作战设计手册（给 Grok 的一本书）

2026-10-17 起：J0–J3 / J7 / J8 / J5 / J2 已合 `integrate-20261014@542d17cd`（三包同 commit，游戏 **运行待验**）。开篇三句真相按此更新。下文其余章节仍可能写 10-16 读码时的行号，**冲突时以代码为准并回来改书**（第 7 章 §5）。技术卡登记：[TK-003](../../../../工作经验/tech/TK-003-ai-joint-ops.md)。配套策划卡：[PL-006](../../plans/PL-006-joint-ops-20261016.md)；上游 [PL-004](../../plans/PL-004-ai-strike-20261015.md)。

## 这本书怎么用
你（Grok）每接到一个"设计一型 AI 机 / AI 驱逐舰"的任务，按下面顺序：
1. 读 [第 1 章 战场与单位](01-world.md)：这型单位能装什么、AI 认得什么、不许碰什么。
2. 读 [第 2 章 脑子怎么转](02-brain.md)：它每拍在做什么决定，你改的东西会在哪一行生效，能看什么日志。
3. 对照 [第 3 章 脚本参考](03-script.md) 写程序：今天写 V1 工坊程序和船策略；积木版同时写好放 `examples/`。
4. 用 [第 4 章 联合作战思维](04-tactics.md) 决定套路，把战术翻译成格、拍、kind，并写成验收。
5. 按 [第 5 章 工作流](05-workflow.md) 建蓝图、入 jar、建场景、跑数、交付。
6. 从 [第 6 章 套路库](06-cookbook.md) 抄配置；交付前过 [第 7 章 坑与清单](07-pitfalls.md)。

一型敌人没有"改前改后各 10 轮基准数字"不算做完；写了"玩家会看到 X"却没有日志或截图证据也不算。

## 三句真相（2026-10-17，决定你能做什么）
> 空战"像飞行表演队"的根因（同目标、同瞄准点、同高度、同速度、同一侧、同一拍；死相位）与学习脑的真实状态（无模型、只管机炮扳机、RL 已暂停）见 [PL-007](../../plans/PL-007-dogfight-variety-learning-20261017.md)。

1. **积木脚本 `.blk` 已接进 V2 tick。** 飞机和已挂 V2 脑的船每拍跑 `DsBlockVm`。手册 `examples/` 与 jar 内 `data/radaraddon/ai_v2/blocks/` 用同一套块名。V1 工坊程序和旧图仍可用。游戏 **运行待验**（须双端同 jar 全退再进）。
2. **水面船可以跑脚本。** 已挂 V2 的船走积木；`xgetl` 原理图自动绑内置 `xgetl.blk`（J2）。`AiMissileShip` 只在 bind 失败时托底。水雷已从「打最近目标就放」摘掉，走 `MINE_DROP` 线几何（J8）。TAOV 仍负责开船。
3. **联合作战原语已在积木里。** 队友/被咬（J1）、齐射窗口（J3）、扇面序号（J5）、RWR/ARM/PGM/鱼雷（J7）、布雷线（J8）都有块。设计新敌人写 `.blk`，不要再开一套 Java 脑。目标预约仍在；它不再是协同上限。

## 真相表（设计前核对）
| 问题 | 现状 | 证据 |
|---|---|---|
| 敌机谁在飞 | `ai/FighterAirPilot`（七阶段空战 + 轰炸航线 + AGM/直升机）；脑方块或"幽灵驾驶员"都调它 | `block/entity/BvrAirBrainBlockEntity.java:144-176`、`ai/BvrAirGhost.java:34-80` |
| 敌机的程序从哪来 | 脑方块 `prog`；没有就按蓝图名字选默认程序（il28→轰炸、noxes+fox2→FOX2、noxes+bvr/fox3→BVR、rseji→直升机） | `BvrAirBrainBlockEntity.java:94-118, 260-335`、`deadlystrike/DsNoxesSpar.java:50-98`、`DsBomberAirframe.java:28-74`、`DsHeliAirframe.java:33-48` |
| 随 jar 的 10 份蓝图带不带程序 | **一份都不带**（无 `prog/pol/custom/dsBrainV2`）；只有 il-28 两份带 `dsBomber/dsAgm` 标记。它们跑的全是默认程序，策略难度被夹成 **1** | 蓝图 NBT 扫描；`deadlystrike/DsEngagePolicy.java:79-80` |
| 敌船谁在开 | TAOV（`ai_helm`、`naval_navigator`、`ai_manager`）；我们只加开火 | `munitions/AiCombatMass.java:322-350`、`DsShipBrain.java` 全文 |
| 导弹驱逐舰专用脑 | `xgetl` 自动 queue 内置 `xgetl.blk`（距离窗+齐射窗口+近距烟幕）；Java `AiMissileShip` 仅 bind 失败托底 | `deadlystrike/v2/DsXgetlBind.java`、`data/radaraddon/ai_v2/blocks/xgetl.blk` |
| AI 感知 | 目标=最近合法船；火控锁、来袭导弹；RWR 进快照，脚本可读 `rwr_fcr`/`rwr_search`/`rwr_in_cone` | `v2/DsSituationSnapshot.java`、`v2/blocks` 目录块 |
| 新武器 AI 会用吗 | ARM/PGM/鱼雷/空投水雷走分种类 `DsFireGate`，不按 `slot.loaded` 通配；须对应块提案。游戏运行待验 | `DsFireGate`、`DsWeaponSlot.arm/pgm/torpedo/airMine` |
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
