package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crew.CrewScopePick;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretTrunnionBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.List;
import java.util.Map;

/**
 * User 11-18: the crew's eye on a gun an active turret carries - where the barrel leaves the turret ({@link TurretEyeRules}),
 * worked in the turret's block coordinates (shipyard on a ship) from the gun entity's pose now. Both sides: the server's sight
 * point (aim origin, manual lay point) and the client's camera (every frame on its own gun entity, then the ship's render
 * transform, review N2) use the same walk, so view and aim agree. A gun on a CBC mount (no turret) is never touched here.
 * Reads only: the ring's live cells and its part's block map (the turret's cells as built, keyed from the pivot cell).
 * Top-level.
 */
public final class TurretEye {
    private TurretEye() {}

    /** The active turret carrying this gun (its controller is a live trunnion); null on a CBC mount / no turret. */
    @Nullable
    public static TurretRingBlockEntity ringOf(@Nullable PitchOrientedContraptionEntity poce) {
        if (poce == null || !poce.isAlive()) return null;
        ControlPitchContraption c = poce.getController();
        if (!(c instanceof TurretTrunnionBlockEntity tr)) return null;
        return TurretFrames.ringAt(tr.getLevel(), tr.getBlockPos());
    }

    /** The eye in the turret's block coordinates; null if the gun or the turret cannot be read. */
    @Nullable
    public static Vec3 eye(TurretRingBlockEntity ring, @Nullable PitchOrientedContraptionEntity poce, float pt) {
        if (ring == null || poce == null || !poce.isAlive()) return null;
        Direction fire = poce.getInitialOrientation();
        if (fire == null) return null;
        Vec3 fwd0 = new Vec3(fire.getStepX(), fire.getStepY(), fire.getStepZ());
        Vec3 up0 = fire.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 bore = poce.applyRotation(fwd0, pt), up = poce.applyRotation(up0, pt);
        Vec3 start = poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), pt);
        if (bore == null || up == null || start == null || bore.lengthSqr() < 1e-8 || up.lengthSqr() < 1e-8) return null;
        bore = bore.normalize();
        up = up.normalize();
        double[] e = TurretEyeRules.eye(new double[]{start.x, start.y, start.z}, new double[]{bore.x, bore.y, bore.z},
                new double[]{up.x, up.y, up.z}, length(poce, fire), solid(ring, pt));
        return Double.isFinite(e[0] + e[1] + e[2]) ? new Vec3(e[0], e[1], e[2]) : null;
    }

    /** The trunnion whose gun this is (its controller), null on a CBC mount / no turret. */
    @Nullable
    public static TurretTrunnionBlockEntity trunnionOf(@Nullable PitchOrientedContraptionEntity poce) {
        return poce != null && poce.isAlive() && poce.getController() instanceof TurretTrunnionBlockEntity tr ? tr : null;
    }

    /**
     * User 11-19: the modern scope block on this turret the crew sight looks through - among the turret's live cells, the
     * modern scope ({@code cannonscope_1 / _2}) nearest the gun's trunnion within the bind radius (the one it binds to,
     * {@link CrewScopePick#bindTarget}); its cell, null if none. Both sides read the same live list, so view and aim agree.
     */
    @Nullable
    public static BlockPos modernScopeCell(TurretRingBlockEntity ring, BlockPos trunnion) {
        if (ring == null || trunnion == null || ring.getLevel() == null) return null;
        List<BlockPos> cells = new java.util.ArrayList<>();
        for (BlockPos p : ring.liveCells()) {
            net.minecraft.resources.ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ring.getLevel().getBlockState(p).getBlock());
            int kind = key == null ? com.yourname.radaraddon.crew.CrewGunOptics.KIND_NONE : CrewScopePick.kindOfId(key.getPath());
            if (kind == com.yourname.radaraddon.crew.CrewGunOptics.KIND_M1_DAY || kind == com.yourname.radaraddon.crew.CrewGunOptics.KIND_M1_TIS) cells.add(p);
        }
        int[][] xyz = new int[cells.size()][];
        for (int i = 0; i < xyz.length; i++) xyz[i] = new int[]{cells.get(i).getX(), cells.get(i).getY(), cells.get(i).getZ()};
        int i = CrewScopePick.bindTarget(new int[]{trunnion.getX(), trunnion.getY(), trunnion.getZ()}, xyz,
                com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity.BIND_RADIUS);
        return i < 0 ? null : cells.get(i);
    }

    /** The modern scope's own eye: its cell's centre (+ the eyepiece lift, as ModernScopeEye) as built, carried by the turret's turn now. */
    public static Vec3 scopeCellEye(TurretRingBlockEntity ring, BlockPos cell, float pt) {
        Vec3 c = ring.pivotCentre(), b = Vec3.atCenterOf(cell).add(0, SCOPE_LIFT, 0);
        double[] v = CraneRigMath.rotate(TurretRingBlockEntity.rotation(ring.yaw(pt)), b.x - c.x, b.y - c.y, b.z - c.z);
        return new Vec3(c.x + v[0], c.y + v[1], c.z + v[2]);
    }

    /** The modern scope's eyepiece above its cell's centre (blocks; ModernScopeEye's up offset). */
    public static final double SCOPE_LIFT = 0.12;

    /**
     * User 11-19 ("炮镜的实际位置然后再伸长"): a scope's eye on this turret - from {@code base} (the scope itself: the modern
     * scope's cell, a T0 scope's eyepiece; the turret's block coordinates) pushed forward along the bore, parallel to it, only
     * past the turret's cells ({@link TurretEyeRules#ahead}); the scope's offset from the bore is kept. Server (sight point,
     * manual lay) and client (camera) both. Null if the gun cannot be read or nothing is clear within reach.
     */
    @Nullable
    public static Vec3 scopeEye(TurretRingBlockEntity ring, @Nullable PitchOrientedContraptionEntity poce, @Nullable Vec3 base, float pt) {
        if (ring == null || poce == null || base == null || !poce.isAlive()) return null;
        Direction fire = poce.getInitialOrientation();
        if (fire == null) return null;
        Vec3 bore = poce.applyRotation(new Vec3(fire.getStepX(), fire.getStepY(), fire.getStepZ()), pt);
        if (bore == null || bore.lengthSqr() < 1e-8) return null;
        bore = bore.normalize();
        Vec3 breech = poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), pt);
        double behind = breech == null ? 0 : Math.max(0, -base.subtract(breech).dot(bore));     // a scope behind the breech walks that far more
        double[] e = TurretEyeRules.ahead(new double[]{base.x, base.y, base.z}, new double[]{bore.x, bore.y, bore.z},
                behind + length(poce, fire) + TurretEyeRules.PAST_MUZZLE, solid(ring, pt));
        return e == null || !Double.isFinite(e[0] + e[1] + e[2]) ? null : new Vec3(e[0], e[1], e[2]);
    }

    /** {@code p} (the turret's block coordinates) is clear of the turret's cells (a scope's own eyepiece kept when it is). */
    public static boolean clear(TurretRingBlockEntity ring, Vec3 p, float pt) {
        return ring == null || p == null || TurretEyeRules.clear(new double[]{p.x, p.y, p.z}, solid(ring, pt));
    }

    /** The gun's length forward of its anchor cell's centre (blocks): its farthest block along the bore + half a block. */
    static double length(PitchOrientedContraptionEntity poce, Direction fire) {
        Contraption c = poce.getContraption();
        double len = 0.5;
        if (c == null) return len;
        for (BlockPos p : c.getBlocks().keySet()) {
            len = Math.max(len, p.getX() * fire.getStepX() + p.getY() * fire.getStepY() + p.getZ() * fire.getStepZ() + 0.5);
        }
        return len;
    }

    /** A turret cell at a point now: back through the turret's turn to the cell as built; a live cell or a block of its part. */
    static TurretEyeRules.Solid solid(TurretRingBlockEntity ring, float pt) {
        Vec3 piv = ring.pivotCentre();
        BlockPos pivotCell = BlockPos.containing(piv);
        double[] q = TurretRingBlockEntity.rotation(ring.yaw(pt));
        List<BlockPos> live = ring.liveCells();
        CranePartEntity part = ring.part();
        Contraption c = part == null ? null : part.getContraption();
        Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = c == null ? null : c.getBlocks();
        return (x, y, z) -> {
            double[] b = CraneRigMath.unrotate(q, x - piv.x, y - piv.y, z - piv.z);
            BlockPos cell = BlockPos.containing(piv.x + b[0], piv.y + b[1], piv.z + b[2]);
            if (live.contains(cell)) return true;
            if (blocks == null) return false;
            StructureTemplate.StructureBlockInfo info = blocks.get(cell.subtract(pivotCell));
            return info != null && !info.state().isAir();
        };
    }
}
