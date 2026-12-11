# TAOV 自然 AI 与战役 AI 互不删怪

- 状态：已改（SP-1），源码契约过；游戏内待验
- 适用范围：TAOV 0.7.21（反编译 `36b8bfea:docs/ai/reference/decompiled/taov-0.7.21`）；`campaign/CampaignBodies`、`mixin/taov/MixinAIPoolArenaKeep`、`MixinTaovAiSpawnBoost`、`ai/AiFarKeep`、`DsRtbRefresh`；2026-10-26
- 检索词：`TAOV pooled hull` `AIPool.reset` `removeShipsInBattle` `listFreeAI` `getAIShipsAroundCount` `maxAICount` `isAir` `永不过期` `313/314`
- 来源：用户 10-26 “两套独立运行 你不删我的怪我也不删你的怪”

## 事实
- **开服回收不能拦**：`AIPool.onServerStarted → executeLater(reset,20)` 每次开服把所有 AI 丢回池（日志栈含 `AIPool.reset < DeferralExecutable`）。10-19 拦过（b0ee944a）→ 已在池里的船被当在场、名额卡死，441ff95a 放开。
- **要拦的是 TAOV 的清场**：战斗结束 `TaovBattleUtils.removeShipsInBattle`、`/cai`、`AIPool.resetEnemy/resetAlive`、投降书、归还提示——都回收 `isInBattle` 的 AI（战役船设了它）。单遍循环，拒绝安全。
- **TAOV 上限算了我们**：`ShipGenerator` 全局 `listFreeAI().size()>=12`、玩家 1600 格（曼哈顿）内计数都含战役船。
- **我们改了 TAOV 的寿命**：`AiFarKeep.keepFromManager` 按名字/`type` 匹配所有 TAOV 飞机 → expire 8000、lifetime -1 → 野生永不回收，堆满 12 架后不再刷。
- **我们删了 TAOV 的船**：被回收后复用的船挂着旧程序被返航刷新删掉（10-25 日志 313/314）；`AI_INFO` 不存盘、回收时被 TAOV 清空，只剩我们的 slug。

## 修复
- `blocksPoolDiscard`：在场、健康、非自拆的战役船，调用栈命中 `TAOV_SWEEPS` 才拒绝；开服 reset 与掉质量等照旧放行转虚拟。交还 TAOV 时 `release()` 清 DsHooks 程序、远距票、slug 改回 `ai_<id>`。`matches()` 遇到别人的 team 不认。
- `MixinTaovAiSpawnBoost`：重定向 `listFreeAI`、`getAIShipsAroundCount`，减掉战役船（反射，失败原样）。
- `AiFarKeep`：只给我们自己的船（战役 / 空袭、截击、跑分 team / 竞技场 / 我们的飞行员 200 tick 内 touch 过）续命；旧战斗机与导弹艇大脑 `touch(...,false)` 只挂票。
- `DsRtbRefresh.begin`：池中船不处理（用户 10-26 定；FighterAirPilot 的池中跳过仍按 10-25 决定不加）。

## 验证
`python tools/ai/test_taov_campaign_separation.py`（`--old` 应失败）；游戏内：TAOV 自己战斗结束时战役船不消失；战役满场时野外照常刷、野生飞机离开玩家后被 TAOV 回收。

## 2026-12-12 战区策略变更
用户要求停掉战区随机 VS 野怪。CampaignRuntime 的周期随机巡逻已移除；TAOV common/bomber 自然生成同时检查玩家位置和实际生成点，后者防止边界外玩家把船刷进战区。battleGeneration、固定防御与遇袭增援保留；不回收存量船。旧“两套互不删怪”仍适用，不能据旧经验恢复战区随机刷怪。0.7.2与运行0.7.21字节码入口已核对，封存构建通过，实机待验。
