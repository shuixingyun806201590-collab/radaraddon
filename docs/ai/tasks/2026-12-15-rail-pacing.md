# 铁路更新、远景与移动结构

Codex combat-client。实现 b3177be2b，发行 5de0e4a6d1a4，保留 61c3ecd80d6b 及机械肢存档修复。海猴 590C9B12，旧包与发行包在 C:/Users/3k9s/.codex/releases/5de0e4a6d1a4。

## 依据与改动
- farmesh-flight-1797311095806 和 [渲染线程采样](https://spark.lucko.me/q4z2sJFCFf)。12:43:09 至 12:43:12 日志同一服务端 tick 四次命中 TrackPropagator.onRailAdded，前三次在 getChunkBlocking，观测窗口 3976 ms。轨道来源未确认。
- 已知版本 Create 平轨每维度每 tick 执行到 32 次或累计 2 ms 后推迟新任务，冷边界首次等待 8 至 11 tick。长任务本身仍可能阻塞。故障隔离开关 radaraddon.disableRailTickBudget。
- 单机 C2ME 活跃且排队时，结合帧耗时、内存压力提前降 DH 并发，保留最后一组。静态移动部件合批，保留特殊渲染回退。隔离开关 radaraddon.disablePartBatch。均在模组内执行。
## 验证
- 2048 个模拟铁路更新各执行一次，含冷边界重试、未知形状旁路及共享缓冲转发测试。对海猴 Create 0.5.1.j 做真实 Mixin 变换，入口、返回注入存在。
- 线程调度 5 项、GenerationPressure 16 项通过。RAIL_ONLY=plain,hill 的 rail_checks.py --no-mutations 生产检查 18 项通过，未完成完整变异测试。离线 reobfJar 与 sealCores 通过，检查封装、标志、哈希与备份。
- 待实机检查铁路连续更新和队列消退、移动结构遮挡与特殊部件、飞入新区块时帧耗时分位数和服务端长 tick。未实测提升倍数。
