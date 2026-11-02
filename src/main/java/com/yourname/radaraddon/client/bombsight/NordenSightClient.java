package com.yourname.radaraddon.client.bombsight;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.bombsight.net.NordenAimPacket;
import com.yourname.radaraddon.bombsight.net.NordenCommandPacket;
import com.yourname.radaraddon.bombsight.net.NordenNetwork;
import com.yourname.radaraddon.bombsight.net.NordenOpenPacket;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.firecontrol.norden.NordenSync;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * NB-1 Norden bombsight, client. A detached lens camera (PeriscopeCameraEntity) at the sight, the line of sight held in the world
 * frame (the aircraft's pitch / roll / shake never enter it; only the lens position follows the ship's render transform each frame).
 * <ul>
 * <li>Before sync the mouse turns the line of sight.</li>
 * <li>Left click: sync. The ground under the cross (NordenGroundRay, loaded chunks only) becomes the aim; from then on the target
 * offset d from the lens is driven at the rate V each tick (Norden rate tracking) and the mouse trims d. Aided mode drives with the
 * server's VS velocity of the sight; hardcore mode with NordenSync's least-squares fit of the held line of sight (starting from the
 * airspeed along the nose), so trims held as a rate become the rate.</li>
 * <li>The aim (target point, sync velocity, flags) goes to the server every 2 ticks; the server solves and releases.</li>
 * </ul>
 * Keys while in the sight: mouse, LMB sync, R unsync, G arm/safe, Space manual release, wheel zoom, [ ] stick count, ; ' interval,
 * M aided/hardcore, RMB or Esc leave. Top-level class (EventBus subscriber).
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenSightClient {
    private static final int LOCAL_ENTITY_ID = -880077;
    static final float[] ZOOM = {1f, 0.5f, 0.25f, 0.125f};
    static final float BASE_FOV_MUL = 0.6f;
    private static final Minecraft mc = Minecraft.getInstance();

    static boolean active;
    @Nullable static BlockPos sight;
    @Nullable private static PeriscopeCameraEntity cam;
    @Nullable private static CameraType savedCamera;
    static float losYaw, losPitch = 60f;
    static int zoom;
    static boolean synced, hardcore;
    static double groundY, dX, dZ, vX, vZ;
    static final NordenSync SYNC = new NordenSync();
    private static long tick;
    @Nullable static NordenSolutionPacket solution;
    static Vec3 lens = Vec3.ZERO;
    /** This frame's camera pose (HUD projection). */
    static Vec3 frameLens = Vec3.ZERO;
    static float frameYaw, framePitch;
    @Nullable static String flash;
    static int flashTicks;
    private static double pendYaw, pendPitch;
    private static final boolean[] keyWas = new boolean[10];

    private NordenSightClient() {}

    public static boolean isActive() { return active; }

    // ------------------------------------------------------------------------------------------------------------- network
    public static void onOpen(NordenOpenPacket p) {
        if (!p.open) { cleanup(); return; }
        if (mc.player == null || mc.level == null) return;
        if (active) cleanup();
        active = true;
        sight = p.sight.immutable();
        losYaw = p.headingYaw;
        losPitch = 60f;
        zoom = 0;
        synced = false;
        hardcore = false;
        solution = null;
        SYNC.reset();
        pendYaw = pendPitch = 0;
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        lens = lensWorld(1f);
        cam = new PeriscopeCameraEntity(mc.level);
        cam.setId(LOCAL_ENTITY_ID);
        cam.snapTo(lens, losYaw, losPitch);
        mc.setCameraEntity(cam);
        note("诺顿瞄准器：左键同步  G 待投/保险  空格手投  M 辅助/硬核  右键退出");
    }

    public static void onSolution(NordenSolutionPacket p) {
        if (!active || sight == null || !sight.equals(p.sight)) return;
        solution = p;
        hardcore = (p.flags & NordenSolutionPacket.HARDCORE) != 0;
        if (synced && !hardcore) { vX = p.vx; vZ = p.vz; } // aided: the VS velocity of the sight drives the rate
    }

    private static void send(int cmd, int value) {
        if (sight != null && mc.getConnection() != null) NordenNetwork.sendToServer(new NordenCommandPacket(sight, cmd, value));
    }

    // ------------------------------------------------------------------------------------------------------------- leave
    static void exit() {
        if (!active) return;
        send(NordenCommandPacket.EXIT, 0);
        cleanup();
    }

    static void cleanup() {
        boolean was = active;
        active = false;
        synced = false;
        solution = null;
        SYNC.reset();
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (cam != null) { cam.discard(); cam = null; }
        if (was && savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
        sight = null;
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) { cleanup(); }

    // ------------------------------------------------------------------------------------------------------------- geometry
    /** Lens point: block centre 0.3 under its middle, through the ship's render transform. */
    static Vec3 lensWorld(float partial) {
        if (sight == null || mc.level == null) return Vec3.ZERO;
        Vec3 local = new Vec3(sight.getX() + 0.5, sight.getY() + 0.2, sight.getZ() + 0.5);
        Object ship = VsPhysics.shipAt(mc.level, sight);
        Vec3 w = ship != null ? VsPhysics.pointToWorld(ship, local, true) : null;
        return w != null ? w : local;
    }

    static Vec3 dirOf(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    static float yawOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }

    static float pitchOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z))); }

    /** Height of the lens over the synced ground (blocks). */
    static double height() { return lens.y - groundY; }

    static float fovMul() { return BASE_FOV_MUL * ZOOM[zoom]; }

    // ------------------------------------------------------------------------------------------------------------- mouse
    /** Called from EoMouseInput.capture with degrees (vanilla 0.15 factor applied). */
    public static boolean captureMouse(double yawDeg, double pitchDeg) {
        if (!active) return false;
        if (mc.screen != null) return true;
        double gain = ZOOM[zoom];
        pendYaw += yawDeg * gain;
        pendPitch += pitchDeg * gain;
        return true;
    }

    /** Applies the mouse: turns the free line of sight, or trims the synced target offset. */
    private static void applyMouse() {
        if (pendYaw == 0 && pendPitch == 0) return;
        if (!synced) {
            losYaw += (float) pendYaw;
            losPitch = Mth.clamp(losPitch + (float) pendPitch, 3f, 90f);
        } else {
            double h = height();
            Vec3 los = new Vec3(dX, -h, dZ).normalize();
            float y = yawOf(los) + (float) pendYaw, p = Mth.clamp(pitchOf(los) + (float) pendPitch, 3f, 90f);
            Vec3 n = dirOf(y, p);
            double ox = NordenSync.offsetX(h, n.x, n.y), oz = NordenSync.offsetZ(h, n.z, n.y);
            if (Double.isFinite(ox) && Double.isFinite(oz)) { dX = ox; dZ = oz; }
        }
        pendYaw = pendPitch = 0;
    }

    // ------------------------------------------------------------------------------------------------------------- tick
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !active) return;
        if (mc.player == null || mc.level == null || sight == null) { cleanup(); return; }
        if (flashTicks > 0) flashTicks--;
        tick++;
        lens = lensWorld(1f);
        if (mc.player.position().distanceTo(lens) > 12) { exit(); return; }
        keys();
        applyMouse();
        if (synced) {
            dX -= vX;
            dZ -= vZ;
            double h = height();
            Vec3 los = new Vec3(dX, -h, dZ).normalize();
            SYNC.add(tick, h, los.x, los.y, los.z);
            if (hardcore && SYNC.solved() && SYNC.samples() >= NordenSync.MIN_SAMPLES) { vX = SYNC.groundVx(); vZ = SYNC.groundVz(); }
            losYaw = yawOf(los);
            losPitch = pitchOf(los);
            if ((tick & 1) == 0) sendAim(true);
        }
        if (cam != null && mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
    }

    private static void sendAim(boolean on) {
        if (sight == null || mc.getConnection() == null) return;
        int flags = on ? NordenAimPacket.SYNCED : 0;
        if (hardcore) flags |= NordenAimPacket.HARDCORE;
        if (SYNC.solved()) flags |= NordenAimPacket.SYNC_SOLVED;
        double tx = lens.x + dX, tz = lens.z + dZ;
        float gx = (float) (SYNC.solved() ? SYNC.groundVx() : vX), gz = (float) (SYNC.solved() ? SYNC.groundVz() : vZ);
        NordenNetwork.sendToServer(new NordenAimPacket(sight, tx, groundY, tz, gx, gz, (float) SYNC.climb(), (float) SYNC.residual(), flags));
    }

    private static void doSync() {
        if (mc.level == null) return;
        Vec3 hit = NordenGroundRay.cast(mc.level, lens, dirOf(losYaw, losPitch));
        if (hit == null || hit.y >= lens.y - 1) { note("十字线下没有已加载的地面（超出视距）"); return; }
        groundY = hit.y;
        dX = hit.x - lens.x;
        dZ = hit.z - lens.z;
        SYNC.reset();
        NordenSolutionPacket s = solution;
        if (s != null && !hardcore) { vX = s.vx; vZ = s.vz; }
        else if (s != null) {
            // hardcore start: airspeed along the nose (no wind in this game; the operator trims the drift out)
            double spd = Math.sqrt(s.vx * s.vx + s.vz * s.vz), y = Math.toRadians(s.headingYaw);
            vX = -Math.sin(y) * spd; vZ = Math.cos(y) * spd;
        } else { vX = vZ = 0; }
        synced = true;
        sendAim(true);
        note(String.format(java.util.Locale.ROOT, "已同步：目标高 %.0f，斜距 %.0f 格", groundY, hit.distanceTo(lens)));
    }

    private static void unsync() {
        if (!synced) return;
        synced = false;
        SYNC.reset();
        sendAim(false);
    }

    private static boolean edge(int idx, int key) {
        boolean down = InputConstants.isKeyDown(mc.getWindow().getWindow(), key);
        boolean e = down && !keyWas[idx];
        keyWas[idx] = down;
        return e;
    }

    private static void keys() {
        if (mc.screen != null) return;
        NordenSolutionPacket s = solution;
        if (edge(0, GLFW.GLFW_KEY_G)) {
            boolean armed = s != null && (s.flags & NordenSolutionPacket.ARMED) != 0;
            if (!armed && !synced) note("先同步再待投");
            send(armed ? NordenCommandPacket.SAFE : NordenCommandPacket.ARM, 0);
        }
        if (edge(1, GLFW.GLFW_KEY_SPACE)) send(NordenCommandPacket.MANUAL_RELEASE, 0);
        if (edge(2, GLFW.GLFW_KEY_R)) unsync();
        int count = s != null ? s.stickCount : 1, interval = s != null ? s.stickInterval : 4;
        if (edge(3, GLFW.GLFW_KEY_LEFT_BRACKET)) send(NordenCommandPacket.STICK_COUNT, count - 1);
        if (edge(4, GLFW.GLFW_KEY_RIGHT_BRACKET)) send(NordenCommandPacket.STICK_COUNT, count + 1);
        if (edge(5, GLFW.GLFW_KEY_SEMICOLON)) send(NordenCommandPacket.STICK_INTERVAL, interval - 1);
        if (edge(6, GLFW.GLFW_KEY_APOSTROPHE)) send(NordenCommandPacket.STICK_INTERVAL, interval + 1);
        if (edge(7, GLFW.GLFW_KEY_M)) {
            hardcore = !hardcore;
            send(NordenCommandPacket.MODE, hardcore ? 1 : 0);
            note(hardcore ? "硬核：按同步测得的地速解算" : "辅助：按实测船速解算");
        }
    }

    static void note(String s) {
        flash = s;
        flashTicks = 60;
        if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), true);
    }

    // ------------------------------------------------------------------------------------------------------------- frame
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !active || cam == null) return;
        applyMouse();
        Vec3 l = lensWorld(e.renderTickTime);
        float yaw = losYaw, pitch = losPitch;
        if (synced) {
            double h = l.y - groundY;
            // The tracked ground point is lens + d as of the last tick (it only moves on the ground when the drive rate is wrong);
            // between ticks the cross stays on it while the lens follows the ship's render transform.
            Vec3 tgt = new Vec3(lens.x + dX, groundY, lens.z + dZ);
            Vec3 d = tgt.subtract(l);
            if (h > 0.5 && d.lengthSqr() > 1e-6) { yaw = yawOf(d); pitch = pitchOf(d); }
        }
        cam.snapTo(l, yaw, pitch);
        frameLens = l; frameYaw = yaw; framePitch = pitch;
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (active) e.setFOV(e.getFOV() * fovMul());
    }

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent e) {
        if (!active || e.getEntity() != mc.player) return;
        e.getInput().forwardImpulse = 0;
        e.getInput().leftImpulse = 0;
        e.getInput().jumping = false;
        e.getInput().shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScroll(InputEvent.MouseScrollingEvent e) {
        if (!active) return;
        zoom = Mth.clamp(zoom + (e.getScrollDelta() > 0 ? 1 : -1), 0, ZOOM.length - 1);
        e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseButton(InputEvent.MouseButton.Pre e) {
        if (!active || mc.screen != null) return;
        if (e.getAction() != GLFW.GLFW_PRESS) { e.setCanceled(true); return; }
        if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT) doSync();
        else if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) exit();
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered e) {
        if (!active) return;
        e.setCanceled(true);
        e.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Opening e) {
        if (active && e.getNewScreen() instanceof PauseScreen) { e.setCanceled(true); exit(); }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent e) { if (active) e.setCanceled(true); }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre e) { if (active && e.getEntity() == mc.player) e.setCanceled(true); }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        if (!active) return;
        String id = e.getOverlay().id().getPath();
        if (id.equals("crosshair") || id.equals("hotbar") || id.equals("experience_bar") || id.equals("player_health")
                || id.equals("food_level") || id.equals("armor_level") || id.equals("air_level")) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post e) {
        if (active) NordenSightHud.draw(e.getGuiGraphics(), e.getPartialTick());
    }
}
