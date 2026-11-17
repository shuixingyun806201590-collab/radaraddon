# 士兵实跑场景（SOLDIER-4A 起，4B–4D 复用）

真游戏里验士兵行为、采 spark 基线的固定流程。用**完整模组 jar**（整合线构建的那一份）跑，不用替身。

为什么不用 TK-017 的"真源码 + 替身"测试模组：士兵包依赖战役（`CampaignCiws`、`CampaignIntel`、`CampaignSavedData`、`CampaignGepardGun`）、围城（`campaign/siege/*`）、VS 射线（`WorldShipRayClip`、`VsShipCache`）、红外（`IrCue`）等几十个类，替身量接近整个模组。所以这里只给场景脚本和日志判据，在能构建完整 jar 的机器上跑（本机，或装了 Gradle 的容器）。

## 开关
- JVM 参数 `-Dradaraddon.soldier.debug=true`：服务端日志打这些行：
  - `[Soldier] shout <台词> by <实体> town <镇> squad <班>`：每次喊话；
  - `[Soldier] blast at x y z -> squad <班> duck until <tick> (fresh true|false)`：每次爆炸登记；
  - `[Soldier] rays peak/tick <n> (budget 48), soldiers <n>`：每秒一行，上一秒单 tick 射线用量的峰值。
- spark：见 TK-017"容器里自己采 spark"（`spark-1.10.53-forge.jar`）。

## 场景（`scenario-4a.txt` 里是可以逐条粘贴的命令）
1. 战役开启、`city_siege` 开启；玩家站在一个被围城镇的街上，创造模式（不被打死），记下坐标。
2. 刷满一个镇：`/campaign siege soldiers 6` 连刷 4 次，共 24 个兵。等 10 s。
3. **喊话**：玩家切到生存模式，走进士兵视线 10 s。判据：日志里至少 2 条 `shout`（contact、moving / covering、reload 之类）；屏幕上兵头顶有字幕；换个角度隔墙看不到字幕。
4. **炮击**：玩家先躲到所有兵的视线之外（墙后），在离最近的兵 12–20 格处 `/summon minecraft:tnt ~ ~ ~ {Fuse:1}`。判据：日志里这个班 `blast ... fresh true` 只出现一次；之后 2–4 s 兵趴下，再跑向掩体。
5. **CBC 炮弹**：用 CBC 高爆弹打一次兵附近。判据：日志里只登记一次，并记下它是从 Detonate 进来的，还是从 `CbcExplosionHooks` 的兜底分支进来的（看那一秒前后有没有 `campaign CBC explosion fallback` 之类的日志，或在兜底分支加断点）。
6. **低空飞机**：开一条 VS 小飞机，在兵头顶 10–30 格悬停。判据：日志 `shout drone`；兵躲到屋檐或树下，蹲着不动；玩家从地面露头时，看得见他的兵照常开火。
7. **spark 基线**（改动前 jar 与改动后 jar 各跑 3 次）：
   - 步骤 2 之后站在固定点，`spark profiler start --thread *`，等 60 s，`spark profiler stop --save-to-file`。
   - 读：`python3 tools/ai/spark_report.py <文件> "campaign.soldier" "Server thread"`。
   - 记 3 次的中位数，以及日志里 `rays peak/tick` 的 P95。
   - 判据：改动后 ≤ 改动前 ×1.10。士兵用随机 UUID 做随机种子，结果固定不了，所以取中位数。

## 记录
结果写进对应任务卡第 6 段：每步的日志摘录（玩家名写成"玩家"，不贴 IP）、截图文件名、spark 数字。
