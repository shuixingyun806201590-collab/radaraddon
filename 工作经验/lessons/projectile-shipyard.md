# CBC / TAOV 炮弹消失：不要误修船坞坐标

- 状态：历史回滚经验，本轮未复测。
- 检索词：CBC TAOV 鱼雷 炮弹消失 pin discard shipyard。
- 来源：[世界tick与飞行弹 §3](../世界tick与飞行弹.md)，2026-09-02 20:06 改动、21:04 回滚记录。

## 结论
CBC/TAOV 自有弹在船坞坐标出现可能属于 VS 正常拖拽/变换。旧 `MixinProjectileShipyardPin`、`WorldEntityHandler`、`rescueOrDiscard` 曾导致开火后弹直接消失。
只允许 radaraddon 自研且明确支持的 chunkload 武器使用自身 `handlePinnedSetPos` 路径，不能扩到所有 Projectile。

## 下次处理
先分清弹的所属模组和真实世界/船坞坐标，再对照服务器 tick、实体 tick、物理线程剖面。卡顿不能靠删正常飞行弹掩盖。
回归至少包含 CBC 炮弹、TAOV/CBCMS 鱼雷、自研导弹的出膛、远飞、命中、维度卸载；验证弹不消失且强加载会释放。
