package com.verr1.taov.blocks.gun.machine;

import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

public class MachineGunValueBoxTransform extends CenteredSideValueBoxTransform {
   private final boolean left;

   public MachineGunValueBoxTransform(boolean left) {
      super((state, dir) -> state.m_61143_(BlockStateProperties.f_61372_) == dir);
      this.left = left;
   }

   protected Vec3 getSouthLocation() {
      double xOffset = this.left ? -4.0 : 4.0;
      return VecHelper.voxelSpace(8.0 + xOffset, 8.0, 15.5);
   }
}
