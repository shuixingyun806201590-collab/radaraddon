package com.verr1.taov.blocks;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class TaovIslandBase extends TaovBlockEntityBase {
   public int generateCooldown = 1800;
   public long lastTickTime;

   public TaovIslandBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::getGenerateCooldown, this::setGenerateCooldown, TaovNetKeys.GENERATE_COOLDOWN);
      this.registerSynchronizable(this::getLastTickTime, this::setLastTickTime, SerializeUtils.LONG, TaovNetKeys.LAST_TICK_TIME);
   }

   public void initializeServer() {
      super.initializeServer();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
   }

   public void tickServer() {
      super.tickServer();
      if (this.generateCooldown < 0) {
         long time = this.level().m_46467_();
         long timeGap = time - this.lastTickTime;
         if (this.lastTickTime > 1200L) {
            this.scheduledTickServer(time, (int)timeGap);
         }

         this.lastTickTime = time;
         this.generateCooldown = 1200;
      } else {
         this.generateCooldown--;
      }
   }

   public void scheduledTickServer(long time, int timeGap) {
   }

   public int getGenerateCooldown() {
      return this.generateCooldown;
   }

   public void setGenerateCooldown(int generateCooldown) {
      this.generateCooldown = generateCooldown;
   }

   public long getLastTickTime() {
      return this.lastTickTime;
   }

   public void setLastTickTime(long lastTickTime) {
      this.lastTickTime = lastTickTime;
   }
}
