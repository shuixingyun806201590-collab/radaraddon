package com.verr1.taov.foundation.island.room;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;

public class RoomBounds {
   public final BlockPos min;
   public final BlockPos max;

   public RoomBounds(BlockPos min, BlockPos max) {
      this.min = min;
      this.max = max;
   }

   public boolean overlaps(RoomBounds other) {
      return this.min.m_123341_() <= other.max.m_123341_()
         && this.max.m_123341_() >= other.min.m_123341_()
         && this.min.m_123342_() <= other.max.m_123342_()
         && this.max.m_123342_() >= other.min.m_123342_()
         && this.min.m_123343_() <= other.max.m_123343_()
         && this.max.m_123343_() >= other.min.m_123343_();
   }

   public AABB toAABB() {
      return new AABB(
         (double)this.min.m_123341_(),
         (double)this.min.m_123342_(),
         (double)this.min.m_123343_(),
         (double)this.max.m_123341_(),
         (double)this.max.m_123342_(),
         (double)this.max.m_123343_()
      );
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("Min", SerializeUtils.BLOCK_POS.serialize(this.min));
      tag.m_128365_("Max", SerializeUtils.BLOCK_POS.serialize(this.max));
      return tag;
   }

   public static RoomBounds deserialize(CompoundTag tag) {
      BlockPos min = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("Min"));
      BlockPos max = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("Max"));
      return new RoomBounds(min, max);
   }
}
