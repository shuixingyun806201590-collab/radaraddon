package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.island.IslandStatusOpenS2C;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;

public record WorldMapCheckIslandC2S(BlockPos pos) {
   public static void encode(WorldMapCheckIslandC2S msg, FriendlyByteBuf buf) {
      buf.m_130064_(msg.pos);
   }

   public static WorldMapCheckIslandC2S decode(FriendlyByteBuf buf) {
      return new WorldMapCheckIslandC2S(buf.m_130135_());
   }

   public static void handle(WorldMapCheckIslandC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player != null) {
         ctx.enqueueWork(
            () -> {
               ServerLevel level = player.m_284548_();
               Optional<TaovIslandStatsData> island = TaovIslandUtils.getIslandAt(level, msg.pos);
               if (island.isEmpty()) {
                  player.m_213846_(Component.m_237113_("no such island"));
               } else {
                  TaovFactionData factionData = TaovFactionStorage.get(level).get(island.get().faction);
                  if (factionData == null) {
                     factionData = TaovIslandUtils.createNewFaction(level, msg.pos);
                     factionData.islands.add(msg.pos.m_121878_());
                     island.get().faction = msg.pos.m_121878_();
                     island.get().isCapital = true;
                  }

                  String playerKey = TaovTeamUtils.getPlayerDataKey(player);
                  TaovPlayerStatsData playerStatsData = TaovPlayerStatsStorage.get(level).getOrCreate(playerKey);
                  TaovNetworks.CHANNEL
                     .send(
                        PacketDistributor.PLAYER.with(() -> player),
                        new IslandStatusOpenS2C(island.get(), factionData, playerKey, playerStatsData.relationSupport)
                     );
               }
            }
         );
         ctx.setPacketHandled(true);
      }
   }
}
