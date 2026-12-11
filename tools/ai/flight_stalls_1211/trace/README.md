# 战区诊断探针

仅用于完整整合包的可丢弃测试副本，不进入 radaraddon 发行包。生产冻结在 1577fdd6ca73；先明确调用链与测量扰动，再决定优化。

`build_trace.py` 从固定实际 jar 的 `javap -p -s` 输出生成 v4 的78个精确方法 HEAD/RETURN Mixin、目标清单和独立 companion jar。`require=1`，方法探针不改参数或返回值。背景根是弹药高度 job 与道路 job；客户端/服务器根是帧、tick 与 tick 间等待处理。实际执行覆盖以 CSV 的调用数为准，清单存在不等于运行命中。v1的35方法、v2的69方法、v3的70方法产物保留，构建器不覆盖它们。v3起移除高频空poll细分，保留整个等待根，直接计时Xaero建图触发的保存任务；v4进一步计时VS乘员碰撞、Geo BE、纹理插值、近区覆盖和hotbar。

`FLIGHT_TRACE_PROBE=1` 选择该 companion，`FLIGHT_TRACE_VERSION=v1/v2/v3/v4` 选择版本（默认 v1）；`FLIGHT_TRACE=0/1` 控制采集。开关两边保留同一 jar、JFR 设置、GPU mask0、硬件记录、地图和飞行输入。关闭时 hook 立即返回，不访问计时器或 ThreadLocal；Mixin 调用本身仍存在。必须用实机对照评估扰动。v2起在原有 TRACK 行增加弹道数、高度缓存/排队/拒绝、区块租约数，ON/OFF 均读取；没有新增同步日志写入。计数时间关系不能替代逐任务关联。

仅v4允许 `FLIGHT_BATTLE_ENABLED=0`：在原flight300开启交战的位置保持整个Campaign暂停，默认1保留原行为。这是明确标记的诊断对照，暂停不只影响导弹/高度采样，不能将差异全部归给其中某一个子系统。两个启动入口校验开关/版本；实际probe SHA必须匹配v4；metadata记录。原CAMERA行附加GLFW焦点及当前Screen类。

输出：

- `trace-stages.csv`：每线程根区间/背景批次的阶段调用数、墙钟、线程 CPU、分配及最长段；原始时间统一 `nanoTime`。
- `trace-threads.csv`：250ms 一次各线程累计 CPU/分配、状态；只可求区间增量，不与阶段数据相加。
- `trace-system.csv`：v2 的 JVM 进程 CPU、系统 CPU、堆占用与可用物理内存；不支持记 -1，summary 记录样本数与不支持次数。
- v3停用原生CPU利用率接口，两个load列固定-1，保留累计processCpuNs供离线计算增量。实机同Java21微测getProcessCpuLoad均约22ms/call，不能把微测值直接扣除修正游戏数据。summary新增writer Poll/Format/System/Threads四段墙钟/CPU计时，四段之外仍有文件打开/关闭及测量自身成本。
- `trace-summary.txt`、`trace-finish.txt`：开始/结束 UTC 双锚点、writer 开销、队列余量/丢弃/错误、未闭合及未写窗口。文件缺失也属于采集失败。
- `hardware-cpu.csv`、`hardware-gpu.csv`：1秒 CPU性能计数及GPU负载/时钟/功耗/温度；GPU timestamp 是本机时间。不是每帧 GPU 活跃时间。
- 原有 `flight.txt`、`frames.csv`、`ticks.csv`、`flight.jfr` 和非阻塞 GPU 查询保持；新增 JFR 10ms CPU采样及2ms锁/park/文件读写门槛。

记账规则：

1. `(thread, sequence)` 是一个批次；行中重复的 `hookProbeNs/partial/dropped/errors` 只取一次。后两项是线程累计计数，不能逐行或逐批相加。
2. 正常完整根区间只汇总 **exclusive**。它指未被更细探针覆盖的剩余时间，包括等待与探针成本；不是纯方法计算。跨线程墙钟不能相加为帧耗时。
3. `partial=true`、异常、栈溢出、丢样、未覆盖段单列，不能当完整归因。aborted 时间是 inclusive，嵌套异常段不能直接相加。负值表示计数不可用或不一致，不是零成本。
4. hook 成本与 publish 成本分别报告；异常根恢复时两者有重叠，不能直接相加。writer 自身 CPU/分配单列，不能遗漏异步诊断负担。
5. 显卡查询区间可能含 CPU提交间隙。Java非CPU时间也可能是调度、GC、锁或驱动；只有同窗证据明确后才分类。
6. 相邻根之间的时间、批次未覆盖、首尾截断必须保留。后台长期未返回的 job 可见在线程累计计数中，结束时标记 aborted，不伪造完整完成事件。

独立内核测试：`../test_trace_core.py`，v2 的72项及系统计数追加11项覆盖确定时钟嵌套/异常/边界和真实writer生命周期；分析器31项。它不替代实际Mixin加载、完整覆盖或开关扰动对照。
