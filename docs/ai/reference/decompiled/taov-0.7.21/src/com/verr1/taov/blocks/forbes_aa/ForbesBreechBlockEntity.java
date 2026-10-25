package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;

public class ForbesBreechBlockEntity extends AbstractAutocannonBreechBlockEntity {
   public ForbesBreechBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }

   public boolean hasMagazine() {
      return ForbesMagazineAccess.hasMagazine(this.getMagazine());
   }

   public boolean canAcceptMagazine(ItemStack stack) {
      return !this.hasMagazine() && ForbesMagazineAccess.hasMagazine(stack);
   }

   public void setMagazineAndUpdateState(ItemStack stack) {
      this.setMagazine(stack);
      this.refreshWorldMagazineState();
   }

   public ItemStack extractNextInput() {
      if (!this.getInputBuffer().isEmpty()) {
         return (ItemStack)this.getInputBuffer().poll();
      } else {
         ItemStack magazine = this.getMagazine();
         if (!ForbesMagazineAccess.hasMagazine(magazine)) {
            if (!magazine.m_41619_()) {
               this.setMagazine(ItemStack.f_41583_);
            }

            return ItemStack.f_41583_;
         } else {
            ItemStack shot = ForbesMagazineAccess.pollAmmo(magazine);
            this.setMagazine(ForbesMagazineAccess.hasMagazine(magazine) ? magazine : ItemStack.f_41583_);
            return shot;
         }
      }
   }

   public void tickFromContraption(Level level, PitchOrientedContraptionEntity poce, BlockPos localPos) {
      super.tickFromContraption(level, poce, localPos);
      if (!level.f_46443_ && this.contraptionMagazineStateDiffers(poce.getContraption(), localPos)) {
         this.syncContraptionMagazineState(poce, localPos);
      }
   }

   public void refreshWorldMagazineState() {
      Level level = this.m_58904_();
      if (level != null && !level.f_46443_) {
         BlockState state = this.m_58900_();
         BlockState updated = state;
         if (state.m_61138_(ForbesBreechBlock.HAS_MAGAZINE)) {
            updated = (BlockState)state.m_61124_(ForbesBreechBlock.HAS_MAGAZINE, this.hasMagazine());
         }

         if (updated != state) {
            level.m_7731_(this.m_58899_(), updated, 3);
            this.m_155250_(updated);
         }

         this.m_6596_();
      }
   }

   public void syncContraptionMagazineState(PitchOrientedContraptionEntity poce, BlockPos localPos) {
      syncContraptionMagazineState(this, poce, localPos);
   }

   public static void syncContraptionMagazineState(ForbesBreechBlockEntity breech, PitchOrientedContraptionEntity poce, BlockPos localPos) {
      Contraption contraption = poce.getContraption();
      StructureBlockInfo info = (StructureBlockInfo)contraption.getBlocks().get(localPos);
      StructureBlockInfo updated = withMagazineState(info, breech.hasMagazine());
      if (updated != null) {
         if (updated != info) {
            contraption.getBlocks().put(localPos, updated);
            breech.m_155250_(updated.f_74676_());
         }

         BigCannonBlock.writeAndSyncSingleBlockData(breech, updated, poce, contraption);
      }
   }

   @Nullable
   private static StructureBlockInfo withMagazineState(@Nullable StructureBlockInfo info, boolean hasMagazine) {
      if (info != null && info.f_74676_().m_61138_(ForbesBreechBlock.HAS_MAGAZINE)) {
         BlockState updatedState = (BlockState)info.f_74676_().m_61124_(ForbesBreechBlock.HAS_MAGAZINE, hasMagazine);
         return updatedState == info.f_74676_() ? info : new StructureBlockInfo(info.f_74675_(), updatedState, info.f_74677_());
      } else {
         return info;
      }
   }

   private boolean contraptionMagazineStateDiffers(Contraption contraption, BlockPos localPos) {
      StructureBlockInfo info = (StructureBlockInfo)contraption.getBlocks().get(localPos);
      return info != null
         && info.f_74676_().m_61138_(ForbesBreechBlock.HAS_MAGAZINE)
         && (Boolean)info.f_74676_().m_61143_(ForbesBreechBlock.HAS_MAGAZINE) != this.hasMagazine();
   }
}
