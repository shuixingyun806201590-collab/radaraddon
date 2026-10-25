package com.verr1.taov.foundation.type.math;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.ChunkPos;

public record RegionAB(int minX, int minZ, int maxX, int maxZ) {
   public static final Codec<RegionAB> CODEC = RecordCodecBuilder.create(
      i -> i.group(
               Codec.INT.fieldOf("x1").forGetter(RegionAB::minX),
               Codec.INT.fieldOf("z1").forGetter(RegionAB::minZ),
               Codec.INT.fieldOf("x2").forGetter(RegionAB::maxX),
               Codec.INT.fieldOf("z2").forGetter(RegionAB::maxZ)
            )
            .apply(i, RegionAB::new)
   );

   public RegionAB(int minX, int minZ, int maxX, int maxZ) {
      int ax = minX;
      int az = minZ;
      int bx = maxX;
      int bz = maxZ;
      if (minX > maxX) {
         ax = maxX;
         bx = minX;
      }

      if (minZ > maxZ) {
         az = maxZ;
         bz = minZ;
      }

      this.minX = ax;
      this.minZ = az;
      this.maxX = bx;
      this.maxZ = bz;
   }

   public int widthX() {
      return this.maxX - this.minX + 1;
   }

   public int widthZ() {
      return this.maxZ - this.minZ + 1;
   }

   public long area() {
      return (long)this.widthX() * (long)this.widthZ();
   }

   public boolean containsPoint(int x, int z) {
      return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
   }

   public boolean containsPos(BlockPos pos) {
      return this.containsPoint(pos.m_123341_(), pos.m_123343_());
   }

   public boolean containsRegion(RegionAB other) {
      return other.minX >= this.minX && other.maxX <= this.maxX && other.minZ >= this.minZ && other.maxZ <= this.maxZ;
   }

   public boolean intersects(RegionAB other) {
      return this.maxX >= other.minX && this.minX <= other.maxX && this.maxZ >= other.minZ && this.minZ <= other.maxZ;
   }

   public RegionAB translate(int dx, int dz) {
      return new RegionAB(this.minX + dx, this.minZ + dz, this.maxX + dx, this.maxZ + dz);
   }

   public RegionAB inflate(int dx, int dz) {
      return new RegionAB(this.minX - dx, this.minZ - dz, this.maxX + dx, this.maxZ + dz);
   }

   public RegionAB expandToInclude(int x, int z) {
      return new RegionAB(Math.min(this.minX, x), Math.min(this.minZ, z), Math.max(this.maxX, x), Math.max(this.maxZ, z));
   }

   public RegionAB union(RegionAB other) {
      return new RegionAB(Math.min(this.minX, other.minX), Math.min(this.minZ, other.minZ), Math.max(this.maxX, other.maxX), Math.max(this.maxZ, other.maxZ));
   }

   public RegionAB intersection(RegionAB other) {
      int nx1 = Math.max(this.minX, other.minX);
      int nz1 = Math.max(this.minZ, other.minZ);
      int nx2 = Math.min(this.maxX, other.maxX);
      int nz2 = Math.min(this.maxZ, other.maxZ);
      return nx1 <= nx2 && nz1 <= nz2 ? new RegionAB(nx1, nz1, nx2, nz2) : null;
   }

   public CompoundTag toTag() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("x1", this.minX);
      tag.m_128405_("z1", this.minZ);
      tag.m_128405_("x2", this.maxX);
      tag.m_128405_("z2", this.maxZ);
      return tag;
   }

   public static RegionAB fromTag(CompoundTag tag) {
      return tag == null ? null : new RegionAB(tag.m_128451_("x1"), tag.m_128451_("z1"), tag.m_128451_("x2"), tag.m_128451_("z2"));
   }

   public void write(FriendlyByteBuf buf) {
      buf.writeInt(this.minX);
      buf.writeInt(this.minZ);
      buf.writeInt(this.maxX);
      buf.writeInt(this.maxZ);
   }

   public static RegionAB read(FriendlyByteBuf buf) {
      return new RegionAB(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt());
   }

   public static RegionAB from(BlockPos a, BlockPos b) {
      return new RegionAB(a.m_123341_(), a.m_123343_(), b.m_123341_(), b.m_123343_());
   }

   public static RegionAB fromChunks(ChunkPos a, ChunkPos b) {
      int ax1 = a.m_45604_();
      int az1 = a.m_45605_();
      int ax2 = a.m_45608_();
      int az2 = a.m_45609_();
      int bx1 = b.m_45604_();
      int bz1 = b.m_45605_();
      int bx2 = b.m_45608_();
      int bz2 = b.m_45609_();
      return new RegionAB(Math.min(ax1, bx1), Math.min(az1, bz1), Math.max(ax2, bx2), Math.max(az2, bz2));
   }

   public static RegionAB centered(int cx, int cz, int halfW, int halfH) {
      return new RegionAB(cx - halfW, cz - halfH, cx + halfW, cz + halfH);
   }

   public void forEachXZ(BiConsumer<Integer, Integer> action) {
      for (int z = this.minZ; z <= this.maxZ; z++) {
         for (int x = this.minX; x <= this.maxX; x++) {
            action.accept(x, z);
         }
      }
   }
}
