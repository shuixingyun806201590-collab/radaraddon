package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.client.eo.EoCameraMath;
import com.yourname.radaraddon.client.eo.EoMouseInput;
import com.yourname.radaraddon.client.eo.EoSlewLimiter;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.eo.EoKeyLatch;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.client.eo.EoLaserCommandState;
import com.yourname.radaraddon.client.eo.EoControlScreen;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.ElectroOpticalPod2Block;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.debug.AgentDebugLog;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanLoadEdge;
import com.yourname.radaraddon.network.ExitLaserPodPacket;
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
    /** Picture roll near the zenith/nadir: the image keeps its "up" instead of spinning with the yaw. */
    private static final com.yourname.radaraddon.client.eo.EoViewRoll VIEW_ROLL = new com.yourname.radaraddon.client.eo.EoViewRoll();
    private static float lookRoll;
    /** Last mouse movement of the sight; the server follows the operator, not its own track, while this is recent. */
    private static long lastSlewNanos;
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
    private static long lastRenderNanos;
    private static double frameSeconds = 1.0 / 60.0;
    private static final EoSlewLimiter SLEW = new EoSlewLimiter();
    private static double zoomWheelRemainder;
    private static boolean wasDeclutterDown;
    private static long lastAreaSampleNanos;
    private static boolean movedLastFrame;
    private static CameraType savedCameraType;
    private static Vec3 mountForward = new Vec3(0, 0, 1);
    private static Vec3 mountRight = new Vec3(1, 0, 0);
    private static Vec3 mountUp = new Vec3(0, 1, 0);
    private static float lookYaw = 0f;
    private static float lookPitch = 0f;
    private static final RackClearance RACK_CLEARANCE = new RackClearance();
    private static Vec3 tipPos = Vec3.ZERO, cameraTip = Vec3.ZERO;
    private static Vec3 tipPosStable = Vec3.ZERO;
    private static Vec3 lookDir = new Vec3(0, 0, 1);
    private static boolean stabInit = false;
    private static int enterStabBoostTicks = 0;

    private static long lockedShipId = 0L;
    private static boolean lasing = false;
    private static double aimRange = 0;
    private static Vec3 aimPoint = Vec3.ZERO;

    private static int selectedRack = 0;
    private static boolean noseControl;
    private static BlockPos noseRack;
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
    private static final EoLaserCommandState LASER_COMMAND=new EoLaserCommandState();
    private static boolean wasGpsKeyDown = false;
    private static boolean wasGDown = false;
    private static boolean wasTDown = false;
    private static boolean wasNDown = false;
    private static boolean wasVDown = false;
    private static boolean wasPanelDown;
    private static long lastOpticalTick = -1;
    private static long lastOpticalAck = Long.MIN_VALUE;
    private static com.yourname.radaraddon.eo.OpticalTargetRef followedTarget;
    private static boolean retargetOnRelease;
    /** Slew while tracking: an angular offset riding on the tracked target's motion until the re-lock lands. */
    private static float trackSlewYaw, trackSlewPitch;
    private static boolean sendRetarget;
    private static long followBlockedUntilSeq = -1L;
    private static boolean enforceMechanical, mechanicalLimited, manualIntent, bodyIntent;
    private static float frameMechanicalYaw, frameMechanicalPitch, bodyGoalYaw, bodyGoalPitch;
    private static double manualIdleSeconds;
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
    private static int requestedSeat = -1, airborneSeat = -1;
    private static long requestUntil;

    /** Only a T-key grant for the same seat owns the local filter. Direct pod use stays full-screen. */
    public static void requestAirborneView() {
        var seat = mc.player == null ? null : mc.player.getVehicle();
        requestedSeat = seat == null ? -1 : seat.getId();
        requestUntil = System.nanoTime() + 5_000_000_000L;
        EoClientSession.requestEnter();
    }

    public static boolean localSight() { return airborneSeat != -1; }

    public static boolean airborneView() {
        return isActive && localSight() && sameSeat() && !wsoSession && !MissileChaseCamController.isActive();
    }

    static boolean localThermal() {
        return isActive && localSight() && flirMode && sameSeat() && !CameraOwnership.feedCapturing();
    }

    private static boolean sameSeat() {
        var seat = mc.player == null ? null : mc.player.getVehicle();
        return seat != null && !seat.isRemoved() && seat.getId() == airborneSeat;
    }

    private static boolean equippedPod() {
        if (!sameSeat() || mc.level == null || activePodPos == null) return false;
        Object carrier = VsPhysics.seatedShip(mc.player);
        long id = VsPhysics.shipId(carrier);
        if (carrier == null || id == 0 || id == -1 || id != VsPhysics.shipId(VsPhysics.shipAt(mc.level, activePodPos))) return false;
        return mc.level.getBlockState(activePodPos).getBlock() instanceof LaserTargetingPodBlock
                || com.yourname.radaraddon.client.eo.FlightPhotoSource.hasPod(mc, carrier, id);
    }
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
    public static boolean isStabEnabled() { return stabEnabled && !noseControl; }
    public static int getSelectedRack() { return selectedRack; }
    public static java.util.List<LaserPodRackEntry> getRackSlots() { return rackSlots; }
    public static String getModeName() {
        var state = EoClientSession.state();
        return state != null ? state.trackState : EoOptics.modeName(lasing, lockedShipId);
    }
    public static float getSlewSensitivity() { return slewSensMul; }
    public static boolean isMechanicallyLimited() { return mechanicalLimited; }
    public static CameraType getReturnCameraType() { return savedCameraType == null ? mc.options.getCameraType() : savedCameraType; }
    public static void setSlewSensitivity(float value) { slewSensMul = Mth.clamp(value, SLEW_SENS_MIN, SLEW_SENS_MAX); }
    /**
     * World-frame sight, never mount angles: the server converts it with its own pose of the carrier, so a turning
     * or climbing aircraft no longer moves the server's line of sight off what is on screen. With area stabilisation
     * the held ground/hull point itself is sent.
     */
    public static void sendCurrentAim() {
        if (activePodPos == null) return;
        Vec3 dir = lookDir != null && lookDir.lengthSqr() > 1.0e-8 ? lookDir : worldLookDir;
        float[] a = yawPitchFromDir(dir);
        Vec3 point = followedTarget == null && stabEnabled && stabPointValid ? stabPoint : null;
        boolean slewing = System.nanoTime() - lastSlewNanos < 150_000_000L;
        EoClientSession.sendAimWorld(a[0], a[1], targetFovMul, slewing, point);
    }
    public static float getLookRoll() { return lookRoll; }
    public static void recenter() {
        yawOffset = 0f;
        pitchOffset = 0f;
        worldLookDir = mountToWorld(0f, 0f);
        followedTarget = null;
        stabPointValid = false;
        needsStabRecapture = true;
        EoMouseInput.BUFFER.clear();
        SLEW.clear();
        sendCurrentAim();
        EoClientSession.action(EoAction.RECENTER);
        followBlockedUntilSeq = EoClientSession.lastSentSequence();
    }
    public static boolean isWsoSession() { return wsoSession; }
    public static Vec3 getLookDir() { return lookDir; }
    public static double getLastFovDeg() { return lastFovDeg; }

    /** Compatibility caller: acquire the actual current sightline, never authorize a ship ID. */
    public static void commitLock(long shipId) {
        if (activePodPos == null || mc.level == null || shipId == 0L) return;
        sendCurrentAim();
        EoClientSession.action(EoAction.TRACK);
        followBlockedUntilSeq = EoClientSession.lastSentSequence();
    }

    public static void commitUnlock() {
        if (activePodPos == null) return;
        sendCurrentAim();
        EoClientSession.action(EoAction.UNTRACK);
        followBlockedUntilSeq = EoClientSession.lastSentSequence();
        lockedShipId = 0L;
    }

    public static void onRackSync(int selected, java.util.List<LaserPodRackEntry> slots) {
        selectedRack = selected;
        rackSlots = slots != null ? slots : java.util.List.of();
        updateNoseControl();
    }

    public static boolean controlsNose() {
        return isActive && noseControl && !MissileChaseCamController.isActive();
    }

    private static void updateNoseControl() {
        if (!isActive || MissileChaseCamController.isActive()) return;
        var rack = selectedRack >= 0 && selectedRack < rackSlots.size() ? rackSlots.get(selectedRack) : null;
        boolean next = !wsoSession && wingmanEntityId == 0
                && !com.yourname.radaraddon.crew.client.CrewOpticalClient.active()
                && rack != null && rack.loaded() && rack.rackPos() != null
                && (com.yourname.radaraddon.LaserPodRackScan.isRocketKind(rack.kind())
                    || com.yourname.radaraddon.LaserPodRackScan.isDumbBombKind(rack.kind())
                    || com.yourname.radaraddon.bombsight.NordenRackGeometry.freeFall(rack.kind()));
        BlockPos key = next ? rack.rackPos() : null;
        if (next == noseControl && java.util.Objects.equals(key, noseRack)) return;
        noseRack = key;
        RACK_CLEARANCE.reset();
        com.yourname.radaraddon.testflight.craft.client.CraftClient.releasePodAim();
        if (noseControl) rememberPilotLook();
        noseControl = next;
        EoMouseInput.BUFFER.clear();
        SLEW.clear();
        pendingStabYaw = pendingStabPitch = trackSlewYaw = trackSlewPitch = 0f;
        mouseSlewing = movedLastFrame = manualIntent = bodyIntent = mechanicalLimited = false;
        sendRetarget = retargetOnRelease = preCueAimPending = false;
        lastSlewNanos = 0L;
        manualIdleSeconds = 0;
        followedTarget = null;
        stabPointValid = false;
        stabIdleFrames = 0;
        needsStabRecapture = !next && stabEnabled;
        // Resume stabilization from the current sight line, never an old buffered correction.
        if (next) yawOffset = pitchOffset = 0f;
        frameMechanicalYaw = bodyGoalYaw = yawOffset;
        frameMechanicalPitch = bodyGoalPitch = pitchOffset;
    }

    // If no CraftClient owns steering, vanilla turn changed the seated player's angles.
    // Returning from T must not restore the old, pre-CCIP heading.
    private static void rememberPilotLook() {
        if (hasBodyLook && mc.player != null) {
            bodyYaw = mc.player.getYRot();
            bodyPitch = mc.player.getXRot();
        }
    }

    public static void onFeedback(String msg) {
        feedbackMsg = msg == null ? "" : msg;
        feedbackUntilMs = System.currentTimeMillis() + 2500;
    }

    public static void onMunitionSpawn(int entityId, java.util.UUID uuid) {
        if (uuid != null && entityId < 0) {
            MitlFlightRoster.noteGone(uuid);
            // Forget the last pod shot too, or V re-adds the dead missile and flies to its blast point.
            if (uuid.equals(lastPodMunitionUuid)) {
                lastPodMunitionId = -1;
                lastPodMunitionUuid = null;
            }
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
        fireSuppressTicks = 0;
        wasLmbDown = true;
        wasSpaceDown = true;
        fireBlockedUntilMs = 0;
    }

    public static void resumeAfterControlPanel() {
        holdFireUntilClickRelease();
        wasEscDown = GLFW.glfwGetKey(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        wasPanelDown = EoKeys.down(EoKeys.PANEL);
        wasFDown = EoKeys.down(EoKeys.TRACK);
        wasGDown = EoKeys.down(EoKeys.UNTRACK);
        EoMouseInput.BUFFER.clear();
        SLEW.clear();
        manualIntent = bodyIntent = mechanicalLimited = false;
        stabPointValid = false;
        needsStabRecapture = stabEnabled;
        lastRenderNanos = 0L;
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
            // Only a shot this client can still see may come back; a missed "gone" notice must not revive it.
            if (MissileChaseCamController.findByUuid(lastPodMunitionUuid) != null) {
                MitlFlightRoster.noteSpawn(lastPodMunitionId, lastPodMunitionUuid, null, true);
                slot = MitlFlightRoster.selectedSlot();
            } else {
                lastPodMunitionId = -1;
                lastPodMunitionUuid = null;
            }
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

    /** The pod's selected rack, if it holds a weapon with its own seeker (shown slaved in the corner tile). */
    @javax.annotation.Nullable
    public static BlockPos selectedSeekerRack() {
        int i = getSelectedRack();
        if (rackSlots == null || i < 0 || i >= rackSlots.size()) return null;
        var e = rackSlots.get(i);
        return e != null && e.loaded() && com.yourname.radaraddon.LaserPodRackScan.isOpticalSeekerKind(e.kind()) ? e.rackPos() : null;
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
        if (!fireGateOpen) return;
        if (!EoClientSession.ready()) { onFeedback("§e光电连接中"); return; }
        sendCurrentAim();
        EoClientSession.action(EoAction.FIRE);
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
        com.yourname.radaraddon.client.eo.FlightPhotoOptics.fullScreen();
        fireGateOpen = false;
        fireSuppressTicks = 0;
        wasLmbDown = true;
        wasSpaceDown = true;
        fireBlockedUntilMs = 0;
        pendingWsoSession = true;
    }

    public static void enter(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                             long lock, boolean lase) {
        enter(pos, faceX, faceZ, zoom, yaw, pitch, lock, lase, 0, BlockPos.ZERO);
    }

    public static void enter(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                             long lock, boolean lase, int wingmanId, BlockPos localPod) {
        if (mc.player == null || mc.level == null) return;
        if (!isActive) savedCameraType = mc.options.getCameraType();
        if (PeriscopeClientController.isActive) PeriscopeClientController.exitPeriscopeMode();
        if (MissileChaseCamController.isActive()) MissileChaseCamController.exit();

        isActive = true;
        solvedPoseFrame = -1L;
        RACK_CLEARANCE.reset();
        activePodPos = pos.immutable();
        wingmanEntityId = wingmanId;
        wingmanLocalPod = (localPod != null && !localPod.equals(BlockPos.ZERO)) ? localPod.immutable() : null;
        clientProfile = WingmanPodProfile.byOrdinal(WingmanHudClient.profileOrd);
        yawOffset = yaw;
        pitchOffset = pitch;
        targetFovMul = Mth.clamp((float) EoCameraMath.fovMulOfLevel(
                EoCameraMath.levelOfFovMul(zoom > 0.01f ? zoom : 0.28f)), MIN_FOV, MAX_FOV);
        smoothFovMul = targetFovMul;
        zoomWheelRemainder = 0.0;
        com.yourname.radaraddon.client.eo.EoTrackFollow.reset();
        com.yourname.radaraddon.client.eo.EoTgpHud.noteEnter();
        applyTgpPrefs();
        com.yourname.radaraddon.client.eo.EoTgpCues.reset();
        lastRenderNanos = 0L;
        lastAreaSampleNanos = 0L;
        movedLastFrame = false;
        EoMouseInput.BUFFER.clear();
        SLEW.clear();
        followedTarget = null;
        lastOpticalTick = -1L;
        lastOpticalAck = Long.MIN_VALUE;
        retargetOnRelease = sendRetarget = false;
        trackSlewYaw = trackSlewPitch = 0f;
        enforceMechanical = mechanicalLimited = manualIntent = bodyIntent = false;
        manualIdleSeconds = 0.0;
        followBlockedUntilSeq = -1L;
        LASER_COMMAND.reset();
        wasTDown = EoKeys.down(KeyBindings.HUD_EO);
        wasFDown = EoKeys.down(EoKeys.TRACK);
        wasLaseKeyDown = EoKeys.down(EoKeys.LASER);
        wasPanelDown = EoKeys.down(EoKeys.PANEL);
        lockedShipId = lock;
        lasing = lase;
        LaserPodTrackClient.clear();
        if (lock != 0L) LaserPodTrackClient.noteServerLock(lock);
        stabInit = false;
        VIEW_ROLL.reset();
        lookRoll = 0f;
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

        // Pre-cue from outside the pod (EoPreCue): open stabilised on that point, whatever the stored aim was.
        Vec3 preCue = com.yourname.radaraddon.client.eo.EoPreCue.take();
        if (preCue != null) {
            stabEnabled = true;
            stabPoint = preCue;
            stabPointValid = true;
            needsStabRecapture = false;
            enterStabBoostTicks = 0;
            preCueAimPending = true;
        }

        float[] base = computeShipBaseAngles();
        yawOffset = Mth.clamp(yawOffset, -yawLimit(), yawLimit());
        pitchOffset = Mth.clamp(pitchOffset,
                minPitch(), maxPitch());
        refreshMountBasis(posePartial());
        updateNoseControl();
        worldLookDir = mountToWorld(yawOffset, pitchOffset);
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
        fireSuppressTicks = 0;
        fireBlockedUntilMs = 0;
        flirMode = false;
        airborneSeat = wingmanId == 0 && !com.yourname.radaraddon.crew.client.CrewOpticalClient.active()
                && System.nanoTime() <= requestUntil ? requestedSeat : -1;
        requestedSeat = -1;
        wasNDown = EoKeys.down(EoKeys.CHANNEL);
        edgeGraceTicks = 40;
        LaserPodFlirEffects.onFlirChanged(false);
        if (mc.mouseHandler != null) mc.mouseHandler.grabMouse();
        EoClientSession.begin(activePodPos);
    }

    public static void exit() {
        if (!isActive) return;
        if (activePodPos != null && mc.getConnection() != null) {
            sendCurrentAim();
            EoClientSession.end();
        }
        finishExit();
    }

    public static void forceExitFromServer() {
        if (!isActive) return;
        finishExit();
    }

    private static void finishExit() {
        boolean seekerOwnsView=MissileChaseCamController.isActive();
        EoClientSession.end();
        LASER_COMMAND.reset();
        if (noseControl && !seekerOwnsView) rememberPilotLook();
        isActive = false;
        airborneSeat = requestedSeat = -1;
        noseControl = false;
        noseRack = null;
        com.yourname.radaraddon.testflight.craft.client.CraftClient.releasePodAim();
        preCueAimPending = false;
        RACK_CLEARANCE.reset();
        activePodPos = null; EoKeyLatch.clear();
        wingmanEntityId = 0;
        wingmanLocalPod = null;
        lastWingmanState = null;
        lastWingmanMount = Vec3.ZERO;
        exitGuardTicks = 0;
        cameraRestoreTicks = 0;
        fireSuppressTicks = 0;
        edgeGraceTicks = 0;
        fireGateOpen = false;
        stabInit = false;
        VIEW_ROLL.reset();
        lookRoll = 0f;
        if(!seekerOwnsView)com.yourname.radaraddon.client.hmd.HudWorldProjector.setViewRoll(0f);
        if (cameraEntity != null) {
            cameraEntity.discard();
            cameraEntity = null;
        }
        if (mc.player != null) {
            mc.player.getPersistentData().putBoolean("laser_pod_mode", false);
            if(!seekerOwnsView) {
                mc.setCameraEntity(mc.player);
                if (savedCameraType != null) mc.options.setCameraType(savedCameraType);
                if (hasBodyLook) {
                    mc.player.setYRot(bodyYaw);
                    mc.player.setXRot(bodyPitch);
                }
            }
        }
        mouseSlewing = false;
        stabIdleFrames = 0;
        pendingStabYaw = 0f;
        pendingStabPitch = 0f;
        if(!seekerOwnsView)EoMouseInput.BUFFER.clear();
        lastRenderNanos = 0L;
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
            if(!seekerOwnsView)LaserPodFlirEffects.onFlirChanged(false);
        }
        if(!seekerOwnsView)restoreVanillaMouse();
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
        if (EoClientSession.ready()) return;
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

    /** One render-frame drain; vanilla sensitivity is applied before the input interception. */
    private static void stealMouseLook() {
        if (!isActive || mc.player == null || !hasBodyLook || noseControl) return;
        if (MissileChaseCamController.isActive()) return;
        if(fixedLaserPoint()!=null){
            EoMouseInput.BUFFER.clear();SLEW.clear();
            pendingStabYaw=pendingStabPitch=trackSlewYaw=trackSlewPitch=0f;
            movedLastFrame=mouseSlewing=manualIntent=retargetOnRelease=sendRetarget=false;
            return;
        }
        double baseFov = mc.options.fov().get();
        // Pod optics are absolute; at the widest step the mouse feels like the player's own view.
        double gain = EoCameraMath.screenGain(EoCameraMath.REF_FOV * smoothFovMul, baseFov) * slewSensMul;
        float dYaw = (float) (EoMouseInput.BUFFER.takeYaw() * gain);
        float dPitch = (float) (EoMouseInput.BUFFER.takePitch() * gain);
        boolean moving = dYaw != 0f || dPitch != 0f;
        if (moving) lastSlewNanos = System.nanoTime();
        manualIdleSeconds = moving ? 0.0 : manualIdleSeconds + frameSeconds;
        if (moving) manualIntent = true;
        if (movedLastFrame && !moving) {
            if (stabEnabled && followedTarget == null) needsStabRecapture = true;
            if (retargetOnRelease) { sendRetarget = true; retargetOnRelease = false; }
        }
        movedLastFrame = moving;
        if (!moving) return;
        if (followedTarget != null) {
            // Rate-aided slew (TGP point track): the cross keeps riding the target and the mouse moves it
            // relative to the target, so a moving target stays on screen; releasing re-locks where it points.
            retargetOnRelease = true;
            stabEnabled = true;
            trackSlewYaw += dYaw;
            trackSlewPitch += dPitch;
            return;
        }
        mouseSlewing = true;
        if (stabEnabled) {
            pendingStabYaw += dYaw;
            pendingStabPitch += dPitch;
        } else {
            refreshMountBasis(posePartial());
            worldLookDir = slewWorldLook(mountToWorld(bodyIntent ? bodyGoalYaw : yawOffset,
                    bodyIntent ? bodyGoalPitch : pitchOffset), dYaw, dPitch);
            applyGimbalClamp(0f, 0f);
            bodyGoalYaw = yawOffset; bodyGoalPitch = pitchOffset; bodyIntent = true;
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
        cameraEntity.snapTo(cameraTip, lookYaw, lookPitch);
        mc.setCameraEntity(cameraEntity);
    }

    private static void updateCameraEntity() {
        if (cameraEntity == null) {
            spawnCamera();
            return;
        }
        cameraEntity.snapTo(cameraTip, lookYaw, lookPitch);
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
        // The pod keeps its session while the selected seeker renders its own view.
        if (com.yourname.radaraddon.client.display.MissileChaseFeedCapture.isCapturing()) return;
        if (MissileChaseCamController.isActive()) return;
        if (nestedFeedCapture() || camera != mc.gameRenderer.getMainCamera()) return;
        solveRenderPose();
        if (cameraTip == null || cameraTip.lengthSqr() < 1.0) return;
        trySetPositionVS(camera, cameraTip);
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
        if(com.yourname.radaraddon.crew.client.CrewOpticalClient.active()) {
            var frame=com.yourname.radaraddon.crew.client.CrewOpticalClient.frame(partialTick);if(frame==null)return out;
            out[0]=(float)Math.toDegrees(Math.atan2(-frame.forward().x,frame.forward().z));
            out[1]=(float)Math.toDegrees(Math.asin(Mth.clamp(-frame.forward().y,-1,1)));return out;
        }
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
        if (state.isAir()) return out;
        Direction face = RackVsLaunch.facing(state);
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

    private static void refreshMountBasis(float partialTick) {
        if (activePodPos == null || mc.level == null) return;
        if(com.yourname.radaraddon.crew.client.CrewOpticalClient.active()) {
            var frame=com.yourname.radaraddon.crew.client.CrewOpticalClient.frame(partialTick);if(frame==null)return;
            mountForward=frame.forward();mountUp=frame.up();mountRight=mountUp.cross(mountForward).normalize();return;
        }
        BlockState state = mc.level.getBlockState(activePodPos);
        AbstractContraptionEntity ace = null;
        if (wingmanEntityId != 0 && wingmanLocalPod != null
                && mc.level.getEntity(wingmanEntityId) instanceof AbstractContraptionEntity mounted
                && mounted.getContraption() != null) {
            var info = mounted.getContraption().getBlocks().get(wingmanLocalPod);
            if (info == null) return;
            state = info.state();
            ace = mounted;
        }
        if (state == null || state.isAir()) return;
        Direction facing = RackVsLaunch.facing(state);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 up = facing.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, -1) : new Vec3(0, 1, 0);
        if (ace != null) {
            forward = ace.applyRotation(forward, partialTick);
            up = ace.applyRotation(up, partialTick);
        } else {
            Object ship = VsPhysics.shipAt(mc.level, activePodPos);
            if (ship != null) {
                forward = VsPhysics.directionToWorld(ship, forward, true);
                up = VsPhysics.directionToWorld(ship, up, true);
            }
        }
        if (forward == null || up == null || forward.lengthSqr() < 1.0e-10) return;
        mountForward = forward.normalize();
        mountRight = up.cross(mountForward).normalize();
        mountUp = mountForward.cross(mountRight).normalize();
    }

    private static Vec3 mountToWorld(float yaw, float pitch) {
        Vec3 local = dirFromYawPitch(yaw, pitch);
        return mountRight.scale(local.x).add(mountUp.scale(local.y)).add(mountForward.scale(local.z)).normalize();
    }

    private static void refreshPose(float partialTick) {
        if (activePodPos == null || mc.level == null) return;
        BlockState state;
        Vec3 mountPos;
        Object ship = null;
        AbstractContraptionEntity wingmanAce = null;
        boolean onWingman = false;
        if(com.yourname.radaraddon.crew.client.CrewOpticalClient.active()) {
            var frame=com.yourname.radaraddon.crew.client.CrewOpticalClient.frame(partialTick);if(frame==null)return;
            // The shared exact-cell geometry supplies the actual seeker tip even when its world cell is air.
            state=mc.level.getBlockState(activePodPos);mountPos=frame.origin();
        } else if (wingmanEntityId != 0 && wingmanLocalPod != null) {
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
            if (state.isAir()) return;
            double sx = activePodPos.getX() + 0.5;
            double sy = activePodPos.getY() + 0.5;
            double sz = activePodPos.getZ() + 0.5;
            mountPos = new Vec3(sx, sy, sz);
            ship = VsPhysics.shipAt(mc.level, activePodPos);
            if (ship != null) {
                Vec3 w = VsPhysics.pointToWorld(ship, mountPos, true);
                if (w != null) mountPos = w;
            }
        }

        float[] base = computeShipBaseAngles(partialTick);
        refreshMountBasis(partialTick);
        float baseYaw = base[0];
        float basePitch = base[1];

        if (followedTarget == null) { trackSlewYaw = 0f; trackSlewPitch = 0f; }
        if (!noseControl && followedTarget != null && !mouseSlewing) {
            // Interpolated between 10 Hz observations; falls back to the old resolution below.
            Vec3 smooth = com.yourname.radaraddon.client.eo.EoTrackFollow.point(mc,
                    com.yourname.radaraddon.client.eo.EoClientSession.state(),
                    com.yourname.radaraddon.client.eo.EoClientSession.observationFresh(), partialTick);
            Vec3 point = followedTarget.point();
            if (followedTarget.kind() == com.yourname.radaraddon.eo.OpticalTargetKind.SHIP) {
                Object targetShip = VsPhysics.shipById(mc.level, followedTarget.shipId());
                point = targetShip == null ? null : VsPhysics.pointToWorld(targetShip, point, true);
            } else if (followedTarget.kind() != com.yourname.radaraddon.eo.OpticalTargetKind.WORLD_POINT) {
                point = aimPoint;
            }
            Vec3 fixed=fixedLaserPoint();
            if(fixed!=null)point=fixed;
            else if (smooth != null) point = smooth;
            if (point != null) { stabPoint = point; stabPointValid = true; }
        }

        if (noseControl) {
            var sight = com.yourname.radaraddon.testflight.craft.client.CraftClient.podSight();
            if (sight == null || sight.lengthSqr() < 1e-8) sight = mountForward;
            // Keep the reticle on the world-space pilot target. Clamp only the gimbal handover.
            worldLookDir = sight;
            applyGimbalClamp(baseYaw, basePitch);
            worldLookDir = sight;
        } else if (stabEnabled || followedTarget != null) {
            // 每帧先回看落点，鼠标增量叠在稳定视线之上，拨杆时也不松开。
            if (stabPointValid) {
                Vec3 from = computeTipPos(state, mountPos, ship, worldLookDir, wingmanAce, partialTick);
                Vec3 to = stabPoint.subtract(from);
                if (to.lengthSqr() > 1e-8) {
                    worldLookDir = to.normalize();
                }
            }
            if (followedTarget != null && (trackSlewYaw != 0f || trackSlewPitch != 0f)) {
                worldLookDir = slewWorldLook(worldLookDir, trackSlewYaw, trackSlewPitch);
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
                if (needsStabRecapture || System.nanoTime() - lastAreaSampleNanos >= 100_000_000L) {
                    captureStabPoint(tipForCap, worldLookDir, ship);
                } else if (stabPointValid) {
                    double range = Math.max(8.0, stabPoint.distanceTo(tipForCap));
                    stabPoint = tipForCap.add(worldLookDir.scale(range));
                    stabPointValid = true;
                }
                needsStabRecapture = false;
            } else {
                boolean hit = applyGimbalClamp(baseYaw, basePitch);
                if (hit) {
                    Vec3 from = computeTipPos(state, mountPos, ship, worldLookDir, wingmanAce, partialTick);
                    double range = Math.max(8.0, stabPoint.distanceTo(from));
                    Vec3 tipNow = computeTipPos(state, mountPos, ship, worldLookDir, wingmanAce, partialTick);
                    stabPoint = tipNow.add(worldLookDir.scale(range));
                }
            }
            mouseSlewing = false;
        } else {
            // —— BODY：相对机体，跟机头走 ——
            worldLookDir = mountToWorld(bodyIntent ? bodyGoalYaw : yawOffset, bodyIntent ? bodyGoalPitch : pitchOffset);
            applyGimbalClamp(baseYaw, basePitch);
            stabPointValid = false;
        }

        if (enforceMechanical && !noseControl) {
            if (manualIntent && manualIdleSeconds >= .1 - 1e-9 && followedTarget == null) {
                yawOffset = frameMechanicalYaw; pitchOffset = frameMechanicalPitch;
                worldLookDir = mountToWorld(yawOffset, pitchOffset);
                bodyIntent = manualIntent = false;
                stabPointValid = false;
                needsStabRecapture = stabEnabled;
            }
            var actual = EoCameraMath.limitGimbal(frameMechanicalYaw, frameMechanicalPitch,
                    yawOffset, pitchOffset, frameSeconds, followedTarget != null || getZoomLevel() < 2
                            ? EoCameraMath.POD_GIMBAL_RATE : EoCameraMath.opticalRate(150,
                            EoCameraMath.screenGain(EoCameraMath.POD_FOV[0], smoothFovMul * EoCameraMath.REF_FOV)));
            mechanicalLimited = Math.abs(actual.yaw() - yawOffset) > 1e-5 || Math.abs(actual.pitch() - pitchOffset) > 1e-5;
            yawOffset = (float) actual.yaw(); pitchOffset = (float) actual.pitch();
            worldLookDir = mountToWorld(yawOffset, pitchOffset);
            if (!mechanicalLimited) { manualIntent = false; bodyIntent = false; }
        }

        lookDir = worldLookDir.normalize();
        float[] cam = yawPitchFromDir(lookDir);
        lookYaw = cam[0];
        lookPitch = cam[1];
        // Once per rendered frame (the render-tick pass); other refreshes keep the frame's roll.
        if (enforceMechanical) {
            lookRoll = (float) VIEW_ROLL.update(lookDir.x, lookDir.y, lookDir.z, lookYaw, lookPitch, frameSeconds);
        }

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
        // Camera only. Leave tracking, laser and launch rays on the physical optic.
        cameraTip = tipPos;
        if (ship != null && isRackView() && !com.yourname.radaraddon.crew.client.CrewOpticalClient.active())
            cameraTip = clearRackCamera(tipPos, ship, state, lookDir);
        else RACK_CLEARANCE.reset();
    }

    /** II 型镜头在光学头；旧吊舱沿瞄准短推出。 */
    private static Vec3 computeTipPos(BlockState state, Vec3 mountPos, Object ship, Vec3 look,
                                      AbstractContraptionEntity ace, float partialTick) {
        if(com.yourname.radaraddon.crew.client.CrewOpticalClient.active()) {
            var frame=com.yourname.radaraddon.crew.client.CrewOpticalClient.frame(partialTick);return frame==null?mountPos:frame.origin();
        }
        Vec3 mount = mountPos;
        if (ace == null && state != null && !(state.getBlock() instanceof LaserTargetingPodBlock)
                && mc.level != null && activePodPos != null) {
            Vec3 local = RackVsLaunch.localOpticalOrigin(activePodPos, state, RackVsLaunch.facing(state));
            Vec3 world = ship == null ? local : VsPhysics.pointToWorld(ship, local, true);
            return world == null ? mountPos : world;
        }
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
            Vec3 shift = new Vec3(pod.getShiftX() / 16.0, pod.getShiftY() / 16.0, pod.getShiftZ() / 16.0);
            Vec3 worldShift = ship == null ? shift : VsPhysics.directionToWorld(ship, shift, true);
            if (worldShift != null) mount = mount.add(worldShift);
        }
        return EoOptics.opticalTip(state, mount, look, ship, mountForward);
    }

    private static Vec3 clearRackCamera(Vec3 tip, Object ship, BlockState state, Vec3 look) {
        long id = VsPhysics.shipId(ship);
        if (id == 0 || id == -1) return tip;
        Vec3 forward = com.yourname.radaraddon.testflight.craft.client.CraftClient.podForward(ship);
        if (forward != null) forward = VsPhysics.directionToLocal(ship, forward, true);
        if (forward == null) forward = Vec3.atLowerCornerOf(RackVsLaunch.facing(state).getNormal());
        Vec3 right = new Vec3(-forward.z, 0, forward.x).normalize();
        if (right.lengthSqr() < .5) return tip;
        if (enforceMechanical) {
            var bounds = VsPhysics.localBounds(ship);
            Vec3 ray = VsPhysics.directionToLocal(ship, look, true);
            if (bounds == null || ray == null || !(ray.lengthSqr() > 1e-8)) {
                RACK_CLEARANCE.reset();
                return tip;
            }
            Vec3 local = RackVsLaunch.localOpticalOrigin(activePodPos, state, RackVsLaunch.facing(state));
            Vec3 step = ray.normalize().scale(32);
            double lateral = Vec3.atCenterOf(activePodPos).subtract(bounds.getCenter()).dot(right);
            RACK_CLEARANCE.update(id, activePodPos.asLong(), lateral, frameSeconds, (side, down) -> {
                Vec3 from = local.add(right.x * side, -down, right.z * side);
                return WorldShipRayClip.clipShipyard(mc.level, id, from, from.add(step)) != null;
            });
        }
        if (RACK_CLEARANCE.side == 0 && RACK_CLEARANCE.down == 0) return tip;
        Vec3 shift = VsPhysics.directionToWorld(ship, new Vec3(right.x * RACK_CLEARANCE.side,
                -RACK_CLEARANCE.down, right.z * RACK_CLEARANCE.side), true);
        return shift == null ? tip : tip.add(shift);
    }

    public static boolean isRackView() {
        if(com.yourname.radaraddon.crew.client.CrewOpticalClient.active())return true;
        return wingmanEntityId == 0 && activePodPos != null && mc.level != null
                && !(mc.level.getBlockState(activePodPos).getBlock() instanceof LaserTargetingPodBlock);
    }

    private static float yawLimit() { return isRackView() ? 60f : LaserTargetingPodBlockEntity.MAX_YAW; }
    private static float minPitch() { return isRackView() ? -60f : LaserTargetingPodBlockEntity.MIN_PITCH; }
    /** Pods sweep over the top past the nadir; a wingman's pod device still stops at straight down. */
    private static float maxPitch() {
        if (isRackView()) return 60f;
        return wingmanEntityId != 0 ? LaserTargetingPodBlockEntity.MAX_PITCH : LaserTargetingPodBlockEntity.OVER_PITCH;
    }
    /** HUD gimbal box: the pitch range this view can use. */
    public static float gimbalMaxPitch() { return maxPitch(); }

    /** @return 是否撞到万向节限位 */
    private static boolean applyGimbalClamp(float baseYaw, float basePitch) {
        // Nearest normal or over-the-top pose: through the nadir the yaw axis does not flip 180 degrees.
        double[] solved = com.yourname.radaraddon.eo.EoGimbalMath.solve(worldLookDir.dot(mountRight),
                worldLookDir.dot(mountUp), worldLookDir.dot(mountForward), yawOffset, pitchOffset,
                yawLimit(), minPitch(), maxPitch());
        float cYaw = (float) solved[0];
        float cPitch = (float) solved[1];
        boolean hitLimit = solved[2] > 0;
        if (hitLimit) {
            worldLookDir = mountToWorld(cYaw, cPitch);
        }
        yawOffset = cYaw;
        pitchOffset = cPitch;
        if (hitLimit && isStabEnabled()) {
            maybeLogStab("gimbal-limit");
        }
        return hitLimit;
    }

    /**
     * 采真实表面并跳过本船；打空保留方向，不生成可发射的虚构落点。
     */
    private static void captureStabPoint(Vec3 from, Vec3 dir, Object ownShip) {
        if (mc.level == null || from == null || dir == null) return;
        Vec3 d = dir.normalize();
        long ownId = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        Vec3 end = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, from, end, ownId);
        lastAreaSampleNanos = System.nanoTime();
        if (hit == null || hit.miss()) {
            stabPointValid = false;
            return;
        }
        Vec3 chosen = hit.location();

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

    public static void toggleStab() {
        stabEnabled = !stabEnabled;
        mouseSlewing = false;
        stabIdleFrames = 0;
        pendingStabYaw = 0f;
        pendingStabPitch = 0f;
        if (stabEnabled) {
            refreshMountBasis(posePartial());
            worldLookDir = mountToWorld(yawOffset, pitchOffset);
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

    /** Screen-axis movement; horizontal sensitivity stays usable when looking almost straight down. */
    private static Vec3 slewWorldLook(Vec3 dir, float dYawDeg, float dPitchDeg) {
        if (dir == null || dir.lengthSqr() < 1e-8) dir = new Vec3(0, 0, 1);
        float[] angles = yawPitchFromDir(dir.normalize());
        // Near the zenith/nadir, or while the picture is rolled, move along the picture's own axes: yaw/pitch
        // there would swing the sight around the pole instead of where the mouse points.
        if (Math.abs(VIEW_ROLL.roll()) > 0.5 || Math.abs(angles[1]) > 75f) {
            Vec3 d = dir.normalize();
            double[] n = VIEW_ROLL.slew(d.x, d.y, d.z, dYawDeg, dPitchDeg);
            return new Vec3(n[0], n[1], n[2]);
        }
        var next = EoCameraMath.slewScreenIntent(angles[0], angles[1], dYawDeg, dPitchDeg);
        return dirFromYawPitch((float) next.yaw(), (float) next.pitch());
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
        // The mount already uses the interpolated ship pose. A second frame-based filter drags the lens.
        tipPosStable = tipPos = rawPos;
        stabInit = true;
    }

    private static float wrapYaw(float yaw) {
        while (yaw > 180f) yaw -= 360f;
        while (yaw < -180f) yaw += 360f;
        return yaw;
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        requestedSeat = -1;
        EoClientSession.resetLocal();
        LASER_COMMAND.reset();
        if (isActive) finishExit();
        LaserPodTrackClient.clear();
        EoMouseInput.BUFFER.clear();
        SLEW.clear();
        followedTarget = null;
        lastPodMunitionId = -1;
        lastPodMunitionUuid = null;
        lastOpticalTick = -1L;
        lastOpticalAck = Long.MIN_VALUE;
    }

    /**
     * The pod view is first person only: in third person the camera sits behind the pod's camera entity and shows the
     * aircraft under the pod HUD (user 10-21). F5 or a vehicle mod switching the view is undone every tick and frame.
     */
    /** A pre-cued entry tells the server its new sight as soon as the EO session is confirmed. */
    private static boolean preCueAimPending;

    private static void holdFirstPerson() {
        if (isActive && mc.options.getCameraType() != CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    @SubscribeEvent
    public static void onRenderTickFirstPerson(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) holdFirstPerson();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        holdFirstPerson();
        if (isActive && preCueAimPending && EoClientSession.ready()) {
            preCueAimPending = false;
            sendCurrentAim();
        }
        if (exitGuardTicks > 0) exitGuardTicks--;
        if (fireSuppressTicks > 0) fireSuppressTicks--;
        if (cameraRestoreTicks > 0) {
            cameraRestoreTicks--;
            if (!isActive && mc.player != null) {
                mc.setCameraEntity(mc.player);
            }
        }
        if (!isActive) {
            com.yourname.radaraddon.client.eo.EoTgpCues.reset();
            return;
        }
        if (localSight() && flirMode && (!sameSeat() || (mc.player.tickCount % 20 == 0 && !equippedPod()))) {
            flirMode = false;
            if (!MissileChaseCamController.isActive()) LaserPodFlirEffects.onFlirChanged(false);
        }
        com.yourname.radaraddon.client.eo.EoTgpCues.tick();
        if (mc.player != null && (mc.player.tickCount % 10) == 0) {
            MitlFlightRoster.harvestLocal();
        }
        if (MissileChaseCamController.isMitlSteer()) LaserPodTrackClient.tick();
        {
            var optical = EoClientSession.state();
            if (optical != null && (optical.tick != lastOpticalTick || optical.ackSeq != lastOpticalAck)) {
                lastOpticalTick = optical.tick;
                lastOpticalAck = optical.ackSeq;
                lasing = optical.laser;
                lockedShipId = optical.shipId;
                aimPoint = optical.aim;
                aimRange = tipPos.distanceTo(aimPoint);
                if (!noseControl && !movedLastFrame && !retargetOnRelease && !sendRetarget && optical.ackSeq >= followBlockedUntilSeq
                        && !"ACQUIRING".equals(optical.trackState)) {
                    // The re-lock (or its refusal) has landed: the new track point is under the cross.
                    trackSlewYaw = 0f; trackSlewPitch = 0f;
                    if ("TRACKING".equals(optical.trackState)) followedTarget = optical.target;
                    else if ("MEMORY".equals(optical.trackState) && mc.level != null)
                        followedTarget = com.yourname.radaraddon.eo.OpticalTargetRef.world(mc.level.dimension().location(), optical.aim);
                    else followedTarget = null;
                    followBlockedUntilSeq = -1L;
                }
                boolean thermal = optical.channel == 1;
                if (!localSight() && thermal != flirMode) { flirMode = thermal; LaserPodFlirEffects.onFlirChanged(flirMode); }
            }
        }
        // 弹头 MITL 占用镜头时，吊舱会话保留但不抢相机/按键
        if (MissileChaseCamController.isActive()) return;
        if (mc.player == null || mc.level == null) {
            finishExit();
            return;
        }

        if (wingmanEntityId != 0) {
            if (edgeGraceTicks > 0) edgeGraceTicks--;
            if (edgeGraceTicks <= 0 && wingmanAtLoadEdge()) {
                exit();
                onFeedback("§e已到加载边界，返回站台");
                return;
            }
        }
        suppressForeignKeys();
        // 冻结快捷栏，防止滚轮/数字键切物品
        if (mc.player != null) {
            mc.player.getInventory().selected = frozenHotbarSlot;
        }

        long win = mc.getWindow().getWindow();
        boolean esc = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS;
        if (esc && !wasEscDown && !(mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen)) exit();
        wasEscDown = esc;

        if (mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen) { sendCurrentAim(); return; }
        boolean panel = EoKeys.down(EoKeys.PANEL);
        if (panel && !wasPanelDown) {
            EoMouseInput.BUFFER.clear(); SLEW.clear();
            manualIntent = bodyIntent = mechanicalLimited = false;
            stabPointValid = false; needsStabRecapture = stabEnabled;
            wasPanelDown = true;
            mc.setScreen(new EoControlScreen());
            sendCurrentAim();
            return;
        }
        wasPanelDown = panel;
        // L is processed before F: a combined tap must not begin an ordinary delayed capture first.
        handleLaserKey();
        boolean f = EoKeys.down(EoKeys.TRACK);
        // Latched press too: a tap shorter than a client tick (or ticks run back to back after a stall) still counts.
        boolean fPressed = EoKeyLatch.consume(EoKeys.TRACK) || f && !wasFDown;
        // One lock key, as in War Thunder: press to track what is under the cross, press again to release.
        // Only an established track is released; pressing during a slow (far) capture or in memory restarts the
        // capture instead of silently cancelling it. G always releases.
        boolean untrackByF = false;
        if (fPressed && activePodPos != null) {
            var st = EoClientSession.state();
            if (!EoClientSession.ready()) {
                if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("光电会话连接中，稍后再锁定"), true);
            } else if (releaseLaserOrTrack(st)) {
                untrackByF = true;
            } else {
                sendCurrentAim(); EoClientSession.action(EoAction.TRACK);
                followBlockedUntilSeq = EoClientSession.lastSentSequence();
            }
        }
        wasFDown = f;
        boolean x = EoKeys.down(EoKeys.DECLUTTER);
        if (x && !wasDeclutterDown) {
            com.yourname.radaraddon.client.eo.EoTgpHud.toggleDeclutter();
            com.yourname.radaraddon.client.eo.EoTgpClientConfig.setFullHud(com.yourname.radaraddon.client.eo.EoTgpHud.full());
        }
        wasDeclutterDown = x;
        boolean g = EoKeys.down(EoKeys.UNTRACK);
        if ((EoKeyLatch.consume(EoKeys.UNTRACK) || g && !wasGDown || untrackByF) && activePodPos != null) {
            sendCurrentAim(); EoClientSession.action(EoAction.UNTRACK);
            followBlockedUntilSeq = EoClientSession.lastSentSequence();
            stabPoint = tipPos.add(worldLookDir.scale(Math.max(8.0, aimRange)));
            stabPointValid = aimRange > 0.0;
            followedTarget = null;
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

        // M = GPS point from the pod (server uses its own track / boresight ground point). Wingman M stays "goto".
        boolean gpsKey = wingmanEntityId == 0 && EoKeys.down(EoKeys.GPS);
        if (gpsKey && !wasGpsKeyDown && EoClientSession.ready()) {
            sendCurrentAim(); EoClientSession.action(EoAction.DESIGNATE_GPS);
        }
        wasGpsKeyDown = gpsKey;

        boolean t = EoKeys.down(KeyBindings.HUD_EO);
        if (t && !wasTDown) {
            exit();
            return;
        }
        wasTDown = t;

        // N = CCD / FLIR 热成像
        boolean n = EoKeys.down(EoKeys.CHANNEL);
        if (localSight()) {
            drain(EoKeys.CHANNEL);
            if (n && !wasNDown) {
                if (flirMode || equippedPod()) {
                    flirMode = !flirMode;
                    LaserPodFlirEffects.onFlirChanged(flirMode);
                    feedbackMsg = flirMode ? "框内热像已开启" : "框内热像已关闭";
                } else feedbackMsg = "需要本机光电吊舱";
                feedbackUntilMs = System.currentTimeMillis() + 1200;
            }
        } else if (n && !wasNDown) {
            if (flirMode && !LaserPodFlirEffects.isBlackHot()) {
                // Polarity is display-only: no server round trip, the IR channel stays as it is.
                LaserPodFlirEffects.setBlackHot(true);
                feedbackMsg = "IR BHOT";
            } else {
                if (flirMode) LaserPodFlirEffects.setBlackHot(false);
                EoClientSession.action(EoAction.CHANNEL);
                if (flirMode) {
                    LaserPodFlirEffects.resetChainFailure();
                }
                LaserPodFlirEffects.onFlirChanged(flirMode);
                feedbackMsg = flirMode ? "TV" : "IR WHOT";
            }
            feedbackUntilMs = System.currentTimeMillis() + 1200;
            com.yourname.radaraddon.client.eo.EoTgpClientConfig.setBlackHot(LaserPodFlirEffects.isBlackHot());
        }
        wasNDown = n;

        // V = 进入最近/上一枚吊舱弹药弹头视角
        boolean v = EoKeys.down(EoKeys.SEEKER);
        if (v && !wasVDown) {
            tryEnterSeeker();
        }
        wasVDown = v;

        boolean bl = EoKeys.down(EoKeys.PREVIOUS);
        boolean br = EoKeys.down(EoKeys.NEXT);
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
                updateNoseControl();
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
        int aimEvery = 1;
        if (++syncCooldown >= aimEvery && activePodPos != null) {
            syncCooldown = 0;
            sendCurrentAim();
        }
    }

    private static long renderPoseFrame;
    private static long solvedPoseFrame = -1L;

    private static boolean laserEnabled(com.yourname.radaraddon.eo.net.EoStatePacket state){
        return LASER_COMMAND.enabled(state!=null&&state.laserEnabled,state==null?-1:state.ackSeq);
    }
    private static Vec3 fixedLaserPoint(){
        var state=EoClientSession.state();
        return state!=null&&laserEnabled(state)&&!LASER_COMMAND.awaiting(state.ackSeq)
                &&state.ackSeq>=followBlockedUntilSeq?state.laserHold:null;
    }
    private static boolean releaseLaserOrTrack(com.yourname.radaraddon.eo.net.EoStatePacket state){
        if(state==null||state.ackSeq<followBlockedUntilSeq)return false;
        return laserEnabled(state)?fixedLaserPoint()!=null:"TRACKING".equals(state.trackState);
    }
    private static void handleLaserKey(){
        boolean down=EoKeys.down(EoKeys.LASER);
        boolean pressed=EoKeyLatch.consume(EoKeys.LASER)||down&&!wasLaseKeyDown;
        wasLaseKeyDown=down;
        if(!pressed||activePodPos==null)return;
        if(!EoClientSession.ready()){onFeedback("§e光电会话连接中，稍后再操作激光");return;}
        boolean enabled=!laserEnabled(EoClientSession.state());
        sendCurrentAim();EoClientSession.action(EoAction.LASER);
        followBlockedUntilSeq=EoClientSession.lastSentSequence();
        LASER_COMMAND.command(enabled,followBlockedUntilSeq);
        followedTarget=null;retargetOnRelease=sendRetarget=false;trackSlewYaw=trackSlewPitch=0f;
        stabPointValid=false;needsStabRecapture=stabEnabled;
        if(!enabled)lasing=false;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !isActive) return;
        if (MissileChaseCamController.isActive()) return;
        long now = System.nanoTime();
        frameSeconds = lastRenderNanos == 0L ? 1.0 / 60.0 : EoCameraMath.deltaSeconds(lastRenderNanos, now);
        lastRenderNanos = now;
        smoothFovMul = (float) EoCameraMath.smoothZoomLog(smoothFovMul, targetFovMul, frameSeconds);
        updateNoseControl();
        frameMechanicalYaw = yawOffset; frameMechanicalPitch = pitchOffset;
        renderPoseFrame++;
        if (!(mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen)) stealMouseLook();
        updateCameraEntity();
    }

    /** Camera.setup runs after VS updates render transforms; solve only once across render passes. */
    private static void solveRenderPose() {
        if (solvedPoseFrame == renderPoseFrame) return;
        solvedPoseFrame = renderPoseFrame;
        enforceMechanical = true;
        try {
            refreshPose();
        } finally {
            enforceMechanical = false;
        }
        // Re-lock once the hand has rested briefly, not on every gap between mouse events of one slew.
        if (sendRetarget && fixedLaserPoint()==null && !mechanicalLimited && manualIdleSeconds >= .12) {
            sendRetarget = false;
            sendCurrentAim(); EoClientSession.action(EoAction.TRACK);
            followBlockedUntilSeq = EoClientSession.lastSentSequence();
        }
        updateCameraEntity();
        // 按渲染帧插值 FOV，避免 20tps 阶跃导致缩放发卡
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!isActive) return;
        if (com.yourname.radaraddon.client.display.MissileChaseFeedCapture.isCapturing()) return;
        if (MissileChaseCamController.isActive()) {
            com.yourname.radaraddon.client.hmd.HudWorldProjector.setViewRoll(0f);
            return;
        }
        if (nestedFeedCapture() || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        solveRenderPose();
        event.setYaw(lookYaw);
        event.setPitch(lookPitch);
        // Roll belongs to the pod picture only, never to a display feed rendered inside this frame.
        if (!nestedFeedCapture()) {
            event.setRoll(lookRoll);
            com.yourname.radaraddon.client.hmd.HudWorldProjector.setViewRoll(lookRoll);
        }
        forceCameraToPod(event.getCamera());
    }

    private static boolean nestedFeedCapture() {
        return com.yourname.radaraddon.client.display.PeriscopeFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.display.DesignatorFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.display.FcrBarrelFeedCapture.isCapturing()
                || com.yourname.radaraddon.client.display.WingmanEoFeedCapture.isCapturing();
    }

    private static void trySetPositionVS(net.minecraft.client.Camera camera, Vec3 tip) {
        if (camera == null || tip == null) return;
        try {
            CameraPositions.set(camera, tip);
        } catch (ReflectiveOperationException | RuntimeException e) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[EO] Camera position update failed", e);
            exit();
            if (mc.player != null) mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("光电相机定位失败，已退出视角"), true);
        }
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
            drain(KeyBindings.HUD_EO);
        }
        try {
            drain(mc.options.keyChat);
            drain(mc.options.keyCommand);
        } catch (Throwable ignored) {
        }
        if (mc.screen != null && !(mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen)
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
        if (mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen) return;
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
        if (event.getScreen() instanceof com.yourname.radaraddon.client.eo.EoPanelScreen || event.getScreen() == null) return;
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
        if (mc.screen instanceof com.yourname.radaraddon.client.eo.EoPanelScreen) return;
        if (Screen.hasShiftDown()) {
            int size = rackSlots == null ? 0 : rackSlots.size();
            selectedRack = EoWeapons.cycleRack(selectedRack, size, event.getScrollDelta());
            updateNoseControl();
            EoWeapons.sendSelect(activePodPos, selectedRack, size);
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
        com.yourname.radaraddon.client.eo.EoTgpClientConfig.setSlewSensMul(slewSensMul);
        onFeedback(String.format("§a灵敏度 %.2f", slewSensMul));
    }

    private static void applyTgpPrefs() {
        com.yourname.radaraddon.client.eo.EoTgpHud.setFull(com.yourname.radaraddon.client.eo.EoTgpClientConfig.fullHud());
        LaserPodFlirEffects.setBlackHot(com.yourname.radaraddon.client.eo.EoTgpClientConfig.blackHot());
        setSlewSensitivity(com.yourname.radaraddon.client.eo.EoTgpClientConfig.slewSensMul());
    }

    /** One wheel notch = one optics step (WIDE/MED/NAR...), like a real pod's field-of-view switch. */
    private static void applyZoomScroll(double scrollDelta) {
        double[] steps = EoCameraMath.wheelSteps(zoomWheelRemainder, scrollDelta);
        zoomWheelRemainder = steps[1];
        if (steps[0] == 0.0) return;
        int level = EoCameraMath.levelOfFovMul(targetFovMul) + (int) steps[0];
        level = Mth.clamp(level, 0, EoCameraMath.POD_FOV.length - 1);
        if (level >= 2 && getZoomLevel() < 2 && !stabEnabled) toggleStab();
        targetFovMul = Mth.clamp((float) EoCameraMath.fovMulOfLevel(level), MIN_FOV, MAX_FOV);
    }

    public static int getZoomLevel() { return EoCameraMath.levelOfFovMul(targetFovMul); }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!isActive) return;
        if (com.yourname.radaraddon.client.display.MissileChaseFeedCapture.isCapturing()) return;
        if (mc.getCameraEntity() != cameraEntity) return;
        // Fixed pod optics, independent of the player's FOV setting and speed effects.
        event.setFOV(EoCameraMath.REF_FOV * smoothFovMul);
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
