package com.verr1.taov.util;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.verr1.taov.foundation.island.room.RoomEvalContext;
import com.verr1.taov.foundation.island.room.RoomRegistry;
import com.verr1.taov.foundation.island.room.RoomTypes;
import com.verr1.taov.foundation.island.room.RoomUnit;
import com.verr1.taov.index.TaovTags;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class TaovRoomUtil {
   public static boolean isClosedRoom(ServerLevel level, BlockPos a, BlockPos b, int step) {
      step = Math.max(1, step);
      int minX = Math.min(a.m_123341_(), b.m_123341_());
      int minY = Math.min(a.m_123342_(), b.m_123342_());
      int minZ = Math.min(a.m_123343_(), b.m_123343_());
      int maxX = Math.max(a.m_123341_(), b.m_123341_());
      int maxY = Math.max(a.m_123342_(), b.m_123342_());
      int maxZ = Math.max(a.m_123343_(), b.m_123343_());
      return checkFaceX(level, minX - 1, minY, maxY, minZ, maxZ, Direction.EAST, step)
         && checkFaceX(level, maxX + 1, minY, maxY, minZ, maxZ, Direction.WEST, step)
         && checkFaceY(level, minY - 1, minX, maxX, minZ, maxZ, Direction.UP, step)
         && checkFaceY(level, maxY + 1, minX, maxX, minZ, maxZ, Direction.DOWN, step)
         && checkFaceZ(level, minZ - 1, minX, maxX, minY, maxY, Direction.SOUTH, step)
         && checkFaceZ(level, maxZ + 1, minX, maxX, minY, maxY, Direction.NORTH, step);
   }

   public static boolean checkFaceX(Level level, int x, int minY, int maxY, int minZ, int maxZ, Direction faceTowardInside, int step) {
      MutableBlockPos pos = new MutableBlockPos();
      return checkSampled2D(minY, maxY, minZ, maxZ, step, (y, z) -> {
         pos.m_122178_(x, y, z);
         return isSealedAt(level, pos, faceTowardInside);
      });
   }

   public static boolean checkFaceY(Level level, int y, int minX, int maxX, int minZ, int maxZ, Direction faceTowardInside, int step) {
      MutableBlockPos pos = new MutableBlockPos();
      return checkSampled2D(minX, maxX, minZ, maxZ, step, (x, z) -> {
         pos.m_122178_(x, y, z);
         return isSealedAt(level, pos, faceTowardInside);
      });
   }

   public static boolean checkFaceZ(Level level, int z, int minX, int maxX, int minY, int maxY, Direction faceTowardInside, int step) {
      MutableBlockPos pos = new MutableBlockPos();
      return checkSampled2D(minX, maxX, minY, maxY, step, (x, y) -> {
         pos.m_122178_(x, y, z);
         return isSealedAt(level, pos, faceTowardInside);
      });
   }

   public static boolean isSealedAt(Level level, BlockPos pos, Direction faceTowardInside) {
      if (!level.m_46805_(pos)) {
         return false;
      } else {
         BlockState state = level.m_8055_(pos);
         return canSeal(level, pos, state, faceTowardInside);
      }
   }

   public static boolean checkSampled2D(int minA, int maxA, int minB, int maxB, int step, TaovRoomUtil.Sample2DPredicate predicate) {
      step = Math.max(1, step);
      int a = minA;

      while (a <= maxA) {
         int b = minB;

         while (b <= maxB) {
            if (!predicate.test(a, b)) {
               return false;
            }

            if (b == maxB) {
               break;
            }

            b += step;
            if (b > maxB) {
               b = maxB;
            }
         }

         if (a == maxA) {
            break;
         }

         a += step;
         if (a > maxA) {
            a = maxA;
         }
      }

      return true;
   }

   public static boolean canSeal(Level level, BlockPos pos, BlockState state, Direction faceTowardInside) {
      return !state.m_60795_();
   }

   public static boolean canCreateRoom(BlockPos a, BlockPos b) {
      int minX = Math.min(a.m_123341_(), b.m_123341_());
      int minY = Math.min(a.m_123342_(), b.m_123342_());
      int minZ = Math.min(a.m_123343_(), b.m_123343_());
      int maxX = Math.max(a.m_123341_(), b.m_123341_());
      int maxY = Math.max(a.m_123342_(), b.m_123342_());
      int maxZ = Math.max(a.m_123343_(), b.m_123343_());
      return maxZ - minZ <= 21 && maxX - minX <= 21 && maxY - minY >= 1 && maxY - minY < 7;
   }

   public static RoomUnit checkRoom(ServerLevel level, BlockPos minPos, BlockPos maxPos, RoomTypes type) {
      RoomUnit room = type.createInstance();
      room.type = type;
      RoomEvalContext context = checkRoomForContext(minPos, maxPos, level);
      room.updateByContext(context);
      return room;
   }

   public static RoomEvalContext checkRoomForContext(BlockPos minPos, BlockPos maxPos, ServerLevel level) {
      int minX = minPos.m_123341_();
      int minY = minPos.m_123342_();
      int minZ = minPos.m_123343_();
      int maxX = maxPos.m_123341_();
      int maxY = maxPos.m_123342_();
      int maxZ = maxPos.m_123343_();
      RoomEvalContext context = new RoomEvalContext();
      context.isBroken = !isClosedRoom(level, minPos, maxPos, 5);
      int xSpan = maxX - minX + 1;
      int ySpan = maxY - minY + 1;
      int zSpan = maxZ - minZ + 1;
      context.area = (double)(xSpan * zSpan);
      double volume = context.area * (double)ySpan;
      int airCounts = 0;
      double rawComfortableness = 0.0;
      double rawLuxyriness = 0.0;
      double rawCapacity = 0.0;

      for (int x = minX; x <= maxX; x++) {
         for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
               BlockPos pos = new BlockPos(x, y, z);
               BlockState state = level.m_8055_(pos);
               if (state.m_60795_()) {
                  airCounts++;
               } else {
                  if (state.m_204336_(TaovTags.TaovBlockTags.TRASH)) {
                     rawComfortableness -= 250.0;
                  }

                  if (state.m_204336_(TaovTags.TaovBlockTags.COMFORTABLE_DECO)) {
                     rawComfortableness += 25.0;
                  }

                  if (state.m_204336_(TaovTags.TaovBlockTags.COMFORTABLE_FURNITURE)) {
                     rawComfortableness += 100.0;
                  } else if (state.m_204336_(TaovTags.TaovBlockTags.LUXURY_FURNITURE)) {
                     rawLuxyriness += 100.0;
                  } else if (state.m_60734_() instanceof BedBlock) {
                     context.capacity++;
                  } else if (state.m_60734_() instanceof SeatBlock) {
                     context.passengers++;
                  }
               }
            }
         }
      }

      context.capacity /= 2;
      context.airRatio = (double)airCounts / volume;
      double airRatioCoef = getAirRatioModifier(context.airRatio);
      context.capacity = Math.min(context.capacity, 4);
      context.comfortableness = rawComfortableness * airRatioCoef / context.area / (double)Math.max(1, context.capacity);
      context.luxuriness = rawLuxyriness * airRatioCoef / context.area;
      if (context.isBroken) {
         context.luxuriness /= 5.0;
         context.comfortableness /= 10.0;
         context.capacity = 0;
         context.passengers = 0;
      }

      return context;
   }

   public static double getAirRatioModifier(double x) {
      return Math.max(Math.min(1.0, x * (1.0 - x) * (x + 0.362)), 0.0);
   }

   public static Optional<RoomUnit> tryCreateRoom(ServerLevel level, BlockPos a, BlockPos b, RoomTypes type) {
      if (!canCreateRoom(a, b)) {
         return Optional.empty();
      } else {
         BlockPos min = getMinPos(a, b);
         BlockPos max = getMaxPos(a, b);
         OptionalLong idOpt = RoomRegistry.get(level).tryRegister(min, max);
         if (idOpt.isEmpty()) {
            return Optional.empty();
         } else {
            RoomUnit room = checkRoom(level, min, max, type);
            room.roomId = idOpt.getAsLong();
            return Optional.of(room);
         }
      }
   }

   public static AABB getAABBFromPos(BlockPos a, BlockPos b) {
      int minX = Math.min(a.m_123341_(), b.m_123341_());
      int minY = Math.min(a.m_123342_(), b.m_123342_());
      int minZ = Math.min(a.m_123343_(), b.m_123343_());
      int maxX = Math.max(a.m_123341_(), b.m_123341_());
      int maxY = Math.max(a.m_123342_(), b.m_123342_());
      int maxZ = Math.max(a.m_123343_(), b.m_123343_());
      return new AABB((double)minX, (double)minY, (double)minZ, (double)maxX, (double)maxY, (double)maxZ);
   }

   public static BlockPos getMinPos(BlockPos a, BlockPos b) {
      int minX = Math.min(a.m_123341_(), b.m_123341_());
      int minY = Math.min(a.m_123342_(), b.m_123342_());
      int minZ = Math.min(a.m_123343_(), b.m_123343_());
      return new BlockPos(minX, minY, minZ);
   }

   public static BlockPos getMaxPos(BlockPos a, BlockPos b) {
      int maxX = Math.max(a.m_123341_(), b.m_123341_());
      int maxY = Math.max(a.m_123342_(), b.m_123342_());
      int maxZ = Math.max(a.m_123343_(), b.m_123343_());
      return new BlockPos(maxX, maxY, maxZ);
   }

   @FunctionalInterface
   public interface Sample2DPredicate {
      boolean test(int var1, int var2);
   }
}
