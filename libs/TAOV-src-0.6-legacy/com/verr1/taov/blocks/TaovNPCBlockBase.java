package com.verr1.taov.blocks;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class TaovNPCBlockBase extends TaovIslandBase {
   public List<UUID> entityIds = new ArrayList<>();
   public int maxNpc = 0;
   public int generateRadius = 4;
   public int generateCooldown = 1800;
   public int generationMaxCooldown = 80000;
   public int npcLifetime = 2400;
   public long lastGenerationTime;

   public TaovNPCBlockBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getEntityIds, this::setEntityIds, SerializeUtils.ofList(TaovSerializers.UUID), TaovNetKeys.ENTITY_IDS);
      this.registerInt(this::getMaxNpc, this::setMaxNpc, TaovNetKeys.MAX_NPC);
      this.registerInt(this::getGenerateRadius, this::setGenerateRadius, TaovNetKeys.GENERATE_RANGE);
      this.registerInt(this::getGenerateCooldown, this::setGenerateCooldown, TaovNetKeys.GENERATE_COOLDOWN);
      this.registerInt(this::getGenerationMaxCooldown, this::setGenerationMaxCooldown, TaovNetKeys.GENERATE_MAX_COOLDOWN);
      this.registerInt(this::getNpcLifetime, this::setNpcLifetime, TaovNetKeys.LIFETIME);
      this.registerLong(this::getLastGenerationTime, this::setLastGenerationTime, TaovNetKeys.LAST_GENERATE_TIME);
   }

   public boolean tryGenerateNpc() {
      if (!this.shouldGenerateNpc()) {
         return true;
      } else {
         this.entityIds.removeIf(id -> {
            Entity entity = this.level().m_8791_(id);
            return entity == null || entity.m_213877_() || entity.m_6095_() != this.getSpawnEntityType();
         });
         if (this.entityIds.size() >= this.maxNpc) {
            return false;
         } else {
            Optional<BlockPos> tryGeneratePos = this.findGenerationPos();
            if (tryGeneratePos.isEmpty()) {
               return false;
            } else {
               Entity npc = this.configureNpc();
               BlockPos genPos = tryGeneratePos.get();
               npc.m_6034_((double)genPos.m_123341_() + 0.5, (double)genPos.m_123342_(), (double)genPos.m_123343_() + 0.5);
               npc.m_5997_(0.0, 0.2, 0.0);
               this.entityIds.add(npc.m_20148_());
               this.level().m_7967_(npc);
               return true;
            }
         }
      }
   }

   public EntityType<? extends Entity> getSpawnEntityType() {
      return (EntityType<? extends Entity>)TaovEntities.TRADE_NPC.get();
   }

   public Optional<BlockPos> findGenerationPos() {
      BlockPos selfPos = this.m_58899_();
      BlockPos genPos = new BlockPos(
         selfPos.m_123341_() + this.randomizeAxisPoint(this.generateRadius),
         selfPos.m_123342_() - 2,
         selfPos.m_123343_() + this.randomizeAxisPoint(this.generateRadius)
      );

      for (int i = 0; i <= 10; i++) {
         if (this.isGeneratePointValid(genPos)) {
            return Optional.of(genPos);
         }

         genPos = genPos.m_7494_();
      }

      return Optional.empty();
   }

   public boolean shouldGenerateNpc() {
      return true;
   }

   @Override
   public void tickServer() {
      super.tickServer();
      if (this.generateCooldown < 0) {
         long time = this.level().m_46467_();
         if (time - this.lastGenerationTime > (long)this.generationMaxCooldown && this.tryGenerateNpc()) {
            this.lastGenerationTime = time;
         }

         this.generateCooldown = 3600;
      } else {
         this.generateCooldown--;
      }
   }

   public int randomizeAxisPoint(int dist) {
      return (int)((double)dist * Math.random() - (double)dist / 2.0);
   }

   public boolean isGeneratePointValid(BlockPos pos) {
      return this.level().m_8055_(pos).m_60795_() && this.level().m_8055_(pos.m_7494_()).m_60795_();
   }

   public Entity configureNpc() {
      return null;
   }

   public List<UUID> getEntityIds() {
      return this.entityIds;
   }

   public void setEntityIds(List<UUID> entityIds) {
      this.entityIds = entityIds;
   }

   public int getMaxNpc() {
      return this.maxNpc;
   }

   public void setMaxNpc(int maxNpc) {
      this.maxNpc = maxNpc;
   }

   public int getGenerateRadius() {
      return this.generateRadius;
   }

   public void setGenerateRadius(int generateRadius) {
      this.generateRadius = generateRadius;
   }

   public int getGenerateCooldown() {
      return this.generateCooldown;
   }

   public void setGenerateCooldown(int generateCooldown) {
      this.generateCooldown = generateCooldown;
   }

   public int getGenerationMaxCooldown() {
      return this.generationMaxCooldown;
   }

   public void setGenerationMaxCooldown(int generationMaxCooldown) {
      this.generationMaxCooldown = generationMaxCooldown;
   }

   public int getNpcLifetime() {
      return this.npcLifetime;
   }

   public void setNpcLifetime(int npcLifetime) {
      this.npcLifetime = npcLifetime;
   }

   public long getLastGenerationTime() {
      return this.lastGenerationTime;
   }

   public void setLastGenerationTime(long lastGenerationTime) {
      this.lastGenerationTime = lastGenerationTime;
   }
}
