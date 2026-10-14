# G2 区块加载基线（terrain-perf P0）

- 类型：**游戏实测**｜优先：高｜owner：待指定｜依赖：[C1](2026-10-14-cr-c1-debug-log.md)；[C3](2026-10-14-cr-c3-agm-chunk-tickets.md) 第 1 步计数先合入更好（否则用 Spark + 原版 `/forceload query` 与 F3 区块数代替）
- 相关：[terrain-perf](2026-10-13-munition-terrain-perf-grok.md)

## 目的
复现用户截图里的区块加载卡顿，量出票和区块来源，给 C2/C3 当前后对比基线。terrain-perf 卡的 P0 一直没做，P1 是在没有数据的情况下交的。

## 场景
1. 复现截图场景（询问用户当时的武器、数量、距离）。没有就用：载机远距离（>500 格）对地连续投放 AGM 8 枚。
2. 同一地点：旧 AGM 8 枚；kind2 炸弹 8 枚（远处落点）；kind3 近距红外 8 枚。
3. 每个场景记录：
   - 每 tick 票数（按用途：AGM 飞行 / 弹药 COLLISION / EVENT / 破坏 EVENT / 航母投弹 / 船坞）
   - 强加载与实体 tick 区块数、总加载区块数（F3）
   - MSPT p50/p95，Spark 30 s（`spark profiler --timeout 30`）
   - 落弹到爆炸的延迟 tick（远处 EVENT 等票）
4. 场景结束 60 s 后再记一次：票和区块是否回落（有无泄漏）。

## 交付
- 表格：场景 × 指标，附 Spark 链接与日志路径。
- 结论：占用最大的前三个来源（带数字），C3/C2 改动前后各一份。
