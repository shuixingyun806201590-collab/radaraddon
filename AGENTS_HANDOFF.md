# 交接
- 舰载/SAM / GPT：D:/5-build-repair@b5511fc8，integrate-sam-batteries-20261018 已推；S400/PAC2/PAC3五弹九架已接入，F504B9A0封存包已覆盖海猴，旧4A0DE721已备份；fleet=13，实机待验。

仅改自己条目。

## 当前任务与范围
- [GPT/BSL](docs/ai/tasks/bsl84.md)
- 回放 / GPT：[OBS-09](docs/ai/tasks/2026-11-07-replay-battle-view.md) 战地录像库补绘/种子采样，20km粗图，实机待验。
- GPT：[吊舱](docs/ai/tasks/2026-11-05-heli-ircm-int.md)/[六发舱](docs/ai/tasks/2026-11-05-model-fit.md)/[特殊弹+FOX2](docs/ai/tasks/2026-11-05-special-bombs-ir.md)/[航弹](docs/ai/tasks/2026-11-05-bomb-fx.md)已合
- 本会话：[滑翔重弹](docs/ai/tasks/2026-10-30-fab-umpk-glide.md)已合374/7ce03856；[节点建筑](docs/ai/tasks/2026-10-31-campaign-node-villages.md)R4@f85fc67f已推；实机待验。
- ACM-R2/3：D:/5-acm-r2-mounted。
- ACM / GPT：[红方不开火/配对选拔](docs/ai/tasks/2026-10-19-acm-training-fairness.md)，aba1e49e已推；31/83/159项等回归通过；只推GitHub，未部署，实机待验。
- ACM 训练 / 本会话：[mix/coop/hall](docs/ai/tasks/2026-10-18-acm-train-mix-coop-hall.md) 海猴 `CA6D00D0…`。须新开 start。
- ACM 机动牌 / 本会话：三九1+3 + [夹击](docs/ai/tasks/2026-10-18-acm-pair-pincer.md)+[夹心](docs/ai/tasks/2026-10-18-acm-pair-sandwich.md)。角色协调已实现；飞控/武器/实战待验。
- 整合包 / 本会话：三包 SHA `6BA05597…` 59645231 @`9867662c`。合入 Claude ACM `9e499e21`（`/radar_acm` 默认关）、GPT 尾烟 `860fe238`、GPT Oniks VLS `c6478765`；保留 FOX/地形/转弯掉速。seal 过。须双端全退再进。运行待验。专用服未同步。
- OBS-07 / Claude：[管理员服务器录制](docs/ai/tasks/2026-11-06-obs07-admin-record.md) `feat/obs07-admin-record` 已推【未编译】，观战通道3→4；离线+变异过，待整合编译、实机。10-15 策划条目移[归档](docs/ai/archive/2026-11-02-handoff-archive.md)。
- PL-008 操作台：[TK-007](工作经验/tech/TK-007-radar-console.md)；D1–D6、[A3](docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md) 3D 部件、[FC-1](docs/ai/tasks/2026-10-30-pl008-fc1-fire-control.md)/[2](docs/ai/tasks/2026-10-30-pl008-fc2-manual-track.md)/[3](docs/ai/tasks/2026-10-30-pl008-fc3-iff-wave.md)/[4](docs/ai/tasks/2026-10-30-pl008-fc4-ant.md)/[5核心即火控](docs/ai/tasks/2026-10-30-pl008-fc5-core-fcr.md) 已合（console 9），实机待验。
- Opus 10-22：[CS-01](docs/ai/tasks/2026-10-22-campaign-shell-verify.md)静态壳、[KH-01](docs/ai/tasks/2026-10-22-campaign-kill-notice.md)击杀提示(通道8)、[WC-01](docs/ai/tasks/2026-10-22-weapon-cam.md)武器视角，待测。
- 红外/光电 / Opus：[IR-R1](docs/ai/tasks/2026-10-19-ir-seeker-reset.md)+[R2](docs/ai/tasks/2026-10-19-ir-seeker-r2.md)+[EO-R1](docs/ai/tasks/2026-10-19-eo-reset.md) 待审；旧码 `archive/pre-ir-eo-reset-20261019`。
- 整合 / Claude（integrate-20261014）：待修[CITY-4](docs/ai/tasks/2026-11-02-city4-dense-harbour.md)M1/M2；[归档](docs/ai/archive/2026-11-02-handoff-archive.md)。
- 已合待验：[IFF-1](docs/ai/tasks/2026-11-04-iff1-intercept-friendly.md)、[BAL-2](docs/ai/tasks/2026-11-04-bal2-small-ad-damage.md)、ART-INT[1](docs/ai/tasks/2026-11-04-art-int1.md)[2](docs/ai/tasks/2026-11-05-art-int2.md)、[RAM-1](docs/ai/tasks/2026-11-05-ram1.md)、[WCAM-3](docs/ai/tasks/2026-11-05-wcam3-wt-chase.md)、AAM、[LANCE-1](docs/ai/tasks/2026-11-06-lance1-light-lance.md)、[LZ-1](docs/ai/tasks/2026-11-06-lz1-beam-pd.md)
- 本会话 / Grok C：EW-02 第 7 步日志+崩溃已填第 6 段（`build=d79d78ddb019`）。下一步 R0 四格对照，用三包现 jar、不改代码。不覆盖三包。
- 本会话 / Grok 4.6：R6 已推 `origin/r6-rcws-naming` `28dc557`，已合 integrate `25854d8`，**未部署三包**。隔离 `r6-rcws-test` 用基线 jar 建档再换 R6 jar 读入，无 `laser_targeting_pod` 缺块；6a/b/d/e/f 与 VS 组装仍运行待验。EW-12 复核仍无新类加载崩溃（仅 EW-02 F3+C）。
- G4 / 他会话：[进行中](docs/ai/tasks/2026-10-14-cr-g4-pr1-regression.md)。勿抢。
- C8 / C9 / 破坏 EO / 工坊 V2 / 导弹红外返修：勿抢。
- 已合待验：履带[IL-1](docs/ai/tasks/2026-11-02-track-interleave.md)+[CH-1](docs/ai/tasks/2026-11-02-track-christie.md)（应力减半+反转刹车+[VVSS](docs/ai/tasks/2026-11-10-track-vvss.md)+[大端轮](docs/ai/tasks/2026-11-10-track-big-end.md)+[大号VVSS](docs/ai/tasks/2026-11-11-track-vvss-big.md)+[大号交错](docs/ai/tasks/2026-11-12-track-interleave-big.md)+[巨型模块+损伤](docs/ai/tasks/2026-11-12-track-giant.md)`feat/track-bigend`待合）；GV-8–[20](docs/ai/tasks/2026-11-05-gv20-road-city-driving.md)。
- 地面 AI / Claude（session_01AcTM7NdPzJfnZQHKZMHdDT）：S5 + [GV-21](docs/ai/tasks/2026-11-12-gv21-wot-ai.md)（含 P4 城市机动、遥测 `gv_tank`、AI 车不走 RB-1）11-14 已合，未部署，实机待验；待查 CITY-38 后 `wenc_capital` 卡 10 次。[CZ-G](docs/ai/tasks/2026-11-15-czg-contest-ground.md) 据点争夺地面反攻（T-72 + 步兵班从据点节点的公路上来）`feat/czg-contest-ground` 已推待合，离线已验，实机待验。
- 已合待验：[EV-1](docs/ai/tasks/2026-11-03-event-vehicles.md)、吊机BOOM-1–3/KD-1/[LIFT](docs/ai/tasks/2026-11-03-crane-lift.md)、CITY-6–15+RD-7（ext13、event1）；[PL-013](docs/ai/plans/PL-013-crane-flat-rig-20261104.md) RIG-0–9+P、[PL-015](docs/ai/plans/PL-015-gantry-crane-20261105.md)龙门吊GAN-1/2/4
- RADIO/Claude：R6/RW/BP-1已合(radionet4)；CBU-AT/[GA-8b](docs/ai/tasks/2026-11-06-ga8b-cbu-release-lag.md)/[CL-OWN](docs/ai/tasks/2026-11-06-cl-own-cluster-carrier.md)已合
- [PL-016](docs/ai/plans/PL-016-city-siege-20261106.md)S2-5(S5坦克接线)/[S8](docs/ai/tasks/2026-11-06-soldier1-siege-infantry.md)、[PERF-PHYS](docs/ai/tasks/2026-11-06-perf-ship-phys.md)已合;城防视线射线只读已加载区块(spark qShWKCxNww)
- 伞降 / 吊机会话：PC-1–3b 降落伞/空投、[PC-4](docs/ai/tasks/2026-11-12-pc4-retro-chute.md) 火箭反推伞包 r5、[PC-5](docs/ai/tasks/2026-11-12-pc5-drag-chute.md) 战斗机减速伞 r5（HUD Backspace，通道 drag_chute v1）、RP-1 绳降 r2、RIG-S1/S2、[BOOM-LEN](docs/ai/tasks/2026-11-12-boom-len.md) 伸缩臂节互相附着/超 16 节报错 已合 integrate；离线测试通过，编译/实机待验（Grok 4.7）。
- CVBG / Opus（session_01AcTM7N5CF8tNpLYrLo5bzp）：RAIL-1 滑轨三道闸门已过、已合 integrate（`c9114d89`），游戏内验收 11–16 待验；[RAIL-2 斜面滑轨](docs/ai/tasks/2026-11-15-cvbg-rail2-slope.md)（用户 11-15：自动成形、1:1–1:8）分支 `feat/cvbg-p1-rail2`，两步代码均过Fable审（`37c76bbe`），已交整合会话待合；游戏内验收11–15待验。**知会船坞负责人**：`shipyard/ShipYardCaptureGuard`、`ShipYardCaptureDropEvents` 加了"被取消掉落"计数（纯新增，行为不变）。P3-1 停在待排期。
- 光影 / Fable（SHD-2）：[BSL 精进](docs/ai/tasks/2026-11-14-shd2-bsl-polish.md) `feat/shd2-bsl-polish`：第一批已合 integrate；第二批（标记与屏幕 BSL 下自发光）、第三批（全亮烟吃环境光）、第四批（墙屏嵌套渲染诊断日志 `[SHD2-NESTED]`，修复方案在卡 5.6）已推待审。离线替身+变异过，未编译，实机待验。
- 物理气室 / Fable（AIRC，session_01AcTM7RwTmU4xiUJQxVQZV1）：[PL-019](docs/ai/plans/PL-019-airc-physical-air-chambers-20261115.md)，分支 `feat/airc-p1`，**用户 11-16 免复审、授权本会话自己合线（“改完了就推上去自己合线”）**。[AIRC-1](docs/ai/tasks/2026-11-15-airc1-core-hydrostatics.md) r6 复审“修后合”，4 条中等未修（8.8）；[AIRC-2a](docs/ai/tasks/2026-11-15-airc2a-flooding-network.md) r5 振荡已修、未复审（8.8）；[AIRC-3 / 4](docs/ai/tasks/2026-11-16-airc3a-dry-cabins.md) r3：r2 审查意见已处置，**容器内真 Forge + 真 VS 2.3.0-beta.10 跑过真船**（[经验](工作经验/lessons/airc-real-vs-run.md)），整合包**运行待验**、整模组未编译。共享文件：`RadarAddonMod`（配置一段、通道一行）、mixins json 三项、`VsPhysics`（`floodLoad`、`onShipPooled`，`releaseHoldOnPool` 开头通知）；新增 `vs2/VsFloodInducer`、通道 `radaraddon:airc` 协议 1、存档 `radaraddon_airc`。

- 机械肢 / Claude 履带会话：[LIMB-1 手指](docs/ai/tasks/2026-11-16-limb1-finger.md)+[LIMB-2 铰链](docs/ai/tasks/2026-11-16-limb2-hinges.md)+[LIMB-3 四足步行机](docs/ai/tasks/2026-11-17-limb3-walker.md)（VS 船上走，R1 全速 2.8 m/s，`/radar_limb stand/walk/stop/relax`）`feat/mech-limb` 已推待合；共享：`RadarAddonMod` 一行、`CranePartEntity.claimOwner` 3 行、`CranePartLighter`、`VsPhysics` 加 `footController` 两方法。容器真机已验。

## 发布
- 三包/协议：[记录](docs/ai/deploy-log.md)，核对[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- [构建](AGENTS_DEV_ENV.md)；必须双端同 jar 全退再进。
- `D:/5-hot352` 禁放主线升协议包；[边界](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`SearchRadarBlockEntity`/`AntennaBindOps`/`AntennaIndex`(PL-008)、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。

## 最近结果（最多 3 条）
- 城市（CITY-33–43，规划 v40–v48）已合 integrate，实机待验：[地形台](工作经验/lessons/terrain-bench-1112.md)、[CITY-34](docs/ai/tasks/2026-11-12-city34-town-edge.md)、[CITY-35](docs/ai/tasks/2026-11-13-city35-town-edges.md)、[CITY-36](docs/ai/tasks/2026-11-14-city36-nature.md)、[CITY-37](docs/ai/tasks/2026-11-14-city37-sites.md)、[CITY-38](docs/ai/tasks/2026-11-14-city38-towers.md)、[CITY-39](docs/ai/tasks/2026-11-15-city39-gap-streets.md)、[CITY-40](docs/ai/tasks/2026-11-15-city40-capital-blocks.md)、[CITY-41](docs/ai/tasks/2026-11-16-city41-yards.md)、[CITY-42](docs/ai/tasks/2026-11-16-city42-grand.md)、[CITY-43](docs/ai/tasks/2026-11-17-city43-old-templates-light.md)；旧城 undo 重刷。

## 索引
- [经验](工作经验/INDEX.md) · [旧交接](docs/ai/ARCHIVE.md)。
