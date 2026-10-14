# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-14；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- `g5+c7+c3+c10` / Grok：[待返修](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) / [C7](docs/ai/tasks/2026-10-14-cr-c7-workflow.md) / [C3](docs/ai/tasks/2026-10-14-cr-c3-agm-chunk-tickets.md) / [C10 仅3/4/6](docs/ai/tasks/2026-10-14-cr-c10-radar-missile-debt.md)。不占 `RadarAddonNetwork`/`ShipYardOps`。未打包。预留：C4、C5、G1、G2、G3、G6、C10 的 1/2/5/8。
- `cr-c2-munition-leases` / Grok：[待验收](docs/ai/tasks/2026-10-14-cr-c2-munition-leases.md)。G1/G2 运行待验。
- `cr-c1-debug-log` / Grok：[待验收](docs/ai/tasks/2026-10-14-cr-c1-debug-log.md)。kind3/滑翔弹日志运行待验。
- `cr-c8-ship-damage` / Grok：[进行中](docs/ai/tasks/2026-10-14-cr-c8-ship-damage-event.md)。勿抢。
- `cr-c9-tactical` / Grok：[进行中](docs/ai/tasks/2026-10-14-cr-c9-tactical-ai.md)。勿抢。
- G4 / 本会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。1–3/6–10/12/14/16已过（探针已删）。修15站距误踢；剩余11/13/15/17–22自动/模拟。新包 `98707EBC…` 未拷（游戏仍开）。
- GPT：[破坏候选/待验](D:/5-eo-20261013/docs/ai/tasks/2026-10-13-weapon-destruction.md)。D:/5 不合并。
- `ds-ai-workbench-v2` / Grok：[待验收](docs/ai/tasks/2026-10-13-ds-ai-workbench-grok.md)。未部署，不放行 V3。
- `stability-net` / Grok：[编号](docs/ai/tasks/2026-10-12-stability-followup.md)。主 354 / ext 2。未打包。VMod/类加载已拆卡，owner 待指定。
- 导弹红外返修 / Grok：[占用](docs/ai/tasks/2026-10-14-missile-authority-ir-rework.md)。勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。`python tools/ai/workspace.py context`；追加记录用 `deploy-log`。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-14：G5+C7+C3+C10(3/4/6) 源码/文档待返修，未打包。`compileJava` 过。
- 2026-10-14：C2 EVENT 一票/租约索引/等待超时。G1/G2 运行待验。
- 2026-10-14：C1 删 `DsNdjson` 主线程写死日志。kind3/滑翔弹运行待验。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
