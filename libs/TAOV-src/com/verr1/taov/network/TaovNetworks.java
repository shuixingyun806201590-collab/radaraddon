package com.verr1.taov.network;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.command_radio.AllyCommandEntry;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.blocks.hotel.HotelScreenTransfer;
import com.verr1.taov.blocks.ship_design_bureau.ShipDesignBureauTransfer;
import com.verr1.taov.blocks.teams.team_foundation_block.TeamFoundationInfoTransfer;
import com.verr1.taov.blocks.training_institution.TrainingInstituteBlockEntity;
import com.verr1.taov.blocks.wharf.WharfShipEntry;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.RecruitableCrew;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.island.room.RoomUnit;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.network.packets.AirHybridPlannerDebugLeftClickPacket;
import com.verr1.taov.network.packets.BallisticHelmetC2S;
import com.verr1.taov.network.packets.ForbesAAGunAimPacket;
import com.verr1.taov.network.packets.ForbesAAGunTriggerPacket;
import com.verr1.taov.network.packets.MachineGunRenamePacket;
import com.verr1.taov.network.packets.MachineGunValueSettingsPacket;
import com.verr1.taov.network.packets.MasterGoggleOpenScreenPacket;
import com.verr1.taov.network.packets.MasterGoggleSettingsPacket;
import com.verr1.taov.network.packets.PlayerDirectSoundPacket;
import com.verr1.taov.network.packets.ProjectileTrackUpdatePacket;
import com.verr1.taov.network.packets.client_display.DisplayInfoRequest;
import com.verr1.taov.network.packets.client_display.DisplayInfoSync;
import com.verr1.taov.network.packets.cluster_track.ClusterRequest;
import com.verr1.taov.network.packets.cluster_track.ClusterSync;
import com.verr1.taov.network.packets.command_radio.CommandRadioArtilleryMoveC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioArtilleryTargetC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioAutoModeC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioFollowC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioMoveToPointC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioOpenS2C;
import com.verr1.taov.network.packets.command_radio.CommandRadioPatrolPointC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioSetTargetC2S;
import com.verr1.taov.network.packets.command_radio.CommandRadioStopC2S;
import com.verr1.taov.network.packets.debug.DebugRenderBoxPacket;
import com.verr1.taov.network.packets.debug.DebugRenderLinePacket;
import com.verr1.taov.network.packets.deploy_radio.DeployRadioDeployC2S;
import com.verr1.taov.network.packets.deploy_radio.DeployRadioOpenS2C;
import com.verr1.taov.network.packets.deploy_radio.DeployRadioRetireC2S;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyClaimMissionC2S;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyOpenS2C;
import com.verr1.taov.network.packets.economy_daily.EconomyDailyTrashMissionC2S;
import com.verr1.taov.network.packets.economy_daily.IslandLocationOpenS2C;
import com.verr1.taov.network.packets.economy_daily.IslandLocationScreenC2S;
import com.verr1.taov.network.packets.hotel.HotelCheckOutC2S;
import com.verr1.taov.network.packets.hotel.HotelOpenS2C;
import com.verr1.taov.network.packets.hotel.HotelRemoveRoomC2S;
import com.verr1.taov.network.packets.hotel.HotelScanAllC2S;
import com.verr1.taov.network.packets.hotel.HotelScanRoomC2S;
import com.verr1.taov.network.packets.island.BattleStatusOpenS2C;
import com.verr1.taov.network.packets.island.FactionCondemnC2S;
import com.verr1.taov.network.packets.island.FactionDeclareWarC2S;
import com.verr1.taov.network.packets.island.FactionFormAllyC2S;
import com.verr1.taov.network.packets.island.FactionGetSupportiveShipC2S;
import com.verr1.taov.network.packets.island.FactionLobbyC2S;
import com.verr1.taov.network.packets.island.FactionQuitAllyC2S;
import com.verr1.taov.network.packets.island.FactionSupportAgricultureC2S;
import com.verr1.taov.network.packets.island.FactionSupportMilitaryC2S;
import com.verr1.taov.network.packets.island.IslandAssistProductionC2S;
import com.verr1.taov.network.packets.island.IslandAttackAndSalvageC2S;
import com.verr1.taov.network.packets.island.IslandCaptureC2S;
import com.verr1.taov.network.packets.island.IslandDamageC2S;
import com.verr1.taov.network.packets.island.IslandDeclareWarC2S;
import com.verr1.taov.network.packets.island.IslandOriginateBattleC2S;
import com.verr1.taov.network.packets.island.IslandPersuadeMetropolitanC2S;
import com.verr1.taov.network.packets.island.IslandProvideFoodC2S;
import com.verr1.taov.network.packets.island.IslandSalvageCargoC2S;
import com.verr1.taov.network.packets.island.IslandSalvageTechC2S;
import com.verr1.taov.network.packets.island.IslandStatusOpenS2C;
import com.verr1.taov.network.packets.island.IslandTradeCenterBuyC2S;
import com.verr1.taov.network.packets.island.TradeCenterOpenS2C;
import com.verr1.taov.network.packets.item_sync.ItemSyncRequestPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToClientPacket;
import com.verr1.taov.network.packets.item_sync.ItemSyncToServerPacket;
import com.verr1.taov.network.packets.npc.crew.BaseCrewOpenS2C;
import com.verr1.taov.network.packets.npc.mission.MissionNPCClaimC2S;
import com.verr1.taov.network.packets.npc.mission.MissionNPCOpenS2C;
import com.verr1.taov.network.packets.npc.trade.TradeNPCBuyC2S;
import com.verr1.taov.network.packets.npc.trade.TradeNPCOpenS2C;
import com.verr1.taov.network.packets.radar.RadarResetPacket;
import com.verr1.taov.network.packets.radar.RadarSyncPacket;
import com.verr1.taov.network.packets.recruitment_station.RecruitStationOpenS2C;
import com.verr1.taov.network.packets.recruitment_station.RecruitStationRecruitC2S;
import com.verr1.taov.network.packets.research_institute.ResearchInstituteOpenS2C;
import com.verr1.taov.network.packets.research_institute.ResearchInstituteResearchC2S;
import com.verr1.taov.network.packets.research_institute.ResearchInstituteSummonC2S;
import com.verr1.taov.network.packets.safe_harbor.SafeHarborAcceptMissionC2S;
import com.verr1.taov.network.packets.safe_harbor.SafeHarborOpenS2C;
import com.verr1.taov.network.packets.safe_harbor.SafeHarborSetHarborC2S;
import com.verr1.taov.network.packets.ship_design_bureau.ShipDesignBureauOpenS2C;
import com.verr1.taov.network.packets.ship_design_bureau.ShipDesignBureauOrderC2S;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackRequest;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackSyncPacket;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;
import com.verr1.taov.network.packets.ship_track.ShipBlackboardSyncPacket;
import com.verr1.taov.network.packets.stats.CheckTeamStatsC2S;
import com.verr1.taov.network.packets.stats.TeamStatsOpenS2C;
import com.verr1.taov.network.packets.team.TeamFoundationLeaveC2S;
import com.verr1.taov.network.packets.team.TeamFoundationOpenS2C;
import com.verr1.taov.network.packets.team.TeamFoundationSwitchPirateC2S;
import com.verr1.taov.network.packets.trade.HarborShopBuyC2S;
import com.verr1.taov.network.packets.trade.HarborShopCheckC2S;
import com.verr1.taov.network.packets.trade.HarborShopOpenS2C;
import com.verr1.taov.network.packets.training_institution.TrainingInstituteEndTrainingC2S;
import com.verr1.taov.network.packets.training_institution.TrainingInstituteOpenS2C;
import com.verr1.taov.network.packets.training_institution.TrainingInstituteUpgradeC2S;
import com.verr1.taov.network.packets.vault_claimer.VaultClaimerExtractC2S;
import com.verr1.taov.network.packets.vault_claimer.VaultClaimerExtractMoneyC2S;
import com.verr1.taov.network.packets.vault_claimer.VaultClaimerOpenS2C;
import com.verr1.taov.network.packets.vault_claimer.VaultClaimerRestoreMoneyC2S;
import com.verr1.taov.network.packets.wharf.WharfCatchShipBackC2S;
import com.verr1.taov.network.packets.wharf.WharfOpenS2C;
import com.verr1.taov.network.packets.wharf.WharfSetHarborC2S;
import com.verr1.taov.network.packets.wharf.WharfSetStaticC2S;
import com.verr1.taov.network.packets.worldmap.BattleMapAddS2C;
import com.verr1.taov.network.packets.worldmap.BattleMapRemoveS2C;
import com.verr1.taov.network.packets.worldmap.BattleRenderEntry;
import com.verr1.taov.network.packets.worldmap.FactionMapAddS2C;
import com.verr1.taov.network.packets.worldmap.FactionMapRemoveS2C;
import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import com.verr1.taov.network.packets.worldmap.FleetInfoOpenS2C;
import com.verr1.taov.network.packets.worldmap.FleetMapAddS2C;
import com.verr1.taov.network.packets.worldmap.FleetMapRemoveS2C;
import com.verr1.taov.network.packets.worldmap.FleetRenderEntry;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckBattleC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckFleetC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckIslandC2S;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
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
      CHANNEL.registerMessage(id++, FactionDeclareWarC2S.class, FactionDeclareWarC2S::encode, FactionDeclareWarC2S::decode, FactionDeclareWarC2S::handle);
      CHANNEL.registerMessage(id++, FactionCondemnC2S.class, FactionCondemnC2S::encode, FactionCondemnC2S::decode, FactionCondemnC2S::handle);
      CHANNEL.registerMessage(
         id++, IslandAttackAndSalvageC2S.class, IslandAttackAndSalvageC2S::encode, IslandAttackAndSalvageC2S::decode, IslandAttackAndSalvageC2S::handle
      );
      CHANNEL.registerMessage(id++, IslandDamageC2S.class, IslandDamageC2S::encode, IslandDamageC2S::decode, IslandDamageC2S::handle);
      CHANNEL.registerMessage(id++, IslandSalvageTechC2S.class, IslandSalvageTechC2S::encode, IslandSalvageTechC2S::decode, IslandSalvageTechC2S::handle);
      CHANNEL.registerMessage(id++, IslandSalvageCargoC2S.class, IslandSalvageCargoC2S::encode, IslandSalvageCargoC2S::decode, IslandSalvageCargoC2S::handle);
      CHANNEL.registerMessage(id++, IslandCaptureC2S.class, IslandCaptureC2S::encode, IslandCaptureC2S::decode, IslandCaptureC2S::handle);
      CHANNEL.registerMessage(
         id++, IslandOriginateBattleC2S.class, IslandOriginateBattleC2S::encode, IslandOriginateBattleC2S::decode, IslandOriginateBattleC2S::handle
      );
      CHANNEL.registerMessage(
         id++, IslandAssistProductionC2S.class, IslandAssistProductionC2S::encode, IslandAssistProductionC2S::decode, IslandAssistProductionC2S::handle
      );
      CHANNEL.registerMessage(id++, IslandProvideFoodC2S.class, IslandProvideFoodC2S::encode, IslandProvideFoodC2S::decode, IslandProvideFoodC2S::handle);
      CHANNEL.registerMessage(
         id++,
         IslandPersuadeMetropolitanC2S.class,
         IslandPersuadeMetropolitanC2S::encode,
         IslandPersuadeMetropolitanC2S::decode,
         IslandPersuadeMetropolitanC2S::handle
      );
      CHANNEL.registerMessage(id++, FactionLobbyC2S.class, FactionLobbyC2S::encode, FactionLobbyC2S::decode, FactionLobbyC2S::handle);
      CHANNEL.registerMessage(id++, FactionFormAllyC2S.class, FactionFormAllyC2S::encode, FactionFormAllyC2S::decode, FactionFormAllyC2S::handle);
      CHANNEL.registerMessage(
         id++, FactionSupportMilitaryC2S.class, FactionSupportMilitaryC2S::encode, FactionSupportMilitaryC2S::decode, FactionSupportMilitaryC2S::handle
      );
      CHANNEL.registerMessage(
         id++,
         FactionSupportAgricultureC2S.class,
         FactionSupportAgricultureC2S::encode,
         FactionSupportAgricultureC2S::decode,
         FactionSupportAgricultureC2S::handle
      );
      CHANNEL.registerMessage(id++, FactionQuitAllyC2S.class, FactionQuitAllyC2S::encode, FactionQuitAllyC2S::decode, FactionQuitAllyC2S::handle);
      CHANNEL.registerMessage(
         id++, FactionGetSupportiveShipC2S.class, FactionGetSupportiveShipC2S::encode, FactionGetSupportiveShipC2S::decode, FactionGetSupportiveShipC2S::handle
      );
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
         ResearchInstituteResearchC2S.class,
         ResearchInstituteResearchC2S::encode,
         ResearchInstituteResearchC2S::decode,
         ResearchInstituteResearchC2S::handle
      );
      CHANNEL.registerMessage(
         id++, ResearchInstituteSummonC2S.class, ResearchInstituteSummonC2S::encode, ResearchInstituteSummonC2S::decode, ResearchInstituteSummonC2S::handle
      );
      CHANNEL.registerMessage(
         id++, TeamFoundationLeaveC2S.class, TeamFoundationLeaveC2S::encode, TeamFoundationLeaveC2S::decode, TeamFoundationLeaveC2S::handle
      );
      CHANNEL.registerMessage(id++, WorldMapCheckFleetC2S.class, WorldMapCheckFleetC2S::encode, WorldMapCheckFleetC2S::decode, WorldMapCheckFleetC2S::handle);
      CHANNEL.registerMessage(id++, FleetInfoOpenS2C.class, FleetInfoOpenS2C::encode, FleetInfoOpenS2C::decode, FleetInfoOpenS2C::handle);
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
         MachineGunValueSettingsPacket.class,
         MachineGunValueSettingsPacket::encode,
         MachineGunValueSettingsPacket::decode,
         MachineGunValueSettingsPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         MachineGunRenamePacket.class,
         MachineGunRenamePacket::encode,
         MachineGunRenamePacket::decode,
         MachineGunRenamePacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         PlayerDirectSoundPacket.class,
         PlayerDirectSoundPacket::encode,
         PlayerDirectSoundPacket::decode,
         PlayerDirectSoundPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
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
         AirHybridPlannerDebugLeftClickPacket.class,
         AirHybridPlannerDebugLeftClickPacket::encode,
         AirHybridPlannerDebugLeftClickPacket::decode,
         AirHybridPlannerDebugLeftClickPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         ForbesAAGunAimPacket.class,
         ForbesAAGunAimPacket::encode,
         ForbesAAGunAimPacket::decode,
         ForbesAAGunAimPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         ForbesAAGunTriggerPacket.class,
         ForbesAAGunTriggerPacket::encode,
         ForbesAAGunTriggerPacket::decode,
         ForbesAAGunTriggerPacket::handle,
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
      CHANNEL.registerMessage(
         id++,
         ResearchInstituteOpenS2C.class,
         ResearchInstituteOpenS2C::encode,
         ResearchInstituteOpenS2C::decode,
         ResearchInstituteOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         TeamFoundationOpenS2C.class,
         TeamFoundationOpenS2C::encode,
         TeamFoundationOpenS2C::decode,
         TeamFoundationOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++, HotelOpenS2C.class, HotelOpenS2C::encode, HotelOpenS2C::decode, HotelOpenS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         HotelCheckOutC2S.class,
         HotelCheckOutC2S::encode,
         HotelCheckOutC2S::decode,
         HotelCheckOutC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         HotelScanRoomC2S.class,
         HotelScanRoomC2S::encode,
         HotelScanRoomC2S::decode,
         HotelScanRoomC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, HotelScanAllC2S.class, HotelScanAllC2S::encode, HotelScanAllC2S::decode, HotelScanAllC2S::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         HotelRemoveRoomC2S.class,
         HotelRemoveRoomC2S::encode,
         HotelRemoveRoomC2S::decode,
         HotelRemoveRoomC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         RecruitStationOpenS2C.class,
         RecruitStationOpenS2C::encode,
         RecruitStationOpenS2C::decode,
         RecruitStationOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         RecruitStationRecruitC2S.class,
         RecruitStationRecruitC2S::encode,
         RecruitStationRecruitC2S::decode,
         RecruitStationRecruitC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, BaseCrewOpenS2C.class, BaseCrewOpenS2C::encode, BaseCrewOpenS2C::decode, BaseCrewOpenS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         TrainingInstituteOpenS2C.class,
         TrainingInstituteOpenS2C::encode,
         TrainingInstituteOpenS2C::decode,
         TrainingInstituteOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         TrainingInstituteEndTrainingC2S.class,
         TrainingInstituteEndTrainingC2S::encode,
         TrainingInstituteEndTrainingC2S::decode,
         TrainingInstituteEndTrainingC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         TrainingInstituteUpgradeC2S.class,
         TrainingInstituteUpgradeC2S::encode,
         TrainingInstituteUpgradeC2S::decode,
         TrainingInstituteUpgradeC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         SafeHarborOpenS2C.class,
         SafeHarborOpenS2C::encode,
         SafeHarborOpenS2C::decode,
         SafeHarborOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         SafeHarborAcceptMissionC2S.class,
         SafeHarborAcceptMissionC2S::encode,
         SafeHarborAcceptMissionC2S::decode,
         SafeHarborAcceptMissionC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         SafeHarborSetHarborC2S.class,
         SafeHarborSetHarborC2S::encode,
         SafeHarborSetHarborC2S::decode,
         SafeHarborSetHarborC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, BattleMapAddS2C.class, BattleMapAddS2C::encode, BattleMapAddS2C::decode, BattleMapAddS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         BattleMapRemoveS2C.class,
         BattleMapRemoveS2C::encode,
         BattleMapRemoveS2C::decode,
         BattleMapRemoveS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++, FleetMapAddS2C.class, FleetMapAddS2C::encode, FleetMapAddS2C::decode, FleetMapAddS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         FleetMapRemoveS2C.class,
         FleetMapRemoveS2C::encode,
         FleetMapRemoveS2C::decode,
         FleetMapRemoveS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         BallisticHelmetC2S.class,
         BallisticHelmetC2S::encode,
         BallisticHelmetC2S::decode,
         BallisticHelmetC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         FactionMapAddS2C.class,
         FactionMapAddS2C::encode,
         FactionMapAddS2C::decode,
         FactionMapAddS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         FactionMapRemoveS2C.class,
         FactionMapRemoveS2C::encode,
         FactionMapRemoveS2C::decode,
         FactionMapRemoveS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ShipBlackboardSyncPacket.class,
         ShipBlackboardSyncPacket::encode,
         ShipBlackboardSyncPacket::decode,
         ShipBlackboardSyncPacket::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         DeployRadioOpenS2C.class,
         DeployRadioOpenS2C::encode,
         DeployRadioOpenS2C::decode,
         DeployRadioOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         DeployRadioDeployC2S.class,
         DeployRadioDeployC2S::encode,
         DeployRadioDeployC2S::decode,
         DeployRadioDeployC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         DeployRadioRetireC2S.class,
         DeployRadioRetireC2S::encode,
         DeployRadioRetireC2S::decode,
         DeployRadioRetireC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         ShipDesignBureauOpenS2C.class,
         ShipDesignBureauOpenS2C::encode,
         ShipDesignBureauOpenS2C::decode,
         ShipDesignBureauOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         ShipDesignBureauOrderC2S.class,
         ShipDesignBureauOrderC2S::encode,
         ShipDesignBureauOrderC2S::decode,
         ShipDesignBureauOrderC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioOpenS2C.class,
         CommandRadioOpenS2C::encode,
         CommandRadioOpenS2C::decode,
         CommandRadioOpenS2C::handle,
         Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioSetTargetC2S.class,
         CommandRadioSetTargetC2S::encode,
         CommandRadioSetTargetC2S::decode,
         CommandRadioSetTargetC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioAutoModeC2S.class,
         CommandRadioAutoModeC2S::encode,
         CommandRadioAutoModeC2S::decode,
         CommandRadioAutoModeC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioPatrolPointC2S.class,
         CommandRadioPatrolPointC2S::encode,
         CommandRadioPatrolPointC2S::decode,
         CommandRadioPatrolPointC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioMoveToPointC2S.class,
         CommandRadioMoveToPointC2S::encode,
         CommandRadioMoveToPointC2S::decode,
         CommandRadioMoveToPointC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioStopC2S.class,
         CommandRadioStopC2S::encode,
         CommandRadioStopC2S::decode,
         CommandRadioStopC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioArtilleryTargetC2S.class,
         CommandRadioArtilleryTargetC2S::encode,
         CommandRadioArtilleryTargetC2S::decode,
         CommandRadioArtilleryTargetC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioArtilleryMoveC2S.class,
         CommandRadioArtilleryMoveC2S::encode,
         CommandRadioArtilleryMoveC2S::decode,
         CommandRadioArtilleryMoveC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         CommandRadioFollowC2S.class,
         CommandRadioFollowC2S::encode,
         CommandRadioFollowC2S::decode,
         CommandRadioFollowC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         VaultClaimerExtractC2S.class,
         VaultClaimerExtractC2S::encode,
         VaultClaimerExtractC2S::decode,
         VaultClaimerExtractC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         VaultClaimerExtractMoneyC2S.class,
         VaultClaimerExtractMoneyC2S::encode,
         VaultClaimerExtractMoneyC2S::decode,
         VaultClaimerExtractMoneyC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         VaultClaimerRestoreMoneyC2S.class,
         VaultClaimerRestoreMoneyC2S::encode,
         VaultClaimerRestoreMoneyC2S::decode,
         VaultClaimerRestoreMoneyC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         TeamFoundationSwitchPirateC2S.class,
         TeamFoundationSwitchPirateC2S::encode,
         TeamFoundationSwitchPirateC2S::decode,
         TeamFoundationSwitchPirateC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++, WharfOpenS2C.class, WharfOpenS2C::encode, WharfOpenS2C::decode, WharfOpenS2C::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT)
      );
      CHANNEL.registerMessage(
         id++,
         WharfSetHarborC2S.class,
         WharfSetHarborC2S::encode,
         WharfSetHarborC2S::decode,
         WharfSetHarborC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         WharfCatchShipBackC2S.class,
         WharfCatchShipBackC2S::encode,
         WharfCatchShipBackC2S::decode,
         WharfCatchShipBackC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
      );
      CHANNEL.registerMessage(
         id++,
         WharfSetStaticC2S.class,
         WharfSetStaticC2S::encode,
         WharfSetStaticC2S::decode,
         WharfSetStaticC2S::handle,
         Optional.of(NetworkDirection.PLAY_TO_SERVER)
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

   public static void openTradeCenterTo(
      ServerPlayer sp,
      BlockPos pos,
      double reputation,
      List<HarborShopOffersV1> offers,
      List<Integer> index,
      WorldPeriodicalProperties worldProperties,
      FactionPreference factionPreference
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new TradeCenterOpenS2C(pos, reputation, offers, index, worldProperties, factionPreference));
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

   public static void openResearchInstituteTo(
      ServerPlayer sp, BlockPos pos, Map<Long, AbstractTechUnit> tree, String team, TaovTeamTechTreeData teamTech, String treeName, int playerLevel
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new ResearchInstituteOpenS2C(pos, tree, team, teamTech, treeName, playerLevel));
   }

   public static void openTeamPageTo(
      ServerPlayer sp, List<String> teammates, String team, Component teamDisplay, BlockPos pos, Map<String, Vec3> playerPos, TeamFoundationInfoTransfer info
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new TeamFoundationOpenS2C(teammates, team, teamDisplay, playerPos, pos, info));
   }

   public static void openHotelTo(ServerPlayer sp, BlockPos pos, List<RoomUnit> rooms, HotelScreenTransfer transfer) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new HotelOpenS2C(pos, rooms, transfer));
   }

   public static void openRecruitStationTo(ServerPlayer sp, BlockPos pos, List<RecruitableCrew> crew) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new RecruitStationOpenS2C(pos, crew));
   }

   public static void openDeployRadioTo(
      ServerPlayer sp, BlockPos pos, BlockPos worldCenter, List<BlockPos> enemies, List<AIVehicleUnit> vehicles, Map<String, Integer> counts
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new DeployRadioOpenS2C(pos, worldCenter, enemies, vehicles, counts));
   }

   public static void openCommandRadioTo(ServerPlayer sp, BlockPos pos, BlockPos worldCenter, Map<Long, BlockPos> enemies, Map<Long, AllyCommandEntry> allies) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new CommandRadioOpenS2C(pos, worldCenter, enemies, allies));
   }

   public static void openShipDesignBureauTo(
      ServerPlayer sp,
      BlockPos pos,
      List<AIVehicleUnit> vehicles,
      Map<Long, ShipDesignBureauTransfer> shipdocks,
      boolean isMetropolitan,
      FactionPreference preference
   ) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new ShipDesignBureauOpenS2C(pos, vehicles, shipdocks, isMetropolitan, preference));
   }

   public static void syncFactionAddTo(ServerPlayer sp, FactionRenderEntry entry) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new FactionMapAddS2C(entry));
   }

   public static void syncFactionAddAll(FactionRenderEntry entry) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new FactionMapAddS2C(entry));
   }

   public static void syncFactionRemove(long factionId) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new FactionMapRemoveS2C(factionId));
   }

   public static void syncBattleAdd(long key, BattleRenderEntry entry) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new BattleMapAddS2C(entry));
   }

   public static void syncBattleAddTo(ServerPlayer sp, BattleRenderEntry entry) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new BattleMapAddS2C(entry));
   }

   public static void syncBattleRemove(long key) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new BattleMapRemoveS2C(key));
   }

   public static void syncFleetAdd(FleetRenderEntry entry) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new FleetMapAddS2C(entry));
   }

   public static void syncFleetAddTo(ServerPlayer sp, FleetRenderEntry entry) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new FleetMapAddS2C(entry));
   }

   public static void syncFleetRemove(long key) {
      CHANNEL.send(PacketDistributor.ALL.noArg(), new FleetMapRemoveS2C(key));
   }

   public static void openSafeHarborTo(ServerPlayer sp, BlockPos pos, TaovSafeSpotData data, List<TaovMissionUnit> missions) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new SafeHarborOpenS2C(pos, data, missions));
   }

   public static void openTrainingInstituteTo(ServerPlayer sp, TrainingInstituteBlockEntity be) {
      CHANNEL.send(
         PacketDistributor.PLAYER.with(() -> sp), new TrainingInstituteOpenS2C(be.m_58899_(), be.crews, be.instituteLevel, be.crewProfession, be.maxCrews)
      );
   }

   public static void openWharfTo(ServerPlayer sp, BlockPos pos, List<WharfShipEntry> entries) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new WharfOpenS2C(pos, entries));
   }

   public static void openCrewScreenTo(ServerPlayer sp, BaseCrewNpc crew) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new BaseCrewOpenS2C(crew.m_19879_(), crew.crewProperties, crew.m_21223_(), crew.m_21233_()));
   }
}
