package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Client-thread bridge between the main flight camera and one existing EO operator session.
 * The render hooks only read/interpolate confirmed state. All ray queries and commands run on client tick. */
public final class FlightPhotoOptics {
    private static final FlightPhotoSource source = new FlightPhotoSource();
    private static final FlightPhotoTracker track = new FlightPhotoTracker();
    private static final EoLaserCommandState laser = new EoLaserCommandState();
    private static FlightPhotoPick hint, requested;
    private static Vec3 fixed, lastPoint;
    private static EoStatePacket observation;
    private static boolean wasF, wasG, wasL, breakRequested, marking;
    private static int scan, searching, aligning;
    private static boolean confirmAfterToggle, watchForRack, turretRequest;
    private static long aimTick, aimSequence;
    private FlightPhotoOptics() {}

    static boolean active() { return source.active(); }
    static boolean controlsRack() {
        if (!source.rack() || !source.valid(Minecraft.getInstance(), System.nanoTime())) return false;
        if (FlightPhotoView.selected()) return true;
        // Keep the exact flight lease after short T. A generic radar shot loses the pod source.
        var rack = FlightPhotoWeapons.selected();
        return marking && source.ready() && rack != null && rack.kind() == com.yourname.radaraddon.LaserPodRackScan.KIND_VIKHR;
    }
    static boolean integral() { return source.integral(); }

    /** Only an acknowledged PT / AREA may be shown as a turret lock. */
    public static boolean turretLocked() {
        return turretRequest && source.ready() && !breakRequested && track.locked() && !track.memory()
                && EoClientSession.observationFresh() && FlightPhotoSource.turret(Minecraft.getInstance()) != null;
    }

    static boolean turretTracking() {
        return turretRequest && (track.pending() || track.locked()) && FlightPhotoSource.turret(Minecraft.getInstance()) != null;
    }

    public static boolean resumeLens() { return source.ready() && track.keep(marking); }
    public static boolean badge() { return searching > 0 || source.ready() && track.keep(marking); }
    public static double snap() { return FlightPhotoWeapons.cannonDirect() ? CannonSoftTrack.progress() : track.snap(); }
    public static String code() {
        if (FlightPhotoWeapons.cannonDirect()) return CannonSoftTrack.code();
        if (searching > 0) return "SRCH";
        if (!source.ready()) return null;
        if (track.memory()) return "MEM";
        if (track.locked()) return fixed != null || requested != null && requested.area() ? "AREA" : "PT";
        if (track.pending()) return "ACQ";
        return marking ? "MARK" : "SRCH";
    }

    static boolean ownsBinding(KeyMapping key) {
        return active() && (key.getKey().equals(EoKeys.UNTRACK.getKey())
                || FlightPhotoView.selected() && key.getKey().equals(EoKeys.TRACK.getKey()))
                || ownsLaser() && key.getKey().equals(EoKeys.LASER.getKey());
    }

    static boolean ownsLaser() {
        return active() || RackSeekerTile.shortControl();
    }

    static boolean physicalSight() {
        return source.active() && !source.rack() && !source.integral();
    }

    public static boolean acceptPod(BlockPos pos) { return source.acceptPod(Minecraft.getInstance(), pos); }
    static boolean onExit(BlockPos pos) {
        if (source.waiting() && BlockPos.ZERO.equals(pos)) {
            // The server has already displayed the reason. Restore the sight without retrying ENTER.
            Minecraft mc = Minecraft.getInstance();
            boolean restore = source.valid(mc, System.nanoTime()) && FlightPhotoView.selected();
            stop();
            source.forgetGrant();
            if (restore) source.resumeTurret(mc);
            return true;
        }
        if (!source.at(pos)) return false;
        stop();
        return true;
    }

    private static void notice(Minecraft mc, String text) {
        if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true);
    }

    public static void show() {
        searching = 0;
        if (source.active()) return;
        RackSeekerTile.preparePhoto();
        if (!FlightPhotoWeapons.cannonDirect()) source.open(Minecraft.getInstance());
        watchForRack = !source.active() && FlightPhotoSource.selectedRack() == null;
        syncKeys();
    }

    public static void hide() {
        CannonSoftTrack.clear();
        FlightPhotoRecognition.clear();
        hint = null;
        confirmAfterToggle = false;
        if (!source.ready() || !track.keep(marking)) stop();
        else if (track.pending()) release();
    }

    public static void fullScreen() {
        stop();
        source.forgetGrant();
    }

    public static void stop() {
        CannonSoftTrack.clear();
        ground = null; rest = 0;
        FlightPhotoRecognition.clear();
        FlightPhotoBeam.clear();
        if (source.active()) {
            boolean owned = source.owns();
            EoStatePacket latest = source.ready() ? EoClientSession.state() : null;
            source.close(latest != null && laser.enabled(latest.laserEnabled, latest.ackSeq));
            if (owned) EoKeyLatch.clear();
            clearTracking(owned);
            track.reset();
        }
        laser.reset();
        searching = 0;
        scan = 0;
        marking = confirmAfterToggle = watchForRack = false;
    }

    private static void clearTracking(boolean resetDisplay) {
        requested = hint = null;
        lastPoint = fixed = null;
        observation = null;
        breakRequested = turretRequest = false;
        aligning = 0;
        if (resetDisplay) EoTrackFollow.reset();
    }

    /** Hide the old point synchronously, but send the unlock once at tick end. */
    public static void breakTrack() { breakRequested = track.locked() || track.pending(); }

    public static Vec3 trackPoint() {
        if (!source.ready() || breakRequested) return null;
        if (track.pending()) return requested == null ? null : requested.point();
        if (!track.locked()) return null;
        if (fixed != null) return fixed;
        if (observation == null || !EoClientSession.observationFresh()) return lastPoint;
        Minecraft mc = Minecraft.getInstance();
        Vec3 point = EoTrackFollow.flightPoint(mc, observation, !track.memory(), mc.getFrameTime(),
                requested == null ? -1 : requested.entityNumber(), requested != null && requested.localAnchor() == null);
        return OpticalTargetRef.finite(point) ? point : lastPoint;
    }

    public static Vec3 displayPoint() {
        if (FlightPhotoWeapons.cannonDirect()) return CannonSoftTrack.displayPoint();
        if (track.locked() || track.pending()) return trackPoint();
        return hint == null || hint.area() ? null : hint.point();
    }

    /** Measured sight, deliberately separate from a suggested box or a pending selection. */
    public static Vec3 aimPoint() {
        if (!source.ready() || !EoClientSession.observationFresh() || track.memory() || breakRequested) return null;
        EoStatePacket s = EoClientSession.state();
        if (s == null || !track.acknowledged(s.ackSeq)) return null;
        Vec3 p = illuminating() ? FlightPhotoBeam.endpoint(s) : s.aim;
        return OpticalTargetRef.finite(p) && p.lengthSqr() > 1e-8 ? p : null;
    }

    static boolean illuminating() {
        return source.ready() && marking && EoClientSession.observationFresh()
                && EoClientSession.state().laserEnabled && EoClientSession.state().laser;
    }

    private static void syncKeys() {
        wasF = EoKeys.down(EoKeys.TRACK);
        wasG = EoKeys.down(EoKeys.UNTRACK);
        wasL = EoKeys.down(EoKeys.LASER);
        EoKeyLatch.consume(EoKeys.TRACK);
        EoKeyLatch.consume(EoKeys.UNTRACK);
        EoKeyLatch.consume(EoKeys.LASER);
    }

    private static void release() {
        if (source.ready()) EoClientSession.action(EoAction.UNTRACK);
        track.release(EoClientSession.lastSentSequence());
        clearTracking(true);
    }

    private static void lost() {
        if (FlightPhotoView.selected()) release();
        else {
            stop();
            searching = FlightPhotoTracker.SEARCH_BADGE;
        }
    }

    /** Require both the accepted sequence and the requested object. The server's acquisition gate can
     * hit another hull, including a friendly behind the edge of the cross. Never present that as PT. */
    private static void update(Minecraft mc, EoStatePacket state) {
        boolean fresh = EoClientSession.observationFresh();
        boolean ack = track.acknowledged(state.ackSeq);
        marking = laser.enabled(state.laserEnabled, state.ackSeq);
        boolean pinned = marking && !laser.awaiting(state.ackSeq) && state.laserHold != null;
        if (aligning > 0) return;
        boolean measured = ack && fresh && "TRACKING".equals(state.trackState) && state.target != null;
        if (measured && (track.pending() || track.locked() || pinned)) {
            if (FlightPhotoPick.rejected(mc, source.ship(), state.target)
                    || requested != null && !(pinned ? requested.covers(mc, state.laserHold) : requested.matches(state.target))) {
                lost();
                return;
            }
            fixed = pinned ? state.laserHold : null;
            if (pinned) requested = new FlightPhotoPick(0, null, -1, fixed);
            lastPoint = pinned ? fixed : state.aim;
            observation = state;
            track.observe(true, !pinned || state.laser);
        } else if (track.pending() || track.locked()) {
            if (ack && fresh && ("LOST".equals(state.trackState) || "SEARCHING".equals(state.trackState))) {
                lost();
                return;
            }
            // Memory is allowed to interpolate only the last server estimate, never a hidden live entity.
            if (ack && fresh && "MEMORY".equals(state.trackState) && state.target != null
                    && requested != null && requested.matches(state.target)) {
                observation = state;
                lastPoint = state.aim;
            } else observation = null;
            track.observe(false, false);
        }
        if (track.expired()) lost();
    }

    /** An AIM packet only sets desiredWorld. Wait for a later measurement before asking the server
     * to capture a point. L+F samples the current optical axis immediately, including during fast pans. */
    private static void acquire(Minecraft mc, EoStatePacket state, long now) {
        if (requested == null) { release(); return; }
        Vec3 eye = CraftClient.photoPosition();
        if (aligning > 0 && ++aligning > 32) { release(); return; }
        if (!OpticalTargetRef.finite(eye) || !EoClientSession.observationFresh()) return;
        if (aligning > 0 && state.ackSeq >= aimSequence && state.tick >= aimTick + 2
                && OpticalTargetRef.finite(state.aim)) {
            if (requested.covers(mc, state.aim)) {
                if (turretRequest) EoClientSession.trackTurret();
                else EoClientSession.action(EoAction.TRACK);
                track.request(EoClientSession.lastSentSequence());
                aligning = 0;
                return;
            }
        }
        if (now - lastReference < FlightPhotoTracker.AIM_INTERVAL) return;
        // Only while acquiring. Never override an established track, or send a hidden target's coordinates.
        if (aligning == 0 && (!"ACQUIRING".equals(state.trackState) || !track.acknowledged(state.ackSeq))) return;
        FlightPhotoPick next = requested.sample(mc, eye, source.ship());
        if (next == null || !requested.same(next)) { release(); return; }
        requested = next;
        sendReference(now, false, next.point());
    }

    private static long lastReference;
    private static void sendReference(long now, boolean slewing, Vec3 point) {
        EoClientSession.sendAimWorld(CraftClient.photoYaw(), CraftClient.photoPitch(),
                (float)(1 / FlightPhotoView.zoom()), slewing, point);
        track.sent(now);
        lastReference = now;
    }

    // Local world-space anchor. It never confirms a track, changes the laser or sends an aim command.
    private static Vec3 ground;
    private static BlockPos groundRack;
    private static int rest;
    public static Vec3 stabilized() {
        return FlightPhotoView.highPower() && !CraftClient.photoSlewing() && !track.locked() && !track.pending()
                ? ground : null;
    }
    private static void stabilize(Minecraft mc) {
        if (!FlightPhotoView.highPower()) {
            ground = null;
            groundRack = null;
            rest = 0;
            return;
        }
        var entry = FlightPhotoWeapons.selected();
        BlockPos rack = entry == null ? null : entry.rackPos();
        Vec3 eye = CraftClient.photoPosition();
        if (FlightPhotoView.blend() < .98 || CraftClient.photoSlewing()
                || track.locked() || track.pending() || mc.level == null || mc.player == null || eye == null
                || !java.util.Objects.equals(groundRack, rack)) {
            ground = null;
            groundRack = rack;
            rest = 0;
            return;
        }
        if (ground != null) {
            double d = eye.distanceToSqr(ground);
            if (d > 4 && d < 4096 * 4096) return;
            ground = null;
            rest = 0;
        }
        if (++rest < 3) return;
        rest = 0;
        Vec3 end = eye.add(Vec3.directionFromRotation(CraftClient.photoPitch(), CraftClient.photoYaw()).scale(4096));
        var ray = com.yourname.radaraddon.vs2.WorldShipRayClip.clipWorld(mc.level, eye, end);
        if (!ray.miss() && ray.location().distanceToSqr(eye) > 4) ground = ray.location();
    }

    static void tick(Minecraft mc) {
        // Avoid recapturing a ground aim while the flight cursor is steering the aircraft.
        boolean direct = FlightPhotoWeapons.cannonDirect();
        boolean laserTap = direct && EoKeyLatch.consume(EoKeys.LASER);
        if (direct && !(mc.screen == null && mc.isWindowActive() && (laserTap || EoKeys.down(EoKeys.LASER) && !wasL))) {
            wasL = EoKeys.down(EoKeys.LASER);
            if (source.active() || ground != null) stop();
            watchForRack = true;
            CannonSoftTrack.tick(mc);
            return;
        }
        CannonSoftTrack.clear();
        stabilize(mc);
        if (searching > 0) searching--;
        if (!source.active() && !watchForRack && !ownsLaser()) return;
        boolean focused = mc.screen == null && mc.isWindowActive();
        boolean g = EoKeys.down(EoKeys.UNTRACK);
        boolean cancel = EoKeyLatch.consume(EoKeys.UNTRACK) || g && !wasG;
        wasG = g;
        if (focused && cancel) {
            if (FlightPhotoView.selected() && source.ready() && !source.rack() && FlightPhotoSource.turret(mc) != null && !marking)
                release();
            else stop();
            syncKeys();
            return;
        }
        boolean l = EoKeys.down(EoKeys.LASER);
        boolean pressed = laserTap || EoKeyLatch.consume(EoKeys.LASER) || l && !wasL;
        wasL = l;
        boolean f = EoKeys.down(EoKeys.TRACK);
        boolean confirm = EoKeyLatch.consume(EoKeys.TRACK) || f && !wasF;
        wasF = f;
        if (focused && pressed && FlightPhotoView.selected() && (!source.active() || source.integral())) {
            // The integral sight has no emitter. Transfer control before sending a laser command.
            stop();
            source.requestLaser(mc);
            if (!source.active()) {
                notice(mc, "§e光电通道不可用，请检查座椅与设备连接");
                return;
            }
        }
        if (!source.active()) {
            // A free camera may receive its first store snapshot later. Never retry after G or timeout.
            if (watchForRack && focused && FlightPhotoView.selected()
                    && (FlightPhotoSource.selectedRack() != null || FlightPhotoSource.turret(mc) != null)) show();
            return;
        }
        long now = System.nanoTime();
        if (focused && FlightPhotoView.selected() && source.reselect(mc)) {
            stop();
            show();
            return;
        }
        if (!source.valid(mc, now)) {
            boolean timeout = FlightPhotoView.selected() && source.timedOut(mc, now);
            boolean restore = timeout && !source.rack() && !source.integral();
            stop();
            if (timeout) notice(mc, "§e光电连接超时，请检查吊舱后重试");
            if (restore) source.resumeTurret(mc);
            return;
        }
        boolean toggle = laser.toggle(pressed, source.ready(), focused);
        if (!source.ready()) {
            confirmAfterToggle = laser.queued() && (confirmAfterToggle || confirm);
            return;
        }
        EoStatePacket state = EoClientSession.state();
        if (state == null) return;
        update(mc, state);
        if (!source.ready()) return;
        if (illuminating()) FlightPhotoBeam.tick(mc, state, source.ship(), source.rack());
        else FlightPhotoBeam.clear();
        if (!focused) {
            FlightPhotoRecognition.clear();
            hint = null; confirmAfterToggle = false; return;
        }
        if (breakRequested) { release(); return; }
        if (!FlightPhotoView.selected()) {
            if (toggle || !track.keep(marking)) stop();
            return;
        }
        if (toggle) {
            if (track.locked() || track.pending()) release();
            EoClientSession.action(EoAction.LASER);
            marking = !marking;
            confirmAfterToggle = marking && (confirm || confirmAfterToggle);
            laser.command(marking, EoClientSession.lastSentSequence());
            track.release(EoClientSession.lastSentSequence());
            clearTracking(true);
        }
        boolean image = !marking && FlightPhotoWeapons.imageSelected() && EoClientSession.observationFresh();
        if (image) FlightPhotoRecognition.tick(mc, source.ship());
        else FlightPhotoRecognition.clear();
        if (track.locked() || track.pending()) {
            if (confirm) release();
            else if (track.pending()) acquire(mc, state, now);
            return;
        }
        if (!EoClientSession.observationFresh() || !track.acknowledged(state.ackSeq)) return;
        Vec3 eye = CraftClient.photoPosition();
        if (!OpticalTargetRef.finite(eye) || FlightPhotoView.blend() < .7) return;
        float yaw = CraftClient.photoYaw(), pitch = CraftClient.photoPitch();
        Vec3 axis = Vec3.directionFromRotation(pitch, yaw);
        double zoom = FlightPhotoView.zoom();
        if (confirmAfterToggle) {
            confirmAfterToggle = false;
            if (marking) confirm = true;
        }
        if (confirm || scan++ % 2 == 0) {
            FlightPhotoPick next = FlightPhotoPick.pick(mc, eye, axis, source.ship(), zoom);
            boolean body = next != null && !next.area() && !marking;
            track.candidate(body, body && next.same(hint), image);
            hint = next;
        }
        // A clear surface may be selected deliberately. Only moving-body candidates auto-confirm.
        boolean explicit = !source.rack() && FlightPhotoSource.turret(mc) != null;
        boolean lock = hint != null && (confirm || !explicit && !hint.area() && !marking && track.snap() >= 1);
        if (lock || track.aimDue(now)) {
            Vec3 point = hint == null ? null : hint.point();
            sendReference(now, !lock && CraftClient.photoSlewing(), point);
        }
        if (lock) {
            turretRequest = confirm && !marking && FlightPhotoSource.turret(mc) != null;
            requested = hint;
            hint = null;
            aimTick = state.tick;
            aimSequence = EoClientSession.lastSentSequence();
            track.request(aimSequence);
            aligning = 1;
        }
    }
}
