package com.verr1.taov.entities.npcs.crew;

import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.network.TaovNetworks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class BaseCrewNpc extends TaovBaseNpc {
   private static final EntityDataAccessor<String> DATA_PROFESSION = SynchedEntityData.m_135353_(BaseCrewNpc.class, EntityDataSerializers.f_135030_);
   public CrewProperties crewProperties = CrewProperties.getDefault();

   public BaseCrewNpc(EntityType<? extends TaovBaseNpc> entity, Level level) {
      super(entity, level);
   }

   @Override
   protected void m_8097_() {
      super.m_8097_();
      this.f_19804_.m_135372_(DATA_PROFESSION, CrewProfession.ROOKIE.name());
   }

   public CrewProfession getSyncedProfession() {
      try {
         return CrewProfession.valueOf((String)this.f_19804_.m_135370_(DATA_PROFESSION));
      } catch (Exception var2) {
         return CrewProfession.ROOKIE;
      }
   }

   public void syncProfession() {
      this.f_19804_.m_135381_(DATA_PROFESSION, this.crewProperties.profession.name());
   }

   public static Builder createAttributes() {
      return Mob.m_21552_().m_22268_(Attributes.f_22279_, 0.2).m_22268_(Attributes.f_22277_, 32.0).m_22268_(Attributes.f_22276_, 48.0);
   }

   protected InteractionResult m_6071_(Player player, InteractionHand hand) {
      Level level = this.m_9236_();
      if (!level.f_46443_) {
         ItemStack handItem = player.m_21120_(hand);
         if (handItem.m_41619_() && player instanceof ServerPlayer sp) {
            TaovNetworks.openCrewScreenTo(sp, this);
            return InteractionResult.SUCCESS;
         }

         this.feedCrewByHand(handItem);
      }

      return super.m_6071_(player, hand);
   }

   @Override
   public void tickSchedule() {
      this.crewProperties.saturation -= 0.25;
      if (this.m_20089_() == Pose.SLEEPING) {
         if (this.m_21223_() < this.m_21233_()) {
            this.crewProperties.saturation--;
            this.m_5634_(2.0F);
         }
      } else if (this.m_21223_() < 20.0F) {
         this.m_6469_(this.m_9236_().m_269111_().m_269264_(), 1.0F);
      }

      if (this.crewProperties.saturation < 0.0) {
         this.crewProperties.saturation = 0.0;
      }
   }

   public void feedCrewByHand(ItemStack stack) {
      if (stack.m_41614_() && !(this.crewProperties.saturation > 100.0)) {
         this.feed(stack, 1.0);
         this.m_5496_(SoundEvents.f_11912_, 1.0F, 1.0F);
      }
   }

   public void feed(ItemStack stack, double multiplier) {
      if (stack.m_41614_() && !(this.crewProperties.saturation > 100.0)) {
         FoodProperties food = stack.m_41720_().m_41473_();
         int nutrition = food.m_38744_();
         if (nutrition < 6) {
            nutrition /= 2;
         }

         this.crewProperties.saturation += (double)nutrition * multiplier;
         if (this.crewProperties.saturation > 100.0) {
            this.crewProperties.saturation = 100.0;
         }

         stack.m_41774_(1);
      }
   }

   protected void m_8099_() {
      super.m_8099_();
      this.f_21345_.m_25352_(0, new FloatGoal(this));
      this.f_21345_.m_25352_(6, new LookAtPlayerGoal(this, Player.class, 6.0F));
      this.f_21345_.m_25352_(7, new RandomLookAroundGoal(this));
   }

   @Override
   public boolean isImmortal() {
      return true;
   }

   public boolean m_7301_(MobEffectInstance p_21197_) {
      return false;
   }

   @Override
   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
      tag.m_128365_("CrewProperties", CrewProperties.SER.serialize(this.crewProperties));
   }

   @Override
   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
      this.crewProperties = (CrewProperties)CrewProperties.SER.deserialize(tag.m_128469_("CrewProperties"));
      this.syncProfession();
   }
}
