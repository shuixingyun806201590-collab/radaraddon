package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.simibubi.create.content.kinetics.mechanicalArm.AllArmInteractionPointTypes.DepositOnlyArmInteractionPoint;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

public class ForbesAAGunArmInteractionPoint extends DepositOnlyArmInteractionPoint {
   public ForbesAAGunArmInteractionPoint(ArmInteractionPointType type, Level level, BlockPos pos, BlockState state) {
      super(type, level, pos, state);
   }

   protected Vec3 getInteractionPositionVector() {
      ForbesAAGunBlockEntity gun = this.getGun();
      PitchOrientedContraptionEntity poce = gun == null ? null : gun.mountedContraption();
      if (poce != null && poce.getContraption() instanceof MountedAutocannonContraption contraption) {
         BlockPos breechPos = contraption.getStartPos();
         if (breechPos != null) {
            return poce.toGlobalVector(Vec3.m_82512_(breechPos), 0.0F);
         }
      }

      return super.getInteractionPositionVector();
   }

   public ItemStack insert(ItemStack stack, boolean simulate) {
      if (!ForbesMagazineAccess.hasMagazine(stack)) {
         return stack;
      } else {
         ForbesAAGunBlockEntity gun = this.getGun();
         if (gun == null) {
            return stack;
         } else {
            PitchOrientedContraptionEntity poce = gun.mountedContraption();
            if (poce != null && poce.getContraption() instanceof MountedAutocannonContraption contraption) {
               BlockPos var11 = contraption.getStartPos();
               if (contraption.presentBlockEntities.get(var11) instanceof ForbesBreechBlockEntity breech && breech.canAcceptMagazine(stack)) {
                  ItemStack remainder = stack.m_41777_();
                  ItemStack inserted = remainder.m_41620_(1);
                  if (simulate) {
                     return remainder.m_41619_() ? ItemStack.f_41583_ : remainder;
                  }

                  breech.setMagazine(inserted);
                  ForbesBreechBlockEntity.syncContraptionMagazineState(breech, poce, var11);
                  Vec3 interactionVec = poce.toGlobalVector(Vec3.m_82512_(var11), 0.0F);
                  this.level
                     .m_6263_(
                        null, interactionVec.f_82479_, interactionVec.f_82480_, interactionVec.f_82481_, SoundEvents.f_12011_, SoundSource.BLOCKS, 0.7F, 1.15F
                     );
                  return remainder.m_41619_() ? ItemStack.f_41583_ : remainder;
               }

               return stack;
            } else {
               return stack;
            }
         }
      }
   }

   private ForbesAAGunBlockEntity getGun() {
      return this.level.m_7702_(this.pos) instanceof ForbesAAGunBlockEntity gun ? gun : null;
   }
}
