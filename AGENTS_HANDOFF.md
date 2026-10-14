# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-14；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- `c1-c2-g5-c7-c3-c10 返修` / Grok：按 main `5d68e7c` 审查改 [C1](docs/ai/tasks/2026-10-14-cr-c1-debug-log.md)/[C2](docs/ai/tasks/2026-10-14-cr-c2-munition-leases.md)/[C3](docs/ai/tasks/2026-10-14-cr-c3-agm-chunk-tickets.md)/[C7](docs/ai/tasks/2026-10-14-cr-c7-workflow.md)/[C10](docs/ai/tasks/2026-10-14-cr-c10-radar-missile-debt.md)/[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。不占 `RadarAddonNetwork`/`ShipYardOps`。不抢 G4。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-14：Claude 驳回 C1/C2/C3/C10/G5；C7 修改后可通过。本会话合 main 后返修。
- 2026-10-14：`338a202` 自称编译过，干净树缺 `AiMissileDbg`/`MunitionSalvoOps`。
- 2026-10-14：G4 审查另卡，本轮不改。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
