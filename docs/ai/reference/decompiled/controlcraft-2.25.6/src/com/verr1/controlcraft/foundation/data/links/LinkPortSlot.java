package com.verr1.controlcraft.foundation.data.links;

import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform.Sided;
import com.simibubi.create.foundation.utility.VecHelper;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.phys.Vec3;

public class LinkPortSlot extends Sided {
   private float y = 8.0F;
   private float x = 3.0F;
   private float z = 0.0F;

   public LinkPortSlot(float x, float y, float z) {
      this.y = y;
      this.x = x;
      this.z = z;
   }

   protected Vec3 getSouthLocation() {
      int signY = this.direction == Direction.DOWN ? -1 : 1;
      int signX = this.direction == Direction.DOWN ? 1 : (this.direction.m_122421_() == AxisDirection.POSITIVE ? 1 : -1);
      return VecHelper.voxelSpace((double)(8.0F + (float)signX * this.x), (double)(8.0F + (float)signY * this.y), (double)(8.0F + this.z));
   }
}
