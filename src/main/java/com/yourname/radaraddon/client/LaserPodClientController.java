package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.debug.AgentDebugLog;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanLoadEdge;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
import com.yourname.radaraddon.network.LaserPodAimPacket;
import com.yourname.radaraddon.network.LaserPodFirePacket;
import com.yourname.radaraddon.network.LaserPodLasePacket;
import com.yourname.radaraddon.network.LaserPodLockPacket;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.WingmanStrikeLockPacket;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

/**
 * 激光吊舱 EO：独立镜头 + VS tip 钉死；世界朝向稳像（机体动瞄准不跟晃）。
 * 玩家本体留在座位。
 */
@OnlyIn(Dist.CLIENT)
public final class LaserPodClientController {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int LOCAL_ENTITY_ID = -880022;
    /** 更强变焦：约 20× */
    private static final float MIN_FOV = 0.05f;
    private static final float MAX_FOV = 1.0f;

    public static boolean isActive = false;
    public static BlockPos activePodPos = null;
    public static int wingmanEntityId = 0;
    public static BlockPos wingmanLocalPod = null;
    public static WingmanPodProfile clientProfile = WingmanPodProfile.CRUISE;

    private static PeriscopeCameraEntity cameraEntity = null;
    /** 相对吊舱 FACING 的偏移（同步服务端 / 万向节限位） */
    private static float yawOffset = 0f;
    private static float pitchOffset = 35f;
    /**
     * STAB 落点稳像：开=准星钉住世界固定点（载具移动时镜头回看该点）；
     * 关=BODY 机体系（跟机头走）。
     */
    private static boolean stabEnabled = true;
    private static boolean mouseSlewing = false;
    private static boolean needsStabRecapture = false;
    private static int stabIdleFrames = 0;
    /** 本帧鼠标增量。先钉住落点，再叠到视线，避免松手空窗。 */
    private static float pendingStabYaw;
    private static float pendingStabPitch;
    private static Vec3 stabPoint = Vec3.ZERO;
    private static boolean stabPointValid = false;
    private static int stabLogCooldown = 0;
    private static Vec3 lastLoggedLook = Vec3.ZERO;
    /**
     * 世界空间瞄准方向（单位向量）。
     */
    private static Vec3 worldLookDir = new Vec3(0, -0.57, 0.82);
    /** 光电鼠标灵敏度倍率（Ctrl+滚轮），进舱保留。 */
    private static float slewSensMul = 1.0f;
    private static final float SLEW_SENS_MIN = 0.20f;
    private static final float SLEW_SENS_MAX = 3.00f;
    private static float targetFovMul = 0.28f;
    private static float smoothFovMul = 1.0f;
    private static float lookYaw = 0f;
    private static float lookPitch = 0f;
    private static Vec3 tipPos = Vec3.ZERO;
    private static Vec3 tipPosStable = Vec3.ZERO;
    private static Vec3 lookDir = new Vec3(0, 0, 1);
    private static boolean stabInit = false;
    private static int enterStabBoostTicks = 0;

    private static long lockedShipId = 0L;
    private static boolean lasing = false;
    private static double aimRange = 0;
    private static Vec3 aimPoint = Vec3.ZERO;

    private static int selectedRack = 0;
    private static java.util.List<LaserPodRackEntry> rackSlots = java.util.List.of();

    private static float bodyYaw, bodyPitch;
    private static boolean hasBodyLook = false;
    private static int syncCooldown = 0;
    private static int exitGuardTicks = 0;
    /** 退出后几 tick 强制镜头回到玩家，避免卡在已丢弃的光电相机上点不到站台。 */
    private static int cameraRestoreTicks = 0;
    private static int edgeGraceTicks = 0;
    private static BlockState lastWingmanState = null;
    private static Vec3 lastWingmanMount = Vec3.ZERO;
    private static float lastWingmanBaseYaw = 0f;
    private static float lastWingmanBasePitch = 0f;
    /** 进舱后短暂绝对禁火 */
    private static int fireSuppressTicks = 0;
    /** 进舱后必须先松过一次左键，才允许开火（防 GUI 点击穿透） */
    private static boolean fireGateOpen = false;
    private static boolean wasEscDown = false;
    private static boolean wasFDown = false;
    private static boolean wasLaseKeyDown = false;
    private static boolean wasGDown = false;
    private static boolean wasTDown = false;
    private static boolean wasNDown = false;
    private static boolean wasVDown = false;
    private static boolean wasHDown = false;
    private static boolean wasJDown = false;
    private static boolean wasKDown = false;
    private static boolean wasUDown = false;
    private static boolean wasYDown = false;
    private static boolean wasBDown = false;
    private static boolean wasMDown = false;
    private static boolean wasCDown = false;
    private static boolean wasBracketL = false;
    private static boolean wasBracketR = false;
    /** CCD=false / FLIR=true，仅本机吊舱镜头 */
    private static boolean flirMode = false;
    private static boolean wasLmbDown = false;
    private static boolean wasSpaceDown = false;
    private static final boolean[] wasDigitDown = new boolean[9];
    private static int frozenHotbarSlot = 0;
    private static String feedbackMsg = "";
    private static long feedbackUntilMs = 0;
    private static int lastPodMunitionId = -1;
    private static java.util.UUID lastPodMunitionUuid = null;
    /** 从 FCR/雷达 GUI 进镜：WSO 会话，冻结机动。右键吊舱=飞行员，保留驾驶键。 */
    private static boolean pendingWsoSession = false;
    private static boolean wsoSession = false;
    private static double lastFovDeg = 70.0;

    private LaserPodClientController() {}

    public static void registerClientEvents(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LaserPodClientController.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LaserPodHudRenderer.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LaserPodFlirEffects.class);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LaserPodLockOutlineRenderer.class);
    }

    public static boolean isActive() { return isActive; }
    public static boolean isFlirMode() { return flirMode; }
    public static long getLockedShipId() { return lockedShipId; }
    public static boolean isLasing() { return lasing; }
    public static double getAimRange() { return aimRange; }
    public static float getZoomDisplay() { return smoothFovMul; }
    public static BlockPos getActivePos() { return activePodPos; }
    public static Vec3 getTipPos() { return tipPos; }
    public static Vec3 getAimPoint() { return aimPoint; }
    public static float getLookYaw() { return lookYaw; }
    public static float getLookPitch() { return lookPitch; }
    public static float getYawOffset() { return yawOffset; }
    public static float getPitchOffset() { return pitchOffset; }
    public static float getTargetFovMul() { return targetFovMul; }
    public static boolean isStabEnabled() { return stabEnabled; }
    public static int getSelectedRack() { return selectedRack; }
    public static java.util.List<LaserPodRackEntry> getRackSlots() { return rackSlots; }
    public static String getModeName() { return EoOptics.modeName(lasing, lockedShipId); }
    public static boolean isWsoSession() { return wsoSession; }
    public static Vec3 getLookDir() { return lookDir; }
    public static double getLastFovDeg() { return lastFovDeg; }

    /** 识别完成后把该舰设为吊舱主锁（看向舰心，避免锥外落空）。 */
    public static void commitLock(long shipId) {
        if (activePodPos == null || mc.level == null || shipId == 0L) return;
        Vec3 from = tipPos != null && tipPos.lengthSqr() > 1 ? tipPos : lookDir;
        Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
        Vec3 pos = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
        Vec3 look = lookDir;
        if (pos != null && from != null) {
            Vec3 d = pos.subtract(from);
            if (d.lengthSqr() > 1.0e-8) look = d.normalize();
        }
        RadarAddonNetwork.sendToServer(new LaserPodLockPacket(
                activePodPos, false, look.x, look.y, look.z, shipId));
    }

    public static void commitUnlock() {
        if (activePodPos == null) return;
        RadarAddonNetwork.sendToServer(new LaserPodLockPacket(activePodPos, true, 0, 0, 0));
        lockedShipId = 0L;
    }

    public static void onRackSync(int selected, java.util.List<LaserPodRackEntry> slots) {
        selectedRack = selected;
        rackSlots = slots != null ? slots : java.util.List.of();
    }

    public static void onFeedback(String msg) {
        feedbackMsg = msg == null ? "" : msg;
        feedbackUntilMs = System.currentTimeMillis() + 2500;
    }

    public static void onMunitionSpawn(int entityId, java.util.UUID uuid) {
        if (uuid != null && entityId < 0) {
            MitlFlightRoster.noteGone(uuid);
            return;
        }
        if (mc.level != null && entityId >= 0) {
            Entity spawned = mc.level.getEntity(entityId);
            if (spawned instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
                byte g = om.getPersistentData().getByte(
                        com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_GUIDE);
                if (g != (byte) com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER.ordinal()) {
                    return;
                }
            }
        }
        lastPodMunitionId = entityId;
        lastPodMunitionUuid = uuid;
        MitlFlightRoster.noteSpawn(entityId, uuid, null, true);
        int n = MitlFlightRoster.size();
        onFeedback("§a弹药已出 · 在途" + n + "枚 · V弹头  [ ]切弹");
    }

    /** MITL 退出追弹后重新挂上吊舱 EO 相机。 */
    public static void reattachAfterSeeker() {
        if (!isActive || mc.player == null || mc.level == null) return;
        if (hasBodyLook) {
            mc.player.setYRot(bodyYaw);
            mc.player.setXRot(bodyPitch);
            mc.player.yRotO = bodyYaw;
            mc.player.xRotO = bodyPitch;
        }
        spawnCamera();
        if (mc.mouseHandler != null) mc.mouseHandler.grabMouse();
        onFeedback("§7已回吊舱 EO");
    }

    /** 无信号左键回舱：必须先松手，避免同一下开火。 */
    public static void holdFireUntilClickRelease() {
        fireGateOpen = false;
        fireSuppressTicks = Math.max(fireSuppressTicks, 24);
        wasLmbDown = true;
        wasSpaceDown = true;
        fireBlockedUntilMs = Math.max(fireBlockedUntilMs, System.currentTimeMillis() + 450);
    }

    /** MITL 进弹头前：会话保留，鼠标走原版 delta。 */
    public static void yieldCursorToSeeker() {
        // no-op：不再安装 GLFW 光标钩
    }

    public static String getFeedback() {
        if (System.currentTimeMillis() > feedbackUntilMs) return "";
        return feedbackMsg;
    }

    private static void tryEnterSeeker() {
        if (mc.level == null || mc.player == null) return;
        MitlFlightRoster.harvestLocal();
        MitlFlightRoster.prune();
        MitlFlightSlot slot = MitlFlightRoster.selectedSlot();
        if (slot == null && lastPodMunitionUuid != null) {
            MitlFlightRoster.noteSpawn(lastPodMunitionId, lastPodMunitionUuid, null, true);
            slot = MitlFlightRoster.selectedSlot();
        }
        if (slot != null) {
            MissileChaseCamController.enterSlot(slot, true);
            return;
        }
        Entity target = MissileChaseCamController.pickMissile();
        if (target == null) {
            onFeedback("§e附近无可控弹药");
            return;
        }
        MissileChaseCamController.enterMitl(target);
    }

    private static void announceRosterPick(MitlFlightSlot slot) {
        int n = MitlFlightRoster.size();
        if (slot == null || n <= 0) {
            onFeedback("§e没有在途弹药");
            return;
        }
        onFeedback("§a在途 " + (MitlFlightRoster.selectedIndex() + 1) + "/" + n
                + "  " + slot.label + "  ·  V 进入弹头");
    }

    private static long lastFireRequestMs = 0;
    /** 进舱后绝对禁火截止时间（墙钟） */
    private static long fireBlockedUntilMs = 0;

    private static void requestFire() {
        if (activePodPos == null) return;
        if (wingmanEntityId != 0 && clientProfile == WingmanPodProfile.CRUISE) {
            clientProfile = WingmanPodProfile.STRIKE;
            if (activePodPos != null) {
                RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                        activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.POD_PROFILE,
                        WingmanPodProfile.STRIKE.ordinal()));
            }
        }
        if (!fireGateOpen || fireSuppressTicks > 0) return;
        long now = System.currentTimeMillis();
        if (now < fireBlockedUntilMs) return;
        if (now - lastFireRequestMs < 250) return;
        lastFireRequestMs = now;
        RadarAddonNetwork.sendToServer(new LaserPodFirePacket(activePodPos));
        onFeedback("§7发射指令已发送…");
    }

    private static void sendWingmanMode(com.yourname.radaraddon.wingman.WingmanMode mode) {
        if (activePodPos == null || mode == null) return;
        RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.MODE, mode.ordinal()));
        onFeedback("§a僚机 " + mode.labelZh());
    }

    private static boolean wingmanAtLoadEdge() {
        if (mc.player == null || mc.level == null) return false;
        Vec3 player = WingmanEoChunkAnchor.compileOrigin();
        Vec3 air = null;
        Entity e = mc.level.getEntity(wingmanEntityId);
        if (e != null) air = WingmanLoadEdge.worldOf(e);
        if (air == null && lastWingmanMount != null && lastWingmanMount.lengthSqr() > 1.0) {
            air = lastWingmanMount;
        }
        if (air == null && tipPos != null && tipPos.lengthSqr() > 1.0) air = tipPos;
        return WingmanLoadEdge.atViewEdge(player, air, mc.options.renderDistance().get());
    }

    /** 雷达 GUI 点「吊舱 EO」时立刻调用，比进舱包更早锁开火。 */
    public static void cancelArmedEnter() {
        pendingWsoSession = false;
    }

    public static void armEnterFromGui() {
        fireGateOpen = false;
        fireSuppressTicks = 60;
        wasLmbDown = true;
        wasSpaceDown = true;
        fireBlockedUntilMs = System.currentTimeMillis() + 3000;
        pendingWsoSession = true;
    }

    public static void enter(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                             long lock, boolean lase) {
        enter(pos, faceX, faceZ, zoom, yaw, pitch, lock, lase, 0, BlockPos.ZERO);
    }

    public static void enter(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                             long lock, boolean lase, int wingmanId, BlockPos localPod) {
        if (mc.player == null || mc.level == null) return;
        if (exitGuardTicks > 0) return;
        if (PeriscopeClientController.isActive) PeriscopeClientController.exitPeriscopeMode();
        if (MissileChaseCamController.isActive()) MissileChaseCamController.exit();

        isActive = true;
        activePodPos = pos.immutable();
        wingmanEntityId = wingmanId;
        wingmanLocalPod = (localPod != null && !localPod.equals(BlockPos.ZERO)) ? localPod.immutable() : null;
        clientProfile = WingmanPodProfile.byOrdinal(WingmanHudClient.profileOrd);
        yawOffset = yaw;
        pitchOffset = pitch;
        targetFovMul = Mth.clamp(zoom > 0.01f ? zoom : 0.28f, MIN_FOV, MAX_FOV);
        smoothFovMul = 1.0f;
        lockedShipId = lock;
        lasing = lase;
        LaserPodTrackClient.clear();
        if (lock != 0L) LaserPodTrackClient.noteServerLock(lock);
        stabInit = false;
        // 僚机默认 BODY：STAB 会钉世界点，飞机飞走镜头还在回看，像跟不上机。
        boolean onWingman = wingmanId != 0;
        enterStabBoostTicks = onWingman ? 0 : 12;
        stabEnabled = !onWingman;
        mouseSlewing = false;
        needsStabRecapture = stabEnabled;
        stabIdleFrames = 0;
        stabPointValid = false;
        stabLogCooldown = 0;
        bodyYaw = mc.player.getYRot();
        bodyPitch = mc.player.getXRot();
        hasBodyLook = true;
        wsoSession = pendingWsoSession;
        pendingWsoSession = false;

        float[] base = computeShipBaseAngles();
        yawOffset = Mth.clamp(yawOffset, -LaserTargetingPodBlockEntity.MAX_YAW, LaserTargetingPodBlockEntity.MAX_YAW);
        pitchOffset = Mth.clamp(pitchOffset,
                LaserTargetingPodBlockEntity.MIN_PITCH, LaserTargetingPodBlockEntity.MAX_PITCH);
        worldLookDir = dirFromYawPitch(wrapYaw(base[0] + yawOffset),
                Mth.clamp(base[1] + pitchOffset, -89.5f, 89.5f));
        lastLoggedLook = worldLookDir;

        refreshPose();
        spawnCamera();
        RadarAddonMod.LOGGER.debug("[LaserPod STAB] enter STAB={} look=({} {} {}) wso={}",
                stabEnabled, fmt(worldLookDir.x), fmt(worldLookDir.y), fmt(worldLookDir.z), wsoSession);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        mc.player.getPersistentData().putBoolean("laser_pod_mode", true);
        frozenHotbarSlot = mc.player.getInventory().selected;
        feedbackMsg = "";
        feedbackUntilMs = 0;
        fireGateOpen = false;
        wasLmbDown = true;
        wasSpaceDown = true;
        if (onWingman) {
            fireSuppressTicks = 8;
            fireBlockedUntilMs = System.currentTimeMillis() + 400;
        } else {
            fireSuppressTicks = Math.max(fireSuppressTicks, 60);
            fireBlockedUntilMs = Math.max(fireBlockedUntilMs, System.currentTimeMillis() + 2500);
        }
        flirMode = false;
        wasNDown = false;
        edgeGraceTicks = 40;
        LaserPodFlirEffects.onFlirChanged(false);
        if (mc.mouseHandler != null) mc.mouseHandler.grabMouse();
    }

    public static void exit() {
        if (!isActive) return;
        if (activePodPos != null && mc.getConnection() != null) {
            RadarAddonNetwork.sendToServer(new LaserPodAimPacket(activePodPos, yawOffset, pitchOffset, targetFovMul));
            RadarAddonNetwork.sendToServer(new ExitLaserPodPacket(activePodPos));
        }
        finishExit();
    }

    public static void forceExitFromServer() {
        if (!isActive) return;
        finishExit();
    }

    private static void finishExit() {
        isActive = false;
        activePodPos = null;
        wingmanEntityId = 0;
        wingmanLocalPod = null;
        lastWingmanState = null;
        lastWingmanMount = Vec3.ZERO;
        exitGuardTicks = 10;
        cameraRestoreTicks = 25;
        fireSuppressTicks = 0;
        edgeGraceTicks = 0;
        fireGateOpen = false;
        stabInit = false;
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
            mc.player.getPersistentData().putBoolean("laser_pod_mode", false);
            if (hasBodyLook) {
                mc.player.setYRot(bodyYaw);
                mc.player.setXRot(bodyPitch);
            }
        }
        mouseSlewing = false;
        stabIdleFrames = 0;
        pendingStabYaw = 0f;
        pendingStabPitch = 0f;
        needsStabRecapture = false;
        hasBodyLook = false;
        wasEscDown = wasFDown = wasLaseKeyDown = wasGDown = wasTDown = wasNDown = wasVDown = wasLmbDown = wasSpaceDown = false;
        wasHDown = wasJDown = wasKDown = wasUDown = wasYDown = wasBDown = wasMDown = wasCDown = false;
        java.util.Arrays.fill(wasDigitDown, false);
        rackSlots = java.util.List.of();
        selectedRack = 0;
        feedbackMsg = "";
        lastPodMunitionId = -1;
        lastPodMunitionUuid = null;
        wsoSession = false;
        pendingWsoSession = false;
        LaserPodTrackClient.clear();
        if (flirMode) {
            flirMode = false;
            LaserPodFlirEffects.onFlirChanged(false);
        }
        restoreVanillaMouse();
    }

    /** 强制把 GLFW 光标回调交回原版 MouseHandler，避免嵌套钩子丢原回调导致视角锁死。 */
    public static void restoreVanillaMouse() {
        if (mc.getWindow() == null || mc.mouseHandler == null) return;
        try {
            mc.mouseHandler.setup(mc.getWindow().getWindow());
        } catch (Throwable ignored) {}
        if (mc.screen == null) {
            mc.mouseHandler.grabMouse();
        }
    }

    public static void onSync(float yaw, float pitch, float zoom, long lock, boolean lase,
                              double ax, double ay, double az, double range) {
        if (!isActive) return;
        // 变焦由客户端权威：服务端回推的旧 zoom 会和滚轮打架，造成 1x↔2x 来回跳
        lasing = lase;
        if (LaserPodTrackClient.acceptServerLock(lock)) {
            lockedShipId = lock;
            if (lock != 0L) LaserPodTrackClient.noteServerLock(lock);
        } else {
            AgentDebugLog.info("EO", "LaserPodClientController.onSync", "staleLock",
                    "{\"srv\":" + lock + ",\"local\":" + lockedShipId + "}");
        }
        aimPoint = new Vec3(ax, ay, az);
        aimRange = range;
    }

    /** 用原版 MouseHandler 转出的玩家朝向差拨杆，不再 hook GLFW 光标。 */
    private static void stealMouseLook() {
        if (!isActive || mc.player == null || !hasBodyLook) return;
        if (MissileChaseCamController.isActive()) return;
        float nowYaw = mc.player.getYRot();
        float nowPitch = mc.player.getXRot();
        float dYaw = wrapYaw(nowYaw - bodyYaw);
        float dPitch = nowPitch - bodyPitch;
        mc.player.setYRot(bodyYaw);
        mc.player.setXRot(bodyPitch);
        mc.player.yRotO = bodyYaw;
        mc.player.xRotO = bodyPitch;
        if (Math.abs(dYaw) + Math.abs(dPitch) < 0.05f) return;
        // 坐垫/传送跳变不要甩万向节
        if (Math.abs(dYaw) > 20f || Math.abs(dPitch) > 20f) return;
        dYaw *= slewSensMul;
        dPitch *= slewSensMul;
        if (stabEnabled) {
            pendingStabYaw += dYaw;
            pendingStabPitch += dPitch;
        } else {
            yawOffset = Mth.clamp(yawOffset + dYaw,
                    -LaserTargetingPodBlockEntity.MAX_YAW, LaserTargetingPodBlockEntity.MAX_YAW);
            pitchOffset = Mth.clamp(pitchOffset + dPitch,
                    LaserTargetingPodBlockEntity.MIN_PITCH, LaserTargetingPodBlockEntity.MAX_PITCH);
        }
    }

    private static void spawnCamera() {
        if (mc.level == null || !(mc.level instanceof ClientLevel)) return;
        ClientLevel cl = (ClientLevel) mc.level;
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        cameraEntity = new PeriscopeCameraEntity(cl);
        cameraEntity.setId(LOCAL_ENTITY_ID);
        cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCameraEntity() {
        if (cameraEntity == null) {
            spawnCamera();
            return;
        }
        cameraEntity.snapTo(tipPos, lookYaw, lookPitch);
        if (mc.getCameraEntity() != cameraEntity) {
            mc.setCameraEntity(cameraEntity);
        }
        if (mc.player != null && mc.player.isPassenger()) {
            mc.setCameraEntity(cameraEntity);
        }
    }

    /** Camera.setup 之后把主镜头钉回吊舱尖端，避免跟玩家实体。 */
    public static void forceCameraToPod(net.minecraft.client.Camera camera) {
        if (!isActive || camera == null) return;
        if (MissileChaseCamController.isActive()) return;
        if (tipPos == null || tipPos.lengthSqr() < 1.0) return;
        trySetPositionVS(camera, tipPos);
    }

    private static float posePartial() {
        return Mth.clamp(mc.getFrameTime(), 0f, 1f);
    }

    /** @return [baseYaw, basePitch] 吊舱 FACING 的世界朝向 */
    private static float[] computeShipBaseAngles() {
        return computeShipBaseAngles(posePartial());
    }

    private static float[] computeShipBaseAngles(float partialTick) {
        float[] out = new float[]{0f, 0f};
        if (activePodPos == null || mc.level == null) return out;
        if (wingmanEntityId != 0 && wingmanLocalPod != null) {
            Entity e = mc.level.getEntity(wingmanEntityId);
            if (e instanceof AbstractContraptionEntity ace
                    && ace.getContraption() != null) {
                var info = ace.getContraption().getBlocks().get(wingmanLocalPod);
                if (info != null && info.state() != null
                        && info.state().getBlock() instanceof LaserTargetingPodBlock) {
                    Direction face = info.state().getValue(LaserTargetingPodBlock.FACING);
                    Vec3 localLook = Vec3.atLowerCornerOf(face.getNormal()).normalize();
                    Vec3 worldLook = ace.applyRotation(localLook, partialTick);
                    if (worldLook.lengthSqr() > 1e-8) worldLook = worldLook.normalize();
                    out[0] = (float) Math.toDegrees(Math.atan2(-worldLook.x, worldLook.z));
                    out[1] = (float) Math.toDegrees(Math.asin(Mth.clamp(-worldLook.y, -1, 1)));
                    lastWingmanBaseYaw = out[0];
                    lastWingmanBasePitch = out[1];
                    return out;
                }
            }
            if (wingmanEntityId != 0) {
                out[0] = lastWingmanBaseYaw;
                out[1] = lastWingmanBasePitch;
                return out;
            }
        }
        BlockState state = mc.level.getBlockState(activePodPos);
        if (!(state.getBlock() instanceof LaserTargetingPodBlock)) return out;
        Direction face = state.getValue(LaserTargetingPodBlock.FACING);
        Vec3 localLook = Vec3.atLowerCornerOf(face.getNormal()).normalize();
        Vec3 worldLook = localLook;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, activePodPos);
        if (ship == null) ship = VSCompat.getShipAt(mc.level, activePodPos);
        if (ship != null) {
            Vec3 lookW = VS2ReflectionHelper.transformDirectionToWorld(ship, localLook);
            if (lookW != null) worldLook = lookW.normalize();
        }
        out[0] = (float) Math.toDegrees(Math.atan2(-worldLook.x, worldLook.z));
        out[1] = (float) Math.toDegrees(Math.asin(Mth.clamp(-worldLook.y, -1, 1)));
        return out;
    }

    private static void refreshPose() {
        refreshPose(posePartial());
    }

    private static void refreshPose(float partialTick) {
        if (activePodPos == null || mc.level == null) return;
        BlockState state;
        Vec3 mountPos;
        Object ship = null;
        AbstractContraptionEntity wingmanAce = null;
        boolean onWingman = false;
        if (wingmanEntityId != 0 && wingmanLocalPod != null) {
            Entity e = mc.level.getEntity(wingmanEntityId);
            if (e instanceof AbstractContraptionEntity ace && ace.getContraption() != null) {
                var info = ace.getContraption().getBlocks().get(wingmanLocalPod);
                if (info == null || info.state() == null) return;
                state = info.state();
                wingmanAce = ace;
                onWingman = true;
                if (ace instanceof LoyalWingmanEntity wm) {
                    mountPos = wm.toCameraGlobal(Vec3.atCenterOf(wingmanLocalPod), partialTick);
                } else {
                    mountPos = ace.toGlobalVector(Vec3.atCenterOf(wingmanLocalPod), partialTick);
                }
                lastWingmanState = state;
                lastWingmanMount = mountPos;
            } else if (lastWingmanState != null && lastWingmanMount != null
                    && lastWingmanMount.lengthSqr() > 1.0) {
                // 僚机飞出客户端视距：实体不在本地，仍用最后位姿继续拨杆，避免视野锁死。
                state = lastWingmanState;
                mountPos = lastWingmanMount;
                onWingman = true;
            } else {
                return;
            }
        } else {
            state = mc.level.getBlockState(activePodPos);
            if (!(state.getBlock() instanceof LaserTargetingPodBlock)) return;
            double sx = activePodPos.getX() + 0.5;
            double sy = activePodPos.getY() + 0.5;
            double sz = activePodPos.getZ() + 0.5;
            mountPos = new Vec3(sx, sy, sz);
            ship = VS2ReflectionHelper.getShipManagingPos(mc.level, activePodPos);
            if (ship == null) ship = VSCompat.getShipAt(mc.level, activePodPos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
                if (w != null) mountPos = w;
            }
        }

        float[] base = computeShipBaseAngles(partialTick);
        float baseYaw = base[0];
        float basePitch = base[1];

        if (stabEnabled) {
            // 每帧先回看落点，鼠标增量叠在稳定视线之上，拨杆时也不松开。
            if (stabPointValid) {
                Vec3 from = tipPos.lengthSqr() > 1e-6 ? tipPos : mountPos;
                Vec3 to = stabPoint.subtract(from);
                if (to.lengthSqr() > 1e-8) {
                    worldLookDir = to.normalize();
                }
            }
            boolean slewing = pendingStabYaw != 0f || pendingStabPitch != 0f;
            if (slewing) {
                worldLookDir = slewWorldLook(worldLookDir, pendingStabYaw, pendingStabPitch);
                pendingStabYaw = 0f;
                pendingStabPitch = 0f;
            }
            if (slewing || !stabPointValid || needsStabRecapture) {
                applyGimbalClamp(baseYaw, basePitch);
                Vec3 tipForCap = computeTipPos(state, mountPos, ship, worldLookDir, wingmanAce, partialTick);
                if (!stabPointValid || needsStabRecapture) {
                    captureStabPoint(tipForCap, worldLookDir, ship);
                } else {
                    double range = Math.max(8.0, stabPoint.distanceTo(tipForCap));
                    stabPoint = tipForCap.add(worldLookDir.scale(range));
                    stabPointValid = true;
                }
                needsStabRecapture = false;
            } else {
                boolean hit = applyGimbalClamp(baseYaw, basePitch);
                if (hit) {
                    Vec3 from = tipPos.lengthSqr() > 1e-6 ? tipPos : mountPos;
                    double range = Math.max(8.0, stabPoint.distanceTo(from));
                    Vec3 tipNow = computeTipPos(state, mountPos, ship, worldLookDir, wingmanAce, partialTick);
                    stabPoint = tipNow.add(worldLookDir.scale(range));
                }
            }
            mouseSlewing = false;
        } else {
            // —— BODY：相对机体，跟机头走 ——
            worldLookDir = dirFromYawPitch(wrapYaw(baseYaw + yawOffset),
                    Mth.clamp(basePitch + pitchOffset, -89.5f, 89.5f));
            applyGimbalClamp(baseYaw, basePitch);
            stabPointValid = false;
        }

        lookDir = worldLookDir.normalize();
        float[] cam = yawPitchFromDir(lookDir);
        lookYaw = cam[0];
        lookPitch = cam[1];

        Vec3 rawTip = computeTipPos(state, mountPos, ship, lookDir, wingmanAce, partialTick);
        // STAB 硬贴；僚机空速高，BODY 也不做 tip 滤波，否则镜头拖在机身后
        if (stabEnabled || onWingman) {
            tipPosStable = rawTip;
            tipPos = rawTip;
            stabInit = true;
            enterStabBoostTicks = 0;
        } else {
            applyTipStabilizer(rawTip);
        }
    }

    /** II 型镜头在光学头；旧吊舱沿瞄准短推出。 */
    private static Vec3 computeTipPos(BlockState state, Vec3 mountPos, Object ship, Vec3 look,
                                      AbstractContraptionEntity ace, float partialTick) {
        Vec3 mount = mountPos;
        if (ace != null && wingmanLocalPod != null && ace.getContraption() != null) {
            var be = ace.getContraption().presentBlockEntities.get(wingmanLocalPod);
            if (be instanceof LaserTargetingPodBlockEntity pod) {
                Vec3 local = new Vec3(pod.getShiftX() / 16.0, pod.getShiftY() / 16.0, pod.getShiftZ() / 16.0);
                if (local.lengthSqr() > 1.0e-12) {
                    mount = mount.add(ace.applyRotation(local, partialTick));
                }
            }
            Vec3 worldFwd = null;
            if (state != null && state.getBlock() instanceof ElectroOpticalPod2Block) {
                Direction face = state.getValue(LaserTargetingPodBlock.FACING);
                Vec3 rot = ace.applyRotation(Vec3.atLowerCornerOf(face.getNormal()), partialTick);
                if (rot.lengthSqr() > 1.0e-8) {
                    worldFwd = rot.normalize();
                }
            }
            return EoOptics.opticalTip(state, mount, look, null, worldFwd);
        }
        if (mc.level != null && activePodPos != null
                && mc.level.getBlockEntity(activePodPos) instanceof LaserTargetingPodBlockEntity pod) {
            mount = mount.add(pod.visualShiftWorld(ship));
        }
        return EoOptics.opticalTip(state, mount, look, ship);
    }

    /** @return 是否撞到万向节限位 */
    private static boolean applyGimbalClamp(float baseYaw, float basePitch) {
        float[] yp = yawPitchFromDir(worldLookDir);
        float relYaw = wrapYaw(yp[0] - baseYaw);
        float relPitch = yp[1] - basePitch;
        float cYaw = Mth.clamp(relYaw, -LaserTargetingPodBlockEntity.MAX_YAW, LaserTargetingPodBlockEntity.MAX_YAW);
        float cPitch = Mth.clamp(relPitch,
                LaserTargetingPodBlockEntity.MIN_PITCH, LaserTargetingPodBlockEntity.MAX_PITCH);
        boolean hitLimit = cYaw != relYaw || cPitch != relPitch;
        if (hitLimit) {
            worldLookDir = dirFromYawPitch(wrapYaw(baseYaw + cYaw),
                    Mth.clamp(basePitch + cPitch, -89.5f, 89.5f));
        }
        yawOffset = cYaw;
        pitchOffset = cPitch;
        if (hitLimit && stabEnabled) {
            maybeLogStab("gimbal-limit");
        }
        return hitLimit;
    }

    /**
     * 采世界落点：跳过本船 AABB，避免「钉在机身上跟着飞」；打空则用远处虚拟点。
     */
    private static void captureStabPoint(Vec3 from, Vec3 dir, Object ownShip) {
        if (mc.level == null || from == null || dir == null) return;
        Vec3 d = dir.normalize();
        long ownId = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        Vec3 end = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, end, ownId);
        Vec3 chosen = hit.miss()
                ? from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE))
                : hit.location();

        stabPoint = chosen;
        stabPointValid = true;
        RadarAddonMod.LOGGER.debug("[LaserPod STAB] capture point=({} {} {}) dist={}",
                fmt(stabPoint.x), fmt(stabPoint.y), fmt(stabPoint.z),
                fmt(from.distanceTo(stabPoint)));
    }

    /** 光电准星落点：打到舰/地抬 8 格，打空沿视线 64。 */
    private static Vec3 crosshairGoto() {
        if (mc.level == null) return null;
        Vec3 from = tipPos != null && tipPos.lengthSqr() > 1.0 ? tipPos
                : (mc.player != null ? mc.player.getEyePosition() : null);
        Vec3 dir = lookDir;
        if (from == null || dir == null || dir.lengthSqr() < 1.0e-8) {
            return aimPoint != null && aimPoint.lengthSqr() > 1.0 ? aimPoint : null;
        }
        Vec3 d = dir.normalize();
        Vec3 end = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, end, 0L);
        if (hit != null && !hit.miss()) {
            return hit.location().add(0, 8, 0);
        }
        if (aimPoint != null && aimPoint.lengthSqr() > 1.0) return aimPoint;
        return from.add(d.scale(64.0));
    }

    private static void onWingmanF(Vec3 from, Vec3 dir) {
        if (wingmanEntityId == 0) {
            LaserPodTrackClient.onFPress(from, dir);
            return;
        }
        if (clientProfile == WingmanPodProfile.CRUISE) {
            Vec3 dest = crosshairGotoKeepAlt();
            if (dest != null) {
                RadarAddonNetwork.sendToServer(
                        com.yourname.radaraddon.network.SetGpsAimPacket.point(activePodPos, dest));
                onFeedback("§a前往此处");
            }
            return;
        }
        if (clientProfile == WingmanPodProfile.STRIKE) {
            long vs = rayShip(from, dir);
            if (vs == 0L) {
                onFeedback("§c准星内无舰");
                return;
            }
            RadarAddonNetwork.sendToServer(WingmanStrikeLockPacket.ship(activePodPos, vs));
            onFeedback("§a锁舰 #" + vs);
            return;
        }
        LaserPodTrackClient.onFPress(from, dir);
    }

    /** 打击 F：沿光学视线打到的船，跳过自己所在的船。不改航线。 */
    private static long rayShip(Vec3 from, Vec3 dir) {
        if (mc.level == null || from == null || dir == null || dir.lengthSqr() < 1.0e-8) return 0L;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return 0L;
        Vec3 d = dir.normalize();
        long own = LaserPodTrackClient.ownShipId();
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from,
                from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), own);
        if (hit != null && hit.kind() == WorldShipRayKind.SHIP && hit.shipId() != 0L && hit.shipId() != own) {
            return hit.shipId();
        }
        return 0L;
    }

    private static Vec3 crosshairGotoKeepAlt() {
        Vec3 hit = crosshairGround();
        if (hit == null) return null;
        double alt = Double.isFinite(WingmanHudClient.cruiseAlt) ? WingmanHudClient.cruiseAlt : hit.y;
        if (mc.level != null) {
            Entity e = mc.level.getEntity(wingmanEntityId);
            if (e != null) alt = e.getY();
            if (e instanceof LoyalWingmanEntity wm && Double.isFinite(wm.cruiseAlt)) {
                alt = wm.cruiseAlt;
            }
        }
        return new Vec3(hit.x, alt, hit.z);
    }

    private static Vec3 crosshairGround() {
        Vec3 hit = crosshairGroundSolid();
        if (hit != null) return hit;
        if (aimPoint != null && aimPoint.lengthSqr() > 1.0) return aimPoint;
        Vec3 from = tipPos != null && tipPos.lengthSqr() > 1.0 ? tipPos
                : (mc.player != null ? mc.player.getEyePosition() : null);
        Vec3 dir = lookDir;
        if (from == null || dir == null || dir.lengthSqr() < 1.0e-8) return null;
        return from.add(dir.normalize().scale(64.0));
    }

    /** 打击 F：必须真正打到地面/船体，禁止 64 格虚点当前往。 */
    private static Vec3 crosshairGroundSolid() {
        if (mc.level == null) return null;
        Vec3 from = tipPos != null && tipPos.lengthSqr() > 1.0 ? tipPos
                : (mc.player != null ? mc.player.getEyePosition() : null);
        Vec3 dir = lookDir;
        if (from == null || dir == null || dir.lengthSqr() < 1.0e-8) return null;
        Vec3 d = dir.normalize();
        Vec3 end = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, end, 0L);
        if (hit != null && !hit.miss()) return hit.location();
        return null;
    }

    private static Entity pickLiving(Vec3 from, Vec3 dir) {
        if (mc.level == null || from == null || dir == null || dir.lengthSqr() < 1.0e-8) return null;
        Vec3 d = dir.normalize();
        Vec3 to = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        AABB box = new AABB(from, to).inflate(2.0);
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(mc.player, box, ent ->
                ent instanceof LivingEntity && ent.isAlive()
                        && !(ent instanceof LoyalWingmanEntity)
                        && ent != mc.player)) {
            var p = e.getBoundingBox().inflate(0.35).clip(from, to);
            if (p.isEmpty()) continue;
            double dist = from.distanceToSqr(p.get());
            if (dist < bestD) {
                bestD = dist;
                best = e;
            }
        }
        return best;
    }

    private static void toggleStab() {
        stabEnabled = !stabEnabled;
        mouseSlewing = false;
        stabIdleFrames = 0;
        pendingStabYaw = 0f;
        pendingStabPitch = 0f;
        if (stabEnabled) {
            float[] base = computeShipBaseAngles();
            worldLookDir = dirFromYawPitch(wrapYaw(base[0] + yawOffset),
                    Mth.clamp(base[1] + pitchOffset, -89.5f, 89.5f));
            needsStabRecapture = true;
            stabPointValid = false;
        } else {
            stabPointValid = false;
            needsStabRecapture = false;
        }
        RadarAddonMod.LOGGER.debug(
                "[LaserPod STAB] toggle -> {} look=({} {} {}) yawOff={} pitchOff={}",
                stabEnabled ? "ON(point)" : "OFF(body)",
                fmt(worldLookDir.x), fmt(worldLookDir.y), fmt(worldLookDir.z),
                fmt(yawOffset), fmt(pitchOffset));
        lastLoggedLook = worldLookDir;
        stabLogCooldown = 0;
    }

    private static void maybeLogStab(String reason) {
        if (++stabLogCooldown < 20 && !"gimbal-limit".equals(reason) && !"toggle".equals(reason)) {
            double jump = lastLoggedLook.distanceToSqr(worldLookDir);
            if (jump < 0.0004) return;
        }
        stabLogCooldown = 0;
        lastLoggedLook = worldLookDir;
        RadarAddonMod.LOGGER.debug(
                "[LaserPod STAB] {} mode={} pointValid={} point=({} {} {}) look=({} {} {}) tip=({} {} {})",
                reason,
                stabEnabled ? "STAB" : "BODY",
                stabPointValid,
                fmt(stabPoint.x), fmt(stabPoint.y), fmt(stabPoint.z),
                fmt(worldLookDir.x), fmt(worldLookDir.y), fmt(worldLookDir.z),
                fmt(tipPos.x), fmt(tipPos.y), fmt(tipPos.z));
    }

    private static String fmt(double v) {
        return String.format("%.3f", v);
    }

    private static String fmt(float v) {
        return String.format("%.2f", v);
    }

    /** 鼠标在世界系里拨动瞄准（绕世界 Y + 绕视线右轴） */
    private static Vec3 slewWorldLook(Vec3 dir, float dYawDeg, float dPitchDeg) {
        if (dir == null || dir.lengthSqr() < 1e-8) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();
        // 偏航：绕世界上
        dir = rotateAround(dir, new Vec3(0, 1, 0), -dYawDeg);
        // 俯仰：绕视线右轴
        Vec3 right = dir.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) {
            right = new Vec3(1, 0, 0);
        } else {
            right = right.normalize();
        }
        dir = rotateAround(dir, right, -dPitchDeg);
        // 避免完全竖直导致后续叉积崩
        if (Math.abs(dir.y) > 0.999) {
            dir = new Vec3(dir.x, Math.copySign(0.999, dir.y), dir.z).normalize();
        }
        return dir.normalize();
    }

    private static Vec3 rotateAround(Vec3 v, Vec3 axis, float deg) {
        float rad = deg * ((float) Math.PI / 180f);
        float c = Mth.cos(rad);
        float s = Mth.sin(rad);
        Vec3 a = axis.normalize();
        // Rodrigues
        Vec3 term1 = v.scale(c);
        Vec3 term2 = a.cross(v).scale(s);
        Vec3 term3 = a.scale(a.dot(v) * (1f - c));
        return term1.add(term2).add(term3);
    }

    private static Vec3 dirFromYawPitch(float yawDeg, float pitchDeg) {
        float yr = yawDeg * ((float) Math.PI / 180f);
        float pr = pitchDeg * ((float) Math.PI / 180f);
        float cosP = Mth.cos(pr);
        return new Vec3(-Mth.sin(yr) * cosP, -Mth.sin(pr), Mth.cos(yr) * cosP).normalize();
    }

    private static float[] yawPitchFromDir(Vec3 dir) {
        Vec3 d = dir.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) Math.toDegrees(Math.asin(Mth.clamp(-d.y, -1, 1)));
        return new float[]{yaw, pitch};
    }

    private static void applyTipStabilizer(Vec3 rawPos) {
        if (!stabInit) {
            tipPosStable = rawPos;
            tipPos = rawPos;
            stabInit = true;
            return;
        }
        double jump = tipPosStable.distanceToSqr(rawPos);
        if (jump > 4.0) {
            tipPosStable = rawPos;
            tipPos = rawPos;
            return;
        }
        // 关键贴 VS renderTransform：相机与船体同姿态源，避免「机身抽、镜头拖」
        // 仅入镜瞬间略软，防止第一帧跳变刺眼
        float follow = enterStabBoostTicks > 0 ? 0.55f : 0.92f;
        if (enterStabBoostTicks > 0) enterStabBoostTicks--;
        tipPosStable = tipPosStable.lerp(rawPos, follow);
        tipPos = tipPosStable;
    }

    private static float wrapYaw(float yaw) {
        while (yaw > 180f) yaw -= 360f;
        while (yaw < -180f) yaw += 360f;
        return yaw;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (exitGuardTicks > 0) exitGuardTicks--;
        if (fireSuppressTicks > 0) fireSuppressTicks--;
        if (cameraRestoreTicks > 0) {
            cameraRestoreTicks--;
            if (!isActive && mc.player != null) {
                mc.setCameraEntity(mc.player);
            }
        }
        if (!isActive) return;
        if (mc.player != null && (mc.player.tickCount % 10) == 0) {
            MitlFlightRoster.harvestLocal();
        }
        LaserPodTrackClient.tick();
        // 弹头 MITL 占用镜头时，吊舱会话保留但不抢相机/按键
        if (MissileChaseCamController.isActive()) return;
        if (mc.player == null || mc.level == null) {
            finishExit();
            return;
        }

        refreshPose();
        if (wingmanEntityId != 0) {
            if (edgeGraceTicks > 0) edgeGraceTicks--;
            if (edgeGraceTicks <= 0 && wingmanAtLoadEdge()) {
                exit();
                onFeedback("§e已到加载边界，返回站台");
                return;
            }
        }
        updateCameraEntity();
        suppressForeignKeys();
        // 冻结快捷栏，防止滚轮/数字键切物品
        if (mc.player != null) {
            mc.player.getInventory().selected = frozenHotbarSlot;
        }

        long win = mc.getWindow().getWindow();
        boolean esc = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (esc && !wasEscDown) exit();
        wasEscDown = esc;

        boolean f = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_F) == GLFW.GLFW_PRESS;
        if (f && !wasFDown && activePodPos != null) {
            Vec3 from = tipPos != null && tipPos.lengthSqr() > 1 ? tipPos : lookDir;
            onWingmanF(from, lookDir);
        }
        wasFDown = f;
        boolean g = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_G) == GLFW.GLFW_PRESS;
        if (g && !wasGDown && activePodPos != null) {
            LaserPodTrackClient.clear();
            commitUnlock();
            onFeedback("§7POINT 解锁");
        }
        wasGDown = g;

        if (wingmanEntityId != 0 && activePodPos != null) {
            boolean c = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_C) == GLFW.GLFW_PRESS;
            if (c && !wasCDown) {
                clientProfile = clientProfile.next();
                RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                        activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.POD_PROFILE,
                        clientProfile.ordinal()));
                onFeedback("§a" + clientProfile.labelZh);
            }
            wasCDown = c;
            boolean h = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_H) == GLFW.GLFW_PRESS;
            boolean j = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_J) == GLFW.GLFW_PRESS;
            boolean k = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_K) == GLFW.GLFW_PRESS;
            boolean u = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_U) == GLFW.GLFW_PRESS;
            if (h && !wasHDown && clientProfile == WingmanPodProfile.LOYAL) {
                Vec3 from = tipPos != null && tipPos.lengthSqr() > 1 ? tipPos : lookDir;
                long hit = LaserPodTrackClient.pickUnderReticle(from, lookDir);
                if (hit == 0L) hit = LaserPodTrackClient.primaryId();
                if (hit == 0L) hit = lockedShipId;
                long own = LaserPodTrackClient.ownShipId();
                if (hit != 0L && own != 0L && hit == own) hit = 0L;
                if (hit != 0L) {
                    commitLock(hit);
                    RadarAddonNetwork.sendToServer(WingmanStrikeLockPacket.follow(activePodPos, hit));
                    onFeedback("§a跟随 #" + hit);
                } else {
                    onFeedback("§c准星内无目标");
                }
            }
            if (j && !wasJDown && clientProfile != WingmanPodProfile.STRIKE) {
                sendWingmanMode(com.yourname.radaraddon.wingman.WingmanMode.FOLLOW);
            }
            if (k && !wasKDown && clientProfile != WingmanPodProfile.STRIKE) {
                sendWingmanMode(com.yourname.radaraddon.wingman.WingmanMode.ORBIT);
            }
            if (u && !wasUDown) sendWingmanMode(com.yourname.radaraddon.wingman.WingmanMode.RTB);
            boolean y = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_Y) == GLFW.GLFW_PRESS;
            boolean bKey = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_B) == GLFW.GLFW_PRESS;
            if (y && !wasYDown) {
                RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                        activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.CONFIRM_FIRE));
                onFeedback("§a确认开火");
            }
            if (bKey && !wasBDown) {
                RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                        activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.DENY_FIRE));
                onFeedback("§7拒绝开火");
            }
            boolean mKey = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_M) == GLFW.GLFW_PRESS;
            if (mKey && !wasMDown && clientProfile == WingmanPodProfile.CRUISE) {
                Vec3 dest = crosshairGoto();
                if (dest != null) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            com.yourname.radaraddon.network.SetGpsAimPacket.point(activePodPos, dest));
                    onFeedback("§a前往准星");
                }
            }
            wasHDown = h;
            wasJDown = j;
            wasKDown = k;
            wasUDown = u;
            wasYDown = y;
            wasBDown = bKey;
            wasMDown = mKey;
        }

        // L = 激光（避开光影重载 R）
        boolean laseKey = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_L) == GLFW.GLFW_PRESS;
        if (laseKey && !wasLaseKeyDown && activePodPos != null) {
            RadarAddonNetwork.sendToServer(new LaserPodLasePacket(activePodPos, !lasing));
        }
        wasLaseKeyDown = laseKey;

        boolean t = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_T) == GLFW.GLFW_PRESS;
        if (t && !wasTDown) {
            toggleStab();
        }
        wasTDown = t;

        // N = CCD / FLIR 热成像
        boolean n = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_N) == GLFW.GLFW_PRESS;
        if (n && !wasNDown) {
            flirMode = !flirMode;
            if (flirMode) {
                LaserPodFlirEffects.resetChainFailure();
            }
            LaserPodFlirEffects.onFlirChanged(flirMode);
            feedbackMsg = flirMode ? "FLIR" : "CCD";
            feedbackUntilMs = System.currentTimeMillis() + 1200;
        }
        wasNDown = n;

        // V = 进入最近/上一枚吊舱弹药弹头视角
        boolean v = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_V) == GLFW.GLFW_PRESS;
        if (v && !wasVDown) {
            tryEnterSeeker();
        }
        wasVDown = v;

        boolean bl = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_BRACKET) == GLFW.GLFW_PRESS;
        boolean br = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_BRACKET) == GLFW.GLFW_PRESS;
        if (bl && !wasBracketL) {
            MitlFlightRoster.harvestLocal();
            MitlFlightSlot s = MitlFlightRoster.cycle(-1, null);
            announceRosterPick(s);
        }
        if (br && !wasBracketR) {
            MitlFlightRoster.harvestLocal();
            MitlFlightSlot s = MitlFlightRoster.cycle(1, null);
            announceRosterPick(s);
        }
        wasBracketL = bl;
        wasBracketR = br;

        // 1-9 快捷槽 0-8（无人机挂架只用数字键）
        int nSlots = rackSlots != null ? rackSlots.size() : 0;
        for (int i = 0; i < wasDigitDown.length; i++) {
            int key = GLFW.GLFW_KEY_1 + i;
            boolean down = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
            if (down && !wasDigitDown[i] && activePodPos != null && i < nSlots
                    && !(wingmanEntityId != 0 && clientProfile == WingmanPodProfile.CRUISE)) {
                selectedRack = i;
                EoWeapons.sendSelect(activePodPos, i, nSlots);
            }
            wasDigitDown[i] = down;
        }

        // 空格也可发射（左键走 MouseButton 事件更稳）
        boolean space = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_SPACE) == GLFW.GLFW_PRESS;
        if (!fireGateOpen) {
            // 必须先看到一次「未按下」，才打开开火闸门
            if (!space && GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
                fireGateOpen = true;
            }
            wasSpaceDown = space;
            wasLmbDown = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        } else {
            if (space && !wasSpaceDown && activePodPos != null) {
                requestFire();
            }
            wasSpaceDown = space;

            boolean lmb = GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            if (lmb && !wasLmbDown && activePodPos != null) {
                requestFire();
            }
            wasLmbDown = lmb;
        }

        // 激光线控时每 tick 同步准星，光斑才能跟得上改向
        int aimEvery = lasing ? 1 : 3;
        if (++syncCooldown >= aimEvery && activePodPos != null) {
            syncCooldown = 0;
            RadarAddonNetwork.sendToServer(new LaserPodAimPacket(
                    activePodPos, yawOffset, pitchOffset, targetFovMul));
        }
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !isActive) return;
        if (MissileChaseCamController.isActive()) return;
        stealMouseLook();
        refreshPose();
        updateCameraEntity();
        // 按渲染帧插值 FOV，避免 20tps 阶跃导致缩放发卡
        smoothFovMul += (targetFovMul - smoothFovMul) * 0.22f;
        if (Math.abs(targetFovMul - smoothFovMul) < 0.00015f) {
            smoothFovMul = targetFovMul;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!isActive) return;
        if (MissileChaseCamController.isActive()) return;
        refreshPose((float) event.getPartialTick());
        event.setYaw(lookYaw);
        event.setPitch(lookPitch);
        forceCameraToPod(event.getCamera());
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            Method m = camera.getClass().getMethod("setPositionVS", Vec3.class);
            m.invoke(camera, tip);
            return;
        } catch (Throwable ignored) {}
        try {
            Method m = camera.getClass().getMethod("setPositionVS",
                    double.class, double.class, double.class);
            m.invoke(camera, tip.x, tip.y, tip.z);
            return;
        } catch (Throwable ignored) {}
        try {
            var setPos = net.minecraft.client.Camera.class.getDeclaredMethod(
                    "setPosition", double.class, double.class, double.class);
            setPos.setAccessible(true);
            setPos.invoke(camera, tip.x, tip.y, tip.z);
        } catch (Throwable ignored) {}
    }

    /** 进镜：WSO 抽干机动键；飞行员只禁攻击/聊天，保留驾驶。 */
    private static void suppressForeignKeys() {
        if (mc.options == null) return;
        if (wsoSession) {
            for (KeyMapping mapping : mc.options.keyMappings) {
                drain(mapping);
            }
        } else {
            drain(mc.options.keyAttack);
            drain(mc.options.keyUse);
            drain(mc.options.keyPickItem);
            drain(mc.options.keyInventory);
            drain(mc.options.keySwapOffhand);
            drain(mc.options.keyDrop);
            drain(mc.options.keyChat);
            drain(mc.options.keyCommand);
            for (KeyMapping hot : mc.options.keyHotbarSlots) drain(hot);
            drain(KeyBindings.HUD_CUE_LOCK);
            drain(KeyBindings.MOCAP_MARK);
            drain(KeyBindings.HUD_EO);
        }
        try {
            drain(mc.options.keyChat);
            drain(mc.options.keyCommand);
        } catch (Throwable ignored) {
        }
        if (mc.screen != null
                && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)) {
            mc.setScreen(null);
        }
    }

    private static void drain(KeyMapping mapping) {
        if (mapping == null) return;
        try {
            while (mapping.consumeClick()) {}
            mapping.setDown(false);
        } catch (Throwable ignored) {
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (!isActive) return;
        if (MissileChaseCamController.isActive()) return;
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (event.getAction() == GLFW.GLFW_RELEASE) {
                // 松手后才允许后续开火
                if (fireSuppressTicks <= 0) fireGateOpen = true;
                wasLmbDown = false;
            } else if (event.getAction() == GLFW.GLFW_PRESS) {
                if (fireGateOpen && fireSuppressTicks <= 0) {
                    requestFire();
                }
                wasLmbDown = true;
            }
        }
        if (event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScreenOpen(ScreenEvent.Opening event) {
        if (!isActive) return;
        if (event.isCancelable()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!isActive || event.getEntity() != mc.player) return;
        if (!wsoSession) return;
        event.getInput().leftImpulse = 0;
        event.getInput().forwardImpulse = 0;
        event.getInput().jumping = false;
        if (mc.player != null && mc.player.isPassenger()) {
            event.getInput().shiftKeyDown = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseScrollingEvent event) {
        if (!isActive) return;
        if (MissileChaseCamController.isActive()) return;
        if (wingmanEntityId != 0) {
            if (Screen.hasControlDown()) {
                applySlewSensScroll(event.getScrollDelta());
                finishMouseScroll(event);
                return;
            }
            if (Screen.hasShiftDown() && clientProfile == WingmanPodProfile.CRUISE && activePodPos != null) {
                int delta = event.getScrollDelta() > 0 ? 4 : -4;
                RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.DroneStationActionPacket(
                        activePodPos, com.yourname.radaraddon.network.DroneStationActionPacket.Action.CRUISE_ALT, delta));
                finishMouseScroll(event);
                return;
            }
            applyZoomScroll(event.getScrollDelta());
            finishMouseScroll(event);
            return;
        }
        if (Screen.hasControlDown() && MitlFlightRoster.size() > 0) {
            MitlFlightSlot s = MitlFlightRoster.cycle(event.getScrollDelta() > 0 ? -1 : 1, null);
            announceRosterPick(s);
            finishMouseScroll(event);
            return;
        }
        if (Screen.hasControlDown()) {
            applySlewSensScroll(event.getScrollDelta());
            finishMouseScroll(event);
            return;
        }
        applyZoomScroll(event.getScrollDelta());
        finishMouseScroll(event);
    }

    private static void finishMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (event.isCancelable()) event.setCanceled(true);
        if (mc.player != null) mc.player.getInventory().selected = frozenHotbarSlot;
    }

    private static void applySlewSensScroll(double scrollDelta) {
        float step = scrollDelta > 0 ? 0.12f : -0.12f;
        slewSensMul = Mth.clamp(slewSensMul + step, SLEW_SENS_MIN, SLEW_SENS_MAX);
        onFeedback(String.format("§a灵敏度 %.2f", slewSensMul));
    }

    private static void applyZoomScroll(double scrollDelta) {
        double mag = 1.0 / Math.max(0.001, targetFovMul);
        double logMag = Math.log(mag);
        logMag += scrollDelta * 0.22;
        mag = Math.exp(logMag);
        mag = snapZoomMag(mag);
        targetFovMul = Mth.clamp((float) (1.0 / mag), MIN_FOV, MAX_FOV);
        smoothFovMul += (targetFovMul - smoothFovMul) * 0.55f;
    }

    private static double snapZoomMag(double mag) {
        double[] stops = {1.0, 2.0, 4.0, 8.0, 16.0};
        for (double s : stops) {
            if (Math.abs(mag - s) < 0.045 * s) return s;
        }
        return mag;
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!isActive) return;
        if (mc.getCameraEntity() != cameraEntity) return;
        event.setFOV(event.getFOV() * smoothFovMul);
        lastFovDeg = event.getFOV();
        LaserPodTrackClient.noteFov(lastFovDeg);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (isActive) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!isActive) return;
        if (event.getEntity() instanceof AbstractClientPlayer p
                && mc.player != null && p.getUUID().equals(mc.player.getUUID())
                && mc.options.getCameraType().isFirstPerson()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (!isActive) return;
        String id = event.getOverlay().id().toString();
        // 保留 debug；其余热键栏/血量/手等全部关掉
        if (!id.equals("minecraft:debug_text") && !id.equals("minecraft:fps_graph")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!isActive) return;
        if (event.isAttack() || event.isUseItem() || event.isPickBlock()) {
            event.setCanceled(true);
        }
    }
}
