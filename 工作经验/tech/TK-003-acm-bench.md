# TK-003 ACM 空战大脑：开关、对比测试、看日志

- 状态：已实现（默认关），游戏内待验｜首次：2026-10-17｜最近复发：无｜耗时：1 轮
- 关键词：ACM 空战大脑 radar_acm radar_bench 基准 对比测试 训练 -acm.csv 2v2 1v1 tier 新兵 老手 王牌 omega 转弯变慢
- 牵涉模块：`ai/acm/`（大脑）、`ai/acm/maneuver/`（机动/能量/性格）、`bench/`（基准与 `-acm.csv`）、`ai/FighterAirPilot`（唯一接入点）
- 相关任务卡 / 经验：[PL-008](../../docs/ai/plans/PL-008-acm-brain-20261017.md)、[ACM 任务卡](../../docs/ai/tasks/2026-10-17-pl008-acm-brain.md)、[A0 测量](../../docs/ai/tasks/2026-10-17-pl008-a0-acm-metrics.md)、[EW-11 基准](../../docs/ai/tasks/2026-10-15-ew11-ai-benchmark.md)；代码 `integrate-20261014@9e499e21` 起

## 给 Grok：命令
| 命令 | 作用 |
|---|---|
| `/radar_acm status` | 看开关、难度档、机动插件是否已挂 |
| `/radar_acm on` / `off` | 开/关新大脑（存档保存，默认关；关时与旧行为逐行相同） |
| `/radar_acm tier rookie\|veteran\|ace\|mixed` | 难度档，默认 mixed（每架按船号随机性格） |
| `/radar_acm aggression <0–1>` | 服务器总激进度（影响 Rne–Rmax 之间开不开火），默认 0.5 |
| `/radar_bench units` | 列出可用 TAOV 飞机单位名 |
| `/radar_bench probe` | 按 `s1_2v2_fighter` 的单位跑 1 局试水 |
| `/radar_bench run s1_2v2_fighter [局数] [种子]` | 正式跑 N 局 |
| `/radar_bench status` / `stop` | 看进度 / 中止 |

**不要用 `/cai spawn` 刷两队来测或训练**：刷出的机多半同阵营同 IFF 不会互打，也没有计分和清场。对战一律走 `/radar_bench`（自动刷红蓝、设 IFF、起飞稳定、开打、计分、清场、下一局）。

## 对比测试（新旧大脑各 20 局）
1. 部署含 ACM 的 jar（`031426d9` 或之后）。单位可直接写在 `run/probe` 命令里（见下方训练段）；若想写死在场景里：`src/main/resources/radaraddon/bench/s1_2v2_fighter.properties` 里 `blue.units=` / `red.units=` 现在是 `unset`；进游戏 `/radar_bench units` 挑两种**带本模组空空弹挂架**的战斗机，写成 `blue.units=<命名空间:名字>*2`、`red.units=<命名空间:名字>*2`（1v1 写 `*1`），提交后重新 `reobfJar --offline` 部署（单位在 jar 资源里，改了必须重打包）。
2. 单人存档进维度 `radaraddon:arena_sea`，人站在两队中点（0,200,0）512 格内；确认没有竞技场比赛在跑。
3. `/radar_bench probe` 跑 1 局：`-acm.csv` 里 `blueAamLaunched+redAamLaunched > 0` 才继续；为 0 就停，贴日志和 `/radar_bench status`。
4. 旧大脑基线：`/radar_acm off` → `/radar_bench run s1_2v2_fighter 20 1001`。
5. 新大脑：`/radar_acm on`、`/radar_acm tier mixed` → 同一命令再跑 20 局；再 `tier ace` 跑 20 局。**种子保持 1001**，三组才可比。
6. 结果在 `<存档>/radaraddon/bench/`：主 CSV（29 列）、`-acm.csv`（27 列，空空弹发射/命中/击杀、来袭/生还、按武器的损失、交战时长、平均发射距离）、汇总文件末尾 `acm.*` 行。把三组的 `-acm.csv` 和汇总交回，ABORT 超过 2 局要逐局写原因。
7. 对比以 `-acm.csv` 为准：ACM 开后空空弹会写发射舰号，主 CSV 的击杀归属口径和关时不同。

## 看日志（`[acm] ship=<id> …`，每机每 100 拍最多 8 行，发射行不限）
- `launch <弹种> tgt=<船号> r=<距离> rmax=… rne=… tof=<预计飞行拍>`：开火时距离与包线；正常 r ≤ rmax，多数在 rne 附近。
- 防御模式名：`drag`（导弹能量不足，掉头背飞拖）、`beam`（转到导弹视线侧面 + 下降 + 箔条，多普勒陷波）、`break`（剩余约 2.5 秒内急转 + 按弹种放箔条/热焰）。
- `maneuver A->B bfm=… brain=…`：机动切换（纯追/提前/滞后/悠悠/急转/剪刀/拉开/垂直）。
- `energy v=… turn=… omega=…`（每 200 拍）：急转后 v 与 omega 下降、平飞回升 = 能量模型在起作用。

## 不变量
- `/radar_acm off` 时 `FighterAirPilot` 的旧路径不得被改动（测试有源码守卫）；ACM 只是接入点后的新分支。
- ACM 感知只能来自本机雷达/虚拟机头雷达、RWR、目视（≤2000 格且有视线）、同队数据链；不得读 `target_ship` NBT、`RadiatingEmitterIndex`、遍历全部船选目标（`check_ai_sense_guard.py` 覆盖 `ai/acm` 与 `ai/acm/maneuver`）。
- 导弹与干扰弹只走真实挂架；无发射器的 ACM 机不放干扰弹（不生成诱饵云）。
- 被 ACM 限过的 TAOV 转弯角速度：离开 ACM / 关 ACM / 停服前（`ServerStoppingEvent`）必须恢复原值；原值按船号只取会话内第一次读到的。

## 常见问题
- **关了 ACM 后飞机转弯明显变慢**：omega 没恢复。先 `/radar_acm on` 再 `off` 一次触发恢复；仍慢就贴该机 `[acm] energy` 行与 TAOV 飞行方块的转向参数，交 Opus。
- **新大脑一枪不开**：看 status 是否"机动插件 已挂"；看日志有没有 `launch`；常见原因是该机没有本模组空空弹挂架（ACM 不凭空生成导弹，只能用机炮），或目标在虚拟雷达距离外（约 2500–3500 格，被干扰 600 格）。
- **AI 先变弱**：去掉作弊后的预期现象（用户 10-17 已接受），以 `-acm.csv` 的数字为准，靠后续训练调参。

## 训练（已实现，`integrate-20261014@031426d9` 起；详细见 [训练卡](../../docs/ai/tasks/2026-10-17-acm-train.md) 第 2–8 段）
- 单位可直接写在命令里，不用改场景文件、不用重打包：`/radar_bench run <场景> [局数] [种子] [蓝单位] [红单位]`、`/radar_bench probe [蓝] [红]`、`/radar_bench duel <蓝> <红> 1v1|2v2 [局数] [种子]`（duel 的单位名不带 `*数量`）。
- 开训：`/radar_acm train <蓝> <红> 1v1|2v2 <代数> <每候选局数> [种群=8] [种子=1001]`；`train status` / `stop` / `resume <run-id>` / `export <名字> [run-id]`；建议每候选 ≥4 局（6–8 更稳），一夜约 200–400 局，先 1v1 后 2v2。
- 对手：一半上一代冠军（开 ACM），一半旧大脑（该方强制关 ACM）；ABORT 局不计分。打分含击杀/损失（损失权重更高）、命中率、来袭生还、交战时间占比（不打仗扣分）、每杀耗弹。
- 结果：`<存档>/radaraddon/acm-train/<run-id>/`（`generations.csv`、`champions.json`、`run.json`，可续跑）。导出到 `acm-train/export/<名字>.tiers.json`（王牌/老手/新兵 = 前三名）。
- 试用：把导出文件复制成 `<存档>/radaraddon/acm/tiers.json` → `/radar_acm tier reload` → 用 duel 对比；发布：放进 `src/main/resources/data/radaraddon/acm/tiers.json` 重打包。读取优先级：存档 > jar > 按船号生成。
- 训练不改存档里的开关/激进度/难度档；停服或 stop 时恢复。
- 离线预训练（不进游戏、只调机动相关 13 项）：`python3 tools/ai/acm_train_offline.py`，几十秒；只是粗调（无导弹/雷达/地形）。

## 回归保护
`tools/ai/test_acm_a1a2.py`、`test_acm_a3a4.py`、`test_acm_integration.py`、`test_bench_acm.py`、`check_ai_sense_guard.py`（`workspace.py check` 内）。

## 复发记录
（无）
