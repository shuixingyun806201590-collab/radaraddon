package com.verr1.taov.experimental_island.domain;

import java.util.ArrayList;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public record HorizontalBounds(int minX, int maxX, int minZ, int maxZ) {
   public HorizontalBounds(int minX, int maxX, int minZ, int maxZ) {
      if (minX <= maxX && minZ <= maxZ) {
         this.minX = minX;
         this.maxX = maxX;
         this.minZ = minZ;
         this.maxZ = maxZ;
      } else {
         throw new IllegalArgumentException("invalid horizontal bounds");
      }
   }

   public static HorizontalBounds single(BlockPos pos) {
      return new HorizontalBounds(pos.m_123341_(), pos.m_123341_(), pos.m_123343_(), pos.m_123343_());
   }

   public static HorizontalBounds from(Collection<BlockPos> cells) {
      if (cells != null && !cells.isEmpty()) {
         int minX = Integer.MAX_VALUE;
         int maxX = Integer.MIN_VALUE;
         int minZ = Integer.MAX_VALUE;
         int maxZ = Integer.MIN_VALUE;

         for (BlockPos cell : cells) {
            minX = Math.min(minX, cell.m_123341_());
            maxX = Math.max(maxX, cell.m_123341_());
            minZ = Math.min(minZ, cell.m_123343_());
            maxZ = Math.max(maxZ, cell.m_123343_());
         }

         return new HorizontalBounds(minX, maxX, minZ, maxZ);
      } else {
         return new HorizontalBounds(0, 0, 0, 0);
      }
   }

   public HorizontalBounds move(int dx, int dz) {
      return new HorizontalBounds(this.minX + dx, this.maxX + dx, this.minZ + dz, this.maxZ + dz);
   }

   public HorizontalBounds expand(int radius) {
      return new HorizontalBounds(this.minX - radius, this.maxX + radius, this.minZ - radius, this.maxZ + radius);
   }

   public boolean intersects(HorizontalBounds other) {
      return other != null && this.minX <= other.maxX && this.maxX >= other.minX && this.minZ <= other.maxZ && this.maxZ >= other.minZ;
   }

   public int width() {
      return this.maxX - this.minX + 1;
   }

   public int depth() {
      return this.maxZ - this.minZ + 1;
   }

   public Collection<Long> coveringChunks() {
      ArrayList<Long> chunks = new ArrayList<>();
      int minChunkX = this.minX >> 4;
      int maxChunkX = this.maxX >> 4;
      int minChunkZ = this.minZ >> 4;
      int maxChunkZ = this.maxZ >> 4;

      for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
         for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            chunks.add(ChunkPos.m_45589_(chunkX, chunkZ));
         }
      }

      return chunks;
   }
}
