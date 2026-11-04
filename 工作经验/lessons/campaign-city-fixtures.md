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

## 准备卡在"借区块"（CITY-21，2026-11-04）
- 症状：首都（半径 230）一直停在"借区块"。
- 根因：快照方形一次借全（首都约 1089 区块，半径 174 的城 729），超过 `AmmoChunkLeases.MAX_ACTIVE`=512，凑不齐，超时重来死循环。
- 修复：`CampaignCityBuild` 每次借 8 列区块（≤272 票），读完验完就还；规划时不借。
- 验证：离线只验了分片计算；运行待验。`test_campaign_city_*.py` 桩早已过期，编译不过。

## 指令首都没出现（CITY-21 §9）
- 根因：指令原样用脚下的点（水多坡陡），规划为空被拒；区回到自动选址，挑到万格外，玩家不知道。
- 修复：先周围后四区，都不行就改地形（[TK-012](../tech/TK-012-city-terraform.md)）；失败重试。
