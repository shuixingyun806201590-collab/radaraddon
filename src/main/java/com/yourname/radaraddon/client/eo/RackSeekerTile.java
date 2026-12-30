package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.MitlFlightRoster;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.RackClearance;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import java.util.Locale;
import java.util.UUID;
import org.joml.Matrix4f;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The selected weapon's own seeker while it is still on the rack, in a small top-right picture (the Maverick
 * "weapon video" of a jet cockpit).
 * <ul>
 *   <li>Cockpit: caged on boresight until I uncages it; then the mouse slews the head (±60°), F locks (track plus
 *   weapon acquire on the rack's own seeker session), the fire key releases. A laser round is refused by the server.</li>
 *   <li>Targeting pod: the head is slaved to the pod's line of sight; lock and release stay with the pod.</li>
 * </ul>
 * In mouse flight, short T opens this video alongside the smooth wing-side camera. The aircraft keeps mouse ownership;
 * the free seeker follows its flight aim, while a confirmed/pending track keeps the selected target.
 * The mouse target, aircraft nose and actual seeker axis remain separate. Top-level: tick, render and input hooks read it.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RackSeekerTile {
    /** Seeker field of view, degrees (a narrow imaging head). */
    public static final float FOV = 8f;

    private static BlockPos rack;
    private static String label = "";
    private static boolean slaved, controlling, sessionOurs, acquirePending, aimDirty;
    private static boolean flightFollowing;
    private static Object level;
    private static UUID ownSession;
    private static boolean ownFlightSession;
    private static long sessionStartedNanos;
    private static final long CONNECT_TIMEOUT_NANOS = 5_000_000_000L;
    private static final RackFlightFollowState flightState = new RackFlightFollowState();
    private static final EoLaserCommandState laserState = new EoLaserCommandState();
    private static Vec3 flightLook;
    /** Server zoom matching the tile's narrow head: the server sizes the sensor (resolution, gate) from it. */
    private static final float ZOOM = FOV / 70f;
    private static float yaw, pitch;
    private static long lastAimMs;
    private static boolean wasF, wasG, wasL;
    private static Vec3 eye, look, frameUp;
    private static final Matrix4f flightView = new Matrix4f();
    private static final RackSeekerProjection flightProjection = new RackSeekerProjection();
    private static long projectedAt;

    private RackSeekerTile() {}

    public static boolean active() { return rack != null; }
    private static final RackClearance clearance = new RackClearance();
    private static long lastPose;
    private static boolean thermal, wasN;
    private static int thermalSeat = -1;

    // Short T owns the main photo frame by default, or the fixed-pose feed on legacy clients.
    // I can uncage a seeker independently and must never engage the flight assist.
    public static boolean controlling() {
        return uncaged() || FlightPhotoView.cinematic() && FlightPhotoView.selected() && CraftClient.ownsView();
    }
    private static boolean uncaged() { return rack != null && controlling && !slaved; }
    public static boolean shortControl() {
        return FlightPhotoView.selected() && (FlightPhotoView.cinematic() || flightFollowing)
                && controlling() && CraftClient.ownsView();
    }
    private static boolean ballistic(byte kind) {
        return LaserPodRackScan.isRocketKind(kind) || LaserPodRackScan.isDumbBombKind(kind);
    }
    public static boolean followNose() {
        if (!shortControl()) return false;
        var station = FlightPhotoWeapons.selected();
        if (FlightPhotoOptics.turretTracking()) return false;
        return followsInput(station, station == null && FlightPhotoWeapons.cannonDirect());
    }

    static boolean followsInput(LaserPodRackEntry station, boolean guns) {
        return station == null ? guns : ballistic(station.kind());
    }

    public static void resetShortView() {
        clearance.reset();
        lastPose = 0;
        thermal = false;
        thermalSeat = -1;
        wasN = false;
    }

    public static void enterShortView() {
        resetShortView();
        // A previous full-screen pod channel press must not toggle the new short-T session.
        while (EoKeys.CHANNEL.consumeClick()) {}
        wasN = EoKeys.down(EoKeys.CHANNEL);
    }

    public static boolean localThermal() {
        var mc = Minecraft.getInstance();
        return thermal && mc.player != null && mc.player.getVehicle() != null
                && mc.player.getVehicle().getId() == thermalSeat && shortControl();
    }

    private static void tickShortView(Minecraft mc) {
        if (!shortControl()) { resetShortView(); return; }
        boolean down = EoKeys.down(EoKeys.CHANNEL);
        boolean toggle = (EoKeys.CHANNEL.consumeClick() || down && !wasN) && mc.screen == null && mc.isWindowActive();
        while (EoKeys.CHANNEL.consumeClick()) {}
        wasN = down;
        if (thermal && !localThermal()) thermal = false;
        if (toggle && thermal) { thermal = false; return; }
        if (!toggle && (!thermal || mc.player.tickCount % 20 != 0)) return;
        Object ship = VsPhysics.seatedShip(mc.player);
        long id = VsPhysics.shipId(ship);
        thermal = ship != null && id != 0 && id != -1 && FlightPhotoSource.hasPod(mc, ship, id);
        thermalSeat = thermal ? mc.player.getVehicle().getId() : -1;
        if (toggle && !thermal) say(mc, "§e需要本机光电吊舱");
    }

    /** Ray and offset stay in the carrier frame. Never change the launch or lock origin. */
    public static Vec3 clearCamera(Object ship, Vec3 origin, Vec3 direction, double dt) {
        var mc = Minecraft.getInstance();
        var selected = shortControl() ? FlightPhotoWeapons.selected() : null;
        long id = VsPhysics.shipId(ship);
        if (selected == null || id == 0 || id == -1 || id != VsPhysics.shipId(VsPhysics.seatedShip(mc.player))) {
            clearance.reset();
            return origin;
        }
        var bounds = VsPhysics.localBounds(ship);
        Vec3 forward = CraftClient.podForward(ship);
        Vec3 nose = forward == null ? null : VsPhysics.directionToLocal(ship, forward, true);
        Vec3 local = VsPhysics.pointToLocal(ship, origin, true);
        Vec3 ray = VsPhysics.directionToLocal(ship, direction, true);
        if (bounds == null || nose == null || local == null || ray == null || !(ray.lengthSqr() > 1e-8)) return origin;
        Vec3 wing = new Vec3(-nose.z, 0, nose.x).normalize();
        if (!(wing.lengthSqr() > .5)) return origin;
        Vec3 step = ray.normalize().scale(32);
        var mount = selected.rackPos();
        double side = Vec3.atCenterOf(mount).subtract(bounds.getCenter()).dot(wing);
        clearance.update(id, mount.asLong(), side, dt, (x, down) -> {
            Vec3 from = local.add(wing.x*x, -down, wing.z*x);
            return WorldShipRayClip.clipShipyard(mc.level, id, from, from.add(step)) != null;
        });
        if (clearance.side() == 0 && clearance.down() == 0) return origin;
        Vec3 shift = VsPhysics.directionToWorld(ship, wing.scale(clearance.side()).add(0, -clearance.down(), 0), true);
        return shift == null ? origin : origin.add(shift);
    }
    /** State only: nested video rendering temporarily releases CraftClient's view, not this session. */
    public static boolean flightFollowing() { return flightFollowing && uncaged(); }

    /** Shared F/G bindings belong to the seeker while it is controlled, including remapped keys. */
    public static boolean ownsBinding(KeyMapping key) {
        return FlightPhotoOptics.ownsBinding(key) || uncaged() && (key.getKey().equals(EoKeys.TRACK.getKey())
                || key.getKey().equals(EoKeys.UNTRACK.getKey())
                || flightFollowing && key.getKey().equals(EoKeys.LASER.getKey()));
    }

    private static boolean ownsSession() {
        return sessionOurs && rack != null && rack.equals(EoClientSession.position())
                && ownSession != null && ownSession.equals(EoClientSession.sessionId());
    }

    private static void beginOwnSession() {
        EoClientSession.beginSubview(rack, flightFollowing);
        ownFlightSession = flightFollowing;
        laserState.reset();
        ownSession = EoClientSession.sessionId();
        sessionOurs = true;
        sessionStartedNanos = System.nanoTime();
    }

    /** Short T while mouse flying: the existing I session, without transferring the flight mouse. */
    public static boolean toggleFlightFollow() {
        if (flightFollowing) { stopFlightFollow(); return true; }
        return startFlightFollow();
    }

    /** Idempotent entry: leaving the wing camera must never reopen an already closed seeker. */
    public static boolean startFlightFollow() {
        if (flightFollowing()) return true;
        Minecraft mc = Minecraft.getInstance();
        if (!CraftClient.ownsView() || mc.screen != null || !mc.isWindowActive()) return false;
        AirbornePylonSnap p = selectedPylon();
        if (p == null || !p.loaded() || p.pos() == null || !(LaserPodRackScan.isOpticalSeekerKind(p.kind()) || ballistic(p.kind()))) return false;
        if (level != mc.level || !p.pos().equals(rack)) {
            stop(); rack = p.pos().immutable(); level = mc.level; yaw = pitch = 0;
        }
        slaved = false;
        label = p.label() == null ? "" : p.label();
        controlling = flightFollowing = true;
        flightProjection.clear();
        flightState.reset();
        flightLook = CraftClient.aimDirection();
        aimDirty = true;
        acquirePending = false;
        lastAimMs = 0;
        wasF = EoKeys.down(EoKeys.TRACK); wasG = EoKeys.down(EoKeys.UNTRACK); wasL = EoKeys.down(EoKeys.LASER);
        if (!ballistic(p.kind()) && (!ownsSession() || !ownFlightSession)) beginOwnSession();
        say(mc, "§a翼侧导引头：鼠标驾驶  " + EoTgpHud.key(EoKeys.LASER) + " 吊舱激光  " + EoTgpHud.key(EoKeys.TRACK) + " 锁定  "
                + EoTgpHud.key(KeyBindings.HUD_EO) + " 视角 / " + EoTgpHud.key(EoKeys.RACK_SEEKER) + " 视窗");
        return true;
    }

    /** Explicit central-view exit releases only our own subview, never a replacement pod session. */
    public static void stopFlightFollow() {
        if (!flightFollowing) return;
        flightFollowing = controlling = acquirePending = aimDirty = false;
        flightLook = null;
        flightProjection.clear();
        flightState.reset();
        endOwnSession();
        clearKeyEdges();
    }

    private static void clearKeyEdges() {
        wasF = wasG = wasL = false;
        laserState.reset();
        EoKeyLatch.consume(EoKeys.TRACK); EoKeyLatch.consume(EoKeys.UNTRACK); EoKeyLatch.consume(EoKeys.LASER); EoKeyLatch.consume(EoKeys.RACK_SEEKER);
    }

    static void preparePhoto() {
        if (rack != null || sessionOurs) stop();
        MissileChaseFeedCapture.clearPose();
    }

    /** I in the cockpit: uncage / cage the seeker. */
    public static void toggleControl() {
        var mc = Minecraft.getInstance();
        if (CraftClient.reservesEngineKey(EoKeys.RACK_SEEKER)) return;
        if (FlightPhotoView.cinematic() && (FlightPhotoOptics.active() || FlightPhotoView.selected())) {
            if (FlightPhotoOptics.active()) FlightPhotoOptics.stop();
            else FlightPhotoOptics.show();
            return;
        }
        if (flightFollowing) { stopFlightFollow(); say(mc, "§7导引头视窗已关闭，保留翼侧视角"); return; }
        if (CraftClient.ownsView() && FlightPhotoView.selected()) {
            if (!startFlightFollow()) say(mc, "§e选中挂架没有可用导引头");
            return;
        }
        if (rack == null) { say(mc, "§e选中挂架没有导引头"); return; }
        if (slaved) { say(mc, "§7吊舱随动中：在吊舱里锁定和发射"); return; }
        controlling = !controlling;
        aimDirty = controlling; // first uncage tells the server where the head points
        if (controlling && !ownsSession()) beginOwnSession();
        say(mc, controlling ? "§a导引头接管：鼠标转动  F 锁定  开火键发射  I 释放" : "§7导引头释放（保持锁定）");
    }

    /** Mouse while uncaged: slews the head; finer at the seeker's narrow field of view. */
    public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
        if (!uncaged() || flightFollowing) return false;
        if (Minecraft.getInstance().screen != null) return true;
        float k = FOV / 70f;
        if (dYawDeg != 0 || dPitchDeg != 0) aimDirty = true;
        yaw = RackSeekerMath.clamp(yaw + (float) (dYawDeg * k));
        pitch = RackSeekerMath.clamp(pitch + (float) (dPitchDeg * k));
        return true;
    }

    public static boolean ownsFireKey() {
        return uncaged() && ownsSession() || FlightPhotoOptics.controlsRack();
    }

    /** Fire key while uncaged. The server answers with the result or the reason on screen. */
    public static void fire() {
        if ((ownsSession() || FlightPhotoOptics.controlsRack()) && EoClientSession.ready())
            EoClientSession.action(EoAction.FIRE);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (CraftClient.coldSeat()) {
            if (rack != null || sessionOurs) stop();
            return;
        }
        tickShortView(mc);
        FlightPhotoOptics.tick(mc);
        // No duplicate seeker camera, nested video capture or key consumption in the cinematic view.
        if (FlightPhotoView.cinematic() && (FlightPhotoOptics.active() || FlightPhotoView.selected())) return;
        if (level != null && level != mc.level) stop();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) { stop(); return; }
        if (MissileChaseCamController.isActive()) { stop(); return; }
        // A denied BEGIN_SUBVIEW may be silently ignored by the server. Never keep mouse/control state pending forever.
        if (ownsSession() && !EoClientSession.ready() && System.nanoTime() - sessionStartedNanos >= CONNECT_TIMEOUT_NANOS) {
            stop();
            say(mc, "§e导引头连接超时或当前不可用，请按 " + EoTgpHud.key(KeyBindings.HUD_EO) + " / "
                    + EoTgpHud.key(EoKeys.RACK_SEEKER) + " 重试");
            return;
        }
        if (flightFollowing && (!CraftClient.ownsView() || mc.screen != null || !mc.isWindowActive())) stopFlightFollow();
        if (sessionOurs && !ownsSession()) {
            // Another view has installed a new nonce, possibly on this very rack.
            sessionOurs = false; ownSession = null; ownFlightSession = false; laserState.reset();
            flightFollowing = controlling = acquirePending = aimDirty = false;
            flightLook = null; flightState.reset();
        }

        BlockPos want = null;
        boolean slave = false;
        String name = "";
        if (LaserPodClientController.isActive()) {
            // In the pod an in-flight weapon's video has the corner; otherwise the selected rack, slaved.
            if (!LaserPodClientController.isRackView() && MitlFlightRoster.selectedSlot() == null) {
                want = LaserPodClientController.selectedSeekerRack();
                slave = true;
            }
        } else {
            var p = selectedPylon();
            if (p != null && p.loaded() && p.pos() != null && (LaserPodRackScan.isOpticalSeekerKind(p.kind()) || flightFollowing && ballistic(p.kind()))) {
                want = p.pos();
                name = p.label();
            }
        }
        if (want == null) { stop(); return; }
        if (!want.equals(rack)) {
            boolean resumeFlight = flightFollowing;
            stop(); rack = want.immutable(); level = mc.level; yaw = pitch = 0f;
            if (resumeFlight) startFlightFollow();
        }
        slaved = slave;
        label = name == null || name.isEmpty() ? LaserPodRackScan.zhName(LaserPodRackScan.kindOf(mc.level.getBlockState(rack)), 1) : name;
        if (slaved && sessionOurs) { endOwnSession(); controlling = false; }

        if (!refreshPose(mc)) return;

        if (controlling() && ownsSession() && mc.screen == null && mc.isWindowActive()) {
            long now = System.currentTimeMillis();
            // Only real slewing re-aims the head: a periodic resend kept the server in manual mode and the head
            // never followed its own track (lost once the jet turned the target out of the gate).
            EoStatePacket held = EoClientSession.state();
            boolean freeFlight = flightFollowing && !holdsFlightAim(held);
            if (EoClientSession.ready() && (freeFlight || !flightFollowing && aimDirty) && now - lastAimMs >= 100) {
                sendCurrentAim(); lastAimMs = now; aimDirty = false;
            }
            if (acquirePending && EoClientSession.ready()) { EoClientSession.action(EoAction.ACQUIRE_WEAPON); acquirePending = false; }
            boolean l = EoKeys.down(EoKeys.LASER);
            boolean lPressed = EoKeyLatch.consume(EoKeys.LASER) || l && !wasL;
            if (flightFollowing && lPressed) {
                if (!EoClientSession.ready()) say(mc, "§e导引头会话连接中，稍后再操作激光");
                else {
                    boolean enable = !laserEnabled(EoClientSession.state());
                    sendCurrentAim();
                    EoClientSession.action(EoAction.LASER);
                    long sequence = EoClientSession.lastSentSequence();
                    laserState.command(enable, sequence);
                    flightState.command(false, sequence);
                    acquirePending = false; aimDirty = true;
                }
            }
            wasL = l;
            boolean f = EoKeys.down(EoKeys.TRACK), g = EoKeys.down(EoKeys.UNTRACK);
            boolean fPressed = EoKeyLatch.consume(EoKeys.TRACK) || f && !wasF;
            if (fPressed && !EoClientSession.ready()) say(mc, "§e导引头会话连接中，稍后再锁定");
            else if (fPressed) {
                EoStatePacket st = EoClientSession.state();
                // Only an established track is released; a slow far capture or memory is restarted, not cancelled.
                boolean laserMode = flightFollowing && laserEnabled(st);
                boolean established = st != null && (laserMode ? laserPoint(st) != null : "TRACKING".equals(st.trackState));
                if (established && (!flightFollowing
                        || holdsFlightAim(st) && !flightState.awaitingTrackAck(st.ackSeq))) releaseTrack();
                else {
                    sendCurrentAim(); aimDirty = false;
                    EoClientSession.action(EoAction.TRACK);
                    if (flightFollowing) flightState.command(true, EoClientSession.lastSentSequence());
                    acquirePending = !laserMode;
                }
            }
            boolean gPressed = EoKeyLatch.consume(EoKeys.UNTRACK) || g && !wasG;
            if (gPressed && EoClientSession.ready()) releaseTrack();
            wasF = f; wasG = g;
        }
    }

    private static boolean holdsFlightAim(EoStatePacket state) {
        String track = state == null ? null : state.trackState;
        if (laserPoint(state) != null) track = "TRACKING";
        return flightState.holdsAim(track, state == null ? -1 : state.ackSeq);
    }

    private static boolean laserEnabled(EoStatePacket state) {
        return laserState.enabled(state != null && state.laserEnabled, state == null ? -1 : state.ackSeq);
    }

    private static Vec3 laserPoint(EoStatePacket state) {
        return state != null && laserEnabled(state) && !laserState.awaiting(state.ackSeq) ? state.laserHold : null;
    }

    private static Vec3 heldPoint(EoStatePacket state) {
        Vec3 point = laserPoint(state);
        return point != null ? point : state == null ? null : state.aim;
    }

    private static void releaseTrack() {
        EoClientSession.action(EoAction.UNTRACK);
        if (flightFollowing) flightState.command(false, EoClientSession.lastSentSequence());
        acquirePending = false;
        aimDirty = true;
    }

    private static void sendCurrentAim() {
        if (!ownsSession()) return;
        if (flightFollowing && flightLook != null) {
            Vec3 d = flightLook.normalize();
            float worldYaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float worldPitch = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y))));
            EoClientSession.sendAimWorld(worldYaw, worldPitch, ZOOM, true, null);
        } else EoClientSession.sendAim(yaw, pitch, ZOOM);
    }

    /** Pose only: run after this frame's VS render transform, without sending network packets per frame. */
    @SubscribeEvent
    public static void onWorldRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !flightFollowing()
                || !CraftClient.ownsView() || com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || mc.screen != null || !mc.isWindowActive()) return;
        flightProjection.clear();
        if (!refreshPose(mc) || event.getCamera() == null) return;
        // Snapshot only the main pass, after this frame's VS render pose. A nested seeker render never owns CraftClient.
        flightView.set(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix())
                .mul(event.getPoseStack().last().pose());
        if (flightProjection.project(flightView, event.getProjectionMatrix(), event.getCamera().getPosition(),
                eye, look, trackedDepth())) projectedAt = System.nanoTime();
    }

    /** Known target range gives the wing camera/rack parallax. Free search has no invented world distance. */
    private static double trackedDepth() {
        EoStatePacket state = ownsSession() ? EoClientSession.state() : null;
        Vec3 point = heldPoint(state);
        if (state == null || point == null || eye == null || state.target == null && laserPoint(state) == null
                || !holdsFlightAim(state) || flightState.awaitingTrackAck(state.ackSeq)
                || !(laserPoint(state) != null || "TRACKING".equals(state.trackState) || "MEMORY".equals(state.trackState))) return 0;
        double depth = point.distanceTo(eye);
        return Double.isFinite(depth) && depth > .01 ? depth : 0;
    }

    private static boolean refreshPose(Minecraft mc) {
        if (!frame(mc)) { MissileChaseFeedCapture.clearPose(); return false; }
        EoStatePacket s = ownsSession() || slaved ? EoClientSession.state() : null;
        Vec3 direction = null;
        if (flightFollowing) {
            if (holdsFlightAim(s)) {
                Vec3 point = heldPoint(s);
                direction = point != null && !flightState.awaitingTrackAck(s.ackSeq)
                        ? point.subtract(eye) : flightLook;
            } else direction = followNose() ? Vec3.directionFromRotation(CraftClient.photoPitch(), CraftClient.photoYaw()) : CraftClient.aimDirection();
            if (direction != null && Double.isFinite(direction.lengthSqr()) && direction.lengthSqr() > 1e-10) flightLook = direction.normalize();
            direction = flightLook;
        } else if (s != null && s.aim != null && (slaved || controlling() && !aimDirty
                && ("TRACKING".equals(s.trackState) || "MEMORY".equals(s.trackState)))) {
            direction = s.aim.subtract(eye);
        }
        if (direction != null) {
            float[] a = RackSeekerMath.angles(arr(fwd), arr(right), arr(up), arr(direction));
            yaw = a[0]; pitch = a[1];
        }
        look = vec(RackSeekerMath.direction(arr(fwd), arr(right), arr(up), yaw, pitch));
        // The captured Camera is horizon-level (zero roll), even when the rack/aircraft is banked.
        if (flightFollowing) {
            float y = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
            float p = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, look.y))));
            frameUp = Vec3.directionFromRotation(p - 90, y);
        } else frameUp = up;
        if (flightFollowing && shortControl()) {
            long now = System.nanoTime();
            eye = clearCamera(VsPhysics.shipAt(mc.level, rack), eye, look,
                    lastPose == 0 ? 0 : (now - lastPose) * 1e-9);
            lastPose = now;
        }
        MissileChaseFeedCapture.requestPose(eye, look, FOV, flightFollowing);
        return true;
    }

    static AirbornePylonSnap selectedPylon() {
        BlockPos seat = HeadTrackRenderer.activeFcrPos != null ? HeadTrackRenderer.activeFcrPos : HeadTrackRenderer.activeRadarPos;
        return seat == null ? null : HudRadarScope.selectedPylon(seat);
    }

    private static Vec3 fwd, right, up;

    /** Rack frame and seeker eye, the same as the server's rack adapter. */
    private static boolean frame(Minecraft mc) {
        var state = mc.level.getBlockState(rack);
        Direction face = RackVsLaunch.facing(state);
        Object ship = VsPhysics.shipAt(mc.level, rack);
        Vec3 local = new Vec3(rack.getX() + .5 + face.getStepX() * 2.6, rack.getY() - 1 + face.getStepY() * 2.6,
                rack.getZ() + .5 + face.getStepZ() * 2.6);
        Vec3 e = ship == null ? local : VsPhysics.pointToWorld(ship, local, true);
        Vec3 f = dir(ship, new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()));
        Vec3 lu = face.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, -face.getStepY()) : new Vec3(0, 1, 0);
        Vec3 u0 = dir(ship, lu);
        if (e == null || f == null || u0 == null) return false;
        Vec3 r = f.cross(u0);
        if (r.lengthSqr() < 1e-8) return false;
        eye = e; fwd = f; right = r.normalize(); up = right.cross(fwd).normalize();
        return true;
    }

    private static Vec3 dir(Object ship, Vec3 local) {
        Vec3 w = ship == null ? local : VsPhysics.directionToWorld(ship, local, true);
        return w == null || w.lengthSqr() < 1e-8 ? null : w.normalize();
    }

    /** Ends the shared client session only while it is still ours (entering the pod replaces it). */
    private static void endOwnSession() {
        if (ownsSession()) EoClientSession.end();
        sessionOurs = false; ownSession = null; ownFlightSession = false; sessionStartedNanos = 0;
    }

    private static void stop() {
        endOwnSession(); controlling = flightFollowing = acquirePending = aimDirty = false;
        rack = null; level = null; eye = look = frameUp = flightLook = null;
        flightProjection.clear();
        flightState.reset(); clearKeyEdges(); lastAimMs = 0;
        MissileChaseFeedCapture.clearPose();
    }

    /** The server closed this rack's seeker session. @return true when the packet was ours. */
    public static boolean onServerExit(BlockPos pos) {
        if (FlightPhotoOptics.onExit(pos)) return true;
        if (rack == null || pos == null || !pos.equals(rack) || !ownsSession()) return false;
        endOwnSession(); controlling = flightFollowing = acquirePending = aimDirty = false;
        flightLook = null; flightState.reset();
        flightProjection.clear();
        clearKeyEdges();
        say(Minecraft.getInstance(), "§7导引头会话已结束，按 I 重新接管");
        return true;
    }

    // ---- drawing ----

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (rack == null || LaserPodClientController.isActive() || MissileChaseCamController.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        if (flightFollowing()) {
            if (!CraftClient.ownsView() || mc.screen != null || !mc.isWindowActive()) return;
            int size = RackFlightFollowState.size(w, h);
            if (size < 32 || !flightProjection.valid() || System.nanoTime() - projectedAt > 250_000_000L) return;
            if (!flightProjection.onScreen()) return;
            int x = (int) Math.round(flightProjection.screenX(w)) - size / 2;
            int y = (int) Math.round(flightProjection.screenY(h)) - size / 2;
            draw(event.getGuiGraphics(), x, y, size);
            return;
        }
        int size = Math.min(112, h / 3);
        draw(event.getGuiGraphics(), w - size - 10, 46, size);
    }

    /** The tile itself; the pod calls this for its corner when no weapon is in flight. */
    public static void draw(GuiGraphics g, int x, int y, int size) {
        if (rack == null) return;
        Font font = Minecraft.getInstance().font;
        EoStatePacket s = ownsSession() || slaved ? EoClientSession.state() : null;
        String code = s == null ? "SRCH" : EoTgpText.track(s.trackState,
                s.target != null && s.target.kind() == com.yourname.radaraddon.eo.OpticalTargetKind.WORLD_POINT);
        if (flightFollowing && laserPoint(s) != null) code = "AREA";
        boolean locked = "PT".equals(code) || "AREA".equals(code) || "MEM".equals(code);
        boolean tracking = "PT".equals(code) || "AREA".equals(code);
        boolean ready = s != null && s.fireReady;
        byte kind = kind();
        boolean laser = LaserPodRackScan.isLaserSeekerKind(kind);

        // Clip the pane rather than relocating its optical centre and lying about the actual weapon direction.
        int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        g.enableScissor(Math.max(0, x), Math.max(0, y), Math.min(screenW, x + size), Math.min(screenH, y + size));
        if (MissileChaseFeedCapture.poseFrame()) {
            g.blit(MissileChaseFeedCapture.textureLocation(), x, y, size, size, 0f, 320f, 320, -320, 320, 320);
        } else {
            g.fill(x, y, x + size, y + size, 0xC0060B0D);
            EoTgpHud.centered(g, font, "NO VIDEO", x + size / 2, y + size / 2 - 4, EoTgpHud.SYM_DIM);
        }

        int cx = x + size / 2, cy = y + size / 2;
        int gap = Math.max(2, Math.round(size * 0.08f));
        int edge = Math.max(1, Math.round(size * 0.06f));
        int top = y + Math.round(size * 0.14f);
        int bot = y + Math.round(size * 0.84f);
        if (flightFollowing()) {
            EoTgpHud.box(g, x, y, x + size - 1, y + size - 1, EoTgpHud.SYM_DIM);
            // Third ring: the actual seeker/video axis, distinct from the pilot target and aircraft nose rings.
            for (int i = 0; i < 48; i++) {
                double angle = i * Math.PI * 2 / 48;
                int px = cx + (int) Math.round(Math.cos(angle) * 6);
                int py = cy + (int) Math.round(Math.sin(angle) * 6);
                g.fill(px, py, px + 1, py + 1, EoTgpHud.SYM);
            }
        } else {
            EoTgpHud.tileH(g, x + edge, cx - gap, cy, EoTgpHud.SYM);
            EoTgpHud.tileH(g, cx + gap, x + size - edge, cy, EoTgpHud.SYM);
            EoTgpHud.tileV(g, cx, top, cy - gap, EoTgpHud.SYM);
            EoTgpHud.tileV(g, cx, cy + gap, bot, EoTgpHud.SYM);
        }

        if (controlling() && !locked) {
            int hw = Math.max(4, Math.round(size * 0.22f / 2f));
            int hh = Math.max(3, Math.round(size * 0.16f / 2f));
            EoTgpHud.dashedRect(g, cx - hw, cy - hh, cx + hw, cy + hh, EoTgpHud.SYM);
        }
        if (locked && s != null && s.aim != null && eye != null && look != null && frameUp != null) {
            double[] p = RackSeekerMath.project(arr(look), arr(frameUp), arr(s.aim.subtract(eye)), FOV);
            if (p != null) {
                int gx = cx + (int) Math.round(p[0] * size / 2.0);
                int gy = cy - (int) Math.round(p[1] * size / 2.0);
                int hw = Math.max(6, Math.round(size * 0.34f / 2f));
                int hh = Math.max(4, Math.round(size * 0.20f / 2f));
                int c = "MEM".equals(code) || laser ? EoTgpHud.CAUTION : EoTgpHud.SYM;
                EoTgpHud.box(g, gx - hw, gy - hh, gx + hw, gy + hh, c);
            }
        }

        int inset = 3;
        String store = storesLine(font, size - inset * 2);
        EoTgpHud.text(g, font, store, x + inset, y + inset, EoTgpHud.SYM);

        String mode = slaved ? "SLAVE" : !controlling ? "CAGE" : tracking ? "TRK" : "MEM".equals(code) ? "MEM" : "SRCH";
        int modeC = "MEM".equals(mode) ? EoTgpHud.CAUTION : EoTgpHud.SYM;
        int mw = font.width(mode);
        int mx = x + size - inset - mw, my = y + inset;
        if ("TRK".equals(mode)) EoTgpHud.box(g, mx - 2, my - 1, mx + mw + 1, my + 8, EoTgpHud.SYM);
        EoTgpHud.text(g, font, mode, mx, my, modeC);

        drawGimbal(g, x + inset, y + size - inset - Math.max(8, Math.round(size * 0.12f)), size);

        if (controlling() && Math.hypot(yaw, pitch) > RackSeekerMath.WEAPON_LOCK) {
            String lim = "超出弹上锁定角";
            EoTgpHud.cautionBadge(g, font, lim, x + (size - font.width(lim)) / 2, y + Math.round(size * 0.70f));
        }
        // Why a press did not lock (far data still loading, too small, capture failed): never a silent SRCH.
        if (s != null && s.reason != null && !s.reason.isEmpty() && !tracking && !slaved) {
            String why = s.reason;
            while (why.length() > 1 && font.width(why) > size - inset * 2) why = why.substring(0, why.length() - 1);
            EoTgpHud.text(g, font, why, x + inset, y + inset + font.lineHeight + 1, EoTgpHud.CAUTION);
        }

        String range = "— km";
        if (locked && s != null && s.aim != null && eye != null) {
            double m = s.aim.distanceTo(eye);
            range = m < 1000.0 ? String.format(Locale.ROOT, "%.0f m", m)
                    : String.format(Locale.ROOT, "%.1f km", m / 1000.0);
        }
        int brX = x + size - inset - font.width(range);
        int brY = y + size - inset - font.lineHeight * 2;
        EoTgpHud.text(g, font, range, brX, brY, EoTgpHud.SYM_DIM);
        if (slaved) {
            String st = "POD";
            EoTgpHud.text(g, font, st, x + size - inset - font.width(st), brY + font.lineHeight, EoTgpHud.SYM_DIM);
        } else if (laser && (locked || ready) && (s == null || !s.laserEnabled)) {
            String st = "NO LCH";
            EoTgpHud.cautionBadge(g, font, st, x + size - inset - font.width(st), brY + font.lineHeight);
        } else if (ready) {
            String st = "RDY";
            EoTgpHud.invertText(g, font, st, x + size - inset - font.width(st), brY + font.lineHeight);
        } else {
            String st = controlling ? EoTgpHud.key(EoKeys.TRACK) + " 锁定" : EoTgpHud.key(EoKeys.RACK_SEEKER) + " 接管";
            EoTgpHud.text(g, font, st, x + size - inset - font.width(st), brY + font.lineHeight, EoTgpHud.SYM_DIM);
        }

        if (laser && locked && (s == null || !s.laserEnabled)) {
            int boxW = Math.min(size - 8, font.width("激光弹 · 需吊舱照射") + 8);
            int boxH = font.lineHeight * 2 + 6;
            int bx = x + (size - boxW) / 2;
            int by = y + Math.round(size * 0.58f);
            g.fill(bx, by, bx + boxW, by + boxH, 0xCC140E00);
            EoTgpHud.box(g, bx, by, bx + boxW - 1, by + boxH - 1, EoTgpHud.CAUTION);
            EoTgpHud.centered(g, font, "激光弹 · 需吊舱照射", cx, by + 2, EoTgpHud.CAUTION);
            EoTgpHud.centered(g, font, "此视角不能发射", cx, by + 2 + font.lineHeight, EoTgpHud.CAUTION);
        }
        g.disableScissor();

        if (flightFollowing()) {
            int maxWidth = Math.max(1, screenW - 16);
            String laserText = laserEnabled(s) ? s != null && s.laser ? "照射中" : laserPoint(s) != null ? "定点保持" : "激光就绪" : "激光";
            String actions = EoTgpHud.key(EoKeys.LASER) + " " + laserText + " · " + EoTgpHud.key(EoKeys.TRACK) + " 定点/锁定 · " + EoTgpHud.key(EoKeys.UNTRACK)
                    + " 解除 · " + EoTgpHud.key(KeyBindings.HUD_FIRE) + " 发射";
            String flight = "鼠标驾驶 · " + EoTgpHud.key(KeyBindings.HUD_EO) + " 视角 / " + EoTgpHud.key(EoKeys.RACK_SEEKER) + " 视窗";
            actions = font.plainSubstrByWidth(actions, maxWidth);
            flight = font.plainSubstrByWidth(flight, maxWidth);
            int footerWidth = Math.max(font.width(actions), font.width(flight));
            int footerX = Math.max(8 + footerWidth / 2, Math.min(screenW - 8 - (footerWidth + 1) / 2, cx));
            int footerY = y + size + 3;
            int footerHeight = font.lineHeight * 2 + 2;
            if (footerY + footerHeight > screenH - 3) footerY = y - footerHeight - 3;
            footerY = Math.max(2, Math.min(screenH - footerHeight - 2, footerY));
            EoTgpHud.centered(g, font, actions, footerX, footerY, EoTgpHud.SYM_DIM);
            EoTgpHud.centered(g, font, flight, footerX, footerY + font.lineHeight + 2, EoTgpHud.SYM_DIM);
        } else {
            String keys = slaved ? "吊舱锁定 / 发射" : controlling() ? "F 锁定 · 开火 发射 · I 释放" : "I 接管";
            EoTgpHud.text(g, font, keys, x + size - font.width(keys), y + size + 3, EoTgpHud.SYM_DIM);
        }
    }

    private static byte kind() {
        Minecraft mc = Minecraft.getInstance();
        if (slaved) {
            var slots = LaserPodClientController.getRackSlots();
            int i = LaserPodClientController.getSelectedRack();
            if (slots != null && i >= 0 && i < slots.size()) {
                LaserPodRackEntry e = slots.get(i);
                if (e != null) return e.kind();
            }
        } else {
            AirbornePylonSnap p = selectedSnap();
            if (p != null) return p.kind();
        }
        if (mc.level == null || rack == null) return 0;
        return LaserPodRackScan.kindOf(mc.level.getBlockState(rack));
    }

    private static String storesLine(Font font, int maxW) {
        String name;
        int count = 0, tubes = 0;
        if (slaved) {
            var slots = LaserPodClientController.getRackSlots();
            int i = LaserPodClientController.getSelectedRack();
            LaserPodRackEntry e = slots != null && i >= 0 && i < slots.size() ? slots.get(i) : null;
            byte k = e != null ? e.kind() : kind();
            count = e != null ? e.count() : 0;
            if (e != null && k == LaserPodRackScan.KIND_VIKHR)
                return vikhrLine(font, maxW, FlightPhotoWeapons.ammoText(e));
            name = LaserPodRackScan.zhName(k, count);
        } else {
            AirbornePylonSnap p = selectedSnap();
            if (p != null) {
                name = p.hudTag();
                count = p.count() & 0xFF;
                tubes = p.tubeMax() & 0xFF;
                if (p.kind() == LaserPodRackScan.KIND_VIKHR && tubes > 0)
                    return vikhrLine(font, maxW, count + "/" + tubes);
            } else {
                name = label == null || label.isEmpty() ? "SKR" : label;
            }
        }
        if (name == null || name.isEmpty()) name = "SKR";
        String line = tubes > 0 ? name + " " + count + "/" + tubes : name;
        if (font.width(line) > maxW) line = font.plainSubstrByWidth(line, maxW);
        return line;
    }

    private static String vikhrLine(Font font, int maxW, String ammo) {
        String full = AirbornePylonSnap.hudTag(LaserPodRackScan.KIND_VIKHR) + " " + ammo;
        return font.width(full) + font.width(slaved ? "SLAVE" : "CAGE") + 3 <= maxW ? full : ammo;
    }

    private static AirbornePylonSnap selectedSnap() {
        BlockPos seat = HeadTrackRenderer.activeFcrPos != null ? HeadTrackRenderer.activeFcrPos : HeadTrackRenderer.activeRadarPos;
        AirbornePylonSnap p = seat == null ? null : HudRadarScope.selectedPylon(seat);
        return p != null && rack != null && rack.equals(p.pos()) ? p : null;
    }

    private static void drawGimbal(GuiGraphics g, int bx, int by, int size) {
        int bw = Math.max(10, Math.round(size * 0.17f));
        int bh = Math.max(8, Math.round(size * 0.12f));
        EoTgpHud.box(g, bx, by, bx + bw, by + bh, EoTgpHud.SYM_DIM);
        int mx = bx + bw / 2, my = by + bh / 2;
        EoTgpHud.hLine(g, bx + 1, bx + bw - 1, my, EoTgpHud.SYM_DIM);
        EoTgpHud.vLine(g, mx, by + 1, by + bh - 1, EoTgpHud.SYM_DIM);
        float nx = Math.max(-1f, Math.min(1f, yaw / RackSeekerMath.LIMIT));
        float ny = Math.max(-1f, Math.min(1f, pitch / RackSeekerMath.LIMIT));
        int px = mx + Math.round(nx * (bw / 2f - 3)) - 1;
        int py = my + Math.round(ny * (bh / 2f - 3)) - 1;
        g.fill(px, py, px + 4, py + 4, EoTgpHud.SYM);
    }

    private static void say(Minecraft mc, String text) {
        if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true);
    }

    private static double[] arr(Vec3 v) { return new double[] {v.x, v.y, v.z}; }
    private static Vec3 vec(double[] a) { return new Vec3(a[0], a[1], a[2]); }
}
