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

    /** This frame's camera kind ({@link CrewSightRules#CAM_ORBIT} etc.) for the player's seat. */
    private static volatile int mode = CrewSightRules.CAM_ORBIT;
    /** Hull camera: the mouse's last angles and how long they have rested (s). */
    private static float lastYaw = Float.NaN, lastPitch = Float.NaN;
    private static double idle;
    /** The commander's line of view (world, unit) as of the last frame on the orbit camera; null otherwise. */
    @Nullable
    private static volatile Vec3 commanderLook;

    /** This frame's camera kind (CrewSightRules CAM_*); meaningful while {@link #active()}. */
    public static int mode() {
        return mode;
    }

    /**
     * User 11-24 (GHPC-style commander override / designation, a later card): where the seated commander looks in third person -
     * the orbit camera's line (world, unit); null when the player is not the commander on it.
     */
    @Nullable
    public static Vec3 commanderLook() {
        return active() && mode == CrewSightRules.CAM_ORBIT ? commanderLook : null;
    }

    /** The player's crew seat role, or ROLE_OTHER. */
    static int role(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity se ? se.seatRole()
                : com.yourname.radaraddon.crew.CrewSeatAssign.ROLE_OTHER;
    }

    /** Hull camera: the camera is at the rider's own head - the local player is not drawn (container bench 11-24: skin filled the view). */
    @SubscribeEvent
    public static void hidePlayer(net.minecraftforge.client.event.RenderPlayerEvent.Pre e) {
        if (active() && mode == CrewSightRules.CAM_HULL && e.getEntity() == Minecraft.getInstance().player) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!active() || mode != CrewSightRules.CAM_ORBIT || Minecraft.getInstance().screen != null) return;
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
        int m = on ? CrewSightRules.seatCam(role(mc)) : CrewSightRules.CAM_ORBIT;
        var limbs = on ? com.yourname.radaraddon.client.LimbStationClient.state() : null;
        if (limbs!=null && (limbs.legs>0 || limbs.tasks.length>0)
                && com.yourname.radaraddon.limb.LimbSeat.cell(mc.player)!=null) m=CrewSightRules.CAM_ORBIT;
        long id = sh == null ? Long.MIN_VALUE : VsPhysics.shipId(sh);
        if (!on || id != shipFor || m != mode) {
            px = py = pz = dist = Double.NaN;
            lastYaw = lastPitch = Float.NaN;
            idle = 0;
        }
        shipFor = id;
        mode = m;
        active = on;
        if (!on) {
            commanderLook = null;
            return;
        }
        if (m == CrewSightRules.CAM_HULL) {
            hullHead(mc, sh);
            return;
        }
        float p = (float) CrewSightRules.gunnerPitch(mc.player.getXRot());   // the mouse pitch held to the camera's (no dead travel)
        if (p != mc.player.getXRot()) {
            mc.player.setXRot(p);
            mc.player.xRotO = (float) CrewSightRules.gunnerPitch(mc.player.xRotO);
        }
    }

    /**
     * Hull camera: the mouse turns the head within +-{@link CrewSightRules#HEAD_YAW} of the seat's forward and
     * +-{@link CrewSightRules#HEAD_PITCH} of level (written back: no dead travel); resting {@link CrewSightRules#HEAD_IDLE} s it
     * comes back to the front.
     */
    static void hullHead(Minecraft mc, Object ship) {
        double fwd = forwardYaw(mc, ship);
        if (Double.isNaN(fwd)) return;
        float y = mc.player.getYRot(), x = mc.player.getXRot();
        boolean moved = Float.isNaN(lastYaw) || Math.abs(y - lastYaw) > 1e-3 || Math.abs(x - lastPitch) > 1e-3;
        idle = moved ? 0 : idle + dt;
        double off = CrewSightRules.headClamp(y - fwd, CrewSightRules.HEAD_YAW);
        double pit = Math.max(-CrewSightRules.HEAD_PITCH, Math.min(CrewSightRules.HEAD_PITCH, x));
        off = CrewSightRules.headReturn(off, idle, dt);
        pit = CrewSightRules.headReturn(pit, idle, dt);
        float ny = (float) (fwd + off), nx = (float) pit;
        if (Math.abs(CrewSightRules.wrap180(ny - y)) > 1e-4 || nx != x) {
            mc.player.setYRot(ny);
            mc.player.yRotO = ny;
            mc.player.setXRot(nx);
            mc.player.xRotO = nx;
        }
        lastYaw = mc.player.getYRot();
        lastPitch = mc.player.getXRot();
    }

    /** The seat's forward as a world yaw (MC degrees) through the ship's render transform; NaN without the seat. */
    static double forwardYaw(Minecraft mc, Object ship) {
        if (!(mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity se) || ship == null) return Double.NaN;
        net.minecraft.core.Direction f = se.seatFacing();
        Vec3 d = VsPhysics.directionToWorld(ship, new Vec3(f.getStepX(), 0, f.getStepZ()), true);
        if (d == null || d.x * d.x + d.z * d.z < 1e-8) return Double.NaN;
        return Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        Object ship = seatShip(mc);
        AABB lb = ship == null ? null : VsPhysics.localBounds(ship);
        if (lb == null || mc.player == null) return;
        float pt = (float) e.getPartialTick();
        int m = mode;
        double d = stepped ? 0 : dt;
        stepped = true;
        float yaw, pitch;
        Vec3 at;
        try {
            if (m == CrewSightRules.CAM_HULL) {                  // at the seat's hatch, looking where the head turns
                BlockPos cell = mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity se ? se.seatCell() : null;
                Vec3 local = cell == null ? null : new Vec3(cell.getX() + 0.5, hatchY(mc, cell) + CrewSightRules.HATCH_UP, cell.getZ() + 0.5);
                at = local == null ? null : VsPhysics.pointToWorld(ship, local, true);
                if (at == null) return;
                yaw = mc.player.getViewYRot(pt);
                pitch = mc.player.getViewXRot(pt);
                CameraPositions.set(e.getCamera(), at);
            } else {
                boolean turret = m == CrewSightRules.CAM_TURRET;
                Vec3 look = turret ? CrewGunView.barrelWorld(mc, pt) : null;     // the gunner looks along the real turret
                if (look == null) {
                    look = Vec3.directionFromRotation((float) CrewSightRules.gunnerPitch(mc.player.getViewXRot(pt)), mc.player.getViewYRot(pt));
                    yaw = mc.player.getViewYRot(pt);
                    pitch = (float) CrewSightRules.gunnerPitch(mc.player.getViewXRot(pt));
                } else {
                    double[] a = com.yourname.radaraddon.crew.CrewGunRules.worldAngles(new double[]{look.x, look.y, look.z});
                    if (a == null) return;
                    yaw = (float) a[0];
                    pitch = (float) a[1];
                }
                double up = turret ? CrewSightRules.TURRET_PIVOT_UP : CrewSightRules.GUNNER_PIVOT_UP;
                Vec3 target = VsPhysics.pointToWorld(ship, new Vec3(lb.getCenter().x, roof(mc, lb) + up, lb.getCenter().z), true);
                if (target == null) return;
                px = CrewSightRules.follow(px, target.x, d, CrewSightRules.GUNNER_PIVOT_TAU);
                py = CrewSightRules.follow(py, target.y, d, CrewSightRules.GUNNER_PIVOT_TAU_Y);
                pz = CrewSightRules.follow(pz, target.z, d, CrewSightRules.GUNNER_PIVOT_TAU);
                double base = CrewSightRules.gunnerCamBase(Math.max(lb.getXsize(), lb.getZsize()));
                var walker = com.yourname.radaraddon.client.LimbStationClient.state();
                if (!turret && walker != null && (walker.legs>0 || walker.tasks.length>0) && mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity seat
                        && seat.seatCell()!=null && seat.seatCell().asLong()==walker.station) {
                    base += Math.min(18.0, Math.max(walker.span*1.2,walker.tasks.length>0?6.0:0.0));
                }
                dist = CrewSightRules.follow(dist, turret ? base * CrewSightRules.TURRET_CAM_SHARE : base * zoom, d, CrewSightRules.GUNNER_ZOOM_TAU);
                Vec3 pivot = new Vec3(px, py, pz);
                double[] c = CrewSightRules.orbitCam(new double[]{pivot.x, pivot.y, pivot.z}, new double[]{look.x, look.y, look.z}, dist,
                        turret ? CrewSightRules.TURRET_CAM_RISE : CrewSightRules.GUNNER_CAM_RISE);
                Vec3 ray = new Vec3(c[0], c[1], c[2]).subtract(pivot);
                double len = ray.length();
                at = len < 1e-6 ? pivot : pivot.add(ray.scale(CrewSightRules.gunnerPullIn(len, nearestHit(mc, pivot, pivot.add(ray))) / len));
                CameraPositions.set(e.getCamera(), at);
                lastPivot = pivot;
                lastDist = dist;
                commanderLook = turret ? null : look.normalize();
            }
            last = at;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CREW] crew third-person camera disabled", ex);
            return;
        }
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
    }

    /**
     * The hatch over a seat (ship frame, the camera's floor): above the hull's roof over the seat - the first solid cell from the
     * rider's head space up 5, then the first open cell over it - not the ship's top (a turret); the head space itself when
     * the seat is open above. Loaded cells only (the client's own ship chunks).
     */
    static double hatchY(Minecraft mc, BlockPos cell) {
        int head = cell.getY() + 1, y = head;                     // the head's own cell may be the roof (a low hull)
        boolean roof = false;
        for (; y <= head + 5; y++) {
            boolean solid = solid(mc, new BlockPos(cell.getX(), y, cell.getZ()));
            if (solid) roof = true;
            else if (roof) return y;
        }
        return head;
    }

    static boolean solid(Minecraft mc, BlockPos p) {
        return mc.level.isLoaded(p) && !mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty();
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
