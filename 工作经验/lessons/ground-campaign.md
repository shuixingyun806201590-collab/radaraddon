# 地面 AI 坦克战役接入（GV-5）：实体/虚拟、读档挂接、旧 T-72 迁移、8 车预算

- 状态：替身世界 + 8 车真车台已验证；游戏内未验
- 适用范围：`campaign/CampaignGroundTanks`、`ai/ground/camp/*`、`GroundTacSight`、`GroundLocal`（GV-2）；2026-10-29
- 检索词：CampaignGroundTanks GroundCampPlan GroundCampLedger 实体化 虚拟化 读档挂接 gvTel gvBuild ground_ai 旧T72迁移 残骸 射线配额 互撞 本车射线
- 来源：[GV-5 卡](../../docs/ai/tasks/2026-10-29-gv5-campaign.md)、`tools/ai/test_ground_campaign.py`

## 事实与根因
- 8 车台两排同时换位：跟车 8 m（车长 8 m）时 GV-2 `GroundLocal` 把友车算"贴着"（margin 1 m），脱困规则只看中心距不缩，转弯 / 慢爬能把车头推进停着的友车盒（77 拍重叠）。修：贴着时仍禁止"新产生"盒重叠（已重叠的照旧可退开）。
- 共享局部预算（3000/tick）在 8 车下均值 2218、峰值 4624：固定顺序 tick 时后面的车更常拿不到决策 → 排与车都按 gameTime 轮转起点。
- 射线配额：6 条首发均值晚 3 s，8 条与不限完全相同（105 发、首发同时）→ `raysPerTick=8`。
- `ground_ai=0` 时直接 return 会跳过"已放弃的建造"清理：GV-3 建造在途时切开关，建完的船体成孤儿。放弃的建造单列，开关关着也每拍清。
- 建造未放船体就被放弃（只有 step0 之后才有船号）：不能当场删，等 GV-3 结束再删；停服前把船号记到 `gvBuild`，读档删。
- 击杀残骸：`CampaignBases.tick` 对死单位每秒调 destroy，只靠"列上已有方块"会叠第二块 / 被挖后重生 → 单位 diagnostic 记 `gv_wreck` 一次性。
- 本车射线：VS 的 clip 含船体；眼点（地面 +3 m）在车体包围盒内，射线先跳过本车盒（`passT`），命中目标载具自己的船（终点在其盒内）算通。

## 修复与无效尝试
- 有效：排整体实体/虚拟（滞回 800/1100 m、30 s、交战 / 被打 30 s 内不回、上限 8 车可让位）；纯规则账本 `GroundCampLedger` 游戏与替身同一份。
- 无效：只给 8 车台加墙钟上限做确定性门（结果随机）；把 hullsWhileOff 按"切开关当拍"计（director 1 s 内才回收，属测量错误）。

## 下次如何验证
`python tools/ai/test_ground_campaign.py --verbose`（单元、生命周期、8 车 4 种配额、静态、变异）；游戏内 `/radar_ai ground campaign|platoon|status`、spark。

## 定位入口
`CampaignGroundTanks.plan/stepBuilds/tickPlatoon/died/revertAll`、`GroundCampPlan.decide`、`GroundCampLedger`、`GroundTacSight.rayClear`、`GroundLocal.contactHit`。
