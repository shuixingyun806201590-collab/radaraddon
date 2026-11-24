package com.verr1.taov.foundation.island.gui;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public record IslandLocationRecord(String name1, String name2, BlockPos pos, int level, double distance) {
   public static final Serializer<IslandLocationRecord> SER = SerializeUtils.of(IslandLocationRecord::serialize, IslandLocationRecord::deserialize);

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("name1", SerializeUtils.STRING.serialize(this.name1))
         .withCompound("name2", SerializeUtils.STRING.serialize(this.name2))
         .withCompound("pos", SerializeUtils.BLOCK_POS.serialize(this.pos))
         .withCompound("level", SerializeUtils.INT.serialize(this.level))
         .withCompound("distance", SerializeUtils.DOUBLE.serialize(this.distance))
         .build();
   }

   public static IslandLocationRecord deserialize(CompoundTag tag) {
      return new IslandLocationRecord(
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name1")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name2")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("pos")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("level")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("distance"))
      );
   }
}
