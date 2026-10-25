package com.verr1.taov.unstable.data.v1;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class AIPersistentDataV1 {
   public static final Serializer<AIPersistentDataV1> SER = SerializeUtils.of(AIPersistentDataV1::serialize, AIPersistentDataV1::deserialize);
   public final BlockPos center;
   public final SchematicKey key;

   public AIPersistentDataV1(BlockPos center, SchematicKey key) {
      this.center = center;
      this.key = key;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("pos", SerializeUtils.LONG.serialize(this.center.m_121878_()))
         .withCompound("key", this.key.serialize())
         .build();
   }

   public static AIPersistentDataV1 deserialize(CompoundTag tag) {
      return new AIPersistentDataV1(
         BlockPos.m_122022_((Long)SerializeUtils.LONG.deserialize(tag.m_128469_("pos"))), SchematicKey.deserialize(tag.m_128469_("key"))
      );
   }
}
