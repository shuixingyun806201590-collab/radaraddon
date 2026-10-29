# 地面 AI 坦克战役接入（GV-5）：实体/虚拟、读档挂接、旧 T-72 迁移、8 车预算

- 状态：替身世界 + 8 车真车台已验证；游戏内未验
- 适用范围：`campaign/CampaignGroundTanks`、`ai/ground/camp/*`、`GroundTacSight`、`GroundNavPilot`（GV-2）；2026-10-29
- 检索词：CampaignGroundTanks GroundCampPlan GroundCampLedger 实体化 虚拟化 读档挂接 gvTel gvBuild ground_ai 旧T72迁移 残骸 射线配额 互撞 本车射线
- 来源：[GV-5 卡](../../docs/ai/tasks/2026-10-29-gv5-campaign.md)、`tools/ai/test_ground_campaign.py`

## 事实与根因
- 8 车台互撞（固定顺序 29 拍；游戏内 1 ms 墙钟上限下 22–256 拍、11 m/s 穿过停着的友车）根因 = GV-2 局部决策被共享预算饿死：`decide && localLeft && timeLeft`，局部预算 8 车均值 2218/3000、峰值 4624，1 ms 墙钟常在轮到它之前花完 → 拿上一份计划盲开。修：`GroundNavPilot.localStarveTicks=4`，被推迟 ≥ 4 拍的决策无视预算照做（预算只该限寻路 / 建图，不能限避撞）；再加排与车按 gameTime 轮转起点。
- 先以为是"贴着友车"规则只看中心距（`GroundLocal` 改了一版）：对照（保留它、去掉防饿死）仍 29 拍 → 已撤，GV-2 局部规划未改。
- 射线配额：6 条首发均值晚 3 s，8 条与不限完全相同（105 发、首发同时）→ `raysPerTick=8`。
- `ground_ai=0` 时直接 return 会跳过"已放弃的建造"清理：GV-3 建造在途时切开关，建完的船体成孤儿。放弃的建造单列，开关关着也每拍清。
- 建造未放船体就被放弃（只有 step0 之后才有船号）：不能当场删，等 GV-3 结束再删；停服前把船号记到 `gvBuild`，读档删。
- 击杀残骸：`CampaignBases.tick` 对死单位每秒调 destroy，只靠"列上已有方块"会叠第二块 / 被挖后重生 → 单位 diagnostic 记 `gv_wreck` 一次性。
- 本车射线：VS 的 clip 含船体；眼点（地面 +3 m）在车体包围盒内，射线先跳过本车盒（`passT`），命中目标载具自己的船（终点在其盒内）算通。

## 修复与无效尝试
- 有效：排整体实体/虚拟（滞回 800/1100 m、30 s、交战 / 被打 30 s 内不回、上限 8 车可让位）；纯规则账本 `GroundCampLedger` 游戏与替身同一份。
- 无效：`GroundLocal` 贴着时禁新重叠（不是根因，已撤）；两车跟车 / 小预算饿死小场景复现不出（只有 8 车固定顺序能稳定复现）；墙钟上限跑做确定性门（结果随机，只当压测参考）。

## 下次如何验证
`python tools/ai/test_ground_campaign.py --verbose`（单元、生命周期、8 车 4 种配额、静态、变异）；游戏内 `/radar_ai ground campaign|platoon|status`、spark。

## 定位入口
`CampaignGroundTanks.plan/stepBuilds/tickPlatoon/died/revertAll`、`GroundCampPlan.decide`、`GroundCampLedger`、`GroundTacSight.rayClear`、`GroundNavPilot.tick`（localStarveTicks）。
