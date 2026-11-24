package com.verr1.taov.entities.npcs;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.entities.bed_seat.BedSeatEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class TaovBaseNpc extends PathfinderMob {
   public int lifetime = 1200;
   private int lifeCounter = 600;
   private long spawnTime = 0L;
   public BlockPos bedPos = BlockPos.f_121853_;
   public BlockPos workPos = BlockPos.f_121853_;
   public boolean isWorking = false;

   public TaovBaseNpc(EntityType<? extends TaovBaseNpc> entity, Level level) {
      super(entity, level);
   }

   public SpawnGroupData m_6518_(
      ServerLevelAccessor p_146746_, DifficultyInstance p_146747_, MobSpawnType p_146748_, @Nullable SpawnGroupData p_146749_, @Nullable CompoundTag p_146750_
   ) {
      if (p_146749_ == null) {
         p_146749_ = new TaovBaseNpc.TaovBaseNpcGroupData(true);
      }

      return super.m_6518_(p_146746_, p_146747_, p_146748_, p_146749_, p_146750_);
   }

   protected void m_8097_() {
      super.m_8097_();
   }

   public void m_8119_() {
      super.m_8119_();
      if (!this.m_9236_().f_46443_) {
         this.tickServer();
      }
   }

   public void tickServer() {
      if (this.lifeCounter <= 1) {
         this.tickSchedule();
         if (this.spawnTime <= 0L) {
            this.spawnTime = this.m_9236_().m_46467_();
         }

         if (!this.isImmortal() && (int)(this.m_9236_().m_46467_() - this.spawnTime) > this.lifetime) {
            this.m_146870_();
         }

         this.lifeCounter = 600;
      } else {
         this.lifeCounter--;
      }
   }

   public void tickSchedule() {
   }

   public boolean m_6785_(double p_21542_) {
      return false;
   }

   public boolean isImmortal() {
      return false;
   }

   public void sleepOnBed(Level level, BlockPos pos) {
      this.m_21557_(true);
      if (this.m_20159_()) {
         this.m_8127_();
      }

      BlockState blockstate = level.m_8055_(pos);
      if (blockstate.isBed(level, pos, this)) {
         blockstate.setBedOccupied(level, pos, this, true);
      }

      this.m_20124_(Pose.SLEEPING);
      BedSeatEntity.sitDown(level, pos, this);
      this.bedPos = pos;
      this.m_20256_(Vec3.f_82478_);
      this.f_19812_ = true;
   }

   public void getUp(Level level) {
      this.m_5796_();
      BlockState blockstate = level.m_8055_(this.bedPos);
      if (blockstate.isBed(level, this.bedPos, this)) {
         blockstate.setBedOccupied(level, this.bedPos, this, false);
      }
   }

   public void m_5796_() {
      super.m_5796_();
      this.m_21557_(false);
   }

   public EntityDimensions m_6972_(Pose pose) {
      return pose == Pose.SLEEPING ? EntityDimensions.m_20398_(0.75F, 0.4F) : super.m_6972_(pose);
   }

   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
      tag.m_128405_("Lifetime", this.lifetime);
      tag.m_128356_("SpawnTime", this.spawnTime);
      tag.m_128365_("BedPos", SerializeUtils.BLOCK_POS.serialize(this.bedPos));
      tag.m_128365_("WorkPos", SerializeUtils.BLOCK_POS.serialize(this.workPos));
      tag.m_128379_("IsWorking", this.isWorking);
   }

   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
      this.lifetime = tag.m_128451_("Lifetime");
      this.spawnTime = tag.m_128454_("SpawnTime");
      this.bedPos = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("BedPos"));
      this.workPos = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("WorkPos"));
      this.isWorking = tag.m_128471_("IsWorking");
   }

   public void setLifetime(int lifetime) {
      this.lifetime = lifetime;
      this.spawnTime = this.m_9236_().m_46467_();
   }

   public void m_7350_(EntityDataAccessor<?> p_146754_) {
      super.m_7350_(p_146754_);
   }

   public void m_8107_() {
      super.m_8107_();
   }

   public BlockPos getBlockPos() {
      Vec3 pos = this.m_20182_();
      return new BlockPos((int)pos.f_82479_, (int)pos.f_82480_, (int)pos.f_82481_);
   }

   public static class TaovBaseNpcGroupData implements SpawnGroupData {
      private int groupSize;
      private final boolean shouldSpawnBaby;
      private final float babySpawnChance;

      private TaovBaseNpcGroupData(boolean p_146775_, float p_146776_) {
         this.shouldSpawnBaby = p_146775_;
         this.babySpawnChance = p_146776_;
      }

      public TaovBaseNpcGroupData(boolean p_146773_) {
         this(p_146773_, 0.05F);
      }

      public TaovBaseNpcGroupData(float p_146771_) {
         this(true, p_146771_);
      }

      public int getGroupSize() {
         return this.groupSize;
      }

      public void increaseGroupSizeByOne() {
         this.groupSize++;
      }

      public boolean isShouldSpawnBaby() {
         return this.shouldSpawnBaby;
      }

      public float getBabySpawnChance() {
         return this.babySpawnChance;
      }
   }
}
