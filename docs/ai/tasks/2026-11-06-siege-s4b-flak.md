# SIEGE-S4b 城镇防空圈开火

- 状态：待审（**未编译**，等本机打包编译回报）
- 来源：[PL-016](../plans/PL-016-city-siege-20261106.md) 4.7 / D5 / D8 / D9（用户 11-06 拍板）；炮位数据 = S4a（城市会话，`CampaignCityGuns`/`CityGun`）
- 执行：本会话 session_01AcTM7Q6ZtjE8ux86JwEXEM（B 档）｜审查：B 档另一会话；弹道/引信可请专责过目
- 基线：`origin/integrate-20261014@73f5d1ed` ｜ 分支：`feat/siege-s4b`
- 不许碰：S4a 的炮位摆法与存档键；`live_limit` 等预算数值

## 1 目标与玩家可见结果
`city_siege=1` 时，首都的防空炮一看到玩家飞机就开火；某区主城在攻城中、或玩家飞机在城里投弹/开火（近 2 分钟有爆炸且附近有玩家飞机）时开火；攻下的城、风景小城永不开火。轻炮打 CBC 近炸高射机炮弹，重炮打 CBCMS 防空榴弹（装 CBC 近炸引信）；炮管不转。阵地挨炸会停火：首都 20 分钟后恢复，主城到本场攻城结束。

## 3 设计
- `CampaignCityFlak`（顶层，事件订阅类）：`CampaignRuntime` 每 tick 调 `tick`，每秒刷新哪些城开火（`CampaignCitySiege.taken/mainOf/besieged/capital`，周边 1000 格内要有玩家），每 5 tick 干活：每门炮用 `CampaignCiws.pickShip` 找飞机（`aircraft`、离地 >8、炮口到目标有视线），算提前量（一阶两遍 + 重力下坠），`friendlyInLine` 防误伤，再按"离目标近的炮先打"在全局在飞上限 64 发内开火。轻炮 120 发/分（打 2 s 停 2 s），重炮 20 发/分；射程 500 / 900。
- `CampaignCityFlakShot`：轻炮 = `CampaignGepardGun.fire`（flak_autocannon + proximity_fuze + 曳光）；重炮 = 方块物品造弹（`getProjectile(level, stack)`）`cbcmoreshells:antiair_he_shell`，`setFuze(proximity_fuze)`，没装 CBCMS 或造不出时用 CBC `shrapnel_shell`；弹上标 `CampaignSource`（城位负号，非 0 即可）。
- D8：`ExplosionEvent.Detonate` 中爆炸点离炮口 ≤10 格算该阵地挨一下（重 4、轻 3 下停火）；同一事件里，主城半径 +200 内的爆炸若 400 格内有玩家在飞，就算"惹了"。损伤、停火、惹了都**不存档**（重启即修复）。
- 明确不做：炮管转动（用户接受）；打导弹；弹药补给（D5 虚空无限）。

## 4 验收
- `python tools/ai/test_siege_glue.py`：S4b 契约（开关、哪些城开火、64 发上限与就近优先、射速射程、只打飞机且有视线、重炮 CBCMS + 近炸、D8、只读已加载区块、无内部类）全过。
- 编译：本机 `compileJava` 无错。
- 游戏内（交整合卡）：首都上空飞过被打（日志无报错，能看到曳光与空爆）；主城没攻城、没惹时不打，攻城开始后打；攻下后停火；风景小城不打；炸一处阵地数次后它停火，首都 20 分钟后恢复；CBCMS 实际弹种按 0.2.23 本机核对（若有机炮防空弹或 antiair 自带近炸，改 `CampaignCityFlakShot`）。

## 6 结果
- 11-06：已写，推 `feat/siege-s4b`。`test_siege_glue` 全过，`test_campaign_capture/shell`、`test_ground_campaign` 全过（`test_campaign_air_defence` 在整合线基线上就报错，与本卡无关）；javac 语法扫描无语法错；**未编译、未进游戏**。

## 7 风险与未知
- CBC 的爆炸是否都走 Forge `ExplosionEvent.Detonate` 未核：不走的话 D8 的炸停火、"惹了"会少算（只影响触发，不影响开火本身）。
- `antiair_he_shell` 的方块是否实现 `getProjectile(Level, ItemStack)`、是否有 `setFuze`：按 CBC 大炮弹惯例写，0.2.23 待本机核对；造弹失败会回退 CBC 榴霰弹。
- 近炸引信高仰角弱（TK-013）：D9 用户定用自带引信，实测打不下头顶目标再带证据回报。

## 8 用户实测后 4 项修正（11-06，基于 integrate 1d5b4f48）
- 打到旁边房子，查到的原因：
  - 弹在炮口那格空气里生成；
  - 视线只从炮口直连目标，而弹实际飞向提前点并下坠；
  - 低仰角时弹横着出膛，直接撞上炮坑墙和近处的房子。
  - 近炸引信主要查实体，不是主因（未在游戏里验证）。
- 修法 1：弹改在瞄准线上 `CityFlakAim.OUT`=2 格处生成。
- 修法 2：开火前按真实弹道检查路径，算法见 `CityFlakAim.path`（重力 + CBC 线性阻力，每 tick 一点）。
  - 检查范围：从炮口起，到交会点前 16 格为止（不把目标机体当障碍）。
  - 路径上有方块就不打，这门炮歇 1 秒，计入"弹道被挡"。
- 重炮改定时引信：`createbigcannons:timed_fuze`，`FuzeTimer` = 解出的交会 tick（扣去 OUT 那 0.25 tick，四舍五入，限 3–495）。
  - 弹寿命不短于引信 + 20。
  - CBCMS 防空高爆弹和退回用的榴霰弹都装定时引信；CBC 没有定时引信时才退回近炸。
  - 轻炮不变，仍走 Gepard 的近炸。
- 提前量改由 `CityFlakAim.solve` 解：提前量、下坠、阻力和爬升减速一起算。
  - 解出的弹道必须在 2 格内命中目标，否则视为打不到、不开火。
  - 照实际弹道：重炮直射上限约 360 格高，110 tick 内追不上的目标不打。
  - 旧的 `lead()` 已删除。
- 仰角 35°–90°：目标和炮的实际指向都必须 ≥35°。
  - 选目标时，低于 35° 的直接跳过，换下一架飞机（`CampaignCiws.pickAir` 新增带过滤的重载）。
  - 目标俯冲导致指向低于 35° 时不开火。
- 区块未加载：
  - 炮口所在区块不是 entity-ticking 时，这门炮不开火、冷却不走、也不找目标，计入"炮位区块未加载"。
  - 弹道上任一点或交会点所在区块不 ticking 时不开火（弹不会飞进会冻住的区块），计入"弹道过未加载区块"。
  - 城的 1000 格玩家门槛保留。
- 日志（CityFlakVerdict）新增计数：仰角不足 35°、弹道被挡、弹道过未加载区块、炮位区块未加载。
- 验证：
  - `tools/ai/test_city_flak_aim.py`：纯算法测试，另用桩编译真实的 CampaignCityFlak / Shot / Verdict / Aim / CityGun 实际开火，变异 18/18 被杀；
  - `test_city_flak_verdict`、`test_siege_glue`、`test_siege_rules`、`test_campaign_ciws`、`test_aam_air_only`、`test_campaign_vehicles` 全过；
  - `CampaignCiws` 两个 pickAir 方法原文带桩用 javac 编过；
  - 全量 javac 用 `-Xmaxerrs 100000` 扫过。
- 状态：**未编译游戏 jar、未进游戏**。
- 运行待验：
  - CBC 定时引信的计时方式：是否每 tick 减 1、到 0 起爆，可能差 ±1 tick；
  - CBC 每 tick 先移动还是先加力：会带来约半 tick 的重力差；
  - 重炮 8 格/tick 加 0.01 阻力，射高有限，高空目标会显示"没有玩家飞机"（打不到）。
