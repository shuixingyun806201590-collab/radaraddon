package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.crew.backend.TurretEye;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * User 11-19 ("这个视角怎么那么远" / "不像是战雷那种"): the seated gunner's third person, War Thunder style. The camera looks along
 * the mouse (world yaw / pitch, pitch held to {@link CrewSightRules#GUNNER_PITCH_UP}..{@link CrewSightRules#GUNNER_PITCH_DOWN},
 * no bird's-eye) from {@code pivot - look * D + up * H} ({@link CrewSightRules#gunnerCam}): pivot = the turret's centre at the gun's
 * axis + {@link CrewSightRules#GUNNER_PIVOT_UP} (a gun on a plain mount: its anchor), D from the turret's size
 * ({@link CrewSightRules#gunnerCamDistance}). The hull sits in the lower part of the screen, the screen centre - the aim circle -
 * on what the gun lays on. The pivot follows on a short spring (the direction never lags); blocks and other ships between the
 * pivot and the camera pull it in (own hull ignored). Other seats / views keep CAM-1 ({@code VehicleChaseCam} yields only to
 * this). While active, {@link CameraOwnership#detachedWorldCamera()} is true. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunnerCam {
    private CrewGunnerCam() {}

    private static volatile boolean active;
    private static boolean broken;
    private static long lastNanos, shipFor = Long.MIN_VALUE;
    private static double dt;
    private static boolean stepped;
    private static double px = Double.NaN, py = Double.NaN, pz = Double.NaN;
    /** Turret size (blocks across its live cells) by gun entity id, read once. */
    private static int sizeFor = Integer.MIN_VALUE;
    private static double size = 3;
    /** Last pose (bench / debug). */
    @Nullable
    public static volatile Vec3 last, lastPivot;

    /** This frame the gunner's third-person camera owns the view. */
    public static boolean active() {
        return active && !broken;
    }

    /** The seated gunner lays the gun from third person ({@code THIRD_PERSON_BACK}, the player's own camera, no other view). */
    public static boolean wants(Minecraft mc) {
        if (broken || mc.player == null || mc.level == null || !CrewGunView.thirdPerson() || CrewGunView.active()) return false;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK || mc.getCameraEntity() != mc.player) return false;
        if (ObserverController.active() || CameraOwnership.observerBlocked() || CameraOwnership.feedCapturing()) return false;
        return CrewGunView.gunEntity(mc) != null && CrewGunView.ship(mc) != null;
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
        CrewGunStatusPacket s = CrewGunView.status();
        long id = s == null ? Long.MIN_VALUE : s.shipId;
        if (!on || id != shipFor) px = py = pz = Double.NaN;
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
        float pt = (float) e.getPartialTick();
        Vec3 target = pivot(mc, pt);
        if (target == null || mc.player == null) return;
        double d = stepped ? 0 : dt;
        stepped = true;
        px = CrewSightRules.follow(px, target.x, d, CrewSightRules.GUNNER_PIVOT_TAU);
        py = CrewSightRules.follow(py, target.y, d, CrewSightRules.GUNNER_PIVOT_TAU);
        pz = CrewSightRules.follow(pz, target.z, d, CrewSightRules.GUNNER_PIVOT_TAU);
        Vec3 pivot = new Vec3(px, py, pz);
        float yaw = mc.player.getViewYRot(pt);
        float pitch = (float) CrewSightRules.gunnerPitch(mc.player.getViewXRot(pt));
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        double[] c = CrewSightRules.gunnerCam(new double[]{pivot.x, pivot.y, pivot.z}, new double[]{look.x, look.y, look.z},
                CrewSightRules.gunnerCamDistance(size));
        Vec3 want = new Vec3(c[0], c[1], c[2]);
        try {
            want = pullIn(mc, pivot, want);
            CameraPositions.set(e.getCamera(), want);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CREW] gunner third-person camera disabled", ex);
            return;
        }
        e.setYaw(yaw);
        e.setPitch(pitch);
        e.setRoll(0);
        last = want;
        lastPivot = pivot;
    }

    /**
     * The pivot this frame (world, the ship's render transform): a turret's pivot cell centre (x, z) at the gun's axis + up; a
     * plain mount's anchor + up. Also refreshes the turret's size once per gun entity.
     */
    @Nullable
    static Vec3 pivot(Minecraft mc, float pt) {
        PitchOrientedContraptionEntity poce = CrewGunView.gunEntity(mc);
        if (poce == null) return null;
        TurretRingBlockEntity ring = TurretEye.ringOf(poce);
        TurretTrunnionBlockEntity tr = ring == null ? null : TurretEye.trunnionOf(poce);
        Vec3 local;
        if (ring != null && tr != null) {
            Vec3 c = ring.pivotCentre();
            local = new Vec3(c.x, tr.getBlockPos().getY() + 0.5 + CrewSightRules.GUNNER_PIVOT_UP, c.z);
            if (sizeFor != poce.getId()) {
                sizeFor = poce.getId();
                size = across(ring);
            }
        } else {
            local = poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), pt).add(0, CrewSightRules.GUNNER_PIVOT_UP, 0);
            if (sizeFor != poce.getId()) {
                sizeFor = poce.getId();
                size = 3;
            }
        }
        return CrewGunView.gunFrameToWorld(mc, local);
    }

    /** The turret's width: the larger horizontal extent of its live cells (blocks); 3 if none. */
    static double across(TurretRingBlockEntity ring) {
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : ring.liveCells()) {
            x0 = Math.min(x0, p.getX());
            x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ());
            z1 = Math.max(z1, p.getZ());
        }
        return x0 > x1 ? 3 : Math.max(x1 - x0, z1 - z0) + 1;
    }

    /** The camera pulled in toward the pivot in front of blocks / other ships (own hull ignored), never nearer than the minimum. */
    static Vec3 pullIn(Minecraft mc, Vec3 pivot, Vec3 want) {
        CrewGunStatusPacket s = CrewGunView.status();
        Vec3 ray = want.subtract(pivot);
        double len = ray.length();
        if (s == null || mc.level == null || !(len > 1e-3)) return want;
        BlockHitResult hit = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                new ClipContext(pivot, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player), true, s.shipId);
        if (hit == null || hit.getType() == HitResult.Type.MISS) return want;
        double d = Math.max(CrewSightRules.GUNNER_CAM_NEAREST, pivot.distanceTo(hit.getLocation()) - 0.3);
        return pivot.add(ray.scale(Math.min(len, d) / len));
    }
}
