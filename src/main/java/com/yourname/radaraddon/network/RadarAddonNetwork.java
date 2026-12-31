package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.VsShipCache;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class RadarAddonNetwork {
   private static final Logger LOGGER = LogManager.getLogger();
	private static final String PROTOCOL_VERSION = "393"; // Headshot kills and aircraft hits, unchanged packet IDs and payload layout.
	// 389: Distinct active medium rack kinds 83 and 87, unchanged packet IDs.
	// 385: explicit idempotent HMS one-shot scan source. 384: airborne/FCR observed target domain and size; no new packet IDs. 383: shared RF observation capture/progress/errors and query hint; FCR metadata; no new packet IDs. 382: airborne radar profiles 5-8, 12/16 km display and HUD cue capacity 12; no new packet IDs. 381: airborne observation quality/state + RF profile/readiness; FCR observation metadata; RESET_SEARCH code 14. No new packet IDs. 380: imported composite rail kinds 80-84; packet IDs unchanged. 379: combined rack rail identity in cockpit/FCR/fire/seeker packets, retains HSE launch pose/velocity; no new packet IDs. 378: AamLaunchDir pairing pose and full velocity.  377: STRIKE-1 company bombing contract: CompanyOffer/CompanyContract trailing strike data, CompanySnapshot trailing gameTime/withPhotos, CompanyHallActionPacket.Action STRIKE_PHOTO appended; no new packets. 376: ART-INT-1 rack kind 79 (medium anti-missile, Sea Sparrow box) in the FCR / pylon slot lists; KG bombs reuse kind 23; no new packets. 375: AIR-GND-1 SetAirborneMode code 13 = HUD selected weapon class (AAM gates the cockpit radar to air targets); no new packets. 374: heavy bomb release-clock entity data and appended wing-kit kinds; no new packets. 373: NukeSpectaclePacket / WariumBlastFxPacket trailing playAudio boolean (naval shell dedicated explode sound, GPT 10-29 Squad 44 audio port). 372: AR-ANT AntennaDirectoryPacket active dish pos (after remoteRf). 371: EM-1 SetAirborneMode code 12 = HUD catapult launch key. 370: VW-1 SetAirborneMode codes 10/11 = HUD wheel brake (hold, 1 s lease) / parking brake. 369: VW-1 SetAirborneMode code 9 = HUD landing-gear lever. 368: AR-2 own IFF code in the AirborneScanWire tail. 367: AR-1 airborne radar raster tail (AirborneScanWire), SetAirborneMode codes 6-8 (EO head-aim / scan volume), LockAirborneTarget source byte. 366: ECS-2 ApsMode 3=MANUAL in the ECS mode/data packets (ECS-2 E1; new packets on channel radaraddon:ecs2)
	public static String protocol() { return PROTOCOL_VERSION; }
   public static final SimpleChannel INSTANCE = NetworkRegistry.newSimpleChannel(
      new ResourceLocation("radaraddon", "main"), () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals
   );
   private static int id = 0;

   public static void register() {
      INSTANCE.registerMessage(id++, SetGuidanceModePacket.class, SetGuidanceModePacket::encode, SetGuidanceModePacket::decode, SetGuidanceModePacket::handle);
      INSTANCE.registerMessage(
         id++, GuidanceModeSyncPacket.class, GuidanceModeSyncPacket::encode, GuidanceModeSyncPacket::decode, GuidanceModeSyncPacket::handle
      );
      INSTANCE.registerMessage(id++, RemoveCandidatePacket.class, RemoveCandidatePacket::encode, RemoveCandidatePacket::decode, RemoveCandidatePacket::handle);
      INSTANCE.registerMessage(
         id++, AirborneRadarDataPacket.class, AirborneRadarDataPacket::encode, AirborneRadarDataPacket::decode, AirborneRadarDataPacket::handle
      );
      INSTANCE.registerMessage(
         id++, LockAirborneTargetPacket.class, LockAirborneTargetPacket::encode, LockAirborneTargetPacket::decode, LockAirborneTargetPacket::handle
      );
      INSTANCE.registerMessage(id++, SetAirborneModePacket.class, SetAirborneModePacket::encode, SetAirborneModePacket::decode, SetAirborneModePacket::handle);
      INSTANCE.registerMessage(
         id++, AirborneMarkSourcePacket.class, AirborneMarkSourcePacket::encode, AirborneMarkSourcePacket::decode, AirborneMarkSourcePacket::handle
      );
      INSTANCE.registerMessage(
         id++, SetAirborneChannelPacket.class, SetAirborneChannelPacket::encode, SetAirborneChannelPacket::decode, SetAirborneChannelPacket::handle
      );
      INSTANCE.registerMessage(id++, AddCandidatePacket.class, AddCandidatePacket::encode, AddCandidatePacket::decode, AddCandidatePacket::handle);
      INSTANCE.registerMessage(id++, SetRadarBandPacket.class, SetRadarBandPacket::encode, SetRadarBandPacket::decode, SetRadarBandPacket::handle);
      INSTANCE.registerMessage(id++, SetRadarModePacket.class, SetRadarModePacket::encode, SetRadarModePacket::decode, SetRadarModePacket::handle);
      INSTANCE.registerMessage(id++, SetScanAnglePacket.class, SetScanAnglePacket::encode, SetScanAnglePacket::decode, SetScanAnglePacket::handle);
      INSTANCE.registerMessage(id++, ToggleDumbModePacket.class, ToggleDumbModePacket::encode, ToggleDumbModePacket::decode, ToggleDumbModePacket::handle);
      INSTANCE.registerMessage(id++, TestFirePacket.class, TestFirePacket::encode, TestFirePacket::decode, TestFirePacket::handle);
      INSTANCE.registerMessage(id++, SearchRadiusPacket.class, SearchRadiusPacket::encode, SearchRadiusPacket::decode, SearchRadiusPacket::handle);
      INSTANCE.registerMessage(id++, ScanDataPacket.class, ScanDataPacket::encode, ScanDataPacket::decode, ScanDataPacket::handle);
      INSTANCE.registerMessage(id++, TogglePowerPacket.class, TogglePowerPacket::encode, TogglePowerPacket::decode, TogglePowerPacket::handle);
      INSTANCE.registerMessage(id++, LockShipPacket.class, LockShipPacket::encode, LockShipPacket::decode, LockShipPacket::handle);
      INSTANCE.registerMessage(id++, SetIffCodePacket.class, SetIffCodePacket::encode, SetIffCodePacket::decode, SetIffCodePacket::handle);
      INSTANCE.registerMessage(id++, HandoffAckPacket.class, HandoffAckPacket::encode, HandoffAckPacket::decode, HandoffAckPacket::handle);
      INSTANCE.registerMessage(id++, FcrWeaponListPacket.class, FcrWeaponListPacket::encode, FcrWeaponListPacket::decode, FcrWeaponListPacket::handle);
      INSTANCE.registerMessage(id++, FcrWeaponActionPacket.class, FcrWeaponActionPacket::encode, FcrWeaponActionPacket::decode, FcrWeaponActionPacket::handle);
      INSTANCE.registerMessage(id++, FcrStrikeStatusPacket.class, FcrStrikeStatusPacket::encode, FcrStrikeStatusPacket::decode, FcrStrikeStatusPacket::handle);
      INSTANCE.registerMessage(id++, TrackingDataPacket.class, TrackingDataPacket::encode, TrackingDataPacket::decode, TrackingDataPacket::handle);
      INSTANCE.registerMessage(id++, RequestSyncPacket.class, RequestSyncPacket::encode, RequestSyncPacket::decode, RequestSyncPacket::handle);
      INSTANCE.registerMessage(id++, DesignatorDataPacket.class, DesignatorDataPacket::encode, DesignatorDataPacket::decode, DesignatorDataPacket::handle);
      INSTANCE.registerMessage(
         id++, DesignatorSelectPacket.class, DesignatorSelectPacket::encode, DesignatorSelectPacket::decode, DesignatorSelectPacket::handle
      );
      INSTANCE.registerMessage(id++, ESMDataPacket.class, ESMDataPacket::encode, ESMDataPacket::decode, ESMDataPacket::handle);
      INSTANCE.registerMessage(id++, DataLinkStatusPacket.class, DataLinkStatusPacket::encode, DataLinkStatusPacket::decode, DataLinkStatusPacket::handle);
      INSTANCE.registerMessage(id++, ToggleJammingPacket.class, ToggleJammingPacket::encode, ToggleJammingPacket::decode, ToggleJammingPacket::handle);
      INSTANCE.registerMessage(
         id++,
         DesignatorManualTargetPacket.class,
         DesignatorManualTargetPacket::encode,
         DesignatorManualTargetPacket::decode,
         DesignatorManualTargetPacket::handle
      );
      INSTANCE.registerMessage(id++, ESMMarkSourcePacket.class, ESMMarkSourcePacket::encode, ESMMarkSourcePacket::decode, ESMMarkSourcePacket::handle);
      INSTANCE.registerMessage(id++, RemoveFromQueuePacket.class, RemoveFromQueuePacket::encode, RemoveFromQueuePacket::decode, RemoveFromQueuePacket::handle);
      INSTANCE.registerMessage(
         id++, MissileWarningDataPacket.class, MissileWarningDataPacket::encode, MissileWarningDataPacket::decode, MissileWarningDataPacket::handle
      );
      INSTANCE.registerMessage(
         id++, MissileWarningRadiusPacket.class, MissileWarningRadiusPacket::encode, MissileWarningRadiusPacket::decode, MissileWarningRadiusPacket::handle
      );
      INSTANCE.registerMessage(
         id++, MissileWarningApsModePacket.class, MissileWarningApsModePacket::encode, MissileWarningApsModePacket::decode, MissileWarningApsModePacket::handle
      );
      INSTANCE.registerMessage(
         id++, MissileWarningEngagePacket.class, MissileWarningEngagePacket::encode, MissileWarningEngagePacket::decode, MissileWarningEngagePacket::handle
      );
      INSTANCE.registerMessage(
         id++, SendManualToTrackingPacket.class, SendManualToTrackingPacket::encode, SendManualToTrackingPacket::decode, SendManualToTrackingPacket::handle
      );
      INSTANCE.registerMessage(id++, AIMissileDataPacket.class, AIMissileDataPacket::encode, AIMissileDataPacket::decode, AIMissileDataPacket::handle);
      INSTANCE.registerMessage(id++, AIMissileSelectPacket.class, AIMissileSelectPacket::encode, AIMissileSelectPacket::decode, AIMissileSelectPacket::handle);
      INSTANCE.registerMessage(id++, ToggleDeceptionPacket.class, ToggleDeceptionPacket::encode, ToggleDeceptionPacket::decode, ToggleDeceptionPacket::handle);
      INSTANCE.registerMessage(id++, ToggleChaffPacket.class, ToggleChaffPacket::encode, ToggleChaffPacket::decode, ToggleChaffPacket::handle);
      INSTANCE.registerMessage(
         id++, SetDataLinkChannelPacket.class, SetDataLinkChannelPacket::encode, SetDataLinkChannelPacket::decode, SetDataLinkChannelPacket::handle
      );
      INSTANCE.registerMessage(
         id++,
         AIWeaponControllerConfigPacket.class,
         AIWeaponControllerConfigPacket::encode,
         AIWeaponControllerConfigPacket::decode,
         AIWeaponControllerConfigPacket::handle
      );
      INSTANCE.registerMessage(id++, AISensorConfigPacket.class, AISensorConfigPacket::encode, AISensorConfigPacket::decode, AISensorConfigPacket::handle);
      INSTANCE.registerMessage(
         id++,
         AIWeaponControllerDataPacket.class,
         AIWeaponControllerDataPacket::encode,
         AIWeaponControllerDataPacket::decode,
         AIWeaponControllerDataPacket::handle
      );
      INSTANCE.registerMessage(id++, AISensorDataPacket.class, AISensorDataPacket::encode, AISensorDataPacket::decode, AISensorDataPacket::handle);
      INSTANCE.registerMessage(
         id++, AIArtilleryConfigPacket.class, AIArtilleryConfigPacket::encode, AIArtilleryConfigPacket::decode, AIArtilleryConfigPacket::handle
      );
      INSTANCE.registerMessage(id++, AIArtilleryDataPacket.class, AIArtilleryDataPacket::encode, AIArtilleryDataPacket::decode, AIArtilleryDataPacket::handle);
      INSTANCE.registerMessage(id++, ToggleHeadTrackPacket.class, ToggleHeadTrackPacket::encode, ToggleHeadTrackPacket::decode, ToggleHeadTrackPacket::handle);
      INSTANCE.registerMessage(id++, HeadTrackLockPacket.class, HeadTrackLockPacket::encode, HeadTrackLockPacket::decode, HeadTrackLockPacket::handle);
      INSTANCE.registerMessage(id++, EnterRtsModePacket.class, EnterRtsModePacket::encode, EnterRtsModePacket::decode, EnterRtsModePacket::handle);
      INSTANCE.registerMessage(id++, ExitRtsModePacket.class, ExitRtsModePacket::encode, ExitRtsModePacket::decode, ExitRtsModePacket::handle);
      INSTANCE.registerMessage(id++, RtsCameraMovePacket.class, RtsCameraMovePacket::encode, RtsCameraMovePacket::decode, RtsCameraMovePacket::handle);
      INSTANCE.registerMessage(id++, SquadronCommandPacket.class, SquadronCommandPacket::encode, SquadronCommandPacket::decode, SquadronCommandPacket::handle);
      INSTANCE.registerMessage(id++, SquadronSelectPacket.class, SquadronSelectPacket::encode, SquadronSelectPacket::decode, SquadronSelectPacket::handle);
      INSTANCE.registerMessage(id++, SquadronSyncPacket.class, SquadronSyncPacket::encode, SquadronSyncPacket::decode, SquadronSyncPacket::handle);
      INSTANCE.registerMessage(id++, RunwayCheckPacket.class, RunwayCheckPacket::encode, RunwayCheckPacket::decode, RunwayCheckPacket::handle);
      INSTANCE.registerMessage(id++, HangarSyncPacket.class, HangarSyncPacket::encode, HangarSyncPacket::decode, HangarSyncPacket::handle);
      INSTANCE.registerMessage(id++, HangarResourcePacket.class, HangarResourcePacket::encode, HangarResourcePacket::decode, HangarResourcePacket::handle);
      INSTANCE.registerMessage(id++, AircraftBaySyncPacket.class, AircraftBaySyncPacket::encode, AircraftBaySyncPacket::decode, AircraftBaySyncPacket::handle);
      INSTANCE.registerMessage(
         id++, AircraftBayActionPacket.class, AircraftBayActionPacket::encode, AircraftBayActionPacket::decode, AircraftBayActionPacket::handle
      );
      INSTANCE.registerMessage(
         id++, AircraftBayOutlinePacket.class, AircraftBayOutlinePacket::encode, AircraftBayOutlinePacket::decode, AircraftBayOutlinePacket::handle
      );
      INSTANCE.registerMessage(id++, PhysDiagOpenPacket.class, PhysDiagOpenPacket::encode, PhysDiagOpenPacket::decode, PhysDiagOpenPacket::handle);
      INSTANCE.registerMessage(id++, PhysDiagSyncPacket.class, PhysDiagSyncPacket::encode, PhysDiagSyncPacket::decode, PhysDiagSyncPacket::handle);
      INSTANCE.registerMessage(id++, PhysDiagActionPacket.class, PhysDiagActionPacket::encode, PhysDiagActionPacket::decode, PhysDiagActionPacket::handle);
      INSTANCE.registerMessage(id++, PhysHistorySyncPacket.class, PhysHistorySyncPacket::encode, PhysHistorySyncPacket::decode, PhysHistorySyncPacket::handle);
      INSTANCE.registerMessage(id++, OpsMapSyncPacket.class, OpsMapSyncPacket::encode, OpsMapSyncPacket::decode, OpsMapSyncPacket::handle);
      INSTANCE.registerMessage(id++, OpsMapActionPacket.class, OpsMapActionPacket::encode, OpsMapActionPacket::decode, OpsMapActionPacket::handle);
      INSTANCE.registerMessage(id++, CreateSquadronPacket.class, CreateSquadronPacket::encode, CreateSquadronPacket::decode, CreateSquadronPacket::handle);
      INSTANCE.registerMessage(id++, TakeoffPacket.class, TakeoffPacket::encode, TakeoffPacket::decode, TakeoffPacket::handle);
      INSTANCE.registerMessage(id++, SubmarineAdjustPacket.class, SubmarineAdjustPacket::encode, SubmarineAdjustPacket::decode, SubmarineAdjustPacket::handle);
      INSTANCE.registerMessage(id++, HeliRotorAdjustPacket.class, HeliRotorAdjustPacket::encode, HeliRotorAdjustPacket::decode, HeliRotorAdjustPacket::handle);
      INSTANCE.registerMessage(id++, AirshipHelmAdjustPacket.class, AirshipHelmAdjustPacket::encode, AirshipHelmAdjustPacket::decode, AirshipHelmAdjustPacket::handle);
      INSTANCE.registerMessage(id++, AirshipBusStatusPacket.class, AirshipBusStatusPacket::encode, AirshipBusStatusPacket::decode, AirshipBusStatusPacket::handle);
      INSTANCE.registerMessage(id++, AirshipHelmPreviewPacket.class, AirshipHelmPreviewPacket::encode, AirshipHelmPreviewPacket::decode, AirshipHelmPreviewPacket::handle);
      INSTANCE.registerMessage(id++, SubmarineSyncPacket.class, SubmarineSyncPacket::encode, SubmarineSyncPacket::decode, SubmarineSyncPacket::handle);
      INSTANCE.registerMessage(id++, SonarDataPacket.class, SonarDataPacket::encode, SonarDataPacket::decode, SonarDataPacket::handle);
      INSTANCE.registerMessage(id++, SonarActionPacket.class, SonarActionPacket::encode, SonarActionPacket::decode, SonarActionPacket::handle);
      INSTANCE.registerMessage(
         id++, EnterDesignatorRtsPacket.class, EnterDesignatorRtsPacket::encode, EnterDesignatorRtsPacket::decode, EnterDesignatorRtsPacket::handle
      );
      INSTANCE.registerMessage(
         id++,
         RequestEnterDesignatorRtsPacket.class,
         RequestEnterDesignatorRtsPacket::encode,
         RequestEnterDesignatorRtsPacket::decode,
         RequestEnterDesignatorRtsPacket::handle
      );
      INSTANCE.registerMessage(
         id++, ExitDesignatorRtsPacket.class, ExitDesignatorRtsPacket::encode, ExitDesignatorRtsPacket::decode, ExitDesignatorRtsPacket::handle
      );
      INSTANCE.registerMessage(
         id++,
         DesignatorRtsCameraMovePacket.class,
         DesignatorRtsCameraMovePacket::encode,
         DesignatorRtsCameraMovePacket::decode,
         DesignatorRtsCameraMovePacket::handle
      );
      INSTANCE.registerMessage(
         id++, DesignatorRtsSyncPacket.class, DesignatorRtsSyncPacket::encode, DesignatorRtsSyncPacket::decode, DesignatorRtsSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, DesignatorRtsLockPacket.class, DesignatorRtsLockPacket::encode, DesignatorRtsLockPacket::decode, DesignatorRtsLockPacket::handle
      );
      INSTANCE.registerMessage(id++, MissileChaseCamPacket.class, MissileChaseCamPacket::encode, MissileChaseCamPacket::decode, MissileChaseCamPacket::handle);
      INSTANCE.registerMessage(
         id++, MissileChaseStatePacket.class, MissileChaseStatePacket::encode, MissileChaseStatePacket::decode, MissileChaseStatePacket::handle
      );
      INSTANCE.registerMessage(id++, EnterPeriscopePacket.class, EnterPeriscopePacket::encode, EnterPeriscopePacket::decode, EnterPeriscopePacket::handle);
      INSTANCE.registerMessage(id++, ExitPeriscopePacket.class, ExitPeriscopePacket::encode, ExitPeriscopePacket::decode, ExitPeriscopePacket::handle);
      INSTANCE.registerMessage(id++, PeriscopeSyncPacket.class, PeriscopeSyncPacket::encode, PeriscopeSyncPacket::decode, PeriscopeSyncPacket::handle);
      INSTANCE.registerMessage(id++, PeriscopeMastPacket.class, PeriscopeMastPacket::encode, PeriscopeMastPacket::decode, PeriscopeMastPacket::handle);
      INSTANCE.registerMessage(id++, PeriscopeMarkPacket.class, PeriscopeMarkPacket::encode, PeriscopeMarkPacket::decode, PeriscopeMarkPacket::handle);
      INSTANCE.registerMessage(id++, EnterLaserPodPacket.class, EnterLaserPodPacket::encode, EnterLaserPodPacket::decode, EnterLaserPodPacket::handle);
      INSTANCE.registerMessage(id++, ExitLaserPodPacket.class, ExitLaserPodPacket::encode, ExitLaserPodPacket::decode, ExitLaserPodPacket::handle);
      INSTANCE.registerMessage(id++, LaserPodSyncPacket.class, LaserPodSyncPacket::encode, LaserPodSyncPacket::decode, LaserPodSyncPacket::handle);
      INSTANCE.registerMessage(
         id++, RequestEnterLaserPodPacket.class, RequestEnterLaserPodPacket::encode, RequestEnterLaserPodPacket::decode, RequestEnterLaserPodPacket::handle
      );
      INSTANCE.registerMessage(
         id++, LaserPodSelectRackPacket.class, LaserPodSelectRackPacket::encode, LaserPodSelectRackPacket::decode, LaserPodSelectRackPacket::handle
      );
      INSTANCE.registerMessage(
         id++, LaserPodRackSyncPacket.class, LaserPodRackSyncPacket::encode, LaserPodRackSyncPacket::decode, LaserPodRackSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, LaserPodFeedbackPacket.class, LaserPodFeedbackPacket::encode, LaserPodFeedbackPacket::decode, LaserPodFeedbackPacket::handle
      );
      INSTANCE.registerMessage(
         id++, LaserPodMunitionSpawnPacket.class, LaserPodMunitionSpawnPacket::encode, LaserPodMunitionSpawnPacket::decode, LaserPodMunitionSpawnPacket::handle
      );
      INSTANCE.registerMessage(
         id++, BindSensorDisplayPacket.class, BindSensorDisplayPacket::encode, BindSensorDisplayPacket::decode, BindSensorDisplayPacket::handle
      );
      INSTANCE.registerMessage(
         id++, SetSensorDisplayModePacket.class, SetSensorDisplayModePacket::encode, SetSensorDisplayModePacket::decode, SetSensorDisplayModePacket::handle
      );
      INSTANCE.registerMessage(id++, WatchSensorFeedPacket.class, WatchSensorFeedPacket::encode, WatchSensorFeedPacket::decode, WatchSensorFeedPacket::handle);
      INSTANCE.registerMessage(id++, ScreenShakePacket.class, ScreenShakePacket::encode, ScreenShakePacket::decode, ScreenShakePacket::handle);
      INSTANCE.registerMessage(id++, AamLaunchDirPacket.class, AamLaunchDirPacket::encode, AamLaunchDirPacket::decode, AamLaunchDirPacket::handle);
      INSTANCE.registerMessage(id++, BombHangDirPacket.class, BombHangDirPacket::encode, BombHangDirPacket::decode, BombHangDirPacket::handle);
      INSTANCE.registerMessage(id++, TinnitusPacket.class, TinnitusPacket::encode, TinnitusPacket::decode, TinnitusPacket::handle);
      INSTANCE.registerMessage(id++, CycleDataLinkPacket.class, CycleDataLinkPacket::encode, CycleDataLinkPacket::decode, CycleDataLinkPacket::handle);
      INSTANCE.registerMessage(id++, SetDataLinkCallsignPacket.class, SetDataLinkCallsignPacket::encode, SetDataLinkCallsignPacket::decode, SetDataLinkCallsignPacket::handle);
      INSTANCE.registerMessage(
         id++, BallisticAssistHudPacket.class, BallisticAssistHudPacket::encode, BallisticAssistHudPacket::decode, BallisticAssistHudPacket::handle
      );
      INSTANCE.registerMessage(id++, ShipYardOpenPacket.class, ShipYardOpenPacket::encode, ShipYardOpenPacket::decode, ShipYardOpenPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardSyncPacket.class, ShipYardSyncPacket::encode, ShipYardSyncPacket::decode, ShipYardSyncPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardActionPacket.class, ShipYardActionPacket::encode, ShipYardActionPacket::decode, ShipYardActionPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardNotesPacket.class, ShipYardNotesPacket::encode, ShipYardNotesPacket::decode, ShipYardNotesPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardSectionPacket.class, ShipYardSectionPacket::encode, ShipYardSectionPacket::decode, ShipYardSectionPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardMeshPacket.class, ShipYardMeshPacket::encode, ShipYardMeshPacket::decode, ShipYardMeshPacket::handle);
      INSTANCE.registerMessage(id++, ShipYardPreviewPacket.class, ShipYardPreviewPacket::encode, ShipYardPreviewPacket::decode, ShipYardPreviewPacket::handle);
      INSTANCE.registerMessage(id++, RecycleBinOpenPacket.class, RecycleBinOpenPacket::encode, RecycleBinOpenPacket::decode, RecycleBinOpenPacket::handle);
      INSTANCE.registerMessage(id++, RecycleBinSyncPacket.class, RecycleBinSyncPacket::encode, RecycleBinSyncPacket::decode, RecycleBinSyncPacket::handle);
      INSTANCE.registerMessage(
         id++, RecycleBinActionPacket.class, RecycleBinActionPacket::encode, RecycleBinActionPacket::decode, RecycleBinActionPacket::handle
      );
      INSTANCE.registerMessage(id++, RouteBoardOpenPacket.class, RouteBoardOpenPacket::encode, RouteBoardOpenPacket::decode, RouteBoardOpenPacket::handle);
      INSTANCE.registerMessage(id++, RouteBoardSyncPacket.class, RouteBoardSyncPacket::encode, RouteBoardSyncPacket::decode, RouteBoardSyncPacket::handle);
      INSTANCE.registerMessage(
         id++, RouteBoardActionPacket.class, RouteBoardActionPacket::encode, RouteBoardActionPacket::decode, RouteBoardActionPacket::handle
      );
      INSTANCE.registerMessage(id++, ArenaOpenPacket.class, ArenaOpenPacket::encode, ArenaOpenPacket::decode, ArenaOpenPacket::handle);
      INSTANCE.registerMessage(id++, ArenaSyncPacket.class, ArenaSyncPacket::encode, ArenaSyncPacket::decode, ArenaSyncPacket::handle);
      INSTANCE.registerMessage(id++, ArenaActionPacket.class, ArenaActionPacket::encode, ArenaActionPacket::decode, ArenaActionPacket::handle);
      INSTANCE.registerMessage(id++, ArenaMatchHudPacket.class, ArenaMatchHudPacket::encode, ArenaMatchHudPacket::decode, ArenaMatchHudPacket::handle);
      INSTANCE.registerMessage(id++, ArenaMatchOpenPacket.class, ArenaMatchOpenPacket::encode, ArenaMatchOpenPacket::decode, ArenaMatchOpenPacket::handle);
      INSTANCE.registerMessage(id++, ArenaResultPacket.class, ArenaResultPacket::encode, ArenaResultPacket::decode, ArenaResultPacket::handle);
      INSTANCE.registerMessage(
         id++, CarrierPlaneSyncPacket.class, CarrierPlaneSyncPacket::encode, CarrierPlaneSyncPacket::decode, CarrierPlaneSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CarrierBlockActionPacket.class, CarrierBlockActionPacket::encode, CarrierBlockActionPacket::decode, CarrierBlockActionPacket::handle
      );
      INSTANCE.registerMessage(
         id++, EnterCarrierTacticalPacket.class, EnterCarrierTacticalPacket::encode, EnterCarrierTacticalPacket::decode, EnterCarrierTacticalPacket::handle
      );
      INSTANCE.registerMessage(
         id++,
         CarrierTacticalCameraMovePacket.class,
         CarrierTacticalCameraMovePacket::encode,
         CarrierTacticalCameraMovePacket::decode,
         CarrierTacticalCameraMovePacket::handle
      );
      INSTANCE.registerMessage(
         id++, ExitCarrierTacticalPacket.class, ExitCarrierTacticalPacket::encode, ExitCarrierTacticalPacket::decode, ExitCarrierTacticalPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CarrierStrikePosPacket.class, CarrierStrikePosPacket::encode, CarrierStrikePosPacket::decode, CarrierStrikePosPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CarrierTacticalStatusPacket.class, CarrierTacticalStatusPacket::encode, CarrierTacticalStatusPacket::decode, CarrierTacticalStatusPacket::handle
      );
      INSTANCE.registerMessage(
         id++,
         CarrierSquadronCommandPacket.class,
         CarrierSquadronCommandPacket::encode,
         CarrierSquadronCommandPacket::decode,
         CarrierSquadronCommandPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CarrierTacticalToastPacket.class, CarrierTacticalToastPacket::encode, CarrierTacticalToastPacket::decode, CarrierTacticalToastPacket::handle
      );
      INSTANCE.registerMessage(id++, RadioOpenPacket.class, RadioOpenPacket::encode, RadioOpenPacket::decode, RadioOpenPacket::handle);
      INSTANCE.registerMessage(id++, RadioTunePacket.class, RadioTunePacket::encode, RadioTunePacket::decode, RadioTunePacket::handle);
      INSTANCE.registerMessage(id++, RadioTuneAckPacket.class, RadioTuneAckPacket::encode, RadioTuneAckPacket::decode, RadioTuneAckPacket::handle);
      INSTANCE.registerMessage(id++, RadioSendTextPacket.class, RadioSendTextPacket::encode, RadioSendTextPacket::decode, RadioSendTextPacket::handle);
      INSTANCE.registerMessage(id++, RadioPttPacket.class, RadioPttPacket::encode, RadioPttPacket::decode, RadioPttPacket::handle);
      INSTANCE.registerMessage(id++, RadioActionPacket.class, RadioActionPacket::encode, RadioActionPacket::decode, RadioActionPacket::handle);
      INSTANCE.registerMessage(id++, RadioLogSyncPacket.class, RadioLogSyncPacket::encode, RadioLogSyncPacket::decode, RadioLogSyncPacket::handle);
      INSTANCE.registerMessage(id++, RadioPresencePacket.class, RadioPresencePacket::encode, RadioPresencePacket::decode, RadioPresencePacket::handle);
      INSTANCE.registerMessage(
         id++,
         SetEngineTelegraphOrderPacket.class,
         SetEngineTelegraphOrderPacket::encode,
         SetEngineTelegraphOrderPacket::decode,
         SetEngineTelegraphOrderPacket::handle
      );
      INSTANCE.registerMessage(
         id++, SetSteeringGearAnglePacket.class, SetSteeringGearAnglePacket::encode, SetSteeringGearAnglePacket::decode, SetSteeringGearAnglePacket::handle
      );
      INSTANCE.registerMessage(
         id++, CarrierMocapActionPacket.class, CarrierMocapActionPacket::encode, CarrierMocapActionPacket::decode, CarrierMocapActionPacket::handle
      );
      INSTANCE.registerMessage(
         id++, OpenMocapStudioPacket.class, OpenMocapStudioPacket::encode, OpenMocapStudioPacket::decode, OpenMocapStudioPacket::handle
      );
      INSTANCE.registerMessage(
         id++, EnterCannonScopePacket.class, EnterCannonScopePacket::encode, EnterCannonScopePacket::decode, EnterCannonScopePacket::handle
      );
      INSTANCE.registerMessage(
         id++, ExitCannonScopePacket.class, ExitCannonScopePacket::encode, ExitCannonScopePacket::decode, ExitCannonScopePacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeSyncPacket.class, CannonScopeSyncPacket::encode, CannonScopeSyncPacket::decode, CannonScopeSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeSettingsPacket.class, CannonScopeSettingsPacket::encode, CannonScopeSettingsPacket::decode, CannonScopeSettingsPacket::handle
      );
      INSTANCE.registerMessage(
         id++, AamRackSettingsPacket.class, AamRackSettingsPacket::encode, AamRackSettingsPacket::decode, AamRackSettingsPacket::handle
      );
      INSTANCE.registerMessage(
         id++, RequestEnterCannonScopePacket.class, RequestEnterCannonScopePacket::encode, RequestEnterCannonScopePacket::decode, RequestEnterCannonScopePacket::handle
      );
      INSTANCE.registerMessage(
         id++, FlipCannonScopeSidePacket.class, FlipCannonScopeSidePacket::encode, FlipCannonScopeSidePacket::decode, FlipCannonScopeSidePacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeLoadoutPacket.class, CannonScopeLoadoutPacket::encode, CannonScopeLoadoutPacket::decode, CannonScopeLoadoutPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeRangeZeroPacket.class, CannonScopeRangeZeroPacket::encode, CannonScopeRangeZeroPacket::decode, CannonScopeRangeZeroPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeSteerPacket.class, CannonScopeSteerPacket::encode, CannonScopeSteerPacket::decode, CannonScopeSteerPacket::handle
      );
      INSTANCE.registerMessage(
         id++, CannonScopeFirePacket.class, CannonScopeFirePacket::encode, CannonScopeFirePacket::decode, CannonScopeFirePacket::handle
      );
      INSTANCE.registerMessage(
         id++, EnterBatteryTelescopePacket.class, EnterBatteryTelescopePacket::encode, EnterBatteryTelescopePacket::decode, EnterBatteryTelescopePacket::handle
      );
      INSTANCE.registerMessage(
         id++, ExitBatteryTelescopePacket.class, ExitBatteryTelescopePacket::encode, ExitBatteryTelescopePacket::decode, ExitBatteryTelescopePacket::handle
      );
      INSTANCE.registerMessage(
         id++, BatteryTelescopeAimPacket.class, BatteryTelescopeAimPacket::encode, BatteryTelescopeAimPacket::decode, BatteryTelescopeAimPacket::handle
      );
      INSTANCE.registerMessage(
         id++, BatteryTelescopeFirePacket.class, BatteryTelescopeFirePacket::encode, BatteryTelescopeFirePacket::decode, BatteryTelescopeFirePacket::handle
      );
      INSTANCE.registerMessage(
         id++, BatteryTelescopeLoadoutPacket.class, BatteryTelescopeLoadoutPacket::encode, BatteryTelescopeLoadoutPacket::decode, BatteryTelescopeLoadoutPacket::handle
      );
      INSTANCE.registerMessage(
         id++, BatteryTelescopeSelectBankPacket.class, BatteryTelescopeSelectBankPacket::encode, BatteryTelescopeSelectBankPacket::decode, BatteryTelescopeSelectBankPacket::handle
      );
      INSTANCE.registerMessage(
         id++, BatteryTelescopeBankSyncPacket.class, BatteryTelescopeBankSyncPacket::encode, BatteryTelescopeBankSyncPacket::decode, BatteryTelescopeBankSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, com.yourname.radaraddon.guidance.aam.AamConeDebugPacket.class,
         com.yourname.radaraddon.guidance.aam.AamConeDebugPacket::encode,
         com.yourname.radaraddon.guidance.aam.AamConeDebugPacket::decode,
         com.yourname.radaraddon.guidance.aam.AamConeDebugPacket::handle
      );
      INSTANCE.registerMessage(
         id++, ShipLodOccupancyPacket.class,
         ShipLodOccupancyPacket::encode,
         ShipLodOccupancyPacket::decode,
         ShipLodOccupancyPacket::handle
      );
      INSTANCE.registerMessage(
         id++, RequestShipLodOccupancyPacket.class,
         RequestShipLodOccupancyPacket::encode,
         RequestShipLodOccupancyPacket::decode,
         RequestShipLodOccupancyPacket::handle
      );
      INSTANCE.registerMessage(id++, AntennaDirectoryPacket.class, AntennaDirectoryPacket::encode, AntennaDirectoryPacket::decode, AntennaDirectoryPacket::handle);
      INSTANCE.registerMessage(id++, AntennaBindPacket.class, AntennaBindPacket::encode, AntennaBindPacket::decode, AntennaBindPacket::handle);
      INSTANCE.registerMessage(id++, SetAntennaCallsignPacket.class, SetAntennaCallsignPacket::encode, SetAntennaCallsignPacket::decode, SetAntennaCallsignPacket::handle);
      INSTANCE.registerMessage(id++, AntennaCallsignBindPacket.class, AntennaCallsignBindPacket::encode, AntennaCallsignBindPacket::decode, AntennaCallsignBindPacket::handle);
      INSTANCE.registerMessage(id++, AirborneRackFirePacket.class, AirborneRackFirePacket::encode, AirborneRackFirePacket::decode, AirborneRackFirePacket::handle);
      INSTANCE.registerMessage(id++, SetHudCuesPacket.class, SetHudCuesPacket::encode, SetHudCuesPacket::decode, SetHudCuesPacket::handle);
      INSTANCE.registerMessage(id++, AirborneFcrDataPacket.class, AirborneFcrDataPacket::encode, AirborneFcrDataPacket::decode, AirborneFcrDataPacket::handle);
      INSTANCE.registerMessage(id++, CrewBusSyncPacket.class, CrewBusSyncPacket::encode, CrewBusSyncPacket::decode, CrewBusSyncPacket::handle);
      INSTANCE.registerMessage(id++, CrewHandoffPacket.class, CrewHandoffPacket::encode, CrewHandoffPacket::decode, CrewHandoffPacket::handle);
      INSTANCE.registerMessage(id++, SetGpsAimPacket.class, SetGpsAimPacket::encode, SetGpsAimPacket::decode, SetGpsAimPacket::handle);
      INSTANCE.registerMessage(id++, AirborneMissionActionPacket.class, AirborneMissionActionPacket::encode, AirborneMissionActionPacket::decode, AirborneMissionActionPacket::handle);
      INSTANCE.registerMessage(id++, AirborneMissionSyncPacket.class, AirborneMissionSyncPacket::encode, AirborneMissionSyncPacket::decode, AirborneMissionSyncPacket::handle);
      INSTANCE.registerMessage(id++, AirborneEsmPlotPacket.class, AirborneEsmPlotPacket::encode, AirborneEsmPlotPacket::decode, AirborneEsmPlotPacket::handle);
      INSTANCE.registerMessage(id++, AiIslandSnapshotPacket.class, AiIslandSnapshotPacket::encode, AiIslandSnapshotPacket::decode, AiIslandSnapshotPacket::handle);
      INSTANCE.registerMessage(id++, AiIslandApplyPacket.class, AiIslandApplyPacket::encode, AiIslandApplyPacket::decode, AiIslandApplyPacket::handle);
      INSTANCE.registerMessage(id++, AiIslandActionPacket.class, AiIslandActionPacket::encode, AiIslandActionPacket::decode, AiIslandActionPacket::handle);
      INSTANCE.registerMessage(id++, AiIslandOpenPacket.class, AiIslandOpenPacket::encode, AiIslandOpenPacket::decode, AiIslandOpenPacket::handle);
      INSTANCE.registerMessage(id++, RackTuneOpenPacket.class, RackTuneOpenPacket::encode, RackTuneOpenPacket::decode, RackTuneOpenPacket::handle);
      INSTANCE.registerMessage(id++, RackTuneSyncPacket.class, RackTuneSyncPacket::encode, RackTuneSyncPacket::decode, RackTuneSyncPacket::handle);
      INSTANCE.registerMessage(id++, RackTuneSavePacket.class, RackTuneSavePacket::encode, RackTuneSavePacket::decode, RackTuneSavePacket::handle);
      INSTANCE.registerMessage(id++, NukeSpectaclePacket.class, NukeSpectaclePacket::encode, NukeSpectaclePacket::decode, NukeSpectaclePacket::handle);
      INSTANCE.registerMessage(id++, BlueprintTransferPacket.class, BlueprintTransferPacket::encode, BlueprintTransferPacket::decode, BlueprintTransferPacket::handle);
      INSTANCE.registerMessage(id++, BlueprintImportResultPacket.class, BlueprintImportResultPacket::encode, BlueprintImportResultPacket::decode, BlueprintImportResultPacket::handle);
      INSTANCE.registerMessage(id++, PhysTpsHudPacket.class, PhysTpsHudPacket::encode, PhysTpsHudPacket::decode, PhysTpsHudPacket::handle);
      INSTANCE.registerMessage(id++, DesignBureauPacket.class, DesignBureauPacket::encode, DesignBureauPacket::decode, DesignBureauPacket::handle);
      INSTANCE.registerMessage(id++, WorldMapSaPacket.class, WorldMapSaPacket::encode, WorldMapSaPacket::decode, WorldMapSaPacket::handle);
      INSTANCE.registerMessage(id++, AirborneSketchActionPacket.class, AirborneSketchActionPacket::encode, AirborneSketchActionPacket::decode, AirborneSketchActionPacket::handle);
      INSTANCE.registerMessage(id++, AirborneSketchSyncPacket.class, AirborneSketchSyncPacket::encode, AirborneSketchSyncPacket::decode, AirborneSketchSyncPacket::handle);
      INSTANCE.registerMessage(id++, MissileFuelerSyncPacket.class, MissileFuelerSyncPacket::encode, MissileFuelerSyncPacket::decode, MissileFuelerSyncPacket::handle);
      INSTANCE.registerMessage(id++, MissileFuelerActionPacket.class, MissileFuelerActionPacket::encode, MissileFuelerActionPacket::decode, MissileFuelerActionPacket::handle);
      INSTANCE.registerMessage(id++, BlueprintReviewPacket.class, BlueprintReviewPacket::encode, BlueprintReviewPacket::decode, BlueprintReviewPacket::handle);
      INSTANCE.registerMessage(id++, CompanyHallOpenPacket.class, CompanyHallOpenPacket::encode, CompanyHallOpenPacket::decode, CompanyHallOpenPacket::handle);
      INSTANCE.registerMessage(id++, CompanyHallSyncPacket.class, CompanyHallSyncPacket::encode, CompanyHallSyncPacket::decode, CompanyHallSyncPacket::handle);
      INSTANCE.registerMessage(id++, CompanyHallActionPacket.class, CompanyHallActionPacket::encode, CompanyHallActionPacket::decode, CompanyHallActionPacket::handle);
      INSTANCE.registerMessage(id++, AiMissileConfigPacket.class, AiMissileConfigPacket::encode, AiMissileConfigPacket::decode, AiMissileConfigPacket::handle);
      INSTANCE.registerMessage(id++, AiMissileSyncPacket.class, AiMissileSyncPacket::encode, AiMissileSyncPacket::decode, AiMissileSyncPacket::handle);
      INSTANCE.registerMessage(id++, GalOpenPacket.class, GalOpenPacket::encode, GalOpenPacket::decode, GalOpenPacket::handle);
      INSTANCE.registerMessage(id++, GalActionPacket.class, GalActionPacket::encode, GalActionPacket::decode, GalActionPacket::handle);
      INSTANCE.registerMessage(id++, TechSyncPacket.class, TechSyncPacket::encode, TechSyncPacket::decode, TechSyncPacket::handle);
      INSTANCE.registerMessage(id++, TechActionPacket.class, TechActionPacket::encode, TechActionPacket::decode, TechActionPacket::handle);
      INSTANCE.registerMessage(id++, NavalFcActionPacket.class, NavalFcActionPacket::encode, NavalFcActionPacket::decode, NavalFcActionPacket::handle);
      INSTANCE.registerMessage(id++, NavalFcSyncPacket.class, NavalFcSyncPacket::encode, NavalFcSyncPacket::decode, NavalFcSyncPacket::handle);
      INSTANCE.registerMessage(id++, SensorHandoffPacket.class, SensorHandoffPacket::encode, SensorHandoffPacket::decode, SensorHandoffPacket::handle);
      INSTANCE.registerMessage(id++, SearchHandoffSyncPacket.class, SearchHandoffSyncPacket::encode, SearchHandoffSyncPacket::decode, SearchHandoffSyncPacket::handle);
      INSTANCE.registerMessage(id++, BatteryTelescopeMarkPacket.class, BatteryTelescopeMarkPacket::encode, BatteryTelescopeMarkPacket::decode, BatteryTelescopeMarkPacket::handle);
      INSTANCE.registerMessage(id++, CbrSyncPacket.class, CbrSyncPacket::encode, CbrSyncPacket::decode, CbrSyncPacket::handle);
      INSTANCE.registerMessage(id++, LaserPointerConfigPacket.class, LaserPointerConfigPacket::encode, LaserPointerConfigPacket::decode, LaserPointerConfigPacket::handle);
      INSTANCE.registerMessage(id++, LaserGuideWirePacket.class, LaserGuideWirePacket::encode, LaserGuideWirePacket::decode, LaserGuideWirePacket::handle);
      INSTANCE.registerMessage(id++, TacOsActionPacket.class, TacOsActionPacket::encode, TacOsActionPacket::decode, TacOsActionPacket::handle);
      INSTANCE.registerMessage(id++, TacOsSyncPacket.class, TacOsSyncPacket::encode, TacOsSyncPacket::decode, TacOsSyncPacket::handle);
      INSTANCE.registerMessage(id++, TacOsStratPacket.class, TacOsStratPacket::encode, TacOsStratPacket::decode, TacOsStratPacket::handle);
      INSTANCE.registerMessage(id++, TacOsStratActionPacket.class, TacOsStratActionPacket::encode, TacOsStratActionPacket::decode, TacOsStratActionPacket::handle);
      INSTANCE.registerMessage(id++, NavalFcPlotFxPacket.class, NavalFcPlotFxPacket::encode, NavalFcPlotFxPacket::decode, NavalFcPlotFxPacket::handle);
      INSTANCE.registerMessage(id++, WariumBlastFxPacket.class, WariumBlastFxPacket::encode, WariumBlastFxPacket::decode, WariumBlastFxPacket::handle);
      INSTANCE.registerMessage(
         id++, RadarSightFramePacket.class,
         RadarSightFramePacket::encode,
         RadarSightFramePacket::decode,
         RadarSightFramePacket::handle
      );
      INSTANCE.registerMessage(
         id++, RackVisualShiftSyncPacket.class,
         RackVisualShiftSyncPacket::encode,
         RackVisualShiftSyncPacket::decode,
         RackVisualShiftSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, NewsImagePacket.class,
         NewsImagePacket::encode,
         NewsImagePacket::decode,
         NewsImagePacket::handle
      );
      INSTANCE.registerMessage(
         id++, SeekerLampPacket.class,
         SeekerLampPacket::encode,
         SeekerLampPacket::decode,
         SeekerLampPacket::handle
      );
      INSTANCE.registerMessage(
         id++, GhostMineSyncPacket.class,
         GhostMineSyncPacket::encode,
         GhostMineSyncPacket::decode,
         GhostMineSyncPacket::handle
      );
      INSTANCE.registerMessage(
         id++, GhostMineScatterPacket.class,
         GhostMineScatterPacket::encode,
         GhostMineScatterPacket::decode,
         GhostMineScatterPacket::handle
      );
      INSTANCE.registerMessage(id++, AiLockWarnPacket.class, AiLockWarnPacket::encode, AiLockWarnPacket::decode, AiLockWarnPacket::handle);
      INSTANCE.registerMessage(id++, AiEsmConfigPacket.class, AiEsmConfigPacket::encode, AiEsmConfigPacket::decode, AiEsmConfigPacket::handle);
      INSTANCE.registerMessage(id++, AiEsmSyncPacket.class, AiEsmSyncPacket::encode, AiEsmSyncPacket::decode, AiEsmSyncPacket::handle);
      INSTANCE.registerMessage(id++, DroneStationActionPacket.class, DroneStationActionPacket::encode, DroneStationActionPacket::decode, DroneStationActionPacket::handle);
      INSTANCE.registerMessage(id++, DroneStationSyncPacket.class, DroneStationSyncPacket::encode, DroneStationSyncPacket::decode, DroneStationSyncPacket::handle);
      INSTANCE.registerMessage(id++, WingmanTacticalEnterPacket.class, WingmanTacticalEnterPacket::encode, WingmanTacticalEnterPacket::decode, WingmanTacticalEnterPacket::handle);
      INSTANCE.registerMessage(id++, WingmanTacticalClickPacket.class, WingmanTacticalClickPacket::encode, WingmanTacticalClickPacket::decode, WingmanTacticalClickPacket::handle);
      INSTANCE.registerMessage(id++, WingmanStrikeLockPacket.class, WingmanStrikeLockPacket::encode, WingmanStrikeLockPacket::decode, WingmanStrikeLockPacket::handle);
      INSTANCE.registerMessage(id++, WingmanStickPacket.class, WingmanStickPacket::encode, WingmanStickPacket::decode, WingmanStickPacket::handle);
      INSTANCE.registerMessage(id++, RadioNetActionPacket.class, RadioNetActionPacket::encode, RadioNetActionPacket::decode, RadioNetActionPacket::handle);
      INSTANCE.registerMessage(id++, RadioNetSyncPacket.class, RadioNetSyncPacket::encode, RadioNetSyncPacket::decode, RadioNetSyncPacket::handle);
      INSTANCE.registerMessage(id++, EwActionPacket.class, EwActionPacket::encode, EwActionPacket::decode, EwActionPacket::handle);
      INSTANCE.registerMessage(id++, MiluStrikePacket.class, MiluStrikePacket::encode, MiluStrikePacket::decode, MiluStrikePacket::handle);
      INSTANCE.registerMessage(id++, MiluStrikeFirePacket.class, MiluStrikeFirePacket::encode, MiluStrikeFirePacket::decode, MiluStrikeFirePacket::handle);
      INSTANCE.registerMessage(id++, MiluHoldSnapPacket.class, MiluHoldSnapPacket::encode, MiluHoldSnapPacket::decode, MiluHoldSnapPacket::handle);
      INSTANCE.registerMessage(id++, TargetPointerConfigPacket.class, TargetPointerConfigPacket::encode, TargetPointerConfigPacket::decode, TargetPointerConfigPacket::handle);
      INSTANCE.registerMessage(id++, EnterModernCannonScopePacket.class, EnterModernCannonScopePacket::encode, EnterModernCannonScopePacket::decode, EnterModernCannonScopePacket::handle);
      INSTANCE.registerMessage(id++, ModernCannonScopeActionPacket.class, ModernCannonScopeActionPacket::encode, ModernCannonScopeActionPacket::decode, ModernCannonScopeActionPacket::handle);
      INSTANCE.registerMessage(id++, ModernCannonScopeRangePacket.class, ModernCannonScopeRangePacket::encode, ModernCannonScopeRangePacket::decode, ModernCannonScopeRangePacket::handle);
      INSTANCE.registerMessage(id++, StrikeZoneSyncPacket.class, StrikeZoneSyncPacket::encode, StrikeZoneSyncPacket::decode, StrikeZoneSyncPacket::handle);
      INSTANCE.registerMessage(id++, HitMarkerPacket.class, HitMarkerPacket::encode, HitMarkerPacket::decode,
              HitMarkerPacket::handle, java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT));
      // Forge 判别号只留低 8 位：主通道最多 256 个包（id 0–255），第 257 个会覆盖 0 号 SetGuidanceModePacket。
      // PeekCamRequestPacket 已迁到 ExtNetwork；新包一律放扩展通道。
      if (id > 256) {
         throw new IllegalStateException("radaraddon:main has " + id + " packets; Forge discriminators wrap at 256");
      }
      try {
         com.yourname.radaraddon.debug.AgentDebugLog.info(
                 com.yourname.radaraddon.debug.AgentDebugLog.CAT_NET,
                 "RadarAddonNetwork.register",
                 "protocol " + PROTOCOL_VERSION + " packets=" + id,
                 "{\"protocol\":\"" + PROTOCOL_VERSION + "\",\"packets\":" + id + "}");
      } catch (Throwable t) {
         LOGGER.warn("radaraddon:main register log failed", t);
      }
   }

   public static void sendCarrierToast(ServerPlayer player, String msg) {
      if (player != null && msg != null && !msg.isEmpty()) {
         if (player.getPersistentData().getBoolean("carrier_rts_mode")) {
            INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), new CarrierTacticalToastPacket(msg));
         }
      }
   }

   public static <T> void sendToAllPlayers(T packet) {
      INSTANCE.send(PacketDistributor.ALL.noArg(), packet);
   }

   public static <T> void sendToNearbyPlayers(ServerLevel level, BlockPos pos, T packet) {
      if (level == null || pos == null || packet == null) return;
      BlockPos sendPos = pos;
      boolean far = pos != null && (Math.abs(pos.getX()) > 100_000 || Math.abs(pos.getZ()) > 100_000);
      if (!far) {
         try {
            Vec3 world = VsShipCache.getBlockWorldPos(level, pos);
            sendPos = BlockPos.containing(world.x, world.y, world.z);
         } catch (Exception var8) {
         }
      }

      BlockPos finalPos = sendPos;
      net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(finalPos.getX() >> 4, finalPos.getZ() >> 4);
      if (chunk != null) {
         INSTANCE.send(PacketDistributor.TRACKING_CHUNK.with(() -> chunk), packet);
      }
      BlockPos menuKey = pos.immutable();

      for (ServerPlayer player : level.players()) {
         if (player.level() == level && menuViewsBlock(player, menuKey)) {
            INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), packet);
         }
      }
   }

   private static boolean menuViewsBlock(ServerPlayer player, BlockPos pos) {
      AbstractContainerMenu menu = player.containerMenu;
      if (menu == null) {
         return false;
      } else {
         try {
            Method m = menu.getClass().getMethod("getBlockPos");
            Object r = m.invoke(menu);
            return pos.equals(r);
         } catch (ReflectiveOperationException var5) {
            return false;
         }
      }
   }

   public static <T> void sendToPlayersNear(ServerLevel level, Vec3 world, double range, T packet) {
      if (level == null || world == null || packet == null) return;
      double r2 = range * range;
      for (ServerPlayer player : level.players()) {
         if (player.level() != level) continue;
         if (player.distanceToSqr(world.x, world.y, world.z) <= r2) {
            INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), packet);
         }
      }
   }

   public static <T> void sendToClient(ServerPlayer player, T packet) {
      INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), packet);
   }

   public static <T> void sendToServer(T packet) {
      if (FMLEnvironment.dist == Dist.CLIENT) {
         INSTANCE.sendToServer(packet);
      }
   }
}
