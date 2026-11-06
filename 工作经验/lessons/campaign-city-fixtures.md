# 战役城镇的模组方块：锁住、只写一次（fix/city4-fixtures，2026-11-02）

## 症状 / 证据
- CITY-4 A 档复核（`docs/ai/tasks/2026-11-02-city4-dense-harbour.md` §8）：海岸城每城 26 件 Create/CBC 方块，炮尾/药室/炮管精准采集掉本体 = 白送一整套钢炮；炮座接动力即可就地组装使用。
- 可重复：区块游标不存档，重启后未进 `doneChunks` 的区块整块重跑；被挖处是空气（探针算可写）→ 重新放下。`tools/ai/test_campaign_city_rerun.py` 第 3 项复现（HOLE）。

## 根因
- 施工"同状态则 keep"只防重复写，不防"写过、被挖、再写"；`doneChunks` 与撤销日志随世界存档写，区块随卸载写，两者在杀进程/崩溃时不一致。

## 修复
- M1：`CampaignCityWork.unpack` 列出 palette 非 `minecraft:` 的位置 → `CampaignCityData` 每区新键 `fixtures`（旧档读空）；`CampaignProtection.locked` 与 `explosion()` 认 `CampaignCityBuild.fixture`（BUILDING/BUILT 且非拆除中）。挖不掉、右键不了、活塞推不动、炸不掉；undo 清空。
- M2：`write` 跳过撤销日志里已有的位置（写过的永不再写）。只堵正常存档路径；杀进程窗口靠 M1（方块还在 → keep）。

## 验证
- `test_campaign_city_rerun.py` 3/3 + once 变异抓到；新 `test_campaign_city_fixtures.py` 7 项 + 4/4 变异；`test_campaign_city_build.py` 9 项 + 3/3（加"已是计划状态的不写不记"一项，M2 后原 rewrite 变异要靠它抓）。
- 运行待验：锁走 Forge 事件，离线测不到。

## 无效 / 注意
- 只靠"每世界最多 4 城"论证不行：重启重跑让它可重复。
- 只做 M2 不够：日志和 `doneChunks` 同一存档单元，补不上杀进程窗口。
- 跟进（`fix/city-fixtures-followup`）：fixtures 一开工就登记，施工的地面探针也问保护 → 嵌进地形的 fixture 格被本城自己的锁挡住永不写；施工期间本城 fixtures 不算（`CampaignCityLock.writing`）。锁不再依赖战役开启，只看城状态，undo 释放。
- 锁按位置不按方块：施工跳过（有人的方块）的 fixture 位置也会被锁；虚拟跑已把有人方块的列划出规划，实际极少。

## CITY-21（11-04）
- 首都卡"借区块"：快照一次借全（约 1089 区块）超 `AmmoChunkLeases.MAX_ACTIVE`=512 → 每次借 8 列（≤272 票），读完就还。
- 指令首都没出现：脚下的点规划为空被拒 → 先周围后四区，再改地形（[TK-012](../tech/TK-012-city-terraform.md)）。

## 铁路方块被锁（RAIL-2，11-05）
- 症状（读码）：M1 锁全部非 `minecraft:` 方块，车站、轨道、车挡也在内；右键被取消 → 不能在站里组装火车。
- 修复：`CampaignCityLock.fixture` 对 `CityStation.railway(id)` 放行（旧档按方块判）；钢炮等照锁。
- 验证：`test_campaign_city_fixtures.py` 17 项 + rail-lock 变异；实机待验。
- 相关：游戏端类型检查的办法见 [campaign-game-typecheck](campaign-game-typecheck.md)。
