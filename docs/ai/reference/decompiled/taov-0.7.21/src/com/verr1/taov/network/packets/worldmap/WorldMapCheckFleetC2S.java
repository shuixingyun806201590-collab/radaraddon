package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.network.TaovNetworks;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;

public record WorldMapCheckFleetC2S(BlockPos pos) {
   public static void encode(WorldMapCheckFleetC2S msg, FriendlyByteBuf buf) {
      buf.m_130064_(msg.pos);
   }

   public static WorldMapCheckFleetC2S decode(FriendlyByteBuf buf) {
      return new WorldMapCheckFleetC2S(buf.m_130135_());
   }

   public static void handle(WorldMapCheckFleetC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player != null) {
         ctx.enqueueWork(() -> {
            ServerLevel level = player.m_284548_();
            TaovFleetData closest = null;
            double closestDist = Double.MAX_VALUE;
            ObjectIterator factionName1 = TaovFleetStorage.get(level).getMap().values().iterator();

            while (factionName1.hasNext()) {
               TaovFleetData fleet = (TaovFleetData)factionName1.next();
               double dx = fleet.pos.f_82479_ - (double)msg.pos.m_123341_();
               double dz = fleet.pos.f_82481_ - (double)msg.pos.m_123343_();
               double dist = Math.abs(dx) + Math.abs(dz);
               if (dist <= fleet.range && dist < closestDist) {
                  closest = fleet;
                  closestDist = dist;
               }
            }

            if (closest == null) {
               player.m_213846_(Component.m_237113_("no fleet here"));
            } else {
               String factionName1x = "";
               String factionName2 = "";
               if (closest.hasFaction) {
                  TaovFactionData faction = TaovFactionStorage.get(level).get(closest.factionId);
                  if (faction != null) {
                     factionName1x = faction.name1;
                     factionName2 = faction.name2;
                  }
               }

               TaovNetworks.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new FleetInfoOpenS2C(closest, factionName1x, factionName2));
            }
         });
         ctx.setPacketHandled(true);
      }
   }
}
