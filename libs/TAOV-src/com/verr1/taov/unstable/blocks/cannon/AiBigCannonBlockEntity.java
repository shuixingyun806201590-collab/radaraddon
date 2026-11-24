package com.verr1.taov.unstable.blocks.cannon;

import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.AiCannonBaseBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class AiBigCannonBlockEntity extends AiCannonBaseBlockEntity {
   protected boolean arrow = false;

   public AiBigCannonBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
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
      } else {
         Projectile ap = CreateBigCannonsCompact.createHEShell(this.f_58857_);
         if (this.useArrow() || ap == null) {
            ap = new Arrow(this.f_58857_, 0.0, 0.0, 0.0);
         }

         return ap;
      }
   }
}
