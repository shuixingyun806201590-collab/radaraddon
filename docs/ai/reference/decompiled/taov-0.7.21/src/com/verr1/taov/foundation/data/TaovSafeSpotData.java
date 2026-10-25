package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovSafeSpotData {
   public static final Serializer<TaovSafeSpotData> SER = SerializeUtils.of(TaovSafeSpotData::serialize, TaovSafeSpotData::deserialize);
   public int range;
   @NotNull
   public String name;
   public int harborLevel;
   public double upgradeProgress;
   public BlockPos pos = BlockPos.f_121853_;
   public String owner = "";
   public boolean claimed;
   public boolean isCapital;

   public TaovSafeSpotData(
      int range, @NotNull String name, int harborLevel, double upgradeProgress, BlockPos pos, String owner, boolean claimed, boolean isCapital
   ) {
      this.range = range;
      this.name = Objects.requireNonNull(name);
      this.harborLevel = harborLevel;
      this.upgradeProgress = upgradeProgress;
      this.pos = pos;
      this.owner = owner;
      this.claimed = claimed;
      this.isCapital = isCapital;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("range", SerializeUtils.INT.serialize(this.range))
         .withString("name", this.name)
         .withCompound("harborLevel", SerializeUtils.INT.serialize(this.harborLevel))
         .withCompound("upgradeProgress", SerializeUtils.DOUBLE.serialize(this.upgradeProgress))
         .withCompound("blockPos", SerializeUtils.BLOCK_POS.serialize(this.pos))
         .withString("owner", this.owner)
         .withCompound("claimed", SerializeUtils.BOOLEAN.serialize(this.claimed))
         .withCompound("isCapital", SerializeUtils.BOOLEAN.serialize(this.isCapital))
         .build();
   }

   public static TaovSafeSpotData deserialize(CompoundTag tag) {
      return new TaovSafeSpotData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("range")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("harborLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("upgradeProgress")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("blockPos")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("owner")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("claimed")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isCapital"))
      );
   }

   public static TaovSafeSpotData getDefault() {
      return new TaovSafeSpotData(210, "default", 1, 0.0, BlockPos.f_121853_, "", false, false);
   }
}
