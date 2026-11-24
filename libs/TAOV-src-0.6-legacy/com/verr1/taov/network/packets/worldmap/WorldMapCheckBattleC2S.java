package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.island.BattleStatusOpenS2C;
import com.verr1.taov.util.TaovBattleUtils;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;

public record WorldMapCheckBattleC2S(BlockPos pos) {
   public static void encode(WorldMapCheckBattleC2S msg, FriendlyByteBuf buf) {
      buf.m_130064_(msg.pos);
   }

   public static WorldMapCheckBattleC2S decode(FriendlyByteBuf buf) {
      return new WorldMapCheckBattleC2S(buf.m_130135_());
   }

   public static void handle(WorldMapCheckBattleC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player != null) {
         ctx.enqueueWork(() -> {
            ServerLevel level = player.m_284548_();
            Optional<TaovBattleData> battle = TaovBattleUtils.getBattleAt(level, msg.pos);
            if (battle.isEmpty()) {
               player.m_213846_(Component.m_237113_("no such battle"));
            } else {
               String name = "";
               String secondName = "";
               TaovBattleData battleData = battle.get();
               if (battleData.withIsland) {
                  TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(battleData.island);
                  if (island != null) {
                     name = island.name;
                     secondName = island.second_name;
                  }
               }

               TaovNetworks.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BattleStatusOpenS2C(battleData, name, secondName));
            }
         });
         ctx.setPacketHandled(true);
      }
   }
}
