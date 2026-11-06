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
