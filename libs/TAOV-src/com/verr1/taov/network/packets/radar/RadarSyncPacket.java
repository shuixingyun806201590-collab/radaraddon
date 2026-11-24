package com.verr1.taov.network.packets.radar;

import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.radar.IAntennaViewProvider;
import com.verr1.taov.foundation.client.hud.ClientRadar;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record RadarSyncPacket(RadarSyncPacket.Type type, CompoundTag tag) {
   public static void encode(RadarSyncPacket m, FriendlyByteBuf buf) {
      buf.m_130068_(m.type);
      buf.m_130079_(m.tag);
   }

   public static RadarSyncPacket decode(FriendlyByteBuf buf) {
      return new RadarSyncPacket((RadarSyncPacket.Type)buf.m_130066_(RadarSyncPacket.Type.class), buf.m_130260_());
   }

   public static void handle(RadarSyncPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ClientRadar radar = TaovClient.RADAR_VIEW.radar();
         m.type.operator.accept(m.tag, radar);
      });
      c.setPacketHandled(true);
   }

   public static enum Type {
      CHANGED((tag, rad) -> rad.mainPedalDirection().readChangesFromNetwork(tag)),
      SYNC_ALL((tag, rad) -> rad.mainPedalDirection().readAllFromNetwork(tag)),
      RESET((tag, rad) -> rad.setMainPedalDirection(IAntennaViewProvider.deserialize(tag))),
      HEART_BEAT(($, rad) -> rad.receiveBeat());

      final BiConsumer<CompoundTag, ClientRadar> operator;

      private Type(BiConsumer<CompoundTag, ClientRadar> operator) {
         this.operator = operator;
      }
   }
}
