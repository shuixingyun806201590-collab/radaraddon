package com.verr1.taov.unstable.blocks.monitor;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.api.ships.ServerShip;

public class MonitorBlockEntity extends TaovAIBase {
   private boolean isDead = false;
   private double ratio = 0.9;

   public MonitorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerDouble(this::ratio, this::setRatio, SharedAIKeys.RATIO);
      this.registerBoolean(this::isDead, this::setIsDead, SharedAIKeys.DEAD);
   }

   @Override
   protected BehaviorTree constructAI() {
      return BehaviorTree.EMPTY;
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickHealth();
   }

   public double ratio() {
      return this.ratio;
   }

   public void setRatio(double ratio) {
      this.ratio = ratio;
   }

   public boolean isDead() {
      return this.isDead;
   }

   public void setIsDead(boolean isDead) {
      this.isDead = isDead;
   }

   public void tickHealth() {
      if (!this.isDead) {
         ServerShip ship = this.getLoadedServerShip();
         if (ship != null) {
            if (this.isAI()) {
               double mass = this.originalMass();
               if (mass < 0.0) {
                  ControlCraft.LOGGER.info("missing mass info");
               } else {
                  double currentMass = this.mass();
                  if (!(currentMass / mass > this.ratio)) {
                     this.scheduleDeath();
                  }
               }
            }
         }
      }
   }

   public void scheduleDeath() {
      if (!this.isDead) {
         this.isDead = true;
         MinecraftUtils.broadcastMessage(
            this.getShipOrGroundID() + " discarded with " + this.mass() + " original: " + this.originalMass() + " ratio: " + this.ratio
         );
         this.discard();
         this.m_6596_();
      }
   }

   @Override
   public void onDiscardInternal() {
   }

   @Override
   public void onSpawnInternal() {
      super.onSpawn();
      this.isDead = false;
      MinecraftUtils.broadcastMessage("monitor spawned");
      this.m_6596_();
   }
}
