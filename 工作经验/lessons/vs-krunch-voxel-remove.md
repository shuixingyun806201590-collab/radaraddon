# VS 清场重复删船导致 Krunch 体素拷贝炸 JVM

- 状态：力帽已用探针证实；体素 UAF 护栏已部署，换局运行待验
- 适用范围：VS 2.3.0-beta.10 + ACM/台架换局；客户端物理线程池
- 检索词：`ShipUnloadEventClient` `QueryableShipDataImpl.remove` `copyVoxel16ChunkUnsafe` `EXCEPTION_UNCAUGHT_CXX_EXCEPTION` `0xe06d7363` `0xc0000005`
- 来源：海猴 2026-10-18 `hs_err_pid56076` / `hs_err_pid13148` / `hs_err_pid36568`

## 事实与根因
3v3/2v2 结束时 TAOV 已删无质量船，客户端再处理删除包。`remove(id)` 原抛 IAE；上一轮 mixin 改返回 null 后，`ShipObjectClientWorld.removeShip` 仍用空船构造 Kotlin 非空 `ShipUnloadEventClient` → NPE。该方法已有 `catch (Exception)` + printStackTrace，所以 Java 栈不是杀进程的原因。真正杀进程的是 Krunch 线程池稍后 `copyVoxel16ChunkUnsafe` 复制已释放体素，C++ 未捕获异常。暂停游戏/开视频选项时线程池仍会跑排队拷贝。

## 修复与无效尝试
- `MixinShipObjectClientWorldRemoveSafe`：船上已不在 loaded 表则 cancel 整段 `removeShip`。
- 保留 `MixinQueryableShipDataRemoveSafe`：其它调用方 `remove` 缺船时不抛 IAE。
- `MixinTickableCoroutineSafe`：隔离 dispatcher 单任务失败。
- 清场冻 80 tick，每 10 tick 删一艘，再等 300 tick。
- 不能给 `copyVoxel16ChunkUnsafe` 套 Java try/catch。
- 未改 VS/TAOV 源码。
- 2026-10-18 04:00：质量封顶后仍崩。`debug-a1aecd` 6119 条 `post-fix`：0 条 ≥1e12，最大 1.11e10（船 3213 mass 5.7e6，未超 mass×5000）。`cleanup-start` 后 6 秒内 4 次 `deleteShip`，`hs_err_pid36568` Thread-93 在 `copyVoxel16ChunkUnsafe` 读已释放页。前 5 局同样清场未崩。
- 新增 `KrunchVoxelLifetime` + `MixinKrunchCopyVoxelChunkSafe` / `MixinKrunchVoxelChunkCloseSafe`：`close` 先登记废址并等在飞拷贝（≤1s），排队拷贝遇废址改造空块。未在游戏里验证。

## 下次如何验证
1. `/radar_acm train start default:noxes-FOX3 default:noxes-FOX3 mix`
2. 等至少一局结束并进入下一局；可暂停一次。
3. 日志不应再刷 `ShipUnloadEventClient` NPE；进程不应写出新的 `hs_err`。
4. 未跑游戏前标运行待验。

## 定位入口
`mixin/vs/MixinShipObjectClientWorldRemoveSafe.java`；`bench/BenchRunner.startCleanup`

## 2026-10-18 ACM-R1 纠正
旧≤1秒等待不是安全释放条件，真实类反例确认到时仍有使用者。改用原子计数/条件等待、finally归还和只关闭一次；详见[TK-ACM](../tech/TK-ACM-native-lifetime.md)。此前对历史崩溃根因的判断不能由这个反例独立证明，游戏仍待验。
