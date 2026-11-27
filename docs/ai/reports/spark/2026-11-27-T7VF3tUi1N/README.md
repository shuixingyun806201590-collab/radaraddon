# spark 服务端采样报告 T7VF3tUi1N（已脱敏摘要）

- 来源：spark.lucko.me/T7VF3tUi1N；采样线程：Server thread；间隔 10 ms；时长 427 s；7367 tick；平台  1.20.1 spark 2
- TPS 1m/5m/15m：19.35/19.74/19.50
- MSPT 1m：mean 15.7 median 9.3 p95 45.6 max 1122；5m：mean 11.5 median 7.6 p95 27.9 max 1335
- 注：`Unsafe.park`（约 58%）主要是 tick 之间的空闲等待，不是负载；看负载请看其余项与热路径树。
- 脱敏：去掉了发起人名字/UUID、网络/IP、JVM 参数、磁盘路径；只保留调用树与统计。百分比 = 占采样总时间。

## 时间窗（每窗约 1 分钟左右）

| 窗 | ticks | TPS | MSPT 中位 | MSPT 最大 | 实体 | 区块 |
|---|---|---|---|---|---|---|
| 29929276 | 0 | 20.0 | 0.0 | 0 | 0 | 0 |
| 29929277 | 614 | 15.5 | 15.0 | 2756 | 162 | 11989 |
| 29929278 | 1208 | 20.2 | 6.0 | 216 | 158 | 13295 |
| 29929279 | 1200 | 20.0 | 4.6 | 126 | 158 | 13295 |
| 29929280 | 1200 | 20.0 | 6.8 | 168 | 48 | 9047 |
| 29929281 | 1201 | 20.0 | 8.4 | 1335 | 47 | 9047 |
| 29929282 | 1159 | 19.4 | 9.9 | 763 | 48 | 9047 |
| 29929283 | 785 | 19.4 | 9.3 | 1122 | 48 | 9047 |

## 按模组：含子调用（inclusive，每条栈只计一次）

| 模组 | % |
|---|---|
| java | 100.0 |
| minecraft | 100.0 |
| forge | 20.7 |
| ? | 12.3 |
| radaraddon | 9.7 |
| worldedit | 5.5 |
| valkyrienskies | 5.1 |
| fastutil | 4.3 |
| architectury | 2.7 |
| the_vmod | 2.2 |
| c2me_notickvd | 1.6 |
| vs_addition | 1.4 |
| taov_core | 1.2 |
| engineersdecor | 1.0 |
| create | 0.8 |
| xaeroworldmap | 0.6 |
| canary | 0.6 |
| flan | 0.5 |
| com.fasterxml.jackson.databind | 0.3 |
| copyfoxies | 0.2 |
| vscontrolcraft | 0.2 |
| immersiveengineering | 0.2 |
| ferritecore | 0.2 |
| hourglass | 0.1 |
| util.cf6990a85d | 0.1 |
| railways | 0.1 |
| toms_storage | 0.1 |
| c2me_threading_chunkio | 0.1 |
| Registrate.MC1._20 | 0.1 |
| cbc_at | 0.1 |

## 按模组：自身耗时（self）

| 模组 | % |
|---|---|
| java | 72.0 |
| minecraft | 12.5 |
| ? | 5.1 |
| fastutil | 3.3 |
| radaraddon | 2.9 |
| forge | 1.0 |
| valkyrienskies | 0.9 |
| c2me_notickvd | 0.3 |
| create | 0.2 |
| canary | 0.2 |
| worldedit | 0.2 |
| util.cf6990a85d | 0.1 |
| toms_storage | 0.1 |
| vs_addition | 0.1 |
| com.fasterxml.jackson.databind | 0.1 |
| taov_core | 0.1 |
| the_vmod | 0.1 |
| copyfoxies | 0.1 |
| vscontrolcraft | 0.0 |
| immersiveengineering | 0.0 |

## 自身耗时最高的方法（前 50）

| % | 模组 | 方法 |
|---|---|---|
| 58.46 | java | `jdk.internal.misc.Unsafe.park` |
| 1.64 | java | `java.util.concurrent.CompletableFuture.getNow` |
| 1.61 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_8490_` |
| 1.57 | ? | `com.google.common.collect.ImmutableMap.entrySet` |
| 1.38 | minecraft | `net.minecraft.server.level.ChunkTracker.m_6357_` |
| 1.24 | ? | `com.google.common.collect.RegularImmutableMap.get` |
| 0.82 | minecraft | `net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75593_` |
| 0.82 | java | `java.util.AbstractCollection.containsAll` |
| 0.72 | fastutil | `it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap.get` |
| 0.70 | java | `java.lang.invoke.Invokers$Holder.invokeExact_MT` |
| 0.68 | minecraft | `net.minecraft.world.level.chunk.PalettedContainer.m_63085_` |
| 0.65 | java | `java.lang.ClassLoader.defineClass1` |
| 0.62 | java | `jdk.internal.misc.Unsafe.unpark` |
| 0.60 | java | `java.util.LinkedHashMap.keysToArray` |
| 0.55 | forge | `net.minecraftforge.eventbus.ASMEventHandler.invoke` |
| 0.50 | java | `java.lang.Runtime.availableProcessors` |
| 0.47 | java | `java.util.HashMap.getNode` |
| 0.45 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_7587_` |
| 0.42 | java | `jdk.internal.misc.Unsafe.allocateInstance` |
| 0.41 | ? | `com.google.common.collect.Sets.equalsImpl` |
| 0.40 | minecraft | `net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75588_` |
| 0.39 | fastutil | `it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap.get` |
| 0.38 | java | `sun.nio.ch.IOUtil.write1` |
| 0.33 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_184021_` |
| 0.30 | c2me_notickvd | `com.ishland.c2me.notickvd.common.NoTickSystem.beforeTicketTicks` |
| 0.30 | fastutil | `it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap.get` |
| 0.30 | java | `java.lang.ClassLoader.defineClass0` |
| 0.25 | minecraft | `net.minecraft.world.level.material.FlowingFluid.m_76035_` |
| 0.24 | minecraft | `net.minecraft.server.MinecraftServer.m_129961_` |
| 0.22 | radaraddon | `com.yourname.radaraddon.gps.GpsTileStore.poll` |
| 0.21 | minecraft | `net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75569_` |
| 0.21 | ? | `com.google.common.collect.ImmutableSet.equals` |
| 0.19 | minecraft | `net.minecraft.server.level.DistanceManager$PlayerTicketTracker.m_6410_` |
| 0.19 | ? | `com.google.common.collect.ImmutableMapEntrySet.contains` |
| 0.19 | java | `java.util.HashMap$TreeNode.find` |
| 0.18 | java | `sun.nio.fs.WindowsNativeDispatcher.GetFileAttributesEx0` |
| 0.18 | ? | `org.lwjgl.system.JNI.invokeD` |
| 0.18 | java | `java.util.HashMap.hash` |
| 0.17 | minecraft | `net.minecraft.server.level.DistanceManager.handler$bnc000$onTick` |
| 0.17 | java | `java.io.FileInputStream.open0` |
| 0.16 | java | `java.lang.StackStreamFactory$AbstractStackWalker.callStackWalk` |
| 0.16 | minecraft | `net.minecraft.world.level.Level.m_46467_` |
| 0.16 | minecraft | `net.minecraft.server.level.ServerLevel.handler$cld000$postTick` |
| 0.16 | ? | `com.google.common.collect.RegularImmutableMap.fromEntryArrayCheckingBucketOverflow` |
| 0.16 | java | `java.util.zip.Deflater.deflateBytesBytes` |
| 0.15 | fastutil | `it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet.rehash` |
| 0.15 | fastutil | `it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap.put` |
| 0.15 | fastutil | `it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap.get` |
| 0.14 | minecraft | `net.minecraft.server.level.ServerChunkCache$MainThreadExecutor.m_7245_` |
| 0.13 | java | `java.util.Objects.equals` |

## 含子调用最高的方法（前 80，忽略 <0.5%）

| % | 模组 | 方法 |
|---|---|---|
| 100.00 | java | `java.lang.Thread.run` |
| 100.00 | java | `java.lang.Thread.runWith` |
| 100.00 | minecraft | `net.minecraft.server.MinecraftServer$$Lambda/0x0000000803f88d18.run` |
| 100.00 | minecraft | `net.minecraft.server.MinecraftServer.m_206580_` |
| 100.00 | minecraft | `net.minecraft.server.MinecraftServer.m_130011_` |
| 65.78 | minecraft | `net.minecraft.server.MinecraftServer.m_130012_` |
| 62.46 | minecraft | `net.minecraft.util.thread.BlockableEventLoop.m_18701_` |
| 58.46 | java | `jdk.internal.misc.Unsafe.park` |
| 58.17 | minecraft | `net.minecraft.util.thread.BlockableEventLoop.m_5667_` |
| 58.17 | java | `java.util.concurrent.locks.LockSupport.parkNanos` |
| 26.31 | minecraft | `net.minecraft.client.server.IntegratedServer.m_5705_` |
| 25.95 | minecraft | `net.minecraft.server.MinecraftServer.m_5705_` |
| 19.86 | forge | `net.minecraftforge.eventbus.EventBus.post` |
| 19.82 | forge | `net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke` |
| 19.00 | forge | `net.minecraftforge.eventbus.ASMEventHandler.invoke` |
| 16.84 | minecraft | `net.minecraft.server.MinecraftServer.m_5703_` |
| 10.91 | minecraft | `net.minecraft.server.MinecraftServer.m_7245_` |
| 10.91 | minecraft | `net.minecraft.server.MinecraftServer.m_129961_` |
| 10.45 | minecraft | `net.minecraft.server.level.ServerLevel.m_8793_` |
| 9.31 | minecraft | `net.minecraft.server.level.ServerChunkCache$MainThreadExecutor.m_7245_` |
| 8.18 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_8466_` |
| 7.40 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_8489_` |
| 7.39 | minecraft | `net.minecraft.server.level.DistanceManager.m_140805_` |
| 6.91 | minecraft | `net.minecraft.util.thread.BlockableEventLoop.m_18699_` |
| 5.57 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_201698_` |
| 5.55 | forge | `net.minecraftforge.server.ServerLifecycleHooks.handleServerStarted` |
| 5.47 | worldedit | `com.sk89q.worldedit.forge.__ForgeWorldEdit_serverStarted_ServerStartedEvent.invoke` |
| 5.47 | worldedit | `com.sk89q.worldedit.forge.ForgeWorldEdit.serverStarted` |
| 5.38 | java | `java.lang.invoke.DirectMethodHandle$Holder.invokeVirtual` |
| 5.38 | worldedit | `com.sk89q.worldedit.util.eventbus.EventBus.post` |
| 5.38 | worldedit | `com.sk89q.worldedit.util.eventbus.EventBus.dispatch` |
| 5.38 | worldedit | `com.sk89q.worldedit.util.eventbus.EventHandler.handleEvent` |
| 5.38 | worldedit | `com.sk89q.worldedit.util.eventbus.MethodHandleEventHandler.dispatch` |
| 5.38 | java | `java.lang.invoke.LambdaForm$MH/0x00000008004a3000.invokeExact_MT` |
| 5.38 | java | `java.lang.invoke.LambdaForm$MH/0x000000080362d800.invoke` |
| 5.37 | worldedit | `com.sk89q.worldedit.extension.platform.PlatformManager.handleNewPlatformReady` |
| 5.37 | java | `java.util.Map.forEach` |
| 5.37 | worldedit | `com.sk89q.worldedit.extension.platform.PlatformManager$$Lambda/0x00000008041eeb40.accept` |
| 5.37 | worldedit | `com.sk89q.worldedit.extension.platform.PlatformManager.lambda$handleNewPlatformReady$0` |
| 5.37 | ? | `com.sk89q.worldedit.extension.platform.Capability$4.ready` |
| 5.34 | worldedit | `com.sk89q.worldedit.util.concurrency.LazyReference.getValue` |
| 5.34 | worldedit | `com.sk89q.worldedit.world.block.BlockType.getBlockStatesMap` |
| 5.34 | worldedit | `com.sk89q.worldedit.world.block.BlockType$$Lambda/0x00000008041dcea0.get` |
| 5.34 | worldedit | `com.sk89q.worldedit.world.block.BlockType.lambda$new$3` |
| 5.34 | worldedit | `com.sk89q.worldedit.world.block.BlockState.generateStateMap` |
| 5.31 | worldedit | `com.sk89q.worldedit.world.block.BlockType.getAllStates` |
| 5.10 | worldedit | `com.sk89q.worldedit.world.block.BlockState.populate` |
| 5.01 | java | `java.util.HashMap.getNode` |
| 4.65 | minecraft | `net.minecraft.world.level.Level.m_6522_` |
| 4.60 | minecraft | `net.minecraft.util.thread.BlockableEventLoop.m_7245_` |
| 4.57 | minecraft | `net.minecraft.util.thread.BlockableEventLoop.m_6367_` |
| 4.56 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_7587_` |
| 4.52 | minecraft | `net.minecraft.server.level.ServerChunkCache.m_8490_` |
| 4.50 | minecraft | `net.minecraft.server.level.DistanceManager$PlayerTicketTracker.m_6410_` |
| 4.50 | java | `java.util.HashMap.get` |
| 4.39 | minecraft | `net.minecraft.world.level.Level.m_8055_` |
| 4.39 | minecraft | `net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75588_` |
| 4.37 | ? | `com.google.common.collect.ImmutableMap.equals` |
| 4.37 | ? | `com.google.common.collect.Maps.equalsImpl` |
| 4.34 | ? | `com.google.common.collect.JdkBackedImmutableMap.get` |
| 4.34 | forge | `net.minecraftforge.event.ForgeEventFactory.onPostServerTick` |
| 4.30 | java | `java.util.HashMap$TreeNode.find` |
| 4.27 | minecraft | `net.minecraft.server.level.DistanceManager$FixedPlayerDistanceChunkTracker.m_6410_` |
| 4.21 | java | `java.util.HashMap$TreeNode.getTreeNode` |
| 4.18 | minecraft | `net.minecraft.world.level.Level.m_6325_` |
| 4.02 | minecraft | `net.minecraft.server.level.ServerChunkCache.getChunkBlocking` |
| 3.80 | java | `java.lang.invoke.Invokers$Holder.invokeExact_MT` |
| 3.80 | minecraft | `net.minecraft.server.level.ServerChunkCache.redirect$zhd000$beforeAwaitChunk` |
| 3.57 | minecraft | `net.minecraft.server.level.ChunkTracker.m_7900_` |
| 3.57 | minecraft | `net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75593_` |
| 3.30 | forge | `net.minecraftforge.event.ForgeEventFactory.onPostLevelTick` |
| 3.20 | minecraft | `net.minecraft.world.entity.LivingEntity.m_8119_` |
| 3.10 | java | `java.util.concurrent.CompletableFuture$Completion.run` |
| 3.03 | forge | `net.minecraftforge.event.ForgeEventFactory.onPreServerTick` |
| 2.79 | ? | `com.google.common.collect.ImmutableSet.equals` |
| 2.73 | architectury | `dev.architectury.event.forge.EventHandlerImplCommon.event` |
| 2.71 | ? | `com.google.common.reflect.AbstractInvocationHandler.invoke` |
| 2.67 | architectury | `dev.architectury.event.EventFactory$1.handleInvocation` |
| 2.67 | architectury | `dev.architectury.event.EventFactory.invokeMethod` |
| 2.61 | minecraft | `net.minecraft.client.server.IntegratedServer.m_7038_` |

## 热路径树（只展开 ≥1% 的分支，深度 ≤60）

```
100.0% [java] java.lang.Thread.run:1583
  100.0% [java] java.lang.Thread.runWith:1596
    100.0% [minecraft] net.minecraft.server.MinecraftServer$$Lambda/0x0000000803f88d18.run:0
      100.0% [minecraft] net.minecraft.server.MinecraftServer.m_206580_:251
        100.0% [minecraft] net.minecraft.server.MinecraftServer.m_130011_:664
           65.4% [minecraft] net.minecraft.server.MinecraftServer.m_130012_:733
             58.5% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_18701_:138
               54.7% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_5667_:521
                 54.7% [java] java.util.concurrent.locks.LockSupport.parkNanos:269
                   54.7% [java] jdk.internal.misc.Unsafe.park:0
                3.7% [minecraft] net.minecraft.server.MinecraftServer.m_7245_:747
                  3.7% [minecraft] net.minecraft.server.MinecraftServer.m_129961_:7362
                    2.8% [minecraft] net.minecraft.server.level.ServerChunkCache.m_8466_:269
                      2.8% [minecraft] net.minecraft.server.level.ServerChunkCache$MainThreadExecutor.m_7245_:545
                        2.1% [minecraft] net.minecraft.server.level.ServerChunkCache.m_8489_:273
                          2.1% [minecraft] net.minecraft.server.level.DistanceManager.m_140805_:119
              6.9% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_18699_:115
                6.9% [minecraft] net.minecraft.server.MinecraftServer.m_7245_:747
                  6.9% [minecraft] net.minecraft.server.MinecraftServer.m_129961_:7364
                    5.1% [minecraft] net.minecraft.server.level.ServerChunkCache.m_8466_:269
                      5.1% [minecraft] net.minecraft.server.level.ServerChunkCache$MainThreadExecutor.m_7245_:545
                        4.2% [minecraft] net.minecraft.server.level.ServerChunkCache.m_8489_:273
                          4.2% [minecraft] net.minecraft.server.level.DistanceManager.m_140805_:122
                            3.7% [minecraft] net.minecraft.server.level.DistanceManager$PlayerTicketTracker.m_6410_:526
                              3.1% [minecraft] net.minecraft.server.level.DistanceManager$FixedPlayerDistanceChunkTracker.m_6410_:445
                                3.1% [minecraft] net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75588_:171
                                  2.6% [minecraft] net.minecraft.server.level.ChunkTracker.m_7900_:31
                                    2.6% [minecraft] net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75593_:134
                                      1.8% [minecraft] net.minecraft.world.level.lighting.DynamicGraphMinFixedPoint.m_75569_:118
                                        1.4% [minecraft] net.minecraft.server.level.ChunkTracker.m_6357_:49
                    1.8% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_7245_:130
                      1.7% [minecraft] net.minecraft.server.MinecraftServer.m_6367_:161
                        1.7% [minecraft] net.minecraft.server.MinecraftServer.m_6367_:770
                          1.7% [minecraft] net.minecraft.util.thread.ReentrantBlockableEventLoop.m_6367_:23
                            1.7% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_6367_:156
                              1.7% [minecraft] net.minecraft.server.TickTask.run:18
           26.3% [minecraft] net.minecraft.client.server.IntegratedServer.m_5705_:77
             25.9% [minecraft] net.minecraft.server.MinecraftServer.m_5705_:817
               16.8% [minecraft] net.minecraft.server.MinecraftServer.m_5703_:903
                 10.4% [minecraft] net.minecraft.server.level.ServerLevel.m_8793_:357
                    5.6% [minecraft] net.minecraft.server.level.ServerChunkCache.m_201698_:0
                      4.5% [minecraft] net.minecraft.server.level.ServerChunkCache.m_8490_:361
                        1.1% [minecraft] net.minecraft.server.level.ServerChunkCache.redirect$bnd000$includeAccessibleChunks:6090
                          1.1% [java] java.util.concurrent.CompletableFuture.getNow:2134
                    2.5% [minecraft] net.minecraft.world.level.entity.EntityTickList.m_156910_:53
                      2.5% [minecraft] net.minecraft.server.level.ServerLevel$$Lambda/0x0000000804251868.accept:0
                        2.5% [minecraft] net.minecraft.server.level.ServerLevel.m_184063_:329
                          2.4% [minecraft] net.minecraft.world.level.Level.m_46653_:0
                            2.0% [minecraft] net.minecraft.server.level.ServerLevel$$Lambda/0x00000008042db018.accept:0
                              2.0% [minecraft] net.minecraft.server.level.ServerLevel.m_8647_:698
                                1.9% [minecraft] net.minecraft.server.level.ServerLevel.redirect$een000$observable$onTickNonPassenger:8186
                                  1.9% [minecraft] net.minecraft.server.level.ServerLevel.observable$track:8170
                                    1.9% [minecraft] net.minecraft.server.level.ServerLevel$$Lambda/0x00000008042dba68.accept:0
                                      1.4% [minecraft] net.minecraft.world.entity.Mob.m_8119_:339
                                        1.4% [minecraft] net.minecraft.world.entity.LivingEntity.m_8119_:2287
                    1.2% [minecraft] net.minecraft.server.level.ServerLevel.handler$cld000$postTick:7324
                  3.3% [forge] net.minecraftforge.event.ForgeEventFactory.onPostLevelTick:930
                    3.3% [forge] net.minecraftforge.eventbus.EventBus.post:296
                      3.3% [forge] net.minecraftforge.eventbus.EventBus.post:308
                        3.3% [forge] net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke:0
                          3.2% [forge] net.minecraftforge.eventbus.ASMEventHandler.invoke:73
                            1.6% [radaraddon] com.yourname.radaraddon.vs2.__VsTerrainAhead_onLevelTick_LevelTickEvent.invoke:0
                              1.6% [radaraddon] com.yourname.radaraddon.vs2.VsTerrainAhead.onLevelTick:104
                                1.4% [radaraddon] com.yourname.radaraddon.vs2.VsTerrainAhead.ask:243
                  2.4% [minecraft] net.minecraft.server.network.ServerConnectionListener.m_9721_:135
                    2.4% [minecraft] net.minecraft.network.Connection.m_129483_:263
                      2.1% [minecraft] net.minecraft.server.network.ServerGamePacketListenerImpl.m_9933_:254
                        2.1% [minecraft] net.minecraft.server.level.ServerPlayer.m_9240_:0
                          2.1% [minecraft] net.minecraft.world.entity.player.Player.m_8119_:267
                            1.8% [minecraft] net.minecraft.world.entity.LivingEntity.m_8119_:2287
                              1.1% [forge] net.minecraftforge.common.ForgeHooks.onLivingTick:264
                                1.1% [forge] net.minecraftforge.eventbus.EventBus.post:296
                                  1.1% [forge] net.minecraftforge.eventbus.EventBus.post:315
                                    1.1% [forge] net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke:0
                                      1.1% [forge] net.minecraftforge.eventbus.ASMEventHandler.invoke:73
                                        1.0% [engineersdecor] wile.engineersdecor.__ModEngineersDecor_onPlayerEvent_LivingTickEvent.invoke:0
                                          1.0% [engineersdecor] wile.engineersdecor.ModEngineersDecor.onPlayerEvent:85
                                            1.0% [minecraft] net.minecraft.world.entity.LivingEntity.m_6147_:1484
                                              1.0% [minecraft] net.minecraft.world.entity.Entity.m_146900_:3172
                                                1.0% [minecraft] net.minecraft.world.level.Level.m_8055_:4040
                                                  1.0% [minecraft] net.minecraft.world.level.Level.m_6325_:3551
                                                    1.0% [minecraft] net.minecraft.world.level.Level.m_6522_:187
                                                      1.0% [minecraft] net.minecraft.server.level.ServerChunkCache.m_7587_:1664
                4.3% [forge] net.minecraftforge.event.ForgeEventFactory.onPostServerTick:950
                  4.3% [forge] net.minecraftforge.eventbus.EventBus.post:296
                    4.3% [forge] net.minecraftforge.eventbus.EventBus.post:308
                      4.3% [forge] net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke:0
                        4.3% [forge] net.minecraftforge.eventbus.ASMEventHandler.invoke:73
                          2.1% [radaraddon] com.yourname.radaraddon.dhground.__DhGroundServer_onServerTick_ServerTickEvent.invoke:0
                            2.1% [radaraddon] com.yourname.radaraddon.dhground.DhGroundServer.onServerTick:700
                3.0% [forge] net.minecraftforge.event.ForgeEventFactory.onPreServerTick:945
                  3.0% [forge] net.minecraftforge.eventbus.EventBus.post:296
                    3.0% [forge] net.minecraftforge.eventbus.EventBus.post:308
                      3.0% [forge] net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke:0
                        3.0% [forge] net.minecraftforge.eventbus.ASMEventHandler.invoke:73
                          2.3% [architectury] dev.architectury.event.forge.__EventHandlerImplCommon_event_ServerTickEvent.invoke:0
                            2.3% [architectury] dev.architectury.event.forge.EventHandlerImplCommon.event:73
                              2.3% [java] jdk.proxy3.$Proxy154.tick:0
                                2.3% [?] com.google.common.reflect.AbstractInvocationHandler.invoke:72
                                  2.3% [architectury] dev.architectury.event.EventFactory$1.handleInvocation:62
                                    2.3% [architectury] dev.architectury.event.EventFactory.invokeMethod:53
                                      2.2% [java] java.lang.invoke.MethodHandle.invokeWithArguments:733
                                        2.1% [java] java.lang.invoke.Invokers$Holder.invokeExact_MT:0
                                          2.1% [java] java.lang.invoke.LambdaForm$MH/0x0000000803884400.invoke:0
                                            2.1% [java] java.lang.invoke.LambdaForm$MH/0x0000000803884800.invoke:0
                                              2.1% [java] java.lang.invoke.LambdaForm$DMH/0x00000008002a4000.invokeInterface:0
                                                2.1% [the_vmod] net.spaceeye.vmod.events.PersistentEvents$$Lambda/0x00000008015c03e0.tick:0
                                                  2.1% [the_vmod] net.spaceeye.vmod.events.PersistentEvents._init_$lambda$0:17
                                                    2.1% [the_vmod] net.spaceeye.vmod.utils.SafeEventEmitter.emit:40
                                                      2.1% [the_vmod] net.spaceeye.vmod.physgun.ServerPhysgunState$$Lambda/0x0000000802c52ce0.invoke:0
                                                        2.1% [the_vmod] net.spaceeye.vmod.physgun.ServerPhysgunState._init_$lambda$8:343
                                                          2.0% [the_vmod] net.spaceeye.vmod.utils.RaycastFunctions.raycast$default:98
                                                            2.0% [the_vmod] net.spaceeye.vmod.utils.RaycastFunctions.raycast:103
                                                              2.0% [the_vmod] net.spaceeye.vmod.utils.RaycastFunctions.raycast:113
                                                              2.0% [the_vmod] net.spaceeye.vmod.utils.RaycastFunctions.clipIncludeShips:178
                                                              2.0% [valkyrienskies] org.valkyrienskies.mod.common.world.RaycastUtilsKt.vanillaClip:241
                                                              2.0% [minecraft] net.minecraft.world.level.BlockGetter.m_151361_:119
                                                              2.0% [valkyrienskies] org.valkyrienskies.mod.common.world.RaycastUtilsKt$$Lambda/0x00000008046503e8.apply:0
                                                              2.0% [valkyrienskies] org.valkyrienskies.mod.common.world.RaycastUtilsKt.vanillaClip$lambda$4:243
                                                              2.0% [minecraft] net.minecraft.world.level.Level.m_8055_:4040
                                                              2.0% [minecraft] net.minecraft.world.level.Level.m_6325_:3551
                                                              2.0% [minecraft] net.minecraft.world.level.Level.m_6522_:187
                                                              2.0% [minecraft] net.minecraft.server.level.ServerChunkCache.m_7587_:1664
                                                              2.0% [minecraft] net.minecraft.server.level.ServerChunkCache.getChunkBlocking:1699
                                                              2.0% [minecraft] net.minecraft.server.level.ServerChunkCache.redirect$zhd000$beforeAwaitChunk:5111
                                                              2.0% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_18701_:141
                                                              1.8% [minecraft] net.minecraft.util.thread.BlockableEventLoop.m_5667_:521
                                                              1.8% [java] java.util.concurrent.locks.LockSupport.parkNanos:269
                                                              1.8% [java] jdk.internal.misc.Unsafe.park:0
                1.0% [minecraft] net.minecraft.server.MinecraftServer.handler$ckm002$postTick:4047
            5.6% [forge] net.minecraftforge.server.ServerLifecycleHooks.handleServerStarted:115
              5.6% [forge] net.minecraftforge.eventbus.EventBus.post:296
                5.6% [forge] net.minecraftforge.eventbus.EventBus.post:315
                  5.6% [forge] net.minecraftforge.eventbus.EventBus$$Lambda/0x0000000800f61d20.invoke:0
                    5.5% [forge] net.minecraftforge.eventbus.ASMEventHandler.invoke:73
                      5.5% [worldedit] com.sk89q.worldedit.forge.__ForgeWorldEdit_serverStarted_ServerStartedEvent.invoke:0
                        5.5% [worldedit] com.sk89q.worldedit.forge.ForgeWorldEdit.serverStarted:257
                          5.4% [worldedit] com.sk89q.worldedit.util.eventbus.EventBus.post:181
                            5.4% [worldedit] com.sk89q.worldedit.util.eventbus.EventBus.dispatch:193
                              5.4% [worldedit] com.sk89q.worldedit.util.eventbus.EventHandler.handleEvent:73
                                5.4% [worldedit] com.sk89q.worldedit.util.eventbus.MethodHandleEventHandler.dispatch:51
                                  5.4% [java] java.lang.invoke.LambdaForm$MH/0x00000008004a3000.invokeExact_MT:0
                                    5.4% [java] java.lang.invoke.LambdaForm$MH/0x000000080362d800.invoke:0
                                      5.4% [java] java.lang.invoke.DirectMethodHandle$Holder.invokeVirtual:0
                                        5.4% [worldedit] com.sk89q.worldedit.extension.platform.PlatformManager.handleNewPlatformReady:344
                                          5.4% [java] java.util.Map.forEach:733
                                            5.4% [worldedit] com.sk89q.worldedit.extension.platform.PlatformManager$$Lambda/0x00000008041eeb40.accept:0
                                              5.4% [worldedit] com.sk89q.worldedit.extension.platform.PlatformManager.lambda$handleNewPlatformReady$0:344
                                                5.4% [?] com.sk89q.worldedit.extension.platform.Capability$4.ready:100
                                                  5.3% [worldedit] com.sk89q.worldedit.world.block.BlockType.getAllStates:175
                                                    5.3% [worldedit] com.sk89q.worldedit.world.block.BlockType.getBlockStatesMap:91
                                                      5.3% [worldedit] com.sk89q.worldedit.util.concurrency.LazyReference.getValue:68
                                                        5.3% [worldedit] com.sk89q.worldedit.world.block.BlockType$$Lambda/0x00000008041dcea0.get:0
                                                          5.3% [worldedit] com.sk89q.worldedit.world.block.BlockType.lambda$new$3:61
                                                            5.3% [worldedit] com.sk89q.worldedit.world.block.BlockState.generateStateMap:103
                                                              5.1% [worldedit] com.sk89q.worldedit.world.block.BlockState.populate:147
                                                              4.3% [?] com.google.common.collect.JdkBackedImmutableMap.get:105
                                                              4.3% [java] java.util.HashMap.get:564
                                                              4.3% [java] java.util.HashMap.getNode:582
                                                              4.1% [java] java.util.HashMap$TreeNode.getTreeNode:2048
                                                              4.1% [java] java.util.HashMap$TreeNode.find:2026
                                                              3.9% [java] java.util.HashMap$TreeNode.find:2026
                                                              3.5% [java] java.util.HashMap$TreeNode.find:2026
                                                              2.6% [java] java.util.HashMap$TreeNode.find:2026
                                                              1.6% [java] java.util.HashMap$TreeNode.find:2026
                                                              1.0% [?] com.google.common.collect.ImmutableMap.equals:1170
                                                              1.0% [?] com.google.common.collect.Maps.equalsImpl:3983
            2.6% [minecraft] net.minecraft.client.server.IntegratedServer.m_7038_:67
              2.0% [minecraft] net.minecraft.server.MinecraftServer.m_130006_:310
                1.6% [minecraft] net.minecraft.server.MinecraftServer.m_129815_:337
                  1.4% [minecraft] net.minecraft.server.MinecraftServer.handler$ckm000$postCreateLevels:3941
                    1.3% [minecraft] net.minecraft.server.MinecraftServer.wrapOperation$epm000$modify1:8874
                      1.3% [vs_addition] io.github.xiewuzhiying.vs_addition.context.VSAdditionMassDatapackResolver.registerAllBlockStates:430
                        1.2% [minecraft] net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase.m_280296_:539
                          1.2% [minecraft] net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase.redirect$zdb000$genCacheBeforeCheckingSolid:1574
                            1.2% [minecraft] net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase.mfix$generateCache:1506
                              1.2% [minecraft] net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase.m_60611_:519
                                1.1% [minecraft] net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache.<init>:931
```
