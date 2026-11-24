package com.verr1.taov.unstable.blocks.autocannon;

import com.verr1.controlcraft.content.compact.createbigcannons.APAutocannonAccess;
import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.AiCannonBaseBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class AiAutocannonBlockEntity extends AiCannonBaseBlockEntity {
   protected boolean arrow = false;

   public AiAutocannonBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerBoolean(this::useArrow, this::setUseArrow, SharedAIKeys.ARROW);
   }

   public boolean useArrow() {
      return this.arrow;
   }

   public void setUseArrow(boolean arrow) {
      this.arrow = arrow;
   }

   @Override
   public Projectile getProjectile() {
      if (this.f_58857_ == null) {
         return null;
      } else if (this.useArrow()) {
         Arrow a = new Arrow(EntityType.f_20548_, this.f_58857_);
         a.m_20242_(true);
         return a;
      } else {
         APAutocannonAccess ap = CreateBigCannonsCompact.createAutocannonAp(this.f_58857_);
         if (ap == null) {
            return null;
         } else {
            ap.setLifetime(40);
            ap.setTracer(true);
            ap.getProjectile().m_20242_(true);
            return ap.getProjectile();
         }
      }
   }
}
