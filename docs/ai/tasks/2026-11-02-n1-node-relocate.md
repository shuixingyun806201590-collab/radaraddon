# N-1 战役节点不再在两个放不下的址之间来回搬

- 状态：待审
- 来源：紧急 bug（用户 10-31 latest.log 29f301e1：节点 2 在 (-9447,7160) 与 (-9462,7040) 之间每 14 秒搬一次，`no_site`，持续到 18:00 后；7246a481 另有 5 次）；整合会话提出 `CampaignBases.clearable` 同样把模组天然方块当障碍；用户 10-31 定"节点包括 GPT 做的节点调整都需要做"。
- 执行：Claude Opus 5.5 / 高（本会话，用户直接授权）
- 准入：推送 GitHub；离线 javac + 测试
- 审查：Claude Opus 5.5 / 高，另一会话（整合会话）；专责验收：无
- 基线：`integrate-20261014@e60cdf05` ｜ 分支：`fix/n1-node-relocate`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无（经验 `campaign-roads-rd3` 第 9 条：模组天然方块）
- 不许碰：节点建筑（CNV-1）的规划与施工、`CampaignVillages.naturalGround`、Registry ID / NBT / SavedData

## 1 目标与玩家可见结果
节点落位失败换址后不再跳回刚失败的旧址；日志写出旧址为什么放不下。模组的天然石头、矿、沉积、植物、树部件不再挡住节点地基。进游戏：`Campaign node N relocated (no_site: <原因>) from A to B` 不再出现 A→B→A 循环。

## 2 已证事实
- `CampaignRuntime.relocate`：从当前位置按 120 格一圈、12 个角度找第一个 `usable` 的点；`usable` 只查区域、核毁、保护区、陆地、干燥、离其他节点 ≥600，不查真正的落位条件。从 A 找到 B 后，从 B 出发第 2 个角度（a=2π/6+0.4）正好落回 A 旁 1 格，A 又放不下 → 三轮（SEAT_GIVE_UP×SEAT_RETRY≈14 s）后再搬回 B。日志坐标每次漂 1 格与 `Math.floor` 吻合。
- 换址日志只写 `why`（no_site），`n.diagnostic` 里的"无处落位：水×… 障碍×…(site_obstructed@… 方块ID)"被覆盖，日志里看不到原因。
- `CampaignBases.clearable`：标签之外的非 `minecraft` 命名空间方块一律当玩家建筑；路网第 12 轮已改为按世界生成标签 / 植物基类认天然方块（`CampaignRoadGround`）。

## 3 设计（已做）
- 新顶层类 `CampaignNatural`：`ground`（世界生成标签）、`groundOrDeposit`（+无标签沉积，如复古乐事盐块）、`plant`（植物基类）、`treeName`（树部件名）。`CampaignRoadGround` 改为调用它（行为不变）。
- `CampaignBases.clearable`：带方块实体、基岩、屏障、建筑标签（木板/楼梯/台阶/墙/栅栏/门/玻璃）照旧不可清；其后、命名空间规则之前加 `CampaignNatural` 判断。
- `CampaignNode.failedSites`（不存档，最近 16 个）；`relocate` 先记下当前址，`usable` 拒绝离任一失败址 <90 格的点；区内随机兜底最多换 4 个种子，仍落在失败址附近就算换址失败（1 分钟后再试）。日志改为 `relocated (why: 旧址诊断) from … to …`。
- 不做：落位前预判（候选址区块多半未加载）；`site_road` 等其他原因（等新日志）。

## 4 验收
- `tools/ai/test_campaign_node_relocate.py`：9 门（接线 + 按 10-31 两个真实坐标重放环形搜索：新逻辑不回失败址）；变异 5/5（去掉记忆、兜底不查、不记旧址、不记原因、模组地面仍挡地基）。旧代码上重放门失败（变异"no memory in usable"即旧行为）。
- 回归：`test_campaign_road_runtime` 20 + 3/3、`test_campaign_villages`、`test_ground_campaign` 126 门、`test_campaign_battery_layout`、`test_campaign_vehicles` 77、`test_campaign_ensure_backoff` 全过。
- 游戏内：节点换址日志带原因；同一节点不在两址间循环；模组石头地面上能落位。

## 5 自检
- [x] 离线 javac（`-XDshould-stop.ifError=FLOW` 强制做语义检查）：改动行只剩 Forge `Tags` 缺包（离线无 Forge，原代码同样）；错误注入能报出
- [x] 协议 / 存档键 / 注册 ID：未改（`failedSites` 不存档）
- [x] 无吞异常

## 6 结果
编译检查通过（见上）；离线测试通过；运行待验。推送提交号见交接。

## 7 风险与未知
- 真正的落位失败原因仍未知（日志没写），下一次实机日志会带上；若是 `site_road`（规划中的路占了地基），需要另修。
- 失败址记忆不存档：重启后可能再试一次旧址，但不会无限循环。
