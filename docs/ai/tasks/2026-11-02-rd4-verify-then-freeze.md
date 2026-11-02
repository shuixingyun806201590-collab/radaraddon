# RD-4 路网先按真实世界虚拟跑，全程通过才动工，建好后不再变

- 状态：待审
- 来源：用户 11-02："道路重规划尽量不要出现或者完全不出现；要么读取数据虚拟跑，跑不过再换道，跑过了才最终生成，然后就不要变了"
- 执行：Claude Opus 5.5 / 高（本会话，用户直接授权）
- 准入：推送 GitHub；离线 road_checks / 桩测试 / javac
- 审查：Claude Opus 5.5 / 高（整合会话）；碰区块加载，审查按最高强度
- 基线：`fix/n1-node-relocate@2014c960`（= integrate-20261014@e60cdf05 + N-1）｜分支：`feat/rd4-plan-verify-freeze`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无；经验 `campaign-roads-rd3`（停工绕行换烂路、版本翻新复原地形）
- 不许碰：RoadSerial / CampaignRoadData 存档格式、Registry ID、`AmmoChunkLeases` 的上限与优先级

## 1 目标与玩家可见结果
一条路只有在它的每一段都用真实方块"虚拟施工"通过后才开始建；虚拟施工碰到建筑就在规划里换道（还没动一块方块，玩家看不到）。开建的路不再被绕行、翻新、节点变化拆掉或改道。

## 2 已证事实
现在的重规划来源（`CampaignRoads.tick`）：
1. 施工中段落碰到保留方块 → `obstacle` → 600 tick 后 `detour`：退役经过障碍的边（含已建的）、旧方块 `markStale` 拆回地形、重规划；
2. 规划器升级（`RoadGraph.older`）且已有施工记录 → `rebuild`：整区 fresh 规划、全部旧方块标拆；
3. 规划期间节点部件快照变化（`REPLAN_REQUIRED`）→ `rebuild`；
4. 顶点集合变化 → 增量规划，连到旧位置的边退役（旧方块不拆）。
`CampaignRoadBuilder.tick` 在任何已加载区块里就建，边建边发现障碍，所以 1、2 会把建了一半的路拆掉换烂路。规划用的是世界生成噪声高度，看不到村庄、玩家建筑、模组方块。

## 3 设计
- 纯核心 `campaign/road/RoadVerifier`（可离线测试）：每区一份；挑下一条"未开工、未验过、两端已定"的边；逐段用真实地面探针跑 `RoadSection.ops`（与施工同一套代码、同一个全网硬路面掩膜），结果：通过 / 卡住（记下保留方块位置）/ 等区块。整条边各段都通过 → 已验；任一段卡住 → 失败（该边一块未建）。
- 游戏侧 `CampaignRoadVerify`：服务端线程每 tick 至多验 1 段；该段区块用 `AmmoChunkLeases`（PREPARATION，半径 1）借来，读完即还；同时在借的不超过 4 段。两端已定：节点已布置（`placed`），门/占领点总算已定。
- 施工门：`CampaignRoadBuilder` 只建"已开工（有完成段）或已验过"的边。旧档里建了一半的边照旧建完。
- 换道：一区所有候选都验完后，失败的边整批"虚拟绕行"——只退役这些未开工的边、加障碍圈、增量重规划；不拆任何方块。每区每次开服最多 12 轮，之后失败的边留着不建（日志写明）。
- 冻结：已开工的边永不退役、永不标拆。规划器升级 / 部件快照变化改为增量规划：只把未开工的边退役重算（玩家看不到），已开工的边保持原样。施工中途碰到保留方块只停这一段（玩家刚在路上盖东西），不再触发绕行。`/campaign roads rebuild`、`undo` 仍可手动翻新/拆除。
- 存档/网络：不改（"已验"不存档，重启后未开工的边重验一次）。
- 明确不做：整条路线强制加载；城镇。

## 4 验收
- 离线 `road_checks`：新门"隐藏建筑"：规划看不到、地面探针有一栋保留方块房子压在路线上 → 虚拟施工报卡住、虚拟绕行后新路线全部通过、绕行时没有一块已建方块被拆；"冻结"：开工后的边在规划器升级 / 顶点变化 / 障碍后几何不变。变异各一（不验就建、绕行退役已开工的边）。
- 回归：road_checks 原有门、`test_campaign_road_runtime`、`test_ground_campaign`。
- 游戏内：日志 `verified edge … (n sections)` / `virtual detour …`；不再出现 `rebuild (planner upgraded)`、`detour … old road blocks marked`。

## 5 自检
- [x] 推送：`feat/rd4-plan-verify-freeze`
- [x] 离线 javac（强制语义检查 + 错误注入）：改动文件只剩 Forge 缺包
- [x] `road_checks` 生产 568 项 0 失败，变异 35/35（新增 build-unverified、retire-started）
- [x] `test_campaign_road_runtime` 21 项 + 3/3（新增"未验过的边一块不建"，调用真实 CampaignRoadBuilder）；`test_ground_campaign` 126、`test_campaign_villages`、`test_campaign_node_relocate` 过
- [x] 存档/协议/注册 ID 未改（"已验"不存档）
- 改了一条旧约定：`test_campaign_road_runtime` 原断言"部件快照变化 → 整区 fresh rebuild"，改为"→ 所有未开工的边按新快照重算，已开工的不动"（用户 11-02 要求建了不变）。请审查确认。

## 6 结果
编译检查与离线测试通过；运行待验（看 `verified an edge`、`virtual run blocked`、`virtual detour` 日志，以及不再出现 `rebuild (planner upgraded)` / `old road blocks marked`）。

## 7 风险
- 风险：验证要借区块，远处未生成的区块会被生成（低速）；节点要布置后才修通往它的路，路网出现得比以前晚。规划器升级后已建的路不再自动翻新（第 13 轮的 9 格隧道等只用于新路），要手动 rebuild。
