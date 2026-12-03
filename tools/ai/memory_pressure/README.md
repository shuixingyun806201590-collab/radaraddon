# R4：分配压力取证（显式启用，JDK 21）

用途是补齐原 `WholeFrame` JFR 缺少的分配样本、线程累计分配和可关联的安全点证据。它不是性能修复，不替换现有记录器，也不能保证定位先前 177 ms 帧的阻塞根因。**额外采样的诊断轮与关闭本配置的 FPS 验收轮分开**；版本、IF 设置、航线、预热和运行顺序继续随轮次保存。

## 采什么

| 事件 | 设置 / 用途 |
| --- | --- |
| `ObjectAllocationSample` | 带栈，`throttle=100/s` 的限流目标；权重估计分配压力，不是逐对象实测总量 |
| `ThreadAllocationStatistics` | 每 1 秒；VM 提供的近似累计字节计数，取两个实际观察点的差值 |
| `GCHeapSummary`、`GarbageCollection`、`GCPhasePause`、`GCPhaseConcurrent` | 堆占用边界、GC 周期及暂停/并发阶段，保留 `gcId` |
| `ZAllocationStall` | 带栈、0 ms 阈值；记录等待内存可用的线程和分配触发点 |
| `SafepointBegin`、`SafepointStateSynchronization`、`SafepointCleanup`、`SafepointEnd`、`ExecuteVMOperation` | 0 ms 阈值，保留 `safepointId`，区分到达安全点的同步与 VM 操作 |
| `GCConfiguration`、`GCHeapConfiguration` | 每个 chunk 开始记录实际 collector、GC 线程数、min/max/initial heap 等白名单字段 |
| `ActiveSetting`、`DataLoss` | 核查实际设置和已观察到的数据丢失 |

不启用逐 TLAB/逐对象分配事件、`OldObjectSample`、堆转储、GC roots 路径、`JVMInformation`、环境变量或系统属性。不改堆大小、collector、GC 线程数或游戏配置。导出器不输出启动命令、Java 参数或系统属性。并行 JFR recording 的设置会合并：另一个 recording 可以扩大采集范围或采样量，本文件的 `false` 不会强制关闭对方的请求；以实际 `ActiveSetting` 和 recording 清单为准。

## 先用实际游戏 JDK 验证 metadata

从源码仓库根目录执行。以下 `java` 必须指向实际使用的 **JDK 21**。输出目录必须尚不存在，工具拒绝覆盖。

```text
java tools/ai/memory_pressure/VerifyMemoryPressure.java metadata tools/ai/memory_pressure/memory-pressure.jfc memory-metadata-check
```

这一步只启动独立 JVM，核对每个事件和 setting 名称；它不 attach 游戏，也不证明某事件已经发生。生成 `metadata.txt` 与 `requested-settings.tsv`。不同供应商/补丁版本应在当地复核，不能直接把本机结果当成 Microsoft 21.0.7 的运行验证。

需要验证采集路径时再运行独立 fixture：

```text
java tools/ai/memory_pressure/VerifyMemoryPressure.java fixture tools/ai/memory_pressure/memory-pressure.jfc memory-fixture-check
java tools/ai/memory_pressure/MemoryPressureRead.java memory-fixture-check/fixture.jfr memory-fixture-export
```

fixture 约 5–6 秒，两个测试线程分批分配约 300 MiB 数组，绝大部分立刻可回收；只在这个独立 JVM 内调用一次 `System.gc()`，人工触发 GC/安全点来验证事件路径。它检查实际 `ActiveSetting`、带栈样本和两线程的正计数差值，不修改 JVM 堆/GC 参数。内存紧张的机器应先评估这一独立测试负载；不要把 fixture 接入游戏。

## 主会话的短诊断轮

保留原来的 `whole-frame.csv` 和其 epoch 毫秒时间戳、原始 GC/安全点日志以及本轮 manifest。开始诊断后再进入稳定航线，确认所需慢帧落在 JFR 覆盖区间。下面是 PowerShell 示例，需把 JDK 路径和**已经确认的测试游戏 PID**替换为实际值；不是扫描所有进程，也不改正式实例。为避免 `jcmd` 自身命令解析的引号问题，此示例要求源码仓库和诊断输出路径无空格。

```powershell
$memoryJdkBin = 'C:\path\to\game-jdk-21\bin'
$memoryTools = (Resolve-Path '.\tools\ai\memory_pressure').Path
$memoryOutput = Join-Path 'D:\CodexBuilds' ('radar-memory-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
$memoryGamePid = 12345
$memoryProfile = Join-Path $memoryTools 'memory-pressure.jfc'
$memoryJfr = Join-Path $memoryOutput 'memory-pressure.jfr'
New-Item -ItemType Directory -Path $memoryOutput | Out-Null
& (Join-Path $memoryJdkBin 'java.exe') (Join-Path $memoryTools 'VerifyMemoryPressure.java') metadata (Join-Path $memoryTools 'memory-pressure.jfc') (Join-Path $memoryOutput 'metadata')
& (Join-Path $memoryJdkBin 'jcmd.exe') $memoryGamePid JFR.check
& (Join-Path $memoryJdkBin 'jcmd.exe') $memoryGamePid JFR.start name=radar-memory-r4 "settings=$memoryProfile" disk=true duration=300s maxsize=256m dumponexit=true "filename=$memoryJfr"
```

`duration=300s` 自动结束；若提前结束这一个额外 recording：

```powershell
& (Join-Path $memoryJdkBin 'jcmd.exe') $memoryGamePid JFR.stop name=radar-memory-r4
```

不要停止原有 recording。`maxsize` 是磁盘保留上限，超过时会淘汰旧 chunk，因此它不能保证保留全程。记录 JFR 的实际起止时间与 SHA-256。结束后先检查文件，再离线导出：

```powershell
& (Join-Path $memoryJdkBin 'jfr.exe') summary (Join-Path $memoryOutput 'memory-pressure.jfr')
& (Join-Path $memoryJdkBin 'java.exe') (Join-Path $memoryTools 'MemoryPressureRead.java') (Join-Path $memoryOutput 'memory-pressure.jfr') (Join-Path $memoryOutput 'export')
```

本工具没有自动 attach/启停游戏、自动上传或更改原记录器的入口。当前提交只验证了本机独立 fixture，**没有运行这段游戏 attach 示例**。

## 怎么读导出结果

| 文件 | 解释 |
| --- | --- |
| `summary.txt` | 原 JFR SHA-256、时间范围、事件覆盖、样本权重总和、截断/容量边界；没有分配事件时输出 `NA (NOT_OBSERVED)` |
| `allocations-by-thread.tsv` / `allocations-by-type.tsv` / `allocations-by-stack.tsv` | 按样本 `weight` 排名；栈分组包含线程和对象类型，最多 48 帧，截断明确标记 |
| `thread-allocation-points.tsv` | 所有原始线程累计计数点；时间为 UTC，另给 epoch 毫秒 |
| `thread-allocation-deltas.tsv` | 每个线程最早/最晚实际观察点的近似累计差值及观察区间；单点或无效差值为 `NA` |
| `timeline.tsv` | GC、heap、安全点、VM operation 的原始时段和关联 ID；不是按时间排序的事件表 |
| `allocation-stalls.tsv` | 等待时段、请求类型/大小和触发栈；请求大小不能当成分配总量 |
| `gc-configuration.tsv` / `active-settings.tsv` | 白名单 GC/heap 配置和实际采集设置 |

先导出整段确认覆盖与设置，再在慢帧前后取几秒至几十秒窗口。可选的末尾两个参数是 `[from_epoch_ms, to_epoch_ms)`：

```text
java tools/ai/memory_pressure/MemoryPressureRead.java input.jfr window-export 1796295115000 1796295119000
```

持续事件与窗口相交就保留**完整原始时段**，不把裁剪后的值伪装成原持续时间。配置事件若在窗口外，窗口导出中会缺失，须看整段导出。样本权重可以代表采样时间之前的分配，短窗口边界有偏差；它适合定位重复出现的分配压力来源，不能精确计量某一帧的分配字节。

需要保持的判读边界：

- `ThreadAllocationStatistics` metadata 定义本身是 approximate；它是实际 VM 累计计数的近似值，不是权重样本。差值只覆盖表中首末观测点，短命线程、记录开头/末尾和 1 秒间隔中的变化可能漏掉。
- 近满堆加多个线程同时 `ZAllocationStall` 是全局内存压力线索。DH/VS/本模组出现在某个等待栈上，只能确认触发等待的位置；需要权重排名、线程计数和 heap/GC 时间线共同判断主要分配来源。分配压力也不能证明保留对象的归属或内存泄漏。
- GC 周期可包含并发工作，不能把整个 `GarbageCollection.duration` 当 STW。安全点同步表示线程到达安全点的过程，也不是所有线程全程停止。按 `safepointId` 关联 VM 操作，并分别查看 `GCPhasePause`；这些时段会重叠，不能把所有 GC/安全点累计相加当总卡顿。
- 用 `whole-frame.csv` 的帧开始/结束时间与 JFR 原始时段求交。没有 Render 栈或对应阻塞事件，仍保留“根因未知”；本配置不额外启用执行采样、锁或 I/O 事件，不能代替原记录器已有的这些证据。
- 没观察到事件不等于没有发生：先查是否启用、collector 是否适用、采样/阈值、环形保留和 `DataLoss`。少量样本的高权重排名需要复现与更长观察，不能凭单个样本下结论。

读取使用 `RecordingFile.readEvent()` 逐个处理，不把全部事件载入内存。排名最多保留 4,096 个线程键、8,192 个类型键、20,000 个栈键；新键超过上限的样本进入显式 `OVERFLOW` 桶，不静默丢掉权重。线程计数摘要最多 4,096 线程，溢出点仍写入 points 文件并报告数量。它不是直接/native 内存或保留对象分析器。

## 随附验证

`validation/` 是 2026-12-03 本机独立 fixture 的原始记录与导出，不是游戏测试。`fixture.jfr.gz` 解压后 SHA-256 应为 `27d275b759ba5e10ade408409094025d054176442bb1c14310b2089ac48af404`，原长 137,691 字节。metadata 与有效设置、验证结果及官方 `jfr print --json` 的独立交叉核对见同目录文本；实际观察/未观察项全部保留。

主要依据：本机 JDK 21 实际 [metadata](validation/metadata.txt)、[有效设置](validation/verification.txt)，以及 JDK 21 官方 [jcmd 命令](https://docs.oracle.com/en/java/javase/21/docs/specs/man/jcmd.html)、[RecordingFile API](https://docs.oracle.com/en/java/javase/21/docs/api/jdk.jfr/jdk/jfr/consumer/RecordingFile.html)、[并行 recording 设置合并](https://docs.oracle.com/en/java/javase/21/docs/api/jdk.jfr/jdk/jfr/SettingControl.html)。
