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
- 整合包 / 本会话：三包 SHA `6BA05597…` 59645231 @`9867662c`。合入 Claude ACM `9e499e21`（`/radar_acm` 默认关）、GPT 尾烟 `860fe238`、GPT Oniks VLS `c6478765`；保留 FOX/地形/转弯掉速。seal 过。须双端全退再进。运行待验。专用服未同步。
- OBS-07 / Claude：[管理员服务器录制](docs/ai/tasks/2026-11-06-obs07-admin-record.md) `feat/obs07-admin-record` 已推【未编译】，观战通道3→4；离线+变异过，待整合编译、实机。10-15 策划条目移[归档](docs/ai/archive/2026-11-02-handoff-archive.md)。
- PL-008 操作台：[TK-007](工作经验/tech/TK-007-radar-console.md)；D1–D6、[A3](docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md) 3D 部件、[FC-1](docs/ai/tasks/2026-10-30-pl008-fc1-fire-control.md)/[2](docs/ai/tasks/2026-10-30-pl008-fc2-manual-track.md)/[3](docs/ai/tasks/2026-10-30-pl008-fc3-iff-wave.md)/[4](docs/ai/tasks/2026-10-30-pl008-fc4-ant.md)/[5核心即火控](docs/ai/tasks/2026-10-30-pl008-fc5-core-fcr.md) 已合（console 9），实机待验。
- Opus 10-22：[CS-01](docs/ai/tasks/2026-10-22-campaign-shell-verify.md)静态壳、[KH-01](docs/ai/tasks/2026-10-22-campaign-kill-notice.md)击杀提示(通道8)、[WC-01](docs/ai/tasks/2026-10-22-weapon-cam.md)武器视角，待测。
- 红外/光电 / Opus：[IR-R1](docs/ai/tasks/2026-10-19-ir-seeker-reset.md)+[R2](docs/ai/tasks/2026-10-19-ir-seeker-r2.md)+[EO-R1](docs/ai/tasks/2026-10-19-eo-reset.md) 待审；旧码 `archive/pre-ir-eo-reset-20261019`。
- 整合 / Claude：待修[CITY-4](docs/ai/tasks/2026-11-02-city4-dense-harbour.md)M1/M2；[归档](docs/ai/archive/2026-11-02-handoff-archive.md)。
- 已合待验：[IFF-1](docs/ai/tasks/2026-11-04-iff1-intercept-friendly.md)、[BAL-2](docs/ai/tasks/2026-11-04-bal2-small-ad-damage.md)、ART-INT[1](docs/ai/tasks/2026-11-04-art-int1.md)[2](docs/ai/tasks/2026-11-05-art-int2.md)、[RAM-1](docs/ai/tasks/2026-11-05-ram1.md)、[WCAM-3](docs/ai/tasks/2026-11-05-wcam3-wt-chase.md)、AAM、[LANCE-1](docs/ai/tasks/2026-11-06-lance1-light-lance.md)、[LZ-1](docs/ai/tasks/2026-11-06-lz1-beam-pd.md)
- 本会话 / Grok C：EW-02 第 7 步日志+崩溃已填第 6 段（`build=d79d78ddb019`）。下一步 R0 四格对照，用三包现 jar、不改代码。不覆盖三包。
- 本会话 / Grok 4.6：R6 已推 `origin/r6-rcws-naming` `28dc557`，已合 integrate `25854d8`，**未部署三包**。隔离 `r6-rcws-test` 用基线 jar 建档再换 R6 jar 读入，无 `laser_targeting_pod` 缺块；6a/b/d/e/f 与 VS 组装仍运行待验。EW-12 复核仍无新类加载崩溃（仅 EW-02 F3+C）。
- TC-1碾树/Claude：[卡](docs/ai/tasks/2026-11-17-tc1-track-tree-crush.md)已合，新 ID falling_tree；实机待验
- 已合待验：履带[IL-1](docs/ai/tasks/2026-11-02-track-interleave.md)+[CH-1](docs/ai/tasks/2026-11-02-track-christie.md)；`feat/track-bigend` 待合：应力减半、反转刹车、VVSS、大端轮、大号 VVSS / 交错、[巨型模块+损伤](docs/ai/tasks/2026-11-12-track-giant.md)（细节见各卡）；GV-8–[20](docs/ai/tasks/2026-11-05-gv20-road-city-driving.md)。
- 地面 AI / Claude（session_01AcTM7NdPzJfnZQHKZMHdDT）：GV-21、[CZ-G](docs/ai/tasks/2026-11-15-czg-contest-ground.md) 已合，实机待验。[GV-RG](docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md) 容器真游戏测 AI 坦克 `feat/gvrg-real-game`：S0 已验；等用户 libs / TAOV 链 jar 与建城会话测试图。
- 已合待验：[EV-1](docs/ai/tasks/2026-11-03-event-vehicles.md)、吊机BOOM-1–3/KD-1/[LIFT](docs/ai/tasks/2026-11-03-crane-lift.md)、CITY-6–15+RD-7（ext13、event1）；[PL-013](docs/ai/plans/PL-013-crane-flat-rig-20261104.md) RIG-0–9+P、[PL-015](docs/ai/plans/PL-015-gantry-crane-20261105.md)龙门吊GAN-1/2/4
- RADIO/Claude：R6/RW/BP-1已合(radionet4)；CBU-AT/[GA-8b](docs/ai/tasks/2026-11-06-ga8b-cbu-release-lag.md)/[CL-OWN](docs/ai/tasks/2026-11-06-cl-own-cluster-carrier.md)已合
- [PL-016](docs/ai/plans/PL-016-city-siege-20261106.md)S2-5(S5坦克接线)/[S8](docs/ai/tasks/2026-11-06-soldier1-siege-infantry.md)、[PERF-PHYS](docs/ai/tasks/2026-11-06-perf-ship-phys.md)已合;城防视线射线只读已加载区块(spark qShWKCxNww)
- 伞降 / 吊机会话（session_01AcTM7PBK7ujiyuffYrC6zX，owner：parachute/*、rappel/*、client/Parachute*·StaticLine*·T5Pack*）：PC-1–7（[PC-5](docs/ai/tasks/2026-11-12-pc5-drag-chute.md) 减速伞 r7、PC-6 T-5、[PC-7 NPC 伞降](docs/ai/tasks/2026-11-17-pc7-npc-parachute.md)）、RP-1 绳降 r3、[BOOM-LEN](docs/ai/tasks/2026-11-12-boom-len.md) 已合；PC-7 VS 机身上待验。
- GRP-1 钩锁炮（CR-1 同上会话）：卡 r2 `feat/grapple-cannon`@8cf5e5cad 复审中；A 期（绳物理+调试指令+容器两船对拉）复审后开工；将改共享：RadarAddonMod、cannon/naval/NavalCbcBridge·NavalCannonIds、VsPhysics(tetherController)、WeaponFlightChunkSupport、chunkload_weapons.json、lang。
- CVBG / Opus（session_01AcTM7N5CF8tNpLYrLo5bzp）：[RAIL-1](docs/ai/tasks/2026-11-12-cvbg-rail1-slide-rail.md)已合，实机验收11–16待验；[RAIL-2](docs/ai/tasks/2026-11-15-cvbg-rail2-slope.md)（`feat/cvbg-p1-rail2`）过审待合，容器真游戏20/20，实机11–15余项见卡§6.3。P3-1待排期。
- 光影 / Fable（SHD-2）：[BSL 精进](docs/ai/tasks/2026-11-14-shd2-bsl-polish.md) `feat/shd2-bsl-polish`：第一批已合 integrate；第二批（标记与屏幕 BSL 下自发光）、第三批（全亮烟吃环境光）、第四批（墙屏嵌套渲染诊断日志 `[SHD2-NESTED]`，修复方案在卡 5.6）已推待审。离线替身+变异过，未编译，实机待验。
- 物理气室 / Fable（AIRC，session_01AcTM7RwTmU4xiUJQxVQZV1）：`feat/airc-p1`，用户 11-16 免复审、本会话自己合线。状态与运行待验见 [AIRC-3 卡](docs/ai/tasks/2026-11-16-airc3a-dry-cabins.md)；容器真 VS 方法见 [TK-017](工作经验/tech/TK-017-real-game-test-in-container.md)。
- VS 高速不限速 / Fable（VSPEED-2，同上会话，接 VSPEED-1）：[卡](docs/ai/tasks/2026-11-18-vspeed2-physics-terrain-ahead.md) `feat/vspeed2-terrain-ahead`，一二部分容器已验，三未做。

- 机械肢 / Claude 履带会话：[LIMB-1](docs/ai/tasks/2026-11-16-limb1-finger.md)+[LIMB-2](docs/ai/tasks/2026-11-16-limb2-hinges.md)+[LIMB-3](docs/ai/tasks/2026-11-17-limb3-walker.md) R3a–R3f 已合 integrate（实机待验）；下一步 R3g 断腿站稳、R3h 宽角单向130°；外观/损毁 [LIMB-4](docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md) `feat/mech-limb-art`。
- CREW/Opus（session_01AcTM7PVjPjDZbNL42FkLrE）：P1→P1b→P1c→P2→[UI1](docs/ai/tasks/2026-11-17-crew-ui1-wheel.md) 已合，实机待验（P1b 复审未完；通道 radaraddon:crew v1）；[PA-1](docs/ai/tasks/2026-11-17-para-p1-board.md) `feat/para-p1-board` 第 3 步已推（owner `para/*`；只加 troop_seat/paratrooper、`CrewContent` SEAT_BE 1 实参）；[CAM-1](docs/ai/tasks/2026-11-17-cam1-vehicle-camera.md) `feat/cam1-vehicle-camera`：owner `client/vehcam/*`，共享 `TrackDriveFx.camera`/`WheelHitFx.camera` 抖动幅度、`CameraOwnership` 1 行（履带会话知悉）。
- SFX-HIT/Opus：[SFX-HIT-1](docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md)已合；通道 hitsfx=1；部署前按卡§7 javap+5 行`[HITSFX] active`。
- soldier/Opus：[PL-022](docs/ai/plans/PL-022-infantry-drama-friendly-20261117.md) 4A 已合 integrate（未编译、实机待验）；owner campaign/soldier/*；共享 CbcExplosionHooks 1 行、lang；下一张 4D1。

## 发布
- 三包/协议：[记录](docs/ai/deploy-log.md)，核对[G5](docs/ai/tasks/2026-10-14-cr-g5-deployed-jar.md)。
- [构建](AGENTS_DEV_ENV.md)；必须双端同 jar 全退再进。
- `D:/5-hot352` 禁放主线升协议包；[边界](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`SearchRadarBlockEntity`/`AntennaBindOps`/`AntennaIndex`(PL-008)、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。

## 最近结果（最多 3 条）
- 城市（CITY-33–46，规划 v40–v51）已合 integrate，实机待验：[地形台](工作经验/lessons/terrain-bench-1112.md)、[CITY-34](docs/ai/tasks/2026-11-12-city34-town-edge.md)、[CITY-35](docs/ai/tasks/2026-11-13-city35-town-edges.md)、[CITY-36](docs/ai/tasks/2026-11-14-city36-nature.md)、[CITY-37](docs/ai/tasks/2026-11-14-city37-sites.md)、[CITY-38](docs/ai/tasks/2026-11-14-city38-towers.md)、[CITY-39](docs/ai/tasks/2026-11-15-city39-gap-streets.md)、[CITY-40](docs/ai/tasks/2026-11-15-city40-capital-blocks.md)、[CITY-41](docs/ai/tasks/2026-11-16-city41-yards.md)、[CITY-42](docs/ai/tasks/2026-11-16-city42-grand.md)、[CITY-43](docs/ai/tasks/2026-11-17-city43-old-templates-light.md)、[CITY-44](docs/ai/tasks/2026-11-17-city44-showpieces.md)、[CITY-45](docs/ai/tasks/2026-11-17-city45-ruins-squares.md)、[CITY-46 宽街](docs/ai/tasks/2026-11-17-city46-wide-streets.md)（地面 AI 参考场景 [TK-020](工作经验/tech/TK-020-town-nav-refs.md)）、[JRN-1 存档按名字](docs/ai/tasks/2026-11-17-jrn1-state-names.md)；旧城 undo 重刷。

## 索引
- [经验](工作经验/INDEX.md) · [旧交接](docs/ai/ARCHIVE.md)。
