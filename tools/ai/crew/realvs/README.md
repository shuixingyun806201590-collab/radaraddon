# CREW-P1：真 Forge 47.2.0 + 真 VS 2.3.0-beta.10 小样（卡 3.6-2）

搭环境照 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md) 与 `tools/ai/airc/realvs/README.md`。本目录差异：
- 测试模组 = 仓库 `crew/` 真源码 + `world/LoadedBlocks.java` 真源码 + 这里的替身（`RadarAddonMod`、`VsPhysics`、`VS2ReflectionHelper`、`ExistingBlockEntities` 只留 `get`）+ 驱动 `CrewVsTest`。
- 编译类路径要补两样（容器里的官方名 MC jar 没套 Forge 的 AT）：用 Forge universal jar 里 `META-INF/accesstransformer.cfg` 的**类级**条目（45 条，成员条目是 SRG 名，跳过）经 `accesstransformers-8.0.4` 的 `TransformerProcessor` 处理出 `mc-forge-official-at.jar` 替换进 cp；再加 `jsr305-3.0.2.jar`（客户端 libraries 里有）与 `org.jetbrains:annotations:24.0.1`（Maven Central）。
- 构建：`bash build_mod.sh testmods/crew testmods/crew.jar $(find <repo>/src/main/java/com/yourname/radaraddon/crew -name '*.java') <repo>/src/main/java/com/yourname/radaraddon/world/LoadedBlocks.java`；运行：`SAVE=crew TIMEOUT=520 bash run.sh testmods/crew.jar`；结果在游戏目录 `crew-vs.log` 与 `logs/latest.log` 的 `[CREW]` 行。一轮约 64 s。
- 场景：A 地面三把乘员座 + 玩家座装成 VS 船；8d 炮手头顶实心石头 + 对照村民（不坐、头在石头里）；B 方块逐个 `relocateBlock` 回世界原位后同 tick `deleteShip`；C 把驾驶座设成空气；D 剩余甲板再装船后直接 `deleteShip`（不放回方块）。

- r4.1（3.3b）：测试模组还要带 `mixin/vs/MixinVsServerDeleteShip.java` 真源码和 `mixins.crewtest.json`（构建时 `MIXIN_CONFIGS=mixins.crewtest.json`）。时机开关 `-Dcrew.del=end|start|cmd`，关钩子 `-Dcrew.nohook=true`；判定 `python3 judge.py crew-vs.log latest.log`。`logs/` 存了 6 轮的摘录（END×3、START、命令、关钩子）。

- 第 3 步（`CrewP1Test`，`-Dcrew.p1=run1` 然后 `-Dcrew.p1=reload` 用 `run_keep.sh` 读同一存档）：编译时另加真 `campaign/soldier/SoldierKind|SoldierPose|SoldierLod.java`、这里的 `SamModels` 替身、`tools/ai/crew/taov_stubs/*.java.txt`（去后缀放进 `com/verr1/...`）；**打包后 `zip -d crew.jar 'com/verr1/*'`**，运行时不带 TAOV 替身类，才验得了“无 TAOV 不加载 TAOV 类”。
- 已知测试环境问题：测试驱动 halt 后客户端有时不退出，跑满 timeout（服务端日志已有 `All dimensions are saved`，存档有效）。
