# salvo kind5 刷出但不引爆

- 状态：已验证
- 适用范围：`/radar_munition salvo 5`；2026-10-14 实机
- 检索词：ordinance_missile kind5 引爆 CORE ord_fuel eligible
- 来源：修前引爆停在 60；修后 elig=15 引爆=15

## 事实与根因
裸 `create()` 默认 MOTOR+CORE+无油。CORE 不是 G4 首批普通段，无油也不准入，实体无重力飞走，运行时计数不加。

## 修复与无效尝试
压测入口盖成 MOTOR+CHARGE+NOSE 并打 `ord_fuel_l=1000`。不要改生产默认布局。

## 下次如何验证
`/radar_munition reset_metrics` 后 `salvo 5 15`，status 引爆+15、逻辑弹 0。

## 定位入口
`MunitionSalvoOps.stampKind5`、`OrdinanceAssembly.eligible`
