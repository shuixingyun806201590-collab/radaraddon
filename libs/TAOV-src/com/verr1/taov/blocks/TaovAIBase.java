package com.verr1.taov.blocks;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.Blackboard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public abstract class TaovAIBase extends TaovBlockEntityBase {
   protected final Blackboard storage = new Blackboard();
   protected BehaviorTree ai;
   protected boolean spawned = false;
   protected double cachedMass = 1.0;
   protected boolean shouldAITick = false;

   public TaovAIBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerBoolean(this::shouldAITick, this::setShouldAITick, TaovNetKeys.AI_TICK);
   }

   protected abstract BehaviorTree constructAI();

   public void initializeServer() {
      super.initializeServer();
      this.ai = this.constructAI();
      this.onSpawn();
   }

   public void discard() {
      AIServer.MANAGER.discard(this.getShipOrGroundID());
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }

   public void m_142339_(@NotNull Level world) {
      super.m_142339_(world);
      this.activeJoinAI();
   }

   @Override
   public final void onSpawn() {
      this.cachedMass = this.mass();
      if (!this.spawned) {
         this.spawned = true;
         this.shouldAITick = true;
         this.onSpawnInternal();
      }
   }

   protected void onSpawnInternal() {
   }

   @Override
   public final void onDiscard() {
      this.spawned = false;
      this.onDiscardInternal();
   }

   protected void onDiscardInternal() {
      TaovMod.LOGGER.info("discard is called");
   }

   protected void tickAI() {
      this.ai.update(this.storage);
   }

   protected final void clearAIStorage() {
      this.storage.clear();
   }

   public boolean shouldAITick() {
      return this.shouldAITick;
   }

   public void setShouldAITick(boolean shouldAITick) {
      this.shouldAITick = shouldAITick;
   }

   public void tickServer() {
      super.tickServer();
      if (this.shouldAITick) {
         this.tickAI();
      }
   }
}
