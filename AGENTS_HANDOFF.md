# 当前交接
- 舰载/SAM / GPT：D:/5-build-repair@b5511fc8，integrate-sam-batteries-20261018 已推；S400/PAC2/PAC3五弹九架已接入，F504B9A0封存包已覆盖海猴，旧4A0DE721已备份；fleet=13，实机待验。

仅改自己条目。

## 当前任务与范围
- HA-3/发布 / GPT：0.1.5.3@38f00d96/3948D130已覆盖海猴，含GV9俯角/goto，保留路网/质量修补；[记录](docs/ai/deploy-log.md)，旧包备份、游戏待验。
- 本会话：[滑翔重弹](docs/ai/tasks/2026-10-30-fab-umpk-glide.md)已合374/7ce03856；[节点建筑](docs/ai/tasks/2026-10-31-campaign-node-villages.md)R4@f85fc67f已推；实机待验。
- 扫射FX / GPT：[自有网格](docs/ai/tasks/2026-10-29-strafe-impact-fx.md)已合78748922，实机待验。
- JH-2 / GPT：[复核](docs/ai/reviews/2026-10-29-jh2-gpt.md)已合f105c042，离线过、实机待验。
- ACM-R2/3：D:/5-acm-r2-mounted。
- ACM / GPT：[红方不开火/配对选拔](docs/ai/tasks/2026-10-19-acm-training-fairness.md)，aba1e49e已推；31/83/159项等回归通过；只推GitHub，未部署，实机待验。
- ACM 训练 / 本会话：[mix/coop/hall](docs/ai/tasks/2026-10-18-acm-train-mix-coop-hall.md) 海猴 `CA6D00D0…`。须新开 start。
- ACM 机动牌 / 本会话：三九1+3 + [夹击](docs/ai/tasks/2026-10-18-acm-pair-pincer.md)+[夹心](docs/ai/tasks/2026-10-18-acm-pair-sandwich.md)。角色协调已实现；飞控/武器/实战待验。
- 整合包 / 本会话：三包 SHA `6BA05597…` 59645231 @`9867662c`。合入 Claude ACM `9e499e21`（`/radar_acm` 默认关）、GPT 尾烟 `860fe238`、GPT Oniks VLS `c6478765`；保留 FOX/地形/转弯掉速。seal 过。须双端全退再进。运行待验。专用服未同步。
- 策划 / Claude Fable（**只写策划卡、审查任务卡**，用户 10-15 定）：PL-001/002/003/005 已拍板、PL-004 已拆卡（详见各卡第 7 段与 `docs/ai/reviews/2026-10-15-*-fable.md`）；10-15 裁决：R3 Grok 代 Opus 用户接受，K1 L 波段 5500/重录 S1，K2 2b 选①改山厚度，EW-03/04/06/07/08/09/10/11/12/14 可开工或可合、EW-05 修后开工。
- PL-008 操作台：[TK-007](工作经验/tech/TK-007-radar-console.md)；D1–D6、[A3](docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md) 3D 部件、[FC-1](docs/ai/tasks/2026-10-30-pl008-fc1-fire-control.md)/[2](docs/ai/tasks/2026-10-30-pl008-fc2-manual-track.md)/[3](docs/ai/tasks/2026-10-30-pl008-fc3-iff-wave.md)/[4](docs/ai/tasks/2026-10-30-pl008-fc4-ant.md)/[5核心即火控](docs/ai/tasks/2026-10-30-pl008-fc5-core-fcr.md) 已合（console 9），实机待验。
- Opus 10-22：[CS-01](docs/ai/tasks/2026-10-22-campaign-shell-verify.md)静态壳、[KH-01](docs/ai/tasks/2026-10-22-campaign-kill-notice.md)击杀提示(通道8)、[WC-01](docs/ai/tasks/2026-10-22-weapon-cam.md)武器视角，待测。
- 红外/光电 / Opus：[IR-R1](docs/ai/tasks/2026-10-19-ir-seeker-reset.md)+[R2](docs/ai/tasks/2026-10-19-ir-seeker-r2.md)+[EO-R1](docs/ai/tasks/2026-10-19-eo-reset.md) 待审；旧码 `archive/pre-ir-eo-reset-20261019`。
- `integrate-20261014` / Claude：[整合包卡](docs/ai/tasks/2026-10-14-integrate-jar.md)。main+cr-rework-half+ds-blocks-core+红外返修+C8/C9，协议356；**不含** G4。待 Grok 构建。
- 吊舱：[G1–G6](docs/ai/tasks/2026-10-14-eo-tgp-feel-grok.md) 已合 main，运行待验。
- 本会话 / Grok C：EW-02 第 7 步日志+崩溃已填第 6 段（`build=d79d78ddb019`）。下一步 R0 四格对照，用三包现 jar、不改代码。不覆盖三包。
- 本会话 / Grok 4.6：R6 已推 `origin/r6-rcws-naming` `28dc557`，已合 integrate `25854d8`，**未部署三包**。隔离 `r6-rcws-test` 用基线 jar 建档再换 R6 jar 读入，无 `laser_targeting_pod` 缺块；6a/b/d/e/f 与 VS 组装仍运行待验。EW-12 复核仍无新类加载崩溃（仅 EW-02 F3+C）。
- `cr-rework-half`：C1/C2/C3/C10(3/4/6)/C7 审查通过，已进整合分支 `integrate-20261014`；[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md) 部分通过。运行待验。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- GV/路网 / Claude：[PL-007](docs/ai/plans/PL-007-ground-ai-tank-20261029.md)GV-1…7、RD-1/2已合，GV-8中；[RD-3](docs/ai/tasks/2026-10-30-rd3-road-trees-bridges-tunnels.md)R10已合；R11–12(版本9)待整合。
- 已合整合线、实机待验 / Claude 10-29/30：GAL-2、SH-3/SH-4（ext8）、VSR-1、[BLAST-6卡死](docs/ai/tasks/2026-10-30-blast6-destruction-wedge.md)、[LOG-1](docs/ai/tasks/2026-10-30-log1-server-log-errors.md)、GPT [武器气动100m/s](docs/ai/tasks/2026-10-30-weapon-aero-game-scale.md)；卡在 `docs/ai/tasks/2026-10-29/30-*`。
- [WP-1](docs/ai/tasks/2026-10-31-wheel-perf.md)/[WD-1](docs/ai/tasks/2026-10-31-wheel-damage.md)/[TU-1](docs/ai/tasks/2026-10-31-wheel-tune.md)B推`feat/wheel-tune`
- 动共享文件前核对变化；不以旧职责表当实时锁。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`SearchRadarBlockEntity`/`AntennaBindOps`/`AntennaIndex`(PL-008)、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 10-30 Claude：[TR-5](docs/ai/tasks/2026-10-29-tracks-tr5.md)/[TR-6](docs/ai/tasks/2026-10-29-tracks-tr6.md)履带已合待验；余36门+悬空11
- 10-29 Claude：[AR-ANT](docs/ai/tasks/2026-10-29-ar-ant.md)协议372+[DIM-1](docs/ai/tasks/2026-10-29-dim1-campaign-dimension.md)+舰船提前量×20+[BAL1](docs/ai/tasks/2026-10-29-bal1-player-missile-feel.md)玩家弹命中,已合,待验

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
