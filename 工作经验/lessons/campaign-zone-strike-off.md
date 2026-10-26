# 战役战区炸了没反应：独立打击战区开关把战役战区一起关了

- 状态：已修（HB-2），替身/源码契约过；游戏内待验
- 适用范围：`strike/StrikeZoneOps`、战役支线“摧毁轰炸战区”与打击节点；2026-10-25
- 检索词：`支线战区` `摧毁轰炸战区` `炸了没反应` `nearestZone` `data.enabled` `campaign()` `StrikeZoneSavedData EN`
- 来源：用户 10-25 截图（战区 1 0.1 km，炸了不掉）

## 事实与根因
- 战区 HP 50，单发 ≥4（`MIN_HE`）在半径内即扣；入口：Forge 爆炸（`ServerEvents`）、CBC 爆炸、破坏服务 `secondary`、`noteWeapon`。
- 全部经 `nearestZone()`；它第一行 `if (!data.enabled || …) return null`。`enabled` 存档键 `EN` 缺省为关 → 没人开过 `/strikezone` 的世界里，战役战区永远找不到，`applyExplosion` 后面的 `(!data.enabled && !zone.campaign())` 例外形同虚设。
- 开发测试时多半开着独立战区，所以测不出。

## 修复
- `nearestZone` 关着时只跳过非战役战区（`protectsBlocks` 随之也保护战役战区方块，与开着时一致）。
- 支线卡显示每个战区剩余 %（快照可选键 `hp`），命中有反馈。

## 验证
`python tools/ai/test_heavy_bombs_hud.py`（`--old` 应失败）；游戏内默认存档进支线，圈内投弹看 % 下降至打勾。
