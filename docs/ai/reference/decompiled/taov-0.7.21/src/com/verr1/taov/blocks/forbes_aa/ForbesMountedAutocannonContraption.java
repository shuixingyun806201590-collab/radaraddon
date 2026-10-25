package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.content.contraptions.AssemblyException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;

public class ForbesMountedAutocannonContraption extends MountedAutocannonContraption {
   public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
      boolean assembled = super.assemble(level, pos);
      if (!assembled) {
         return false;
      } else {
         this.validateForbesLayout();
         return true;
      }
   }

   private void validateForbesLayout() throws AssemblyException {
      Map<BlockPos, StructureBlockInfo> blocks = this.getBlocks();
      BlockPos breechPos = this.getStartPos();
      StructureBlockInfo breechInfo = blocks.get(breechPos);
      if (breechInfo != null && breechInfo.f_74676_().m_60734_() instanceof ForbesBreechBlock) {
         int breeches = 0;

         for (StructureBlockInfo info : blocks.values()) {
            Block block = info.f_74676_().m_60734_();
            if (block instanceof ForbesBreechBlock) {
               breeches++;
            }

            if (!(block instanceof ForbesBreechBlock) && !(block instanceof ForbesRecoilSpringBlock) && !(block instanceof ForbesBarrelBlock)) {
               throw invalidForbesLayout("Forbes AA gun cannot mix non-Forbes autocannon blocks");
            }
         }

         if (breeches != 1) {
            throw invalidForbesLayout("Forbes AA gun needs exactly one Forbes breech");
         } else {
            Direction facing = (Direction)breechInfo.f_74676_().m_61143_(ForbesBreechBlock.f_52588_);
            Set<BlockPos> expected = new HashSet<>();
            expected.add(breechPos);
            BlockPos springPos = breechPos.m_121945_(facing);
            if (!isBlock(blocks, springPos, ForbesRecoilSpringBlock.class)) {
               throw invalidForbesLayout("Forbes breech must feed into a recoil spring");
            } else {
               expected.add(springPos);
               BlockPos barrelPos = springPos.m_121945_(facing);

               int barrels;
               for (barrels = 0; isBlock(blocks, barrelPos, ForbesBarrelBlock.class); barrelPos = barrelPos.m_121945_(facing)) {
                  expected.add(barrelPos);
                  barrels++;
               }

               if (barrels < 1) {
                  throw invalidForbesLayout("Forbes recoil spring must feed into at least one barrel");
               } else if (expected.size() != blocks.size()) {
                  throw invalidForbesLayout("Forbes AA gun must be breech, recoil spring, then a straight barrel chain");
               }
            }
         }
      } else {
         throw invalidForbesLayout("Forbes AA gun needs exactly one Forbes breech");
      }
   }

   private static boolean isBlock(Map<BlockPos, StructureBlockInfo> blocks, BlockPos pos, Class<? extends Block> blockClass) {
      StructureBlockInfo info = blocks.get(pos);
      return info != null && blockClass.isInstance(info.f_74676_().m_60734_());
   }

   private static AssemblyException invalidForbesLayout(String message) {
      return new AssemblyException(Component.m_237113_(message));
   }
}
