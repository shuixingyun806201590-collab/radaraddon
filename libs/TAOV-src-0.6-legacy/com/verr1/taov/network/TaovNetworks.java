package com.verr1.taov.network;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.network.packets.MasterGoggleOpenScreenPacket;
import com.verr1.taov.network.packets.MasterGoggleSettingsPacket;
import com.verr1.taov.network.packets.ProjectileTrackUpdatePacket;
import com.verr1.taov.network.packets.client_display.DisplayInfoRequest;
import com.verr1.taov.network.packets.client_display.DisplayInfoSync;
import com.verr1.taov.network.packets.cluster_track.ClusterRequest;
import com.verr1.taov.network.packets.cluster_track.ClusterSync;
import com.verr1.taov.network.packets.debug.DebugRenderBoxPacket;
import com.verr1.taov.network.packets.debug.DebugRenderLinePacket;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyClaimMissionC2S;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyOpenS2C;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyTrashMissionC2S;
import com.verr1.taov.network.packets.economy_daily.IslandLocationOpenS2C;
import com.verr1.taov.network.packets.economy_daily.IslandLocationScreenC2S;
import com.verr1.taov.network.packets.island.BattleStatusOpenS2C;
import com.verr1.taov.network.packets.island.IslandDeclareWarC2S;
import com.verr1.taov.network.packets.island.IslandStatusOpenS2C;
import com.verr1.taov.network.packets.island.IslandTradeCenterBuyC2S;
import com.verr1.taov.network.packets.island.TradeCenterOpenS2C;
import com.verr1.taov.network.packets.item_sync.ItemSyncRequestPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToClientPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToServerPacket;
import com.verr1.taov.network.packets.npc.mission.MissionNPCClaimC2S;
import com.verr1.taov.network.packets.npc.mission.MissionNPCOpenS2C;
import com.verr1.taov.network.packets.npc.trade.TradeNPCBuyC2S;
import com.verr1.taov.network.packets.npc.trade.TradeNPCOpenS2C;
import com.verr1.taov.network.packets.radar.RadarResetPacket;
import com.verr1.taov.network.packets.radar.RadarSyncPacket;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackRequest;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackSyncPacket;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;
import com.verr1.taov.network.packets.stats.CheckTeamStatsC2S;
import com.verr1.taov.network.packets.stats.TeamStatsOpenS2C;
import com.verr1.taov.network.packets.trade.HarborShopBuyC2S;
import com.verr1.taov.network.packets.trade.HarborShopCheckC2S;
import com.verr1.taov.network.packets.trade.HarborShopOpenS2C;
import com.verr1.taov.network.packets.vault_claimer.VaultClaimerOpenS2C;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckBattleC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckIslandC2S;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class TaovNetworks {
   public static final String PROTOCOL = "1";
   public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
      new ResourceLocation("taov_core", "harbor_shop"), () -> "1", "1"::equals, "1"::equals
   );

   public static void register() {
      int id = 0;
      CHANNEL.registerMessage(
         id++,
         HarborShopOpenS2C.class,
         HarborShopOpenS2C::encode,
         HarborShopOpenS2C::decode,
         HarborShopOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(id++, HarborShopBuyC2S.class, HarborShopBuyC2S::encode, HarborShopBuyC2S::decode, HarborShopBuyC2S::handle);
      CHANNEL.registerMessage(id++, HarborShopCheckC2S.class, HarborShopCheckC2S::encode, HarborShopCheckC2S::decode, HarborShopCheckC2S::handle);
      CHANNEL.registerMessage(
         id++, WorldMapCheckIslandC2S.class, WorldMapCheckIslandC2S::encode, WorldMapCheckIslandC2S::decode, WorldMapCheckIslandC2S::handle
      );
      CHANNEL.registerMessage(
         id++, IslandTradeCenterBuyC2S.class, IslandTradeCenterBuyC2S::encode, IslandTradeCenterBuyC2S::decode, IslandTradeCenterBuyC2S::handle
      );
      CHANNEL.registerMessage(id++, IslandDeclareWarC2S.class, IslandDeclareWarC2S::encode, IslandDeclareWarC2S::decode, IslandDeclareWarC2S::handle);
      CHANNEL.registerMessage(
         id++, WorldMapCheckBattleC2S.class, WorldMapCheckBattleC2S::encode, WorldMapCheckBattleC2S::decode, WorldMapCheckBattleC2S::handle
      );
      CHANNEL.registerMessage(id++, CheckTeamStatsC2S.class, CheckTeamStatsC2S::encode, CheckTeamStatsC2S::decode, CheckTeamStatsC2S::handle);
      CHANNEL.registerMessage(id++, TradeNPCBuyC2S.class, TradeNPCBuyC2S::encode, TradeNPCBuyC2S::decode, TradeNPCBuyC2S::handle);
      CHANNEL.registerMessage(
         id++, EconomyDailyClaimMissionC2S.class, EconomyDailyClaimMissionC2S::encode, EconomyDailyClaimMissionC2S::decode, EconomyDailyClaimMissionC2S::handle
      );
      CHANNEL.registerMessage(id++, MissionNPCClaimC2S.class, MissionNPCClaimC2S::encode, MissionNPCClaimC2S::decode, MissionNPCClaimC2S::handle);
      CHANNEL.registerMessage(
         id++, EconomyDailyTrashMissionC2S.class, EconomyDailyTrashMissionC2S::encode, EconomyDailyTrashMissionC2S::decode, EconomyDailyTrashMissionC2S::handle
      );
      CHANNEL.registerMessage(
         id++, IslandLocationScreenC2S.class, IslandLocationScreenC2S::encode, IslandLocationScreenC2S::decode, IslandLocationScreenC2S::handle
      );
      CHANNEL.registerMessage(
         id++,
         DebugRenderBoxPacket.class,
         DebugRenderBoxPacket::encode,
         DebugRenderBoxPacket::decode,
         DebugRenderBoxPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         DebugRenderLinePacket.class,
         DebugRenderLinePacket::encode,
         DebugRenderLinePacket::decode,
         DebugRenderLinePacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ProjectileTrackUpdatePacket.class,
         ProjectileTrackUpdatePacket::encode,
         ProjectileTrackUpdatePacket::decode,
         ProjectileTrackUpdatePacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ClientShipTrackVector4dPacket.class,
         ClientShipTrackVector4dPacket::encode,
         ClientShipTrackVector4dPacket::decode,
         ClientShipTrackVector4dPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ClientShipTrackRequest.class,
         ClientShipTrackRequest::encode,
         ClientShipTrackRequest::decode,
         ClientShipTrackRequest::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         MasterGoggleSettingsPacket.class,
         MasterGoggleSettingsPacket::encode,
         MasterGoggleSettingsPacket::decode,
         MasterGoggleSettingsPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         MasterGoggleOpenScreenPacket.class,
         MasterGoggleOpenScreenPacket::encode,
         MasterGoggleOpenScreenPacket::decode,
         MasterGoggleOpenScreenPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ItemSyncRequestPacket.class,
         ItemSyncRequestPacket::encode,
         ItemSyncRequestPacket::decode,
         ItemSyncRequestPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         ItemSyncToClientPacket.class,
         ItemSyncToClientPacket::encode,
         ItemSyncToClientPacket::decode,
         ItemSyncToClientPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ItemSyncToServerPacket.class,
         ItemSyncToServerPacket::encode,
         ItemSyncToServerPacket::decode,
         ItemSyncToServerPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         ClientShipTrackSyncPacket.class,
         ClientShipTrackSyncPacket::encode,
         ClientShipTrackSyncPacket::decode,
         ClientShipTrackSyncPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         RadarResetPacket.class,
         RadarResetPacket::encode,
         RadarResetPacket::decode,
         RadarResetPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++, RadarSyncPacket.class, RadarSyncPacket::encode, RadarSyncPacket::decode, RadarSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         EconomyDailyOpenS2C.class,
         EconomyDailyOpenS2C::encode,
         EconomyDailyOpenS2C::decode,
         EconomyDailyOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         IslandStatusOpenS2C.class,
         IslandStatusOpenS2C::encode,
         IslandStatusOpenS2C::decode,
         IslandStatusOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         BattleStatusOpenS2C.class,
         BattleStatusOpenS2C::encode,
         BattleStatusOpenS2C::decode,
         BattleStatusOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         TeamStatsOpenS2C.class,
         TeamStatsOpenS2C::encode,
         TeamStatsOpenS2C::decode,
         TeamStatsOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         IslandLocationOpenS2C.class,
         IslandLocationOpenS2C::encode,
         IslandLocationOpenS2C::decode,
         IslandLocationOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         DisplayInfoRequest.class,
         DisplayInfoRequest::encode,
         DisplayInfoRequest::decode,
         DisplayInfoRequest::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, DisplayInfoSync.class, DisplayInfoSync::encode, DisplayInfoSync::decode, DisplayInfoSync::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++, ClusterRequest.class, ClusterRequest::encode, ClusterRequest::decode, ClusterRequest::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, ClusterSync.class, ClusterSync::encode, ClusterSync::decode, ClusterSync::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         TradeCenterOpenS2C.class,
         TradeCenterOpenS2C::encode,
         TradeCenterOpenS2C::decode,
         TradeCenterOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++, TradeNPCOpenS2C.class, TradeNPCOpenS2C::encode, TradeNPCOpenS2C::decode, TradeNPCOpenS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         MissionNPCOpenS2C.class,
         MissionNPCOpenS2C::encode,
         MissionNPCOpenS2C::decode,
         MissionNPCOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         VaultClaimerOpenS2C.class,
         VaultClaimerOpenS2C::encode,
         VaultClaimerOpenS2C::decode,
         VaultClaimerOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
   }

   public static <T> void sendToAll(T msg) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), msg);
   }

   public static <T> void sendToPlayer(T message, ServerPlayer player) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
   }

   public static void openShopTo(ServerPlayer sp, BlockPos pos, double reputation, List<HarborShopOffersV1> offers, List<Integer> index) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new HarborShopOpenS2C(pos, reputation, offers, index));
   }

   public static void openTradeCenterTo(ServerPlayer sp, BlockPos pos, double reputation, List<HarborShopOffersV1> offers, List<Integer> index) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new TradeCenterOpenS2C(pos, reputation, offers, index));
   }

   public static void openEconomyDailyTo(
      ServerPlayer sp,
      TaovMissionData missions,
      TaovPlayerStatsData playerData,
      TaovWorldStatsData worldData,
      List<TaovBattleData> battles,
      TaovTeamStatisticsData teamStats
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new EconomyDailyOpenS2C(missions, playerData, worldData, battles, teamStats));
   }

   public static void openNpcTradeTo(ServerPlayer sp, int entityId, List<HarborShopOffersV1> offers, List<Integer> index) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new TradeNPCOpenS2C(entityId, offers, index));
   }

   public static void openNpcMissionTo(ServerPlayer sp, int entityId, List<TaovMissionUnit> missions) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new MissionNPCOpenS2C(entityId, missions));
   }

   public static void openVaultClaimerTo(ServerPlayer sp, TaovTeamVaultData teamVaultData, String team, boolean hasChest, BlockPos claimerPos) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new VaultClaimerOpenS2C(teamVaultData, team, hasChest, claimerPos));
   }
}
