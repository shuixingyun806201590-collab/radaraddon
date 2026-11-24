package com.verr1.taov.network.packets.island;

import com.verr1.taov.util.TaovIslandUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandDeclareWarC2S(long island) {
   public static void encode(IslandDeclareWarC2S m, FriendlyByteBuf buf) {
      buf.writeLong(m.island);
   }

   public static IslandDeclareWarC2S decode(FriendlyByteBuf buf) {
      return new IslandDeclareWarC2S(buf.readLong());
   }

   public static void handle(IslandDeclareWarC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            Level level = sp.m_9236_();
            if (!level.m_5776_()) {
               ServerLevel sLevel = (ServerLevel)level;
               TaovIslandUtils.declareWarToIsland(m.island, sLevel, sp);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
