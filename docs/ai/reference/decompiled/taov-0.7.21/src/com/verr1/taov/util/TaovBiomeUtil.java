package com.verr1.taov.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.Climate.Sampler;
import net.minecraft.world.level.biome.Climate.TargetPoint;
import net.minecraft.world.phys.Vec3;

public class TaovBiomeUtil {
   public static Holder<Biome> getBiomeAt(ServerLevel level, BlockPos pos) {
      ServerChunkCache chunkSource = level.m_7726_();
      return chunkSource.m_8481_()
         .m_62218_()
         .m_203407_(
            QuartPos.m_175400_(pos.m_123341_()), QuartPos.m_175400_(pos.m_123342_()), QuartPos.m_175400_(pos.m_123343_()), chunkSource.m_214994_().m_224579_()
         );
   }

   public static Holder<Biome> getBiomeAt(ServerLevel level, Vec3 pos) {
      BlockPos posI = new BlockPos((int)pos.f_82479_, (int)pos.f_82480_, (int)pos.f_82481_);
      return getBiomeAt(level, posI);
   }

   public static float getContinentalness(ServerLevel level, BlockPos pos) {
      Sampler sampler = level.m_7726_().m_214994_().m_224579_();
      TargetPoint point = sampler.m_183445_(QuartPos.m_175400_(pos.m_123341_()), QuartPos.m_175400_(pos.m_123342_()), QuartPos.m_175400_(pos.m_123343_()));
      return Climate.m_186796_(point.f_187005_());
   }
}
