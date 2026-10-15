# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-14；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- `integrate-20261014` / Claude：[整合包卡](docs/ai/tasks/2026-10-14-integrate-jar.md)。main+cr-rework-half+ds-blocks-core+红外返修+C8/C9，协议356；**不含** G4。待 Grok 构建。
- 吊舱：[G1–G6](docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md) 已合 main，运行待验。
- 本会话 / Grok：EO-T1 `eo-t1-tests` 已推，只改 `tools/ai` 测试，不出 jar。不占共享文件。
- `cr-rework-half`：C1/C2/C3/C10(3/4/6)/C7 审查通过，已进整合分支 `integrate-20261014`；[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) 部分通过。运行待验。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。
- 红外返修 `grok/missile-authority-ir` / Claude：[发射链卡](docs/ai/tasks/2026-10-14-ir-launch-chain-claude.md)。HUD 原因显示 + TAOV 冷目标热度修复；运行待验。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-15：EO-T1 `eo-t1-tests` 补证通过，基线 `b1008b4`，不合 integrate，不出 jar。仍发旧 AIM：`EoClientSession.java:36`、`RackSeekerTile.java:123/131`、`DroneStationTgpKeys.java:106`。
- 2026-10-14：**G4 已回退**。三包现为 353（推断 `b5f7778`），不含 `dca0fef`/354。
- 2026-10-14：Claude 二次审查通过 C1/C2/C3/C10(3/4/6)/C7；G5 部分通过。运行待验。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
