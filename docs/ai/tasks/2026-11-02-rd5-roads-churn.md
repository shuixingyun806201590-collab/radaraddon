# RD-5 路网实机：平行重复路 / 桥上护栏灯柱 / 空城"已建成" / 验证排队

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线通过；游戏侧对 vanilla 1.20.1 javac 过；Forge 全量编译与运行待验）
- 来源：用户 11-02 实机截图（桥面中间一排带灯石柱、旁边平行的两条路、区 1 城市"已建成 区块 0/0"、黑洞）+ latest.log / debug.log
- 执行：Claude（RD-2 执行会话）；允许替代：无
- 审查：主会话 Claude / 高
- 基线：`integrate-20261014@4e26958d`｜分支 `fix/rd5-roads-churn`
- 部署：本卡不部署、不合线；合入后由 Grok 4.6 `reobfJar --offline` 构建部署
- 相关经验：[路网](../../../工作经验/lessons/campaign-roads.md)；RD-4 [验证后冻结](2026-11-02-rd4-verify-then-freeze.md)；CITY-3 [建城](2026-11-02-city3-build.md)
- 不许碰：RoadSerial / CampaignRoadData 格式、Registry ID、主通道；已开工的路不拆

## 1 目标
重规划不再新增重复边；两条路共用一段桥面时后一条不在别人桥面上放护栏 / 灯柱 / 桁架；空规划的城市不算建成、换址；验证不再等四个区全部规划完，玩家所在区优先。

## 2 已证事实
**日志（latest.log 11-02 18:54–19:33）**：
- 区 1 只有 4 个顶点，规划结果依次是 `e=4/4 ferry=2` → `e=8/9 ferry=3` → `e=12/14 ferry=5`；区 0 `e=6/6 ferry=3` → `e=10/11 ferry=5`。每次 `virtual detour` / `detour (route round 3 buildings)` / `re-plan (fixed component snapshot changed)` 之后边都在增加。
- `Campaign city zone 1 planned for good: 0 houses, 0 blocks, 0 kept columns left out` → `Campaign city of zone 1 complete (0 blocks journaled)`；选址分 0.6。
- 18:58–19:09 四个区依次规划（每区 160–265 s），期间没有一条 `verified`；第一条 `verified` 在 19:11，即全部规划完之后。

**代码**：
- `RoadPlanner.init`：保留的旧边会复制进新结果，但只有非渡口边进入 `kept`（`if (old.state != RoadEdge.FERRY) kept.add(...)`），所以拓扑认为渡口两端没连上，又规划一遍 → 第二条渡口边，两段陆上路各建一次。离线复现：海岛场景（seaBridgeMaxSpan 120）连续 3 次重规划，边数 3 → 7，渡口 1 → 4（变异 `ferry-reroute`）。
- `RoadSection` 桥面外侧第 hw+3 列放护栏 / 灯柱 / 桁架，不看这一列是不是别的路的桥面 / 路面。离线：一条桥边旁 4 格再放一条同样的边，后者有 80 个护栏类 op 落在前者桥面上（变异 `rail-on-road`）。
- `CampaignCityBuild` 第 4 阶段：规划出 0 个方块也照样写快照、转 BUILDING；构建时"完成区块数 ≥ 计划区块数"即 0 ≥ 0，第一拍就标 BUILT。
- `CampaignRoads.tick`：`if (on && job == null && …) CampaignRoadVerify.tick(…)`，有任何区在规划时所有区都不验证。
- 黑洞：日志里没有光照相关的报错，只看截图分不清是光照没更新还是挖方挖穿了洞穴。本卡不改，等用户用 F3+A / 重进 / 走进去看的结果（第 7 段）。

## 3 设计（定死）
- `RoadPlanner.init`：保留的渡口对放进拓扑的 linked 集合（不再重新规划），但不并入陆块并查集，同时记成 `separated`（以后同两块陆地之间的边直接走渡口、环路直接丢）。同一顶点对已有可用边时，后面**未开工**的重复边丢弃并写日志 `duplicate … dropped`；已开工的保留（RD-4：开工即玩家的路）。
- `RoadGraph.pavementOfOthers(edgeId)`：其他可用边的可行驶面（路面；桥上为护栏之间的整个桥面），按边缓存，`invalidate()` 清。`RoadGroundProbe.otherRoad(x,z)` + `RoadGroundProbe.forEdge(base, g, edgeId, p)`；`CampaignRoadBuilder` 与 `RoadVerifier` 改用 `forEdge`。`RoadSection` 第 hw+3 列在 `otherRoad` 为真时不放护栏 / 灯柱 / 桁架，按桥面内侧处理（清空净空）。
- 城市：第 4 阶段若规划 0 方块 → WARN（附规划日志，如 `no main street …`）、`CampaignCityData.reject(zone)`（记下址点，状态回"无"，清快照）；`CampaignCities.avoid` 把被拒址点按 2 倍城市半径避开。已在存档里被标"已建成"的空城（完成区块 0、固定件 0、日志 0 格）每次开服检查一次，同样拒绝换址。新存档键 `rejected<zone>`（int 数组，旧档读为空）。
- 验证：`CampaignRoads.tick` 去掉 `job == null` 条件；`CampaignRoadVerify.tick` 跳过正在规划的那个区；区顺序改为"有玩家在里面的区优先，其余轮转"。虚拟绕行仍只在没有规划任务时发起（原样）。
- 变异：`MUT_FERRY_REROUTE`(36)、`MUT_RAIL_ON_ROAD`(37)。
- 城镇玻璃（用户 11-02 截图：商店玻璃门面和所有窗户只剩一根根玻璃"柱"）：城镇方块用 `UPDATE_KNOWN_SHAPE`、无邻居更新写入，玻璃板 / 铁栏杆 / 墙 / 栅栏 / 楼梯保持调色板里的裸状态不相连。`CampaignCityWork.reshape`：一个区块写完后，该区块及其已完成的相邻区块里这类方块按邻居重算形状（`Block.updateFromNeighbourShapes`）；`CampaignCityBuild` 与测试台都调用。已建好的城镇不回补（undo 后重建即可）。路网护栏本来就用 `UPDATE_CLIENTS`（有形状更新），不受影响。
- 测试台（用户 11-02 晚："一个指令在我附近生成约 1000 m 道路，随机两点，同时生成城镇"）：`CampaignRoadTest`（顶层类）+ `/campaign roads test [长度 200–4000，默认 1000] | status | undo`（OP）。起点在玩家 40–120 格内随机，沿随机方向 `长度` 处为路终点，再往外 半径+30 为城镇中心（四点都要是干地，48 次随机）。用真规划器（后台线程）规划这一条边（城镇作 CITY 顶点 + 城镇圆盘作节点障碍，同战役），**跳过虚拟验证**直接用真施工器修（每拍 400 格，沿路提前 6 段借区块），路通到城镇边上后用真城镇规划器读真实地面建城（不做虚拟施工）。自有日志 zone-90（路）/ zone-91（城）可 `undo`；不进战役路网、不是战役顶点。施工器 `zone=-1`：`CampaignRoads.obstacle` 与 `label` 对它短路；`placedByRoads` 认测试路自己的方块。
- 明确不做：已建好的平行重复路不自动拆（用户可 `/campaign roads undo <区>` 后重规划）；不改"整条边验证完才开工"（RD-4 冻结语义）；黑洞待证。

## 4 验收（不许删改）
1. `python tools/ai/road_checks.py` → `PASS`、production 0 失败、全部变异 caught（含 `ferry-reroute`、`rail-on-road`）。
2. `rd5` 三项：海岛渡口连续 3 次重规划边数、渡口数不变；带重复边的旧图重规划后每对顶点 1 条；共用桥面上护栏类 op 落在他路桥面上 = 0，且自己外侧仍有护栏。
3. `python tools/ai/city_checks.py` 全过。
4. 游戏内（交整合测试名单 D1）：
   a. 重规划日志里边数不再一路涨（同一区 `e=` 的分母稳定）；之前的重复未开工边出现 `duplicate … dropped`。
   b. 新修的桥上不再有一排带灯石柱横在桥面中间。
   c. 区 1 日志 `Campaign city zone 1 at 6912,-9216 was marked built with no block written …; site rejected`，随后 `zone 1 city sited at …`（换了位置）；以后若再出空规划，WARN 里能看到原因。
   d. 规划第 2–4 区期间，第 1 区已经出现 `verified an edge`；玩家所在区先验证。
   e. 测试台：站在陆地上 `/campaign roads test` → 聊天栏依次出现"测试路规划完 …"、"测试路修完 …"、"城镇规划完 N 栋房 …"、"城镇建成 …"（或"城镇规划为空：原因"）；`/campaign roads test status` 看进度；`/campaign roads test undo` 恢复原地形。

## 5 自检
- [x] 已推送 `origin/fix/rd5-roads-churn`（提交见 git log）
- [x] 编译：纯核心 + 测试 javac；游戏侧 6 个改动类对 vanilla 1.20.1 + 库 javac：除 Forge 包缺失外 0 错误，4 处注入错误（`containsX`、`rejectX`、`forEdgeX`、`rejectedX`）全报出。**未做 Forge 全量编译**。
- [x] 测试：见第 6 段
- [x] 回归测试在旧行为上失败：2 个新变异
- [x] 协议 / 注册 ID 未改；新增可选存档键 `rejected<zone>`（radaraddon_campaign_cities）
- [x] 不违反不变量：已开工路不拆；只读已加载区块

## 6 结果（执行者填）
（见提交说明与下方补记）

## 7 风险与未知
- 已经建好的重复路（开工过的）仍在地上，本卡只保证不再新增。
- 黑洞未定性：若 F3+A 后消失 = 客户端渲染；重进后消失 = 服务端光照队列滞后（日志一直 `Can't keep up`）；仍黑且是真洞 = 挖方 / 净空挖穿洞穴顶，要另开卡（挖之前探下方空腔并填）。
- 被拒址点只按 2 倍半径避开；如果整区都规划不出主街，会一直拒到没有候选（日志 `has no usable city site`）。

## 8 审查结论（审查者填）
