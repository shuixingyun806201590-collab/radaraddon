package com.verr1.taov.unstable.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class AIPersistentData {
   public static final Serializer<AIPersistentData> SER = SerializeUtils.of(AIPersistentData::serialize, AIPersistentData::deserialize);
   @NotNull
   public final BlockPos center;
   @NotNull
   public final SchematicKey storageSchematic;

   public AIPersistentData(@NotNull BlockPos center, @NotNull SchematicKey key) {
      this.center = Objects.requireNonNull(center);
      this.storageSchematic = Objects.requireNonNull(key);
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("pos", SerializeUtils.LONG.serialize(this.center.m_121878_()))
         .withCompound("key", this.storageSchematic.serialize())
         .build();
   }

   public static AIPersistentData deserialize(CompoundTag tag) {
      return new AIPersistentData(
         BlockPos.m_122022_((Long)SerializeUtils.LONG.deserialize(tag.m_128469_("pos"))), SchematicKey.deserialize(tag.m_128469_("key"))
      );
   }
}
