# 地面 AI：在 mod 自己生成的道路 / 城镇 / 首都上开车（GV-20）

- 状态：离线台架已验（真实生成器 → 游戏地类规则 → 闭环行军 / 遭遇）；游戏内未验
- 适用范围：`GroundTerrainLevel`、`GroundColumnRead`、`nav/GroundNavMap`、`GroundNavRules / Search / Smoother / Local / Pilot`（汽车）、`tools/ai/ground_world`；2026-11-05
- 检索词：隧道 桁架桥 横梁 悬崖 人行道 路灯柱 花坛 步战车 净距 居中 圆角 转弯半径 倒车调头 停车点 GWD1
- 来源：[GV-20 卡](../../docs/ai/tasks/2026-11-05-gv20-road-city-driving.md)

## 事实与根因
- 隧道：建成掩膜只盖路面（2.5），9 宽洞路肩读成山顶；墙脚也当悬崖堵 → T-72 只剩一格带。
- 桁架桥：满宽横梁（+12）每 8 格读成墙；台阶半砖上 boreOpen 只看样本路面高。
- 城镇：立面 20 格高的栅栏 + 锁链把人行道读成 SOLID（悬挂层只认细块、扫 16 格）。
- 步战车 12×7 m、转弯半径 8.9 m：拉直按放宽净距贴弯内侧路灯柱，局部层要满净距跟不上；圆角被短腿压到 < 转弯半径；只剩"原地等"时永远等静墙；车角离心 7 m，按坦克 6 m 阈值不查；主街广场急弯（内路灯、外花坛）一次转不过（余量 0.12 m）；离终点 13 m 起驾驶员盲开，窄处挪进路灯柱。
- 生成器缺陷：桁架桥接东引桥的弯道外侧桥面不铺 → RD-10 已修，见 [桥弯](road-deck-bend.md)。

## 修复与无效尝试
- 有效：路面规则在硬宽 4.5 内、桥面也用、boreFloor 容一步；悬挂栅栏 / 墙算细、扫 32；悬崖只堵上沿；汽车 carMargin 0.1、自家净距寻路、routeNeed8 少半格、车心插值；先满净距拉直 / 圆角再退放宽；窄处路线居中（≤1.5 m、钉圆角、斜率 8°）；圆角 ≥ 转弯半径（放不下并下一角）；静墙也放宽；倒车调头（满舵反打每段 3 m）；车角阈值按半对角线；窄处终点只正前方才交驾驶员。
- 无效：侧面四分点检查（过严；零余量又无场景需要）；hardRadius 5.0（T-72 路堑 / 桁架失败）；汽车角点余量 0.15–0.2（乱跳）；平滑只按满净距（桥、隧道失败）；lostAfter 治不了 mir_urban_s3。
- 坑：1 ms 墙钟预算在负载下不可复现 → 世界场景只用计数预算；能碾长椅算 hardHits → 用 solidHits；交战胜负对驾驶细节敏感（首都胜 / 平乱跳），只门开火 / 半截 / 顶墙。

## 下次如何验证
`python tools/ai/ground_worlds.py` 导出；`test_ground_nav`、`test_ground_chain`（w_* / car_w_* 与汽车变异体）、`test_ground_tac`（wenc_*）。

## 定位入口
`WorldClassify.classify` ↔ `GroundTerrainLevel.classify`、`GroundNavMap.buildDerived`、`GroundNavSmoother.centre / fillet`、`GroundLocal.kTurn`、`GroundNavPilot.carRoomAt`。
