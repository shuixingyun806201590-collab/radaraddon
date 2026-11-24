package com.verr1.taov.items.resistance_detector;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class ResistanceDetectorItem extends Item {
   public ResistanceDetectorItem(Properties props) {
      super(props);
   }

   public static void addExplosionInfo(List<Component> tooltip, Level level, BlockPos pos, BlockState blockState) {
      if (!blockState.m_60795_()) {
         float resistance = blockState.m_60734_().m_7325_();
      }
   }
}
