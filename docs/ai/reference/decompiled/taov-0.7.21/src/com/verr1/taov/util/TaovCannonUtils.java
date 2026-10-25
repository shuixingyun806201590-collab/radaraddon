package com.verr1.taov.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.CannonMountPoint;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlockItem;

public class TaovCannonUtils {
   public static ItemStack bigCannonInsert(ItemStack stack, boolean simulate, MountedBigCannonContraption bigCannon, PitchOrientedContraptionEntity poce) {
      if (stack.m_41720_() instanceof BlockItem blockItem && blockItem.m_40614_() instanceof BigCannonMunitionBlock munition) {
         Direction pushDirection = bigCannon.initialOrientation();
         Direction extractDirection = pushDirection.m_122424_();
         BlockPos startPos = bigCannon.getStartPos();
         BlockPos breechPos = startPos.m_121945_(extractDirection);
         if (bigCannon.presentBlockEntities.get(breechPos) instanceof QuickfiringBreechBlockEntity breech && breech.canBeAutomaticallyLoaded()) {
            BlockPos nextPos = startPos.m_121945_(pushDirection);

            int barrelLength;
            for (barrelLength = 0; bigCannon.presentBlockEntities.get(nextPos) instanceof IBigCannonBlockEntity cbe2; barrelLength++) {
               StructureBlockInfo info = ((BigCannonBehavior)cbe2.cannonBehavior()).block();
               if (!info.f_74676_().m_60795_()) {
                  return stack;
               }

               nextPos = nextPos.m_121945_(pushDirection);
            }

            BlockEntity be1 = (BlockEntity)bigCannon.presentBlockEntities.get(startPos);
            if (be1 instanceof IBigCannonBlockEntity cbe1) {
               StructureBlockInfo firstInfo = ((BigCannonBehavior)cbe1.cannonBehavior()).block();
               if (munition instanceof ProjectileBlock) {
                  if (barrelLength == 0) {
                     return stack;
                  }

                  if (firstInfo.f_74676_().m_60734_() instanceof BigCartridgeBlock cartridge) {
                     if (!simulate) {
                        CannonMountPoint.loadProjectile(stack, munition, poce, bigCannon);
                     }

                     if (BigCartridgeBlock.getPowerFromData(firstInfo) == 0.0F) {
                        if (simulate) {
                           stack.m_41764_(1);
                        }

                        return cartridge.getExtractedItem(firstInfo);
                     }

                     return stack;
                  }

                  if (!firstInfo.f_74676_().m_60795_()) {
                     return stack;
                  }

                  if (!simulate) {
                     CannonMountPoint.loadProjectile(stack, munition, poce, bigCannon);
                  }

                  ItemStack copy = stack.m_41777_();
                  copy.m_41774_(1);
                  return copy;
               }

               if (munition instanceof BigCartridgeBlock) {
                  if (BigCartridgeBlockItem.getPower(stack) != 0 && firstInfo.f_74676_().m_60734_() instanceof ProjectileBlock) {
                     if (!simulate) {
                        CannonMountPoint.loadCartridge(stack, munition, poce, bigCannon);
                     }

                     ItemStack copy = stack.m_41777_();
                     copy.m_41774_(1);
                     return copy;
                  }

                  return stack;
               }

               return stack;
            }

            return stack;
         }

         return stack;
      }

      return stack;
   }
}
