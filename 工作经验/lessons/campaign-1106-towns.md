# 城镇不开工 / 路边竹子顶方块（CITY-31 + RD-11，11-06）

## 症状 / 证据
- 用户 latest.log 11-06：城 4/5/9/13/17/21 都"已选址"，玩家传送到中心 0~213 格内仍是"已选址"，日志没有一条"开始准备"；status 也不显示阶段（WORK 为空 = 从没 tick 过）。
- 截图：路边每根竹子顶上一块草/土/苔藓/沙。

## 根因
- CITY-31 把城扩到 24 个城位（城位 i 在区 i%4），`CampaignCities.build` 的每 tick 循环还是 CITY-3 的 `k < ZONES` / `% ZONES` → 只有 0..3 号城位会准备、施工。离线测试只测纯函数和存读，没碰这个 Forge 事件循环。
- `CampaignRoadGround.floor()` 从 MOTION_BLOCKING_NO_LEAVES 往下跳原木/树叶/可替换/流体，竹子（含竹笋）、甘蔗、仙人掌、巨型蘑菇不在列 → 竹顶当地面，护坡/表土铺在竹顶上。`CampaignBases.ground()` 同病。

## 修复
- `CampaignCityData.turn(now, k)` 轮转全部 SLOTS，build 循环走它。
- `CampaignRoadGround.tallPlant`：floor 往下穿、classify 归 PLANT；`CampaignBases.ground` 同用。已建的路：`CampaignRoadPlantFix` 每 2 tick 扫路日志，高植物正上方日志里的土类方块（≤12 格一叠）从上往下按日志复原；被人改过、属于村庄的跳过。

## 验证
- `test_campaign_city_slots.py` 8 项 + 7/7 变异（含 build 循环源码检查 2 个）；`test_campaign_road_runtime.py` 26 项 + 5/5；类型检查本次文件 0 错。运行待验。

## 注意
- 改城位数后，凡按 `ZONES` 迭代的都要查（`grep "< ZONES\|% ZONES"`）：路网按区对，城按城位。
- 已建城镇在竹林上的平整不回改；新城的地形快照走新 floor。
- undo 会把该区路网"施工"关掉并存档；`roads=1` 不会再打开它，要 `/campaign roads build <区> on`（该存档 4 区都是关的）。
