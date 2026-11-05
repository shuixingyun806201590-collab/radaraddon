# 战役防空导弹打玩家飞机没伤害：拆块队列，不是引信

- 状态：根因已证（替身复现，含部署包反例）；游戏待验
- 适用：CampaignCombat → NavalWarhead → WeaponDestructionService；部署包 0.1.4 @705981b7；2026-10-28；卡 CA-1
- 检索词：`地面防空 没伤害` `道尔 PAC 打不掉血` `玩家载具 掉块` `AiCombatMass` `ticks=` `705981b7`

## 事实与根因
1. 玩家载具只有一条伤害通道：`WeaponDestructionService` 排队拆块。
   - TAOV AI 另有 `AiCombatMass` 当场扣血条，所以“打 AI 正常、AI 打我没伤害”。
   - 查这类问题，先看目标走的是哪条通道。
2. 用户的包没有 BLAST-3：用 `git merge-base --is-ancestor <提交> <部署提交>` 对 deploy-log 核对。
   - 旧调度下新爆炸要排几分钟（10-27 日志：2668–9351 tick）。
   - 积压超过 320 个时，等区块的任务永远做不完。
   - 飞机飞走后爆点区块会卸载，这发导弹的拆块就永远不结算。
3. 替身 `test_campaign_aa_damage.py`：
   - 整合线：16/11 tick 掉块；
   - 部署包：272 tick / 永远。

## 无效试法（别再试）
- 怀疑 MF-1 引信漏掉高速飞机，改成“船体相对路径 + 全程取样”：
  - `probe_campaign_aa_fuze.py` 跑了 3062 次 4 格内通过，原码漏炸 0 次。改动已撤。
- 怀疑威力 5（飞机低于 y81 被 `DsContactKind` 判成 SHIP）：替身里威力 5 也能拆 22/89 块，不是“完全没伤害”的原因。
- 敌我、owner、`isOwnShipBlast`、弹壳不在世界里：都不拦这发爆炸。

## 下次如何验证
1. 用整合线出包，在控制区被道尔或 PAC 打中，几秒内掉块。
2. 日志 `[weapon-destruction] blast … ships=[玩家船] shipBroken>0`，`ticks=` 应为几十到几百，不该上万。
3. 如果仍不掉块，带日志查 `breaks no blocks` 的原因：战区保护、no-grief、CBC damageRestriction。

## 定位入口
`campaign/CampaignCombat.step`（船体分支）、`fleet/NavalWarhead.explode`、`destruction/WeaponDestructionService`、
[CA-1 卡](../../docs/ai/tasks/2026-10-28-ca1-campaign-aa-damage.md)、[爆炸晚到](destruction-queue-latency.md)

## CV-1 近防炮打 VS 船无伤（11-03，`fix/ciws-vs-damage`，离线过、实机待验）
- 同一规律：非 TAOV 船（玩家飞机挨 AI 近防炮）只有拆块通道。命中点是目标 AABB 离炮口最近点，稀疏机体在那里是空气；旧法向质心走 8×0.55 格找方块，离线 4 种机体 333/480 次找不到 → 命中静默无效。
- 改：炮口→质心 / 瞄点 / 质心±1.5 y 射线取真实体素，旧走法兜底；无效命中打 `[terminal] ciws hit applied nothing reason=`。
- `isAircraftType` 不认 `helicopter`：玩家近防炮默认不打 AI 直升机，打了也按水面 0.2%（飞机 1.2%）。
- 验证：`python tools/ai/test_ciws_vs_damage.py`。
