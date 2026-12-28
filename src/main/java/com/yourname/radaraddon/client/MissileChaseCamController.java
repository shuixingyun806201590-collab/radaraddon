package com.yourname.radaraddon.client;

import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.network.MissileChaseCamPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.CameraType;
import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.client.eo.EoMouseInput;
import com.yourname.radaraddon.client.eo.EoSlewLimiter;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.EoSeekerView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 导弹跟飞镜头：普通跟飞（武器视角，用户 10-22 按战雷/战舰世界改：平滑追尾、鼠标环视、本机照常操作、
 * 命中停留后返回）+ 吊舱 MITL 弹头前视遥控。
 */
@OnlyIn(Dist.CLIENT)
public final class MissileChaseCamController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int LOCAL_CAM_ID = -771201;
    private static final double SEARCH_RANGE = 2048.0;
    /** VS2 Get Entities Mixin 会拒掉约 4096 的 AABB（inflate 2048）。 */
    private static final double ENTITY_QUERY_INFLATE = 384.0;
    private static final int NO_SIGNAL_TICKS = 55;
    /** MITL 遥控最长 2 分钟（电池读数） */
    private static final int MITL_MAX_TICKS = 120 * 20;

    public static boolean active = false;
    private static UUID targetId = null;
    private static int targetEntityId = -1;
    private static PeriscopeCameraEntity cameraEntity = null;
    private static float returnYaw, returnPitch;
    private static double camX, camY, camZ;
    private static float camYaw, camPitch;
    private static String statusLabel = "";
    private static int heartbeatTicks = 0;
    private static boolean mitlSteer = false;
    private static boolean resumeLaserPod = false;
    private static int mitlRemainTicks = 0;
    private static int mitlElapsedTicks = 0;
    private static float freezeYaw, freezePitch;
    private static boolean hasFreezeLook = false;
    private static boolean wasEscDown = false;
    /** 弹药已炸：雪花屏倒计时（>0 时仍占镜头） */
    private static int noSignalTicks = 0;
    /** 无信号必须先松过左键，才认下一次点击回舱。 */
    private static boolean wasNoSignalLmb = false;
    /** 服务端回推的弹药位姿（远距无客户端实体时用） */
    private static boolean hasServerPose = false;
    private static double serverX, serverY, serverZ;
    private static float serverYaw, serverPitch;
    private static int serverMissTicks = 0;
    private static final int SERVER_MISS_LIMIT = 160;
    private static final float MITL_MOUSE_GAIN = 0.55f;
    private static final EoSlewLimiter EO_SLEW = new EoSlewLimiter();
    private static final java.util.LinkedHashMap<UUID, EoSeekerView> EO_VIEWS = new java.util.LinkedHashMap<>();
    private static float eoZoom = 1f, eoSmoothZoom = 1f;
    private static long eoFrameNanos;
    private static double eoFrameSeconds = 1.0 / 60.0;
    private static CameraType previousCameraType;
    private static boolean wasUntrackDown, wasReturnDown;
    /** Alt 拖瞄框时镜头追随准星（每渲染帧），靠边更快。 */
    private static final float ALT_CAM_FOLLOW_MIN = 0.20f;
    private static final float ALT_CAM_FOLLOW_MAX = 0.55f;
    /** 巡航/AGM 弹头：相对弹体前向半球（180° FOV），避免回头看见弹体 */
    private static final float SEEKER_HALF_FOV_DEG = 89f;
    private static boolean seekerHemisphere;
    private static Vec3 lastSeekerBody = new Vec3(0, 0, 1);
    /** 上一包服务端弹体姿态，用来在 Alt 冻结镜头时每帧插值朝向框。 */
    private static float hdgYawO, hdgPitchO;
    private static long hdgPoseNs;
    /** 巡航/AGM：屏幕瞄框（GUI 像素），Alt 拖动；F 锁 VS */
    private static double boxPx = -1, boxPy = -1;
    private static long trackedShipId = 0L;
    private static Vec3 trackedSurfaceLocal;
    private static boolean wasFDown = false;
    private static boolean boxAltHeld = false;
    @javax.annotation.Nullable
    private static Vec3 lastWorldAim = null;
    private static double lastFovDeg = 70.0;
    private static double lastSpeedKmh = 0;
    private static double lastAltM = 0;
    /** 本机见过跟飞实体；再丢失则立刻无信号（AGM 碰炸丢实体但不发 dead 包时）。 */
    private static boolean sawLiveMissile = false;
    /** 服务端位姿所在区块已在客户端加载、实体却消失的连续 tick。 */
    private static int loadedGoneTicks = 0;
    /** 本次跟飞是否 MITL（雪花屏期间 mitlSteer 会暂时关掉）。 */
    private static boolean sessionMitl = false;
    /** 切弹后等操作手动手再发舵，避免新弹被中心框拽偏。 */
    private static boolean aimArmed = true;
    private static boolean wasVDown = false;
    private static boolean wasBracketL = false;
    private static boolean wasBracketR = false;
    private static final boolean[] wasDigitDown = new boolean[9];

    /* ---- weapon camera (plain follow): the player stays the camera entity so its controls keep working ---- */
    private static final int LINGER_TICKS = 30;
    private static final WeaponChaseRig RIG = new WeaponChaseRig();
    /** WCAM-2: client copy vs server pose with hysteresis (no per-frame flipping around the 8-block drift rule). */
    private static final WeaponChaseSource SOURCE = new WeaponChaseSource();
    private static long followNs;
    private static Vec3 followVel = Vec3.ZERO;
    private static long followLogNs;
    /** Smoothed point the weapon camera chases; measured gap between server poses (ns). */
    private static long poseGapNs = 100_000_000L;
    /** WCAM-2: measured period of one server pose (EMA of normal intervals only); poseGapNs = periods spanned x this. */
    private static long poseBaseNs = 100_000_000L;
    private static int posePeriods = 1;
    private static int followLogs;
    @javax.annotation.Nullable private static Vec3 lingerPos;
    private static int lingerTicks, goneTicks;
    private static boolean hasPrevServer;
    private static double serverPX, serverPY, serverPZ;

    private MissileChaseCamController() {}

    public static void registerClientEvents(FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(MissileChaseCamController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(MitlFpvEffects.class);
    }

    public static boolean isActive() {
        return active || noSignalTicks > 0;
    }
    public static boolean isThermalSeeker() {
        return active && !isFollowView() && noSignalTicks<=0 && targetId!=null
                && com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId)==1;
    }

    /** Plain weapon camera (not MITL, not the no-signal screen), including the linger on the blast. */
    public static boolean isFollowView() {
        return active && !sessionMitl && !mitlSteer && noSignalTicks <= 0;
    }

    /** Mouse look-around in the weapon camera (degrees, already scaled like Entity.turn). */
    public static void orbitMouse(double dYaw, double dPitch) {
        if (!isFollowView()) return;
        RIG.look(dYaw, dPitch, System.nanoTime());
    }

    /** One of this player's weapons is in flight (nearby and owned, or still on the in-flight roster). */
    public static boolean hasOwnInFlight() {
        if (mc.player == null || mc.level == null) return false;
        for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(ENTITY_QUERY_INFLATE), MissileChaseCamController::isChaseable)) {
            if (WeaponCamKeys.launchedByMe(e)) return true;
        }
        MitlFlightRoster.prune();
        return MitlFlightRoster.size() > 0;
    }

    /** B: follow the newest weapon this player has in flight; else the roster / nearest one. */
    public static void enterLatestOwn() {
        if (mc.player == null || mc.level == null) return;
        Entity best = null;
        for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(ENTITY_QUERY_INFLATE), MissileChaseCamController::isChaseable)) {
            if (!WeaponCamKeys.launchedByMe(e)) continue;
            if (best == null || e.tickCount < best.tickCount) best = e;
        }
        if (best != null) enter(best, false);
        else enterNearest();
    }

    public static boolean isMitlSteer() {
        return active && mitlSteer && noSignalTicks <= 0;
    }

    /** 弹药已炸：雪花屏仍占镜头。对方 MITL HUD 会调这个。 */
    public static boolean isNoSignal() {
        return noSignalTicks > 0;
    }

    public static void applyVsTrack(long shipId) {
        trackedShipId = shipId;
        trackedSurfaceLocal = LaserPodTrackClient.localSurface(shipId);
    }

    public static Vec3 trackReticleDirection() {
        ensureBoxCentered();
        return seekerHemisphere ? screenToLookDir(boxPx, boxPy) : Vec3.directionFromRotation(camPitch, camYaw);
    }

    public static double getLastFovDeg() {
        return lastFovDeg;
    }

    public static UUID watchingUuid() {
        return targetId;
    }

    public static void toggle() {
        if (active || noSignalTicks > 0) exit();
        else enterNearest();
    }

    public static void enterNearest() {
        if (mc.player == null || mc.level == null) return;
        MitlFlightRoster.harvestLocal();
        MitlFlightRoster.prune();
        MitlFlightSlot slot = MitlFlightRoster.selectedSlot();
        if (slot != null) {
            enterSlot(slot, false);
            return;
        }
        Entity best = pickMissile();
        if (best == null) {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§e附近没有可跟飞的导弹"), true);
            return;
        }
        enter(best, false);
    }

    public static void enterMitl(Entity missile) {
        enter(missile, true);
    }

    public static void enter(Entity missile) {
        enter(missile, false);
    }

    public static void enterSlot(MitlFlightSlot slot, boolean mitl) {
        com.yourname.radaraddon.crew.client.CrewFlightClient.nativeEntry();
        if (slot == null) return;
        Entity live = MitlFlightRoster.findLive(slot);
        if (live != null) {
            enter(live, mitl);
            return;
        }
        enterFar(slot, mitl);
    }

    private static void enter(Entity missile, boolean mitl) {
        com.yourname.radaraddon.crew.client.CrewFlightClient.nativeEntry();
        if (mc.player == null || mc.level == null || missile == null) return;
        MitlFlightRoster.noteSpawn(missile.getId(), missile.getUUID(), munitionLabel(missile), true);
        if ((active || noSignalTicks > 0) && targetId != null && targetId.equals(missile.getUUID())
                && noSignalTicks <= 0 && sessionMitl==mitl && !com.yourname.radaraddon.crew.client.CrewFlightClient.controls()) {
            return;
        }
        if (active || noSignalTicks > 0) {
            bindTarget(missile.getId(), missile.getUUID(), missile, mitl, true);
            return;
        }
        beginSession(mitl);
        bindTarget(missile.getId(), missile.getUUID(), missile, mitl, false);
    }

    private static void enterFar(MitlFlightSlot slot, boolean mitl) {
        if (mc.player == null || slot == null || slot.uuid == null) return;
        if (slot.entityId < 0) {
            MitlFlightRoster.noteGone(slot.uuid);
            return;
        }
        MitlFlightRoster.noteSpawn(slot.entityId, slot.uuid, slot.label, true);
        if (active || noSignalTicks > 0) {
            bindTarget(slot.entityId, slot.uuid, null, mitl, true);
            return;
        }
        beginSession(mitl);
        bindTarget(slot.entityId, slot.uuid, null, mitl, false);
    }

    private static void beginSession(boolean mitl) {
        com.yourname.radaraddon.crew.client.CrewOpticalClient.flightEntered();
        previousCameraType = LaserPodClientController.isActive()
                ? LaserPodClientController.getReturnCameraType() : mc.options.getCameraType();
        EoMouseInput.BUFFER.clear(); EO_SLEW.clear(); eoFrameNanos = 0L;
        if (DesignatorRtsHudRenderer.rtsModeActive) DesignatorRtsController.exitRtsMode();
        if (PeriscopeClientController.isActive) PeriscopeClientController.exitPeriscopeMode();
        if (CarrierTacticalController.active) CarrierTacticalController.exit();
        if (RtsHudRenderer.rtsModeActive) RtsCameraController.exitRtsMode();

        if (mitl && LaserPodClientController.isActive()) {
            LaserPodClientController.yieldCursorToSeeker();
        }

        sessionMitl = mitl;
        resumeLaserPod = LaserPodClientController.isActive();
        mitlRemainTicks = mitl ? MITL_MAX_TICKS : 0;
        mitlElapsedTicks = 0;
        if (mc.player != null) {
            returnYaw = mc.player.getYRot();
            returnPitch = mc.player.getXRot();
            freezeYaw = returnYaw;
            freezePitch = returnPitch;
            if (mitl) mc.player.setDeltaMovement(Vec3.ZERO);
        }
        RIG.resetView();
        RIG.clearTrack();
        SOURCE.reset();
        lingerPos = null;
        poseGapNs = poseBaseNs = 100_000_000L;
        posePeriods = 1;
        followNs = 0L;
        followLogs = 0;
        lingerTicks = goneTicks = 0;
        hasFreezeLook = true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        heartbeatTicks = 0;
        wasEscDown = true;
        wasVDown = true;
        wasBracketL = true;
        wasBracketR = true;
        for (int i = 0; i < wasDigitDown.length; i++) wasDigitDown[i] = true;
        if (mitl) {
            MitlFpvEffects.onSessionChanged(true);
            if (mc.mouseHandler != null) mc.mouseHandler.grabMouse();
        } else if (mc.mouseHandler != null) {
            mc.mouseHandler.grabMouse();   // weapon camera: the mouse looks around
        }
    }

    private static void bindTarget(int entityId, UUID uuid, @javax.annotation.Nullable Entity live,
                                   boolean mitl, boolean switching) {
        rememberView();
        EoMouseInput.BUFFER.clear(); EO_SLEW.clear(); eoFrameNanos = 0L;
        wasReturnDown = EoKeys.down(KeyBindings.HUD_EO);
        noSignalTicks = 0;
        hasServerPose = false;
        hasPrevServer = false;
        WeaponCamProxy.hide();
        SOURCE.reset();
        if (switching) RIG.clearTrack();   // WCAM-3: the rig no longer snaps on a 20-block gap; a new round starts fresh
        lingerTicks = goneTicks = 0;
        lingerPos = null;
        serverMissTicks = 0;
        hdgPoseNs = 0L;
        mitlSteer = mitl;
        sessionMitl = mitl;
        seekerHemisphere = mitl && (live != null ? isHemisphereMunition(live) : true);
        trackedShipId = switching ? 0L : LaserPodTrackClient.primaryId();
        trackedSurfaceLocal = trackedShipId == 0L ? null : LaserPodTrackClient.localSurface(trackedShipId);
        sawLiveMissile = live != null;
        loadedGoneTicks = 0;
        boxPx = -1;
        boxPy = -1;
        lastWorldAim = null;
        wasFDown = true;
        boxAltHeld = false;
        aimArmed = !switching;
        active = true;
        targetId = uuid;
        targetEntityId = entityId;
        MitlFlightRoster.selectUuid(uuid);
        if (live != null) {
            snapToMissile(live);
            statusLabel = mitl ? "MITL SEEK" : munitionLabel(live);
        } else {
            statusLabel = mitl ? "MITL SEEK" : (uuid == null ? "MSL" : "MSL");
            if (camYaw == 0f && camPitch == 0f) {
                camYaw = 0f;
                camPitch = 0f;
            }
            updateCamera();
        }
        EoSeekerView view = !mitl || uuid == null ? null : EO_VIEWS.get(uuid);
        eoZoom = eoSmoothZoom = view == null ? 1f : view.zoom();
        if (view != null) {
            camYaw = view.yaw(); camPitch = view.pitch();
            trackedShipId = view.trackedShip(); lastWorldAim = view.aim(); trackedSurfaceLocal = view.localSurface();
        }
        if(!com.yourname.radaraddon.crew.client.CrewFlightClient.nativePacket(MissileChaseCamPacket.START))
        RadarAddonNetwork.sendToServer(new MissileChaseCamPacket(
                MissileChaseCamPacket.START, entityId, camX, camY, camZ));
        if (cameraEntity == null || cameraEntity.level() != mc.level) spawnCamera();
        else updateCamera();
        announceBind(live, switching, mitl);
        if (mitl && mc.mouseHandler != null) mc.mouseHandler.grabMouse();
        MitlFpvEffects.onSessionChanged(true);
    }

    private static void announceBind(@javax.annotation.Nullable Entity live, boolean switching, boolean mitl) {
        if (mc.player == null) return;
        int n = MitlFlightRoster.size();
        int idx = MitlFlightRoster.selectedIndex() + 1;
        String name = live != null ? munitionLabel(live)
                : (MitlFlightRoster.selectedSlot() != null ? MitlFlightRoster.selectedSlot().label : "MSL");
        String roster = n > 1 ? ("  " + idx + "/" + n) : "";
        if (switching) {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§a切弹" + roster + "  " + name
                            + (n > 1 ? "  ·  [ ]切弹" : "")), true);
            return;
        }
        if (mitl) {
            String extra = n > 1 ? "  ·  [ ]切弹  滚轮变焦" : "  ·  滚轮变焦";
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal(
                            seekerHemisphere
                                    ? "§aMITL" + roster + "  ·  Alt 瞄框  ·  F 锁舰  ·  ESC 回舱" + extra
                                    : "§aMITL 弹头" + roster + "  ·  ESC 回舱" + extra), true);
        } else {
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§a导弹跟飞  " + name + roster + "  ·  ESC 退出"), true);
        }
    }

    /** 下一枚 / 上一枚已出膛未爆炸的弹药。 */
    public static boolean cycleInflight(int dir) {
        if(com.yourname.radaraddon.crew.client.CrewFlightClient.controls())return com.yourname.radaraddon.crew.client.CrewFlightClient.cycle(dir);
        MitlFlightRoster.harvestLocal();
        MitlFlightRoster.prune();
        if (MitlFlightRoster.size() <= 0) return false;
        MitlFlightSlot next = MitlFlightRoster.cycle(dir, targetId);
        if (next == null) return false;
        if (targetId != null && targetId.equals(next.uuid) && noSignalTicks <= 0 && MitlFlightRoster.size() <= 1) {
            return false;
        }
        enterSlot(next, sessionMitl || mitlSteer);
        return true;
    }

    public static boolean jumpInflight(int index) {
        if(com.yourname.radaraddon.crew.client.CrewFlightClient.controls())return false;
        MitlFlightRoster.prune();
        MitlFlightSlot slot = MitlFlightRoster.slotAt(index);
        if (slot == null) return false;
        MitlFlightRoster.selectIndex(index);
        enterSlot(slot, sessionMitl || mitlSteer);
        return true;
    }

    private static void pollInflightKeys() {
        if (mc.getWindow() == null) return;
        long window = mc.getWindow().getWindow();
        boolean v = EoKeys.down(EoKeys.SEEKER);
        if (v && !wasVDown) {
            exit(); return;
        }
        wasVDown = v;
        boolean back = EoKeys.down(KeyBindings.HUD_EO);
        if (back && !wasReturnDown) { exit(); return; }
        wasReturnDown = back;
        boolean bl = EoKeys.down(EoKeys.PREVIOUS);
        boolean br = EoKeys.down(EoKeys.NEXT);
        if (bl && !wasBracketL) cycleInflight(-1);
        if (br && !wasBracketR) cycleInflight(1);
        wasBracketL = bl;
        wasBracketR = br;
        try {
            while (KeyBindings.HUD_SCAN_LEFT.consumeClick()) cycleInflight(-1);
            while (KeyBindings.HUD_SCAN_RIGHT.consumeClick()) cycleInflight(1);
        } catch (Throwable ignored) {}
        for (int i = 0; i < wasDigitDown.length; i++) {
            boolean d = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_1 + i) == GLFW.GLFW_PRESS;
            if (d && !wasDigitDown[i]) jumpInflight(i);
            wasDigitDown[i] = d;
        }
    }

    public static void exit() {
        if (!active && noSignalTicks <= 0) return;
        boolean wasFollow = isFollowView();
        rememberView();
        EoMouseInput.BUFFER.clear(); EO_SLEW.clear(); eoFrameNanos = 0L;
        boolean wasMitl = mitlSteer;
        int steerId = targetEntityId;
        UUID steerUuid = targetId;
        boolean backToPod = resumeLaserPod && LaserPodClientController.isActive();

        active = false;
        mitlSteer = false;
        seekerHemisphere = false;
        trackedShipId = 0L;
        boxPx = -1;
        boxPy = -1;
        lastWorldAim = null;
        wasFDown = false;
        boxAltHeld = false;
        mitlRemainTicks = 0;
        resumeLaserPod = false;
        noSignalTicks = 0;
        wasNoSignalLmb = false;
        targetId = null;
        targetEntityId = -1;
        WeaponCamProxy.hide();
        discardCamera();
        MitlFpvEffects.onSessionChanged(false);
        if(!com.yourname.radaraddon.crew.client.CrewFlightClient.nativePacket(MissileChaseCamPacket.STOP))
        RadarAddonNetwork.sendToServer(new MissileChaseCamPacket(
                MissileChaseCamPacket.STOP, steerId >= 0 ? steerId : -1, camX, camY, camZ));
        com.yourname.radaraddon.crew.client.CrewFlightClient.finished();
        // Single MITL channel (EO-R1): EO TV rounds and non-EO chase-camera rounds both clear through the UUID packet.
        if (wasMitl && steerUuid != null)
            com.yourname.radaraddon.client.eo.EoClientSession.television(steerUuid,
                    Vec3.directionFromRotation(camPitch, camYaw), true);
        if (mc.player != null && !wasFollow) {
            mc.player.setYRot(returnYaw);
            mc.player.setXRot(returnPitch);
            mc.player.yRotO = returnYaw;
            mc.player.xRotO = returnPitch;
        }
        lingerTicks = 0;
        RIG.clearTrack();
        lingerPos = null;
        poseGapNs = poseBaseNs = 100_000_000L;
        posePeriods = 1;
        sessionMitl = false;
        aimArmed = true;
        wasVDown = false;
        wasBracketL = false;
        wasBracketR = false;
        statusLabel = "";
        heartbeatTicks = 0;
        wasEscDown = false;
        hasServerPose = false;
        serverMissTicks = 0;
        hasFreezeLook = false;
        mitlElapsedTicks = 0;

        if (backToPod) {
            LaserPodClientController.reattachAfterSeeker();
        } else if (mc.player != null) {
            mc.setCameraEntity(mc.player);
            if (previousCameraType != null) mc.options.setCameraType(previousCameraType);
            LaserPodClientController.restoreVanillaMouse();
        }
    }

    public static void onServerState(com.yourname.radaraddon.network.MissileChaseStatePacket pkt) {
        if (pkt == null) return;
        if (!pkt.alive) {
            if (active && noSignalTicks <= 0) {
                if (mitlSteer || resumeLaserPod) beginNoSignal("pkt_dead");
                else if (isFollowView()) beginLinger();
                else exit();
            }
            return;
        }
        if (!active || noSignalTicks > 0 || lingerTicks > 0) return;
        if (hasServerPose) {
            serverPX = serverX; serverPY = serverY; serverPZ = serverZ;
            hasPrevServer = true;
            hdgYawO = serverYaw;
            hdgPitchO = serverPitch;
        } else {
            hdgYawO = pkt.yaw;
            hdgPitchO = pkt.pitch;
        }
        hasServerPose = true;
        serverMissTicks = 0;
        serverX = pkt.x;
        serverY = pkt.y;
        serverZ = pkt.z;
        serverYaw = pkt.yaw;
        serverPitch = pkt.pitch;
        long poseNow = System.nanoTime();
        if (hasPrevServer && hdgPoseNs > 0L) {
            // WCAM-2: a dropped / merged pose makes this pair span 2+ periods; dividing its step by the usual period made the
            // far round's dead-reckoned point overshoot and snap back. Normal intervals keep tracking the real pose rate (TPS).
            long interval = poseNow - hdgPoseNs;
            posePeriods = WeaponChaseSource.periods(interval, poseBaseNs);
            if (posePeriods == 1) poseBaseNs = WeaponChaseSource.nextBase(poseBaseNs, interval);
            poseGapNs = posePeriods * poseBaseNs;
        }
        hdgPoseNs = poseNow;
        if (hasPrevServer && targetEntityId >= 0 && (mc.level == null || mc.level.getEntity(targetEntityId) == null)) {
            Vec3 step = new Vec3(serverX - serverPX, serverY - serverPY, serverZ - serverPZ).scale(0.5 / posePeriods);   // poses come every 2 ticks
            followVel = step;
            lastSpeedKmh = step.length() * 20.0 * 3.6;
            lastAltM = serverY;
        }
        lastSeekerBody = Vec3.directionFromRotation(serverPitch, serverYaw);
        if (pkt.entityId >= 0) {
            targetEntityId = pkt.entityId;
            if (targetId != null) {
                MitlFlightRoster.noteSpawn(pkt.entityId, targetId, statusLabel, false);
            }
        }
    }

    /** Weapon camera: hold where we are and watch the blast, then return to the player. */
    private static void beginLinger() {
        if (lingerTicks > 0) return;
        if (targetId != null) MitlFlightRoster.noteGone(targetId);
        if(!com.yourname.radaraddon.crew.client.CrewFlightClient.nativePacket(MissileChaseCamPacket.STOP))
        RadarAddonNetwork.sendToServer(new MissileChaseCamPacket(MissileChaseCamPacket.STOP, targetEntityId, camX, camY, camZ));
        lingerTicks = LINGER_TICKS;
        WeaponCamProxy.hide();
        lingerPos = RIG.target() != null ? RIG.target() : new Vec3(camX, camY, camZ);
        hasServerPose = false;
        targetEntityId = -1;
    }

    private static void beginNoSignal(String reason) {
        if (noSignalTicks > 0) return;
        if (targetId != null) {
            MitlFlightRoster.noteGone(targetId);
        }
        noSignalTicks = NO_SIGNAL_TICKS;
        WeaponCamProxy.hide();
        wasNoSignalLmb = true;
        active = true;
        mitlSteer = false;
        hasServerPose = false;
        sawLiveMissile = false;
        loadedGoneTicks = 0;
        if (targetId != null) com.yourname.radaraddon.client.eo.EoClientSession.television(targetId, Vec3.ZERO, true);
        targetId = null;
        targetEntityId = -1;
    }

    /** 雪花屏左键/ESC：立刻回吊舱，不自动接下枚。 */
    private static void skipNoSignalToPod() {
        LaserPodClientController.holdFireUntilClickRelease();
        exit();
    }

    public static Entity pickMissile() {
        if (mc.level == null || mc.player == null) return null;
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 look = mc.player.getLookAngle();
        AABB box = mc.player.getBoundingBox().inflate(ENTITY_QUERY_INFLATE);
        Entity bestLook = null;
        double bestDot = 0.92;
        Entity bestNear = null;
        double bestDist = SEARCH_RANGE * SEARCH_RANGE;

        for (Entity e : mc.level.getEntities(mc.player, box, MissileChaseCamController::isChaseable)) {
            double d2 = e.distanceToSqr(mc.player);
            if (d2 < bestDist) {
                bestDist = d2;
                bestNear = e;
            }
            Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
            double len = to.length();
            if (len < 1e-3) continue;
            double dot = to.scale(1.0 / len).dot(look);
            if (dot > bestDot) {
                bestDot = dot;
                bestLook = e;
            }
        }
        return bestLook != null ? bestLook : bestNear;
    }

    public static Entity findByUuid(UUID uuid) {
        if (uuid == null || mc.level == null) return null;
        if (targetEntityId >= 0) {
            Entity byId = mc.level.getEntity(targetEntityId);
            if (byId != null && uuid.equals(byId.getUUID()) && isChaseable(byId)) return byId;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (uuid.equals(e.getUUID()) && isChaseable(e)) return e;
        }
        if (mc.player != null) {
            var list = mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(ENTITY_QUERY_INFLATE),
                    e -> uuid.equals(e.getUUID()) && isChaseable(e));
            if (!list.isEmpty()) return list.get(0);
        }
        return null;
    }

    public static boolean isChaseable(Entity e) {
        return com.yourname.radaraddon.munitions.ChaseableMunitions.isChaseable(e);
    }

    public static String munitionLabel(Entity e) {
        return com.yourname.radaraddon.munitions.ChaseableMunitions.munitionLabel(e);
    }

    private static final double CHASE_BACK = 14.0;
    private static final double CHASE_UP = 3.0;
    /** 弹头 FPV：镜头放在弹头前方，不再缩进弹体内部 */
    private static final double NOSE_FWD = 2.6;
    private static final double NOSE_UP = 0.38;

    private static void snapToMissile(Entity missile) {
        Vec3 vel = missile.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : missile.getLookAngle();
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
        lastSeekerBody = dir;
        camYaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        camPitch = (float) (Mth.atan2(-dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180.0 / Math.PI));
        updateChasePosition(missile);
    }

    private static void updateChasePosition(Entity missile) {
        Vec3 pos = missile.position().add(0, missile.getBbHeight() * 0.45, 0);
        if (mitlSteer) {
            Vec3 body = seekerHeading(0f, missile);
            if (body.lengthSqr() < 1.0e-6) body = Vec3.directionFromRotation(camPitch, camYaw);
            lastSeekerBody = body;
            int segments = missile instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om ? om.segmentCount() : 0;
            double fwd = com.yourname.radaraddon.client.eo.EoSeekerEye.reach(missile.getBbWidth(), missile.getBbHeight(), segments);
            SeekerViewHide.ride(missile.getId());
            Vec3 cam = pos.add(body.scale(fwd)).add(0, NOSE_UP, 0);
            camX = cam.x;
            camY = cam.y;
            camZ = cam.z;
            return;
        }
        Vec3 vel = missile.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1.0e-6 ? vel.normalize() : missile.getLookAngle();
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
        double back = Math.max(CHASE_BACK, Math.max(missile.getBbWidth(), missile.getBbHeight()) * 6.0);
        Vec3 cam = pos.subtract(dir.scale(back)).add(0, CHASE_UP, 0);
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
    }

    private static void spawnCamera() {
        if (isFollowView()) { updateCamera(); return; }
        discardCamera();
        if (mc.level == null) return;
        cameraEntity = new PeriscopeCameraEntity(mc.level);
        cameraEntity.setId(LOCAL_CAM_ID);
        cameraEntity.snapTo(new Vec3(camX, camY, camZ), camYaw, camPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCamera() {
        if (!active && noSignalTicks <= 0) return;
        if (isFollowView()) {   // the player stays the camera entity; onCameraAngles moves the view
            discardCamera();
            if (mc.player != null && mc.getCameraEntity() != mc.player) mc.setCameraEntity(mc.player);
            return;
        }
        if (cameraEntity == null || cameraEntity.level() != mc.level) {
            spawnCamera();
            return;
        }
        cameraEntity.snapTo(new Vec3(camX, camY, camZ), camYaw, camPitch);
        if (mc.getCameraEntity() != cameraEntity) mc.setCameraEntity(cameraEntity);
    }

    private static void discardCamera() {
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        com.yourname.radaraddon.crew.client.CrewFlightClient.reset();
        boolean hadView = active || noSignalTicks > 0;
        active = mitlSteer = sessionMitl = resumeLaserPod = hasServerPose = false;
        noSignalTicks = 0;
        targetId = null;
        targetEntityId = -1;
        trackedShipId = 0L;
        trackedSurfaceLocal = lastWorldAim = null;
        EO_VIEWS.clear();
        WeaponCamProxy.hide();
        MitlFlightRoster.reset();
        EoMouseInput.BUFFER.clear();
        EO_SLEW.clear();
        discardCamera();
        MitlFpvEffects.onSessionChanged(false);
        if (hadView && previousCameraType != null) mc.options.setCameraType(previousCameraType);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || mc.player == null) return;

        if (active || noSignalTicks > 0) {
            pollInflightKeys();
        }

        if (noSignalTicks > 0) {
            long window = mc.getWindow().getWindow();
            boolean esc = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
            boolean lmb = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            if ((lmb && !wasNoSignalLmb) || (esc && !wasEscDown)) {
                wasNoSignalLmb = lmb;
                wasEscDown = esc;
                skipNoSignalToPod();
                return;
            }
            wasNoSignalLmb = lmb;
            wasEscDown = esc;
            noSignalTicks--;
            if (mc.player != null) {
                mc.player.setDeltaMovement(Vec3.ZERO);
            }
            updateCamera();
            if (noSignalTicks <= 0) {
                // Destruction ends this view, even if another (possibly stale) roster slot exists.
                LaserPodClientController.holdFireUntilClickRelease();
                exit();
            }
            return;
        }

        if (!active) return;
        if (lingerTicks > 0) {
            long lw = mc.getWindow().getWindow();
            boolean esc = GLFW.glfwGetKey(lw, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
            if (esc && !wasEscDown) { wasEscDown = true; exit(); return; }
            wasEscDown = esc;
            if (--lingerTicks <= 0) exit();
            return;
        }
        if (mitlSteer && !LaserPodClientController.isActive()) {
            LaserPodTrackClient.tick();
        }

        if (mitlSteer) {
            if (mitlRemainTicks > 0) mitlRemainTicks--;
            mitlElapsedTicks++;
            if (mitlRemainTicks <= 0) {
                if (mc.player != null) {
                    mc.player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§eMITL 链路超时"), true);
                }
                AgentDebugLog.emit("M1", "MissileChaseCamController.onClientTick", "timeout",
                        "{\"elapsed\":" + mitlElapsedTicks + "}", true);
                exit();
                return;
            }
            if (mc.screen != null) mc.setScreen(null);
        }

        if (mc.screen != null && !mitlSteer && !(isFollowView() && mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            exit();
            return;
        }

        long window = mc.getWindow().getWindow();
        boolean esc = GLFW.glfwGetKey(window, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (esc && !wasEscDown) {
            exit();
            return;
        }
        wasEscDown = esc;

        if (mitlSteer && seekerHemisphere) {
            try {
                while (mc.options.keyTogglePerspective.consumeClick()) {}
                mc.options.keyTogglePerspective.setDown(false);
                if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                }
            } catch (Throwable ignored) {}
            try {
                while (KeyBindings.HUD_CUE_LOCK.consumeClick()) {}
                KeyBindings.HUD_CUE_LOCK.setDown(false);
            } catch (Throwable ignored) {}
        }

        Entity missile = null;
        if (targetEntityId >= 0 && mc.level != null) {
            Entity byId = mc.level.getEntity(targetEntityId);
            if (byId != null && byId.isAlive() && !byId.isRemoved()
                    && (targetId == null || targetId.equals(byId.getUUID()))) missile = byId;
        }
        if (missile == null && targetId != null && mc.level != null) {
            var list = mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(ENTITY_QUERY_INFLATE),
                    e -> targetId.equals(e.getUUID()));
            if (!list.isEmpty()) missile = list.get(0);
            if (missile == null) {
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (targetId.equals(e.getUUID())) {
                        missile = e;
                        break;
                    }
                }
            }
        }

        if (missile != null && missile.isAlive() && !missile.isRemoved()) {
            sawLiveMissile = true;
            WeaponCamProxy.remember(missile);   // WCAM-1: type, synced look and rotation convention for the far model
            loadedGoneTicks = 0;
            // Position step as well as the synced motion: a round moved by teleport alone reports no motion (HUD read 0 km/h).
            double step = missile.position().subtract(missile.xo, missile.yo, missile.zo).length();
            lastSpeedKmh = Math.max(step, missile.getDeltaMovement().length()) * 20.0 * 3.6;
            lastAltM = missile.getY();
            targetEntityId = missile.getId();
            serverMissTicks = 0;
            MitlFlightRoster.noteSpawn(missile.getId(), missile.getUUID(), munitionLabel(missile), false);
            if (mitlSteer) {
                seekerHemisphere = isHemisphereMunition(missile);
                updateChasePosition(missile);
                Vec3 aim = tickSeekerAim(missile);
                if (aim != null) {
                    sendSeekerAim(aim);
                }
                if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
            } else {
                goneTicks = 0;
                updateChasePosition(missile);   // heartbeat position; the view itself is computed every frame
                if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
            }
        } else if (hasServerPose) {
            // 远距：客户端仿真距离外没有实体是正常的，用服务端位姿维持镜头。
            // 真销毁只信 pkt_dead / notifyDestroyed，不要因为「本机见过实体」或「区块已加载」立刻无信号。
            // A live packet resets this counter. Hold through jitter, retire the camera and its model together.
            if (isFollowView() && !mc.isPaused() && ++serverMissTicks >= SERVER_MISS_LIMIT) {
                exit();
                return;
            }
            loadedGoneTicks = 0;
            applyServerPoseToCamera();
            if (mitlSteer) {
                Vec3 aim = tickSeekerAim(null);
                if (aim != null && targetEntityId >= 0) {
                    sendSeekerAim(aim);
                }
                if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
            }
        } else {
            // Weapon camera: a round that vanished close by (inside entity tracking) exploded; watch the blast.
            if (isFollowView() && sawLiveMissile && RIG.target() != null && RIG.target().distanceTo(mc.player.position()) < 160.0
                    && ++goneTicks >= 3) {
                beginLinger();
                return;
            }
            serverMissTicks++;
            if (serverMissTicks >= SERVER_MISS_LIMIT) {
                if (mitlSteer || resumeLaserPod) {
                    beginNoSignal("miss_limit");
                } else {
                    mc.player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§7导弹已消失，退出跟飞"), true);
                    exit();
                }
                return;
            }
        }

        if (!isFollowView()) {   // the weapon camera leaves the player (and its vehicle) under the player's control
            mc.player.setDeltaMovement(Vec3.ZERO);
            if (hasFreezeLook) {
                mc.player.setYRot(freezeYaw);
                mc.player.setXRot(freezePitch);
                mc.player.yRotO = freezeYaw;
                mc.player.xRotO = freezePitch;
            } else {
                mc.player.setYRot(returnYaw);
                mc.player.setXRot(returnPitch);
            }
        }
        updateCamera();

        heartbeatTicks++;
        // 服务端 MissileChaseChunkSupport.STALE_TICKS=160 才卸票；心跳只续命（位姿走服务端回推），5 tick 足够
        if (heartbeatTicks >= 5) {
            heartbeatTicks = 0;
            int eid = targetEntityId;
            if(!com.yourname.radaraddon.crew.client.CrewFlightClient.nativePacket(MissileChaseCamPacket.HEARTBEAT))
            RadarAddonNetwork.sendToServer(new MissileChaseCamPacket(
                    MissileChaseCamPacket.HEARTBEAT,
                    eid,
                    camX, camY, camZ));
        }
    }

    private static void applyServerPoseToCamera() {
        if (mitlSteer) {
            Vec3 body = Vec3.directionFromRotation(serverPitch, serverYaw);
            if (body.lengthSqr() < 1.0e-6) body = new Vec3(0, 0, 1);
            lastSeekerBody = body;
            Vec3 cam = new Vec3(serverX, serverY, serverZ).add(body.scale(NOSE_FWD)).add(0, NOSE_UP, 0);
            camX = cam.x;
            camY = cam.y;
            camZ = cam.z;
            lastAltM = serverY;
        } else if (!isFollowView()) {
            Vec3 dir = Vec3.directionFromRotation(serverPitch, serverYaw);
            if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, 0, 1);
            double back = CHASE_BACK;
            Vec3 cam = new Vec3(serverX, serverY, serverZ).subtract(dir.scale(back)).add(0, CHASE_UP, 0);
            camX = cam.x;
            camY = cam.y;
            camZ = cam.z;
            camYaw = serverYaw;
            camPitch = serverPitch;
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (!active && noSignalTicks <= 0) return;
        long now = System.nanoTime();
        eoFrameSeconds = eoFrameNanos == 0L ? 1.0 / 60.0 : EoCameraMath.deltaSeconds(eoFrameNanos, now);
        eoFrameNanos = now;
        eoSmoothZoom = (float) EoCameraMath.smoothZoom(eoSmoothZoom, eoZoom, eoFrameSeconds);
        if (mitlSteer && noSignalTicks <= 0) stealMitlMouse();
        updateCamera();
    }

    /** 原版鼠标 delta → 弹头视线，不再 hook GLFW。 */
    private static void stealMitlMouse() {
        if (mc.player == null || !hasFreezeLook) return;
        double baseFov = mc.options.fov().get();
        double gain = EoCameraMath.screenGain(baseFov * eoSmoothZoom, baseFov) * LaserPodClientController.getSlewSensitivity();
        EO_SLEW.step(EoMouseInput.BUFFER.takeYaw() * gain, EoMouseInput.BUFFER.takePitch() * gain, eoFrameSeconds);
        float dYaw = (float) EO_SLEW.yaw(), dPitch = (float) EO_SLEW.pitch();
        if (seekerHemisphere) {
            boxAltHeld = altHeld();
            if (boxAltHeld) aimArmed = true;
        }
        boolean moved = dYaw != 0f || dPitch != 0f;
        if (moved) aimArmed = true;
        if (seekerHemisphere) {
            ensureBoxCentered();
            if (boxAltHeld) {
                if (moved) {
                    int sw = mc.getWindow().getGuiScaledWidth();
                    int sh = mc.getWindow().getGuiScaledHeight();
                    float k = (float) (sh / (2.0 * Math.tan(Math.toRadians(lastFovDeg * 0.5))) * Math.PI / 180.0);
                    boxPx = Mth.clamp(boxPx + dYaw * k, 8, sw - 9);
                    boxPy = Mth.clamp(boxPy + dPitch * k, 8, sh - 9);
                }
                followCamToGate();
                return;
            }
            if (!moved) return;
            var desired = EoCameraMath.slewScreenIntent(camYaw, camPitch, dYaw, dPitch);
            var angles = EoCameraMath.limitGimbal(camYaw, camPitch, desired.yaw(), desired.pitch(), eoFrameSeconds);
            camYaw = (float) angles.yaw(); camPitch = (float) angles.pitch();
            clampMitlLookToHemisphere(null);
            return;
        }
        if (!moved) return;
        var desired = EoCameraMath.slewScreenIntent(camYaw, camPitch, dYaw, dPitch);
        var angles = EoCameraMath.limitGimbal(camYaw, camPitch, desired.yaw(), desired.pitch(), eoFrameSeconds);
        camYaw = (float) angles.yaw(); camPitch = (float) angles.pitch();
        clampMitlLookToHemisphere(null);
    }

    /** Alt 瞄框：镜头转向准星世界方向，再把框投回同一射线，避免越跟越飞。 */
    private static void followCamToGate() {
        ensureBoxCentered();
        Vec3 want = screenToLookDir(boxPx, boxPy);
        if (want.lengthSqr() < 1.0e-8) return;
        want = want.normalize();
        Vec3 cur = Vec3.directionFromRotation(camPitch, camYaw);
        if (cur.lengthSqr() < 1.0e-8) cur = want;
        else cur = cur.normalize();
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        double ex = Math.abs(boxPx / sw - 0.5) * 2.0;
        double ey = Math.abs(boxPy / sh - 0.5) * 2.0;
        float follow = Mth.lerp((float) Mth.clamp(Math.max(ex, ey), 0.0, 1.0),
                ALT_CAM_FOLLOW_MIN, ALT_CAM_FOLLOW_MAX);
        follow = (float) (1.0 - Math.pow(1.0 - follow, eoFrameSeconds * 60.0));
        Vec3 blended = cur.scale(1.0 - follow).add(want.scale(follow));
        if (blended.lengthSqr() < 1.0e-8) return;
        blended = blended.normalize();
        double goalYaw = camYaw + Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-blended.x, blended.z)) - camYaw);
        double goalPitch = Mth.clamp(Math.toDegrees(Math.atan2(-blended.y,
                Math.sqrt(blended.x * blended.x + blended.z * blended.z))), -89.5, 89.5);
        var actual = EoCameraMath.limitGimbal(camYaw, camPitch, goalYaw, goalPitch, eoFrameSeconds);
        camYaw = (float) actual.yaw(); camPitch = (float) actual.pitch();
        clampMitlLookToHemisphere(null);
        int[] sp = lookDirToScreen(want);
        if (sp == null) return;
        boxPx = Mth.clamp(sp[0], 8, sw - 9);
        boxPy = Mth.clamp(sp[1], 8, sh - 9);
    }

    static boolean isHemisphereMunition(Entity e) {
        if (e == null) return seekerHemisphere;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return n.contains("cruise") || n.contains("tvguided") || n.contains("tv_guided");
    }

    private static boolean altHeld() {
        long win = mc.getWindow().getWindow();
        return GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    private static void ensureBoxCentered() {
        if (boxPx >= 0 && boxPy >= 0) return;
        boxPx = mc.getWindow().getGuiScaledWidth() * 0.5;
        boxPy = mc.getWindow().getGuiScaledHeight() * 0.5;
    }

    @javax.annotation.Nullable
    private static Vec3 tickSeekerAim(@javax.annotation.Nullable Entity missile) {
        if (!mitlSteer) return null;
        tickSeekerFKey();
        if (!aimArmed) return null;
        if (!seekerHemisphere) {
            clampMitlLookToHemisphere(missile);
            return Vec3.directionFromRotation(camPitch, camYaw);
        }
        ensureBoxCentered();
        if (missile != null) seekerBodyDir(missile);
        tickBoxFollowShip();
        tickBoxWorldLock();
        Vec3 aim = resolveBoxAimDir();
        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        double lookDot = (aim != null && look.lengthSqr() > 1.0e-8)
                ? look.normalize().dot(aim) : 1.0;
        int[] hdgNow = headingScreen(0f);
        return aim;
    }

    private static void tickSeekerFKey() {
        long win = mc.getWindow().getWindow();
        boolean f = EoKeys.down(EoKeys.TRACK);
        if (f && !wasFDown) {
            Vec3 dir = trackReticleDirection();
            Vec3 from = new Vec3(camX, camY, camZ);
            LaserPodTrackClient.onFPress(from, dir);
            aimArmed = true;
        }
        wasFDown = f;
        boolean clear = EoKeys.down(EoKeys.UNTRACK);
        if (clear && !wasUntrackDown) {
            trackedShipId = 0L; trackedSurfaceLocal = null; LaserPodTrackClient.clear();
            // Preserve the current sightline when leaving target tracking.
            lastWorldAim = new Vec3(camX, camY, camZ).add(Vec3.directionFromRotation(camPitch, camYaw).scale(2048));
        }
        wasUntrackDown = clear;
    }

    private static void tickBoxFollowShip() {
        if (boxAltHeld || trackedShipId == 0L || mc.level == null) return;
        Vec3 pos = trackedSurfaceWorld();
        if (pos == null) {
            // The ship left the client's view: hold its last point (lastWorldAim) and say so, never drop silently.
            trackedShipId = 0L; trackedSurfaceLocal = null;
            if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§e目标船超出视距，保持最后位置"), true);
            return;
        }
        lastWorldAim = pos;
        int[] sp = worldToScreen(pos);
        if (sp == null) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        boxPx = Mth.clamp(sp[0], 8, sw - 9);
        boxPy = Mth.clamp(sp[1], 8, sh - 9);
    }

    private static Vec3 trackedSurfaceWorld() {
        if (trackedSurfaceLocal == null || mc.level == null || trackedShipId == 0L) return null;
        Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipById(mc.level, trackedShipId);
        return ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, trackedSurfaceLocal, true);
    }

    /** One channel for every flown round: EO TV (mode 3) or a non-EO round (no EO flight mode); EO image-lock rounds are not flown. */
    private static void sendSeekerAim(Vec3 aim) {
        int mode = com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId);
        if (mode == com.yourname.radaraddon.eo.WeaponSeekerMode.TV.ordinal() || mode < 0) {
            com.yourname.radaraddon.client.eo.EoClientSession.television(targetId, aim, false);
        }
    }

    private static void tickBoxWorldLock() {
        if (trackedShipId != 0L || boxAltHeld || lastWorldAim == null) return;
        int[] sp = worldToScreen(lastWorldAim);
        if (sp == null) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        boxPx = Mth.clamp(sp[0], 8, sw - 9);
        boxPy = Mth.clamp(sp[1], 8, sh - 9);
    }

    @javax.annotation.Nullable
    private static Vec3 resolveBoxAimDir() {
        Vec3 from = new Vec3(camX, camY, camZ);
        if (!boxAltHeld && trackedShipId != 0L && mc.level != null) {
            Vec3 pos = trackedSurfaceWorld();
            if (pos != null) {
                lastWorldAim = pos;
                Vec3 d = pos.subtract(from);
                if (d.lengthSqr() > 1.0e-8) return d.normalize();
            }
        }
        if (!boxAltHeld && lastWorldAim != null) {
            Vec3 d = lastWorldAim.subtract(from);
            if (d.lengthSqr() > 1.0e-8) return d.normalize();
        }
        Vec3 dir = screenToLookDir(boxPx, boxPy);
        if (mc.level == null) return dir;
        Vec3 to = from.add(dir.scale(2048.0));
        Vec3 hit = WorldShipRayClip.hitOrEnd(mc.level, from, to, 0L);
        // Nothing loaded here under the box (beyond the client's view): steer by direction only. Freezing the
        // ray's end as a world point sent the round to a phantom spot 2 km out.
        if (hit.distanceToSqr(to) < 1.0e-6) { lastWorldAim = null; return dir; }
        lastWorldAim = hit;
        Vec3 aim = hit.subtract(from);
        return aim.lengthSqr() > 1.0e-8 ? aim.normalize() : dir;
    }

    private static long pickVsShip(Vec3 from, Vec3 dir) {
        if (mc.level == null || dir.lengthSqr() < 1.0e-8) return 0L;
        Vec3 to = from.add(dir.normalize().scale(2048.0));
        long bestId = 0L;
        double bestSq = Double.POSITIVE_INFINITY;
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id == 0L) continue;
            AABB box = VS2ReflectionHelper.getShipAABB(ship);
            if (box == null) continue;
            AABB fat = box.inflate(0.05);
            if (fat.contains(from)) continue;
            java.util.Optional<Vec3> p = fat.clip(from, to);
            if (p.isEmpty()) continue;
            double d = from.distanceToSqr(p.get());
            if (d < bestSq) {
                bestSq = d;
                bestId = id;
            }
        }
        return bestId;
    }

    private static Vec3 screenToLookDir(double px, double py) {
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        double ndcX = (px / sw) * 2.0 - 1.0;
        double ndcY = 1.0 - (py / sh) * 2.0;
        double fov = lastFovDeg > 1.0 ? lastFovDeg : 70.0;
        double aspect = (double) sw / (double) sh;
        double tan = Math.tan(Math.toRadians(fov * 0.5));
        Vec3 fwd = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(worldUp);
        if (right.lengthSqr() < 1.0e-8) right = Vec3.directionFromRotation(0f, camYaw + 90f);
        right = right.normalize();
        Vec3 up = right.cross(fwd).normalize();
        Vec3 dir = fwd.add(right.scale(ndcX * tan * aspect)).add(up.scale(ndcY * tan));
        return dir.lengthSqr() > 1.0e-8 ? dir.normalize() : fwd;
    }

    @javax.annotation.Nullable
    private static int[] lookDirToScreen(Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1.0e-8) return null;
        dir = dir.normalize();
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        double fov = lastFovDeg > 1.0 ? lastFovDeg : 70.0;
        double aspect = (double) sw / (double) sh;
        double tan = Math.tan(Math.toRadians(fov * 0.5));
        Vec3 fwd = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(worldUp);
        if (right.lengthSqr() < 1.0e-8) right = Vec3.directionFromRotation(0f, camYaw + 90f);
        right = right.normalize();
        Vec3 up = right.cross(fwd).normalize();
        double f = dir.dot(fwd);
        if (f < 0.08) return null;
        double ndcX = (dir.dot(right) / f) / (tan * aspect);
        double ndcY = (dir.dot(up) / f) / tan;
        int x = (int) Math.round((ndcX * 0.5 + 0.5) * sw);
        int y = (int) Math.round((1.0 - (ndcY * 0.5 + 0.5)) * sh);
        return new int[]{x, y};
    }

    @javax.annotation.Nullable
    private static int[] worldToScreen(Vec3 world) {
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        return com.yourname.radaraddon.client.hmd.HudWorldProjector.projectOnScreen(mc, world, sw, sh);
    }

    private static void clampMitlLookToHemisphere(@javax.annotation.Nullable Entity missile) {
        if (!mitlSteer || !seekerHemisphere) return;
        Vec3 body = seekerBodyDir(missile);
        if (body.lengthSqr() < 1.0e-8) return;
        body = body.normalize();
        Vec3 look = Vec3.directionFromRotation(camPitch, camYaw);
        if (look.lengthSqr() < 1.0e-8) return;
        look = look.normalize();
        double minDot = Math.cos(Math.toRadians(SEEKER_HALF_FOV_DEG));
        double dot = body.dot(look);
        if (dot >= minDot) return;
        Vec3 clipped = look.subtract(body.scale(dot));
        if (clipped.lengthSqr() < 1.0e-8) {
            clipped = body;
        } else {
            clipped = clipped.normalize();
            // 贴在圆锥侧壁：body*cos + perp*sin
            double s = Math.sin(Math.toRadians(SEEKER_HALF_FOV_DEG));
            clipped = body.scale(minDot).add(clipped.scale(s)).normalize();
        }
        camYaw = wrapCamYaw((float) (Mth.atan2(-clipped.x, clipped.z) * (180.0 / Math.PI)));
        camPitch = Mth.clamp((float) (Mth.atan2(-clipped.y, Math.sqrt(clipped.x * clipped.x + clipped.z * clipped.z))
                * (180.0 / Math.PI)), -89.5f, 89.5f);
    }

    private static float wrapCamYaw(float yaw) {
        while (yaw > 180f) yaw -= 360f;
        while (yaw < -180f) yaw += 360f;
        return yaw;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active && noSignalTicks <= 0) return;
        // WCAM-2: an off-screen sensor feed renders with its own pose; do not step the chase rig or move its camera.
        if (CameraOwnership.feedCapturing()) return;
        if (isFollowView()) computeFollowCamera((float) event.getPartialTick());
        if (isFollowView()) publishFarProxy(); else WeaponCamProxy.hide();
        event.setYaw(camYaw);
        event.setPitch(camPitch);
        trySetPositionVS(event.getCamera(), new Vec3(camX, camY, camZ));
    }

    /**
     * Weapon camera, every frame: smoothed chase direction (no snap to velocity), mouse orbit that eases back to
     * dead astern after a second, scroll distance, terrain-clipped; far rounds interpolate between server poses.
     */
    private static void computeFollowCamera(float pt) {
        long now = System.nanoTime();
        double dt = followNs == 0L ? 1.0 / 60.0 : Mth.clamp((now - followNs) / 1.0e9, 0.0, 0.1);
        followNs = now;
        java.util.function.BinaryOperator<Vec3> clip = mc.level == null || mc.player == null ? null : (from, to) -> {   // never through terrain
            var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
            return hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS ? hit.getLocation() : null;
        };
        if (lingerTicks > 0 && lingerPos != null) {   // hold, keep the blast centred, ease back a little
            setFollowPose(RIG.linger(dt, lingerPos, new Vec3(camX, camY, camZ), clip), lingerPos);
            return;
        }
        Vec3 p = null, v = null, ps = null, pv = null, velS = Vec3.ZERO;
        if (hasServerPose) {
            Vec3 cur = new Vec3(serverX, serverY, serverZ);
            if (hasPrevServer) {
                // Dead-reckon from the newest pose at the measured pose rate (up to 0.25 s ahead): stopping at each pose until
                // the next one arrived made a far round step every 100 ms (user 10-22: "有点卡顿不丝滑").
                Vec3 prev = new Vec3(serverPX, serverPY, serverPZ);
                velS = cur.subtract(prev).scale(1.0e9 / Math.max(40_000_000L, poseGapNs));
                double age = hdgPoseNs <= 0L ? 0.0 : Mth.clamp((now - hdgPoseNs) / 1.0e9, 0.0, 0.25);
                ps = cur.add(velS.scale(age));
                pv = cur.subtract(prev);
            } else {
                ps = cur;
                pv = Vec3.directionFromRotation(serverPitch, serverYaw);
            }
        }
        Entity m = targetEntityId >= 0 && mc.level != null ? mc.level.getEntity(targetEntityId) : null;
        boolean client = m != null && (targetId == null || targetId.equals(m.getUUID())) && m.isAlive() && !m.isRemoved();
        // The server pose (every 2 ticks) wins over a client copy that has drifted from it: a client round that stops
        // moving left the camera at the launch point while the HUD kept counting (user 10-22: "视角还在原地").
        boolean serverFresh = ps != null && hdgPoseNs > 0L && now - hdgPoseNs < 400_000_000L;
        Vec3 pc = client ? MunitionSmoothing.modelPosition(m, pt).add(0, m.getBbHeight() * 0.45, 0) : null;
        int source = SOURCE.select(now, pc != null, serverFresh, ps != null, pc != null && ps != null ? pc.distanceToSqr(ps) : 0.0);
        if (SOURCE.switched()) RIG.glideOnce();
        RIG.smoothing(source == WeaponChaseSource.SERVER ? 0.12 : 0.0);   // WCAM-3: pose arrival jitter; a drawn entity is exact
        if (source == WeaponChaseSource.CLIENT) {
            p = pc;
            v = MunitionSmoothing.travelPerTick(m);
            if (v.lengthSqr() < 1.0e-6) v = m.getDeltaMovement();
            if (v.lengthSqr() < 1.0e-6) v = m.getLookAngle();
            followVel = v;
            velS = MunitionSmoothing.travelPerTick(m).scale(20.0);
        } else if (source == WeaponChaseSource.SERVER) {
            p = ps;
            v = pv;
            if (pv.lengthSqr() > 1.0e-6) followVel = pv.scale(0.5);   // poses come every 2 ticks
        }
        String src = p == null ? "stale" : p == pc ? "client" : "server";
        if (now - followLogNs > 1_000_000_000L && followLogs < 15) {   // diagnostic for the next log (first 15 s of each follow session)
            followLogNs = now;
            followLogs++;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[WeaponCam] id={} src={} client={} server={} fresh={} drift={} target={}",
                    targetEntityId, src,
                    pc == null ? "-" : String.format(java.util.Locale.ROOT, "%.0f,%.0f,%.0f", pc.x, pc.y, pc.z),
                    ps == null ? "-" : String.format(java.util.Locale.ROOT, "%.0f,%.0f,%.0f", ps.x, ps.y, ps.z),
                    serverFresh, pc != null && ps != null ? String.format(java.util.Locale.ROOT, "%.1f", pc.distanceTo(ps)) : "-",
                    RIG.target() == null ? "-" : String.format(java.util.Locale.ROOT, "%.0f,%.0f,%.0f", RIG.target().x, RIG.target().y, RIG.target().z));
        }
        double size = m != null ? Math.max(m.getBbWidth(), m.getBbHeight()) : 1.0;
        if (RIG.follow(now, dt, p, v, velS, size, clip)) setFollowPose(RIG.camera(), RIG.lookAt());
    }

    /**
     * WCAM-1 (user 11-04: model gone once the round left client range): the far round's model is drawn by WeaponCamProxy at
     * the same dead-reckoned server pose the camera chases; nothing is drawn while the client still has the entity.
     */
    private static void publishFarProxy() {
        Entity m = targetEntityId >= 0 && mc.level != null ? mc.level.getEntity(targetEntityId) : null;
        boolean client = m != null && (targetId == null || targetId.equals(m.getUUID())) && m.isAlive() && !m.isRemoved();
        long age = hdgPoseNs <= 0L ? Long.MAX_VALUE : System.nanoTime() - hdgPoseNs;
        double[] p = WeaponCamProxyRules.deadReckon(serverX, serverY, serverZ, serverPX, serverPY, serverPZ, hasPrevServer, poseGapNs, age);
        double[] v = WeaponCamProxyRules.velocityPerTick(serverX, serverY, serverZ, serverPX, serverPY, serverPZ, hasPrevServer, poseGapNs);
        float yaw = WeaponCamProxyRules.extrapolateAngle(hdgYawO, serverYaw, age, poseGapNs);
        float pitch = WeaponCamProxyRules.extrapolateAngle(hdgPitchO, serverPitch, age, poseGapNs);
        // WCAM-3: draw the stand-in where the camera is locked (the rig's tracked point and smoothed velocity), not at the raw
        // dead-reckoned pose: otherwise pose arrival jitter shakes the model on screen while the camera itself is steady.
        Vec3 tp = RIG.target(), tv = RIG.velocity();
        if (tp != null && tv != null && !client) {
            p = new double[]{tp.x, tp.y, tp.z};
            v = new double[]{tv.x / 20.0, tv.y / 20.0, tv.z / 20.0};
            if (tv.lengthSqr() > 1.0) {
                yaw = (float) (Mth.atan2(-tv.x, tv.z) * Mth.RAD_TO_DEG);
                pitch = (float) (Mth.atan2(-tv.y, Math.sqrt(tv.x * tv.x + tv.z * tv.z)) * Mth.RAD_TO_DEG);
            }
        }
        // The native copy may leave before the first server pose. Keep the rig's bounded coast visible.
        WeaponCamProxy.publish(targetId, client, hasServerPose || tp != null, lingerTicks > 0, p, yaw, pitch, v);
    }

    private static void setFollowPose(Vec3 cam, Vec3 look) {
        camX = cam.x; camY = cam.y; camZ = cam.z;
        Vec3 d = look.subtract(cam);
        if (d.lengthSqr() < 1.0e-6) return;
        camYaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        camPitch = (float) (Mth.atan2(-d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
    }

    @SubscribeEvent
    public static void onGuiOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (isFollowView() && event.getOverlay().id().equals(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id())) {
            event.setCanceled(true);   // the player's crosshair means nothing from behind the weapon
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!active && noSignalTicks <= 0) return;
        if (isFollowView()) eoSmoothZoom = 1f;
        event.setFOV(event.getFOV() * eoSmoothZoom);
        lastFovDeg = event.getFOV();
        LaserPodTrackClient.noteFov(lastFovDeg);
        com.yourname.radaraddon.client.hmd.HudWorldProjector.noteWorldFov(lastFovDeg);
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            CameraPositions.set(camera, tip);
            return;
        } catch (ReflectiveOperationException | RuntimeException primary) {
            // Logged once by CameraPositions when unresolved; other runtimes may still expose a VS or dev name.
        }
        try {
            Method m = camera.getClass().getMethod("setPositionVS", Vec3.class);
            m.invoke(camera, tip);
            return;
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        try {
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if ((!active && noSignalTicks <= 0) || event.getEntity() != mc.player || isFollowView()) return;
        event.getInput().leftImpulse = 0;
        event.getInput().forwardImpulse = 0;
        event.getInput().jumping = false;
        event.getInput().shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (active || noSignalTicks > 0) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if ((!active && noSignalTicks <= 0) || mc.player == null) return;
        if (event.getEntity() instanceof AbstractClientPlayer p && p.getUUID().equals(mc.player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (noSignalTicks > 0) {
            drawNoSignal(event.getGuiGraphics(), event.getPartialTick());
            return;
        }
        if (!active) return;
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();

        if (mitlSteer) {
            drawSeekerHud(g, w, h, event.getPartialTick());
            return;
        }

        drawFollowHud(g, w, h, event.getPartialTick());
    }

    /** Weapon camera HUD: label, keys, in-flight roster, speed / altitude / range / time to ground; "命中" while lingering. */
    private static void drawFollowHud(GuiGraphics g, int w, int h, float partialTick) {
        String title = "武器视角 · " + statusLabel;
        int tw = mc.font.width(title);
        g.fill(w / 2 - tw / 2 - 6, 6, w / 2 + tw / 2 + 6, 20, 0x99061018);
        g.drawString(mc.font, title, w / 2 - tw / 2, 9, 0xFF00E8FF, false);
        String hint = lingerTicks > 0
                ? String.format("%.1f 秒后返回本机 · B 立即返回", (lingerTicks - partialTick) / 20.0)
                : (MitlFlightRoster.size() > 1 ? "鼠标环视 · 滚轮远近 · [ ] 切换 · B 返回" : "鼠标环视 · 滚轮远近 · B 返回");
        int hw = mc.font.width(hint);
        g.drawString(mc.font, hint, w / 2 - hw / 2, 24, 0xFF8899AA, true);
        if (lingerTicks > 0) {
            float a = Mth.clamp((lingerTicks - partialTick) / LINGER_TICKS, 0f, 1f);
            int alpha = (int) (a * 255);
            if (alpha >= 8) {
                g.pose().pushPose();
                g.pose().translate(w / 2f, h * 0.4f, 0);
                g.pose().scale(2f, 2f, 1f);
                String hit = "命中";
                g.drawString(mc.font, hit, -mc.font.width(hit) / 2, -4, (alpha << 24) | 0xFFB15C, true);
                g.pose().popPose();
            }
            return;
        }
        if(com.yourname.radaraddon.crew.client.CrewFlightClient.controls())com.yourname.radaraddon.crew.client.CrewFlightClient.draw(g);
        else if (MitlFlightRoster.size() > 1) MitlFlightRoster.drawStrip(g, mc.font, 8, 36, 0xFF00E8FF, 0xFF667788, targetId);
        StringBuilder info = new StringBuilder();
        info.append(String.format("速度 %.0f km/h   高度 %.0f m", lastSpeedKmh, lastAltM));
        Vec3 followTarget = RIG.target();
        if (followTarget != null && mc.player != null) {
            info.append(String.format("   距本机 %.0f m", followTarget.distanceTo(mc.player.getEyePosition(partialTick))));
            double vy = -followVel.y * 20.0;   // m/s downward
            if (vy > 1.0 && mc.level != null) {
                int bx = Mth.floor(followTarget.x), bz = Mth.floor(followTarget.z);
                double ground = mc.level.hasChunkAt(new net.minecraft.core.BlockPos(bx, 0, bz))
                        ? mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz) : mc.level.getSeaLevel();
                double agl = followTarget.y - ground;
                if (agl > 0 && agl / vy < 120) info.append(String.format("   落地 ~%.1f s", agl / vy));
            }
        }
        String line = info.toString();
        g.drawString(mc.font, line, w / 2 - mc.font.width(line) / 2, (int) (h * 0.86), 0xFF00E8FF, true);
    }

    private static final com.yourname.radaraddon.client.eo.EoWeaponViewData VIEW =
            new com.yourname.radaraddon.client.eo.EoWeaponViewData();

    /** Fills the frame data; the drawing lives in EoWeaponViewHud so it matches the targeting pod. */
    private static void drawSeekerHud(GuiGraphics g, int w, int h, float partialTick) {
        var d = VIEW;
        d.hemisphere = seekerHemisphere;
        d.heading = null;
        if (seekerHemisphere) {
            ensureBoxCentered();
            d.heading = headingScreen(partialTick);
            d.boxX = (int) Math.round(boxPx);
            d.boxY = (int) Math.round(boxPy);
        }
        d.tracked = trackedShipId != 0L;
        d.altHeld = boxAltHeld;
        d.armed = aimArmed;
        d.elapsedTicks = mitlElapsedTicks;
        d.remainTicks = mitlRemainTicks;
        d.maxTicks = MITL_MAX_TICKS;
        d.authority = com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId);
        d.speedKmh = lastSpeedKmh;
        d.altitudeM = lastAltM;
        d.watching = targetId;
        com.yourname.radaraddon.client.eo.EoWeaponViewHud.draw(g, w, h, d);
    }

    @javax.annotation.Nullable
    private static int[] headingScreen(float partialTick) {
        Vec3 body = seekerHeading(partialTick, null);
        if (body.lengthSqr() < 1.0e-8) return null;
        return dirToScreen(body);
    }

    /**
     * 弹头朝向：优先插值服务端姿态（Alt 冻结镜头时客户端速度经常不更新）。
     * 不要回落到摄像机朝向，否则朝向框会钉在屏幕中心。
     */
    private static Vec3 seekerHeading(float partialTick, @javax.annotation.Nullable Entity missile) {
        if (hasServerPose) {
            float u = hdgPoseNs <= 0L ? 1f
                    : Mth.clamp((System.nanoTime() - hdgPoseNs) / 100_000_000f, 0f, 1f);
            float yaw = hdgYawO + wrapCamYaw(serverYaw - hdgYawO) * u;
            float pitch = Mth.lerp(u, hdgPitchO, serverPitch);
            Vec3 b = Vec3.directionFromRotation(pitch, yaw);
            if (b.lengthSqr() > 1.0e-8) {
                lastSeekerBody = b.normalize();
                return lastSeekerBody;
            }
        }
        Entity m = missile;
        if (m == null && mc.level != null && targetEntityId >= 0) {
            m = mc.level.getEntity(targetEntityId);
        }
        if (m != null && m.isAlive() && !m.isRemoved()) {
            Vec3 look = m.getViewVector(partialTick);
            if (look.lengthSqr() > 1.0e-8) {
                lastSeekerBody = look.normalize();
                return lastSeekerBody;
            }
            Vec3 vel = m.getDeltaMovement();
            if (vel.lengthSqr() > 1.0e-6) {
                lastSeekerBody = vel.normalize();
                return lastSeekerBody;
            }
        }
        return lastSeekerBody.lengthSqr() > 1.0e-8 ? lastSeekerBody : new Vec3(0, 0, 1);
    }

    private static Vec3 seekerBodyDir(@javax.annotation.Nullable Entity missile) {
        return seekerHeading(0f, missile);
    }

    /** 方向投影到画面；弹头转出镜头时仍画在边缘，不因 z 太小而消失。 */
    @javax.annotation.Nullable
    private static int[] dirToScreen(Vec3 dir) {
        if (dir.lengthSqr() < 1.0e-8) return null;
        dir = dir.normalize();
        Vec3 fwd = Vec3.directionFromRotation(camPitch, camYaw);
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(worldUp);
        if (right.lengthSqr() < 1.0e-8) right = Vec3.directionFromRotation(0f, camYaw + 90f);
        right = right.normalize();
        Vec3 up = right.cross(fwd).normalize();
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        double fov = lastFovDeg > 1.0 ? lastFovDeg : 70.0;
        double tan = Math.tan(Math.toRadians(fov * 0.5));
        double aspect = (double) sw / (double) sh;
        double z = dir.dot(fwd);
        double nx = dir.dot(right) / (Math.max(z, 0.08) * tan * aspect);
        double ny = dir.dot(up) / (Math.max(z, 0.08) * tan);
        if (z < 0.0) {
            nx = Math.copySign(Math.max(Math.abs(nx), 1.15), nx);
            ny = Math.copySign(Math.max(Math.abs(ny), 1.15), ny);
        }
        int px = (int) Math.round((nx + 1.0) * 0.5 * sw);
        int py = (int) Math.round((1.0 - ny) * 0.5 * sh);
        return new int[]{px, py};
    }

    private static void drawNoSignal(GuiGraphics g, float partialTick) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float age = (NO_SIGNAL_TICKS - noSignalTicks) + Math.max(0f, partialTick);
        float fade = Mth.clamp(age / 12f, 0f, 1f);
        fade = fade * fade * (3f - 2f * fade);
        try {
            MitlNoSignalOverlay.paint(g, w, h, fade, age, resumeLaserPod || sessionMitl);
        } catch (Throwable ignored) {
            g.fill(0, 0, w, h, 0xDD000000);
            String msg = "NO SIGNAL";
            g.drawString(mc.font, msg, w / 2 - mc.font.width(msg) / 2, h / 2 - 4, 0xFFFF3030, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (noSignalTicks <= 0) return;
        if (event.isCancelable()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!active && noSignalTicks <= 0) return;
        if (event.isCancelable()) event.setCanceled(true);
        if (noSignalTicks > 0) return;
        if (event.getScrollDelta() == 0) return;
        if (isFollowView()) {   // weapon camera: scroll sets the chase distance, not the zoom
            RIG.zoom(event.getScrollDelta());
            return;
        }
        eoZoom = Mth.clamp((float) (eoZoom * Math.exp(-event.getScrollDelta() * 0.22)), 0.05f, 1f);
    }

    private static void rememberView() {
        if (targetId == null || !active || !sessionMitl) return;
        if (EO_VIEWS.size() >= 64 && !EO_VIEWS.containsKey(targetId)) EO_VIEWS.remove(EO_VIEWS.keySet().iterator().next());
        EO_VIEWS.put(targetId, new EoSeekerView(camYaw, camPitch, eoZoom, trackedShipId, lastWorldAim, trackedSurfaceLocal));
    }
}
