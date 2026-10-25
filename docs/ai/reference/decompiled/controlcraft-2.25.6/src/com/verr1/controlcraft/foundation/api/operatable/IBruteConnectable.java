package com.verr1.controlcraft.foundation.api.operatable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public interface IBruteConnectable {
   void bruteDirectionalConnectWith(BlockPos var1, Direction var2, Direction var3);

   Direction getAlign();

   Direction getForward();
}
