package com.yourname.radaraddon.client;

import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.munitions.big_cannon.CannonMissileProjectile;
import com.yourname.radaraddon.munitions.big_cannon.GuidedShellProjectile;
import com.yourname.radaraddon.munitions.rocket.HeavyRocketProjectile;
import com.yourname.radaraddon.network.MissileChaseCamPacket;
import com.yourname.radaraddon.network.MissileManualSteerPacket;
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
import net.minecraft.world.entity.projectile.Projectile;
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
 * 导弹跟飞镜头：普通跟飞 + 吊舱 MITL 弹头前视遥控。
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

    private MissileChaseCamController() {}

    public static void registerClientEvents(FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(MissileChaseCamController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(MitlFpvEffects.class);
    }

    public static boolean isActive() {
        return active || noSignalTicks > 0;
    }
    public static boolean isThermalSeeker() {
        return active && noSignalTicks<=0 && targetId!=null
                && com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId)==1;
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
        if (slot == null) return;
        Entity live = MitlFlightRoster.findLive(slot);
        if (live != null) {
            enter(live, mitl);
            return;
        }
        enterFar(slot, mitl);
    }

    private static void enter(Entity missile, boolean mitl) {
        if (mc.player == null || mc.level == null || missile == null) return;
        MitlFlightRoster.noteSpawn(missile.getId(), missile.getUUID(), munitionLabel(missile), true);
        if ((active || noSignalTicks > 0) && targetId != null && targetId.equals(missile.getUUID())
                && noSignalTicks <= 0) {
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
            mc.player.setDeltaMovement(Vec3.ZERO);
        }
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
            mc.mouseHandler.releaseMouse();
        }
    }

    private static void bindTarget(int entityId, UUID uuid, @javax.annotation.Nullable Entity live,
                                   boolean mitl, boolean switching) {
        rememberView();
        EoMouseInput.BUFFER.clear(); EO_SLEW.clear(); eoFrameNanos = 0L;
        wasReturnDown = EoKeys.down(KeyBindings.HUD_EO);
        noSignalTicks = 0;
        hasServerPose = false;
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
        EoSeekerView view = uuid == null ? null : EO_VIEWS.get(uuid);
        eoZoom = eoSmoothZoom = view == null ? 1f : view.zoom();
        if (view != null && mitl) {
            camYaw = view.yaw(); camPitch = view.pitch();
            trackedShipId = view.trackedShip(); lastWorldAim = view.aim(); trackedSurfaceLocal = view.localSurface();
        }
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
        discardCamera();
        MitlFpvEffects.onSessionChanged(false);
        RadarAddonNetwork.sendToServer(new MissileChaseCamPacket(
                MissileChaseCamPacket.STOP, steerId >= 0 ? steerId : -1, camX, camY, camZ));
        if (wasMitl && steerId >= 0) {
            RadarAddonNetwork.sendToServer(MissileManualSteerPacket.clear(steerId));
        }
        if (wasMitl && steerUuid != null)
            com.yourname.radaraddon.client.eo.EoClientSession.television(steerUuid,
                    Vec3.directionFromRotation(camPitch, camYaw), true);
        if (mc.player != null) {
            mc.player.setYRot(returnYaw);
            mc.player.setXRot(returnPitch);
            mc.player.yRotO = returnYaw;
            mc.player.xRotO = returnPitch;
        }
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
                else exit();
            }
            return;
        }
        if (!active || noSignalTicks > 0) return;
        if (hasServerPose) {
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
        hdgPoseNs = System.nanoTime();
        lastSeekerBody = Vec3.directionFromRotation(serverPitch, serverYaw);
        if (pkt.entityId >= 0) {
            targetEntityId = pkt.entityId;
            if (targetId != null) {
                MitlFlightRoster.noteSpawn(pkt.entityId, targetId, statusLabel, false);
            }
        }
    }

    private static void beginNoSignal(String reason) {
        if (noSignalTicks > 0) return;
        // #region agent log
        AgentDebugLog.emit("M1", "MissileChaseCamController.beginNoSignal", "lost",
                "{\"reason\":\"" + reason + "\",\"eid\":" + targetEntityId
                        + ",\"hasPose\":" + hasServerPose + ",\"miss\":" + serverMissTicks + "}", true);
        // #endregion
        if (targetId != null) {
            MitlFlightRoster.noteGone(targetId);
        }
        noSignalTicks = NO_SIGNAL_TICKS;
        wasNoSignalLmb = true;
        active = true;
        mitlSteer = false;
        hasServerPose = false;
        sawLiveMissile = false;
        loadedGoneTicks = 0;
        if (targetEntityId >= 0) {
            RadarAddonNetwork.sendToServer(MissileManualSteerPacket.clear(targetEntityId));
        }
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
        if (e == null || !e.isAlive() || e.isRemoved()) return false;
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
            byte g = om.getPersistentData().getByte(
                    com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_GUIDE);
            return g == (byte) com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER.ordinal();
        }
        if (e instanceof CannonMissileProjectile) return true;
        if (e instanceof GuidedShellProjectile) return true;
        if (e instanceof HeavyRocketProjectile) return true;
        String n = e.getClass().getSimpleName().toLowerCase();
        if (n.contains("missile") || n.contains("rocket") || n.contains("guided")
                || n.contains("jdam") || n.contains("bomb") || n.contains("tanshe")
                || n.contains("cruise") || n.contains("agm") || n.contains("arm")
                || n.contains("penetrat") || n.contains("antitank")) {
            return e instanceof Projectile || n.contains("tanshe");
        }
        return false;
    }

    public static String munitionLabel(Entity e) {
        if (e instanceof CannonMissileProjectile) return "炮射导弹";
        if (e instanceof GuidedShellProjectile) return "制导炮弹";
        if (e instanceof HeavyRocketProjectile) return "重型火箭";
        return e.getName().getString();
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
            double fwd = Math.max(NOSE_FWD, missile.getBbWidth() * 0.85 + missile.getBbHeight() * 0.55);
            Vec3 cam = pos.add(body.scale(fwd)).add(0, NOSE_UP, 0);
            camX = cam.x;
            camY = cam.y;
            camZ = cam.z;
            // #region agent log
            double dx = cam.x - pos.x, dy = cam.y - pos.y, dz = cam.z - pos.z;
            AgentDebugLog.emit("M3", "MissileChaseCamController.updateChasePosition", "nose",
                    "{\"fwd\":" + String.format(java.util.Locale.ROOT, "%.2f", fwd)
                            + ",\"off\":" + String.format(java.util.Locale.ROOT, "%.2f", Math.sqrt(dx * dx + dy * dy + dz * dz))
                            + ",\"bbW\":" + String.format(java.util.Locale.ROOT, "%.2f", missile.getBbWidth())
                            + ",\"bbH\":" + String.format(java.util.Locale.ROOT, "%.2f", missile.getBbHeight())
                            + ",\"remain\":" + mitlRemainTicks + "}", false);
            // #endregion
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
        discardCamera();
        if (mc.level == null) return;
        cameraEntity = new PeriscopeCameraEntity(mc.level);
        cameraEntity.setId(LOCAL_CAM_ID);
        cameraEntity.snapTo(new Vec3(camX, camY, camZ), camYaw, camPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCamera() {
        if (!active && noSignalTicks <= 0) return;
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
        boolean hadView = active || noSignalTicks > 0;
        active = mitlSteer = sessionMitl = resumeLaserPod = hasServerPose = false;
        noSignalTicks = 0;
        targetId = null;
        targetEntityId = -1;
        trackedShipId = 0L;
        trackedSurfaceLocal = lastWorldAim = null;
        EO_VIEWS.clear();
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

        if (mc.screen != null && !mitlSteer) {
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
                while (KeyBindings.MOCAP_MARK.consumeClick()) {}
                KeyBindings.MOCAP_MARK.setDown(false);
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
            loadedGoneTicks = 0;
            lastSpeedKmh = missile.getDeltaMovement().length() * 20.0 * 3.6;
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
                snapToMissile(missile);
                if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
            }
        } else if (hasServerPose) {
            // 远距：客户端仿真距离外没有实体是正常的，用服务端位姿维持镜头。
            // 真销毁只信 pkt_dead / notifyDestroyed，不要因为「本机见过实体」或「区块已加载」立刻无信号。
            serverMissTicks = 0;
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
        updateCamera();

        heartbeatTicks++;
        // 服务端 MissileChaseChunkSupport.STALE_TICKS=160 才卸票；心跳只续命（位姿走服务端回推），5 tick 足够
        if (heartbeatTicks >= 5) {
            heartbeatTicks = 0;
            int eid = targetEntityId;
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
        } else {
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
        // #region agent log
        AgentDebugLog.emit("H", "MissileChaseCamController.tickSeekerAim", "boxSteer",
                "{\"alt\":" + boxAltHeld + ",\"trk\":" + trackedShipId
                        + ",\"bx\":" + (int) boxPx + ",\"by\":" + (int) boxPy
                        + ",\"lookDot\":" + String.format(java.util.Locale.ROOT, "%.3f", lookDot)
                        + ",\"world\":" + (lastWorldAim != null)
                        + ",\"hx\":" + (hdgNow == null ? -1 : hdgNow[0])
                        + ",\"hy\":" + (hdgNow == null ? -1 : hdgNow[1])
                        + ",\"syaw\":" + String.format(java.util.Locale.ROOT, "%.1f", serverYaw)
                        + ",\"cyaw\":" + String.format(java.util.Locale.ROOT, "%.1f", camYaw)
                        + ",\"pose\":" + hasServerPose + "}", true);
        // #endregion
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
            // #region agent log
            AgentDebugLog.emit("G", "MissileChaseCamController.tickSeekerFKey", "trk",
                    "{\"hit\":" + LaserPodTrackClient.primaryId() + ",\"now\":" + trackedShipId + "}", true);
            // #endregion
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
            trackedShipId = 0L;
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

    private static void sendSeekerAim(Vec3 aim) {
        int mode = com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId);
        if (mode == 3 || mode < 0) {
            com.yourname.radaraddon.client.eo.EoClientSession.television(targetId, aim, false);
        }
        if (mode < 0 && targetEntityId >= 0) {
            RadarAddonNetwork.sendToServer(MissileManualSteerPacket.aim(targetEntityId, aim.x, aim.y, aim.z));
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
        // #region agent log
        AgentDebugLog.emit("F", "MissileChaseCamController.clampMitlLookToHemisphere", "fovClamp",
                "{\"ang\":" + String.format(java.util.Locale.ROOT, "%.1f", Math.toDegrees(Math.acos(Mth.clamp(dot, -1, 1))))
                        + ",\"half\":" + SEEKER_HALF_FOV_DEG
                        + ",\"yaw\":" + String.format(java.util.Locale.ROOT, "%.1f", camYaw)
                        + ",\"pit\":" + String.format(java.util.Locale.ROOT, "%.1f", camPitch) + "}", true);
        // #endregion
    }

    private static float wrapCamYaw(float yaw) {
        while (yaw > 180f) yaw -= 360f;
        while (yaw < -180f) yaw += 360f;
        return yaw;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active && noSignalTicks <= 0) return;
        event.setYaw(camYaw);
        event.setPitch(camPitch);
        trySetPositionVS(event.getCamera(), new Vec3(camX, camY, camZ));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!active && noSignalTicks <= 0) return;
        event.setFOV(event.getFOV() * eoSmoothZoom);
        lastFovDeg = event.getFOV();
        LaserPodTrackClient.noteFov(lastFovDeg);
        com.yourname.radaraddon.client.hmd.HudWorldProjector.noteWorldFov(lastFovDeg);
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            Method m = camera.getClass().getMethod("setPositionVS", Vec3.class);
            m.invoke(camera, tip);
            return;
        } catch (Throwable ignored) {}
        try {
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
        } catch (Throwable ignored) {}
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if ((!active && noSignalTicks <= 0) || event.getEntity() != mc.player) return;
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

        String title = "导弹跟飞  " + statusLabel;
        int tw = mc.font.width(title);
        g.fill(w / 2 - tw / 2 - 6, 6, w / 2 + tw / 2 + 6, 20, 0x99061018);
        g.drawString(mc.font, title, w / 2 - tw / 2, 9, 0xFF00E8FF, false);
        String hint = MitlFlightRoster.size() > 1 ? "滚轮 / [ ] / V 切弹   ESC 退出" : "ESC 退出";
        int hw = mc.font.width(hint);
        g.drawString(mc.font, hint, w / 2 - hw / 2, 24, 0xFF8899AA, false);
        if (MitlFlightRoster.size() > 0) {
            MitlFlightRoster.drawStrip(g, mc.font, 8, 36, 0xFF00E8FF, 0xFF667788, targetId);
        }
    }

    private static void drawSeekerHud(GuiGraphics g, int w, int h, float partialTick) {
        int cx = w / 2;
        int cy = h / 2;
        int col = 0xE8F0F0F0;

        // 轻暗角（shader 已有 vignette，这里只压 HUD 可读区）
        g.fill(0, 0, w, 22, 0x66000000);
        g.fill(0, h - 52, w, h, 0x66000000);

        // 中心：视角只留小十字。巡航/AGM 的瞄准框与弹头指向分开画。
        if (!seekerHemisphere) {
            int inn = 10;
            g.fill(cx - inn, cy - inn, cx - inn + 7, cy - inn + 1, col);
            g.fill(cx - inn, cy - inn, cx - inn + 1, cy - inn + 7, col);
            g.fill(cx + inn - 7, cy - inn, cx + inn, cy - inn + 1, col);
            g.fill(cx + inn - 1, cy - inn, cx + inn, cy - inn + 7, col);
            g.fill(cx - inn, cy + inn - 1, cx - inn + 7, cy + inn, col);
            g.fill(cx - inn, cy + inn - 7, cx - inn + 1, cy + inn, col);
            g.fill(cx + inn - 7, cy + inn - 1, cx + inn, cy + inn, col);
            g.fill(cx + inn - 1, cy + inn - 7, cx + inn, cy + inn, col);
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0x88F0F0F0);

        if (seekerHemisphere) {
            ensureBoxCentered();
            int[] hdg = headingScreen(partialTick);
            if (hdg != null) {
                int hx = Mth.clamp(hdg[0], 14, w - 15);
                int hy = Mth.clamp(hdg[1], 14, h - 15);
                drawHeadingStub(g, cx, cy, hx, hy, 0xA88CFFC2);
                drawDiamondGate(g, hx, hy, 11, 0xE88CFFC2);
            }
            int gx = (int) Math.round(boxPx);
            int gy = (int) Math.round(boxPy);
            int bc = trackedShipId != 0L ? 0xE8FFE080 : (boxAltHeld ? 0xE8FFFFFF : 0xE8FFD090);
            drawCornerBox(g, gx, gy, 13, 8, bc);
            g.fill(gx - 1, gy - 1, gx + 2, gy + 2, bc);
        }

        float frac = Mth.clamp(mitlRemainTicks / (float) MITL_MAX_TICKS, 0f, 1f);
        int sec = Math.max(0, mitlElapsedTicks / 20);
        String timer = String.format("fly mn   %02d:%02d", sec / 60, sec % 60);
        g.drawString(mc.font, timer, 8, 6, col, false);

        // 右上：信号格 + LQ
        int lq = Mth.clamp(Math.round(frac * 99f), 0, 99);
        drawSignalBars(g, w - 78, 6, frac, col);
        g.drawString(mc.font, String.format("%02d", lq), w - 42, 6, col, false);
        g.drawString(mc.font, "LQ " + Math.max(1, Math.round(frac * 9)) + ":100", w - 78, 16, col, false);

        if (MitlFlightRoster.size() > 0) {
            MitlFlightRoster.drawStrip(g, mc.font, w / 2 - 52, 4, 0xE8F0F0F0, 0x88AABBCC, targetId);
        }
        if (!aimArmed && MitlFlightRoster.size() > 1) {
            String hold = "未接管  ·  Alt 拖框或转视角";
            int hw = mc.font.width(hold);
            g.drawString(mc.font, hold, w / 2 - hw / 2, 28, 0xE8FFE080, false);
        }

        // 左下：双电池（总包 + 单芯）取代读条
        int bx = 8;
        int by = h - 44;
        drawBattery(g, bx, by, 28, 12, frac, col);
        drawBattery(g, bx + 34, by, 22, 10, Mth.clamp(frac * 1.05f, 0f, 1f), col);
        String packV = String.format("%.1f v", 12.4 + 4.4 * frac);
        String cellV = String.format("%.2f v", 3.50 + 0.70 * frac);
        g.drawString(mc.font, packV, bx, by + 14, col, false);
        g.drawString(mc.font, cellV, bx + 34, by + 14, col, false);
        int opticalMode = com.yourname.radaraddon.client.eo.EoClientSession.flightMode(targetId);
        String authority = opticalMode == 3 ? "电视遥控" : opticalMode >= 0 ? "只读在途视图" : "旧弹遥控兼容";
        g.drawString(mc.font, authority, bx, by + 26, col, false);
        if (seekerHemisphere) {
            String keys = "F跟踪 G解除 滚轮变焦 [ ]切弹 V返回";
            g.drawString(mc.font, keys, bx + 110, by + 26, 0xA8F0F0F0, false);
        }
        LaserPodTrackClient.drawHudBoxes(g);

        // 右下：速度 + 高度
        String spd = String.format("%d km/h", Math.max(0, (int) Math.round(lastSpeedKmh)));
        String alt = String.format("ALT %d m", (int) Math.round(lastAltM));
        int sw = mc.font.width(spd);
        g.fill(w - sw - 28, h - 28, w - sw - 16, h - 16, col);
        g.fill(w - sw - 22, h - 32, w - sw - 20, h - 12, col);
        g.drawString(mc.font, spd, w - sw - 12, h - 28, col, false);
        g.drawString(mc.font, alt, w - mc.font.width(alt) - 12, h - 16, col, false);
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

    private static void drawHeadingStub(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = x1 - x0;
        int dy = y1 - y0;
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        if (steps > 48) steps = 48;
        for (int i = 4; i < steps; i += 2) {
            int x = x0 + dx * i / steps;
            int y = y0 + dy * i / steps;
            g.fill(x, y, x + 1, y + 1, col);
        }
    }

    private static void drawCornerBox(GuiGraphics g, int x, int y, int s, int arm, int col) {
        g.fill(x - s, y - s, x - s + arm, y - s + 1, col);
        g.fill(x - s, y - s, x - s + 1, y - s + arm, col);
        g.fill(x + s - arm + 1, y - s, x + s + 1, y - s + 1, col);
        g.fill(x + s, y - s, x + s + 1, y - s + arm, col);
        g.fill(x - s, y + s, x - s + arm, y + s + 1, col);
        g.fill(x - s, y + s - arm + 1, x - s + 1, y + s + 1, col);
        g.fill(x + s - arm + 1, y + s, x + s + 1, y + s + 1, col);
        g.fill(x + s, y + s - arm + 1, x + s + 1, y + s + 1, col);
    }

    private static void drawDiamondGate(GuiGraphics g, int x, int y, int s, int col) {
        g.fill(x - 1, y - s, x + 2, y - s + 2, col);
        g.fill(x - 1, y + s - 1, x + 2, y + s + 1, col);
        g.fill(x - s, y - 1, x - s + 2, y + 2, col);
        g.fill(x + s - 1, y - 1, x + s + 1, y + 2, col);
        g.fill(x - s + 2, y - s + 2, x - s + 5, y - s + 3, col);
        g.fill(x + s - 4, y - s + 2, x + s - 1, y - s + 3, col);
        g.fill(x - s + 2, y + s - 2, x - s + 5, y + s - 1, col);
        g.fill(x + s - 4, y + s - 2, x + s - 1, y + s - 1, col);
        g.fill(x - 1, y - 1, x + 2, y + 2, col);
    }

    private static void drawSignalBars(GuiGraphics g, int x, int y, float frac, int col) {
        int n = 5;
        int lit = Mth.clamp((int) Math.ceil(frac * n), 0, n);
        for (int i = 0; i < n; i++) {
            int bh = 3 + i * 2;
            int px = x + i * 4;
            int py = y + (12 - bh);
            int c = i < lit ? col : 0x66FFFFFF;
            g.fill(px, py, px + 3, y + 12, c);
        }
    }

    private static void drawBattery(GuiGraphics g, int x, int y, int bw, int bh, float frac, int col) {
        g.fill(x, y, x + bw, y + 1, col);
        g.fill(x, y + bh - 1, x + bw, y + bh, col);
        g.fill(x, y, x + 1, y + bh, col);
        g.fill(x + bw - 1, y, x + bw, y + bh, col);
        g.fill(x + bw, y + 3, x + bw + 2, y + bh - 3, col);
        int inner = Math.max(0, Math.round((bw - 4) * Mth.clamp(frac, 0f, 1f)));
        if (inner > 0) {
            int fillCol = frac > 0.22f ? col : 0xE8FF5555;
            g.fill(x + 2, y + 2, x + 2 + inner, y + bh - 2, fillCol);
        }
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
        eoZoom = Mth.clamp((float) (eoZoom * Math.exp(-event.getScrollDelta() * 0.22)), 0.05f, 1f);
    }

    private static void rememberView() {
        if (targetId == null || !active) return;
        if (EO_VIEWS.size() >= 64 && !EO_VIEWS.containsKey(targetId)) EO_VIEWS.remove(EO_VIEWS.keySet().iterator().next());
        EO_VIEWS.put(targetId, new EoSeekerView(camYaw, camPitch, eoZoom, trackedShipId, lastWorldAim, trackedSurfaceLocal));
    }
}
