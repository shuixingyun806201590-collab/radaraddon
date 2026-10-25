package com.verr1.taov.blocks.schematic_cannon;

import com.simibubi.create.AllSoundEvents;
import com.verr1.controlcraft.utils.DebugUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.IWorkPos;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorBlockEntity;
import com.verr1.taov.compact.copycat.CopycatCompact;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.schematic.RoutineCallbackAction;
import com.verr1.taov.foundation.schematic.RoutineStatus;
import com.verr1.taov.foundation.schematic.SchematicContext;
import com.verr1.taov.foundation.schematic.SchematicRoutine;
import com.verr1.taov.foundation.schematic.TaovSchematic;
import com.verr1.taov.index.TaovTags;
import com.verr1.taov.items.welder.WelderRule;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SchematicCannonBlockEntity extends TaovBlockEntityBase implements IWorkPos {
   private SchematicCannonBlockEntity.ReplaceAirRoutine currentRoutine = null;
   private SchematicCannonBlockEntity.ManualReplaceAirRoutine currentManualRoutine = null;
   private int cooldownTicks = 5;
   private int repairBatch = 1;
   private final VariableTicker schematicWorker = new VariableTicker(this::scheduleRoutine);
   public List<BlockPos> workerPos = new ArrayList<>();

   public SchematicCannonBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::cooldownTicks, this::setCooldownTicks, TaovNetKeys.REPAIR_CD);
      this.registerInt(this::repairBatch, this::setRepairBatch, TaovNetKeys.REPAIR_BATCH);
      this.panel().registerUnit(TaovNetKeys.START_ROUTINE, this::startRoutine);
      this.registerSynchronizable(this::getWorkPos, this::setWorkPos, SerializeUtils.ofList(SerializeUtils.BLOCK_POS), TaovNetKeys.WORKPOS_LIST);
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
         SchematicContext context = new SchematicContext(currentSchematic, currentSchematic.center(), this.level());
         this.currentRoutine = new SchematicCannonBlockEntity.ReplaceAirRoutine(context);
         this.currentRoutine.reset();
      }
   }

   public void scheduleRoutine(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(60);
      if (this.currentManualRoutine != null) {
         int cooldown = 0;
         int workers = 0;
         BlockPos selfPos = this.m_58899_();

         for (BlockPos pos : this.workerPos) {
            if (selfPos.m_123333_(pos) <= 64) {
               AABB box = this.getAABBofPos(pos);
               List<BaseCrewNpc> crews = this.level().m_45976_(BaseCrewNpc.class, box);
               if (!crews.isEmpty()) {
                  BaseCrewNpc crew = crews.get(0);
                  if (!crew.crewProperties.profession.equals(CrewProfession.MECHANIC)) {
                     continue;
                  }

                  if (!crew.isWorking) {
                     crew.isWorking = true;
                     crew.workPos = pos;
                  }

                  if (!pos.equals(crew.workPos)) {
                     continue;
                  }

                  workers++;
                  cooldown += (int)((125.0 - TaovCrewUtils.getEvaluatedWorkLevel(crew.crewProperties)) * 1.1);
               }

               if (workers >= 5) {
                  break;
               }
            }
         }

         if (workers > 0) {
            this.repairNextBlock(workers);
            this.level().m_5594_(null, this.m_58899_(), AllSoundEvents.SCHEMATICANNON_LAUNCH_BLOCK.getMainEvent(), SoundSource.NEUTRAL, 2.0F, 1.0F);
         } else {
            this.currentManualRoutine = null;
         }

         cooldown = Math.max(cooldown / Math.max(workers, 1), 30);
         callback.setCooldownTicks(cooldown);
      }
   }

   public void startManualRoutine() {
      TaovSchematic currentSchematic = this.getCurrentSchematic();
      if (currentSchematic != null) {
         SchematicContext context = new SchematicContext(currentSchematic, currentSchematic.center(), this.level());
         this.currentManualRoutine = new SchematicCannonBlockEntity.ManualReplaceAirRoutine(context);
         this.currentManualRoutine.reset();
      }
   }

   public void repairNextBlock(int blocks) {
      if (this.currentManualRoutine != null) {
         Optional<IItemHandler> invOpt = this.getAdjacentInventory();
         if (invOpt.isEmpty()) {
            this.currentManualRoutine = null;
         } else {
            this.currentManualRoutine.setCurrentInv(invOpt.get());
            RoutineStatus status = this.currentManualRoutine.resume(blocks);
            if (status == RoutineStatus.FINISHED || status == RoutineStatus.INVALID) {
               this.currentManualRoutine = null;
            }
         }
      }
   }

   public Optional<IItemHandler> getAdjacentInventory() {
      List<IItemHandler> handlers = new ArrayList<>();

      for (Direction direction : Direction.values()) {
         BlockPos neighbor = this.m_58899_().m_121945_(direction);
         BlockEntity be = this.level().m_7702_(neighbor);
         if (be != null) {
            be.getCapability(ForgeCapabilities.ITEM_HANDLER, direction.m_122424_()).resolve().ifPresent(handlers::add);
         }
      }

      return handlers.isEmpty() ? Optional.empty() : Optional.of(handlers.get(0));
   }

   public void tickServer() {
      super.tickServer();
      this.schematicWorker.tick();
   }

   public List<BlockPos> getWorkPos() {
      return this.workerPos;
   }

   public void setWorkPos(List<BlockPos> workPos) {
      this.workerPos = workPos;
   }

   @Override
   public List<BlockPos> getAllWorkPos() {
      return this.getWorkPos();
   }

   @Override
   public void setAllWorkPos(List<BlockPos> allWorkPos) {
      this.workerPos = allWorkPos;
   }

   public static class ManualReplaceAirRoutine extends SchematicRoutine {
      @Nullable
      private IItemHandler currentInv = null;

      public ManualReplaceAirRoutine(SchematicContext context) {
         super(context);
      }

      public void setCurrentInv(@Nullable IItemHandler inv) {
         this.currentInv = inv;
      }

      @Override
      protected boolean filter(BlockPos worldPosition, @NotNull BlockState original) {
         return this.context.currentLevel().m_8055_(worldPosition).m_60795_() && !WelderRule.isUnweldable(original);
      }

      @Override
      public RoutineStatus resume(int count) {
         if (!this.context.isValid()) {
            return RoutineStatus.INVALID;
         } else {
            List<Pair<BlockPos, TaovSchematic.BlockItemResult>> deferred = new ArrayList<>();

            while (count > 0 && !this.currentAccessQueue.isEmpty()) {
               Pair<BlockPos, TaovSchematic.BlockItemResult> access = this.currentAccessQueue.poll();
               BlockPos worldPos = this.context.toWorld((BlockPos)access.getFirst());
               BlockState originalState = ((TaovSchematic.BlockItemResult)access.getSecond()).state();
               CompoundTag beTag = ((TaovSchematic.BlockItemResult)access.getSecond()).tag();
               if (this.context.currentLevel().m_8055_(worldPos).m_60795_()) {
                  SchematicContext.RoutineCallback callback = new SchematicContext.RoutineCallback();
                  this.accept(this.context.currentLevel(), worldPos, originalState, beTag, callback);
                  switch (callback.getAction()) {
                     case ABORT:
                        this.currentAccessQueue.addAll(deferred);
                        return RoutineStatus.ABORTED;
                     case CONTINUE:
                        count--;
                     case SKIP:
                  }
               }
            }

            this.currentAccessQueue.addAll(deferred);
            return this.currentAccessQueue.isEmpty() ? RoutineStatus.FINISHED : RoutineStatus.SUCCESS;
         }
      }

      @Override
      protected void accept(
         ServerLevel level, BlockPos position, @NotNull BlockState originalState, @Nullable CompoundTag beTag, SchematicContext.RoutineCallback callback
      ) {
         if (this.currentInv != null && WelderRule.doConsume(originalState, beTag, this.currentInv)) {
            level.m_7731_(position, originalState, 3);
            if (beTag != null && (originalState.m_204336_(TaovTags.TaovBlockTags.REPAIR_NBT) || CopycatCompact.isCopycat(originalState))) {
               BlockEntity be = level.m_7702_(position);
               if (be != null) {
                  be.m_142466_(beTag);
               }
            }

            callback.setAction(RoutineCallbackAction.CONTINUE);
         } else {
            callback.setAction(RoutineCallbackAction.SKIP);
         }
      }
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
