package com.yourname.radaraddon.client.bombsight;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.bombsight.net.NordenCommandPacket;
import com.yourname.radaraddon.bombsight.net.NordenNetwork;
import com.yourname.radaraddon.bombsight.net.NordenOpenPacket;
import com.yourname.radaraddon.bombsight.net.NordenSolutionPacket;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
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
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * NB-1 bombsight, client (R11, user 11-02: "投弹镜不是控制不了镜头上下左右移动吗 顶多控制缩放…我怎么知道飞机当前的惯性投弹落点在哪？").
 * The sight looks at the impact point of a bomb released now (the server's NordenBallistics solution on the real ground):
 * the cross wires ARE the inertial impact point. The line of sight is held on that world point, so the aircraft's pitch,
 * roll and shake never move the picture; between solution packets the point is carried at its measured rate. The player
 * only zooms (wheel) and releases (left button); mouse and movement keys stay with the player, so a pilot can fly while
 * looking through the sight. The camera sits where the line of sight leaves the aircraft's bounds, outside the hull
 * (it was inside the block: the user saw the model's insides).
 * Keys: left button release (stick per [ ] / ; '), wheel zoom, Esc leave. The right button does nothing in the sight: as the
 * exit key it re-entered through vanilla's repeated use (user: "按两三下才能退出 一直在给我拉回拉出"); after leaving, use is
 * swallowed for EXIT_GUARD ticks and the server refuses re-entry as long. Top-level class (EventBus subscriber).
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenSightClient {
    private static final int LOCAL_ENTITY_ID = -880077;
    static final float[] ZOOM = {1f, 0.5f, 0.25f, 0.125f};
    static final float BASE_FOV_MUL = 0.6f;
    /** Ticks after leaving during which use is swallowed (the server refuses re-entry as long). */
    static final int EXIT_GUARD = 15;
    /** Furthest the camera is walked past world blocks along the line of sight (blocks). */
    static final double CLEAR_MAX = 16;
    private static final Minecraft mc = Minecraft.getInstance();

    static boolean active;
    @Nullable static BlockPos sight;
    @Nullable private static PeriscopeCameraEntity cam;
    @Nullable private static CameraType savedCamera;
    static int zoom;
    private static long tick;
    @Nullable static NordenSolutionPacket solution;
    /** Impact point of the last solution, its rate (blocks/tick) and the client tick it arrived. */
    @Nullable static Vec3 impact;
    static Vec3 impactRate = Vec3.ZERO;
    private static long impactTick;
    static float headingYaw;
    /** This frame's camera pose (HUD). */
    static Vec3 frameLens = Vec3.ZERO;
    static float frameYaw, framePitch = 90f;
    @Nullable static String flash;
    static int flashTicks;
    private static int exitGuard, pauseGuard;
    private static final boolean[] keyWas = new boolean[6];

    private NordenSightClient() {}

    public static boolean isActive() { return active; }

    // ------------------------------------------------------------------------------------------------------------- network
    public static void onOpen(NordenOpenPacket p) {
        if (!p.open) { cleanup(); return; }
        if (mc.player == null || mc.level == null) return;
        if (exitGuard > 0) { // just left: do not go back in, and free the sight on the server
            if (mc.getConnection() != null) NordenNetwork.sendToServer(new NordenCommandPacket(p.sight, NordenCommandPacket.EXIT, 0));
            return;
        }
        if (active) cleanup();
        active = true;
        sight = p.sight.immutable();
        headingYaw = p.headingYaw;
        zoom = 0;
        solution = null;
        impact = null;
        impactRate = Vec3.ZERO;
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        Vec3 lens = lensWorld();
        cam = new PeriscopeCameraEntity(mc.level);
        cam.setId(LOCAL_ENTITY_ID);
        cam.snapTo(lens, headingYaw, 90f);
        mc.setCameraEntity(cam);
        note("十字线 = 现在投弹的落点   左键投弹   滚轮变倍   [ ] 枚数   ; ' 间隔   H 集束开舱高度   Esc 退出");
    }

    public static void onSolution(NordenSolutionPacket p) {
        if (!active || sight == null || !sight.equals(p.sight)) return;
        solution = p;
        headingYaw = p.headingYaw;
        if ((p.flags & NordenSolutionPacket.HAS_SOLUTION) != 0) {
            Vec3 now = new Vec3(p.ix, p.iy, p.iz);
            if (impact != null && tick > impactTick && now.distanceTo(impact) < 200) {
                impactRate = now.subtract(impact).scale(1.0 / (tick - impactTick));
            } else {
                impactRate = new Vec3(p.vx, 0, p.vz); // first fix: the impact point moves about as the aircraft does
            }
            impact = now;
            impactTick = tick;
        } else {
            impact = null;
            impactRate = Vec3.ZERO;
        }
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
        solution = null;
        impact = null;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (cam != null) { cam.discard(); cam = null; }
        if (was && savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
        sight = null;
        if (was) {
            exitGuard = EXIT_GUARD;
            mc.options.keyUse.setDown(false); // a held right button must not use the block again
        }
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) { cleanup(); exitGuard = 0; }

    // ------------------------------------------------------------------------------------------------------------- geometry
    /** Sight point: block centre, through the ship's render transform. */
    static Vec3 lensWorld() {
        if (sight == null || mc.level == null) return Vec3.ZERO;
        Vec3 local = Vec3.atCenterOf(sight);
        Object ship = VsPhysics.shipAt(mc.level, sight);
        Vec3 w = ship != null ? VsPhysics.pointToWorld(ship, local, true) : null;
        return w != null ? w : local;
    }

    /** Where the line of sight from the sight leaves the aircraft's world bounds (plus a little), so the hull is not in view. */
    static Vec3 cameraPoint(Vec3 lens, Vec3 dir) {
        Object ship = sight != null && mc.level != null ? VsPhysics.shipAt(mc.level, sight) : null;
        AABB box = ship != null ? VsPhysics.worldBounds(ship) : null;
        if (box == null) box = new AABB(sight != null ? sight : BlockPos.containing(lens));
        double t = exitDistance(box, lens, dir);
        return clearOfBlocks(lens.add(dir.scale(Math.min(64, t) + 0.6)), dir);
    }

    /** Ship blocks live in the shipyard, so the bounds above do not see world blocks: an aircraft parked on the ground or a
     *  sight on a roof would put the camera inside them. Walk on along the line of sight to the first cell without a
     *  collision shape (client level, loaded chunks; up to CLEAR_MAX blocks), else keep the point. */
    static Vec3 clearOfBlocks(Vec3 p, Vec3 dir) {
        if (mc.level == null) return p;
        for (double s = 0; s <= CLEAR_MAX; s += 0.25) {
            Vec3 q = p.add(dir.scale(s));
            BlockPos bp = BlockPos.containing(q);
            if (mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) return q;
        }
        return p;
    }

    /** Ray parameter at which a ray starting inside (or at) the box leaves it; 0 when it starts outside. */
    static double exitDistance(AABB b, Vec3 o, Vec3 d) {
        if (!b.contains(o)) return 0;
        double t = Double.POSITIVE_INFINITY;
        t = Math.min(t, slab(o.x, d.x, b.minX, b.maxX));
        t = Math.min(t, slab(o.y, d.y, b.minY, b.maxY));
        t = Math.min(t, slab(o.z, d.z, b.minZ, b.maxZ));
        return Double.isFinite(t) ? t : 0;
    }

    private static double slab(double o, double d, double lo, double hi) {
        if (Math.abs(d) < 1e-9) return Double.POSITIVE_INFINITY;
        return d > 0 ? (hi - o) / d : (lo - o) / d;
    }

    static float yawOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }

    static float pitchOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.y, Math.hypot(d.x, d.z))); }

    static float fovMul() { return BASE_FOV_MUL * ZOOM[zoom]; }

    /** The impact point carried to this frame. */
    @Nullable
    static Vec3 impactNow(float partial) {
        Vec3 i = impact;
        if (i == null) return null;
        double dt = Math.min(10, tick - impactTick + partial);
        return i.add(impactRate.scale(dt));
    }

    /** Kept for EoMouseInput: the sight no longer takes the mouse (the player keeps it, e.g. to fly). */
    public static boolean captureMouse(double yawDeg, double pitchDeg) { return false; }

    // ------------------------------------------------------------------------------------------------------------- tick
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (exitGuard > 0) {
            exitGuard--;
            if (mc.options.keyUse.isDown()) mc.options.keyUse.setDown(false);
        }
        if (pauseGuard > 0) pauseGuard--;
        if (!active) return;
        if (mc.player == null || mc.level == null || sight == null) { cleanup(); return; }
        if (flashTicks > 0) flashTicks--;
        tick++;
        if (mc.player.position().distanceTo(lensWorld()) > 12) { exit(); return; }
        keys();
        if (cam != null && mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
    }

    private static boolean edge(int idx, int key) {
        boolean down = InputConstants.isKeyDown(mc.getWindow().getWindow(), key);
        boolean e = down && !keyWas[idx];
        keyWas[idx] = down;
        return e;
    }

    private static void keys() {
        if (mc.screen != null) return;
        if (edge(0, GLFW.GLFW_KEY_ESCAPE)) { pauseGuard = 3; exit(); return; }
        NordenSolutionPacket s = solution;
        int count = s != null ? s.stickCount : 1, interval = s != null ? s.stickInterval : 4;
        if (edge(1, GLFW.GLFW_KEY_LEFT_BRACKET)) send(NordenCommandPacket.STICK_COUNT, count - 1);
        if (edge(2, GLFW.GLFW_KEY_RIGHT_BRACKET)) send(NordenCommandPacket.STICK_COUNT, count + 1);
        if (edge(3, GLFW.GLFW_KEY_SEMICOLON)) send(NordenCommandPacket.STICK_INTERVAL, interval - 1);
        if (edge(4, GLFW.GLFW_KEY_APOSTROPHE)) send(NordenCommandPacket.STICK_INTERVAL, interval + 1);
        if (edge(5, GLFW.GLFW_KEY_H)) send(NordenCommandPacket.HOB_NEXT, 0); // CLU-1: cluster height of burst
    }

    static void note(String s) {
        flash = s;
        flashTicks = 80;
        if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), true);
    }

    // ------------------------------------------------------------------------------------------------------------- frame
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !active || cam == null) return;
        Vec3 lens = lensWorld();
        Vec3 aim = impactNow(e.renderTickTime);
        Vec3 dir = aim != null && aim.distanceToSqr(lens) > 1 ? aim.subtract(lens).normalize() : new Vec3(0, -1, 0);
        Vec3 at = cameraPoint(lens, dir);
        Vec3 look = aim != null && aim.distanceToSqr(at) > 1 ? aim.subtract(at).normalize() : dir;
        float yaw = aim != null ? yawOf(look) : headingYaw, pitch = aim != null ? pitchOf(look) : 90f;
        cam.snapTo(at, yaw, Mth.clamp(pitch, -89.9f, 89.9f));
        frameLens = at;
        frameYaw = yaw;
        framePitch = pitch;
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (active) e.setFOV(e.getFOV() * fovMul());
    }

    /** Standing at the sight the player does not walk off; seated (a pilot) the inputs stay theirs, so the aircraft can be flown. */
    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent e) {
        if (!active || e.getEntity() != mc.player || mc.player.isPassenger()) return;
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
        if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && e.getAction() == GLFW.GLFW_PRESS) send(NordenCommandPacket.MANUAL_RELEASE, 0);
        // left: release; right: nothing (it used to leave, and the held button re-entered through repeated use)
        if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT || e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered e) {
        if (!active && exitGuard <= 0) return;
        e.setCanceled(true);
        e.setSwingHand(false);
    }

    /** Esc: vanilla opens the pause screen first; that is where the sight closes (the key poll is the fallback). */
    @SubscribeEvent
    public static void onScreen(ScreenEvent.Opening e) {
        if (!(e.getNewScreen() instanceof PauseScreen)) return;
        if (active) { e.setCanceled(true); exit(); pauseGuard = 3; }
        else if (pauseGuard > 0) e.setCanceled(true);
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
