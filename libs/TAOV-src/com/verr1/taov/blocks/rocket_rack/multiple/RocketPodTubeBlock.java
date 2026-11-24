package com.verr1.taov.blocks.rocket_rack.multiple;

import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class RocketPodTubeBlock extends FullRotationBlock {
   public static String ID = "rocket_pod_tube";

   public RocketPodTubeBlock(Properties properties) {
      super(properties);
   }

   public static boolean filterItem(ItemStack stack) {
      return stack.m_150930_(TaovWeaponBlocks.ROCKET_POD_TUBE.m_5456_());
   }
}
