package com.verr1.taov.blocks.schematic_cannon;

import com.verr1.controlcraft.utils.DebugUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.schematic.RoutineCallbackAction;
import com.verr1.taov.foundation.schematic.RoutineStatus;
import com.verr1.taov.foundation.schematic.SchematicContext;
import com.verr1.taov.foundation.schematic.SchematicRoutine;
import com.verr1.taov.foundation.schematic.TaovSchematic;
import com.verr1.taov.util.VariableTicker;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SchematicCannonBlockEntity extends TaovBlockEntityBase {
   private SchematicCannonBlockEntity.ReplaceAirRoutine currentRoutine = null;
   private int cooldownTicks = 5;
   private int repairBatch = 1;
   private final VariableTicker schematicWorker = new VariableTicker(this::scheduleRoutine);

   public SchematicCannonBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::cooldownTicks, this::setCooldownTicks, TaovNetKeys.REPAIR_CD);
      this.registerInt(this::repairBatch, this::setRepairBatch, TaovNetKeys.REPAIR_BATCH);
      this.panel().registerUnit(TaovNetKeys.START_ROUTINE, this::startRoutine);
   }

   @Nullable
   public TaovSchematic getCurrentSchematic() {
      AtomicReference<TaovSchematic> schematicRef = new AtomicReference<>(null);
      this.playerNetwork().ifPresent(n -> n.forAnyObject(SchematicAnchorBlockEntity.class, be -> schematicRef.set(be.loadSchematic())));
      return schematicRef.get();
   }

   public int repairBatch() {
      return this.repairBatch;
   }

   public void setRepairBatch(int repairBatch) {
      this.repairBatch = repairBatch;
   }

   public int cooldownTicks() {
      return this.cooldownTicks;
   }

   public void setCooldownTicks(int cooldownTicks) {
      this.cooldownTicks = cooldownTicks;
   }

   public void startRoutine() {
      TaovSchematic currentSchematic = this.getCurrentSchematic();
      if (currentSchematic != null) {
         SchematicContext context = new SchematicContext(currentSchematic, this.m_58899_(), this.level());
         this.currentRoutine = new SchematicCannonBlockEntity.ReplaceAirRoutine(context);
         this.currentRoutine.reset();
      }
   }

   public void scheduleRoutine(VariableTicker.TickCallback callback) {
      if (this.currentRoutine != null) {
         RoutineStatus status = this.currentRoutine.resume(this.repairBatch);
         if (status != RoutineStatus.SUCCESS) {
            TaovMod.LOGGER.info("Schematic routine : {}", status);
            this.currentRoutine = null;
         }

         callback.setCooldownTicks(this.cooldownTicks);
      }
   }

   public void tickServer() {
      super.tickServer();
      this.schematicWorker.tick();
   }

   public static class ReplaceAirRoutine extends SchematicRoutine {
      public ReplaceAirRoutine(SchematicContext context) {
         super(context);
      }

      @Override
      protected boolean filter(BlockPos worldPosition, @NotNull BlockState original) {
         return this.context.currentLevel().m_8055_(worldPosition).m_60795_();
      }

      @Override
      protected void accept(
         ServerLevel level, BlockPos position, @NotNull BlockState originalState, @Nullable CompoundTag beTag, SchematicContext.RoutineCallback callback
      ) {
         callback.setAction(RoutineCallbackAction.CONTINUE);
         if (level.m_8055_(position).m_60795_()) {
            level.m_7731_(position, originalState, 3);
            BlockEntity be = level.m_7702_(position);
            if (be != null && beTag != null) {
               try {
                  be.m_142466_(beTag);
               } catch (Exception var8) {
                  TaovMod.LOGGER.warn("Failed to load BE tag for schematic at position {}: {}", position, var8.getMessage());
                  TaovMod.LOGGER.warn("{}", DebugUtils.stackTrace(var8));
               }
            }
         }
      }
   }
}
