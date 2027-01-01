package com.yourname.radaraddon.client;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.block.entity.SubmersibleControllerBlockEntity;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.radio.RadioClientState;
import com.yourname.radaraddon.client.screen.AIArtilleryScreen;
import com.yourname.radaraddon.client.screen.AIESMScreen;
import com.yourname.radaraddon.client.screen.AIMissileScreen;
import com.yourname.radaraddon.client.screen.AirborneRadarScreen;
import com.yourname.radaraddon.client.screen.AirshipHelmScreen;
import com.yourname.radaraddon.client.screen.CoordinateDesignatorScreen;
import com.yourname.radaraddon.client.screen.ESMScreen;
import com.yourname.radaraddon.client.screen.MissileWarningScreen;
import com.yourname.radaraddon.client.screen.SearchRadarScreen;
import com.yourname.radaraddon.client.screen.SonarScreen;
import com.yourname.radaraddon.client.screen.TrackingRadarScreen;
import com.yourname.radaraddon.menu.AIArtilleryMenu;
import com.yourname.radaraddon.menu.AIESMMenu;
import com.yourname.radaraddon.menu.AIMissileMenu;
import com.yourname.radaraddon.menu.ESMMenu;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.network.AIArtilleryDataPacket;
import com.yourname.radaraddon.network.AIMissileDataPacket;
import com.yourname.radaraddon.network.AiMissileSyncPacket;
import com.yourname.radaraddon.network.AamLaunchDirPacket;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.network.AirshipHelmPreviewPacket;
import com.yourname.radaraddon.network.CarrierPlaneSyncPacket;
import com.yourname.radaraddon.network.CarrierTacticalStatusPacket;
import com.yourname.radaraddon.network.CarrierTacticalToastPacket;
import com.yourname.radaraddon.network.DataLinkStatusPacket;
import com.yourname.radaraddon.network.DesignatorDataPacket;
import com.yourname.radaraddon.network.DesignatorRtsSyncPacket;
import com.yourname.radaraddon.network.ESMDataPacket;
import com.yourname.radaraddon.network.EnterCarrierTacticalPacket;
import com.yourname.radaraddon.network.EnterDesignatorRtsPacket;
import com.yourname.radaraddon.network.WorldMapSaPacket;
import com.yourname.radaraddon.network.EnterLaserPodPacket;
import com.yourname.radaraddon.network.EnterCannonScopePacket;
import com.yourname.radaraddon.network.EnterModernCannonScopePacket;
import com.yourname.radaraddon.network.ModernCannonScopeRangePacket;
import com.yourname.radaraddon.network.CannonScopeSyncPacket;
import com.yourname.radaraddon.network.CannonScopeLoadoutPacket;
import com.yourname.radaraddon.network.EnterBatteryTelescopePacket;
import com.yourname.radaraddon.network.ExitBatteryTelescopePacket;
import com.yourname.radaraddon.network.BatteryTelescopeLoadoutPacket;
import com.yourname.radaraddon.network.BatteryTelescopeBankSyncPacket;
import com.yourname.radaraddon.network.BombHangDirPacket;
import com.yourname.radaraddon.network.EnterPeriscopePacket;
import com.yourname.radaraddon.network.EnterRtsModePacket;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
import com.yourname.radaraddon.network.ExitCannonScopePacket;
import com.yourname.radaraddon.network.ExitPeriscopePacket;
import com.yourname.radaraddon.network.GuidanceModeSyncPacket;
import com.yourname.radaraddon.network.LaserPodFeedbackPacket;
import com.yourname.radaraddon.network.LaserPodMunitionSpawnPacket;
import com.yourname.radaraddon.network.LaserPodRackSyncPacket;
import com.yourname.radaraddon.network.LaserPodSyncPacket;
import com.yourname.radaraddon.network.MissileChaseStatePacket;
import com.yourname.radaraddon.network.MissileWarningDataPacket;
import com.yourname.radaraddon.network.PeriscopeSyncPacket;
import com.yourname.radaraddon.network.RadioLogSyncPacket;
import com.yourname.radaraddon.network.RadioPresencePacket;
import com.yourname.radaraddon.network.RadioTuneAckPacket;
import com.yourname.radaraddon.network.ScanDataPacket;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.network.SonarDataPacket;
import com.yourname.radaraddon.network.SquadronSelectPacket;
import com.yourname.radaraddon.network.SquadronSyncPacket;
import com.yourname.radaraddon.network.SubmarineSyncPacket;
import com.yourname.radaraddon.network.TinnitusPacket;
import com.yourname.radaraddon.network.NukeSpectaclePacket;
import com.yourname.radaraddon.network.TrackingDataPacket;
import com.yourname.radaraddon.network.HandoffAckPacket;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.network.SquadronSyncData;

public final class ClientPacketHooks {
   private static boolean pictureSeen;
   private ClientPacketHooks() {
   }

   public static void radioPresence(RadioPresencePacket pkt) {
      RadioClientState.onPresence(pkt);
   }

   public static void radioLogSync(RadioLogSyncPacket pkt) {
      RadioClientState.onLogSync(pkt);
   }

   public static void radioTuneAck(RadioTuneAckPacket pkt) {
      RadioClientState.onTuneAck(pkt.freq, pkt.open);
   }

   public static void airborneRadarData(AirborneRadarDataPacket pkt) {
      if (pkt == null || pkt.pos == null) return;
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         mc.execute(() -> airborneRadarData(pkt));
         return;
      }
      if (!pictureSeen) {
         pictureSeen = true;
         com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[AirborneRadar] picture arrived {}", pkt.pos.toShortString());
      }
      AirborneRadarScreen screen = null;
      if (mc.screen instanceof AirborneRadarScreen open && open.getMenu() != null
            && SensorFeedCache.matchesRadarPicture(open.getMenu().getBlockPos(), pkt.pos)) {
         screen = open;
      }
      if (placeholder(pkt)) {
         SensorFeedCache.AirborneFeed had = SensorFeedCache.getAirborne(pkt.pos);
         if (had != null && had.fromRadar && had.radarPos != null && had.radarPos.lengthSqr() > 1.0) {
            if (screen != null) screen.holdPicture(pkt.pos);
            com.yourname.radaraddon.AirborneRadarTrace.line("got",
                    "client drop placeholder pos=" + pkt.pos.toShortString());
            return;
         }
      }
      SensorFeedCache.putAirborne(pkt);
      var picture=SensorFeedCache.getAirborne(pkt.pos);
      var observed=picture!=null ? picture.targets : pkt.targets;
      com.yourname.radaraddon.AirborneRadarTrace.line("got",
              "client store pos=" + pkt.pos.toShortString()
                      + " powered=" + pkt.powered
                      + " targets=" + (pkt.targets == null ? 0 : pkt.targets.size()));
      if (HeadTrackRenderer.activeRadarPos != null) {
         SensorFeedCache.aliasAirborne(HeadTrackRenderer.activeRadarPos, pkt.pos);
      }
      if (screen != null) {
         screen.holdPicture(pkt.pos);
         screen.lastReceivedRadarWorldPos = pkt.radarPos;
         screen.targets = new ArrayList<>(observed);
         screen.lockedShipIds = new ArrayList<>(pkt.lockedShipIds);
         screen.primaryLockedId = pkt.primaryLockedId;
         screen.antennaAngle = pkt.antennaAngle;
         screen.targetPos = pkt.targetPos;
         screen.targetVel = pkt.targetVel;
         screen.targetDistance = pkt.targetDistance;
         screen.burnThrough = pkt.burnThrough;
         screen.threatDirection = pkt.threatDirection;
         screen.isLocked = pkt.isLocked;
         screen.missileThreatDir = pkt.missileThreatDir;
         screen.missileThreatActive = pkt.missileThreatActive;
         screen.missiles = new ArrayList<>(pkt.missiles);
         screen.powered = pkt.powered;
         screen.mode = pkt.mode;
         screen.scrScanAngle = pkt.scrScanAngle;
         screen.channelShortName = pkt.channelShortName;
         screen.candidates = new ArrayList<>(pkt.candidates);
         screen.guidanceMode = GuidanceMode.fromString(pkt.guidanceMode);
         screen.headTrackEnabled = pkt.headTrackEnabled;
         screen.hasLinkedLaserPod = pkt.linkedLaserPod != null;
         if (!pkt.headTrackEnabled) {
            HeadTrackRenderer.deactivateIfMatches(pkt.pos);
         }
      }

      HeadTrackRenderer.updateRadarData(pkt.pos, observed, pkt.lockedShipIds, pkt.candidates, pkt.mode, pkt.headTrackEnabled,
              pkt.primaryLockedId, pkt.guidanceMode, pkt.isLocked, pkt.threatDirection, pkt.missileThreatDir,
              pkt.missileThreatActive, pkt.linkedLaserPod != null);
      AirborneRadarAudio.onPacket(pkt);
   }

   /** 解码兜底的空扫描。已经有真画面时不要用它盖掉。 */
   private static boolean placeholder(AirborneRadarDataPacket pkt) {
      if (pkt.radarPos != null && pkt.radarPos.lengthSqr() > 1.0) return false;
      return pkt.targets == null || pkt.targets.isEmpty();
   }

   public static void airborneFcrData(com.yourname.radaraddon.network.AirborneFcrDataPacket pkt) {
      SensorFeedCache.putAirborneFromFcr(pkt);
      if (Minecraft.getInstance().screen instanceof com.yourname.radaraddon.client.screen.AirborneFcrScreen screen
              && screen.getMenu().getBlockPos().equals(pkt.pos)) {
         screen.accept(pkt);
         var picture=SensorFeedCache.getAirborne(pkt.pos);
         if (picture!=null && picture.targets.size()>screen.targets.size())
            screen.targets=new ArrayList<>(picture.targets);
      }
      if (!pkt.headTrackEnabled) {
         HeadTrackRenderer.deactivateFcrIfMatches(pkt.pos);
      }
      HeadTrackRenderer.updateFcrCache(pkt);
   }

   public static void crewBusSync(com.yourname.radaraddon.network.CrewBusSyncPacket pkt) {
      CrewBusClient.accept(pkt);
   }

   public static void airborneMissionSync(com.yourname.radaraddon.network.AirborneMissionSyncPacket pkt) {
      AirborneMissionClient.accept(pkt);
   }

   public static void airborneSketchSync(com.yourname.radaraddon.network.AirborneSketchSyncPacket pkt) {
      AirborneSketchClient.accept(pkt);
   }

   public static void airborneEsmPlots(com.yourname.radaraddon.network.AirborneEsmPlotPacket pkt) {
      SensorFeedCache.putAirborneEsm(pkt);
   }

   public static void submarineSync(SubmarineSyncPacket p) {
      ClientLevel l = Minecraft.getInstance().level;
      if (l != null) {
         if (l.getBlockEntity(p.pos) instanceof SubmersibleControllerBlockEntity c) {
            c.handleSync(p);
         }
      }
   }

   public static void trackingData(TrackingDataPacket pkt) {
      SensorFeedCache.putTracking(pkt);
      Minecraft mcTrack = Minecraft.getInstance();
      if (mcTrack.level != null && pkt.pos != null) {
         net.minecraft.world.level.block.entity.BlockEntity be =
                 com.yourname.radaraddon.world.ExistingBlockEntities.get(mcTrack.level, pkt.pos);
         if (be instanceof com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity fcr) {
            fcr.clientMirrorLock(pkt.lockedShipId, pkt.powered, pkt.warmingUp, pkt.coolingDown);
         }
      }
      if (Minecraft.getInstance().screen instanceof TrackingRadarScreen screen && screen.getMenu().getBlockPos().equals(pkt.pos)) {
         screen.lockedShipId = pkt.lockedShipId;
         screen.antennaAngle = pkt.antennaAngle;
         screen.targetPos = pkt.targetPos;
         screen.targetVel = pkt.targetVel;
         screen.targetDistance = pkt.distance;
         screen.burnThrough = pkt.burnThrough;
         screen.warmingUp = pkt.warmingUp;
         screen.warmUpTicks = pkt.warmUpTicks;
         screen.coolingDown = pkt.coolingDown;
         screen.coolDownTicks = pkt.coolDownTicks;
         screen.powered = pkt.powered;
         screen.lastReceivedBand = pkt.radarBand;
         screen.lastReceivedTrackMode = pkt.trackMode;
         screen.lastReceivedBandCooldown = pkt.bandSwitchCooldown;
         screen.guidanceMode = GuidanceMode.fromString(pkt.guidanceMode);
         screen.targetDx = pkt.targetDx;
         screen.targetDy = pkt.targetDy;
         screen.targetDz = pkt.targetDz;
         screen.echoSide = pkt.echoSide;
         screen.echoTop = pkt.echoTop;
         screen.echoComplete = pkt.echoComplete;
         screen.echoProgress = pkt.echoProgress;
         screen.echoGridW = 64;
         screen.echoGridH = 48;
         screen.inboundCpa = pkt.inboundCpa;
         screen.inboundCpaSec = pkt.inboundCpaSec;
         screen.trackQuality = pkt.trackQuality;
         screen.jamHint = pkt.jamHint;
         screen.settleRemain = pkt.settleRemain;
         screen.missCount = pkt.missCount;
         screen.ownIffCode = pkt.ownIffCode;
         screen.lockedIffFriend = pkt.lockedIffFriend;
         screen.ownHeadingDeg = pkt.ownHeadingDeg;
         screen.lockRelX = pkt.lockRelX;
         screen.lockRelY = pkt.lockRelY;
         screen.lockRelZ = pkt.lockRelZ;
         var picture=SensorFeedCache.getTracking(pkt.pos);
         screen.queueContacts=new ArrayList<>(picture!=null ? picture.queueContacts : java.util.List.of());
         screen.inboundContacts = pkt.inboundContacts != null ? new java.util.ArrayList<>(pkt.inboundContacts) : new java.util.ArrayList<>();
         screen.lastReceivedFreqGHz = pkt.freqGHz;
         screen.lastReceivedFeedHpbw = pkt.feedHpbw;
         screen.lastReceivedApW = pkt.apW;
         screen.lastReceivedApH = pkt.apH;
      }
   }

   public static void armSeekerHud(com.yourname.radaraddon.network.ArmSeekerHudPacket pkt) {
      com.yourname.radaraddon.client.hmd.ArmSeekerClient.accept(pkt);
   }

   public static void irSeekerHud(com.yourname.radaraddon.network.IrSeekerHudPacket pkt) {
      com.yourname.radaraddon.client.hmd.AamWarmupClient.acceptSeeker(pkt.rack, pkt.requestSeq, pkt.sessionEpoch,
              pkt.ax, pkt.ay, pkt.az, pkt.locked, pkt.signal / 255.0, pkt.code);
   }

   public static void handoffAck(HandoffAckPacket pkt) {
      if (pkt.irCode >= 0) {
         com.yourname.radaraddon.client.hmd.AamWarmupClient.acceptServer(
                 pkt.shipId, pkt.irCode, pkt.rack, pkt.requestSeq, pkt.sessionEpoch, pkt.message);
         return;
      }
      if (Minecraft.getInstance().screen instanceof SearchRadarScreen screen
              && screen.getRadarMenu().getBlockPos().equals(pkt.searchPos)) {
         screen.onHandoffAck(pkt.ok, pkt.message);
      }
      if (Minecraft.getInstance().screen instanceof CoordinateDesignatorScreen des
              && des.getDesignatorMenu().getBlockPos().equals(pkt.searchPos)) {
         des.onHandoffAck(pkt.ok, pkt.message);
      }
   }

   public static void rackVisualShift(com.yourname.radaraddon.network.RackVisualShiftSyncPacket pkt) {
      if (pkt == null || pkt.pos == null) return;
      RackVisualShiftClient.apply(pkt.pos, pkt.packed);
   }

   public static void searchHandoffSync(com.yourname.radaraddon.network.SearchHandoffSyncPacket pkt) {
      if (Minecraft.getInstance().screen instanceof SearchRadarScreen screen
              && screen.getRadarMenu().getBlockPos().equals(pkt.searchPos)) {
         screen.applyHandoffDests(pkt.dests);
      }
      if (Minecraft.getInstance().screen instanceof CoordinateDesignatorScreen des
              && des.getDesignatorMenu().getBlockPos().equals(pkt.searchPos)) {
         des.applyHandoffDests(pkt.dests);
      }
   }

   public static void fcrWeaponList(com.yourname.radaraddon.network.FcrWeaponListPacket pkt) {
      if (Minecraft.getInstance().screen instanceof TrackingRadarScreen screen
              && screen.getMenu().getBlockPos().equals(pkt.fcrPos)) {
         screen.onWeaponList(pkt.entries);
      }
   }

   public static void missileFuelerSync(com.yourname.radaraddon.network.MissileFuelerSyncPacket pkt) {
      if (Minecraft.getInstance().screen instanceof com.yourname.radaraddon.client.screen.MissileFuelerScreen screen) {
         screen.onSync(pkt);
      }
   }

   public static void fcrStrikeStatus(com.yourname.radaraddon.network.FcrStrikeStatusPacket pkt) {
      SensorFeedCache.putStrike(pkt);
      Minecraft mc = Minecraft.getInstance();
      if (mc.screen instanceof TrackingRadarScreen screen
              && screen.getMenu().getBlockPos().equals(pkt.fcrPos)) {
         screen.onStrikeStatus(pkt);
      }
      restorePlayerCamIfStray(mc);
   }

   /** 火控出膛后炮管抓帧/跟飞镜头若没卸干净，会把 WASD 吃掉。 */
   private static void restorePlayerCamIfStray(Minecraft mc) {
      if (mc == null || mc.player == null) return;
      if (!(mc.getCameraEntity() instanceof com.yourname.radaraddon.entity.PeriscopeCameraEntity)) return;
      if (com.yourname.radaraddon.client.display.FcrBarrelFeedCapture.isCapturing()) return;
      if (MissileChaseCamController.isActive() || MissileChaseCamController.isNoSignal()) return;
      if (LaserPodClientController.isActive) return;
      if (CannonScopeClientController.isActive) return;
      if (PeriscopeClientController.isActive) return;
      if (BatteryTelescopeClientController.isActive) return;
      mc.setCameraEntity(mc.player);
   }

   public static void navalFcSync(com.yourname.radaraddon.network.NavalFcSyncPacket pkt) {
      if (pkt != null && pkt.board != null) {
         net.minecraft.core.BlockPos keep = com.yourname.radaraddon.client.screen.NavalFireComputerScreen.board != null
                 ? com.yourname.radaraddon.client.screen.NavalFireComputerScreen.board.selectedBank : null;
         if (keep != null && !net.minecraft.core.BlockPos.ZERO.equals(keep)) {
            for (var v : pkt.board.banks) {
               if (v != null && keep.equals(v.pos)) {
                  pkt.board.selectedBank = keep;
                  break;
               }
            }
         }
         com.yourname.radaraddon.client.screen.NavalFireComputerScreen.board = pkt.board;
      }
   }

   public static void navalFcPlotFx(com.yourname.radaraddon.network.NavalFcPlotFxPacket pkt) {
      if (pkt != null) {
         com.yourname.radaraddon.client.screen.NavalFcPlotFxClient.accept(pkt);
      }
   }

   public static void cbrSync(com.yourname.radaraddon.network.CbrSyncPacket pkt) {
      if (pkt != null) {
         net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
         if (mc.screen instanceof com.yourname.radaraddon.client.screen.CounterBatteryRadarScreen
                 && ((com.yourname.radaraddon.client.screen.CounterBatteryRadarScreen) mc.screen).getMenu().getBlockPos().equals(pkt.pos)) {
            com.yourname.radaraddon.client.screen.CounterBatteryRadarScreen.last = pkt;
         } else {
            com.yourname.radaraddon.client.screen.CounterBatteryRadarScreen.last = pkt;
         }
      }
   }

   public static void scanData(ScanDataPacket pkt) {
      try {
         SensorFeedCache.putSearch(pkt);
         Minecraft mcScan = Minecraft.getInstance();
         if (mcScan.level != null && pkt.pos != null) {
            net.minecraft.world.level.block.entity.BlockEntity be =
                    com.yourname.radaraddon.world.ExistingBlockEntities.get(mcScan.level, pkt.pos);
            if (be instanceof com.yourname.radaraddon.block.entity.SearchRadarBlockEntity search) {
               search.clientMirror(pkt.radarMode, pkt.manualScanAngle, pkt.powered, pkt.warmingUp, pkt.coolingDown);
            }
         }
         if (Minecraft.getInstance().screen instanceof SearchRadarScreen screen && screen.getRadarMenu().getBlockPos().equals(pkt.pos)) {
            screen.lastReceivedResults = pkt.results;
            screen.lastReceivedRadius = pkt.radius;
            screen.lastReceivedPos = pkt.pos;
            screen.lastReceivedRadarWorldPos = pkt.radarWorldPos;
            screen.lastReceivedJammed = pkt.jammed;
            screen.powered = pkt.powered;
            screen.warmingUp = pkt.warmingUp;
            screen.warmUpTicks = pkt.warmUpTicks;
            screen.coolingDown = pkt.coolingDown;
            screen.coolDownTicks = pkt.coolDownTicks;
            screen.lastReceivedChannelShort = pkt.channelShortName;
            screen.lastReceivedBand = pkt.radarBand;
            screen.lastReceivedMode = pkt.radarMode;
            screen.lastReceivedScanAngle = pkt.manualScanAngle;
            screen.lastReceivedBandCooldown = pkt.bandSwitchCooldown;
            screen.ownIffCode = pkt.ownIffCode;
            screen.lastReceivedFeedOk = pkt.feedOk;
            screen.lastReceivedAperture = pkt.aperture;
            screen.lastReceivedBeamHalf = pkt.beamHalfDeg;
            screen.lastReceivedFreqGHz = pkt.freqGHz;
            screen.lastReceivedFeedHpbw = pkt.feedHpbw;
            screen.lastReceivedApW = pkt.apW;
            screen.lastReceivedApH = pkt.apH;
         }
      } catch (Exception var3) {
         System.err.println("[Client] ScanDataPacket handle error: " + var3.getMessage());
         var3.printStackTrace();
      }
   }

   public static void sonarData(SonarDataPacket p) {
      SensorFeedCache.putSonar(p);
      Minecraft mc = Minecraft.getInstance();
      if (mc.screen instanceof SonarScreen screen && ((SonarMenu)screen.getMenu()).getBlockPos().equals(p.pos)) {
         screen.applyPacket(p);
      }
   }

   public static void exitPeriscopeClient(ExitPeriscopePacket pkt) {
      PeriscopeClientController.forceExitFromServer();
   }

   public static void carrierPlaneSync(CarrierPlaneSyncPacket pkt) {
      if (pkt.clear) {
         CarrierClientGhosts.clearSession(pkt.sessionId);
      } else {
         CarrierClientGhosts.apply(pkt.sessionId, pkt.planes);
      }
   }

   public static void carrierTacticalToast(CarrierTacticalToastPacket pkt) {
      CarrierTacticalHud.pushToast(pkt.message);
   }

   public static void esmData(ESMDataPacket pkt) {
      RwrClientAudio.onEsm(pkt);
      if (Minecraft.getInstance().screen instanceof ESMScreen screen) {
         if (((ESMMenu)screen.getMenu()).getBlockPos().equals(pkt.pos)) {
            screen.updateState(
               pkt.threatDirection,
               pkt.isLocked,
               pkt.threatLevel,
               pkt.chaffCooldown,
               pkt.jammingCooldown,
               pkt.jammingRemaining,
               pkt.powered,
               pkt.deceptionActive,
               pkt.deceptionCooldown,
               pkt.deceptionRemaining,
               pkt.missileDir,
               pkt.missileActive,
               pkt.chaffCount,
               pkt.chaffDispensing,
               pkt.rwrKind,
               pkt.ew,
               pkt.rwrPacked
            );
         }
      } else if (Minecraft.getInstance().screen instanceof AIESMScreen screenx && ((AIESMMenu)screenx.getMenu()).getBlockPos().equals(pkt.pos)) {
         screenx.updateState(
            pkt.threatDirection,
            pkt.isLocked,
            pkt.threatLevel,
            pkt.chaffCooldown,
            pkt.jammingCooldown,
            pkt.jammingRemaining,
            pkt.powered,
            pkt.deceptionActive,
            pkt.deceptionCooldown,
            pkt.deceptionRemaining,
            pkt.missileDir,
            pkt.missileActive
         );
      }
   }

   public static void designatorData(DesignatorDataPacket pkt) {
      try {
         if (Minecraft.getInstance().screen instanceof CoordinateDesignatorScreen screen && screen.getDesignatorMenu().getBlockPos().equals(pkt.pos)) {
            screen.targets = pkt.targets;
            screen.designatedShipId = pkt.designatedShipId;
            screen.designatedPos = pkt.designatedPos;
            screen.lastReceivedRadarWorldPos = pkt.radarWorldPos;
            screen.isManualTarget = pkt.isManualTarget;
         }
      } catch (Exception var3) {
         System.err.println("[Client] DesignatorDataPacket handle error: " + var3.getMessage());
         var3.printStackTrace();
      }
   }

   public static void enterCarrierTactical(EnterCarrierTacticalPacket pkt) {
      CarrierTacticalController.enter(pkt);
   }

   public static void carrierTacticalStatus(CarrierTacticalStatusPacket pkt) {
      CarrierTacticalHud.applyStatus(pkt);
   }

   public static void enterPeriscope(EnterPeriscopePacket pkt) {
      PeriscopeClientController.enterPeriscopeMode(
         new Vec3(pkt.viewX, pkt.viewY, pkt.viewZ), new Vec3((double)pkt.viewDirX, (double)pkt.viewDirY, (double)pkt.viewDirZ), pkt.zoom, pkt.periscopePos
      );
   }

   public static void enterCannonScope(EnterCannonScopePacket pkt) {
      CannonScopeClientController.enter(pkt.scopePos, pkt.mountPos, pkt.defaultMag, pkt.maxMag, pkt.reticle, pkt.rangeZero, pkt.taovSteer);
   }

   public static void enterModernCannonScope(EnterModernCannonScopePacket pkt) {
      CannonScopeClientController.enterModern(pkt.mountPos, pkt.defaultMag, pkt.maxMag, pkt.rangeZero,
            pkt.taovSteer, pkt.camFwd, pkt.camSide);
   }

   public static void modernCannonScopeRange(ModernCannonScopeRangePacket pkt) {
      CannonScopeClientController.applyModernRange(pkt.mountPos, pkt.hit, pkt.range);
   }

   public static void exitCannonScopeClient(ExitCannonScopePacket pkt) {
      CannonScopeClientController.forceExitFromServer();
   }

   public static void cannonScopeSync(CannonScopeSyncPacket pkt) {
      com.yourname.radaraddon.cannon.CannonScopeAttachments.clientApply(pkt.dimKey, pkt.posKey, pkt.stack, pkt.side);
   }

   public static void cannonScopeLoadout(CannonScopeLoadoutPacket pkt) {
      CannonScopeClientController.applyLoadout(
            pkt.mountPos, pkt.charge, pkt.gravity, pkt.drag, pkt.quadratic, pkt.label);
   }

   public static void enterBatteryTelescope(EnterBatteryTelescopePacket pkt) {
      BatteryTelescopeClientController.enter(
            pkt.telescopePos, pkt.controllerPos, pkt.facingYaw, pkt.pitch, pkt.rangeZero,
            pkt.charge, pkt.gravity, pkt.drag, pkt.quadratic, pkt.label, pkt.votes,
            pkt.bankGunCounts, pkt.selectedBank);
   }

   public static void exitBatteryTelescope(ExitBatteryTelescopePacket pkt) {
      BatteryTelescopeClientController.forceExitFromServer();
   }

   public static void batteryTelescopeLoadout(BatteryTelescopeLoadoutPacket pkt) {
      if (!BatteryTelescopeClientController.isActive) return;
      if (BatteryTelescopeClientController.activePos != null
            && !BatteryTelescopeClientController.activePos.equals(pkt.telescopePos)) return;
      BatteryTelescopeClientController.applyLoadout(
            pkt.charge, pkt.gravity, pkt.drag, pkt.quadratic, pkt.label, pkt.votes);
   }

   public static void batteryTelescopeBankSync(BatteryTelescopeBankSyncPacket pkt) {
      if (!BatteryTelescopeClientController.isActive) return;
      if (BatteryTelescopeClientController.activePos != null
            && !BatteryTelescopeClientController.activePos.equals(pkt.telescopePos)) return;
      BatteryTelescopeClientController.applyBankSync(
            pkt.controllerPos, pkt.selectedBank, pkt.bankGunCounts,
            pkt.charge, pkt.gravity, pkt.drag, pkt.quadratic, pkt.label, pkt.votes);
   }

   public static void aamConeDebug(com.yourname.radaraddon.guidance.aam.AamConeDebugPacket pkt) {
      AamConeDebugRenderer.onPacket(pkt);
   }

   public static void radarSightFrame(com.yourname.radaraddon.network.RadarSightFramePacket pkt) {
      RadarSightRenderer.onPacket(pkt);
   }

   public static void shipLodOccupancy(com.yourname.radaraddon.network.ShipLodOccupancyPacket pkt) {
      com.yourname.radaraddon.dhground.client.VesselRenderer.legacy(pkt);
   }

   public static void enterLaserPod(EnterLaserPodPacket pkt) {
      if (pkt.wingmanEntityId == 0 && com.yourname.radaraddon.client.eo.FlightPhotoOptics.acceptPod(pkt.pos)) return;
      LaserPodClientController.enter(pkt.pos, pkt.faceX, pkt.faceZ, pkt.zoom, pkt.yaw, pkt.pitch,
              pkt.lockedShipId, pkt.lasing, pkt.wingmanEntityId, pkt.localPod);
   }

   public static void exitLaserPod(ExitLaserPodPacket pkt) {
      // A closed rack-seeker session must not leave the cockpit tile "controlling" with dead keys.
      if (com.yourname.radaraddon.client.eo.RackSeekerTile.onServerExit(pkt.pos)) return;
      if(pkt.pos!=null && pkt.pos.equals(LaserPodClientController.activePodPos))LaserPodClientController.forceExitFromServer();
   }

   public static void laserPodSync(LaserPodSyncPacket pkt) {
      LaserPodClientController.onSync(pkt.yaw, pkt.pitch, pkt.zoom, pkt.lockedShipId, pkt.lasing, pkt.aimX, pkt.aimY, pkt.aimZ, pkt.range);
   }

   public static void laserPodRackSync(LaserPodRackSyncPacket pkt) {
      LaserPodClientController.onRackSync(pkt.selected, pkt.slots);
   }

   public static void laserPodFeedback(LaserPodFeedbackPacket pkt) {
      LaserPodClientController.onFeedback(pkt.message);
   }

   public static void laserPodMunitionSpawn(LaserPodMunitionSpawnPacket pkt) {
      LaserPodClientController.onMunitionSpawn(pkt.entityId, pkt.entityUuid);
   }



   public static void missileChaseState(MissileChaseStatePacket pkt) {
      if(!com.yourname.radaraddon.crew.client.CrewFlightClient.isolated())MissileChaseCamController.onServerState(pkt);
   }

   public static void periscopeSync(PeriscopeSyncPacket pkt) {
      PeriscopeClientController.onSyncPacket(
         new Vec3(pkt.viewX, pkt.viewY, pkt.viewZ), new Vec3((double)pkt.viewDirX, (double)pkt.viewDirY, (double)pkt.viewDirZ), pkt.zoom
      );
   }

   public static void designatorRtsSync(DesignatorRtsSyncPacket pkt) {
      DesignatorRtsHudRenderer.updateData(pkt.designatorPos, pkt.scanResults, pkt.designatedShipId, pkt.designatedPos, pkt.radarWorldPos, pkt.isManualTarget);
      DesignatorRtsController.onLockSynced(pkt.designatedShipId, pkt.designatedPos, pkt.isManualTarget);
   }

   public static void enterDesignatorRts(EnterDesignatorRtsPacket pkt) {
      Minecraft mc = Minecraft.getInstance();
      Screen parent = mc.screen instanceof CoordinateDesignatorScreen ? mc.screen : null;
      WorldMapApi.openDesignator(parent, pkt.designatorPos);
   }

   public static void worldMapSa(WorldMapSaPacket pkt) {
      WorldMapSaClient.accept(pkt);
   }

   public static void aiArtilleryData(AIArtilleryDataPacket pkt) {
      if (Minecraft.getInstance().screen instanceof AIArtilleryScreen screen && ((AIArtilleryMenu)screen.getMenu()).getBlockPos().equals(pkt.pos)) {
         screen.updateConfig(
            pkt.detectRange,
            pkt.cooldownTicks,
            pkt.barrageDuration,
            pkt.shellInterval,
            pkt.lockTimeTicks,
            pkt.dropHeight,
            pkt.spread,
            pkt.shellEntityId,
            pkt.shellNbt,
            pkt.targetMode
         );
      }
   }

   public static void squadronSync(SquadronSyncPacket pkt) {
      for (SquadronSyncData sd : pkt.squadrons) {
         RtsHudRenderer.updateSquadronData(
            sd.id,
            sd.callsign,
            sd.state,
            sd.centerX,
            sd.centerY,
            sd.centerZ,
            sd.holdX,
            sd.holdZ,
            sd.orbitAngle,
            sd.planePositions,
            sd.planeYaws,
            sd.planeVisible,
            sd.waypoints
         );
      }

      if (!pkt.scanTargets.isEmpty()) {
         RtsHudRenderer.updateScannedTargets(pkt.scanTargets);
      }
   }

   public static void squadronSelect(SquadronSelectPacket pkt) {
      RtsHudRenderer.selectSquadron(pkt.getSquadronId());
   }

   public static void enterRtsMode(EnterRtsModePacket pkt) {
      RtsCameraController.enterRtsMode(pkt.x, pkt.y, pkt.z, pkt.yaw);
   }

   public static void guidanceModeSync(GuidanceModeSyncPacket pkt) {
      Screen screen = Minecraft.getInstance().screen;
      if (pkt.isTracking && screen instanceof TrackingRadarScreen trs) {
         if (trs.getMenu().getBlockPos().equals(pkt.pos)) {
            trs.guidanceMode = GuidanceMode.fromString(pkt.mode);
         }
      } else if (!pkt.isTracking && screen instanceof AirborneRadarScreen ars && ars.getMenu().getBlockPos().equals(pkt.pos)) {
         ars.guidanceMode = GuidanceMode.fromString(pkt.mode);
      }
   }

   public static void aiMissileData(AIMissileDataPacket pkt) {
      if (Minecraft.getInstance().screen instanceof AIMissileScreen screen && ((AIMissileMenu)screen.getMenu()).getBlockPos().equals(pkt.pos)) {
         screen.setMode(pkt.mode);
         screen.setDumbMode(pkt.dumbMode);
         screen.setStatus(pkt.status, pkt.cooldownTicks);
      }
   }

   public static void aiMissileSync(AiMissileSyncPacket pkt) {
      if (Minecraft.getInstance().screen instanceof AIMissileScreen screen && ((AIMissileMenu)screen.getMenu()).getBlockPos().equals(pkt.pos)) {
         screen.applySync(pkt.kindId, pkt.hePower, pkt.lockTicks, pkt.minRange, pkt.maxRange,
                 pkt.cooldownTicks, pkt.salvo, pkt.vls, pkt.seaSkimming,
                 pkt.status, pkt.cooldownLeft, pkt.lockLeft, pkt.targetShipId);
      }
   }

   public static void dataLinkStatus(DataLinkStatusPacket pkt) {
      if (Minecraft.getInstance().screen instanceof TrackingRadarScreen screen && screen.getMenu().getBlockPos().equals(pkt.pos)) {
         screen.updateDataLink(
            pkt.currentChannel,
            pkt.active,
            pkt.targetQueue,
            pkt.radarSourceIds,
            pkt.warmingUp,
            pkt.warmUpTicks,
            pkt.coolingDown,
            pkt.coolDownTicks,
            pkt.manualShortName,
            pkt.powered,
            pkt.autoLink,
            pkt.directory
         );
      }
   }

   public static void antennaDirectory(com.yourname.radaraddon.network.AntennaDirectoryPacket pkt) {
      Screen sc = Minecraft.getInstance().screen;
      if (sc instanceof SearchRadarScreen search && search.getMenu().getBlockPos().equals(pkt.console)) {
         search.updateAntennaDirectory(pkt);
      } else if (sc instanceof TrackingRadarScreen fcr && fcr.getMenu().getBlockPos().equals(pkt.console)) {
         fcr.updateAntennaDirectory(pkt);
      } else if (sc instanceof AirborneRadarScreen air && air.getMenu().getBlockPos().equals(pkt.console)) {
         air.updateAntennaDirectory(pkt);
      } else if (sc instanceof MissileWarningScreen ecs && ecs.getMenu().getBlockPos().equals(pkt.console)) {
         ecs.updateAntennaDirectory(pkt);
      } else {
         com.yourname.radaraddon.client.console.ConsoleClientHooks.antennaDirectory(pkt);
      }
   }

   public static void missileWarningData(MissileWarningDataPacket pkt) {
      if (Minecraft.getInstance().screen instanceof MissileWarningScreen screen && screen.getMenu().getBlockPos().equals(pkt.pos)) {
         screen.receive(pkt);
      }
   }

   public static void screenShake(ScreenShakePacket msg) {
      ClientRecoilHandler.triggerScreenShake(msg.intensity, msg.duration);
   }

   // The volley already carries its origin. Apply the local camera's falloff without a second network send.
   public static void screenShake(ScreenShakePacket msg, int waveDelay) {
      ClientRecoilHandler.cannonPulse(Minecraft.getInstance().level, waveDelay, msg.duration, msg.intensity);
   }

   public static void tinnitus(TinnitusPacket msg) {
      ClientRecoilHandler.triggerTinnitus(msg.duration);
   }

   public static void aamLaunchDir(AamLaunchDirPacket msg) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) return;
      Entity e = mc.level.getEntity(msg.entityId);
      if (e == null) return;
      if (msg.dx != 0 || msg.dy != 0 || msg.dz != 0) AamDropSafe.setLaunchDir(e, new Vec3(msg.dx, msg.dy, msg.dz));
      if (msg.position != null) MunitionSmoothing.pair(e, msg);
   }

   public static void bombHangDir(BombHangDirPacket msg) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) return;
      Entity e = mc.level.getEntity(msg.entityId);
      if (e == null) return;
      BombDropSafe.setHangDir(e, new Vec3(msg.dx, msg.dy, msg.dz));
      BombDropSafe.trackClient(e);
   }

   public static void airshipHelmPreview(AirshipHelmPreviewPacket p) {
      if (Minecraft.getInstance().screen instanceof AirshipHelmScreen helm) {
         helm.acceptPreviewMesh(p.mesh);
      }
   }

   public static void nukeSpectacle(NukeSpectaclePacket msg) {
      long measured=com.yourname.radaraddon.debug.CombatPerfProbe.start();
      try {
      NukeSpectacleRenderer.spawn(msg);
      ConventionalShockwave.small(msg);
      NukePressure.afterSpectacle(msg);
      } finally {
         com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.CLIENT_FX_NS,measured);
         com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.CLIENT_FX_CALLS);
      }
   }

   public static void wariumBlastFx(com.yourname.radaraddon.network.WariumBlastFxPacket msg) {
      long measured=com.yourname.radaraddon.debug.CombatPerfProbe.start();
      try {
      WariumBlastClient.play(msg);
      } finally {
         com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.CLIENT_FX_NS,measured);
         com.yourname.radaraddon.debug.CombatPerfProbe.count(com.yourname.radaraddon.debug.CombatPerfProbe.CLIENT_FX_CALLS);
      }
   }

   public static void laserGuideWire(com.yourname.radaraddon.network.LaserGuideWirePacket pkt) {
      LaserGuideWireRenderer.accept(pkt);
   }

   public static void tacOsSync(com.yourname.radaraddon.network.TacOsSyncPacket pkt) {
      com.yourname.radaraddon.client.display.ThreatDesktop.applySync(pkt);
   }

   public static void tacOsStrat(com.yourname.radaraddon.network.TacOsStratPacket pkt) {
      com.yourname.radaraddon.client.display.ThreatDesktop.applyStrat(pkt);
   }

   public static void newsImage(com.yourname.radaraddon.network.NewsImagePacket pkt) {
      NewsDailyTextures.apply(pkt);
   }

   public static void seekerLamps(com.yourname.radaraddon.network.SeekerLampPacket pkt) {
      SeekerLampClient.apply(pkt == null ? null : pkt.lamps);
   }

   public static void ghostMines(com.yourname.radaraddon.network.GhostMineSyncPacket pkt) {
      com.yourname.radaraddon.minefield.GhostMineRenderer.apply(pkt);
   }

   public static void aiLockWarn(com.yourname.radaraddon.network.AiLockWarnPacket pkt) {
      AiLockWarnClient.apply(pkt);
   }

   public static void aiEsmSync(com.yourname.radaraddon.network.AiEsmSyncPacket pkt) {
      if (Minecraft.getInstance().screen instanceof AIESMScreen screen
              && ((com.yourname.radaraddon.menu.AIESMMenu) screen.getMenu()).getBlockPos().equals(pkt.pos)) {
         screen.applyIntercept(pkt.interceptCdTicks, pkt.interceptSalvo, pkt.interceptCdLeft, pkt.interceptBurstLeft);
      }
   }

   /** LOG-1: the body lived in DroneStationSyncPacket (a common class) with Minecraft in its constant pool; client code stays here. */
   public static void droneStationSync(com.yourname.radaraddon.network.DroneStationSyncPacket pkt) {
      com.yourname.radaraddon.client.WingmanHudClient.accept(pkt);
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (mc.player != null && mc.player.containerMenu instanceof com.yourname.radaraddon.wingman.DroneStationMenu m
            && pkt.pos.equals(m.getBlockPos())) {
         m.bound = pkt.bound;
         m.mode = com.yourname.radaraddon.wingman.WingmanMode.byOrdinal(pkt.modeOrd);
         m.status = pkt.status;
         m.selected = pkt.selected;
         m.boundCount = pkt.wingmen.size();
         m.fireAsk = pkt.fireAsk;
         m.behaviorOrd = pkt.behaviorOrd;
         m.strips = pkt.strips;
         m.hasGps = pkt.hasGps;
         m.gpsX = pkt.gpsX;
         m.gpsY = pkt.gpsY;
         m.gpsZ = pkt.gpsZ;
         m.iffCode = pkt.iffCode;
         m.profileOrd = pkt.profileOrd;
         m.cruiseAlt = pkt.cruiseAlt;
         m.selectedMask = pkt.selectedMask;
      }
   }

   public static void wingmanTacticalEnter(com.yourname.radaraddon.network.WingmanTacticalEnterPacket pkt) {
      com.yourname.radaraddon.network.WingmanTacticalEnterPacket.applyClient(pkt);
   }

   public static void miluHoldSnap(com.yourname.radaraddon.network.MiluHoldSnapPacket pkt) {
      MiluHoldClient.apply(pkt);
   }

   public static void strikeZone(com.yourname.radaraddon.network.StrikeZoneSyncPacket pkt) {
      com.yourname.radaraddon.client.worldmap.WorldMapStrikeOverlay.accept(pkt);
   }

   public static void peekCam(com.yourname.radaraddon.network.PeekCamRequestPacket pkt) {
      PeekCamClient.begin(pkt.token);
   }
}
