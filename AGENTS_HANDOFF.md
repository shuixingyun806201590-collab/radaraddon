# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-18；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- jar AI 蓝图 / GPT：taov-jar-blueprints@4a641801已推；源码35019d4a、包8C68BB50…；卡2026-10-16-jar-ai-blueprints-local.md含构建/运行证据。用户要求停止测试、仅上传GitHub；未合整合线/覆盖三包。
- OP-01 / FX-02 / GPT：用户授权修复已推FX02 8a043ef9、OP01 ac98b43a；冻结世界锚点修正移动船归属校验，补非DETONATE回归。破坏3228/合并3291、farflight41与两树编译通过；文档04baccff已推。待独立复核/游戏，未部署。
- OP-01 / 本会话：隔离 `99152b4` 对过表；现随 `f15eb084` 进三包，待验。
- FX-01 B10 / GPT：87e1afd 复核通过，B10-1 已关闭；51 项站台/72 项武器行为回归通过。报告 ce80886 已推 docs-agent-workflow；未改代码，游戏待验，其他项归 Fable。
- 4.7 乙 / 本会话：EW-07 `ew07-g4-rework@b8ea680`。EW-14 `ew14-seal-tool@484f0ed`，卡 `docs-agent-workflow@ccc471b`，指纹 `c1cd4be4`，1–6/8–9 过，游戏 7 未运行，未部署。EW-08 不开工。
- N0+EW-10 / Grok 4.7：N0 `70f972e` 卡 `712288f`；EW-10 `808c3cb` 卡 `7c1dd36`。未部署，运行待验。EW-08 不开（EW-03 打船待验）。
- VS-01 / 本会话：`vs01-ship-lookup@f43cb5c` 已推。compile+seal 过；band 测试 ALL PASS。游戏 **运行待验**。未部署。`D:/5-vs01`。
- FX-01 A / 本会话：EW-03 用户通过（活船 7/7）。EW-08 不开。
- 舰载返修 / GPT：feat/missile-trail-visuals@3a6fee73已推；续改源码4bd33083烟迹保留60秒+淡出10秒，旧迹采样压缩；compile/seal过，包02677CEE…；D:/5-missile-trails，原尾烟卡含追加整合说明。不改协议，未部署/测试，释放占用。
- EW-06 / 本会话：代码 `d4df5fd` 过。现随三包 `f15eb084` 测 1/3/10/4a/无主 AI，**运行待验**。
- R6+EW-12 / 本会话：R6 `28dc557` 已合。现随 `f15eb084` 测 6a/b/d/e/f，**运行待验**。
- EW-09 / GPT 验收：`cb1a29e` 锁定语义通过，可交整合；34 项回归、3 个旧码反例、14 项边界断言已验。本轮仅更新 D:/5-docs-k1 的 EW-09 卡，无源码占用；未合并/部署，游戏 a/b/c 待验。
- C10 / 本会话：[第 1 项已撤回](docs/ai/tasks/2026-10-14-cr-c10-radar-missile-debt.md)。`cr-c10-rest` `d4158bc`：两项为 0 照常推进。超距释放保留。等 EW-09。未打包。
- `cr-ds-blocks` B1 / 本会话：`442e9fb` 审查通过。本版冻结，不合 main，未打包。不阻塞项等解冻。
- `g5+c7+c3+c10` / Grok：[待返修](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) / [C7](docs/ai/tasks/2026-10-14-cr-c7-workflow.md) / [C3](docs/ai/tasks/2026-10-14-cr-c3-agm-chunk-tickets.md) / [C10 仅3/4/6](docs/ai/tasks/2026-10-14-cr-c10-radar-missile-debt.md)。不占 `RadarAddonNetwork`/`ShipYardOps`。未打包。预留：C4、C5、G1、G2、G3、G6、C10 的 5/8。
- `cr-c2-munition-leases` / Grok：[待验收](docs/ai/tasks/2026-10-14-cr-c2-munition-leases.md)。G1/G2 运行待验。
- `cr-c1-debug-log` / Grok：[待验收](docs/ai/tasks/2026-10-14-cr-c1-debug-log.md)。kind3/滑翔弹日志运行待验。
- `cr-c8-ship-damage` / Grok：[进行中](docs/ai/tasks/2026-10-14-cr-c8-ship-damage-event.md)。勿抢。
- `cr-c9-tactical` / Grok：[进行中](docs/ai/tasks/2026-10-14-cr-c9-tactical-ai.md)。勿抢。
- G4 / 本会话：[收尾](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。1–3/6–18/20–22已过。19 未完成（soak 暂停）。
- 整合包 / 本会话：海猴 `0EDCD8A9…`（体素认领）。[VS删船](docs/ai/tasks/2026-10-18-vs-krunch-removeship.md)。本机无 TAOV2/2.3c。须全退再进。
- ACM / 本会话：[夹击](docs/ai/tasks/2026-10-18-acm-pair-pincer.md)+[夹心](docs/ai/tasks/2026-10-18-acm-pair-sandwich.md)。角色协调已实现；飞控待验。
- GPT：[破坏候选/待验](D:/5-eo-20261013/docs/ai/tasks/2026-10-13-weapon-destruction.md)。D:/5 不合并。打船不拆块的代码修已进整合包，运行待验。
- `ds-ai-workbench-v2` / Grok：[待验收](docs/ai/tasks/2026-10-13-ds-ai-workbench-grok.md)。未部署，不放行 V3。
- `stability-net` / Grok：[编号](docs/ai/tasks/2026-10-12-stability-followup.md)。主 354 / ext 2。未打包。VMod/类加载已拆卡，owner 待指定。
- 导弹红外返修 / Grok：[占用](docs/ai/tasks/2026-10-14-missile-authority-ir-rework.md)。IR-only 不再留三包；现跑整合 `f9a327f`。`D:/5-ir-rework` 仍是 IR 源树。勿抢。
- 弹药 G0–G4 已交付无占用：[归档](docs/ai/archive/2026-10-14-handoff-completed.md)。
- 导弹气动 / GPT：[已接手](docs/ai/tasks/2026-10-13-missile-aero-gpt-review.md)。核对旧气动返修与新 F2/F3 证据；红外发射链仍归原接手方。本轮仅登记与基线核对，未改参数/部署。
- 动共享文件前核对变化；不以旧职责表当实时锁。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。`python tools/ai/workspace.py context`；追加记录用 `deploy-log`。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-18：12 局后内存涨。海猴 `0EDCD8A9…` 认领护栏。运行待验。须全退再进。
- 2026-10-18：夹击/夹心已进大脑。角色协调已实现；飞控待验。
- 2026-10-18：clearItems `4DCF76D7…`。运行待验。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
