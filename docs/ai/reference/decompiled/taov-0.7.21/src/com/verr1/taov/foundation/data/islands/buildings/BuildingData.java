package com.verr1.taov.foundation.data.islands.buildings;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public abstract class BuildingData {
   public static final Serializer<BuildingData> SER = SerializeUtils.of(BuildingData::serialize, BuildingData::deserialize);
   public BuildingType type;
   public BlockPos pos;
   public int level;
   public double progress;

   protected BuildingData(BuildingType type, BlockPos pos, int level, double progress) {
      this.type = type;
      this.pos = pos;
      this.level = level;
      this.progress = progress;
   }

   protected abstract void writeExtra(CompoundTag var1);

   protected abstract void readExtra(CompoundTag var1);

   public void additionalChangeWhenUpgrade(BuildingData data) {
   }

   public final CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("type", SerializeUtils.ofEnum(BuildingType.class).serialize(this.type));
      tag.m_128365_("pos", SerializeUtils.BLOCK_POS.serialize(this.pos));
      tag.m_128405_("level", this.level);
      tag.m_128347_("progress", this.progress);
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static BuildingData deserialize(CompoundTag tag) {
      BuildingType type = (BuildingType)SerializeUtils.ofEnum(BuildingType.class).deserialize(tag.m_128469_("type"));
      BlockPos pos = (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("pos"));
      int level = tag.m_128451_("level");
      double progress = tag.m_128459_("progress");
      BuildingData data = type.getData(type, pos, level, progress);
      data.readExtra(tag.m_128469_("extra"));
      return data;
   }
}
