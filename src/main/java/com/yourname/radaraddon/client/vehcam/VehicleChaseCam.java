package com.yourname.radaraddon.client.vehcam;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.vs2.VsPhysics;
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
    private static long shipId;
    private static double pivotY = Double.NaN;
    private static long lastNanos;
    private static boolean broken;

    /** This frame the ground-vehicle chase camera owns the view. */
    public static boolean active() {
        return active && !broken;
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        Object s = eligibleShip(Minecraft.getInstance());
        boolean now = s != null;
        if (!now) pivotY = Double.NaN;
        ship = s;
        shipId = now ? VsPhysics.shipId(s) : 0;
        active = now;
    }

    static Object eligibleShip(Minecraft mc) {
        if (broken || mc.player == null || mc.level == null) return null;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) return null;
        if (mc.getCameraEntity() != mc.player) return null;
        if (ObserverController.active() || CameraOwnership.observerBlocked() || CameraOwnership.feedCapturing()) return null;
        if (com.yourname.radaraddon.crew.client.CrewGunView.active()) return null;          // CREW-P3: the gun sight has the view
        Entity v = mc.player.getVehicle();
        if (v == null) return null;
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
        Vec3 c = VsPhysics.pointToWorld(s, lb.getCenter(), true);
        if (c == null) return;
        long t = System.nanoTime();
        double dt = lastNanos == 0 ? 0 : Math.min(0.1, Math.max(0, (t - lastNanos) / 1e9));
        lastNanos = t;
        pivotY = VehicleCamRules.follow(pivotY, c.y + VehicleCamRules.pivotLift(lb.getYsize()), dt, VehicleCamRules.TAU_VERTICAL);
        Vec3 pivot = new Vec3(c.x, pivotY, c.z);
        float pt = (float) e.getPartialTick();
        float yaw = mc.player.getViewYRot(pt);
        float pitch = (float) VehicleCamRules.pitch(mc.player.getViewXRot(pt));
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        double dist = VehicleCamRules.distance(lb.getXsize(), lb.getYsize(), lb.getZsize());
        Vec3 want = pivot.subtract(look.scale(dist));
        try {
            BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(mc.level,
                    new ClipContext(pivot, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player), true, shipId);
            if (hit != null && hit.getType() != HitResult.Type.MISS) {
                double d = Math.max(0.5, pivot.distanceTo(hit.getLocation()) - VehicleCamRules.CLIP_MARGIN);
                want = pivot.subtract(look.scale(d));
            }
            CameraPositions.set(e.getCamera(), want);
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
        last = want;
        lastPivot = pivot;
    }

    /** Last pose (tests / debug overlay). */
    public static volatile Vec3 last, lastPivot;

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        active = false;
        ship = null;
        pivotY = Double.NaN;
        GroundVehicles.clear();
    }
}
