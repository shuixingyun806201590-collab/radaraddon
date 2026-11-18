# 士兵实跑场景（SOLDIER-4A 起，4B–4D 复用）

两条路：
- **A. 容器里的真源码 + 替身台架**（TK-017 做法，本目录 `*.java.txt` / `stubs/` / `build.sh.txt` / `run.sh.txt` / `cut.py`）：录像用，`video/` 里是成品。
- **B. 完整模组 jar**（整合线构建的那一份）：spark 基线、CBC 炮弹、真 VS 飞机这类替身做不到的项目。

## A. 真源码 + 替身台架

**编进去的真源码**：`campaign/soldier/**`（含 client 渲染器）、`campaign/siege/**`、`campaign/city/**`、`campaign/rail/**`、
`CampaignSiegeInfantryOrder`、`campaign/contest/ContestGroundPlan`、`fleet/client/SamNode`、`SamTrack`、`SamModels`（删掉导弹 / 发射架两个方法）；
士兵模型、贴图、zh_cn / en_us 语言、`soldier_shot` 伤害类型。

**替身**（`stubs/`，42 个类，只写士兵包真正调到的方法）：主类 `RadarAddonMod`；`vs2/*`（`isLiveMinecraftLevel` 恒真、射线走原版 `level.clip`、
无船缓存；`getLoadedShipById` / `getShipAABB` 只认替身飞机 7001）；`CampaignSavedData` / `CampaignUnit` / `CampaignIntel`（`exempt` = 驱动的
`hidden` 开关）/ `CampaignCitySiege`（0 号城被围）/ `CampaignCiws.pickAir`（返回替身飞机盒）；`BlastWorldPoint`、音效、`rcws` 枪口焰、
`bread/*` 炮弹实体、`guidance/*`、`FleetIconCache.baking()`。

**替身做不到、录像里不算数的**：
- 飞机是 `block_display` + 驱动每 tick 更新的碰撞盒（`SoldierGameTest.airBox`），不是 VS 船；`CampaignCiws.pickAir` 的真实筛选（排除战役船、
  玩家船类型）没跑。真 VS 飞机要走 B。
- 爆炸只录了 TNT（`ExplosionEvent.Detonate` 分支）；CBC 炮弹的 `CbcExplosionHooks` 后备分支要 CBC 本体，走 B。
- "隐身"是替身 `CampaignIntel.exempt` 返回真，不是真潜行 / 观察者模式。
- S4 的"队友跃进"由驱动每 tick 调 `SoldierSquad.bounding` 标记，不是队友自己进入 ADVANCE。

**搭法**：台架目录 `$RG` 照 [AIRC 从零搭建](../../airc/realvs/README.md) 的 Forge 部分（安装器、`fetch.py`、官方名 jar + `cp.txt`、
`official2srg.tsrg`、`launch.py`）。再：
1. 超平坦世界：服务端 `server.properties` 写 `level-type=minecraft\:flat`，起一次到 `Done`，`world/` 拷成 `$RG/world-pristine`。
2. `launch.py` 打印的命令存成 `$RG/launch.sh`：`-Dairc.client=1` 换成 **`-Dsoldier.test=true $JVM_EXTRA`**（`Boolean.getBoolean` 只认 `true`，
   写 `=1` 驱动不跑）、`--gameDir $RG/game`、`--quickPlaySingleplayer soldier`。
3. `RG=$RG bash build.sh.txt` → `$RG/game/mods/soldier-4a.jar`；`RG=$RG bash run.sh.txt` 录一轮（约 145 s）；
   `python3 cut.py $RG/soldier-run.mp4 $RG/rec.txt $RG/game/soldier-test.log video/` 按日志剪四段。

**踩过的坑**：Xvfb 窗口没焦点 → 集成服务端暂停（`options.txt` 写 `pauseOnLostFocus:false`，`run.sh.txt` 已写）；FIX1 的
`SoldierPlayers` 按 tick 缓存玩家坐标，传送和刷班放在同一 tick 会用旧坐标刷班（驱动提前一 tick 传送）。

**驱动时间线**（`SoldierGameTest.java.txt` 头注释；每段开头重刷一个 4 人班，`soldier-test.log` 每秒一行 `P` 记每个兵的姿态与位置，
姿态号见 `SoldierPose`：0 持枪 1 走 2 瞄准 3 换弹 4 手势 5 蹲 6 冲 7 卧倒）。

## B. 完整 jar（`scenario-4a.txt` 里是可以逐条粘贴的命令）
- JVM 参数 `-Dradaraddon.soldier.debug=true`：服务端日志打 `[Soldier] shout …`、`[Soldier] blast at … via detonate|cbc-fallback …`、
  `[Soldier] rays peak/tick …`（台架 A 也开着）。
1. 战役开启、`city_siege` 开启；玩家站在被围城镇街上，创造模式。`/campaign siege soldiers 6` 连刷 4 次，等 10 s。
2. **CBC 炮弹**：用 CBC 高爆弹打一次兵附近。判据：这一炮 `[Soldier] blast … via …` 只出现一次。
3. **真 VS 小飞机**：在兵头顶 10–30 格悬停。判据：`shout drone`；兵躲到屋檐或树下；看得见玩家的兵照常开火。
4. **spark 基线**（改动前后 jar 各 3 次）：`spark profiler start --thread *`，60 s，`spark profiler stop --save-to-file`；
   `python3 tools/ai/spark_report.py <文件> "campaign.soldier" "Server thread"`；改动后 ≤ 改动前 ×1.10（取中位数）。

## 记录
结果写进对应任务卡第 6 段：日志摘录（玩家名写成"玩家"，不贴 IP）、录像文件名、spark 数字。
