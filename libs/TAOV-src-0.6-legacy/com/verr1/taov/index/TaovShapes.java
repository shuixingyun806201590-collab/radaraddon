package com.verr1.taov.index;

import com.simibubi.create.AllShapes.Builder;
import com.simibubi.create.foundation.utility.VoxelShaper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TaovShapes {
   public static final VoxelShape SAFE_HARBOR = cuboid(0.0, 5.0, 11.0, 16.0, 16.0, 16.0);
   public static final VoxelShaper SAFE_HARBOR_SHAPE = shape(SAFE_HARBOR).forDirectional();

   private static VoxelShape cuboid(double x1, double y1, double z1, double x2, double y2, double z2) {
      return Block.m_49796_(x1, y1, z1, x2, y2, z2);
   }

   private static Builder shape(VoxelShape shape) {
      return new Builder(shape);
   }
}
