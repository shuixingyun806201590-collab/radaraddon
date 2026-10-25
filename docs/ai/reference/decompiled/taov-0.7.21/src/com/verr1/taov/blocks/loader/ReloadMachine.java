package com.verr1.taov.blocks.loader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

public final class ReloadMachine {
   private static final BlockPos NO_POS = BlockPos.f_121853_;
   private boolean running = false;
   private ReloadTransferState transferState = ReloadTransferState.IDLE;
   private BlockPos currentSourcePos = NO_POS;
   private BlockPos currentDestinationPos = NO_POS;
   private int idleCooldown = 0;
   private int nextSourceIndex = 0;
   private int nextDestinationIndex = 0;
   private int currentSourceOffsetIndex = -1;
   private int currentDestinationOffsetIndex = -1;
   private final Map<BlockPos, Integer> sourceCooldowns = new HashMap<>();
   private final Map<BlockPos, Integer> destinationCooldowns = new HashMap<>();
   private List<ReloadMachine.DestinationCandidate> pendingDestinations = new ArrayList<>();
   private int pendingDestinationCursor = 0;
   private ItemStack inFlightStack = ItemStack.f_41583_;
   private ItemStack remainderStack = ItemStack.f_41583_;
   private int cooldownTicks = 0;
   private ReloadTransferState postReturnState = ReloadTransferState.COMPLETE;

   public void tick(ReloadMachineInput input, ReloadMachineContext context) {
      this.tickCooldowns();
      if (this.running) {
         this.stepStateMachine(input, context);
      } else if (this.idleCooldown > 0) {
         this.idleCooldown--;
      } else if (!input.sourcePositions().isEmpty() && !input.destinationPositions().isEmpty()) {
         this.beginCycle(this.buildDestinationCandidates(input), input);
      } else {
         this.armIdleCooldown(input);
      }
   }

   public void interrupt() {
      if (!this.running) {
         this.idleCooldown = 0;
      } else {
         this.transferState = ReloadTransferState.FAILED;
      }
   }

   public ReloadMachineSnapshot snapshot() {
      return new ReloadMachineSnapshot(this.running, this.transferState, this.currentSourcePos, this.currentDestinationPos);
   }

   private List<ReloadMachine.DestinationCandidate> buildDestinationCandidates(ReloadMachineInput input) {
      List<ReloadMachine.DestinationCandidate> candidates = new ArrayList<>();
      int size = input.destinationPositions().size();
      int baseIndex = input.destinationMode() == ReloaderMode.FIXED ? wrapIndex(this.nextDestinationIndex, size) : 0;

      for (int i = 0; i < size; i++) {
         int idx = (baseIndex + i) % size;
         BlockPos pos = input.destinationPositions().get(idx);
         candidates.add(new ReloadMachine.DestinationCandidate(pos, idx));
      }

      return candidates;
   }

   private void beginCycle(List<ReloadMachine.DestinationCandidate> candidates, ReloadMachineInput input) {
      if (candidates.isEmpty()) {
         this.armIdleCooldown(input);
      } else {
         this.pendingDestinations = new ArrayList<>(candidates);
         this.pendingDestinationCursor = 0;
         this.currentSourceOffsetIndex = -1;
         this.currentDestinationOffsetIndex = -1;
         this.inFlightStack = ItemStack.f_41583_;
         this.remainderStack = ItemStack.f_41583_;
         this.postReturnState = ReloadTransferState.COMPLETE;
         this.currentSourcePos = NO_POS;
         this.currentDestinationPos = NO_POS;
         this.running = true;
         this.transferState = ReloadTransferState.ACQUIRE_DESTINATION;
      }
   }

   private void stepStateMachine(ReloadMachineInput input, ReloadMachineContext context) {
      switch (this.transferState) {
         case IDLE:
            this.finishCycle(false, input);
            break;
         case ACQUIRE_DESTINATION:
            this.stepAcquireDestination(context);
            break;
         case ACQUIRE_SOURCE:
            this.stepAcquireSource(input, context);
            break;
         case EXTRACT_ITEM:
            this.stepExtractItem(input, context);
            break;
         case INSERT_ITEM:
            this.stepInsertItem(context);
            break;
         case RETURN_REMAINDER:
            this.stepReturnRemainder(context);
            break;
         case WAIT_COOLDOWN:
            this.stepWaitCooldown();
            break;
         case COMPLETE:
            this.finishCycle(true, input);
            break;
         case FAILED:
            this.finishCycle(false, input);
      }
   }

   private void stepAcquireDestination(ReloadMachineContext context) {
      while (this.pendingDestinationCursor < this.pendingDestinations.size()) {
         ReloadMachine.DestinationCandidate candidate = this.pendingDestinations.get(this.pendingDestinationCursor++);
         this.currentDestinationPos = candidate.pos();
         this.currentDestinationOffsetIndex = candidate.offsetIndex();
         if (!this.isOnCooldown(this.destinationCooldowns, candidate.pos()) && context.resolveDestination(candidate.pos()) != null) {
            this.transferState = ReloadTransferState.ACQUIRE_SOURCE;
            return;
         }
      }

      this.transferState = ReloadTransferState.FAILED;
   }

   private void stepAcquireSource(ReloadMachineInput input, ReloadMachineContext context) {
      ReloadDest destination = context.resolveDestination(this.currentDestinationPos);
      if (destination != null && destination.canBeReloaded()) {
         ReloadMachine.SourceCandidate sourceCandidate = this.findSourceFor(input, context, destination);
         if (sourceCandidate == null) {
            this.currentSourcePos = NO_POS;
            this.transferState = ReloadTransferState.ACQUIRE_DESTINATION;
         } else {
            this.currentSourceOffsetIndex = sourceCandidate.offsetIndex();
            this.currentSourcePos = sourceCandidate.pos();
            this.transferState = ReloadTransferState.EXTRACT_ITEM;
         }
      } else {
         this.currentSourcePos = NO_POS;
         this.transferState = ReloadTransferState.ACQUIRE_DESTINATION;
      }
   }

   private void stepExtractItem(ReloadMachineInput input, ReloadMachineContext context) {
      ReloadDest destination = context.resolveDestination(this.currentDestinationPos);
      ReloadSrc source = context.resolveSource(this.currentSourcePos);
      if (destination != null && source != null && destination.canBeReloaded() && source.canBeExtracted()) {
         ItemStack simulated = source.extractFirstForReload(destination::canAcceptReload, input.transferCountPerTick(), true);
         if (simulated.m_41619_()) {
            this.inFlightStack = ItemStack.f_41583_;
            this.transferState = ReloadTransferState.ACQUIRE_SOURCE;
         } else {
            this.inFlightStack = source.extractFirstForReload(destination::canAcceptReload, input.transferCountPerTick(), false);
            if (this.inFlightStack.m_41619_()) {
               this.transferState = ReloadTransferState.ACQUIRE_SOURCE;
            } else {
               this.transferState = ReloadTransferState.INSERT_ITEM;
            }
         }
      } else {
         this.inFlightStack = ItemStack.f_41583_;
         this.transferState = ReloadTransferState.ACQUIRE_SOURCE;
      }
   }

   private void stepInsertItem(ReloadMachineContext context) {
      if (this.inFlightStack.m_41619_()) {
         this.transferState = ReloadTransferState.ACQUIRE_SOURCE;
      } else {
         ReloadDest destination = context.resolveDestination(this.currentDestinationPos);
         if (destination != null && destination.canBeReloaded()) {
            ReloadSrc source = context.resolveSource(this.currentSourcePos);
            ItemStack simulatedRemainder = destination.insertReload(this.inFlightStack.m_41777_(), true);
            ItemStack simulatedInserted = this.inFlightStack.m_41777_();
            int simulatedInsertedCount = simulatedInserted.m_41613_() - simulatedRemainder.m_41613_();
            simulatedInserted.m_41764_(Math.max(0, simulatedInsertedCount));
            if (simulatedInserted.m_41619_()) {
               this.remainderStack = this.inFlightStack.m_41777_();
               this.inFlightStack = ItemStack.f_41583_;
               this.cooldownTicks = 0;
               this.postReturnState = ReloadTransferState.ACQUIRE_DESTINATION;
               this.transferState = ReloadTransferState.RETURN_REMAINDER;
            } else {
               ReloadTransferContext simulatedContext = context.createTransferContext(simulatedInserted);
               int requiredEnergy = Math.max(
                  0, context.onTransfer(source, this.currentSourcePos, destination, this.currentDestinationPos, simulatedInserted.m_41777_())
               );
               if (!simulatedContext.reloader().canAffordEnergy(requiredEnergy)) {
                  this.remainderStack = this.inFlightStack.m_41777_();
                  this.inFlightStack = ItemStack.f_41583_;
                  this.cooldownTicks = 0;
                  this.postReturnState = ReloadTransferState.ACQUIRE_DESTINATION;
                  this.transferState = ReloadTransferState.RETURN_REMAINDER;
               } else {
                  ItemStack remainder = destination.insertReload(this.inFlightStack.m_41777_(), false);
                  ItemStack insertedStack = this.inFlightStack.m_41777_();
                  int insertedCount = insertedStack.m_41613_() - remainder.m_41613_();
                  insertedStack.m_41764_(Math.max(0, insertedCount));
                  boolean insertedAnything = insertedCount > 0;
                  this.inFlightStack = ItemStack.f_41583_;
                  this.remainderStack = remainder;
                  if (insertedAnything) {
                     ReloadTransferContext transferContext = context.createTransferContext(insertedStack);
                     this.cooldownTicks = ReloadCooldowns.getCooldown(transferContext);
                     this.armTransferredCooldowns(source, this.currentSourcePos, destination, this.currentDestinationPos, transferContext);
                     int actualEnergyCost = Math.max(
                        0, context.onTransfer(source, this.currentSourcePos, destination, this.currentDestinationPos, insertedStack.m_41777_())
                     );
                     transferContext.reloader().consumeEnergy(actualEnergyCost);
                  } else {
                     this.cooldownTicks = 0;
                  }

                  if (!this.remainderStack.m_41619_()) {
                     this.postReturnState = insertedAnything ? this.cooldownTargetState() : ReloadTransferState.ACQUIRE_DESTINATION;
                     this.transferState = ReloadTransferState.RETURN_REMAINDER;
                  } else {
                     this.transferState = insertedAnything ? this.cooldownTargetState() : ReloadTransferState.ACQUIRE_DESTINATION;
                  }
               }
            }
         } else {
            this.remainderStack = this.inFlightStack.m_41777_();
            this.inFlightStack = ItemStack.f_41583_;
            this.postReturnState = ReloadTransferState.ACQUIRE_DESTINATION;
            this.transferState = ReloadTransferState.RETURN_REMAINDER;
         }
      }
   }

   private void stepReturnRemainder(ReloadMachineContext context) {
      if (!this.remainderStack.m_41619_()) {
         ReloadSrc source = context.resolveSource(this.currentSourcePos);
         if (source != null) {
            source.returnReloadItem(this.remainderStack);
         }
      }

      this.remainderStack = ItemStack.f_41583_;
      this.transferState = this.postReturnState;
   }

   private void stepWaitCooldown() {
      if (this.cooldownTicks > 0) {
         this.cooldownTicks--;
      } else {
         this.transferState = ReloadTransferState.COMPLETE;
      }
   }

   private ReloadMachine.SourceCandidate findSourceFor(ReloadMachineInput input, ReloadMachineContext context, ReloadDest destination) {
      int sourceCount = input.sourcePositions().size();
      if (sourceCount == 0) {
         return null;
      } else {
         int baseIndex = wrapIndex(this.nextSourceIndex, sourceCount);

         for (int i = 0; i < sourceCount; i++) {
            int srcIndex = (baseIndex + i) % sourceCount;
            BlockPos sourcePos = input.sourcePositions().get(srcIndex);
            if (!this.isOnCooldown(this.sourceCooldowns, sourcePos)) {
               ReloadSrc source = context.resolveSource(sourcePos);
               if (source != null && source.canBeExtracted()) {
                  ItemStack simulated = source.extractFirstForReload(destination::canAcceptReload, input.transferCountPerTick(), true);
                  if (!simulated.m_41619_()) {
                     return new ReloadMachine.SourceCandidate(sourcePos, srcIndex);
                  }
               }
            }
         }

         return null;
      }
   }

   private void finishCycle(boolean success, ReloadMachineInput input) {
      if (success) {
         int sourceCount = input.sourcePositions().size();
         if (sourceCount > 0 && this.currentSourceOffsetIndex >= 0) {
            this.nextSourceIndex = (this.currentSourceOffsetIndex + 1) % sourceCount;
         }

         int destinationCount = input.destinationPositions().size();
         if (input.destinationMode() == ReloaderMode.FIXED && destinationCount > 0 && this.currentDestinationOffsetIndex >= 0) {
            this.nextDestinationIndex = (this.currentDestinationOffsetIndex + 1) % destinationCount;
         }
      }

      this.pendingDestinations = new ArrayList<>();
      this.pendingDestinationCursor = 0;
      this.currentSourceOffsetIndex = -1;
      this.currentDestinationOffsetIndex = -1;
      this.inFlightStack = ItemStack.f_41583_;
      this.remainderStack = ItemStack.f_41583_;
      this.cooldownTicks = 0;
      this.postReturnState = ReloadTransferState.COMPLETE;
      this.currentSourcePos = NO_POS;
      this.currentDestinationPos = NO_POS;
      this.running = false;
      this.transferState = ReloadTransferState.IDLE;
      this.armIdleCooldown(input);
   }

   private void armIdleCooldown(ReloadMachineInput input) {
      this.idleCooldown = input.usesNearestSelection() ? input.nearestModeInterval() : input.fixedModeInterval();
   }

   private void armTransferredCooldowns(
      ReloadSrc source, BlockPos sourcePos, ReloadDest destination, BlockPos destinationPos, ReloadTransferContext transferContext
   ) {
      if (transferContext != null && !transferContext.transferredStack().m_41619_()) {
         if (source != null) {
            this.armCooldown(this.sourceCooldowns, sourcePos, source.getReloadSourceCooldown(transferContext));
         }

         this.armCooldown(this.destinationCooldowns, destinationPos, destination.getReloadDestinationCooldown(transferContext));
      }
   }

   private void armCooldown(Map<BlockPos, Integer> cooldowns, BlockPos pos, int ticks) {
      if (pos != null && !pos.equals(NO_POS) && ticks > 0) {
         BlockPos key = pos.m_7949_();
         cooldowns.merge(key, ticks, Math::max);
      }
   }

   private void tickCooldowns() {
      this.tickCooldowns(this.sourceCooldowns);
      this.tickCooldowns(this.destinationCooldowns);
   }

   private void tickCooldowns(Map<BlockPos, Integer> cooldowns) {
      if (!cooldowns.isEmpty()) {
         List<BlockPos> expired = new ArrayList<>();

         for (Entry<BlockPos, Integer> entry : cooldowns.entrySet()) {
            int remaining = entry.getValue() - 1;
            if (remaining <= 0) {
               expired.add(entry.getKey());
            } else {
               entry.setValue(remaining);
            }
         }

         expired.forEach(cooldowns::remove);
      }
   }

   private boolean isOnCooldown(Map<BlockPos, Integer> cooldowns, BlockPos pos) {
      return pos == null ? false : cooldowns.getOrDefault(pos, 0) > 0;
   }

   private static int wrapIndex(int index, int size) {
      return size <= 0 ? 0 : Math.floorMod(index, size);
   }

   private ReloadTransferState cooldownTargetState() {
      return this.cooldownTicks > 0 ? ReloadTransferState.WAIT_COOLDOWN : ReloadTransferState.COMPLETE;
   }

   private static record DestinationCandidate(BlockPos pos, int offsetIndex) {
   }

   private static record SourceCandidate(BlockPos pos, int offsetIndex) {
   }
}
