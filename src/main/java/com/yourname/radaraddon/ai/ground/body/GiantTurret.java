package com.yourname.radaraddon.ai.ground.body;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** N1000 has five mount blocks, but only four bores. The empty middle seat stays fixed. */
public final class GiantTurret {
    private GiantTurret() {}
    // Relative to the gun immediately north of the companion. Assemble its trigger last.
    private static final int[] ROW = {-1, 3, 4, 0};
    private static final List<BlockPos> PIVOTS = List.of(new BlockPos(0,0,-1), new BlockPos(0,0,-2),
            new BlockPos(0,0,2), new BlockPos(0,0,3));

    public static BlockPos primary(BlockPos core) { return core.offset(-2, 3, -2); }

    static BlockPos primary(ServerLevel yard, Object ship) {
        var b = VsPhysics.localBounds(ship);
        if (b == null) return null;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(b.minX,b.minY,b.minZ),
                BlockPos.containing(b.maxX,b.maxY,b.maxZ))) {
            if (ExistingBlockEntities.get(yard, pos) instanceof GroundCoreBlockEntity
                    && VsPhysics.shipId(VsPhysics.shipAt(yard,pos)) == VsPhysics.shipId(ship))
                return primary(pos.immutable());
        }
        return null;
    }

    public static String assemble(ServerLevel yard, Object ship, BlockPos primary, long shipId) {
        BlockPos pivot = primary.south();
        var controller = ExistingBlockEntities.get(yard,pivot);
        if (controller == null || !controller.getClass().getName().equals(GroundTaovTurret.COMPANION)
                || VsPhysics.shipId(VsPhysics.shipAt(yard,pivot)) != shipId) return "missing N1000 companion";
        ICannonAccess[] guns = new ICannonAccess[ROW.length];
        for (int i=0; i<ROW.length; i++) {
            var pos = primary.offset(0,0,ROW[i]);
            if (!(ExistingBlockEntities.get(yard,pos) instanceof ICannonAccess gun)
                    || VsPhysics.shipId(VsPhysics.shipAt(yard,pos)) != shipId) return "missing N1000 mount " + ROW[i];
            guns[i] = gun;
        }
        try {
            var type = controller.getClass();
            var positions = type.getMethod("getMountPos");
            if (!PIVOTS.equals(positions.invoke(controller))) {
                type.getMethod("setMountPos", List.class).invoke(controller, PIVOTS);
                controller.setChanged();
                if (!PIVOTS.equals(positions.invoke(controller))) return "N1000 pivot list rejected";
            }
            for (int i=0; i<guns.length; i++) {
                var gun = guns[i];
                if (!gun.taov$isAssembled()) gun.taov$assemble();
                if (!gun.taov$isAssembled() || GroundTurretProbe.mountGun(gun) == null)
                    return "N1000 barrel failed at offset " + ROW[i];
            }
            var assembled = type.getMethod("isAssembled");
            if (!Boolean.TRUE.equals(assembled.invoke(controller))) type.getMethod("assemble").invoke(controller);
            if (!Boolean.TRUE.equals(assembled.invoke(controller))) return "N1000 housing assembly failed";
        } catch (ReflectiveOperationException ex) {
            return "N1000 companion error " + ex;
        }
        return GroundTaovTurret.bringUp(yard, ship, primary, shipId);
    }

    public static void follow(ServerLevel yard, long shipId, BlockEntity mount) {
        if (!(mount instanceof ICannonAccess lead) || !lead.taov$isAssembled()) return;
        for (int dz : ROW) {
            if (dz == 0) continue;
            var pos = mount.getBlockPos().offset(0,0,dz);
            if (ExistingBlockEntities.get(yard,pos) instanceof ICannonAccess other && other.taov$isAssembled()
                    && VsPhysics.shipId(VsPhysics.shipAt(yard,pos)) == shipId) {
                if (other.taov$getYaw() != lead.taov$getYaw()) other.taov$setYaw(lead.taov$getYaw());
                if (other.taov$getPitch() != lead.taov$getPitch()) other.taov$setPitch(lead.taov$getPitch());
            }
        }
    }
}
