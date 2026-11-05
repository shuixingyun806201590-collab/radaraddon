# GV-12 地面 AI 坦克：二次召唤失灵、存蓝图丢炮塔、烟看不见、巷战不出击

> 给执行者：这张卡就是你的提示词。第 4 段验收不许删改。

- 状态：已推送（编译通过、离线台架通过、**运行待验**）
- 来源：用户 11-03（GV-9 会话，日志 `d60d7c69-debug.log` / `0d33b834-latest.log`）："用 TAOV 的蓝图保存块保存后炮塔消失……能找到备份的 ai 蓝图文件里炮塔移过来吗""烟雾发射器有时候一点烟都没有，和面包军火库的烟雾弹差距很大""不喜欢动，巷战里主动性很低，不肯主动出击，喜欢爬窝""第一次打没问题，第二次召唤炮塔不瞄准对方、一直在打烟、面对面也不开炮"
- 执行：Claude（GV-9 会话）；允许替代：无
- 准入：能推送 GitHub；能跑 `tools/ai` 离线台架（javac 17）
- 审查：主会话 Claude / 高
- 基线：`feat/gv8-turret-assemble@97edd1af`｜分支：`feat/gv8-turret-assemble`（用户指令：只推这一条，不合并、不开 PR、不部署）
- 部署：本卡不部署
- 相关：[GV-11 卡](2026-11-02-gv11-crew-tactics.md)；技术卡 [TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)；经验 [ground-reuse](../../../工作经验/lessons/ground-reuse.md)、[ground-urban](../../../工作经验/lessons/ground-urban.md)、[ground-crew](../../../工作经验/lessons/ground-crew.md)
- 不许碰：GV-2 代价表 / 局部采样器权重、GV-3 火控、TAOV 质量读法、Registry / NBT / 协议

## 1 根因（日志 / 台架证据）
| 现象 | 根因 | 证据 |
|---|---|---|
| 二次召唤：不瞄准、一直放烟、面对面不开炮 | TAOV 池复用船号：8 号 00:50:18 判死回池，00:51:08 新车还是 8 号。测试坦克的旧单位（回池的船体仍在，`shipById` 不为空）继续开同一艘船；挨打记录 / 火控登记（`attach` 遇已有条目直接返回旧的）/ 履带排 / 驾驶员状态都按船号存 | 新车挂 AI 后 6 ms 就"3 smoke grenade"；同一秒烟两次（00:53:49.493 / .590）；修履带 4 次 |
| 旧单位还挡射界 | 旧单位的位置 = 本车位置，误伤走廊判它"在炮线上" | `laneClear` 单元：本车位置的友车不挡 |
| 存蓝图丢炮塔 | `AISchematic.create` 只拍船上方块；组装后炮身在 CBC 装配体、炮塔壳在 companion 的 bearing 装配体 | 00:55:04 存档，00:56:47 起造车 40 次 `no cannon block at mount+2` |
| 远处看不到烟 | `ServerLevel.sendParticles` 不带长距只发 32 m 内玩家；AI 在 100–300 m 外放烟 | 源码：`ServerLevel.sendParticles(player, …, longDistance)` 512 m |
| 烟"贴地一小团" | AI 弹飞 19–21 刻就落地（引信下限 26），落地炸：烟云实体贴地，粒子 y+0.4、σ1 一半在地里；光学球却是 16 m | `GroundSmokeWorld.solve` 实算 |
| 巷战爬窝 | ①射击位只在本车 0–85 m 环上找，12 方位在 60 m 环上间隔 31 m，扫不到 10 m 宽的街；②找不到就"接敌"到离目标 rangeMin+20 = 80 m 停下，重搜仍空 → 永远停在楼后；③开火许可要 ≥ 60 m，街角 30 m 的敌人不打 | 台架 tac_urban（改前）：120 s 无视线、0 发，`endMode=CLOSE` |

## 2 实现
- **回池清状态**：`MixinAIPoolArenaKeep` 的 discard RETURN（HEAD 被战役 / 竞技场拦下的不到这）反射调 `GroundShipReset.pooled`：测试坦克单位、`GroundCrewHits`、`GroundTurretArmor`、`GroundGunRegistry`、`TrackRowWatch`、`TrackCrushQueue`、`GroundPilots.reset`、`GroundNavGoto.stop`。`GroundGunRegistry` 新造好的车先删同号旧条目再 `attach`；`GroundTacTest` 造好时把同号旧单位标死；`laneClear` 跳过 2 m 内的"友车"。日志 `[GV-12] test tank … : 模式`、持靶 15 s 不开炮打一行带炮的阻塞原因。
- **炮塔移植**：随包参考 `data/radaraddon/ground_ai/t72_turret_ref.nbt`（原版 T-72 蓝图副本，不随 sync 变）。游戏侧 `GroundTurretGraft`：造车 / 收编时炮座 +2 没有 CBC 块且未组装 → 按炮座平移只往空格放参考炮身 + 炮塔壳（方块实体坐标改写）+ 胶盒，下一拍照常 bringUp。离线 `tools/ai/t72_turret_graft.py`；`jar_ai_blueprint.py add/sync` 默认自动补（`--no-graft` 关），`check` 对缺炮塔蓝图报 WARN；补时按 TAOV 格式更新 `block_data.size`、列表 `count`、`y_bound`（repairAt 只放 y_bound 内的层）。只认 companion 紧挨炮座的布局（xgetl 那种不碰）。
- **烟**：`SmokegrenadeexplodeProcedure` 粒子逐玩家长距发送（256 m）；烟云粒子按光学球填（半径随 60 刻从 25 % 长到 8 m、中心抬 1.6 m）。AI 弹：炮塔顶（`coverHeight`）上方出膛、离地 `smokeBurst` 1.5 m 空爆（引信 = 飞到炸点刻数，`ai_smoke_life` 任意 > 0 生效；AiMissileShip 40–100 不变）；台架球心 `smokeLift` 3.0。
- **巷战**：`fireMin` 15 m（开火许可；`rangeMin` 60 只管空旷地选位）；本车周围无射界 → `GroundFirePos.approach`：从目标放 64 条射线，地面不高过目标 1.5 m 的段 = 街道走廊，候选在 64…330 m 与近距 25/40 m（代价 1），离本车或目标地面 6 m 内（排除屋顶），按行程 + 射程排，前 40 个做精确炮线 / 可停 / 烟检查；开往该点 = CLOSE，途中一看见目标就地开打（街口），不再开进敌人那条街；导航到不了的点记 1200 刻 10 m 不再选；仍没有 → 沿连线接敌到 fireMin+15 m，终点落在可停格上。

## 3 无效尝试
- 齐射 4 发 / 8 m：偶数发中线前 15 刻有缝，tac_smoke_repair 抢修中挨打 2；5 发 / 7 m：44 m 宽墙挡住自己炮线超出 18 m 侧移，tac_angle 侧面 94°。保留 3 发 / 9 m。
- 接敌兜底终点不落可停格：目标在楼里时导航去"直线最近点"，开进反方向的横街掉不了头（台架 j3）。
- 10 m 街道：T-72 宽 5 m，净空 3.75 m 只剩 2.5 m 可行带，局部采样爬行、街口进不去；主场景用 12 m 街，10 m 另设 `tac_urban_narrow`（121 s 才开火，窄街驾驶列为后续）。
- 途中一看见就在街口开打：现有城区场景无区分（直线时间过期的重搜先把点改到 80–90 m），变异抓不到，保留为条令行为、不设变异；曾见过的反例（开到离武装车 21 m）出在已撤掉的"400 刻"规则下。换位（SCOOT）落到接敌搜索时照样开到点、不"一看见就停"（tac_urban_duel：停在原地等于没换位，下次搜索再往敌街深入 25 m，末发 31–33 m → 改后 80 m）；换位排除近距环的版本无区分，没留。
- "接敌点按'400 刻没近 5 m'才过期"（替直线时间）：12 m 街里与原规则同分（变异 43 s vs 47 s），没证据就没留。
- 窄街 150 s 0 发、射击位每 0.6 s 轮换：是上一条"400 刻没近 5 m"规则造成的（去掉后 121 s 开火）；曾怀疑导航失败标志滞后，查 `GroundNavPilot.goTo` 立即置 PLANNING，不成立，未改。
- `tac_angle.angleMean` 被打了就换位的到位航向主导（正对变异读 37°），另加站定 2 s 后的 `angleSettled`（真 25°，变异 0°）。

## 4 验收（不许删改）
1. `python tools/ai/test_ground_tac.py`：全部门 + 全部变异抓到（含 GV-12 六个城区场景（含拐角 25 m、10 m 窄街）、`angleSettled`、三个 GV-12 变异 + 单元变异）。
2. `python tools/ai/test_ground_blueprint.py`：GV-12 移植往返 / 尺寸 / y_bound / 幂等 / Java 约束，变异 25/25。
3. GV-2 / 链 / 战役 / 火控台不回退。
4. 游戏内（运行待验）：同一存档连续两轮 `/radar_gv3 spawn red|blue`，第二轮炮塔跟目标、不乱放烟、`[GV-12] test tank … 模式` 有交战；存了缺炮塔的蓝图后造车日志 `[GV-12] … grafted the reference turret`；200 m 外能看到 AI 的烟；城区里两车 1–2 分钟内开到街口对射。

## 5 后续
- 窄街（≤ 10 m）驾驶：局部采样在 2.5 m 可行带里爬行 / 街口冲过头掉不了头（三点掉头）。属 GV-2，另开卡。
- 主动搜敌（感知范围外无情报时的 HUNT）：测试坦克 / 战役都在 700 m 内全知，本卡未做。
- 用户另存的 T-72 蓝图：请把实例 `ai_schematics/default-T72.nbt` 发来或跑 `jar_ai_blueprint.py sync --game <实例>`（自动补炮塔）后打包；否则重启后仍用 jar 原版（数据包先载、同名文件夹版跳过）。
