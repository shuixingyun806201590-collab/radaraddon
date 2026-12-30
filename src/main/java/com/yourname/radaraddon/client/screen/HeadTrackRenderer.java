package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.AamWarmupClient;
import com.yourname.radaraddon.client.hmd.AirborneHmdHud;
import com.yourname.radaraddon.client.hmd.HudFcrMapPanel;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import com.yourname.radaraddon.client.hmd.HudStoresBar;
import com.yourname.radaraddon.client.screen.AirborneRadarScreen;
import com.yourname.radaraddon.client.screen.HudScaleScreen;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.EwActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.AirborneFcrArmSnap;

/** 头瞄生命周期：F/B 进表锁定 / 距离自检 / REJ / Alt 指针。绘制交给 {@link AirborneHmdHud}。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class HeadTrackRenderer {

    public static BlockPos activeRadarPos = null;
    public static BlockPos activeFcrPos = null;
    public static int flashTicks = 0;
    public static long bitUntilMs = 0;
    public static int rejLevel = 0;
    public static boolean altCursor = false;
    private static int fireCoolTicks = 0;

    public static List<Long> cachedLockedIds = new ArrayList<>();
    public static List<Long> cachedCandidates = new ArrayList<>();
    public static List<AirborneRadarTarget> cachedTargets = new ArrayList<>();
    public static AirborneRadarBlockEntity.AirborneMode cachedMode = AirborneRadarBlockEntity.AirborneMode.TWS;
    public static boolean cachedHeadTrackEnabled = false;
    public static long cachedPrimaryLockedId;
    public static String cachedGuidanceMode = "";
    public static boolean cachedIlluminated;
    public static int cachedThreatDirection = -1;
    public static int cachedMissileThreatDir = -1;
    public static boolean cachedMissileThreatActive;
    public static boolean cachedLinkedEo;
    private static boolean hudRenderLogged;

    public static java.util.List<AirborneFcrArmSnap> cachedFcrArms = new ArrayList<>();
    public static int cachedFcrArmSel;
    public static String cachedFcrCueText = "";
    public static boolean cachedFcrBasket;
    public static boolean cachedFcrPaired;

    public static void activate(BlockPos pos) {
        boolean fresh = activeRadarPos == null || !activeRadarPos.equals(pos);
        activeRadarPos = pos;
        if (fresh) {
            // A HUD opened from this panel continues its already verified picture while the aircraft moves.
            if (!(Minecraft.getInstance().screen instanceof AirborneRadarScreen panel
                    && panel.getMenu() != null && pos != null && pos.equals(panel.getMenu().getBlockPos()))) {
                SensorFeedCache.beginRadarView(pos);
            }
            bitUntilMs = System.currentTimeMillis() + AirborneHmdHud.BIT_MS;
        }
    }

    public static void activateFcr(BlockPos pos) {
        boolean fresh = activeFcrPos == null || !activeFcrPos.equals(pos);
        activeFcrPos = pos;
        if (fresh) bitUntilMs = System.currentTimeMillis() + AirborneHmdHud.BIT_MS;
    }

    public static void deactivate() {
        releaseAltCursor(Minecraft.getInstance(), true);
        activeRadarPos = null;
        com.yourname.radaraddon.client.hmd.EoHeadAimClient.reset();
        clearCache();
        closeHudMap();
        com.yourname.radaraddon.client.hmd.AamWarmupClient.reset();
    }

    public static void deactivateFcr() {
        if (activeRadarPos == null) {
            releaseAltCursor(Minecraft.getInstance(), true);
        }
        activeFcrPos = null;
        cachedFcrArms.clear();
        cachedFcrCueText = "";
        cachedFcrBasket = false;
        cachedFcrPaired = false;
        closeHudMap();
        if (activeRadarPos == null) {
            com.yourname.radaraddon.client.hmd.AamWarmupClient.reset();
        }
    }

    public static void deactivateIfMatches(BlockPos pos) {
        if (activeRadarPos != null && activeRadarPos.equals(pos)) {
            deactivate();
        }
    }

    public static void deactivateFcrIfMatches(BlockPos pos) {
        if (activeFcrPos != null && activeFcrPos.equals(pos)) {
            deactivateFcr();
        }
    }

    public static boolean isActive(BlockPos pos) {
        return activeRadarPos != null && activeRadarPos.equals(pos);
    }

    public static boolean isFcrActive(BlockPos pos) {
        return activeFcrPos != null && activeFcrPos.equals(pos);
    }

    private static void closeHudMap() {
        Minecraft mc = Minecraft.getInstance();
        boolean worldMap = mc != null && mc.screen instanceof com.yourname.radaraddon.client.screen.WorldMapScreen;
        HudFcrMapPanel.releaseMapEngine(activeRadarPos != null || activeFcrPos != null, worldMap);
    }

    public static void cycleRej() {
        rejLevel = (rejLevel + 1) % 3;
    }

    public static String rejLabel() {
        return switch (rejLevel) {
            case 1 -> "REJ1";
            case 2 -> "REJ2";
            default -> "NORM";
        };
    }

    public static void clearCache() {
        cachedLockedIds.clear();
        cachedCandidates.clear();
        cachedTargets.clear();
        cachedHeadTrackEnabled = false;
        cachedPrimaryLockedId = 0;
        cachedIlluminated = false;
        cachedThreatDirection = -1;
        cachedMissileThreatDir = -1;
        cachedMissileThreatActive = false;
        cachedLinkedEo = false;
    }

    public static void updateRadarData(BlockPos pos, List<AirborneRadarTarget> targets,
                                       List<Long> locked, List<Long> candidates,
                                       AirborneRadarBlockEntity.AirborneMode mode, boolean hte) {
        updateRadarData(pos, targets, locked, candidates, mode, hte, 0L, "", false, -1, -1, false, false);
    }

    public static void updateRadarData(BlockPos pos, List<AirborneRadarTarget> targets,
                                       List<Long> locked, List<Long> candidates,
                                       AirborneRadarBlockEntity.AirborneMode mode, boolean hte,
                                       long primaryLockedId, String guidanceMode, boolean illuminated,
                                       int threatDirection, int missileThreatDir, boolean missileThreatActive,
                                       boolean linkedEo) {
        if (!isActive(pos)) return;
        cachedTargets = new ArrayList<>(targets != null ? targets : List.of());
        cachedLockedIds = new ArrayList<>(locked != null ? locked : List.of());
        cachedCandidates = new ArrayList<>(candidates != null ? candidates : List.of());
        cachedMode = mode;
        cachedHeadTrackEnabled = hte;
        cachedPrimaryLockedId = primaryLockedId;
        cachedGuidanceMode = guidanceMode != null ? guidanceMode : "";
        cachedIlluminated = illuminated;
        cachedThreatDirection = threatDirection;
        cachedMissileThreatDir = missileThreatDir;
        cachedMissileThreatActive = missileThreatActive;
        cachedLinkedEo = linkedEo;
    }

    public static void updateFcrCache(com.yourname.radaraddon.network.AirborneFcrDataPacket pkt) {
        if (pkt == null || !isFcrActive(pkt.pos)) return;
        cachedFcrArms = new ArrayList<>(pkt.arms != null ? pkt.arms : List.of());
        cachedFcrArmSel = pkt.selectedArm;
        cachedFcrCueText = pkt.cueText != null ? pkt.cueText : "";
        cachedFcrBasket = pkt.inBasket;
        cachedFcrPaired = pkt.paired;
        cachedHeadTrackEnabled = pkt.headTrackEnabled;
        cachedLinkedEo = pkt.linkedEo;
        cachedPrimaryLockedId = pkt.slaveLock;
    }

    private static final KeyMapping[] FLIGHT_KEYS = {
        KeyBindings.HEADTRACK_LOCK, KeyBindings.HUD_CUE_LOCK, KeyBindings.HUD_RADAR_MODE, KeyBindings.HUD_RADAR_RANGE,
        KeyBindings.HUD_SCAN_LEFT, KeyBindings.HUD_SCAN_RIGHT, KeyBindings.HUD_SCAN_UP, KeyBindings.HUD_SCAN_DOWN,
        KeyBindings.HUD_SCAN_WIDTH, KeyBindings.HUD_SCAN_HEIGHT, KeyBindings.HUD_HEAD_AIM, KeyBindings.HUD_GEAR,
        KeyBindings.HUD_BRAKE, KeyBindings.HUD_PARK_BRAKE, KeyBindings.HUD_CATAPULT, KeyBindings.HUD_TAILHOOK,
        KeyBindings.HUD_CHUTE, KeyBindings.HUD_FIRE, KeyBindings.HUD_EW, KeyBindings.HUD_DECOY, KeyBindings.HUD_ARM,
        KeyBindings.HUD_EO, KeyBindings.HUD_GUN, KeyBindings.HUD_STORE_PREV, KeyBindings.HUD_STORE_NEXT
    };

    // Keep the verified radar links for restart. Release all modal controls and any held brake.
    public static void park() {
        tickAltCursor(Minecraft.getInstance());
        HudRadarScope.endDragScan();
        com.yourname.radaraddon.client.hmd.HudGearClient.releaseBrake();
        com.yourname.radaraddon.client.hmd.EoHeadAimClient.reset();
        AamWarmupClient.reset();
        lockKeyHeld = wasRackSeekerDown = false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (CraftClient.coldSeat()) {
            // Consume only our own bindings. A cold keypress must not fire on the next ignition.
            for (var key : FLIGHT_KEYS) {
                while (key.consumeClick()) {}
                key.setDown(false);
            }
            return;
        }
        tickAltCursor(mc);
        if (mc.screen == null && !LaserPodClientController.isActive() && !MissileChaseCamController.isActive()
                && !PeriscopeClientController.isActive && !CannonScopeClientController.isActive
                && !BatteryTelescopeClientController.isActive) {
            if (com.yourname.radaraddon.testflight.craft.client.FlightPhotoView.routeKey())
                com.yourname.radaraddon.client.eo.EoClientSession.requestEnter();
        }
        if (activeRadarPos == null && activeFcrPos == null) return;
        if (HudScaleScreen.isOpen(mc)) {
            if (activeRadarPos != null) HudRadarScope.tickCues(mc, activeRadarPos);
            if (activeFcrPos != null) HudRadarScope.tickCues(mc, activeFcrPos);
            return;
        }
        if (mc.screen != null) {
            while (KeyBindings.HUD_GUN.consumeClick()) {}
            if (mc.screen instanceof com.yourname.radaraddon.client.screen.AirborneRadarScreen) {
                while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {}
            }
            return;
        }
        if (activeRadarPos != null) HudRadarScope.tickCues(mc, activeRadarPos);
        if (activeFcrPos != null) HudRadarScope.tickCues(mc, activeFcrPos);
        if (LaserPodClientController.isActive()
                || PeriscopeClientController.isActive
                || CannonScopeClientController.isActive
                || BatteryTelescopeClientController.isActive
                || MissileChaseCamController.isActive()) {
            while (KeyBindings.HUD_EO.consumeClick()) {}
            while (KeyBindings.HUD_GUN.consumeClick()) {}
            while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {}
            while (KeyBindings.HUD_STORE_PREV.consumeClick()) {}
            while (KeyBindings.HUD_STORE_NEXT.consumeClick()) {}
            while (KeyBindings.HUD_HEAD_AIM.consumeClick()) {}
            while (KeyBindings.HUD_GEAR.consumeClick()) {}
            while (KeyBindings.HUD_BRAKE.consumeClick()) {}
            while (KeyBindings.HUD_PARK_BRAKE.consumeClick()) {}
            while (KeyBindings.HUD_CATAPULT.consumeClick()) {}
            while (KeyBindings.HUD_TAILHOOK.consumeClick()) {}
            while (KeyBindings.HUD_CHUTE.consumeClick()) {}
            com.yourname.radaraddon.client.hmd.HudGearClient.releaseBrake();
            return;
        }
        if (activeFcrPos != null) {
            tickFcrKeys(mc);
        } else if (activeRadarPos != null) {
            tickRadarKeys(mc);
        }
        if (fireCoolTicks > 0) fireCoolTicks--;
        if (flashTicks > 0) flashTicks--;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (altCursor || (activeRadarPos != null || activeFcrPos != null)) {
            tickAltCursor(mc);
        }
    }

    /** 火箭巢按住 X 连发；空空 X/空格开预热圈，锁定后空格发射，未锁空格关圈；其余导弹/航弹仍是点按 X + 15 tick。 */
    private static boolean wasRackSeekerDown;

    private static void tickHudFire(BlockPos pos) {
        if (pos == null) return;
        // I: look out of the selected weapon's seeker while it is still on the pylon (MITL before release).
        boolean rackKey = com.yourname.radaraddon.client.eo.EoKeys.down(com.yourname.radaraddon.client.eo.EoKeys.RACK_SEEKER);
        if (com.yourname.radaraddon.client.eo.EoKeyLatch.consume(com.yourname.radaraddon.client.eo.EoKeys.RACK_SEEKER)
                || rackKey && !wasRackSeekerDown) com.yourname.radaraddon.client.eo.RackSeekerTile.toggleControl();
        wasRackSeekerDown = rackKey;
        // Uncaged rack seeker: the fire key releases from its lock (server checks the seeker contract).
        if (com.yourname.radaraddon.client.eo.RackSeekerTile.ownsFireKey()) {
            while (KeyBindings.HUD_FIRE.consumeClick()) {
                if (fireCoolTicks <= 0) {
                    com.yourname.radaraddon.client.eo.RackSeekerTile.fire();
                    fireCoolTicks = 15;
                }
            }
            return;
        }
        if (HudRadarScope.selectedStoreIsOrdinance(pos)) {
            if (AamWarmupClient.isWarm()) AamWarmupClient.reset();
            while (KeyBindings.HUD_FIRE.consumeClick()) {
                if (fireCoolTicks <= 0) {
                    HudRadarScope.fireSelected(pos);
                    fireCoolTicks = 15;
                }
            }
            return;
        }
        if (HudRadarScope.selectedStoreIsAam(pos) || AamWarmupClient.isWarm()) {
            while (KeyBindings.HUD_FIRE.consumeClick()) {
                AirbornePylonSnap p = HudRadarScope.selectedAam(pos);
                if (p == null) p = HudRadarScope.firstLoadedAam(pos);
                AamWarmupClient.toggle(pos, p);
            }
            if (AamWarmupClient.pollSpaceEdge(Minecraft.getInstance()) && fireCoolTicks <= 0) {
                int act = AamWarmupClient.spaceAction();
                if (act == 1) {
                    AirbornePylonSnap p = HudRadarScope.selectedAam(pos);
                    if (p == null) p = HudRadarScope.firstLoadedAam(pos);
                    if (p != null && !AamWarmupClient.isWarm()) {
                        AamWarmupClient.toggle(pos, p);
                    }
                } else if (act == 2 && AamWarmupClient.isLocked()) {
                    HudRadarScope.fireSelected(pos);
                    fireCoolTicks = 15;
                } else if (act == 3) {
                    AamWarmupClient.reset();
                }
            }
            return;
        }
        if (HudRadarScope.selectedStoreIsRocket(pos)) {
            while (KeyBindings.HUD_FIRE.consumeClick()) {
            }
            if (KeyBindings.HUD_FIRE.isDown() && fireCoolTicks <= 0) {
                HudRadarScope.fireSelected(pos);
                fireCoolTicks = 3;
            }
            return;
        }
        while (KeyBindings.HUD_FIRE.consumeClick()) {
            if (fireCoolTicks <= 0) {
                HudRadarScope.fireSelected(pos);
                fireCoolTicks = 15;
            }
        }
    }

    private static void tickFcrKeys(Minecraft mc) {
        while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {
            if (com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HEADTRACK_LOCK)) continue;
            flashTicks = 8;
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.designate(mc, activeFcrPos);
        }
        while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {
            if (com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HUD_CUE_LOCK)) continue;
            flashTicks = 8;
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.designate(mc, activeFcrPos);
        }
        while (KeyBindings.HUD_RADAR_MODE.consumeClick()) {
            if (com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HUD_RADAR_MODE)) continue;
            if (com.yourname.radaraddon.client.LaserPointerClient.isLasingHeld()) continue;
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.handoff(activeFcrPos);
        }
        while (KeyBindings.HUD_SCAN_LEFT.consumeClick()) {
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.cycleArm(activeFcrPos, -1);
        }
        while (KeyBindings.HUD_SCAN_RIGHT.consumeClick()) {
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.cycleArm(activeFcrPos, 1);
        }
        tickHudFire(activeFcrPos);
        while (KeyBindings.HUD_EW.consumeClick()) {
            RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.cycle(activeFcrPos));
        }
        while (KeyBindings.HUD_DECOY.consumeClick()) {
            if (fireCoolTicks <= 0) {
                HudRadarScope.dumpDecoys(activeFcrPos);
                fireCoolTicks = 10;
            }
        }
        while (KeyBindings.HUD_ARM.consumeClick()) {
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.markArm(activeFcrPos);
        }
        while (KeyBindings.HUD_EO.consumeClick()) {
            com.yourname.radaraddon.client.eo.EoClientSession.requestEnter();
        }
        while (KeyBindings.HUD_GUN.consumeClick()) {
        }
        while (KeyBindings.HUD_RADAR_RANGE.consumeClick()) {
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.cycleOrdnance(activeFcrPos);
        }
        tickStoreCycle(activeFcrPos);
    }

    /** F held on the previous client tick (lock key press-edge). */
    private static boolean lockKeyHeld;

    private static void tickRadarKeys(Minecraft mc) {
        // Press edge only: key-repeat while F is held sent lock / unlock of the same ship every 280 ms (user 10-21).
        int presses = 0;
        while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {
            if (!com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HEADTRACK_LOCK)) presses++;
        }
        boolean lockDown = KeyBindings.HEADTRACK_LOCK.isDown()
                && !com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HEADTRACK_LOCK);
        while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {
            if (!com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HUD_CUE_LOCK)) presses++;
        }
        lockDown |= KeyBindings.HUD_CUE_LOCK.isDown()
                && !com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HUD_CUE_LOCK);
        // AR-1: with EO head-aim on, F is the EO lock (only reached with no screen / camera open, see onClientTick).
        com.yourname.radaraddon.client.hmd.EoHeadAimClient.tick(mc, activeRadarPos);
        boolean eoAim = com.yourname.radaraddon.client.hmd.EoHeadAimClient.active(SensorFeedCache.getAirborne(activeRadarPos));
        if (presses > 0 && !lockKeyHeld) {
            flashTicks = 8;
            if (eoAim) com.yourname.radaraddon.client.hmd.EoHeadAimClient.press(mc, activeRadarPos);
            else HudRadarScope.cueOrLock(mc, activeRadarPos);
        }
        lockKeyHeld = lockDown;
        while (KeyBindings.HUD_HEAD_AIM.consumeClick()) {
            com.yourname.radaraddon.client.hmd.EoHeadAimClient.toggle(mc, activeRadarPos);
        }
        while (KeyBindings.HUD_GEAR.consumeClick()) {
            com.yourname.radaraddon.client.hmd.HudGearClient.toggle(activeRadarPos);
        }
        while (KeyBindings.HUD_CATAPULT.consumeClick()) {
            com.yourname.radaraddon.client.hmd.HudGearClient.catapult(activeRadarPos);
        }
        while (KeyBindings.HUD_TAILHOOK.consumeClick()) {
            com.yourname.radaraddon.client.hmd.HudGearClient.tailhook(activeRadarPos);
        }
        while (KeyBindings.HUD_CHUTE.consumeClick()) {
            com.yourname.radaraddon.client.hmd.HudGearClient.chute(activeRadarPos);
        }
        while (KeyBindings.HUD_BRAKE.consumeClick()) {}
        com.yourname.radaraddon.client.hmd.HudGearClient.tickBrake(activeRadarPos, KeyBindings.HUD_BRAKE.isDown());
        while (KeyBindings.HUD_PARK_BRAKE.consumeClick()) {
            com.yourname.radaraddon.client.hmd.HudGearClient.togglePark(activeRadarPos);
        }
        while (KeyBindings.HUD_SCAN_UP.consumeClick()) {
            HudRadarScope.slewScanEl(activeRadarPos, 5f);
        }
        while (KeyBindings.HUD_SCAN_DOWN.consumeClick()) {
            HudRadarScope.slewScanEl(activeRadarPos, -5f);
        }
        while (KeyBindings.HUD_SCAN_WIDTH.consumeClick()) {
            HudRadarScope.cycleVolume(activeRadarPos, true);
        }
        while (KeyBindings.HUD_SCAN_HEIGHT.consumeClick()) {
            HudRadarScope.cycleVolume(activeRadarPos, false);
        }
        while (KeyBindings.HUD_RADAR_MODE.consumeClick()) {
            if (com.yourname.radaraddon.client.eo.RackSeekerTile.ownsBinding(KeyBindings.HUD_RADAR_MODE)) continue;
            if (com.yourname.radaraddon.client.LaserPointerClient.isLasingHeld()) continue;
            HudRadarScope.cycleMode(activeRadarPos);
        }
        while (KeyBindings.HUD_RADAR_RANGE.consumeClick()) {
            HudRadarScope.cycleRange(activeRadarPos);
        }
        while (KeyBindings.HUD_SCAN_LEFT.consumeClick()) {
            HudRadarScope.slewScan(activeRadarPos, -10f);
        }
        while (KeyBindings.HUD_SCAN_RIGHT.consumeClick()) {
            HudRadarScope.slewScan(activeRadarPos, 10f);
        }
        tickHudFire(activeRadarPos);
        while (KeyBindings.HUD_EW.consumeClick()) {
            RadarAddonNetwork.INSTANCE.sendToServer(EwActionPacket.cycle(activeRadarPos));
        }
        while (KeyBindings.HUD_DECOY.consumeClick()) {
            if (fireCoolTicks <= 0) {
                HudRadarScope.dumpDecoys(activeRadarPos);
                fireCoolTicks = 10;
            }
        }
        while (KeyBindings.HUD_ARM.consumeClick()) {
            // 选中反辐射挂架：K = 导引头锁定/换下一个辐射源；否则仍是标记照射源
            if (!com.yourname.radaraddon.client.hmd.ArmSeekerClient.lockKey(activeRadarPos)) {
                HudRadarScope.markArm(activeRadarPos);
            }
        }
        while (KeyBindings.HUD_EO.consumeClick()) {
            com.yourname.radaraddon.client.eo.EoClientSession.requestEnter();
        }
        while (KeyBindings.HUD_GUN.consumeClick()) {
        }
        tickStoreCycle(activeRadarPos);
    }

    /** 切 STORES 挂架组；滚轮悬停挂架条仍可用。 */
    private static void tickStoreCycle(BlockPos seat) {
        if (seat == null) return;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(seat);
        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        while (KeyBindings.HUD_STORE_PREV.consumeClick()) {
            HudStoresBar.cycle(-1, pylons);
        }
        while (KeyBindings.HUD_STORE_NEXT.consumeClick()) {
            HudStoresBar.cycle(1, pylons);
        }
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos seat = activeFcrPos != null ? activeFcrPos : activeRadarPos;
        if (CraftClient.coldSeat() || seat == null || mc.screen != null || mc.player == null) return;
        // Craft wheel ownership must not depend on Forge subscriber registration order.
        if (com.yourname.radaraddon.testflight.craft.client.CraftClient.ownsView() && !altInteractionWanted()) return;
        tickAltCursor(mc); // Alt and wheel can arrive in the same event poll, before the client tick.
        if (event.getScrollDelta() == 0) return;
        int[] m = mouseGui(mc);
        if (altCursor && HudFcrMapPanel.zoom(m[0], m[1], event.getScrollDelta())) {
            if (event.isCancelable()) event.setCanceled(true);
            return;
        }
        if (altCursor && HudRadarScope.contains(m[0], m[1])) {
            HudRadarScope.cycleRange(seat, event.getScrollDelta() > 0 ? -1 : 1);
            if (event.isCancelable()) event.setCanceled(true);
            return;
        }
        if (altCursor && HudStoresBar.contains(m[0], m[1])) {
            SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(seat);
            HudStoresBar.cycle(event.getScrollDelta() > 0 ? -1 : 1,
                    feed != null ? feed.pylons : java.util.List.of());
            if (event.isCancelable()) event.setCanceled(true);
            return;
        }
        if (activeFcrPos != null) {
            com.yourname.radaraddon.client.hmd.AirborneFcrHud.cycleArm(activeFcrPos, event.getScrollDelta() > 0 ? -1 : 1);
            if (event.isCancelable()) event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (CraftClient.coldSeat() || activeRadarPos == null && activeFcrPos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen == null) tickAltCursor(mc);
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (HudRadarScope.isDraggingScan()) {
                HudRadarScope.endDragScan();
                event.setCanceled(true);
            }
            if (HudRadarScope.isResizing()) {
                HudRadarScope.endResize();
                event.setCanceled(true);
            }
            if (HudFcrMapPanel.isResizing()) {
                HudFcrMapPanel.endResize();
                event.setCanceled(true);
            }
            if (HudFcrMapPanel.isPanning()) {
                BlockPos fcr = AirborneHmdHud.mapFcrPos();
                HudFcrMapPanel.endPan(mc, fcr, mouseGui(mc)[0], mouseGui(mc)[1]);
                event.setCanceled(true);
            }
            return;
        }
        if (!altCursor || mc.screen != null) return;
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        int[] m = mouseGui(mc);
        if (AirborneHmdHud.hitHudToggle(m[0], m[1])) {
            cycleRej();
            event.setCanceled(true);
            return;
        }
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && HudFcrMapPanel.beginResize(m[0], m[1])) {
            event.setCanceled(true);
            return;
        }
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && HudRadarScope.beginResize(m[0], m[1])) {
            event.setCanceled(true);
            return;
        }
        boolean hit = false;
        BlockPos mapFcr = AirborneHmdHud.mapFcrPos();
        if (mapFcr != null) {
            hit = HudFcrMapPanel.click(mc, mapFcr, m[0], m[1], event.getButton());
        }
        if (activeFcrPos != null) {
            hit = hit || HudRadarScope.click(mc, activeFcrPos, m[0], m[1], event.getButton())
                    || HudStoresBar.click(m[0], m[1]);
        }
        if (!hit && activeRadarPos != null) {
            hit = HudRadarScope.click(mc, activeRadarPos, m[0], m[1], event.getButton())
                    || HudStoresBar.click(m[0], m[1]);
        }
        if (hit || event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                || event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hideVanillaCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (CraftClient.coldSeat() || activeRadarPos == null && activeFcrPos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.screen != null && !HudScaleScreen.isOpen(mc)) return;
        if (mc.player.isDeadOrDying() || mc.isPaused()) return;
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiOverlayEvent.Post event) {
        try {
            renderHud(event);
        } catch (Throwable t) {
            if (!hudRenderLogged) {
                hudRenderLogged = true;
                RadarAddonMod.LOGGER.warn("[radaraddon] airborne HUD render aborted (will not crash client)", t);
            }
        }
    }

    private static void renderHud(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type() || CraftClient.coldSeat()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (activeRadarPos == null && activeFcrPos == null) return;
        if (mc.screen != null && !HudScaleScreen.isOpen(mc)) return;
        if (mc.player.isDeadOrDying() || mc.isPaused()) return;
        if (LaserPodClientController.isActive()) return;
        int[] m = mouseGui(mc);
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        if (HudRadarScope.isDraggingScan()) {
            long win = mc.getWindow().getWindow();
            if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
                HudRadarScope.endDragScan();
            } else {
                HudRadarScope.dragScan(mc, m[0], m[1]);
            }
        }
        if (HudRadarScope.isResizing()) {
            long win = mc.getWindow().getWindow();
            if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
                HudRadarScope.endResize();
            } else {
                HudRadarScope.dragResize(m[0], m[1], sw, sh);
            }
        }
        if (HudFcrMapPanel.isResizing()) {
            long win = mc.getWindow().getWindow();
            if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
                HudFcrMapPanel.endResize();
            } else {
                HudFcrMapPanel.dragResize(m[0], m[1], sw, sh);
            }
        }
        if (HudFcrMapPanel.isPanning()) {
            long win = mc.getWindow().getWindow();
            int held = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            int rgt = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            if (held != GLFW.GLFW_PRESS && rgt != GLFW.GLFW_PRESS) {
                HudFcrMapPanel.endPan(mc, AirborneHmdHud.mapFcrPos(), m[0], m[1]);
            } else {
                HudFcrMapPanel.dragPan(m[0], m[1]);
            }
        }
        if (activeRadarPos != null) {
            if (!NetworkGuards.isPlayerNear(mc.player, mc.level, activeRadarPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
                deactivate();
            } else {
                AirborneHmdHud.render(event.getGuiGraphics(), mc, activeRadarPos, flashTicks, rejLevel, bitUntilMs,
                        altCursor || HudScaleScreen.isOpen(mc), m[0], m[1]);
            }
        }
        if (activeFcrPos != null) {
            if (!NetworkGuards.isPlayerNear(mc.player, mc.level, activeFcrPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
                deactivateFcr();
            } else {
                com.yourname.radaraddon.client.hmd.AirborneFcrHud.render(
                        event.getGuiGraphics(), mc, activeFcrPos, flashTicks,
                        altCursor || HudScaleScreen.isOpen(mc), m[0], m[1]);
            }
        }
        if (altCursor) {
            drawAltPointer(event.getGuiGraphics(), m[0], m[1]);
        }
    }

    private static void drawAltPointer(net.minecraft.client.gui.GuiGraphics g, int mx, int my) {
        int c = 0xFFE8D040;
        g.fill(mx - 6, my, mx + 7, my + 1, c);
        g.fill(mx, my - 6, mx + 1, my + 7, c);
        g.fill(mx - 1, my - 1, mx + 2, my + 2, 0xFFFFFFFF);
    }

    private static double altMx = -1;
    private static double altMy = -1;
    private static float altHoldYaw;
    private static float altHoldPitch;

    public static boolean altInteractionWanted() {
        Minecraft mc=Minecraft.getInstance();
        return !CraftClient.coldSeat() && (activeRadarPos != null || activeFcrPos != null) && mc.screen == null && mc.player != null
                && mc.isWindowActive() && !mc.player.isDeadOrDying() && !otherOverlayActive() && altHeld(mc);
    }

    /** The craft camera owns the player's look; move the HUD's virtual cursor directly. */
    public static boolean captureCraftHudMouse(double yaw,double pitch) {
        if(!altInteractionWanted())return false;
        Minecraft mc=Minecraft.getInstance();
        tickAltCursor(mc);
        if(!Double.isFinite(yaw)||!Double.isFinite(pitch))return true;
        double s=mc.options.sensitivity().get()*.6+.2,k=s*s*48;
        altMx=Mth.clamp(altMx+yaw*k,0,mc.getWindow().getGuiScaledWidth()-1);
        altMy=Mth.clamp(altMy+pitch*k,0,mc.getWindow().getGuiScaledHeight()-1);
        return true;
    }

    private static void tickAltCursor(Minecraft mc) {
        boolean want = altInteractionWanted();
        if (want && !altCursor) {
            // 不调用 releaseMouse：VS 船上松鼠标会把镜头甩到船坞真实坐标（二十万格），
            // 并和 vscontrolcraft:camera 抢视角。
            altCursor = true;
            int sw = mc.getWindow().getGuiScaledWidth();
            int sh = mc.getWindow().getGuiScaledHeight();
            altMx = sw / 2.0;
            altMy = sh / 2.0;
            altHoldYaw = mc.player.getYRot();
            altHoldPitch = mc.player.getXRot();
        } else if (want) {
            driveAltCursor(mc);
        } else if (!want && altCursor) {
            HudRadarScope.endResize();
            HudFcrMapPanel.endResize();
            if (HudFcrMapPanel.isPanning()) {
                HudFcrMapPanel.endPan(mc, AirborneHmdHud.mapFcrPos(), (int) altMx, (int) altMy);
            }
            releaseAltCursor(mc, false);
        }
    }

    private static void driveAltCursor(Minecraft mc) {
        if (mc.player == null) return;
        if (com.yourname.radaraddon.testflight.craft.client.CraftClient.ownsView()) return;
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        float dyaw = yaw - altHoldYaw;
        float dpitch = pitch - altHoldPitch;
        mc.player.setYRot(altHoldYaw);
        mc.player.setXRot(altHoldPitch);
        mc.player.yRotO = altHoldYaw;
        mc.player.xRotO = altHoldPitch;
        mc.player.yHeadRot = altHoldYaw;
        mc.player.yHeadRotO = altHoldYaw;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        double s = mc.options.sensitivity().get() * 0.6 + 0.2;
        float k = (float) (s * s * 48.0);
        altMx = Mth.clamp(altMx + dyaw * k, 0, sw - 1);
        altMy = Mth.clamp(altMy + dpitch * k, 0, sh - 1);
    }

    private static void releaseAltCursor(Minecraft mc, boolean force) {
        if (!altCursor && !force) return;
        altCursor = false;
        altMx = -1;
        altMy = -1;
        // 从未松过 GLFW 鼠标，不要 grabMouse，否则会和 ControlCraft 相机再抢一次
    }

    private static boolean altHeld(Minecraft mc) {
        long win = mc.getWindow().getWindow();
        return GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    private static boolean otherOverlayActive() {
        return LaserPodClientController.isActive()
                || PeriscopeClientController.isActive
                || CannonScopeClientController.isActive
                || BatteryTelescopeClientController.isActive
                || MissileChaseCamController.isActive()
                || CarrierTacticalController.active
                || BlueprintReviewHud.isActive();
    }

    static int[] mouseGui(Minecraft mc) {
        if (altCursor && altMx >= 0) {
            return new int[]{(int) altMx, (int) altMy};
        }
        double scale = mc.getWindow().getGuiScale();
        int mx = (int) (mc.mouseHandler.xpos() / scale);
        int my = (int) (mc.mouseHandler.ypos() / scale);
        return new int[]{mx, my};
    }
}

