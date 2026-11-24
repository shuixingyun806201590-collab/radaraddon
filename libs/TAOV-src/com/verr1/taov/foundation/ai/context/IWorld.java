package com.verr1.taov.foundation.ai.context;

import com.verr1.taov.TaovServer;
import com.verr1.taov.workers.NavalClearanceCacheWorker;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.shao.shaolib.caching.ChunkCacheWorker;
import net.shao.shaolib.caching.data.BlockType;

public interface IWorld {
   ResourceKey<Level> dimension();

   int getHeight(Types var1, int var2, int var3);

   FluidState getFluidState(BlockPos var1);

   int getMinBuildHeight();

   BlockState getBlockState(BlockPos var1);

   default int getDepth(int x, int z) {
      return IWorldContext.depthAt(x, z, this);
   }

   default NavalClearanceCacheWorker.ClearanceGetResult getDepthClearance(int x, int z) {
      return TaovServer.CLEARANCE_WORKER.getAsync(x, z, this);
   }

   static IWorld ofActual(final Level level) {
      return new IWorld() {
         @Override
         public ResourceKey<Level> dimension() {
            return level.m_46472_();
         }

         @Override
         public int getHeight(Types type, int x, int z) {
            return level.m_6924_(type, x, z);
         }

         @Override
         public FluidState getFluidState(BlockPos pos) {
            return level.m_6425_(pos);
         }

         @Override
         public int getMinBuildHeight() {
            return level.m_141937_();
         }

         @Override
         public BlockState getBlockState(BlockPos pos) {
            return level.m_8055_(pos);
         }
      };
   }

   static IWorld ofLoaded(final Level level) {
      return new IWorld() {
         @Override
         public ResourceKey<Level> dimension() {
            return level.m_46472_();
         }

         @Override
         public int getHeight(Types type, int x, int z) {
            return !level.m_7232_(x >> 4, z >> 4) ? this.getMinBuildHeight() : level.m_6924_(type, x, z);
         }

         @Override
         public FluidState getFluidState(BlockPos pos) {
            return !level.m_7232_(pos.m_123341_() >> 4, pos.m_123343_() >> 4) ? Fluids.f_76191_.m_76145_() : level.m_6425_(pos);
         }

         @Override
         public int getMinBuildHeight() {
            return level.m_141937_();
         }

         @Override
         public BlockState getBlockState(BlockPos pos) {
            return !level.m_7232_(pos.m_123341_() >> 4, pos.m_123343_() >> 4) ? Blocks.f_50069_.m_49966_() : level.m_8055_(pos);
         }
      };
   }

   static IWorld ofCached(final ServerLevel level, final ChunkCacheWorker worker) {
      return new IWorld() {
         @Override
         public ResourceKey<Level> dimension() {
            return level.m_46472_();
         }

         @Override
         public int getHeight(Types type, int x, int z) {
            return type != Types.WORLD_SURFACE && type != Types.WORLD_SURFACE_WG ? worker.getSolidHeight(level, x, z) : worker.getNonAirHeight(level, x, z);
         }

         @Override
         public FluidState getFluidState(BlockPos pos) {
            return worker.getBlock(level, pos) == BlockType.LIQUID ? Fluids.f_76193_.m_76145_() : Fluids.f_76191_.m_76145_();
         }

         @Override
         public int getMinBuildHeight() {
            return level.m_141937_();
         }

         @Override
         public BlockState getBlockState(BlockPos pos) {
            return worker.getBlock(level, pos).toDefaultState();
         }
      };
   }

   static IWorld ofActualOrCached(final ServerLevel level, final ChunkCacheWorker worker) {
      return new IWorld() {
         final IWorld cached = IWorld.ofCached(level, worker);
         final IWorld actual = IWorld.ofActual(level);

         private boolean hasChunk(int x, int z) {
            return level.m_7232_(x >> 4, z >> 4);
         }

         private IWorld dispatch(int x, int z) {
            return this.hasChunk(x, z) ? this.actual : this.cached;
         }

         @Override
         public ResourceKey<Level> dimension() {
            return level.m_46472_();
         }

         @Override
         public int getHeight(Types type, int x, int z) {
            return this.dispatch(x, z).getHeight(type, x, z);
         }

         @Override
         public FluidState getFluidState(BlockPos pos) {
            return this.dispatch(pos.m_123341_(), pos.m_123343_()).getFluidState(pos);
         }

         @Override
         public int getMinBuildHeight() {
            return level.m_141937_();
         }

         @Override
         public BlockState getBlockState(BlockPos pos) {
            return this.dispatch(pos.m_123341_(), pos.m_123343_()).getBlockState(pos);
         }
      };
   }
}
