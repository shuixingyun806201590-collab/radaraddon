# VS 清场重复删船导致 Krunch 体素拷贝炸 JVM

- 状态：力帽已用探针证实；体素 UAF 护栏已改认领表；换局/内存 **运行待验**
- 适用范围：VS 2.3.0-beta.10 + ACM/台架换局；客户端物理线程池
- 检索词：`ShipUnloadEventClient` `QueryableShipDataImpl.remove` `copyVoxel16ChunkUnsafe` `createEmptyVoxelChunk16Native` `0xe06d7363` `0xc0000005`
- 来源：海猴 2026-10-18 `hs_err_pid56076` / `hs_err_pid13148` / `hs_err_pid36568`；12 局 mix 后内存涨

## 事实与根因
3v3/2v2 结束时 TAOV 已删无质量船，客户端再处理删除包。真正杀进程的是 Krunch 线程池稍后 `copyVoxel16ChunkUnsafe` 复制已释放体素。
2026-10-18 12 局 FOX3 mix 后内存涨：第一版护栏把地址放进 60 秒 `FREED`，分配器复用后新船 `skip-bake`；`skip-copy` 走 `new KrunchVoxelChunk16(registry)` → `createEmptyVoxelChunk16Native` 每拍漏原生页。探针 `skip-bake` 上万行同步写 `D:/5/debug-a1aecd.log`。

## 修复与无效尝试
- `MixinShipObjectClientWorldRemoveSafe`：船上已不在 loaded 表则 cancel `removeShip`。
- 清场冻 80 tick，每 10 tick 删一艘，再等 300 tick。
- 不能给 `copyVoxel16ChunkUnsafe` 套 Java try/catch。
- 无效：60 秒全局废址表（毒化复用地址 + 空块原生泄漏）。
- 现：构造认领地址；`close` 摘认领、等该地址在飞、`deleteChunk` 后放行复用；跳过拷贝返回地址 0 空壳；探针默认关。

## 下次如何验证
1. 全退再进后 `/radar_acm train resume` 或新 `train start … mix`
2. 打过至少一局换局：无新 `hs_err`；F3/任务管理器不应每局台阶式只涨不回
3. `D:/5/debug-a1aecd.log` 不应再刷 `skip-bake`
4. 未跑游戏前标运行待验

## 定位入口
`vs2/KrunchVoxelLifetime.java`；`mixin/vs/MixinKrunchCopyVoxelChunkSafe.java`；`bench/BenchRunner.startCleanup`
