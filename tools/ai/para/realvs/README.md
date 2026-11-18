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
