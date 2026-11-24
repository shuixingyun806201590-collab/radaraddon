package com.verr1.taov.util;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public class TaovBlockInteractionUtil {
   public static Vec3 rotateHitVec(Vec3 local, Direction facing) {
      Vec3 hitVec = new Vec3(local.f_82479_, local.f_82480_, local.f_82481_);
      switch (facing) {
         case NORTH:
            hitVec = new Vec3(1.0 - local.f_82479_, local.f_82480_, 1.0 - local.f_82481_);
            break;
         case EAST:
            hitVec = new Vec3(1.0 - local.f_82481_, local.f_82480_, local.f_82479_);
         case SOUTH:
         default:
            break;
         case WEST:
            hitVec = new Vec3(local.f_82481_, local.f_82480_, 1.0 - local.f_82479_);
      }

      return hitVec;
   }
}
