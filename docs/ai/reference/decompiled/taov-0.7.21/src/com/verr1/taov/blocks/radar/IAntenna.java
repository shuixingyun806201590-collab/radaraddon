package com.verr1.taov.blocks.radar;

import net.minecraft.core.BlockPos;

public interface IAntenna {
   IAntennaViewProvider createViewProvider();

   String viewProviderType();

   double mainPedalWidth();

   double maxDistance();

   String token();

   BlockPos antennaPosition();
}
