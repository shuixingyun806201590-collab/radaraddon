package com.verr1.taov.network.packets.island;

import com.verr1.taov.util.TaovIslandUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandOriginateBattleC2S(long islandKey) {
   public static void encode(IslandOriginateBattleC2S m, FriendlyByteBuf buf) {
      buf.writeLong(m.islandKey);
   }

   public static IslandOriginateBattleC2S decode(FriendlyByteBuf buf) {
      return new IslandOriginateBattleC2S(buf.readLong());
   }

   public static void handle(IslandOriginateBattleC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (!sp.m_9236_().m_5776_()) {
               TaovIslandUtils.originateBattle(m.islandKey, (ServerLevel)sp.m_9236_(), sp);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
