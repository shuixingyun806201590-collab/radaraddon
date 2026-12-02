# TK-026 AI 敌人总览：命令、训练、卡片地图

- 状态：现行总览（12-02 重整）｜取代已丢失的 TK-003 ACM 教程卡（只在旧文档分支 `origin/docs-agent-workflow`，其中 `/radar_bench` 部分已于 31f69d83d 删除，不要再照做）
- 关键词：AI 敌人 ACM 空战大脑 训练 tiers.json TAC 打击 直升机 地面 坦克 GV-3 舰船 互殴 feud 战役 王牌
- 代码：`ai/acm/`（空战大脑与训练）、`ai/`（TAC/打击/直升机/飞行员/互殴）、`ai/ground/`（地面车辆）、舰船 AI 见 SH 卡

## 1 各系统一句话 + 详细卡
| 系统 | 做什么 | 详细卡 |
|---|---|---|
| ACM 空战大脑 | 战斗机空战：BVR 发射包线、防御（drag/beam/break）、BFM 机动、能量模型；新兵/老手/王牌 | [PL-008 卡](../../docs/ai/tasks/2026-10-17-pl008-acm-brain.md)、[训练卡](../../docs/ai/tasks/2026-10-17-acm-train.md)、[公平性](../../docs/ai/tasks/2026-10-19-acm-training-fairness.md)、[联合学习](../../docs/ai/plans/2026-10-18-acm-joint-learning.md)、[TK-ACM 原生寿命](TK-ACM-native-lifetime.md) |
| 战役空中 AI | 控制区战斗机 TAC/AGGR、对地 GA/JH/GF、直升机 HA、王牌、R6 僚机 | [TK-014](TK-014-campaign-air-ai.md)（症状→卡、不变量、参数表、测试地图） |
| TAOV 飞控 | AI 飞机怎么驱动 TAOV 飞行方块 | [TK-006](TK-006-taov-ai-flight-control.md) |
| 地面车辆 GV | 坦克/步战/轮式：驾驶、寻路、炮塔、战术、战役、视觉、行进间射击、激进度 | `docs/ai/tasks/2026-10-29-gv1…gv5`、`gv7…gv18`；[TK-010 炮塔](TK-010-taov-tank-turret.md)、[TK-020 城镇寻路](TK-020-town-nav-refs.md) |
| 舰船 AI | AI 船/玩家船托管 | `docs/ai/tasks/2026-10-27-sh1/sh2`、`2026-10-29-sh3/sh4` |
| 车组 | 玩家船上的 NPC 车组（炮手/装填） | [TK-018](TK-018-crew-control.md) |

## 2 命令（以当前源码为准）
**ACM**（存档保存，默认关；关时旧路径不变）
- `/radar_acm on|off|status`
- `/radar_acm tier rookie|veteran|ace|mixed|reload`（mixed = 每架按船号随机；reload 重读 tiers.json）
- `/radar_acm aggression <0–1>`（默认 0.5）
- 训练见第 3 段

**战术 AI**
- `/radar_ai tac|strike|heli on <船>|off <船>|off all|show <船>`
- `/radar_ai tac|strike|heli near <蓝图> [半径=1500]`；`blueprint add|remove <名>`
- `/radar_ai strike agm_refill`
- `/radar_ai pilot <船> target_players on|off`（是否打玩家）

**地面**
- `/radar_ai ground goto <坐标> <速度>|stop|status|campaign|platoon|spawn|clear|reset_stats`
- `/radar_gv3 spawn tac|ifv|wheeled red|blue`
- `/radar_gv3 clear|layout|adopt|status`
- `/radar_gv3 target me|none|at <坐标>`
- `/radar_gv3 fire auto <on>`

**舰船**：`/radar_ai ship show|off|on <船>`

**互殴**
- `/radar_ai feud list|clear`
- `/radar_ai feud near <蓝图A> <蓝图B> <半径> <秒>`
- `/radar_ai feud <船A> <船B> <秒>`

**不要用 `/cai spawn` 刷两队对打**：同 IFF 不互打、无计分。

## 3 ACM 训练（现行流程）
1. 单人存档，人在场；没有其他比赛在跑。双方飞机要带**本模组空空弹挂架**（ACM 不凭空生成导弹）。
2. 开训：`/radar_acm train start <蓝> <红> 1v1|2v2|3v3|mix [每候选局数] [种群] [种子]`。它一直跑到 stop；mix 每局随机规模。旧式 `train <蓝> <红> <规模> <代数> <局数> …` 仍可用，代数 0 = 一直跑。
3. 管理：`train status`、`stop`、`resume <run-id>`、`export <名字> [run-id]`。
4. 结果在 `<存档>/radaraddon/acm-train/<run-id>/`：
   - `run.json`：可续跑；
   - `generations.csv`；
   - `champions.json`。

   导出到 `acm-train/export/<名字>.tiers.json`（前三名依次为王牌、老手、新兵）。
5. 试用：复制为 `<存档>/radaraddon/acm/tiers.json`，再 `/radar_acm tier reload`。发布：放进 `src/main/resources/data/radaraddon/acm/tiers.json` 后重打包。读取优先级为存档 > jar > 按船号生成。
6. 训练不改存档里的开关、激进度和难度档；停服或 stop 时恢复。
7. 离线粗调（只调机动，无导弹/雷达/地形）：`python3 tools/ai/acm_train_offline.py`。

## 4 看日志 `[acm] ship=<id> …`
- `launch <弹种> tgt= r= rmax= rne= tof=`：开火距离与包线，正常 r ≤ rmax。
- 防御模式名：
  - `drag`：能量不足时掉头拖；
  - `beam`：侧向加下降加箔条；
  - `break`：约 2.5 秒内急转放干扰弹。
- `maneuver A->B`：机动切换。
- `energy v= turn= omega=`：急转后下降、平飞回升。

## 5 不变量（审查对照）
- ACM/战术 AI 的感知只能来自本机雷达、RWR、目视（≤2000 格且有视线）和同队数据链。不得读 `target_ship` NBT 或 `RadiatingEmitterIndex`，不得遍历全部船选目标（`check_ai_sense_guard.py`）。
- 导弹和干扰弹只走真实挂架；无发射器不放干扰弹。
- 被 ACM 限过的 TAOV 转弯角速度在离开 ACM、关 ACM 或停服时必须恢复原值。
- 战役空中 AI 的不变量见 TK-014 第 4 段。

## 6 常见问题
- **关 ACM 后转弯变慢**：omega 没恢复。先 `on` 再 `off` 一次；还慢就贴 `[acm] energy` 行。
- **一枪不开**：看 `status` 里机动插件是否已挂、日志里有没有 `launch`。常见原因：没挂本模组空空弹挂架，或目标在雷达距离外（约 2500–3500 格，被干扰时 600 格）。
- **AI 变弱**：这是去作弊后的预期（用户 10-17 已接受），靠训练调。

## 回归保护
- ACM：`tools/ai/test_acm_*.py`、`test_bench_acm.py`。
- 感知守卫：`check_ai_sense_guard.py`（`workspace.py check` 内）。
- TAC：`tac_train.py`。
- 战役与地面：见 TK-014 第 7 段测试地图。

## 复发记录
（无）
