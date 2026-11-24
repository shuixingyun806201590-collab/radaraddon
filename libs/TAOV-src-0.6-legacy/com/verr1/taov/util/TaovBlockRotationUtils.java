package com.verr1.taov.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public class TaovBlockRotationUtils {
   public static BlockPos toSouth(BlockPos offset, Direction facing) {
      if (offset == null) {
         return BlockPos.f_121853_;
      } else {
         facing = ensureHorizontal(facing);
         int stepsCW = clockwiseDistance(facing, Direction.SOUTH);
         return rotateY_CW(offset.m_123341_(), offset.m_123342_(), offset.m_123343_(), stepsCW);
      }
   }

   public static BlockPos fromSouth(BlockPos southOffset, Direction facing) {
      if (southOffset == null) {
         return BlockPos.f_121853_;
      } else {
         facing = ensureHorizontal(facing);
         int stepsCW = clockwiseDistance(Direction.SOUTH, facing);
         return rotateY_CW(southOffset.m_123341_(), southOffset.m_123342_(), southOffset.m_123343_(), stepsCW);
      }
   }

   private static Direction ensureHorizontal(Direction d) {
      if (d == null) {
         return Direction.SOUTH;
      } else {
         return d.m_122434_().m_122479_() ? d : Direction.SOUTH;
      }
   }

   private static int clockwiseDistance(Direction from, Direction to) {
      int fi = horizIndex(from);
      int ti = horizIndex(to);
      return ti - fi + 4 & 3;
   }

   private static int horizIndex(Direction d) {
      return switch (d) {
         case NORTH -> 0;
         case EAST -> 1;
         case SOUTH -> 2;
         case WEST -> 3;
         default -> 2;
      };
   }

   private static BlockPos rotateY_CW(int x, int y, int z, int quarterTurnsCW) {
      int t = (quarterTurnsCW % 4 + 4) % 4;

      return switch (t) {
         case 0 -> new BlockPos(x, y, z);
         case 1 -> new BlockPos(-z, y, x);
         case 2 -> new BlockPos(-x, y, -z);
         case 3 -> new BlockPos(z, y, -x);
         default -> new BlockPos(x, y, z);
      };
   }
}
