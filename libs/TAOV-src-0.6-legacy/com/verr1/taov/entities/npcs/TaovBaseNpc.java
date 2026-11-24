package com.verr1.taov.entities.npcs;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

public class TaovBaseNpc extends PathfinderMob {
   private static final EntityDataAccessor<Boolean> DATA_BABY_ID = SynchedEntityData.m_135353_(TaovBaseNpc.class, EntityDataSerializers.f_135035_);
   public static final int BABY_START_AGE = -24000;
   private static final int FORCED_AGE_PARTICLE_TICKS = 40;
   protected int age;
   protected int forcedAge;
   protected int forcedAgeTimer;
   public int lifetime = -1;

   public TaovBaseNpc(EntityType<? extends TaovBaseNpc> entity, Level level) {
      super(entity, level);
   }

   public SpawnGroupData m_6518_(
      ServerLevelAccessor p_146746_, DifficultyInstance p_146747_, MobSpawnType p_146748_, @Nullable SpawnGroupData p_146749_, @Nullable CompoundTag p_146750_
   ) {
      if (p_146749_ == null) {
         p_146749_ = new TaovBaseNpc.TaovBaseNpcGroupData(true);
      }

      TaovBaseNpc.TaovBaseNpcGroupData $$5 = (TaovBaseNpc.TaovBaseNpcGroupData)p_146749_;
      if ($$5.isShouldSpawnBaby() && $$5.getGroupSize() > 0 && p_146746_.m_213780_().m_188501_() <= $$5.getBabySpawnChance()) {
         this.setAge(-24000);
      }

      $$5.increaseGroupSizeByOne();
      return super.m_6518_(p_146746_, p_146747_, p_146748_, p_146749_, p_146750_);
   }

   protected void m_8097_() {
      super.m_8097_();
      this.f_19804_.m_135372_(DATA_BABY_ID, false);
   }

   public void m_8119_() {
      super.m_8119_();
      if (this.lifetime == 1) {
         this.m_146870_();
      } else if (this.lifetime > 0) {
         this.lifetime--;
      }
   }

   public void onDaysChanges(int day, ServerLevel serverLevel) {
   }

   public boolean canBreed() {
      return false;
   }

   public boolean m_6785_(double p_21542_) {
      return false;
   }

   public int getAge() {
      if (this.m_9236_().f_46443_) {
         return this.f_19804_.m_135370_(DATA_BABY_ID) ? -1 : 1;
      } else {
         return this.age;
      }
   }

   public void ageUp(int p_146741_, boolean p_146742_) {
      int $$2 = this.getAge();
      $$2 += p_146741_ * 20;
      if ($$2 > 0) {
         $$2 = 0;
      }

      int $$4 = $$2 - $$2;
      this.setAge($$2);
      if (p_146742_) {
         this.forcedAge += $$4;
         if (this.forcedAgeTimer == 0) {
            this.forcedAgeTimer = 40;
         }
      }

      if (this.getAge() == 0) {
         this.setAge(this.forcedAge);
      }
   }

   public void ageUp(int p_146759_) {
      this.ageUp(p_146759_, false);
   }

   public void setAge(int p_146763_) {
      int $$1 = this.getAge();
      this.age = p_146763_;
      if ($$1 < 0 && p_146763_ >= 0 || $$1 >= 0 && p_146763_ < 0) {
         this.f_19804_.m_135381_(DATA_BABY_ID, p_146763_ < 0);
         this.ageBoundaryReached();
      }
   }

   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
      tag.m_128405_("Age", this.getAge());
      tag.m_128405_("ForcedAge", this.forcedAge);
      tag.m_128405_("Lifetime", this.lifetime);
   }

   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
      this.setAge(tag.m_128451_("Age"));
      this.forcedAge = tag.m_128451_("ForcedAge");
      this.lifetime = tag.m_128451_("Lifetime");
   }

   public void setLifetime(int lifetime) {
      this.lifetime = lifetime;
   }

   public void m_7350_(EntityDataAccessor<?> p_146754_) {
      if (DATA_BABY_ID.equals(p_146754_)) {
         this.m_6210_();
      }

      super.m_7350_(p_146754_);
   }

   public void m_8107_() {
      super.m_8107_();
      if (this.m_9236_().f_46443_) {
         if (this.forcedAgeTimer > 0) {
            if (this.forcedAgeTimer % 4 == 0) {
               this.m_9236_().m_7106_(ParticleTypes.f_123748_, this.m_20208_(1.0), this.m_20187_() + 0.5, this.m_20262_(1.0), 0.0, 0.0, 0.0);
            }

            this.forcedAgeTimer--;
         }
      } else if (this.m_6084_()) {
         int $$0 = this.getAge();
         if ($$0 < 0) {
            this.setAge(++$$0);
         } else if ($$0 > 0) {
            this.setAge(--$$0);
         }
      }
   }

   protected void ageBoundaryReached() {
      if (!this.m_6162_() && this.m_20159_() && this.m_20202_() instanceof Boat $$0 && !$$0.m_271938_(this)) {
         this.m_8127_();
      }
   }

   public BlockPos getBlockPos() {
      Vec3 pos = this.m_20182_();
      return new BlockPos((int)pos.f_82479_, (int)pos.f_82480_, (int)pos.f_82481_);
   }

   public boolean m_6162_() {
      return this.getAge() < 0;
   }

   public void m_6863_(boolean p_146756_) {
      this.setAge(p_146756_ ? -24000 : 0);
   }

   public static int getSpeedUpSecondsWhenFeeding(int p_216968_) {
      return (int)((float)(p_216968_ / 20) * 0.1F);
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
