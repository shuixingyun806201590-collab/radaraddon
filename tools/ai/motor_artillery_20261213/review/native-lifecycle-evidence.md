# 独立审查：实体生命周期 API 证据

以下是本机实际 Minecraft 1.20.1 Mojmap jar 和 Forge 47.2 jar 的 `javap` 输出摘录。完整类输出仅为中间资料，交付保留有关方法。Minecraft jar 为 vanilla Mojmap，并非完整 Forge patched 运行包；这组证据用于审查底层索引/加载状态与默认传送顺序，不声称运行了 edited CBC 或原机整合包。

## 可复核输入

- `/workspace/scratch/6437c2debb1a/weather-vis3-runtime/client-mojmap-1.20.1.jar`
  SHA256 `5dc6eda896a45300ba92ea90d0da894c82f389be11967590da79374b682a05b0`
- `/workspace/scratch/20230d39fc63/validation-runtime/forge-universal.jar`
  SHA256 `0d946979dfb4095df826709dc5169ae1066d61006dc49cceec6ce61119dda693`

工具：`/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2/bin/javap`。命令形式：`javap -classpath <实际 Minecraft/Forge classpath> -p -c <下列类名>`；`IForgeEntity` 使用 `-p`。完整 classpath 见相邻 `api-evidence/api-command.json`，此处读取原始 MC jar 而非 API overlay。

## 审查解释

- UUID 可见索引为空不能独立证明弹体终结；`areEntitiesLoaded` 为 LOADED 也不能独立证明该区块的实体可见。实现因此要求实体 ticking 区块里的连续缺失证据。
- EntityJoinLevelEvent 的候选对象可能尚未最终被接纳；已回调但未 admission 的引用不能永久视为活弹。实现使用真实 `IForgeEntity.isAddedToWorld()`，对取消候选继续走缺失确认。
- 默认维度传送先接纳目标维度的同 UUID 新实例，再移除源实例（字节码 141 / 159）。旧实例 leave 不得把账本写回旧维度，或清掉新实例占位。修复检查已被接纳的新引用的身份。
- 这些具体时序分别由行为台架的 `hiddenAndCancelledJoin` 和 `teleportRealOrder` 执行；台架边界与原机未运行状态见 `tests/README.md`。

## ServerLevel UUID 查询入口

```text
  public net.minecraft.world.entity.Entity getEntity(java.util.UUID);
    Code:
       0: aload_0
       1: invokevirtual #1571               // Method getEntities:()Lnet/minecraft/world/level/entity/LevelEntityGetter;
       4: aload_1
       5: invokeinterface #1641,  2         // InterfaceMethod net/minecraft/world/level/entity/LevelEntityGetter.get:(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;
      10: checkcast     #59                 // class net/minecraft/world/entity/Entity
      13: areturn
```

## UUID 查询仅依赖 visibleEntities

```text
  public T get(java.util.UUID);
    Code:
       0: aload_0
       1: getfield      #22                 // Field visibleEntities:Lnet/minecraft/world/level/entity/EntityLookup;
       4: aload_1
       5: invokevirtual #43                 // Method net/minecraft/world/level/entity/EntityLookup.getEntity:(Ljava/util/UUID;)Lnet/minecraft/world/level/entity/EntityAccess;
       8: areturn
```

## LOADED 仅为实体磁盘加载状态

```text
  public boolean areEntitiesLoaded(long);
    Code:
       0: aload_0
       1: getfield      #85                 // Field chunkLoadStatuses:Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;
       4: lload_1
       5: invokeinterface #356,  3          // InterfaceMethod it/unimi/dsi/fastutil/longs/Long2ObjectMap.get:(J)Ljava/lang/Object;
      10: getstatic     #397                // Field net/minecraft/world/level/entity/PersistentEntitySectionManager$ChunkLoadStatus.LOADED:Lnet/minecraft/world/level/entity/PersistentEntitySectionManager$ChunkLoadStatus;
      13: if_acmpne     20
      16: iconst_1
      17: goto          21
      20: iconst_0
      21: ireturn
```

## 读取完实体后才写 LOADED

```text
  private void processPendingLoads();
    Code:
       0: aload_0
       1: getfield      #98                 // Field loadingInbox:Ljava/util/Queue;
       4: invokeinterface #502,  1          // InterfaceMethod java/util/Queue.poll:()Ljava/lang/Object;
       9: checkcast     #399                // class net/minecraft/world/level/entity/ChunkEntities
      12: dup
      13: astore_1
      14: ifnull        55
      17: aload_1
      18: invokevirtual #506                // Method net/minecraft/world/level/entity/ChunkEntities.getEntities:()Ljava/util/stream/Stream;
      21: aload_0
      22: invokedynamic #511,  0            // InvokeDynamic #8:accept:(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;)Ljava/util/function/Consumer;
      27: invokeinterface #279,  2          // InterfaceMethod java/util/stream/Stream.forEach:(Ljava/util/function/Consumer;)V
      32: aload_0
      33: getfield      #85                 // Field chunkLoadStatuses:Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;
      36: aload_1
      37: invokevirtual #515                // Method net/minecraft/world/level/entity/ChunkEntities.getPos:()Lnet/minecraft/world/level/ChunkPos;
      40: invokevirtual #322                // Method net/minecraft/world/level/ChunkPos.toLong:()J
      43: getstatic     #397                // Field net/minecraft/world/level/entity/PersistentEntitySectionManager$ChunkLoadStatus.LOADED:Lnet/minecraft/world/level/entity/PersistentEntitySectionManager$ChunkLoadStatus;
      46: invokeinterface #334,  4          // InterfaceMethod it/unimi/dsi/fastutil/longs/Long2ObjectMap.put:(JLjava/lang/Object;)Ljava/lang/Object;
      51: pop
      52: goto          0
      55: return
```

## 本 tick 内先处理加载再处理卸载

```text
  public void tick();
    Code:
       0: aload_0
       1: invokevirtual #520                // Method processPendingLoads:()V
       4: aload_0
       5: invokevirtual #522                // Method processUnloads:()V
       8: return
```

## 卸载完清除 LOADED 状态

```text
  private boolean processChunkUnload(long);
    Code:
       0: aload_0
       1: lload_1
       2: aload_0
       3: invokedynamic #466,  0            // InvokeDynamic #6:accept:(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;)Ljava/util/function/Consumer;
       8: invokevirtual #468                // Method storeChunkSections:(JLjava/util/function/Consumer;)Z
      11: istore_3
      12: iload_3
      13: ifne          18
      16: iconst_0
      17: ireturn
      18: aload_0
      19: getfield      #85                 // Field chunkLoadStatuses:Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;
      22: lload_1
      23: invokeinterface #325,  3          // InterfaceMethod it/unimi/dsi/fastutil/longs/Long2ObjectMap.remove:(J)Ljava/lang/Object;
      28: pop
      29: iconst_1
      30: ireturn
```

## 可访问时才开始追踪

```text
  private boolean addEntity(T, boolean);
    Code:
       0: aload_0
       1: aload_1
       2: invokevirtual #194                // Method addEntityUuid:(Lnet/minecraft/world/level/entity/EntityAccess;)Z
       5: ifne          10
       8: iconst_0
       9: ireturn
      10: aload_1
      11: invokeinterface #198,  1          // InterfaceMethod net/minecraft/world/level/entity/EntityAccess.blockPosition:()Lnet/minecraft/core/BlockPos;
      16: invokestatic  #204                // Method net/minecraft/core/SectionPos.asLong:(Lnet/minecraft/core/BlockPos;)J
      19: lstore_3
      20: aload_0
      21: getfield      #110                // Field sectionStorage:Lnet/minecraft/world/level/entity/EntitySectionStorage;
      24: lload_3
      25: invokevirtual #208                // Method net/minecraft/world/level/entity/EntitySectionStorage.getOrCreateSection:(J)Lnet/minecraft/world/level/entity/EntitySection;
      28: astore        5
      30: aload         5
      32: aload_1
      33: invokevirtual #211                // Method net/minecraft/world/level/entity/EntitySection.add:(Lnet/minecraft/world/level/entity/EntityAccess;)V
      36: aload_1
      37: new           #10                 // class net/minecraft/world/level/entity/PersistentEntitySectionManager$Callback
      40: dup
      41: aload_0
      42: aload_1
      43: lload_3
      44: aload         5
      46: invokespecial #214                // Method net/minecraft/world/level/entity/PersistentEntitySectionManager$Callback."<init>":(Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;Lnet/minecraft/world/level/entity/EntityAccess;JLnet/minecraft/world/level/entity/EntitySection;)V
      49: invokeinterface #218,  2          // InterfaceMethod net/minecraft/world/level/entity/EntityAccess.setLevelCallback:(Lnet/minecraft/world/level/entity/EntityInLevelCallback;)V
      54: iload_2
      55: ifne          68
      58: aload_0
      59: getfield      #126                // Field callbacks:Lnet/minecraft/world/level/entity/LevelCallback;
      62: aload_1
      63: invokeinterface #223,  2          // InterfaceMethod net/minecraft/world/level/entity/LevelCallback.onCreated:(Ljava/lang/Object;)V
      68: aload_1
      69: aload         5
      71: invokevirtual #227                // Method net/minecraft/world/level/entity/EntitySection.getStatus:()Lnet/minecraft/world/level/entity/Visibility;
      74: invokestatic  #231                // Method getEffectiveStatus:(Lnet/minecraft/world/level/entity/EntityAccess;Lnet/minecraft/world/level/entity/Visibility;)Lnet/minecraft/world/level/entity/Visibility;
      77: astore        6
      79: aload         6
      81: invokevirtual #234                // Method net/minecraft/world/level/entity/Visibility.isAccessible:()Z
      84: ifeq          92
      87: aload_0
      88: aload_1
      89: invokevirtual #237                // Method startTracking:(Lnet/minecraft/world/level/entity/EntityAccess;)V
      92: aload         6
      94: invokevirtual #240                // Method net/minecraft/world/level/entity/Visibility.isTicking:()Z
      97: ifeq          105
     100: aload_0
     101: aload_1
     102: invokevirtual #243                // Method startTicking:(Lnet/minecraft/world/level/entity/EntityAccess;)V
     105: iconst_1
     106: ireturn
```

## 实体 ticking 检查是区块可见性检查

```text
  public boolean isPositionEntityTicking(net.minecraft.core.BlockPos);
    Code:
       0: aload_0
       1: getfield      #329                // Field entityManager:Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;
       4: aload_1
       5: invokevirtual #2749               // Method net/minecraft/world/level/entity/PersistentEntitySectionManager.canPositionTick:(Lnet/minecraft/core/BlockPos;)Z
       8: ifeq          35
      11: aload_0
      12: getfield      #370                // Field chunkSource:Lnet/minecraft/server/level/ServerChunkCache;
      15: getfield      #807                // Field net/minecraft/server/level/ServerChunkCache.chunkMap:Lnet/minecraft/server/level/ChunkMap;
      18: invokevirtual #813                // Method net/minecraft/server/level/ChunkMap.getDistanceManager:()Lnet/minecraft/server/level/DistanceManager;
      21: aload_1
      22: invokestatic  #2753               // Method net/minecraft/world/level/ChunkPos.asLong:(Lnet/minecraft/core/BlockPos;)J
      25: invokevirtual #2756               // Method net/minecraft/server/level/DistanceManager.inEntityTickingRange:(J)Z
      28: ifeq          35
      31: iconst_1
      32: goto          36
      35: iconst_0
      36: ireturn
```

## 原生维度传送先 addDuringTeleport 再 removeAfterChangingDimensions

```text
public net.minecraft.world.entity.Entity changeDimension(net.minecraft.server.level.ServerLevel);
    Code:
       0: aload_0
       1: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
       4: instanceof    #2568               // class net/minecraft/server/level/ServerLevel
       7: ifeq          17
      10: aload_0
      11: invokevirtual #771                // Method isRemoved:()Z
      14: ifeq          19
      17: aconst_null
      18: areturn
      19: aload_0
      20: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
      23: invokevirtual #756                // Method net/minecraft/world/level/Level.getProfiler:()Lnet/minecraft/util/profiling/ProfilerFiller;
      26: ldc_w         #2897               // String changeDimension
      29: invokeinterface #764,  2          // InterfaceMethod net/minecraft/util/profiling/ProfilerFiller.push:(Ljava/lang/String;)V
      34: aload_0
      35: invokevirtual #2899               // Method unRide:()V
      38: aload_0
      39: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
      42: invokevirtual #756                // Method net/minecraft/world/level/Level.getProfiler:()Lnet/minecraft/util/profiling/ProfilerFiller;
      45: ldc_w         #2901               // String reposition
      48: invokeinterface #764,  2          // InterfaceMethod net/minecraft/util/profiling/ProfilerFiller.push:(Ljava/lang/String;)V
      53: aload_0
      54: aload_1
      55: invokevirtual #2905               // Method findDimensionEntryPoint:(Lnet/minecraft/server/level/ServerLevel;)Lnet/minecraft/world/level/portal/PortalInfo;
      58: astore_2
      59: aload_2
      60: ifnonnull     65
      63: aconst_null
      64: areturn
      65: aload_0
      66: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
      69: invokevirtual #756                // Method net/minecraft/world/level/Level.getProfiler:()Lnet/minecraft/util/profiling/ProfilerFiller;
      72: ldc_w         #2909               // String reloading
      75: invokeinterface #2912,  2         // InterfaceMethod net/minecraft/util/profiling/ProfilerFiller.popPush:(Ljava/lang/String;)V
      80: aload_0
      81: invokevirtual #1628               // Method getType:()Lnet/minecraft/world/entity/EntityType;
      84: aload_1
      85: invokevirtual #2915               // Method net/minecraft/world/entity/EntityType.create:(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;
      88: astore_3
      89: aload_3
      90: ifnull        158
      93: aload_3
      94: aload_0
      95: invokevirtual #2917               // Method restoreFrom:(Lnet/minecraft/world/entity/Entity;)V
      98: aload_3
      99: aload_2
     100: getfield      #2920               // Field net/minecraft/world/level/portal/PortalInfo.pos:Lnet/minecraft/world/phys/Vec3;
     103: getfield      #717                // Field net/minecraft/world/phys/Vec3.x:D
     106: aload_2
     107: getfield      #2920               // Field net/minecraft/world/level/portal/PortalInfo.pos:Lnet/minecraft/world/phys/Vec3;
     110: getfield      #719                // Field net/minecraft/world/phys/Vec3.y:D
     113: aload_2
     114: getfield      #2920               // Field net/minecraft/world/level/portal/PortalInfo.pos:Lnet/minecraft/world/phys/Vec3;
     117: getfield      #721                // Field net/minecraft/world/phys/Vec3.z:D
     120: aload_2
     121: getfield      #2922               // Field net/minecraft/world/level/portal/PortalInfo.yRot:F
     124: aload_3
     125: invokevirtual #728                // Method getXRot:()F
     128: invokevirtual #1886               // Method moveTo:(DDDFF)V
     131: aload_3
     132: aload_2
     133: getfield      #2925               // Field net/minecraft/world/level/portal/PortalInfo.speed:Lnet/minecraft/world/phys/Vec3;
     136: invokevirtual #1003               // Method setDeltaMovement:(Lnet/minecraft/world/phys/Vec3;)V
     139: aload_1
     140: aload_3
     141: invokevirtual #2928               // Method net/minecraft/server/level/ServerLevel.addDuringTeleport:(Lnet/minecraft/world/entity/Entity;)V
     144: aload_1
     145: invokevirtual #2929               // Method net/minecraft/server/level/ServerLevel.dimension:()Lnet/minecraft/resources/ResourceKey;
     148: getstatic     #2932               // Field net/minecraft/world/level/Level.END:Lnet/minecraft/resources/ResourceKey;
     151: if_acmpne     158
     154: aload_1
     155: invokestatic  #2936               // Method net/minecraft/server/level/ServerLevel.makeObsidianPlatform:(Lnet/minecraft/server/level/ServerLevel;)V
     158: aload_0
     159: invokevirtual #2939               // Method removeAfterChangingDimensions:()V
     162: aload_0
     163: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
     166: invokevirtual #756                // Method net/minecraft/world/level/Level.getProfiler:()Lnet/minecraft/util/profiling/ProfilerFiller;
     169: invokeinterface #854,  1          // InterfaceMethod net/minecraft/util/profiling/ProfilerFiller.pop:()V
     174: aload_0
     175: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
     178: checkcast     #2568               // class net/minecraft/server/level/ServerLevel
     181: invokevirtual #2942               // Method net/minecraft/server/level/ServerLevel.resetEmptyTime:()V
     184: aload_1
     185: invokevirtual #2942               // Method net/minecraft/server/level/ServerLevel.resetEmptyTime:()V
     188: aload_0
     189: invokevirtual #495                // Method level:()Lnet/minecraft/world/level/Level;
     192: invokevirtual #756                // Method net/minecraft/world/level/Level.getProfiler:()Lnet/minecraft/util/profiling/ProfilerFiller;
     195: invokeinterface #854,  1          // InterfaceMethod net/minecraft/util/profiling/ProfilerFiller.pop:()V
     200: aload_3
     201: areturn
```

## 真实 Forge IForgeEntity 声明

```text
  public abstract net.minecraft.nbt.CompoundTag getPersistentData();
  public abstract boolean isAddedToWorld();
  public abstract void onAddedToWorld();
  public abstract void onRemovedFromWorld();
```
