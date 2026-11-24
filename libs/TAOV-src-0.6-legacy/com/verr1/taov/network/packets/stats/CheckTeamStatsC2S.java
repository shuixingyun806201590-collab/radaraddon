package com.verr1.taov.network.packets.stats;

import com.google.common.collect.Maps;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsStorage;
import com.verr1.taov.network.TaovNetworks;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;

public record CheckTeamStatsC2S() {
   public static void encode(CheckTeamStatsC2S msg, FriendlyByteBuf buf) {
   }

   public static CheckTeamStatsC2S decode(FriendlyByteBuf buf) {
      return new CheckTeamStatsC2S();
   }

   public static void handle(CheckTeamStatsC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player != null) {
         ctx.enqueueWork(() -> {
            ServerLevel level = player.m_284548_();
            TaovTeamStatisticsStorage teamStorage = TaovTeamStatisticsStorage.get(level);
            Map<String, TaovTeamStatisticsData> stats = teamStorage.getMap();
            Map<String, String> nickNames = Maps.newHashMap();
            Scoreboard scoreboard = level.m_6188_();

            for (String team : stats.keySet()) {
               String displayName;
               if (scoreboard.m_83489_(team) == null) {
                  displayName = "A Wondering Player";
               } else {
                  displayName = Objects.requireNonNull(scoreboard.m_83489_(team)).m_83364_().getString();
               }

               nickNames.put(team, displayName);
            }

            TaovNetworks.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new TeamStatsOpenS2C(stats, nickNames));
         });
         ctx.setPacketHandled(true);
      }
   }
}
