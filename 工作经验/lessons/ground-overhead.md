# 城镇里地面车全部"no path"、隔街看不见：悬空锁链被当成地面（GV-16c）

- 状态：根因由日志 + 城镇生成源码证实；修复离线已验 / 编译通过，运行待验｜2026-11-03
- 检索词：no path 导航 5 不动 看不见 城镇 city 电车 tram 接触网 锁链 chain 高度图 heightmap MOTION_BLOCKING 悬空 过街 overhang 隧道 tunnel RoadDeck deckY
- 来源：[GV-16 卡第 6 段](../../docs/ai/tasks/2026-11-03-gv16-ifv-taov-hp.md)

## 事实
- 城镇电车（integrate `CityPlanner.tramAlong`）：轨道上方 7 格顺街一条锁链，每 12 格离地 8 格横跨整条街一条锁链。锁链挡运动 → 在 `MOTION_BLOCKING(_NO_LEAVES)` 高度图里；寻路地形和视线都拿高度图顶当地面 → 街道成了 7–8 m 高的墙。
- 症状：测试车刚造好就是导航模式 5（FAILED）、事件 `no path`，2 m 内不动；隔 38 m"开火闸 看不见"。日志里没有 `[GV-16] routed …` 行，因为失败不算"在跟路线"。
- 修法：`nav/GroundColumnFloor`（纯规则，有单元检查）+ `GroundColumnRead`（游戏侧读列）：顶上 ≤2 层细东西（锁链 / 铁栏杆 / 灯笼 / 半砖）、下面 ≥3 格无碰撞净空、再往下有地面 → 取下面的地面。地形、视线、战役刷车点共用。

- 车自己站的高度也不能直接用视线高度图：视线高度图含树叶，车停在树下、桥下、隧道里会以为自己站在树冠 / 桥面 / 山顶上，眼睛和炮口都偏高。现在用 `GroundLos.ownGround`：读到的地面高于车身中心就用车身高度 − 1。
- 其他环境（11-03 对照 integrate 城镇 / 道路生成器）：道路装饰都在 9 格车道之外；城镇雨棚在人行道上、吊车缆绳在港区；城外堡垒废墟进不去：城门只有 3 格宽（车 5 / 7 格），缺口前后是 2 格的坎、底宽 3–5 格，要改生成器（integrate `CityFort`），用户暂不做；**道路隧道**（RD-3，山下 9 格宽洞）：地形图每列一层，高度图顶是山。现在道路生成器标路格时按区块记每个中心线采样的路面高度（`RoadDeck`，`CampaignRoadQuery.deckY`），地形读取对已修好的路格：顶比路面高出一个车身、且路面上方确实是空洞时，用路面（`GroundColumnFloor.roadSurface`）；桥面格不动。别对路格盲目往下找第一个空洞：路下面的天然洞穴会被当成路。

## 无效 / 别做
- 别改成"穿过任何悬空物找下面的地面"：整块桥面下面是水，桥就没了；房顶下面会变成"地面"，视线会穿房子。
- 别只看"no path"：现在事件会写 `no room at start (widest …)` 或 `nothing nearer the goal reachable`，先分清哪种。

## 下次如何验证
`python tools/ai/test_ground_nav.py` 的 `column floor` 行；实机在城镇主街刷 T-72，日志不再有 `no room at start`，`开火闸` 不再是"看不见"。
