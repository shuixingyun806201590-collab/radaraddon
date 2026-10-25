package com.verr1.taov.blocks;

import java.util.List;
import net.minecraft.core.BlockPos;

public interface IWorkPos {
   List<BlockPos> getAllWorkPos();

   void setAllWorkPos(List<BlockPos> var1);
}
