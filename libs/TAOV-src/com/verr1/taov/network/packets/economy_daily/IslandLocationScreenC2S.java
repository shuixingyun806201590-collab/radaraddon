package com.verr1.taov.network.packets.economy_daily;

import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.island.gui.IslandLocationRecord;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandLocationScreenC2S() {
   public static void encode(IslandLocationScreenC2S msg, FriendlyByteBuf buf) {
   }

   public static IslandLocationScreenC2S decode(FriendlyByteBuf buf) {
      return new IslandLocationScreenC2S();
   }

   public static void handle(IslandLocationScreenC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player != null) {
         ctx.enqueueWork(() -> {
            ServerLevel level = player.m_284548_();
            TaovPlayerStatsStorage teamStorage = TaovPlayerStatsStorage.get(level);
            int playerLevel = teamStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey(player)).playerLevel;
            int range = 6000 + 3000 * playerLevel;
            Vec3 position = player.m_20182_();
            BlockPos playerPos = new BlockPos((int)position.f_82479_, (int)position.f_82480_, (int)position.f_82481_);
            List<TaovIslandStatsData> islands = TaovIslandUtils.getIslandInRange(level, playerPos, range);
            List<IslandLocationRecord> record = new ArrayList<>();

            for (TaovIslandStatsData island : islands) {
               double distanceSqr = playerPos.m_123331_(island.pos);
               record.add(new IslandLocationRecord(island.name, island.second_name, island.pos, island.properties.islandLevel, Math.sqrt(distanceSqr)));
            }

            if (!record.isEmpty()) {
               TaovNetworks.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new IslandLocationOpenS2C(record));
            }
         });
         ctx.setPacketHandled(true);
      }
   }
}
