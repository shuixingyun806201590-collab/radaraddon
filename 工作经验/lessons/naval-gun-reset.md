# 巨炮重置：没坑/看不见弹/碰撞细/火控偏 的根因

- 状态：替身与源码证据过；编译待验（本容器无 libs）、游戏待验
- 适用范围：`cannon/naval/`、`munitions/big_cannon/Naval*`、舰炮火控；CBC 5.8.2 反编译（整合包 5.8.3edited 差异待验）；2026-10-26
- 检索词：巨炮 没坑 穿甲不炸 双提交 去重 弹速 48 看不见 火控 阻力 quadratic 多方块 占位 contraption 细杆 后坐 船重
- 来源：[执行卡](../../docs/ai/tasks/2026-10-26-naval-gun-reset.md)、[规划卡](../../docs/ai/tasks/2026-10-26-naval-gun-reset-plan.md)、E1/E2 审计卡；`tools/ai/test_naval_gun_reset.py`

## 事实与根因
- "双入口"不是坑小的原因：`highExplosive` 与 `withEntityDamage` 用同一事件 id（源 UUID:main-blast），服务第二次按重复丢弃。改单入口不缩坑，不要为此调大 power。
- AP"穿了没坑"：穿透后靠 CBC 6 tick 倒计时，48 格/tick 时弹已飞出船 200+ 格才炸。改为穿第一层时记世界爆点（+6 格），越过即在爆点起爆。
- CBC 非二次阻力 = drag×|v|（与速度成正比）；本模组 `FireControlSolver` 的 quadratic=false 是恒定减速、true 才是 drag×|v|——错一档。巨炮已映射修正，其他 CBC 火控调用方仍偏（后续卡）。
- 正比阻力下 v→v/2、g→g/4、drag→drag/2 是严格相似变换：射程不变、飞行时间翻倍。
- CBC 组装只收炮轴一条线；但塞进 `getBlocks()` 的方块会被 Create 整体移走、随转、给碰撞、拆时放回 → 真多方块可在 `assemble` 返回后注入占位。

## 修复与无效尝试
- 不要在 CBC mixin 里硬引本模组；三个巨炮 mixin + 后坐动画 mixin 都只反射 `NavalCbcBridge`，失败 5 s 重试。
- 主通道已 251/256：新表现包放 `ext` 通道（协议 6）。
- 装弹类不铺 1×2 占位（会挡装填器沿炮轴推进），只收碰撞。
- 11-01 装填机推药包，最后一包总留在门口（1 包时进不去）：CBC 螺闩 `canLoadBlock` 恒 false，推弹头进不了螺闩格。现在巨炮螺闩开闩时放行装填器，弹药判定仍走 CBC（`test_naval_breech_load.py`；编译和实机都还没验）。

## 下次如何验证
1. `python tools/ai/test_naval_gun_reset.py` 过、`--old` 每段都失败。
2. 实机：HE 打船看日志 `[weapon-destruction] naval-HE … crater=`；AP 打装甲船看 `naval-AP_CABIN` 爆点在船内。
3. 炮座组装/90° 回转后拆装，占位跟转、站得上；老存档炮提示细杆一次。
4. 火控 15/30/45° 落点与弹着一致；远处听到延迟炮声、只一层。

## 定位入口
`NavalCbcBridge`、`NavalWarhead`、`NavalApImpact`/`NavalApEnergy`、`NavalMuzzle`、`MunitionLoadout.solverQuadratic`、`NavalGunFx`/`NavalGunFxClient`、`NavalHullOps`、`MixinPitchOrientedRecoilAnim`。
