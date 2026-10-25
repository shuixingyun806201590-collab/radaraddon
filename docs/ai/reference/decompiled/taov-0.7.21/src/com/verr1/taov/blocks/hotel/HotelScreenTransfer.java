package com.verr1.taov.blocks.hotel;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public record HotelScreenTransfer(int maxRooms) {
   public static final Serializer<HotelScreenTransfer> SER = SerializeUtils.of(HotelScreenTransfer::serialize, HotelScreenTransfer::deserialize);

   public CompoundTag serialize() {
      return CompoundTagBuilder.create().withCompound("max_rooms", SerializeUtils.INT.serialize(this.maxRooms)).build();
   }

   public static HotelScreenTransfer deserialize(CompoundTag tag) {
      return new HotelScreenTransfer((Integer)SerializeUtils.INT.deserialize(tag.m_128469_("max_rooms")));
   }
}
