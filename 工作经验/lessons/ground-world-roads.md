# 地面 AI：在 mod 自己生成的道路 / 城镇 / 首都上开车（GV-20）

- 状态：离线台架已验（真实生成器 → 游戏地类规则 → 闭环行军 / 遭遇）；游戏内未验
- 适用范围：`GroundTerrainLevel`（隧道 / 桥面读法）、`GroundColumnRead`（悬挂层）、`nav/GroundNavMap`（悬崖）、`GroundNavRules / Search / Local`（汽车净距）、`tools/ai/ground_world`；2026-11-05
- 检索词：隧道 桁架桥 横梁 半砖 墙脚 悬崖 人行道 栏杆 遮阳板 步战车 净距 路网生成 城镇生成 GWD1 ground_worlds
- 来源：[GV-20 卡](../../docs/ai/tasks/2026-11-05-gv20-road-city-driving.md)

## 事实与根因
- 隧道：建成掩膜只盖路面（半径 2.5），9 宽洞里路肩读成山顶；地图又把墙脚那格也当悬崖堵 → T-72 只剩断续一格带，无路。
- 桁架桥：满宽横梁高出桥面 12 格，桥面列（BRIDGE）不走"隧道"规则 → 每 8 格一道墙；台阶半砖上 boreOpen 只看样本路面高 → 仍读横梁。
- 城镇：立面上 20 格高的栅栏 + 锁链（阳台 / 招牌支架）把人行道读成 SOLID；悬挂层只认细块、只扫 16 格。
- 步战车 12×7 m：路桥 / 隧道 9 宽、街道 11 宽；按 T-72 余量 0.75 中心只剩一格；路线按 T-72 净距规划后自家跟线判"堵了"无限重规划。
- 生成器缺陷（不归本卡）：钢桁架桥接东引桥的弯道外侧桥面不铺（无 op），两车都过不去。

## 修复与无效尝试
- 有效：路面规则在硬宽（4.5）内、桥面也用、boreFloor 容一步台阶；悬挂层栅栏 / 墙 / 门算细，扫描 32；悬崖只堵落差上沿；汽车 carMargin 0.1（扫 0–0.5）、自己净距的精搜 + 平滑、routeNeed8 少半格、中心净距插值。
- 无效：汽车侧面四分点检查（过严，桥 / 路堑反而到不了）；平滑按汽车满净距（桥、隧道失败）；GV-12 合成城改 10 m 街（碾压场景不开火）；lostAfter 100/160 治不了 mir_urban_s3 空档。
- 坑：链台 1 ms 墙钟预算在负载下不可复现 → 世界场景只用计数预算；能碾的长椅也算 hardHits → 用 solidHits。

## 下次如何验证
`python tools/ai/ground_worlds.py` 导出；`test_ground_nav`（ClassifyCheck 20 例 + 规则标签对照 + 5 变异）、`test_ground_chain`（w_* / car_w_*）、`test_ground_tac`（wenc_*）。

## 定位入口
`WorldClassify.classify` ↔ `GroundTerrainLevel.classify`（[rule] 标签同序）、`GroundNavMap.buildDerived`、`GroundLocal.centreClear8`、`WorldScenes`。
