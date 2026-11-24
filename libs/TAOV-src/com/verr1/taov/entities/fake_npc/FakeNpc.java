package com.verr1.taov.entities.fake_npc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.level.Level;

public class FakeNpc extends Mob {
   public FakeNpc(EntityType<? extends Mob> entityType, Level level) {
      super(entityType, level);
      this.m_21557_(true);
   }

   public static Builder createAttributes() {
      return Mob.m_21552_().m_22268_(Attributes.f_22276_, 20.0);
   }

   protected void m_8099_() {
   }

   protected void m_8097_() {
      super.m_8097_();
   }

   public void m_7378_(CompoundTag tag) {
      super.m_7378_(tag);
   }

   public void m_7380_(CompoundTag tag) {
      super.m_7380_(tag);
   }

   public boolean m_6087_() {
      return true;
   }
}
