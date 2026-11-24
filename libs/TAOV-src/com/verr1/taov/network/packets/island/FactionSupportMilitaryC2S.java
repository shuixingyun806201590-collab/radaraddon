package com.verr1.taov.network.packets.island;

import com.verr1.taov.util.TaovIslandUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record FactionSupportMilitaryC2S(long factionId) {
   public static void encode(FactionSupportMilitaryC2S m, FriendlyByteBuf buf) {
      buf.writeLong(m.factionId);
   }

   public static FactionSupportMilitaryC2S decode(FriendlyByteBuf buf) {
      return new FactionSupportMilitaryC2S(buf.readLong());
   }

   public static void handle(FactionSupportMilitaryC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (!sp.m_9236_().m_5776_()) {
               TaovIslandUtils.supportFactionMilitary(m.factionId, (ServerLevel)sp.m_9236_(), sp);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
