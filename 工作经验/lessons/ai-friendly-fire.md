# AI 飞机打自己人（同队 noxes 互射）

- 状态：已改（FF-1），替身过；游戏待验
- 适用范围：`deadlystrike/DsNoxesSpar`、`DsGunWindow`、`ai/FighterAirPilot` 图路径；TAOV 0.7.21；2026-10-28
- 检索词：打自己人、同队互射、海盗、noxes-FOX2、noxes-FOX3、`DsNoxesSpar.rivals`、`pickNearestGun`、`sharedEnemy`
- 来源：用户 10-28 截图（"诺克斯FOX-2战斗机 / 海盗" 打 "诺克斯FOX-3战斗机 / 海盗"）；[FF-1](../../docs/ai/tasks/2026-10-28-ff1-ai-friendly-fire.md)

## 事实与根因
- 各条飞行员闸门都写成 `rivals || !(IFF 友军 || 同队)`（`pickNearestGun`、`composedHostile`、`surfaceLegal`、`AcmSense.hostile`、`AiNoseGun` 射线、`DsGunWindow.ally`）。
- 旧 `DsNoxesSpar.rivals` 除 feud 外还按蓝图名判敌：FOX2 对任何非 FOX2、BVR(FOX3) 对任何非 BVR、noxes 对 noxes2、同型带 "-2" 对不带。6 个 noxes 型号同队 30 个异型组合全是"对手"（替身复现）。这是早期 `/cai spawn` 对打试验的规则，后来 TK-006 定了"同队互打只经 AiFeud"，但这条名字规则没删。
- `pickNearestGun` 把 rival 排在所有接触之前；图路径（noxes 默认）选中后机炮直接打、虚空导弹 `launchLegacy` 也不再过 `stillLegalBvr` → 同队 FOX-2 实打 FOX-3。
- 次要：`DsGunWindow.sharedEnemy` 收友机目标不核对它是不是自己的友军；有 feud 时旁边同队机会跟着打 feud 对象。
- 已排除：伤害事件只进击杀播报/记功，不进选敌（无"打伤我就是敌人"）；战役单位走 `CampaignBodies.permits` 只打玩家载具；TAC/直升机/对地经 `stillLegalBvr`，已拒同队与同 faction。

## 修复与无效尝试
- `rivals(ServerLevel,a,b)` 只认 `AiFeud.active`；删名字对规则。蓝图识别（`fox2/bvr/two/named`、接触分类、挂载）不变。
- `sharedEnemy` 跳过 `tgt == me || ally(me,tgt)`。
- 想让两架同队机对打：`/radar_ai feud near <蓝图A> <蓝图B> [半径] [秒]`。
- 未改：TAOV 自身选敌、`isLegalBvr`、协议/NBT/SavedData。

## 下次如何验证
- `python tools/ai/test_ai_friendly_fire.py`（`--base 45268d2a` 应 FAIL）；回归 `test_ai_feud`、`test_campaign_ace`、`test_ai_legacy_restore`。
- 游戏：同队 noxes-FOX2 + noxes-FOX3 + noxes 编队飞 5 分钟互不射击；对另一队/玩家照常打；feud 期间只那一对互打。

## 定位入口
`deadlystrike/DsNoxesSpar.java`、`deadlystrike/DsGunWindow.java`、`ai/FighterAirPilot.java`（`pickNearestGun`）、`compat/taov/TaovAllyIff.java`、`ai/AiFeud.java`。
