package com.verr1.taov.foundation.schematic;

import com.verr1.controlcraft.utils.MathUtils;
import java.util.ArrayDeque;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3i;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;

public abstract class SchematicRoutine {
   protected final AABBi currentOffsetBounds = new AABBi();
   protected final ArrayDeque<Pair<BlockPos, TaovSchematic.BlockItemResult>> currentAccessQueue = new ArrayDeque<>();
   protected final SchematicContext context;

   public SchematicRoutine(SchematicContext context) {
      this.context = context;
   }

   protected void updateBounds() {
      ServerShip ship = this.context.ship();
      if (ship != null) {
         AABBic aabb = ship.getShipAABB();
         if (aabb != null) {
            AABBic offsetAABB = MathUtils.offset(
               aabb,
               new Vector3i(-this.context.currentCenter().m_123341_(), -this.context.currentCenter().m_123342_(), -this.context.currentCenter().m_123343_())
            );
            this.currentOffsetBounds.set(offsetAABB);
         }
      }
   }

   protected void updateQueue() {
      this.currentAccessQueue
         .addAll(this.context.schematic().blocksWithFilter(p -> this.filter(this.context.toWorld((BlockPos)p.getFirst()), (BlockState)p.getSecond())));
   }

   protected void enqueue(BlockPos worldPosition) {
      TaovSchematic.BlockItemResult bir = this.context.schematic().get(this.context.toOffset(worldPosition));
      this.currentAccessQueue.addLast(new Pair(this.context.toOffset(worldPosition), bir));
   }

   protected abstract boolean filter(BlockPos var1, @NotNull BlockState var2);

   protected abstract void accept(ServerLevel var1, BlockPos var2, @NotNull BlockState var3, @Nullable CompoundTag var4, SchematicContext.RoutineCallback var5);

   public void reset() {
      this.currentAccessQueue.clear();
      this.updateBounds();
      this.updateQueue();
   }

   public RoutineStatus resume(int count) {
      if (!this.context.isValid()) {
         return RoutineStatus.INVALID;
      } else {
         while (count > 0 && !this.currentAccessQueue.isEmpty()) {
            Pair<BlockPos, TaovSchematic.BlockItemResult> access = this.currentAccessQueue.poll();
            BlockPos offsetPos = (BlockPos)access.getFirst();
            TaovSchematic.BlockItemResult bir = (TaovSchematic.BlockItemResult)access.getSecond();
            BlockPos worldPos = this.context.toWorld(offsetPos);
            BlockState originalState = bir.state();
            CompoundTag beTag = bir.tag();
            if (originalState != null) {
               SchematicContext.RoutineCallback callback = new SchematicContext.RoutineCallback();
               this.accept(this.context.currentLevel(), worldPos, originalState, beTag, callback);
               switch (callback.action) {
                  case ABORT:
                     return RoutineStatus.ABORTED;
                  case CONTINUE:
                     count--;
                  case SKIP:
               }
            }
         }

         return this.currentAccessQueue.isEmpty() ? RoutineStatus.FINISHED : RoutineStatus.SUCCESS;
      }
   }
}
