package com.verr1.taov.blocks.wharf;

import com.verr1.taov.foundation.data.TaovTeamShipsData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

public record WharfShipEntry(TaovTeamShipsData data, Vec3 shipPos, boolean loaded, boolean isStatic) {
   public static void encode(WharfShipEntry e, FriendlyByteBuf buf) {
      buf.m_130079_(e.data.serialize());
      buf.writeDouble(e.shipPos.f_82479_);
      buf.writeDouble(e.shipPos.f_82480_);
      buf.writeDouble(e.shipPos.f_82481_);
      buf.writeBoolean(e.loaded);
      buf.writeBoolean(e.isStatic);
   }

   public static WharfShipEntry decode(FriendlyByteBuf buf) {
      CompoundTag tag = buf.m_130260_();
      TaovTeamShipsData data = tag != null && !tag.m_128456_() ? TaovTeamShipsData.deserialize(tag) : TaovTeamShipsData.getDefault();
      Vec3 shipPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
      boolean loaded = buf.readBoolean();
      boolean isStatic = buf.readBoolean();
      return new WharfShipEntry(data, shipPos, loaded, isStatic);
   }
}
