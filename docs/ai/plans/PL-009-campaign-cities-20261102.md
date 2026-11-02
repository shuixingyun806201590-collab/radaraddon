# PL-009 战役城镇：把城镇原型做进游戏，怎么做才不卡、不和节点/路网打架

> 给策划（Claude Fable 5.1 / 最高）：先读完第 2 段全部输入，再动笔。至少给两个方案、各写代价；用玩家的话写。

- 类型：新点子评估（新系统）
- 策划：Claude Fable 5.1 / 最高（或用户另行授权）｜拍板：用户｜复核：Claude Opus 5.5 / 高
- 状态：待想（开卡：Claude Opus 5.5，11-02）

## 1 问题
用户 10-31："城镇肯定要做的"。目前只有 Python 预览原型，游戏里没有城镇。要定：城镇放在哪、多大、什么时候生成、和战役节点（CNV-1 节点建筑）以及 RD-3 路网怎么衔接、施工量怎么控制。

## 2 输入
- 用户原话：10-31 "鹿特丹式城镇"预览获认可并要求加 Create / CBC 方块；"我死活没看到你做的城镇"；"城镇肯定要做的，节点包括 GPT 做的节点调整都需要做"。
- 原型：分支 `feat/campaign-cities` 的 `tools/ai/city-proto/`（`city_proto4.py`：贴地形的山城与海崖城、不规则街道与楼梯巷、商港、海军基地；`city_mods.py`：CBC 炮台/弹药架、Create 传动/锅炉/风车/龙门吊）。
- 已有系统：
  - CNV-1 节点建筑（`CampaignVillages` 等，GPT，`docs/ai/tasks/2026-10-31-campaign-node-villages.md`）：JSON 建筑件、按节点布局、限速施工 64 块/tick、`CampaignVillageData` 存档、施工记录可撤销。
  - RD-3 路网（`campaign/road`）：节点为顶点，城镇铺装 / 进场路 / 环路已有；点缀避让全网硬路面。
- 性能教训：0.1.5.3 spark（10-31）路网施工 refreshBusy 每分钟 7–13 s，用户让路网和控制区坦克 AI **默认关**（`d65449bd`，`/campaign config roads 1` 打开）。城镇方块量比路网大一个数量级（原型一座山城约数万到十几万块）。
- 约束：不改 Registry ID / NBT / SavedData 旧键；扫描只读已加载区块；世界渲染不涉及。
- 技术卡索引：已查，无城镇/村庄技术卡；经验 `campaign-roads-rd3`（模组天然方块、施工撤回）、`perf2-terrain-spawn`。

## 开卡人可行性备注（Opus，不定方向）
- 最省的路：城镇作为 CNV-1 的"大号建筑组"，复用其 JSON 件、限速施工、存档与撤销；原型的街道/地块算法移植为纯 Java 规划器（像 `campaign/road` 一样可离线测试、出预览图）。
- 施工量是第一风险：需要按玩家距离分批、每 tick 限块、只在已加载区块施工，且应有 `/campaign config cities` 开关，默认值由用户定。
- Create/CBC 方块是装饰（不放可动结构），无硬依赖时要有原版替代。

## 3–6（策划填）

## 7 拍板（用户填）
