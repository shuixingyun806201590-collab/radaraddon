# TK-004 战役把坐座椅玩家放到 3000 万格外

- 状态：已缓解（代码修复已推送 `7f6b9fe2`，诊断行 `f3a5c8b9`），实测待验；逆变换为何原样返回尚未确认｜首次：2026-10-20｜最近复发：2026-10-20｜耗时：约 2 轮
- 关键词：坐垫 座椅 坐在飞机上 不发射导弹 PAC 不锁 节点不布置 AI 不来 雷达没有你的航迹 距离 31145747 30663022 载具识别 脚下 船坞坐标 2.87e7 playerPos pointToWorld
- 牵涉模块：campaign（CampaignIntel、CampaignBases、CampaignRuntime、CampaignPlayerShip、CampaignDebug）、vs2（VsPhysics、VS2ReflectionHelper）
- 相关任务卡 / 经验：[区域战役卡](../../docs/ai/tasks/2026-10-19-regional-campaign.md)（第十七轮追加）、[战役审计经验](../lessons/campaign-audit.md)、同类坐标污染 [TK-001](TK-001-vs-shipyard-blast.md)

## 症状
- 玩家坐在 VS 载具的座椅/坐垫上进敌区：PAC 不锁、不发射，战斗机不来，节点方块不布置。
- `/campaign debug`（两张截图，10-20）：
  - "载具识别 脚下"；
  - 最近节点 31,145,747 / 30,663,022 格，最近敌机 31,143,423 / 31,171,011 格（主世界边界才 3000 万）；
  - 防空火控"雷达没有你的航迹"；节点"方块未放置（水平 1000 格内才布置）"。
- 不坐座椅时（老世界截图"包围盒"识别）距离正常，所以只在坐着时出现。

## 根因（读代码确认；最后一步未实测）
- VS2 把座椅上玩家的实体坐标放在船坞空间（约 2870 万格外）。`CampaignPlayerShip.resolve`（`CampaignPlayerShip.java:41`）第一步按 `p.blockPosition()` 找到船，所以显示"脚下"。
- 旧 `CampaignIntel.playerPos` 只走一条路：`VsPhysics.pointToWorld(ship, p.position(), false)`（仿真逆变换，`VsPhysics.java:103`），结果没有校验。截图距离说明返回的仍是船坞坐标。它为什么没换算（某类船的变换不可用、反射退化成恒等，还是别的原因）**尚未确认**。
- 战役所有"玩家在哪"都走 `playerPos`，一个点错就全链失效：
  - `enemySees`（雷达探测距离）、`nearFlat`（节点 1000 格布置）；
  - `near`（1800 格实体化 / 2400 格虚拟化）、威胁 HUD；
  - 目视射线：旧代码直接用 `p.getEyePosition()`，从船坞起射；
  - 选址"附近有玩家"：旧代码直接用 `p.position()`。

## 不变量（以后改代码不能破坏）
- 战役里玩家的世界位置**只能**来自 `CampaignIntel.playerPos`，不得直接用 `p.position()`、`p.getEyePosition()`、`p.blockPosition()` 参与距离或射线计算（`CampaignPlayerShip` 找船这一步除外）。
- `playerPos` 的返回值必须通过 `inWorld`（|x|、|z| < 2700 万，`CampaignIntel.java:43`）。换算链依次是：仿真逆变换 → 正向 shipToWorld → 船心，取第一个在世界内的结果；任何换算的结果都不能未经校验就返回。
- 发现坐标在船坞时，先换算再用。不能为了"让距离变小"去改阈值，也不能把船坞坐标塞进探测或布置判定。

## 无效试法
- 只在 `playerPos` 里调 `pointToWorld(..., false)`、不校验结果 → 换算失败时原样返回船坞坐标（本卡症状）。
- 以为是新世界或创造模式造成的（第一轮让用户开 `engage_creative`）→ 创造模式豁免只解释"AI 不打"，解释不了 3000 万格的距离；坐座椅才是触发条件。

## 回归保护
- `tools/ai/test_campaign_threat_hud.py`："a seated player's shipyard position is always converted to world space"（检查换算链、`SHIPYARD_EDGE`，以及战役代码里不再出现 `p.getEyePosition()` / `p.position().distanceToSqr`）。
- 运行时：`/campaign debug` 的"坐标"行（`CampaignIntel.playerPosReport`，`CampaignIntel.java:34`）显示原始坐标（世界/船坞）、三种换算各自的结果和最终采用值。
- 日志：首次回退时打 `Campaign: shipyard position of <玩家> not converted by the simulation inverse (ship <类名>), using <坐标>`，可据此确认失败的船类。

## 复发记录
- 2026-10-20｜新世界坐座椅飞行，节点不布置、PAC 不发射；debug 距离 3.1e7｜区域战役卡第十七轮追加
