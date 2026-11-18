package com.yourname.radaraddon.crew.backend;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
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
