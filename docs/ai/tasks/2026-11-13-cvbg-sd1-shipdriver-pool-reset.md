# CVBG-SD-1 舰船 AI 按船号状态在 TAOV 回池时清理（DOWN/OFF 等）

- 状态：草稿（**先取复现证据**；无证据不改代码）
- 来源：TK-016 根因 7、PL-017 §6.0（"`ShipDriver.DOWN/OFF` 回池清理另开小卡，带复现证据"）、P3-1 审卡 H5
- 执行：待定（建议 Claude Opus 5.5 / 高，或 Grok 4.7 本机复现）｜审查：Claude Fable 5.2 / 最高（审卡 + 审代码）
- 基线：待开工时写死（`integrate-20261014` 当时头）｜分支名：`fix/cvbg-sd1-shipdriver-pool`
- 部署：本卡不部署
- 相关技术卡：[TK-016](../../../工作经验/tech/TK-016-vs-contraption-transition.md)（不变量 8"状态不挂可复用船号"）；经验 [静态锁](../../../工作经验/lessons/vsphys-static-ownership.md)、GV-12 同类问题

## 1 问题（未证实是否触发）
`ShipDriver` 的 `DOWN`（舵机失效）/`OFF`（指令关闭）按船号记，只在停服清 ✓`src/main/java/com/yourname/radaraddon/ai/ship/ShipDriver.java:51-52,90,210,349`。TAOV 池会把回池船体的船号发给下一个 AI；若一条被记 DOWN/OFF 的舰船回池，同船号的下一个 AI 可能被拒绝接管（"舵机已失效（重启前不再接管）"/"已用指令关闭"）。与 11-09 静态锁事故、GV-12 同类。

## 2 已知事实
- 回池钩子：`mixin/taov/MixinAIPoolArenaKeep` RETURN 反射调各驾驶员 `returnedToPool`、`GroundShipReset`、`MissileShipReset`、`VsPhysics.releaseHoldOnPool`；`ShipDriver`、`TacDriver` 无回池钩子（P3-1 子调研）。
- `GaDriver.returnedToPool`（`ai/tac/GaDriver.java:337-355`）先切回主线程，并用 `availableNow().contains(sid)` 确认真的回池再清——照此写法。
- 只清 `PILOTS/WORLD/DOWN/OFF` 不够：还有 `ShipPilot.release → ShipHelm.release`（交还 TAOV 导航器，`ai/ship/ShipPilot.java:351-356`）、`ShipAttackLog.LAST`、`ShipNav.RADIUS`（`ai/ship/ShipNav.java:41`）、`CampaignAiPilots` 的 FLOWN/ZONES（P3-1 审卡 H5）。

## 3 第一步：复现（必须先做）
1. 用 `/radar_ai ship off` 关掉一艘 TAOV AI 舰（记 OFF），或让其舵机失效（记 DOWN）。
2. 让该船回池（清敌 / 超距 / 寿命），再让 TAOV 用同船号刷出新 AI 舰。
3. 观察 `/radar_ai ship show <id>` 与日志：新舰是否被拒绝接管。
- 证实 → 按第 4 段写设计并送 Fable 审卡；未证实 → 关卡，在 TK-016 根因 7 记"未触发"。

## 4 设计（复现证实后再定）
（待填：回池清理入口、清理清单、对战役舰队的回归验收与变异。）
