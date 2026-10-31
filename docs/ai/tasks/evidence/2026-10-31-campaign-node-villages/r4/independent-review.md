# R4 最终独立只读复核

**结论：本轮发现的 P2 已独立复现修复并关闭，当前复核范围内没有遗留提交阻断。** 这是生产代码及离线替身验证结论，不能代替真实 Forge 整包构建或游戏验收；最终类路径对照、资源总检、发布由 root 汇总。

- 基线：`feat/campaign-node-villages@863a5c08`；审查最终冻结工作区。
- 审查范围：任务卡第11段；clusters实际布局/资源接口；Villages/Layout/Site/Data；旧版兼容；内部通道和未来footprint；独立基础与三维可达；owned/Scars/共享64预算。
- 全程未修改仓库、未提交。独立反例与证据仅写 `/tmp`。
- 最终生产/测试/12份资源摘要：`/tmp/campaign-r4-review-final-hashes.json`。`CampaignVillages.java` SHA256=`7fbe40148e42ed1452d68df31dca9ba8cdfb06dc7d20f4c8c98b4ecfbaad250e`。

## P2 发现与关闭证据

原问题：锁址只预检楼的footprint，未验证所有楼共用的出口。DEPOT、world seed=12、节点(0,65,0)、已加载平地与已建道路，在首候选gate `(-27,65,63)` 预先放箱子后，真实tick 3000次产生 `writes=0, slot=6/6, compacted=true, chosen=(0,86,q0)`。同世界从下一候选开始可写2913格，说明合法替代址存在。一个锁址前的公共通道障碍会使整组永久为空。

发现期脚本/证据：
- `/tmp/campaign-r4-review-counterexample.py`
- `/tmp/campaign-r4-review-counterexample.log`

修复入口 `CampaignVillages.java:53`：逐栋浅基础预检后用临时候选transform调用 `clusterAccess`（:83）；该函数复用实际施工的 `clusterRoute`（:97）和 `path`，检查全部门口→公共巷道→侧面通道→gate，并检查可用已建道路的外接段。全部通过才将主址/q写入实际site（:78）。障碍消耗共同候选attempt；缺区块保留attempt并等待。锁址后的实际施工仍局部跳过，主址/q不漂移；未改v1/v2入口。

独立修复复验：

1. **原故障脚本直接重跑**：得到 `writes=2913, slot=6/6, compacted=true, chosen=(86,0,q3)`；原脚本以“故障应出现”为断言，因此按预期报 `counterexample not reproduced`、exit1。该exit1仅证明原故障断言失效，未冒称测试通过。日志 `/tmp/campaign-r4-review-counterexample-after-fix.log`。
2. **改为正确预期的独立回归**：明确断言完整换址、全部资源逐格落位、所有门口经实际路径到道路、箱子保留；同一世界手动从候选1开始作对照。再执行新增gate/lane/connector/external四类障碍、公共gate唯一缺块等待、锁后障碍不迁移的真实生产回归。**78875检查，exit0**。脚本 `/tmp/campaign-r4-review-fixed-regression.py`，日志 `/tmp/campaign-r4-review-fixed-regression.log`。
3. 实现者终版全集：`/workspace/campaign-clusters-validation/runtime-final.log` 为 **280373检查＋6/6变异**，新 `prelock` 变异去掉 `clusterAccess` 后被杀；最高单次替身状态读取25206。已读新增断言，覆盖上述精确失败分支；不是仅grep实现。

## 已核对的关键边界

- **新旧版本隔离**：新site默认revision3；NBT缺字段仍读1、明确2继续2。旧Layout文件与旧root/legacy资源未被改写。v1/v2走原plan/path，旧3/5格支路语义保留，同址改角色复用旧记录，旧半成品不升级。
- **保存稳定性**：v3持久化全64位layoutSeed、type、combinationKey、显式clusterChosen及共同主址/q；首journal之前锁定。读回后道路变化不会重选，组合key不符会阻止继续用新grammar生成剩余模块。
- **组合差异与近邻关系**：实际纯Java测试2595计划，5类均覆盖5–8栋及2/3组，203–262种ID组合与517种去平移/整体旋转后的轮廓；没有用统一整院旋转冒充差异。组内相邻、组间共用通道，12模块尺寸/入口与JSON一致。
- **未来楼位与通路**：内部及外接支路的每个宽度格都检查整个plan的未来footprint；经过反旋转的局部坐标与真实尺寸匹配。新预检和实际日志复用相同route；不再因首栋路径占后续楼地块而误跳过。
- **浅基础/三维连接**：逐栋地形高差≤3；路径断面取最高自然地面，纵向相邻≤1、每列填高≤3且不削地。真实状态BFS检查门→gate及两格头部净空，含两个独立高度的缓坡样本、斜向坡与陡坡拒绝。
- **永久损毁与预算**：所有新写入仍经唯一journal/place；CAS失败前移cursor，成功写入进入owned，包括清理AIR墓碑。Scars记录/恢复两门未变；迟到路只补连接，不能重刷房屋。工事claim本tick后立即return，房屋/路/工事共享64写门未拆开。
- **已加载范围与道路保护**：楼地块和支路缺块等待，不加票；楼地块沿现有道路路肩/削坡/清树扩张范围检查；已有道路最终写入及undo的历史owned保护未变。

预审曾提出独立“跨外部施工活动reservation”的设计建议。最终实现用完整计划footprint约束自己的支路，并沿用实时道路/单位保护与历史owned；锁址后外部新增障碍允许局部跳过。本轮没有确认超出既有允许跳过边界的互毁反例，因此未把该建议升级成无证据阻断。

## 独立测试与限制

- P2修复前已独立跑：R4 **222674＋5变异**；v1/v2 **358319＋12变异**，均exit0。日志 `/tmp/campaign-r4-review-runtime.log`、`/tmp/campaign-r4-review-compatibility.log`。
- P2修复后按root要求只跑新增独立回归 **78875检查**，未重复未改入口的兼容全集。源码复核确认这次差异限定新chooseCluster/clusterAccess/clusterRoute与对应测试。
- 已核对实现者fort **28299＋8变异**、Scars两变异证据；纯布局2595计划、67596旋转门路、13330452三宽格及7/7变异输出。
- 替身读取次数和执行时间不是实机TPS保证。真实注册表/光照/门碰撞、游戏内地形施工先后及spark耗时仍需游戏验收；未宣称已封装jar、已部署或游戏通过。
