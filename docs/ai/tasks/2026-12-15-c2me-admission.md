# 海猴的区块调度应该接管到哪一层

2026-12-15，Codex，integrate-track-20261213。研究与验证计划，没有改游戏代码、配置、存档或运行包。

## 决定

保留 C2MEF 作为当前基线。先验证并修正普通任务计数，再由 radaraddon 控制自己的可延后请求。暂缓全局线程池缩容，不引入 C3ME。需要评估无 C2ME 方案时，用 Forge 原有区块生成、读写及存档机制承接底层，模组只控制请求。无证据支持从头维护整套区块系统。

## 来源和版本

- 海猴 Minecraft 1.20.1 的 c2meF-0.2.0+alpha.12a-edited.jar，SHA256 3e115bb8e36ff300a09beb7083f84c75f9c54c85303791f727bb456357dfca57。取嵌套模块反编译核对，并对原始 base 模块运行测试。配置为 default。公开 [Forge 移植源码](https://github.com/sj-hub9796/c2meF/tree/588682494c2197c894e118b658cd3cdadcc64c7d) 是 alpha.12，仅用于对读。
- [C3ME 项目](https://modrinth.com/mod/Ov5T9Rht) 面向 Sinytra Connector，作者明示部分合入的上游改动有问题。对读 [1.20.1 代码](https://github.com/coco875/C2ME-fabric/tree/d1f31e2e2db32d817004b4a55eaff79654c8ae29) 和 [发布包 CuHuik2S](https://modrinth.com/mod/Ov5T9Rht/version/CuHuik2S)，包内 GlobalExecutors 字段为 prioritizedScheduler，没发现本服版本依赖的 executor。未安装或运行 C3ME。
- 采样 1797344713557 和 [Spark 渲染线程](https://spark.lucko.me/j9RfPHPEaa) 对应 d3aefb9448fd。日志归档时 159961 字节，22:10:17 启动，文件轮转后按构建和时间查找。后续版本已含 DH 修复 7197c39fd。不得把旧样本当修复后的基线。对照海猴集成版本 d20b39184 核查 SinglePlayerThreadTune 与地景准备入口。

## 线程与请求的关系

1. C2MEF 的 GlobalExecutors 将生成、部分区块反序列化、保存、压缩及完成回调放进共用固定池。另有异步调度、照明、区域文件线程。采样中 32 个逻辑核心，9 个 worker，SinglePlayerThreadTune 记录 9 → 9。工作线程分配量不能归为 C2ME 自身开销。调低共用池也会拖慢前台等候的工作。
2. 每个 ChunkMap 初始化 SchedulingManager，普通任务上限为初始化并行度的两倍。按票据等级和同步请求位置调优先级。结构、噪声、地表等分阶段并行，邻域锁保护有写入依赖的区域。锁冲突时等待释放再入队。no-tick 另按初始化并行度加一限制未完成的外圈加载，默认在这里是 10。运行中缩小线程池不会重算这些值。
3. C2MEF 还有读写缓存、异步 I/O、分离视距和模拟距离等独立优化。启动日志显示 Architectury 使 gcFreeChunkSerializer 禁用，不能假设所有模块生效。
4. C3ME 的 [SchedulingManager](https://github.com/coco875/C2ME-fabric/blob/d1f31e2e2db32d817004b4a55eaff79654c8ae29/c2me-base/src/main/java/com/ishland/c2me/base/common/scheduler/SchedulingManager.java) 向 FlowSched 派发带位置的任务并通知优先级变化。ChunkStatusUtils 用维度调度器 ID、区块位置、用途标记互斥范围。该分支 no-tick 默认上限是并行度的两倍。海猴当前线程探针依赖 GlobalExecutors.executor 和线程名前缀，换成该分支会丢失现有观测。无两者实机性能对照。
5. 自研 DhGroundObjectPrepareMinecraft 在缺少可用地景数据且允许生成时申请半径 0、等级 33 的 FULL 票。已有全局许可和 MSPT 阈值。22:24:01 主世界快照中仅由 radaraddon_far_objects 保持的 holder 有 1011 个，含邻接依赖，不能解读为 1011 个并发生成任务。新 DH 版本需重测 FULL 回退次数和票据存续时间。

## 隔离验证

[任务入口](https://github.com/sj-hub9796/c2meF/blob/588682494c2197c894e118b658cd3cdadcc64c7d/c2me_threading_worldgen/src/main/java/com/ishland/c2me/threading/worldgen/mixin/MixinChunkStatus.java#L128-L137) 将 LIGHT 标为异步。[调度代码](https://github.com/sj-hub9796/c2meF/blob/588682494c2197c894e118b658cd3cdadcc64c7d/c2me_base/src/main/java/com/ishland/c2me/base/common/scheduler/SchedulingManager.java#L117-L148) 在普通队列启动时加一，异步路径不加一，两者完成回调均减一。

运行 [c2me_admission.py](../../../tools/ai/c2me_admission.py)，参数依次为海猴 C2MEF 文件和 .minecraft/libraries 路径。JDK 17，使用包内原始 GlobalExecutors、SchedulingManager、NeighborLockingTask、邻区锁、队列。以桩提供并行度、ChunkLevel 常量与未使用的 ChunkPos，不启动 Forge。每轮新建调度器，异步任务逐个完成，然后提交 128 个不冲突的普通任务，统一挡住完成回调。在任务释放之前统计已调用的 action。三次独立 JVM 结果一致。

| 预先完成的异步任务 | 初始计数 | 普通任务已放行 | 释放后计数 |
|---:|---:|---:|---:|
| 0 | 0 | 18 | 0 |
| 1 | -1 | 19 | -1 |
| 32 | -32 | 50 | -32 |
| 128 | -128 | 128 | -128 |

同位置对照在计数 -32 时仍只放行 1 个，所有组最终都完成 128 个。放行表示开始处理，不能等同于线程数。另一项在等待锁时将取消条件切到真，回调读取 0 次，任务仍开始 1 次。真实入口已有入队前检查，单项试验不证明可安全丢弃任何在途阶段。

实飞机制尚未验证。510–570 秒内 666 个单提交间隔，11.11 FPS，222 个超过 100 ms。22:24:15 的分配窗口中 C2ME 工作线程分配 3997 MiB，DH-World Gen 组为 0，DH 其他线程 2027 MiB，堆 15166/15360 MiB。二者相关性不足以判负优化。ZGC 周期与暂停计数不能当作独占停顿时间。

## 按顺序执行的计划

1. 固定含新 DH 导入修复的基线。在模组内每 10 秒按维度汇总队列计数最低值、普通在途峰值、异步完成数、任务等待、外圈在途、各请求来源、FULL 到达延迟和重复申请。为高速段预留独立慢帧采样，获取全线程而非只有渲染线程的 Spark。无可识别的版本则只观测，不改调度。
2. 若实机计数漂移，先单测配对记账，只有确实占位的任务归还名额。保留异步唤醒和锁释放，禁止靠把负值钳成零或中断已启动的生成来修复。验证等待锁、失败、卸载重进和嵌套请求；静态隔离复测每组应最多 18、全部完成、计数回零。同位置互斥应不变。实测主线程同步等待不造成死锁，保留开关和未知版本旁路。
3. 单独评估自研请求调度。用维度、位置、所需阶段合并未启动的重复需求，分开记录每个使用者和释放条件。近景、物理必要数据优先，地景预取和后台施工按实际帧耗、堆余量和队列积压逐级让行，保留最低进度。转向仅撤回失去全部使用者的自有待发请求。与 DH 负责人共享入口，避免在两处同时减速。
4. 在副本上按同种子、同路径、同速度、相同画质和缓存起点做冷、热场景，各组至少三轮。依次比较当前基线、仅记账修复、修复加请求调度和无 C2ME 的 Forge 基线。无 C2ME 组先检查区域文件压缩兼容性和依赖，禁止拿原存档试卸。记录 P99、每分钟百毫秒长帧、MSPT、前方区块可用率、空洞持续时间、施工吞吐和保存重载结果。只有去除 C2ME 后尾帧稳定更优且地形跟得上、生成保存一致、无持续积压，才建议正式移除。
