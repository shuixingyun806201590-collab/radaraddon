package com.yourname.radaraddon.client.vehcam;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.tank.client.TankSeatClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * CAM-1 (card 3): War Thunder style third person for ground vehicles (user 11-17). Riding any seat on a VS ship with our
 * tracks or wheels ({@link GroundVehicles}) in {@code THIRD_PERSON_BACK}: the camera orbits the hull's centre at a distance
 * set by the hull's size ({@link VehicleCamRules#distance}), aimed by the mouse in world space, horizon level (no hull roll /
 * pitch), the pivot's vertical bounce smoothed, pulled in in front of blocks and other ships (own hull ignored).
 * <p>
 * CAM-1b (user 11-18 "third person still shakes a little"; card {@code 2026-11-18-cam1b-chase-steady}, measured first): the
 * pivot's horizontal position runs through a Holt tracker ({@link VehicleCamRules#holt}) instead of following VS's uneven
 * drawing of the moving hull; occlusion uses five rays, pulls in at once and lets out after a hold ({@link VehicleCamRules#clip});
 * the hull box's centre (ship-local) and the rule distance are eased; every filter steps once a rendered frame.
 * <p>
 * While active, {@link CameraOwnership#detachedWorldCamera()} is true, so VS stops pinning the camera to the seat (the shared
 * {@code MixinVSGameUtilsKtLaserPodCamera} path every detached camera uses); the pose is set in {@code ComputeCameraAngles}
 * (position via {@link CameraPositions}). State is refreshed once per frame (render tick start), cheap to ask from the mixin.
 * Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class VehicleChaseCam {
    private VehicleChaseCam() {}

    private static volatile boolean active;
    private static Object ship;
    private static long shipId, stateShip;
    private static boolean broken;
    // filters (render thread): reset whenever the camera stops or the ship changes
    private static double pivotY = Double.NaN, px = Double.NaN, pvx, pz = Double.NaN, pvz;
    private static double cx = Double.NaN, cy = Double.NaN, cz = Double.NaN, ruleDist = Double.NaN, camDist = Double.NaN, hold;
    private static long lastFrameNanos;
    private static double frameDt, realDt;
    private static boolean stepped;

    /** This frame the ground-vehicle chase camera owns the view. */
    public static boolean active() {
        return active && !broken && !TankSeatClient.fullyScoped();
    }

    public static Vec3 lastPos() {
        return last;
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        long now = System.nanoTime();
        double[] fd = VehicleCamRules.frameDt(lastFrameNanos, now);       // review 8.4: real time for the tracker, capped for the rest
        realDt = fd[0];
        frameDt = fd[1];
        lastFrameNanos = now;
        stepped = false;
        Object s = eligibleShip(Minecraft.getInstance());
        boolean on = s != null;
        long id = on ? VsPhysics.shipId(s) : 0;
        if (!on || id != stateShip) reset();
        stateShip = id;
        ship = s;
        shipId = id;
        active = on;
    }

    private static float orbitYaw=Float.NaN,orbitPitch;

    static void reset() {
        orbitYaw=Float.NaN;
        pivotY = px = pz = cx = cy = cz = ruleDist = camDist = Double.NaN;
        pvx = pvz = hold = 0;
    }

    static Object eligibleShip(Minecraft mc) {
        if (broken || mc.player == null || mc.level == null) return null;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK && !TankSeatClient.transitioning()) return null;
        if (mc.getCameraEntity() != mc.player) return null;
        if (ObserverController.active() || CameraOwnership.observerBlocked() || CameraOwnership.feedCapturing()) return null;
        if (com.yourname.radaraddon.crew.client.CrewGunView.active()) return null;          // CREW-P3: the gun sight has the view
        if (com.yourname.radaraddon.crew.client.CrewGunnerCam.wants(mc)) return null;       // CREW 11-19: the gunner's own third person
        Entity v = mc.player.getVehicle();
        if (v == null) return null;
        // The command seat has already identified its hull, including turret-mounted seats.
        if (TankSeatClient.active()) return VsPhysics.clientShip(mc.level, TankSeatClient.shipId());
        Object s = VsPhysics.shipAt(mc.level, v.blockPosition());
        if (s == null) s = VsPhysics.entityShip(v);
        if (s == null || !GroundVehicles.isGround(mc.level, s)) return null;
        return s;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        Object s = ship;
        if (mc.player == null || mc.level == null || s == null || CameraOwnership.feedCapturing()) return;
        AABB lb = VsPhysics.localBounds(s);
        if (lb == null) return;
        // filters advance once a rendered frame (a second ComputeCameraAngles in the same frame reuses them)
        double dt = stepped ? 0 : frameDt, rdt = stepped ? 0 : realDt;
        stepped = true;
        Vec3 lc = lb.getCenter();
        cx = VehicleCamRules.follow(cx, lc.x, dt, VehicleCamRules.TAU_BOUNDS);
        cy = VehicleCamRules.follow(cy, lc.y, dt, VehicleCamRules.TAU_BOUNDS);
        cz = VehicleCamRules.follow(cz, lc.z, dt, VehicleCamRules.TAU_BOUNDS);
        boolean tank = TankSeatClient.active();
        double baseDist = VehicleCamRules.distance(lb.getXsize(), lb.getYsize(), lb.getZsize());
        double targetDist = tank && TankSeatClient.state()!=null
                ? Math.max(TankSeatClient.state().chaseRadius()+4.5,baseDist*.82) : baseDist;
        ruleDist = VehicleCamRules.follow(ruleDist, targetDist, dt, VehicleCamRules.TAU_BOUNDS);
        Vec3 c = VsPhysics.pointToWorld(s, new Vec3(cx, cy, cz), true);
        if (c == null) return;
        // review 8.4: the tracker steps over the real frame time (a stall is no lunge) and stays within MAX_LEAD (no overshoot)
        double[] tk = VehicleCamRules.track(px, pvx, pz, pvz, c.x, c.z, rdt);
        px = tk[0];
        pvx = tk[1];
        pz = tk[2];
        pvz = tk[3];
        double targetLift = tank ? (lb.getYsize() * 0.42 + 0.95) : VehicleCamRules.pivotLift(lb.getYsize());
        pivotY = VehicleCamRules.follow(pivotY, c.y + targetLift, dt, VehicleCamRules.TAU_VERTICAL);
        Vec3 pivot = new Vec3(px, pivotY, pz);
        if(tank && TankSeatClient.state()!=null)pivot=TankSeatClient.chasePivot().add(TankSeatClient.renderOffset((float)e.getPartialTick()));
        float pt = (float) e.getPartialTick();
        float yaw = tank ? TankSeatClient.viewYaw() : mc.player.getViewYRot(pt);
        float pitch = (float) VehicleCamRules.pitch(tank ? TankSeatClient.viewPitch() : mc.player.getViewXRot(pt));
        if(tank && !TankSeatClient.commanderRoof()){
            if(!Float.isFinite(orbitYaw)){orbitYaw=yaw;orbitPitch=pitch;}
            float alpha=(float)-Math.expm1(-rdt/.067);
            orbitYaw+=net.minecraft.util.Mth.wrapDegrees(yaw-orbitYaw)*alpha;
            orbitPitch+=(pitch-orbitPitch)*alpha;
            yaw=orbitYaw;
            pitch=orbitPitch;
        }else orbitYaw=Float.NaN;
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        try {
            Vec3 want;
            if (tank && TankSeatClient.commanderRoof() && TankSeatClient.state() != null) {
                // Commander roof view (short-press RMB, H cycles Center/Left/Right)
                Vec3 roofAnchor = TankSeatClient.chasePivot().add(TankSeatClient.renderOffset(pt)).add(0.0, 0.95, 0.0);
                Vec3 rightVec = look.cross(new Vec3(0, 1, 0));
                rightVec = rightVec.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : rightVec.normalize();
                double lateral = TankSeatClient.roofOffset() * 1.45;
                Vec3 roofPivot = roofAnchor.add(rightVec.scale(lateral));
                double roofBack = Math.min(2.35, Math.max(0.6, nearestHit(mc, roofPivot, look, 2.35)));
                want = roofPivot.subtract(look.scale(roofBack));
            } else {
                double allowed = Math.max(VehicleCamRules.CLIP_MIN, Math.min(ruleDist, nearestHit(mc, pivot, look, ruleDist)));
                double[] cd = VehicleCamRules.clip(camDist, hold, allowed, dt);
                camDist = cd[0];
                hold = cd[1];
                want = pivot.subtract(look.scale(camDist));
            }
            CameraPositions.set(e.getCamera(), want);
            last = want;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // no camera position method / VS API changed: give the view back to VS for the rest of the session, say why once
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CAM-1] vehicle chase camera disabled", ex);
            return;
        }
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
        lastPivot = pivot;
    }

    /**
     * Distance from the pivot to the nearest block / other ship along the camera line, less the margin (own hull ignored): five
     * rays - the centre one and RAY_SPREAD up / down / left / right of it - so a ray grazing an edge does not flicker. +inf: clear.
     */
    static double nearestHit(Minecraft mc, Vec3 pivot, Vec3 look, double dist) {
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize();
        double sp = VehicleCamRules.RAY_SPREAD, best = Double.POSITIVE_INFINITY;
        Vec3[] offs = {Vec3.ZERO, up.scale(sp), up.scale(-sp), right.scale(sp), right.scale(-sp)};
        for (Vec3 o : offs) {
            Vec3 from = pivot.add(o), to = pivot.subtract(look.scale(dist)).add(o);
            BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(mc.level, new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player),
                    true, TankSeatClient.active() ? -1L : shipId);
            if (hit != null && hit.getType() != HitResult.Type.MISS) best = Math.min(best, from.distanceTo(hit.getLocation()) - VehicleCamRules.CLIP_MARGIN);
        }
        return best;
    }

    /** Last pose (tests / debug overlay). */
    public static volatile Vec3 last, lastPivot;

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        active = false;
        ship = null;
        reset();
        GroundVehicles.clear();
    }
}
