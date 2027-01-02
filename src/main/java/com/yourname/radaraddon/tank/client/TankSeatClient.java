package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.vehcam.VehicleChaseCam;
import com.yourname.radaraddon.tank.TankInputPacket;
import com.yourname.radaraddon.tank.TankNetwork;
import com.yourname.radaraddon.tank.TankSeatEntity;
import com.yourname.radaraddon.tank.TankStatePacket;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Method;

import static com.yourname.radaraddon.tank.TankInputPacket.*;

/** One local seat session. The server owns the actual bore, the reload clock, and all vehicle movement. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TankSeatClient {
    private TankSeatClient() {}

    static final TankAim AIM = new TankAim();
    static final TankScopeMotion MOTION = new TankScopeMotion();
    private static final TankKeys[] AMMO = {TankKeys.AMMO_1, TankKeys.AMMO_2, TankKeys.AMMO_3, TankKeys.AMMO_4};
    private static TankStatePacket state, pending;
    private static ClientLevel level;
    private static CameraType before;
    private static int pendingAge;
    private static long lastFrame;
    private static boolean blocked, cameraFailure;
    private static Method rotate;
    static int messageTime, laseTime, inspectionTime;
    static String message;

    public static boolean active() {
        return state != null && mounted(Minecraft.getInstance(), state);
    }

    private static boolean mounted(Minecraft mc, TankStatePacket p) {
        return mc.level != null && mc.level == level && mc.player != null && mc.player.isAlive()
                && mc.player.getVehicle() instanceof TankSeatEntity seat && seat.getId() == p.entityId();
    }

    public static TankStatePacket state() { return active() ? state : null; }
    public static long shipId() { return state != null ? state.ship() : 0; }
    public static boolean scoped() { return active() && (AIM.scoped() || scopeBlend() > 0.001); }
    public static double scopeBlend() { return active() ? (AIM.panoramic() ? 1.0 : MOTION.blend(System.nanoTime())) : 0.0; }
    public static boolean fullyScoped() { return active() && scopeBlend() >= 0.999; }
    public static boolean transitioning() { double b = scopeBlend(); return active() && b > 0.001 && b < 0.999; }
    public static int channel() { return AIM.channel(); }
    public static float viewYaw() { return AIM.viewYaw(); }
    public static float viewPitch() { return AIM.viewPitch(); }

    /** Spawn/passenger packets may trail the first snapshot. Never steer the previous mount. */
    public static void receive(TankStatePacket snapshot) {
        Minecraft mc = Minecraft.getInstance();
        if (snapshot.token() == 0) {
            if (pending != null && pending.entityId() == snapshot.entityId()) pending = null;
            if (state != null && state.entityId() == snapshot.entityId()) close(mc);
            return;
        }
        if (mc.level == null || mc.player == null) return;
        if (state != null && (state.token() != snapshot.token() || !active())) close(mc);
        level = mc.level;
        if (!mounted(mc, snapshot)) {
            pending = snapshot;
            pendingAge = 0;
            return;
        }
        pending = null;
        if (state == null) {
            before = mc.options.getCameraType();
            Vec3 bore = snapshot.bore();
            double yaw = bore.horizontalDistanceSqr() > 1e-6 ? Math.toDegrees(Math.atan2(-bore.x, bore.z)) : snapshot.hullYaw();
            AIM.reset(yaw, Math.toDegrees(Math.atan2(-bore.y, bore.horizontalDistance())));
            MOTION.reset();
            blocked = true;
            lastFrame = 0;
            messageTime = laseTime = 0;
            inspectionTime = 140;
        } else if (state.laseSeq() != snapshot.laseSeq()) {
            laseTime = 0;
        }
        state = snapshot;
        if (!state.hasPanorama() && AIM.panoramic()) AIM.togglePanorama();
        applyPerspective(mc);
    }

    private static void close(Minecraft mc) {
        if (before != null) mc.options.setCameraType(before);
        state = pending = null;
        before = null;
        level = null;
        AIM.reset(0, 0);
        MOTION.reset();
        TankKeys.clear();
        TankAudio.reset();
    }

    private static void applyPerspective(Minecraft mc) {
        CameraType wanted = scopeBlend() > 0.45 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK;
        if (mc.options.getCameraType() != wanted) mc.options.setCameraType(wanted);
    }

    private static void announce(String text) {
        message = text;
        messageTime = 40;
    }

    static void sightEdge(boolean down, long now) {
        MOTION.updateHold(down, now);
    }

    private static int readKeys() {
        if (TankKeys.exit()) return EXIT;
        int bits = 0;
        if (TankKeys.FORWARD.down()) bits |= FORWARD;
        if (TankKeys.BACK.down()) bits |= BACK;
        if (TankKeys.LEFT.down()) bits |= LEFT;
        if (TankKeys.RIGHT.down()) bits |= RIGHT;
        if (TankKeys.BRAKE.down()) bits |= BRAKE;
        if (TankKeys.UP.pressed()) bits |= UP;
        if (TankKeys.DOWN.pressed()) bits |= DOWN;
        long nowNs = System.nanoTime();
        MOTION.updateHold(TankKeys.SIGHT.held(), nowNs);
        if (TankKeys.OPTIC.pressed()) MOTION.toggleTap(nowNs);
        AIM.setScoped(MOTION.engaged());
        if (TankKeys.PANORAMA.pressed()) {
            if (state.hasPanorama()) AIM.togglePanorama();
            else announce("未安装车长周视镜");
        }
        if (TankKeys.CHANNEL.pressed()) AIM.cycleChannel();
        if (TankKeys.ZOOM.pressed()) AIM.cycleZoom();
        AIM.freeLook(TankKeys.FREE.held());
        if (AIM.free()) bits |= FREE;
        if (AIM.panoramic()) bits |= CITV;
        else if (AIM.scoped()) bits |= SCOPE;
        if (TankKeys.DESIGNATE.pressed() && AIM.independent()) {
            AIM.designate();
            bits |= SLEW;
            announce("SLEW TO CMDR");
        }
        if (TankKeys.LASE.pressed()) {
            bits |= LASE;
            laseTime = 20;
        }
        if (TankKeys.FIRE.down()) bits |= FIRE;
        if (TankKeys.SECONDARY.down()) bits |= SECONDARY;
        if (TankKeys.SMOKE.pressed()) bits |= SMOKE;
        for (int i = 0; i < AMMO.length; ++i) {
            if (!AMMO[i].pressed()) continue;
            if (TankAim.accepts(state.caliber(), i + 1)) bits |= AMMO1 << i;
            else announce("当前主炮不支持此弹种");
        }
        return bits;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (pending != null) {
            if (mounted(mc, pending)) receive(pending);
            else if (level != mc.level || ++pendingAge > 40) close(mc);
        }
        if (!active()) {
            if (state != null) close(mc);
            return;
        }
        if (messageTime > 0) --messageTime;
        if (laseTime > 0) --laseTime;
        if (inspectionTime > 0 && (state.caliber() > 0 || state.horizontalCannon())) --inspectionTime;
        boolean suspend = mc.screen != null || !mc.isWindowActive() || mc.getCameraEntity() != mc.player;
        int bits;
        if (suspend) {
            TankKeys.clear();
            AIM.freeLook(false);
            bits = BRAKE;
        } else {
            if (blocked) TankKeys.releaseVanilla(mc);
            bits = readKeys();
        }
        blocked = suspend;
        applyPerspective(mc);
        TankNetwork.sendToServer(new TankInputPacket(state.token(), bits, AIM.yaw(), AIM.pitch(), viewYaw(), viewPitch()));
        TankAudio.tick(state, AIM.scoped());
    }

    public static boolean mouse(double yaw, double pitch) {
        if (!active()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getCameraEntity() != mc.player || !mc.isWindowActive()) return false;
        AIM.freeLook(TankKeys.FREE.held());
        AIM.turn(yaw, pitch);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void button(InputEvent.MouseButton.Pre event) {
        if (TankKeys.onButton(event.getButton(), event.getAction())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (!scoped() || !TankKeyContext.TANK_SEAT.isActive()) return;
        AIM.wheel((int)Math.signum(event.getScrollDelta()));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (!TankKeyContext.TANK_SEAT.isActive() || !(event.isAttack() || event.isUseItem())) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        if (!(event.getEntity().getVehicle() instanceof TankSeatEntity)) return;
        var input = event.getInput();
        input.forwardImpulse = input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    @SubscribeEvent public static void hand(RenderHandEvent event) {
        if (scopeBlend() > 0.35) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !active()) return;
        applyPerspective(Minecraft.getInstance());
        long now = System.nanoTime();
        if (lastFrame != 0) AIM.advance((now - lastFrame) * 1e-9);
        lastFrame = now;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void zoom(ViewportEvent.ComputeFov event) {
        double b = scopeBlend();
        if (b <= 0.001 || !event.usedConfiguredFov() || CameraOwnership.feedCapturing()) return;
        double factor = Math.pow(Math.max(1.0, AIM.rawMagnification()), b);
        double fov = Math.toDegrees(2.0 * Math.atan(Math.tan(Math.toRadians(event.getFOV()) * 0.5) / factor));
        event.setFOV(fov);
        HudWorldProjector.noteWorldFov(event.getFOV());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (!active() || CameraOwnership.feedCapturing()) return;
        if (Minecraft.getInstance().getCameraEntity() != Minecraft.getInstance().player) return;
        try {
            double blend = scopeBlend();
            if (blend > 0.001) {
                Vec3 opticEye = (AIM.panoramic() ? state.panorama() : state.optic())
                        .add(renderOffset((float)event.getPartialTick()));
                Vec3 chasePos = VehicleChaseCam.lastPos();
                Vec3 pos = (blend >= 0.999 || chasePos == null) ? opticEye : chasePos.lerp(opticEye, blend);
                CameraPositions.set(event.getCamera(), pos);
                event.setYaw(viewYaw());
                event.setPitch(viewPitch());
                event.setRoll(0);
            } else if (!VehicleChaseCam.active()) return;
            // Keep the camera vectors used by projection and picking aligned with Forge's draw angles.
            if (rotate == null) rotate = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90572_", float.class, float.class);
            rotate.invoke(event.getCamera(), event.getYaw(), event.getPitch());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!cameraFailure) com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[Tank] sight camera unavailable", ex);
            cameraFailure = true;
            if (AIM.scoped()) {
                AIM.reset(AIM.yaw(), AIM.pitch());
                applyPerspective(Minecraft.getInstance());
                announce("瞄具不可用");
            }
        }
    }

    /** Use only the rendered seat translation. Rotating the sight direction here would undo stabilization. */
    static Vec3 renderOffset(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (state.ship() <= 0 || !(mc.player.getVehicle() instanceof TankSeatEntity seat)) return Vec3.ZERO;
        var cell = seat.seatCell();
        if (cell == null) return Vec3.ZERO;
        var ship = VsPhysics.clientShip(mc.level, state.ship());
        if (ship == null) return Vec3.ZERO;
        Vec3 local = TurretFrames.point(mc.level, cell, Vec3.atCenterOf(cell), partial);
        Vec3 point = VsPhysics.pointToWorld(ship, local, true);
        if (point == null || point.distanceToSqr(state.seat()) > 32 * 32) return Vec3.ZERO;
        return point.subtract(state.seat());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (state != null || pending != null) close(Minecraft.getInstance());
        cameraFailure = false;
    }
}
