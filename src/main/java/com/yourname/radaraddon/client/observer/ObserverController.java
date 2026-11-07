package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.display.*;
import com.yourname.radaraddon.client.observer.replay.ReplayRecorder;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.observer.*;
import com.yourname.radaraddon.observer.net.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import java.util.List;

/** One main-world render, a server-authorized spectator anchor, and a render-transform camera. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ObserverController {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final ObserverLifecycle lifecycle = new ObserverLifecycle();
    private static boolean watching, pending, letterbox, cameraBlocked;
    private static boolean pacedAnchor, streamLimited;
    private static Vec3 subscriptionPosition;
    private static final ObserverFrameRecovery stream=new ObserverFrameRecovery();
    private static ClientLevel level;
    private static Entity previousEntity;
    private static CameraType previousType;
    private static PeriscopeCameraEntity lens;
    private static List<ObserverTarget> targets = List.of();
    private static long selected, frameNs, messageUntil;
    private static long renderFrame, solvedFrame=-1;
    private static int ticks, waiting, page;
    private static ObserverView view = ObserverView.CHASE;
    private static double distance = 1, fov = ObserverRig.DEFAULT_FOV_DEGREES, orbit, elevation, orbitClock, basePitch;
    private static Vec3 position, look, lastCenter;
    private static double sphereYaw, spherePitch, sphereRadius;
    private static float yaw, pitch, roll;
    private static String message = "";
    private static Object ship;
    /** Munition the server anchor follows (0 = vehicle), the in-flight list, and the weapon view's own chase camera. */
    private static int follow;
    private static List<ObserverMunition> munitions = List.of();
    private static final java.util.Set<Integer> seenMunitions = new java.util.HashSet<>();
    private static boolean autoFollow, munitionsSeen;
    private static final WeaponChaseRig weaponRig = new WeaponChaseRig();
    private static ObserverView viewBeforeWeapon = ObserverView.CHASE;
    private static Vec3 weaponEnd;
    private static long weaponNs;
    /** OBS-05: RECORD_ON was sent for the current recording (RECORD_OFF goes once it ends, however it ends). */
    private static boolean feedOn;
    static {
        ObserverClientBridge.install(ObserverController::accept);
        ObserverClientBridge.installAnchor((connection,anchor)->{
            var listener=MC.getConnection();
            if(!watching||MC.level!=level||MC.player==null||listener==null||listener.getConnection()!=connection
                    ||anchor.selectedId()!=selected||anchor.followId()!=follow)return;
            pacedAnchor=anchor.paced();
            streamLimited=pacedAnchor&&anchor.limited();
            subscriptionPosition=pacedAnchor?new Vec3(anchor.x(),anchor.y(),anchor.z()):null;
            if(pacedAnchor){
                MC.player.setPos(anchor.x(),anchor.y(),anchor.z());
                MC.player.setDeltaMovement(Vec3.ZERO);
            }
        });
        ObserverClientBridge.installFeed(ObserverController::acceptFeed);   // OBS-05 replay feed
        ObserverClientBridge.installCombat((connection,packet)->{
            var mc=Minecraft.getInstance();var listener=mc.getConnection();
            if(listener!=null&&listener.getConnection()==connection)
                com.yourname.radaraddon.client.observer.replay.ReplayRecorder.acceptCombat(packet.dimension(),packet.batch());
        });
        ServerReplayClient.init();   // OBS-07 server recordings (listing, downloads)
    }
    private ObserverController() {}

    public static boolean active() { return watching; }
    public static int followedMunition() { return follow; }
    public static List<ObserverMunition> munitions() { return munitions; }
    public static List<ObserverTarget> targets() { return targets; }
    public static ObserverView view() { return view; }
    public static String viewName(ObserverView v) {
        return switch (v) {
            case CHASE -> "机尾跟随"; case WING_LEFT -> "左翼下"; case WING_RIGHT -> "右翼下";
            case FRONT -> "正面迎拍"; case SIDE_LEFT -> "左侧伴飞"; case SIDE_RIGHT -> "右侧伴飞";
            case TOP -> "高位俯拍"; case ORBIT -> "环绕"; case WEAPON -> "跟随弹药";
        };
    }
    public static void start() {
        if (watching || pending || MC.player == null || MC.level == null) return;
        if (lifecycle.awaitingStopAck()) { tell("正在结束上次观战，请稍候再进入"); return; }
        if (CameraOwnership.observerBlocked() || MC.player.isPassenger()) { tell("请先退出其他摄像机，并离开座椅"); return; }
        if (!lifecycle.start()) return;
        pending = true; waiting = 0;
        ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.START, 0));
        MC.setScreen(null);
    }
    public static void stop() {
        if (MC.getConnection() == null) lifecycle.disconnected();
        else if (lifecycle.stop())
            ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.STOP, 0));
        restore();
    }
    private static void accept(ObserverStatePacket state) {
        if (!state.active()) {
            if (!lifecycle.inactiveReply(state.stopAck())) return;
            restore(); if (!state.message().isBlank()) tell(state.message()); return;
        }
        // Cancellation stays closed until its explicit STOP acknowledgement; late active replies never reopen it.
        int reply = lifecycle.activeReply();
        if (reply == ObserverLifecycle.IGNORE) return;
        if (reply == ObserverLifecycle.SEND_STOP) {
            ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.STOP, 0)); restore(); return;
        }
        if (!watching) {
            if (MC.level == null || MC.player == null || CameraOwnership.observerBlocked()) { stop(); return; }
            previousEntity = MC.getCameraEntity(); previousType = MC.options.getCameraType(); level = MC.level;
            lens = new PeriscopeCameraEntity(level);
            lens.snapTo(MC.player.getEyePosition(), MC.player.getYRot(), MC.player.getXRot());
            MC.setCameraEntity(lens); MC.options.setCameraType(CameraType.FIRST_PERSON);
            watching = true; pending = false; ticks = 0;
            while (MC.options.keyAttack.consumeClick()) {} MC.options.keyAttack.setDown(false);
            while (MC.options.keyUse.consumeClick()) {} MC.options.keyUse.setDown(false);
        }
        targets = state.targets();
        if (selected != state.selectedId()) {
            selected = state.selectedId(); resetMotion(); waiting = 0;
            for (int i = 0; i < targets.size(); i++) if (targets.get(i).shipId() == selected) { page = i / 9; break; }
        }
        page = Mth.clamp(page, 0, Math.max(0, (targets.size() - 1) / 9));
        munitions = state.munitions();
        if (follow != state.followEntityId()) {
            if (state.followEntityId() != 0) {
                if (view != ObserverView.WEAPON) viewBeforeWeapon = view;
                view = ObserverView.WEAPON;
            } else if (view == ObserverView.WEAPON) view = viewBeforeWeapon;
            follow = state.followEntityId(); weaponRig.clearTrack(); weaponEnd = null; weaponNs = 0; resetMotion();
        }
        autoFollowLaunch();
        if (!state.message().isBlank()) tell(state.message());
    }
    /** Auto-follow: a round the watched vehicle has just launched takes the view; the server brings it back after the linger. */
    private static void autoFollowLaunch() {
        ObserverMunition launched = null;
        for (ObserverMunition m : munitions) {
            boolean fresh = seenMunitions.add(m.entityId());
            if (fresh && munitionsSeen && launched == null && m.launcherShipId() == selected && selected > 0) launched = m;
        }
        seenMunitions.retainAll(munitions.stream().map(ObserverMunition::entityId).toList());
        munitionsSeen = true;
        if (autoFollow && follow == 0 && launched != null) followMunition(launched.entityId());
    }
    private static void followMunition(int entityId) {
        if (entityId > 0) ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.FOLLOW_MUNITION, entityId));
    }
    private static void followNewest() {
        if (munitions.isEmpty()) { tell("附近没有可跟随的在飞弹药"); return; }
        followMunition(munitions.get(0).entityId());
    }
    private static void cycleMunition() {
        if (munitions.isEmpty()) { tell("附近没有可跟随的在飞弹药"); return; }
        int current = -1;
        for (int i = 0; i < munitions.size(); i++) if (munitions.get(i).entityId() == follow) { current = i; break; }
        followMunition(munitions.get(current < 0 ? 0 : (current + 1) % munitions.size()).entityId());
    }
    private static void unfollow() {
        if (follow != 0) ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.UNFOLLOW, 0));
    }
    private static void restore() {
        if (watching) {
            boolean owned = MC.getCameraEntity() == lens || (!CameraOwnership.observerBlocked() && (MC.getCameraEntity() == MC.player || MC.getCameraEntity() == null));
            if (MC.getCameraEntity() == lens) MC.setCameraEntity(previousEntity != null && !previousEntity.isRemoved()
                    && previousEntity.level() == MC.level ? previousEntity : MC.player);
            if (owned && !CameraOwnership.observerBlocked() && previousType != null) MC.options.setCameraType(previousType);
        }
        if (view == ObserverView.WEAPON) view = viewBeforeWeapon;
        follow = 0; munitions = List.of(); seenMunitions.clear(); munitionsSeen = false; weaponRig.clearTrack(); weaponEnd = null; weaponNs = 0;
        watching = pending = false; targets = List.of(); selected = 0; lens = null; ship = null; level = null;
        previousEntity = null; previousType = null; waiting = ticks = page = 0; resetMotion();
        if (ReplayRecorder.isRecording()) saveRecording();
    }
    private static void resetMotion() { position = look = lastCenter = null; frameNs = 0; ship = null; cameraBlocked = false; basePitch = 0; stream.accepted();pacedAnchor=false;streamLimited=false;subscriptionPosition=null; }
    private static boolean feed() { return CameraOwnership.feedCapturing(); }
    private static boolean weaponView() { return view == ObserverView.WEAPON && follow != 0; }
    public static boolean captureMouse(double dx, double dy) {
        if (!watching) return false;
        if (MC.screen == null && weaponView()) weaponRig.look(dx, dy, System.nanoTime());
        else if (MC.screen == null) {
            // OBS-07 (user 11-04: "手感很油滑…鼠标移动和视角移动不是随动随停"): the mouse used to move only the smoothed target,
            // so the camera kept sliding for ~0.3 s after the hand stopped. Apply the same step to the smoothed sphere too:
            // the mouse turns the view 1:1 and stops with it; the smoothing now only filters the vehicle's own motion.
            double before = elevation;
            orbit = ObserverRig.wrapDegrees(orbit + dx);
            elevation = ObserverCameraMath.pitchOffset(basePitch, elevation, dy);
            if (Double.isFinite(dx)) sphereYaw = ObserverRig.wrapDegrees(sphereYaw + dx);
            spherePitch += elevation - before;
        }
        return true;
    }
    /** 9 follows the newest round in flight; a vehicle preset while following a round goes back to the vehicle. */
    public static void chooseView(ObserverView next) {
        if (next == ObserverView.WEAPON) {
            if (follow == 0) followNewest();
            return;
        }
        if (follow != 0) { viewBeforeWeapon = next; unfollow(); return; }
        view = next; orbit = elevation = 0;
    }
    public static void choose(int index) {
        if (index >= 0 && index < targets.size())
            ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.SELECT, targets.get(index).shipId()));
    }
    private static void cycleTarget(int step) {
        if (targets.size() < 2) return;
        int current = -1;
        for (int i = 0; i < targets.size(); i++) if (targets.get(i).shipId() == selected) { current = i; break; }
        choose(current < 0 ? 0 : Math.floorMod(current + step, targets.size()));
    }
    public static void recording() {
        if (ReplayRecorder.isRecording()) { saveRecording(); return; }
        if (!watching || MC.level == null) { tell("请先进入实时观战再开始录像"); return; }
        boolean started = ReplayRecorder.start(MC.level);
        // OBS-05: the server streams the hulls, rounds and decoys this client has not loaded while it records
        if (started) { com.yourname.radaraddon.client.observer.replay.ReplayFeed.clear(); ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON, 0)); feedOn = true; }
        tell(started ? "录像开始：再按 Ctrl+R 停止并保存；最长 10 分钟（远处载具/弹药/干扰物由服务器补录）" : ReplayRecorder.status());
    }
    private static void acceptFeed(com.yourname.radaraddon.observer.net.ObserverFeedPacket packet) {
        com.yourname.radaraddon.client.observer.replay.ReplayFeed.accept(packet.ships(), packet.shots());
    }
    private static void saveRecording() {
        if (watching && feedOn) ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.RECORD_OFF, 0));
        feedOn = false;
        com.yourname.radaraddon.client.observer.replay.ReplayFeed.clear();
        ReplayRecorder.stop().whenComplete((path, error) -> MC.execute(() -> {
            if (error != null) { RadarAddonMod.LOGGER.error("[Observer] replay save failed", error); tell("录像保存失败，请查看日志"); }
            else if (path != null) tell("录像已保存：" + path.getFileName());
        }));
    }
    public static void tell(String text) {
        message = text; messageUntil = System.nanoTime() + 5_000_000_000L;
        if (MC.player != null) MC.player.displayClientMessage(Component.literal(text), false);
    }
    @SubscribeEvent public static void command(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("observer").executes(c -> { MC.setScreen(new ObserverMenuScreen(null)); return 1; }));
    }
    @SubscribeEvent public static void title(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof TitleScreen screen)
            event.addListener(Button.builder(Component.literal("战地回放"), b -> MC.setScreen(new ReplayLibraryScreen(screen)))
                    .bounds(6, 6, 88, 20).build());
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        while (ObserverKeys.MENU.consumeClick()) {
            if (watching || pending) stop(); else if (MC.screen == null) MC.setScreen(new ObserverMenuScreen(null));
        }
        if (pending && ++waiting > 100) { stop(); tell("服务器未响应观战请求"); }
        if (!watching) return;
        if (MC.level != level || MC.player == null || !MC.player.isAlive() || CameraOwnership.observerBlocked()) { stop(); return; }
        if (++ticks % 20 == 0) {
            ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.HEARTBEAT, 0));
            // resent each second while recording: a dropped RECORD_ON (or a server restart of the session) must not end the feed
            if (ReplayRecorder.isRecording()) ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.RECORD_ON, 0));
            else if (feedOn) { ObserverNetwork.send(new ObserverRequestPacket(ObserverRequestPacket.RECORD_OFF, 0)); feedOn = false; }   // the recorder stopped by itself
        }
        ship = VsPhysics.loadedShipById(level, selected);
        if(pacedAnchor&&subscriptionPosition!=null){
            MC.player.setPos(subscriptionPosition.x,subscriptionPosition.y,subscriptionPosition.z);
            MC.player.setDeltaMovement(Vec3.ZERO);
        }
        Entity round = follow != 0 ? level.getEntity(follow) : null;
        if (follow != 0) {
            // The server anchor rides the round; the vehicle left behind may unload here, which is not a lost target.
            waiting = 0;
            if (!pacedAnchor&&round != null) { MC.player.setPos(round.getX(), round.getY(), round.getZ()); MC.player.setDeltaMovement(Vec3.ZERO); }
        } else if (ship == null) {
            stream.missingShip();
            cameraBlocked=true;
            if(waiting<80&&++waiting==80)tell("正在等待目标和周边区块同步…");
        } else {
            waiting = 0;
            // Mirror only the server-selected subscription anchor. The independent camera prevents LocalPlayer
            // movement packets; this keeps client chunk guards centred on the same world area as the server.
            Vec3 anchor = VsPhysics.worldPos(ship);
            if (!pacedAnchor&&anchor != null) { MC.player.setPos(anchor.x, anchor.y + 16, anchor.z); MC.player.setDeltaMovement(Vec3.ZERO); }
        }
        if (ReplayRecorder.isRecording()) ReplayRecorder.captureTick(level, targets);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { lifecycle.disconnected(); ServerReplayClient.disconnected(); restore(); }
    /** Weapon view only: a round's partial-tick position is final here. The vehicle camera waits for VS (vehicleFrame). */
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !watching || feed() || level != MC.level || lens == null) return;
        renderFrame++;
        if (weaponView()) weaponFrame(event.renderTickTime);
    }
    /**
     * Vehicle camera for this frame (OBS-06; user 10-27 "VS机体速度太快的话 视角看飞机就会来回抽搐卡顿"). VS moves every ship's
     * render transform to this frame's partial tick at the head of GameRenderer.render (VS MixinGameRenderer.preRender), which
     * runs after RenderTickEvent START. Solved at START the camera framed last frame's hull while the hull was drawn at this
     * frame's: the hull sat off by speed x frame time, a gap that changes every frame (twitching). ComputeCameraAngles fires
     * inside renderLevel, after that update, so camera and hull use the same transform.
     */
    private static void vehicleFrame() {
        if (feed() || level != MC.level || lens == null || weaponView()) return;
        ObserverTarget target = targets.stream().filter(t -> t.shipId() == selected).findFirst().orElse(null);
        if (target == null || ship == null) return;
        AABB bounds = VsPhysics.localBounds(ship);
        if (bounds == null) return;
        Vec3 center = VsPhysics.pointToWorld(ship, bounds.getCenter(), true);
        Direction facing = Direction.from3DDataValue(target.facing());
        Vec3 forward = VsPhysics.directionToWorld(ship, Vec3.atLowerCornerOf(facing.getNormal()), true);
        Vec3 up = VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), true);
        Vec3 across = VsPhysics.directionToWorld(ship, facing.getAxis() == Direction.Axis.X
                ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0), true);
        if (center == null || forward == null || up == null || across == null) return;
        // VS render basis includes scale; framing and fallback clearance must use world-sized extents.
        double halfWidth = target.halfWidth() * across.length();
        double halfHeight = target.halfHeight() * up.length();
        double halfLength = target.halfLength() * forward.length();
        if (!Double.isFinite(halfWidth + halfHeight + halfLength) || Math.min(halfWidth, Math.min(halfHeight, halfLength)) <= 0) return;
        long now = System.nanoTime();
        if(!stream.begin(now))return;
        double dt = frameNs == 0 ? 1.0 / 60 : Mth.clamp((now - frameNs) * 1.0e-9, 0, .1); frameNs = now;
        if (MC.isPaused()) dt = 0;
        if (view == ObserverView.ORBIT && MC.screen == null) orbitClock += dt * 10;
        ObserverPose wanted = ObserverRig.solve(view, center.x, center.y, center.z, forward.x, forward.y, forward.z,
                up.x, up.y, up.z, halfWidth, halfHeight, halfLength, distance,
                orbitClock, ObserverRig.DEFAULT_FOV_DEGREES);
        Vec3 offset = new Vec3(wanted.x(), wanted.y(), wanted.z()).subtract(center);
        double wantYaw = Math.toDegrees(Math.atan2(-offset.x, offset.z)) + orbit;
        basePitch = Math.toDegrees(Math.atan2(-offset.y, Math.hypot(offset.x, offset.z)));
        elevation = ObserverCameraMath.pitchOffset(basePitch, elevation, 0);
        double wantPitch = basePitch + elevation;
        boolean cut = stream.reacquire() || position == null || lastCenter == null || center.distanceToSqr(lastCenter) > 512 * 512;
        if (cut) {
            sphereYaw = wantYaw; spherePitch = wantPitch; sphereRadius = offset.length();
        } else {
            sphereYaw = ObserverRig.smoothAngle(sphereYaw, wantYaw, dt, .10);
            spherePitch = ObserverRig.smooth(spherePitch, wantPitch, dt, .10);
            sphereRadius = ObserverRig.smooth(sphereRadius, offset.length(), dt, .12);
        }
        Vec3 desired = center.add(Vec3.directionFromRotation((float) spherePitch, (float) sphereYaw).scale(sphereRadius));
        // Margins are world units; render axes include VS scale. Inflate each local axis independently.
        double scaleX = (facing.getAxis() == Direction.Axis.X ? forward : across).length();
        double scaleZ = (facing.getAxis() == Direction.Axis.Z ? forward : across).length();
        AABB clearance = bounds.inflate(ObserverRig.MIN_HULL_CLEARANCE / scaleX,
                ObserverRig.MIN_HULL_CLEARANCE / up.length(), ObserverRig.MIN_HULL_CLEARANCE / scaleZ);
        // AABB min faces are inclusive: project strictly beyond the shared hull margin, never onto its face.
        Vec3 local = VsPhysics.pointToLocal(ship, desired, true);
        if (local != null) {
            Vec3 d = local.subtract(bounds.getCenter());
            double scale = ObserverCameraMath.exteriorScale(d.x, d.y, d.z, clearance.getXsize() * .5,
                    clearance.getYsize() * .5, clearance.getZsize() * .5, 0);
            if (Double.isFinite(scale) && scale > 1) {
                Vec3 outside = VsPhysics.pointToWorld(ship, bounds.getCenter().add(d.scale(scale)), true);
                if (outside != null) desired = outside;
            }
        }
        // Sweep both the moving target's translation and the relative camera motion. Keep a safe,
        // revalidated previous point when obstructed instead of jumping to a fixed overhead fallback.
        // Use the current collision box, including per-axis clearance, rather than a stale network size.
        double radius = Math.hypot(Math.hypot(clearance.getXsize() * .5 * scaleX,
                clearance.getYsize() * .5 * up.length()), clearance.getZsize() * .5 * scaleZ);
        Vec3 requested = desired;
        Vec3 previousOffset = cut ? null : position.subtract(lastCenter);
        desired = ObserverCollision.resolve(center, desired, radius, previousOffset, cut ? null : position, dt,
                (from, to) -> ObserverTerrain.clip(level, from, to,stream::missingTerrain), candidate -> {
            Vec3 hull = VsPhysics.pointToLocal(ship, candidate, true);
            return hull == null || clearance.contains(hull);
        }, (from, to) -> {
            Vec3 a = VsPhysics.pointToLocal(ship, from, true), b = VsPhysics.pointToLocal(ship, to, true);
            return a == null || b == null || clearance.contains(a) || clearance.contains(b) || clearance.clip(a, b).isPresent();
        });
        // If the terrain stream stalls, retain the verified lens, its ship-relative radius
        // and recording session. Never mistake a fallback at the old world position for
        // a new offset on a hull that has already travelled hundreds of metres.
        if(desired==null || (stream.missing() && previousOffset!=null && desired.distanceToSqr(position)<.000004
                && center.distanceToSqr(lastCenter)>.000004)){
            stream.hold(now);cameraBlocked=true;return;
        }
        stream.accepted();
        cameraBlocked = previousOffset != null && dt > 0
                && (desired.distanceToSqr(center.add(previousOffset)) < .000004 || desired.distanceToSqr(position) < .000004)
                && desired.distanceToSqr(requested) > .01;
        position = desired; lastCenter = center;
        // Feed the resolved pose back; blocked ideal positions must not accumulate hidden camera motion.
        Vec3 resolved = position.subtract(center);
        sphereYaw = Math.toDegrees(Math.atan2(-resolved.x, resolved.z));
        spherePitch = Math.toDegrees(Math.atan2(-resolved.y, Math.hypot(resolved.x, resolved.z)));
        sphereRadius = resolved.length();
        look = new Vec3(wanted.lookX(), wanted.lookY(), wanted.lookZ());
        Vec3 d = look.subtract(position);
        if (d.lengthSqr() > 1.0e-9) {
            yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            pitch = (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        }
        roll = (float) ObserverRig.smoothAngle(roll, wanted.rollDegrees(), dt, .12);
        lens.snapTo(position, yaw, pitch);
        if (MC.getCameraEntity() != lens) MC.setCameraEntity(lens);
    }
    /** Weapon view: the shared chase camera on the followed round; holds on its end point once it is gone. */
    private static void weaponFrame(float partial) {
        long now = System.nanoTime();
        double dt = weaponNs == 0 ? 1.0 / 60 : Mth.clamp((now - weaponNs) * 1.0e-9, 0, .1); weaponNs = now;
        if (MC.isPaused()) dt = 0;
        Entity m = level.getEntity(follow);
        if (ChaseableMunitions.isChaseable(m)) {
            weaponEnd = null;
            Vec3 p = m.getPosition(partial).add(0, m.getBbHeight() * 0.45, 0);
            Vec3 step = m.position().subtract(m.xo, m.yo, m.zo), v = step;
            if (v.lengthSqr() < 1.0e-6) v = m.getDeltaMovement();
            if (v.lengthSqr() < 1.0e-6) v = m.getLookAngle();
            if (!weaponRig.follow(now, dt, p, v, step.scale(20.0), Math.max(m.getBbWidth(), m.getBbHeight()), (from, to) -> {
                Vec3 hit = ObserverTerrain.clip(level, from, to);
                return hit == to ? null : hit;   // unknown/unloaded terrain is not a wall
            })) return;
        } else {
            if (weaponEnd == null) weaponEnd = weaponRig.target();
            if (weaponEnd == null) return;   // not synced yet: keep the last pose
            weaponRig.linger(dt, weaponEnd, position != null ? position : weaponEnd);
        }
        position = weaponRig.camera(); look = weaponRig.lookAt();
        if (position == null || look == null) return;
        Vec3 d = look.subtract(position);
        if (d.lengthSqr() > 1.0e-6) {
            yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            pitch = (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z)));
        }
        roll = (float) ObserverRig.smoothAngle(roll, 0, dt, .12);
        cameraBlocked = false;
        lens.snapTo(position, yaw, pitch);
        if (MC.getCameraEntity() != lens) MC.setCameraEntity(lens);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (!watching || feed() || event.getCamera()!=MC.gameRenderer.getMainCamera()) return;
        if(solvedFrame!=renderFrame){
            solvedFrame=renderFrame;
            vehicleFrame();   // After VS installs this frame's render transform, once across render passes.
        }
        if (!watching || position == null) return;
        event.setYaw(yaw); event.setPitch(pitch); event.setRoll(roll);
        try { CameraPositions.set(event.getCamera(), position); }
        catch (ReflectiveOperationException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[Observer] camera access failed", e); stop(); tell("观战相机不可用，已安全退出");
        }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void fov(ViewportEvent.ComputeFov event) {
        if (watching && !feed()) event.setFOV(fov);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void key(InputEvent.Key event) {
        // Forge emits this event after vanilla has opened the pause menu for Escape.
        if ((watching || pending) && event.getKey() == GLFW.GLFW_KEY_ESCAPE && event.getAction() == GLFW.GLFW_PRESS
                && (MC.screen == null || MC.screen instanceof net.minecraft.client.gui.screens.PauseScreen)) { stop(); return; }
        if (!watching || MC.screen != null || event.getAction() != GLFW.GLFW_PRESS) return;
        int key = event.getKey(); boolean ctrl = (event.getModifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            int n = key - GLFW.GLFW_KEY_1;
            if (n < ObserverView.values().length) chooseView(ObserverView.values()[n]);
            while (MC.options.keyHotbarSlots[n].consumeClick()) {} MC.options.keyHotbarSlots[n].setDown(false);
        } else if (key == GLFW.GLFW_KEY_LEFT_BRACKET) page = Math.max(0, page - 1);
        else if (key == GLFW.GLFW_KEY_RIGHT_BRACKET) page = Math.min(Math.max(0, (targets.size() - 1) / 9), page + 1);
        else if (key == GLFW.GLFW_KEY_R && ctrl) recording();
        else if (key == GLFW.GLFW_KEY_L && ctrl) letterbox = !letterbox;
        else if (key == GLFW.GLFW_KEY_A && ctrl) { autoFollow = !autoFollow; tell(autoFollow ? "自动跟弹：开（所选载具发射即跟随）" : "自动跟弹：关"); }
        else if (key == GLFW.GLFW_KEY_V && !ctrl) followNewest();
        else if (key == GLFW.GLFW_KEY_TAB) cycleMunition();
        else if (key == GLFW.GLFW_KEY_BACKSPACE) { if (follow != 0) unfollow(); }
        else if (key == GLFW.GLFW_KEY_0) { orbit = elevation = 0; distance = 1; fov = ObserverRig.DEFAULT_FOV_DEGREES; weaponRig.resetView(); }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (!watching || MC.screen != null) return;
        event.setCanceled(true);
        if (net.minecraft.client.gui.screens.Screen.hasControlDown())
            fov = Mth.clamp(fov - event.getScrollDelta() * 3, ObserverRig.MIN_FOV_DEGREES, ObserverRig.MAX_FOV_DEGREES);
        else if (weaponView()) weaponRig.zoom(event.getScrollDelta());
        else distance = Mth.clamp(distance * Math.pow(.9, event.getScrollDelta()), ObserverRig.MIN_DISTANCE_SCALE, ObserverRig.MAX_DISTANCE_SCALE);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void mouseButton(InputEvent.MouseButton.Pre event) {
        if (!watching || MC.screen != null || MC.getOverlay() != null || !MC.mouseHandler.isMouseGrabbed()) return;
        int button = event.getButton();
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return;
        // Cancel before vanilla spectator teleport/menu handling. Holding a button must not cycle every tick.
        event.setCanceled(true);
        net.minecraft.client.KeyMapping.set(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(button), false);
        while (MC.options.keyAttack.consumeClick()) {} MC.options.keyAttack.setDown(false);
        while (MC.options.keyUse.consumeClick()) {} MC.options.keyUse.setDown(false);
        if (event.getAction() == GLFW.GLFW_PRESS) cycleTarget(button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? -1 : 1);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        if (watching) { event.setCanceled(true); event.setSwingHand(false); }
    }
    @SubscribeEvent public static void movement(MovementInputUpdateEvent event) {
        if (!watching) return;
        event.getInput().leftImpulse = event.getInput().forwardImpulse = 0;
        event.getInput().jumping = event.getInput().shiftKeyDown = false;
    }
    @SubscribeEvent public static void hand(RenderHandEvent event) { if (watching && !feed()) event.setCanceled(true); }
    @SubscribeEvent public static void overlays(RenderGuiOverlayEvent.Pre event) {
        if (watching && event.getOverlay().id().equals(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id())) event.setCanceled(true);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        if (!watching || MC.options.hideGui || MC.screen != null) return;
        GuiGraphics g = event.getGuiGraphics(); int w = MC.getWindow().getGuiScaledWidth(), h = MC.getWindow().getGuiScaledHeight();
        if (letterbox) { int band = Math.max(8, h / 14); g.fill(0, 0, w, band, 0xFF000000); g.fill(0, h - band, w, h, 0xFF000000); }
        int panelW = Math.min(300, w - 16), y = 10;
        g.fill(6, y - 4, panelW, y + 45, 0xBD0B1420);
        g.drawString(MC.font, "观战  /  " + (view.ordinal() + 1) + "  " + viewName(view), 12, y, 0xA9DBFF, false);
        g.drawString(MC.font, "1–8 机位 · 9 跟弹 · 左/右键切换载具", 12, y + 13, 0xDEE7F0, false);
        g.drawString(MC.font, "滚轮距离 · Ctrl+滚轮变焦 · F8退出", 12, y + 26, 0xB5C3D2, false);
        int count = Math.min(9, targets.size() - page * 9), rowY = h - 24 - Math.max(0, count) * 12;
        for (int i = 0; i < count; i++) {
            ObserverTarget t = targets.get(page * 9 + i); int c = t.shipId() == selected ? 0x8DE4FF : 0xB8C6D1;
            String s = (t.shipId() == selected ? "▶  " : "·  ") + t.name();
            g.fill(6, rowY - 1, 208, rowY + 11, 0xA6101820);
            g.drawString(MC.font, MC.font.plainSubstrByWidth(s, 194), 11, rowY, c, false); rowY += 12;
        }
        String footer = (page + 1) + "/" + Math.max(1, (targets.size() + 8) / 9)
                + (ReplayRecorder.isRecording() ? "  Ctrl+R 停止并保存 · ● REC  " + ReplayRecorder.status() : "  Ctrl+R 开始录制 · Ctrl+L 遮幅 · F1 隐藏界面");
        g.drawString(MC.font, MC.font.plainSubstrByWidth(footer, w - 20), 10, h - 18, 0xDDDDDD, false);
        munitionPanel(g, w);
        if (waiting > 0) g.drawCenteredString(MC.font, "正在同步目标画面…", w / 2, h / 2, 0xFFFFFF);
        if(streamLimited)g.drawCenteredString(MC.font,"高速观战 · 正在同步目标附近的区块",w/2,84,0x93e8a3);
        else if(cameraBlocked)g.drawCenteredString(MC.font,"镜头等待地形或载具同步 · 可切机位或拉近",w/2,84,0x93e8a3);
        if (System.nanoTime() < messageUntil) g.drawCenteredString(MC.font, MC.font.plainSubstrByWidth(message, w - 30), w / 2, 68, 0xFFFFFF);
    }
    /** In-flight list from the server (launcher only when the server could tell). Spectators get no seeker/MITL control. */
    private static void munitionPanel(GuiGraphics g, int w) {
        int panelW = Math.min(196, w / 3), x = w - panelW - 6, y = 10, rows = Math.min(8, munitions.size());
        g.fill(x - 4, y - 4, w - 6, y + 38 + rows * 11, 0xBD0B1420);
        g.drawString(MC.font, "在飞弹药 " + munitions.size() + "  ·  自动跟弹 " + (autoFollow ? "开" : "关"), x, y, 0xA9DBFF, false);
        g.drawString(MC.font, MC.font.plainSubstrByWidth("9/V 跟最新 · Tab 轮换 · 退格键回载具", panelW), x, y + 12, 0xB5C3D2, false);
        g.drawString(MC.font, MC.font.plainSubstrByWidth("Ctrl+A 自动跟弹 · 滚轮距离", panelW), x, y + 23, 0xB5C3D2, false);
        for (int i = 0; i < rows; i++) {
            ObserverMunition m = munitions.get(i);
            String from = "未知发射者";
            for (ObserverTarget t : targets) if (m.launcherShipId() != 0 && t.shipId() == m.launcherShipId()) { from = t.name(); break; }
            String row = (m.entityId() == follow ? "▶ " : "· ") + m.label() + " · " + from;
            g.drawString(MC.font, MC.font.plainSubstrByWidth(row, panelW), x, y + 36 + i * 11, m.entityId() == follow ? 0x8DE4FF : 0xB8C6D1, false);
        }
        if (follow != 0 && weaponEnd != null)
            g.drawCenteredString(MC.font, "弹药已消失，停留后返回载具", w / 2, 96, 0xFFC578);
    }
}
