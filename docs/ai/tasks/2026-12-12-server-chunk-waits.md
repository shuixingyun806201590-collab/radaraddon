# 服务端湿空气等待和大陆地形计算

执行和自查 Codex，integrate-render-20261212 基线 dc833d961，c8bff70bb、fc168fcbc，合入已部署的城镇分支 7822cfb15 后构建 9c0d728ea1ca。未改变飞行半径、降落、区块请求、地形参数或协议。

## 实际停顿

海猴 farmesh-flight-1797088855629 的 143.708 到 174.261 秒之间无新服务器 tick 完成，单 tick 最大 30.541 秒，期间 971 个帧间隔，GC 合计约 744 ms。latest.log 17470 行落后 614 tick。前 143.71 秒约 19.98 TPS。用本地 tools/ai/spark_report.py 解析 [服务器报告](https://spark.lucko.me/QWIU8PYJgm) 和 [渲染报告](https://spark.lucko.me/pZufWLeMd9)。服务器采样中 wetAir 30.180 s，getChunkBlocking 30.168 s，park 30.116 s，三项嵌套。确认了发起等待的读取，无法从采样栈知道历史座位对象或是哪条判断未通过，也不能据此断言等待的区块在生成哪个阶段。

## 本机 C2ME Forge 版本

c2meF-0.2.0+alpha.12a-edited.jar SHA256 3E115BB8E36FF300A09BEB7083F84C75F9C54C85303791F727BB456357DFCA57。针对 20 个内嵌 c2meF 模块取 346 个 class，本地 CFR 0.152 展开 314 个 Java 文件。审阅重点如下，未把反编译文件提交仓库。其余模块做范围盘点，不宣称逐行审计。

- base 的 GlobalExecutors 使用固定 worker 池和单独调度线程。priority/MixinServerChunkManager.beforeAwaitChunk 标记同步读取中心，交给主线程 managedBlock，返回后清除。SchedulingManager 对附近 ±8 区块的既有任务重算优先级，取区块等级和距同步目标的切比雪夫距离较小值。任务入队初始取等级，后续调整时机也会影响先后顺序。这无法保证目标立即就绪。
- opts/chunk_access 非主线程优先读已有 WorldGenRegion，缺失时通过主线程申请 Future，必要时保留临时票并等待。把同步读取挪到另一个线程再等待仍可产生依赖，不直接跨线程读写世界。
- threading/worldgen 在 ChunkStatusUtils 分流并行、单线程和原样执行阶段，按阶段半径计算邻域锁，任务还要检查区块等级。并发生成特征有模组兼容性代价。未更改锁半径、线程数、特征或 I/O 配置。日志显示 architectury 导致 gcFreeChunkSerializer 被禁用。未强开。
- 其余模块覆盖区块 I/O、序列化、光照、无 tick 视距、客户端视距、数学、分配优化、世界生成兼容和服务端工具。工作树外本次分析目录 D:/CodexBuilds/combat-terrain-1212/c2study。
- Spark 23:19 的分钟桶实际有 49.920 秒主线程样本。9 个 worker 汇总 449.280 线程秒，其中 LinkedBlockingQueue.take 到 park 链 357.684 线程秒，Objects.hashCode 自身 13.380 线程秒。整份报告 c2me_sched 70.296 秒中 park 69.572 秒。不能把线程秒当墙钟时间，也不能据分钟粒度还原每个依赖。缺少线程池饱和证据。

## 实现与可复查边界

- MixinEntityWetAirNoWait 仍只拦截经指纹校验的 Slice & Dice 单次脚下读取。RiderChunkGate.recentTravel 复用已有玩家速度和乘载记录的有效期，失座、速度采样失效、刚停下且列未到时可延后灭火判断。检查同一真实服务器世界、主线程、精确位置、配置、假玩家、船坞和 getChunkNow。真实已加载格照常读取。跨维度重置时不能复用历史 gate 墙钟值。未扩展到通用碰撞或全部方块查询。
- C2ME worker 中 MarkerVisitor 经 NoiseChunk.wrap → HashMap.computeIfAbsent → HolderHolder.hashCode 反复遍历子树。MixinNoiseChunkWrapped 在绑定地形快照时，对直接 HolderHolder 原样调用 wrapNew 工厂，子节点已由同一 visitor 映射。保留有状态的 marker 缓存及其他键的原语义。ContinentRegionDensity.BranchGate 按原记录公式复用稳定哈希，纵向批量采样只在 X/Z 改变时重算区域距离，坐标改变并跨界时仍走逐点路径。无跨世界全局缓存。
- tools/ai/flight_stalls_1211 下 test_wet_air.py 实际 Slice & Dice 字节码 29 项、读取边界 64 项，test_read_scopes.py 56 项。test_regional_density.py 在显式边界夹具中核对 393216 个批量与标量值，整列 384 点只查一次距离，重复哈希、世界失效和 map 回退检查通过。飞行半径、发送、实体交接分别 231、43、10 项。独立 Mixin 0.8.5 对 SRG NoiseChunk 转换一次，LaunchWrapper 启动阶段及版本兼容提示仍在。

## 集成验证

- Gradle 离线 reobfJar 和 sealCores 通过，包内 9c0d728ea1ca、dirty=false，ZIP CRC 与三份封存正常。相对 d5d569362 无缺失条目，516 个 campaign 类逐字节一致。未更改 C2ME 或用户配置。
- D:/CodexBuilds/combat-terrain-1212/server12 使用独立 world-template、海猴模组、Forge 47.3.32 和真实玩家测试夹具。正常退出，wet-air bridge matched=1，NoiseChunk 反射核实 regionalWrap 存在。两轮同坐标 48 条各 384 高度的方块 ID 校验和均为 -3940889529251547223，仅检验同版重复性。checkterrain.py 通过，收轮 167 个采样帧无客户端区块到达，放轮恢复至 13。测试环境启动和装载仍见 2193、14489、7076 ms 的服务器落后告警，告警指进度欠账，不能代替单 tick 时长。采样 858 tick，最长记录 840 ms，包含测试主动地形取样，未以此声称无卡顿。
- server13 旧 12 GiB 测试堆满，分配等待频繁，控制租约第 38 tick 失效，不能用于验收。server14 重跑仍为 12 GiB（第一次修改未覆盖脚本独立指定的 Xmx），低空转弯完成 2200 tick。1–159 tick 结束点跨度 37.38 秒，约 4.23 TPS，最长 7712.8 ms。160–2200 跨度 100.47 秒，追赶后约 20 TPS，速度中位 99.63 m/s，P95 54.12 ms，最长 339.01 ms。全段按结束点约 15.95 TPS。JFR 在 FLIGHT_BEGIN 后检索主线程采样、监视器及 park，15 个 wetAir 样本均为 Mob，没捕获玩家湿空气等待。第 32 tick 内观察到 Canary skipFireTestIfResultDoesNotMatter → getChunkBlocking 的 21 ms park 和 GC 分配等待，不能将 7.71 s 全部归因于此。仍有远景对象采集超出快照上限告警。server15 确认 Xmx15360m，系统提交余量低于 1150 MiB 时用测试夹具 stop.request 正常退出，没有飞行结果。以上为功能和压力抽查，未做整包对照，未复现用户现场全部条件。
- 隔离游戏通过先前的测试启动参数启动。海猴根目录同名启动 JSON 在测试时缺失，未动启动器文件。2026-12-13 正常退出后已覆盖海猴并复核 CRC 和 SHA256 E81CEC795B1970DC40D7208A54EC420D493C644252E5D4C8ABDE29ED98431C50。旧 ED94F7A1 在 D:/CodexBuilds/releases/server-9c0d728ea/previous-d5d569362-early-warning-0.1.7.0.jar。游戏重启生效，专服未同步。
