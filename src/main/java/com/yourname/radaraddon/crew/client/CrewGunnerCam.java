package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.crew.backend.TurretEye;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * User 11-19 ("至少你得给我整成主流的坦克游戏的第三人称"): the seated gunner's third person as a mainstream arcade tank camera
 * (War Thunder / World of Tanks). It orbits the whole vehicle: pivot = the ship's centre raised to the turret roof (the hull's
 * top without a turret) + {@link CrewSightRules#GUNNER_PIVOT_UP}; camera = pivot - look * D (raised by
 * {@link CrewSightRules#GUNNER_CAM_RISE} * D), looking along the mouse (world yaw /
 * pitch, held to {@link CrewSightRules#GUNNER_PITCH_UP}..{@link CrewSightRules#GUNNER_PITCH_DOWN}) - the tank in the lower middle
 * of the screen, the reticle above it on the horizon. D = {@link CrewSightRules#gunnerCamBase} of the hull's longest side times
 * the wheel's zoom (kept for the session; in the sight the wheel stays magnification). The pivot follows the ship's render
 * transform on a light spring, the distance eases after a wheel step; terrain / other ships between the pivot and the camera
 * pull it in ({@link CrewSightRules#gunnerPullIn}; own hull ignored). Other seats / views keep CAM-1 ({@code VehicleChaseCam}
 * yields only to this). While active, {@link CameraOwnership#detachedWorldCamera()} is true. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunnerCam {
    private CrewGunnerCam() {}

    private static volatile boolean active;
    private static boolean broken;
    private static long lastNanos, shipFor = Long.MIN_VALUE;
    private static double dt;
    private static boolean stepped;
    private static double px = Double.NaN, py = Double.NaN, pz = Double.NaN, dist = Double.NaN;
    /** The wheel's zoom factor, kept for the session (memory only). */
    private static double zoom = 1;
    /** Last pose (bench / debug). */
    @Nullable
    public static volatile Vec3 last, lastPivot;
    public static volatile double lastDist = Double.NaN;

    /** This frame the gunner's third-person camera owns the view. */
    public static boolean active() {
        return active && !broken;
    }

    /** The seated gunner lays the gun from third person ({@code THIRD_PERSON_BACK}, the player's own camera, no other view). */
    public static boolean wants(Minecraft mc) {
        return canOwn(mc);
    }

    /**
     * User 11-24 ("瞄准环只能趴在玩家头上"): this camera could own the view now - a detached third person (back or front: the
     * orbit looks along the mouse either way), the player's own camera, no observer / other view, the gun's ship known, the
     * sight closed. Third-person gun control requires it ({@link CrewGunView}): without it the vanilla camera's centre sits
     * over the player's head and is no aim.
     */
    public static boolean canOwn(Minecraft mc) {
        if (broken || mc.player == null || mc.level == null || CrewGunView.active()) return false;
        if (mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player) return false;
        if (ObserverController.active() || CameraOwnership.observerBlocked() || CameraOwnership.feedCapturing()) return false;
        return seatShip(mc) != null;
    }

    /**
     * User 11-24 (answer to card 8.1: "驾驶座第三人称也用和炮手一样的轨道镜头，鼠标只转镜头，按键开车"): the ship under the player's
     * crew seat - any seat (driver, gunner, commander); driving stays on the keys (CrewDrive reads only the rider input). Null off a
     * crew seat or off a ship.
     */
    @Nullable
    static Object seatShip(Minecraft mc) {
        if (mc.player == null || mc.level == null || !(mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity se)) return null;
        Object ship = VsPhysics.shipAt(mc.level, se.blockPosition());
        return ship != null ? ship : VsPhysics.entityShip(se);
    }

    /** The wheel moved {@code notches} (up = positive = closer). */
    public static void wheel(int notches) {
        zoom = CrewSightRules.gunnerZoom(zoom, notches);
    }

    public static double zoom() {
        return zoom;
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!active() || Minecraft.getInstance().screen != null) return;
        int n = e.getScrollDelta() > 0 ? 1 : e.getScrollDelta() < 0 ? -1 : 0;
        if (n != 0) wheel(n);
        e.setCanceled(true);                                     // not the hotbar
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        long now = System.nanoTime();
        dt = lastNanos == 0 ? 0 : Math.min(0.1, Math.max(0, (now - lastNanos) / 1e9));
        lastNanos = now;
        stepped = false;
        Minecraft mc = Minecraft.getInstance();
        boolean on = wants(mc);
        Object sh = on ? seatShip(mc) : null;
        long id = sh == null ? Long.MIN_VALUE : VsPhysics.shipId(sh);
        if (!on || id != shipFor) px = py = pz = dist = Double.NaN;
        shipFor = id;
        active = on;
        if (on) {                                                // the mouse pitch held to the camera's (no dead travel past it)
            float p = (float) CrewSightRules.gunnerPitch(mc.player.getXRot());
            if (p != mc.player.getXRot()) {
                mc.player.setXRot(p);
                mc.player.xRotO = (float) CrewSightRules.gunnerPitch(mc.player.xRotO);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        Object ship = seatShip(mc);
        AABB lb = ship == null ? null : VsPhysics.localBounds(ship);
        if (lb == null || mc.player == null) return;
        Vec3 target = VsPhysics.pointToWorld(ship, new Vec3(lb.getCenter().x, roof(mc, lb) + CrewSightRules.GUNNER_PIVOT_UP, lb.getCenter().z), true);
        if (target == null) return;
        double d = stepped ? 0 : dt;
        stepped = true;
        px = CrewSightRules.follow(px, target.x, d, CrewSightRules.GUNNER_PIVOT_TAU);
        py = CrewSightRules.follow(py, target.y, d, CrewSightRules.GUNNER_PIVOT_TAU_Y);
        pz = CrewSightRules.follow(pz, target.z, d, CrewSightRules.GUNNER_PIVOT_TAU);
        dist = CrewSightRules.follow(dist, CrewSightRules.gunnerCamBase(Math.max(lb.getXsize(), lb.getZsize())) * zoom, d, CrewSightRules.GUNNER_ZOOM_TAU);
        Vec3 pivot = new Vec3(px, py, pz);
        float pt = (float) e.getPartialTick();
        float yaw = mc.player.getViewYRot(pt);
        float pitch = (float) CrewSightRules.gunnerPitch(mc.player.getViewXRot(pt));
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        try {
            double[] c = CrewSightRules.gunnerCam(new double[]{pivot.x, pivot.y, pivot.z}, new double[]{look.x, look.y, look.z}, dist);
            Vec3 ray = new Vec3(c[0], c[1], c[2]).subtract(pivot);
            double len = ray.length();
            Vec3 at = len < 1e-6 ? pivot : pivot.add(ray.scale(CrewSightRules.gunnerPullIn(len, nearestHit(mc, pivot, pivot.add(ray))) / len));
            CameraPositions.set(e.getCamera(), at);
            last = at;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CREW] gunner third-person camera disabled", ex);
            return;
        }
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
        lastPivot = pivot;
        lastDist = dist;
    }

    /** The turret roof (top face of its highest live cell, ship frame); the hull's top without a turret. */
    static double roof(Minecraft mc, AABB lb) {
        PitchOrientedContraptionEntity poce = CrewGunView.gunEntity(mc);
        TurretRingBlockEntity ring = poce == null ? null : TurretEye.ringOf(poce);
        int top = Integer.MIN_VALUE;
        if (ring != null) for (BlockPos p : ring.liveCells()) top = Math.max(top, p.getY());
        return top == Integer.MIN_VALUE ? lb.maxY : top + 1;
    }

    /** Distance from the pivot to blocks / another ship on the line to the camera {@code to} (own hull ignored); NaN: clear. */
    static double nearestHit(Minecraft mc, Vec3 pivot, Vec3 to) {
        Object ship = seatShip(mc);
        if (ship == null || mc.level == null || pivot.distanceToSqr(to) < 1e-6) return Double.NaN;
        BlockHitResult hit = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                new ClipContext(pivot, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player), true, VsPhysics.shipId(ship));
        return hit == null || hit.getType() == HitResult.Type.MISS ? Double.NaN : pivot.distanceTo(hit.getLocation());
    }
}
