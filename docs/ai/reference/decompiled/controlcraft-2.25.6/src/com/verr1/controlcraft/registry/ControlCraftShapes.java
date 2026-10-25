package com.verr1.controlcraft.registry;

import com.simibubi.create.AllShapes.Builder;
import com.simibubi.create.foundation.utility.VoxelShaper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ControlCraftShapes {
   public static final VoxelShape HALF_BOX_SHAPE = cuboid(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
   public static final VoxelShape CENTRAL_UNIT_SHAPE = cuboid(7.0, 7.0, 7.0, 9.0, 9.0, 9.0);
   public static final VoxelShape SMALL_ROD_SHAPE = cuboid(2.0, 0.0, 2.0, 14.0, 10.0, 14.0);
   public static final VoxelShape SCOPE_SHAPE = cuboid(1.0, 1.0, 1.0, 15.0, 13.0, 16.0);
   public static final VoxelShape FLAT_BASE_SHAPE = cuboid(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
   public static final VoxelShaper HALF_BOX_BASE = shape(HALF_BOX_SHAPE).forDirectional();
   public static final VoxelShaper DIRECTIONAL_ROD = shape(SMALL_ROD_SHAPE).forDirectional();
   public static final VoxelShaper SCOPE_SHAPE_FACE = shape(SCOPE_SHAPE).forDirectional();
   public static final VoxelShaper FLAT_BASE = shape(FLAT_BASE_SHAPE).forDirectional();

   private static VoxelShape cuboid(double x1, double y1, double z1, double x2, double y2, double z2) {
      return Block.m_49796_(x1, y1, z1, x2, y2, z2);
   }

   private static Builder shape(VoxelShape shape) {
      return new Builder(shape);
   }
}
