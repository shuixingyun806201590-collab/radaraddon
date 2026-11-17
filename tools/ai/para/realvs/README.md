# PA-0 伞兵小样：容器真 VS 驱动

底座与 P1 相同（[TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)、`tools/ai/crew/realvs/README.md`）：测试模组 = `crew/` 真源码 + 那边的替身 + 本目录驱动（去 `.txt` 放进 `selftest/`）。
- 飞行（S2/S6）：`JVM_EXTRA="-Dpara.spike=fly -Dpara.att=level|oblique|turn|pitch [-Dpara.speeds=0,30] [-Dpara.film=true]" SAVE=para bash run.sh crew.jar`；日志 `game/para-spike.log`（`RESULT` 行 = 每格结论、客户端探针）。飞控 `ParaFlyInducer`（`ShipForcesInducer`，挂在已加载船 `saveAttachment`）。
- 地面（S1/S3/S4 + S7 快照）：`JVM_EXTRA="-Dpara.spike=ground [-Dpara.steer=true] [-Dpara.aiOff=true]"`；日志 `game/para-ground.log`，快照 `game/para-hull.txt`（= `../hull-ground.txt`）。
- `CrewVsTest` 在 `para.spike` / `crew.review` 下不跑（否则会把玩家按到它的座位上）。
- 结论见 [TK-019](../../../../工作经验/tech/TK-019-npc-walk-on-vs-hull.md)。
