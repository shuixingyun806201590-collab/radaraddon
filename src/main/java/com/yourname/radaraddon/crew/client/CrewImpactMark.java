package com.yourname.radaraddon.crew.client;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewTrajectory;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * User 11-19 ("炮弹根本没有命中那个黄色的圈里面"): the predicted impact - the breech round's flight ({@link CrewTrajectory}, the
 * fire control's own physics with the round's own muzzle speed / gravity / drag from the server's probe, {@link CrewGunOptics})
 * from this client's gun's muzzle along the barrel now, until it meets blocks, another ship or an entity off the own vehicle.
 * The sight's bore mark and third person's gun marker sit there: laid, inside the aim circle. Once per client tick while the
 * seated gunner controls the gun. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CrewImpactMark {
    private CrewImpactMark() {}

    @Nullable
    private static volatile Vec3 impact;
    /** The gun entity the muzzle cell was found on, and that cell (contraption frame, one past the last barrel block). */
    private static int tipFor = Integer.MIN_VALUE;
    @Nullable
    private static BlockPos tip;

    /** The predicted impact (world) as of the last client tick; null when not controlling a gun or unknown. */
    @Nullable
    public static Vec3 lastImpact() {
        return impact;
    }

    /** The world view's vertical FOV last frame (after every modifier), to project world points onto the HUD; NaN before any. */
    private static double worldFov = Double.NaN;

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void fov(net.minecraftforge.client.event.ViewportEvent.ComputeFov e) {
        if (e.usedConfiguredFov()) worldFov = e.getFOV();
    }

    /** The FOV to project a world point onto the HUD with: the last world frame's, else the options'. */
    static double fovDeg(Minecraft mc) {
        double f = worldFov;
        return f > 1 && f < 179 ? f : mc.options.fov().get();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        impact = CrewGunView.active() || CrewGunView.thirdPerson() ? compute(mc, 1f) : null;
        bore = impact == null && CrewGunView.thirdPerson() ? boreHit(mc) : null;
    }

    /** Third person without a predicted impact: where the barrel's straight line meets something (else its far end). */
    @Nullable
    private static volatile Vec3 bore;

    /**
     * User 11-24 (War Thunder's gun ring): where the barrel really goes - the predicted impact, else the barrel's straight line
     * to what it meets; null without the gun entity (never the player's view).
     */
    @Nullable
    public static Vec3 barrelPoint() {
        Vec3 i = impact;
        return i != null ? i : bore;
    }

    /** The barrel's straight line from the gun, {@link com.yourname.radaraddon.crew.CrewSightRules#THIRD_RAY} long, to its first hit. */
    @Nullable
    static Vec3 boreHit(Minecraft mc) {
        CrewGunStatusPacket s = CrewGunView.status();
        PitchOrientedContraptionEntity poce = CrewGunView.gunEntity(mc);
        if (s == null || poce == null || mc.level == null || mc.player == null) return null;
        Vec3 dir = CrewGunView.barrelWorld(mc, 1f);
        Vec3 from = CrewGunView.gunFrameToWorld(mc, muzzleLocal(poce, 1f));
        if (from == null) from = CrewGunView.gunFrameToWorld(mc, poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), 1f));
        if (dir == null || from == null) return null;
        Vec3 to = from.add(dir.scale(com.yourname.radaraddon.crew.CrewSightRules.THIRD_RAY));
        double f = hitFraction(mc, from, to, s.shipId);
        return Double.isNaN(f) ? to : from.add(to.subtract(from).scale(f));
    }

    /** The predicted impact now; null without the gun entity, its ballistics or the ship. */
    @Nullable
    static Vec3 compute(Minecraft mc, float pt) {
        CrewGunStatusPacket s = CrewGunView.status();
        CrewGunOptics o = CrewGunView.opticsAny();
        PitchOrientedContraptionEntity poce = CrewGunView.gunEntity(mc);
        if (s == null || o == null || poce == null || mc.level == null || mc.player == null || !(o.charge() > 0)) return null;
        Vec3 dir = CrewGunView.barrelWorld(mc, pt);
        Vec3 muzzle = CrewGunView.gunFrameToWorld(mc, muzzleLocal(poce, pt));
        if (dir == null || muzzle == null) return null;
        long own = s.shipId;
        CrewTrajectory.Hit hit = (ax, ay, az, bx, by, bz) -> hitFraction(mc, new Vec3(ax, ay, az), new Vec3(bx, by, bz), own);
        double[] p = CrewTrajectory.impact(new double[]{muzzle.x, muzzle.y, muzzle.z}, new double[]{dir.x, dir.y, dir.z},
                o.charge(), o.gravity(), o.drag(), o.quadratic(), mc.level.getMinBuildHeight(), hit);
        return p == null ? null : new Vec3(p[0], p[1], p[2]);
    }

    /**
     * Where CBC spawns the round, in the gun entity's frame: the cell past the barrel's last block along the gun's initial
     * orientation ({@code MountedBigCannonContraption.fireShot}'s spawn), found once per gun entity.
     */
    @Nullable
    static Vec3 muzzleLocal(PitchOrientedContraptionEntity poce, float pt) {
        Direction fire = poce.getInitialOrientation();
        Contraption c = poce.getContraption();
        if (fire == null || c == null) return null;
        if (tipFor != poce.getId() || tip == null) {
            BlockPos best = null, any = null;
            int bestK = Integer.MIN_VALUE, anyK = Integer.MIN_VALUE;
            for (BlockPos p : c.getBlocks().keySet()) {
                int k = p.getX() * fire.getStepX() + p.getY() * fire.getStepY() + p.getZ() * fire.getStepZ();
                if (k > bestK && lineOfBore(p, fire)) {
                    bestK = k;
                    best = p;
                }
                if (k > anyK) {
                    anyK = k;
                    any = p;
                }
            }
            if (best == null) best = any;                       // no cell on the anchor's row: the farthest cell along the bore
            if (best == null) return null;
            tip = best.relative(fire);
            tipFor = poce.getId();
        }
        return poce.toGlobalVector(Vec3.atCenterOf(tip), pt);
    }

    /** A contraption cell on the bore's own line (the anchor's row along the fire direction). */
    static boolean lineOfBore(BlockPos p, Direction fire) {
        return switch (fire.getAxis()) {
            case X -> p.getY() == 0 && p.getZ() == 0;
            case Y -> p.getX() == 0 && p.getZ() == 0;
            case Z -> p.getX() == 0 && p.getY() == 0;
        };
    }

    /** Where the segment a -> b first meets blocks / another ship / an entity off the own vehicle, as a fraction; NaN = clear. */
    static double hitFraction(Minecraft mc, Vec3 a, Vec3 b, long ownShip) {
        double len = a.distanceTo(b);
        if (!(len > 1e-6)) return Double.NaN;
        // user 11-24 (bench: aimed over the horizon the prediction fell through unloaded ground to the world's floor): only loaded
        // chunks are read - the flight ends where it leaves them
        if (!loaded(mc, b)) return 0;
        Vec3 end = b;
        boolean blocked = false;
        try {
            BlockHitResult r = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                    new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player), true, ownShip);
            if (r != null && r.getType() != HitResult.Type.MISS) {
                end = r.getLocation();
                blocked = true;
            }
        } catch (RuntimeException | LinkageError ex) {
            BlockHitResult r = mc.level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            if (r != null && r.getType() != HitResult.Type.MISS) {
                end = r.getLocation();
                blocked = true;
            }
        }
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(mc.player, a, end, new AABB(a, end).inflate(1),
                en -> target(mc, en, ownShip), a.distanceToSqr(end));
        if (eh != null) return a.distanceTo(eh.getLocation()) / len;
        return blocked ? a.distanceTo(end) / len : Double.NaN;
    }

    /**
     * The client really holds the chunk at {@code p} (container bench 11-24: {@code hasChunkAt} answered true ~190 blocks out,
     * past the sent chunks, and the prediction fell to the world's floor): the chunk cache's own entry, not the empty stand-in.
     */
    static boolean loaded(Minecraft mc, Vec3 p) {
        net.minecraft.world.level.chunk.LevelChunk c = mc.level.getChunkSource().getChunk(
                net.minecraft.core.SectionPos.blockToSectionCoord(p.x), net.minecraft.core.SectionPos.blockToSectionCoord(p.z), false);
        return c != null && !(c instanceof net.minecraft.world.level.chunk.EmptyLevelChunk);
    }

    static boolean target(Minecraft mc, Entity e, long ownShip) {
        return e.isPickable() && !e.isSpectator() && !(e instanceof AbstractContraptionEntity) && !(e instanceof Projectile)
                && !CrewGunView.ownVehicle(mc, e, ownShip);
    }
}
