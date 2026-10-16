# G3 破坏服务游戏内实测

- 类型：**游戏实测**｜优先：中高｜owner：待指定（可并入 [grok-test](2026-10-13-weapon-destruction-grok-test.md) 的 T1–T7）｜依赖：PR #1 合并并本机构建；C4 前后各测一次更好

## 为什么要做
- 现有测试用假 Service，不覆盖调度/预算/存档/CBC 结算；4ms、32768、384、8/维度都是自设上限，“p95≤4ms”是循环退出条件必然通过。
- 同点多发齐射结果依赖调度（见 [C4](2026-10-14-cr-c4-destruction-perf.md) 第 4 项），需要游戏内数据。

## 场景（每项记录 `/…destruction status` 的 jobs/submitted/finished/faulted/shipTimeouts/maxDelayTicks、MSPT p95、Spark）
1. 8 发同点齐射 vs 8 发间隔 2 s 依次：坑深、体积、六方向剂量比，给数值。
2. 滑翔弹、殉爆（弹药库）、核弹各一次：完成延迟 tick、峰值 MSPT、存档文件 `radaraddon_weapon_destruction_v1` 大小。
3. 爆炸进行中保存退出、重进：任务续跑、无重复、无残留；强杀进程（模拟崩溃）后重进：坏任务被隔离（faulted+1），服务器不再循环崩溃。
4. 船上爆炸：VS 船跨船坞/主世界、船在爆炸中被删除、船未加载三种。
5. 火焰与 CIWS 长时间（5 分钟）持续接触：队列长度、HE 任务排队延迟。

## 判定
- 用同场景前后 Spark 对比 MSPT p95，不用自设 4ms 判定；坑形用六方向剂量比给阈值。
- 每项 通过 / 失败 / 未运行，附数据；失败给最小复现。
