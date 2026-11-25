# 远景网格移动中细档饿死：服务端先进先出排队 + 不撤销

- 状态：已验证（离线流量台架 + 容器专用服端到端）；实机待验
- 适用范围：`dhground/` 服务端出片（DhGroundServer / DhGroundQueue）；1.20.1 Forge；单人与专用服；最后核验 2026-11-24
- 检索词：`dropped as kept too long`、`kept for later`、`within 1 km coarser than wanted`、细档没有顶点、近处糊、come 远小于 wanted
- 来源：[任务卡](../../docs/ai/tasks/2026-11-24-farmesh-srv-throughput.md)；台架 `tools/ai/farmesh_flow/`（FlowSim、FmSrvBench）

## 事实与根因
- 症状（用户 11-24）：服务端 worked out 42.8/s < 限额 60/s；kept for later 24727、dropped too long 7439；客户端 8–64 m 四档无顶点、1 km 内粗 4.47 档。
- 根因：限额或线程跟不上需求时（起飞、换高度、快飞），①超额请求进 `later` 先进先出队，轮到时才判 3 s 过期；客户端 4 s 后重问，服务端见键仍在队里就静默跳过 → 排队、过期、重问的循环；②线程池无界先进先出且不撤销，进池的请求按提问顺序做，做完时相机早已飞过 → 客户端 lateDropped。细档在环里只停十几秒，最先被耽误；粗档停几分钟，最终都能到。
- 台架复现（2 线程、每片 40 ms、限额 60、120 m/s 直飞）：旧 near 2.96（p95 6.46），stale 2182/min，所做之片 68% 从未上屏。

## 修复与无效尝试
- 有效：`DhGroundQueue`：按相机前方 2 s 处的距离 / 本档片宽排序（各档环同样宽，等于屏幕占比）；离开该档已问到的最远距离 + 一片、或 10 s 未再问，就撤销；限额在线程取片时扣；线程空闲时才取最优片（迟绑定），不再有先进先出池队列。同台架：near 0.53（p95 0.63），0 过期，浪费 12%。
- 无效（台架实测更差）：近 1 km 前方折半、近处 1/4、粗档降权：near 1.1–6.3。近圈要靠它上一档的替身先到，压低替身反而更糊。
- 第二个坑（端到端才测出来）：线程只在 tick 结束时叫醒、做满一轮就退出 → 单线程空闲四成（49 片/s，基线 110）。改为做满就排到池末尾接着做，新的问一到就叫醒。FlowSim 按理想调度建模，测不出这类问题，调度改动必须跑 FmE2e。
- 端到端台架的坑：服务端钉在 1 个核上，驱动（代替客户端）和它抢同一个核，缺片越多驱动越忙，会造出假的退化。驱动必须把已到的片移出"欠着"，否则提问被限死在 64 片/s。要造饱和，用 2 核加 `threads=1`。
- 无效：按提问次数衰减各档最远距离：上一档的替身问得近，会把该档距离缩小，误撤仍需要的片（台架 106/40 s）；改为按时间衰减（1%/s）后为 12。

## 下次如何验证
1. `python3 tools/ai/test_dh_ground.py`（QUEUE 一行和它的 8 个变异；另有 3 个变异在基线上就失败，属 DhGroundColours/MeshMath，与本条无关）。
2. `tools/ai/farmesh_flow/` README：FlowSim 旧/新对照矩阵（30/60/120/200 m/s × 直飞/之字/盘旋俯冲）；FmE2e 对基线/新树（2 核，`threads=1` 造饱和）。
3. 实机：`/radar_dhground` 看 `dropped as kept too long 0`、`taken off when no longer wanted` 增长、`/radar_farmesh status` 的 near ≤1.5。

## 定位入口
`dhground/DhGroundQueue.java`、`DhGroundServer.feed/takeTurn/attach`、`DhGroundAsker.queue`。
