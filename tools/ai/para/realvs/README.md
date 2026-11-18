# PA-0 伞兵小样：容器真 VS 驱动

底座与 P1 相同（[TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)、`tools/ai/crew/realvs/README.md`）：测试模组 = `crew/` 真源码 + 那边的替身 + 本目录驱动（去 `.txt` 放进 `selftest/`）。
- 飞行（S2/S6）：`JVM_EXTRA="-Dpara.spike=fly -Dpara.att=level|oblique|turn|pitch [-Dpara.speeds=0,30] [-Dpara.film=true]" SAVE=para bash run.sh crew.jar`；日志 `game/para-spike.log`（`RESULT` 行 = 每格结论、客户端探针）。飞控 `ParaFlyInducer`（`ShipForcesInducer`，挂在已加载船 `saveAttachment`）。
- 地面（S1/S3/S4 + S7 快照）：`JVM_EXTRA="-Dpara.spike=ground [-Dpara.steer=true] [-Dpara.aiOff=true]"`；日志 `game/para-ground.log`，快照 `game/para-hull.txt`（= `../hull-ground.txt`）。
- `CrewVsTest` 在 `para.spike` / `crew.review` 下不跑（否则会把玩家按到它的座位上）。
- 结论见 [TK-019](../../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)。

## PA-1 第 3 步：登机 / 下机全流程（`ParaP1Board`）
- 构建：`BENCH=... REPO=<本分支> PA1=<本分支> bash tools/ai/crew/realvs/p1b/build_p1b.sh.txt`（测试台另放 `VsPhysics-benchstub.java.txt`（加了 `allShips`）、`T5PackHumanoidLayer-benchstub.java.txt`（测试台不带 `parachute/*`，T-5 不画）；资源从本分支同步 `troop_seat` 模型 / 贴图、`paratrooper.png`、语言键）。
- 运行：`JVM_EXTRA="-Dpara.board=main|delete|steal" bash run_rec.sh <out.mp4> crew.jar`；日志 `game/para-board.log`（`SEATED` / `UNBOARDED` / `BLOCKED` / `DELETED` / `STEAL` 行 = 结论；`GAP` = 两载体 < 1.5 格；`BREACH` = 伞兵坐标越界），截图 `game/screenshots/pa1_*.png`。客户端探针在 `CrewTestClient.onRenderBoard`。
- `CrewVsTest` 在 `para.board` 下也不跑。

## PA-2 跳伞：飞行中起身排队、门口挂钩出门（`ParaP2Jump`，11-18）
- 测试台要带 `parachute/*`（PC-7 真源码）：`pa2/build_p2.sh.txt` 用 `pa2/pa2files.sh.txt` 的文件清单（本分支的 `crew` / `hullwalk` / `para` / `parachute` + 伞降的 client 类），替身用本目录的 `*-benchstub` 与 `tools/ai/pc7/realgame/stubs/` 里 6 个小替身（雷达 HUD、导弹烟、声音、`WorldShipRay*`）；测试台不放自己的 `T5PackHumanoidLayer` 替身。
  - `VsPhysics-benchstub` 补了伞降包用的成员（`worldPos` / `angularVelocity` / `pointVelocity` / `clearShipDrag` / `isShipyardBlock` 等，用 VS API 实现，与外观类同义）；`RadarAddonMod-benchstub` 按类名找到 `ParachuteRegistry` 就注册它和两个通道（不带伞降包的构建照常起）。
  - 测试台的 MC jar 没放开 `SimpleParticleType(boolean)`：构建时用 `sed` 复制一份 `ParachuteRegistry` 改成匿名子类 `new SimpleParticleType(true) {}` 再编（源码不改）。
  - 审查 8.3 M3 的测试缝：同样用 `sed` 复制一份 `NpcParachutes`，在 `hookAtDoor` 开头加一行“带 `pa2_refuse` 标签就返回 false”（只在测试台副本里；`hookfail` 场景用它触发 H1 第 4 步）。
  - 资源：`pa2/pa2assets.py.txt` 只拷钢索 / 跳伞灯 / 伞包的方块状态、模型、贴图和伞衣贴图，语言键从本分支同步。
- 运行：`JVM_EXTRA="-Dpara.jump=fly20|fly40|refuse|turn|block|uncable|nopack|descend|takeoff|lostorders|hookfail|hooknoseat" bash run.sh pa2.jar`（后四个是审查 8.3：M3 的下机途中起飞、飞行中丢单且座位占满、下载体后挂钩被拒，L2 的被拒且没有座位）。`pa2files.sh.txt` 认 `PA2SRC=` 换源码目录（编“去掉某行”的对照 jar 用）（录像用 `run_rec.sh`）；`pa2/run_pa2_batch.sh.txt` 一次跑多个。日志 `[PA2]` 行：`CHECK PASS/FAIL`、末行 `RESULT`；生产代码的 `[jump]` 行（计划、红绿灯、每人出门、守恒、通知键）。客户端探针 `CrewTestClient.onRenderP2`（`PA2-PROBE`：载体上帧数、画到机舱外帧数、画出位置相对服务端载体舱内点的落后）。
- 场景：玻璃运输机 18×7，离地 60 格，由 `ParaFlyInducer` 沿 −x 平飞；尾门 (17,1..2,3)，钢索 (11..16,4,3)，跳伞灯 (16,3,0)，6 个运兵座 (5..10,1,1)。伞兵直接 `CrewSeats.sit` 入座（登机归 PA-1）；空投区由玩家站到航线前方地面上 `/radar_para zone set 48`。
- `CrewVsTest` 在 `para.jump` 下也不跑。
