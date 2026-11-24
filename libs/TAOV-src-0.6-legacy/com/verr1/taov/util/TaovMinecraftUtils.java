package com.verr1.taov.util;

import com.mojang.datafixers.util.Pair;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.HolderSet.Named;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.shao.shaolib.ShaoLib;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class TaovMinecraftUtils {
   @NotNull
   public static BlockHitResult traverseDepth(
      ServerLevel level, Vec3 start, Vec3 direction, double totalDistance, double step, double depthTolerance, boolean useOnlyCache
   ) {
      IWorld world = useOnlyCache ? IWorld.ofCached(level, ShaoLib.WORKER) : IWorld.ofActual(level);
      MutableBlockPos mutablePos = new MutableBlockPos();
      Vec3 end = start.m_82549_(direction.m_82490_(totalDistance));
      double d = 0.0;

      while (d <= totalDistance - step) {
         Vec3 current = start.m_82549_(direction.m_82490_(d));
         mutablePos.m_122169_(current.f_82479_, current.f_82480_, current.f_82481_);
         int depth = IWorldContext.depthAt(mutablePos.m_123341_(), mutablePos.m_123343_(), world);
         if ((double)depth < depthTolerance) {
            return contain(mutablePos);
         }

         d += step;
      }

      return miss(end);
   }

   public static BlockHitResult contain(BlockPos pos) {
      return new BlockHitResult(Vec3.m_82512_(pos), Direction.UP, pos, false);
   }

   public static BlockHitResult miss(Vec3 containing) {
      return BlockHitResult.m_82426_(containing, Direction.UP, BlockPos.m_274446_(containing));
   }

   public static BlockState getOnlyCached(ServerLevel level, BlockPos pos) {
      return ShaoLib.getCached(level, pos).toDefaultState();
   }

   public static BlockState getActualOrCached(ServerLevel level, BlockPos pos) {
      return level.m_7232_(pos.m_123341_() >> 4, pos.m_123343_() >> 4) ? level.m_8055_(pos) : getOnlyCached(level, pos);
   }

   public static Vector3d toJOML(Direction direction) {
      return switch (direction) {
         case NORTH -> new Vector3d(0.0, 0.0, -1.0);
         case SOUTH -> new Vector3d(0.0, 0.0, 1.0);
         case WEST -> new Vector3d(-1.0, 0.0, 0.0);
         case EAST -> new Vector3d(1.0, 0.0, 0.0);
         case UP -> new Vector3d(0.0, 1.0, 0.0);
         case DOWN -> new Vector3d(0.0, -1.0, 0.0);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static Direction left(Direction direction) {
      return direction.m_122434_().m_122479_() ? direction.m_175364_(Axis.Y) : direction.m_175364_(Axis.X);
   }

   public static double computeCoupled(double fwd, double pvt, double coupledRatio) {
      return pvt * Math.min(1.0, Math.abs(fwd / coupledRatio));
   }

   public static boolean isChunkInShipyard(long chunkLong, ServerLevel level) {
      ChunkPos p = new ChunkPos(chunkLong);
      int chunkX = p.f_45578_;
      int chunkZ = p.f_45579_;
      return VSGameUtilsKt.isChunkInShipyard(level, chunkX, chunkZ);
   }

   public static boolean hasPermission(ServerPlayer player, int p) {
      return ControlCraftServer.INSTANCE.m_129944_(player.m_36316_()) >= p;
   }

   public static Pair<BlockPos, Holder<Structure>> findNearestStructureByTag(
      ServerLevel level, BlockPos origin, TagKey<Structure> structureTag, int searchRadius, boolean skipReferencedStructures
   ) {
      Registry<Structure> registry = level.m_9598_().m_175515_(Registries.f_256944_);
      Optional<Named<Structure>> optionalTagSet = registry.m_203431_(structureTag);
      if (optionalTagSet.isEmpty()) {
         return null;
      } else {
         HolderSet<Structure> holders = (HolderSet<Structure>)optionalTagSet.get();
         return level.m_7726_().m_8481_().m_223037_(level, holders, origin, searchRadius, skipReferencedStructures);
      }
   }
}
