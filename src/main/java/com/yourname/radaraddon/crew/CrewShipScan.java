package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * User 11-19 (paota bench): the crew's block-entity scan of one ship - its shipyard box ({@link VsPhysics#localBounds}) AND the
 * live cells of every turret ring in it. Proven on the bench: once a turret is up, VS's ship box leaves out its live blocks (no
 * collision shape while carried, TK-022) - the box spanned y -60..-58 (the ring) while the gunner seat (-57) and the modern
 * scope (-56) stood above it, so the crew saw "no gunner" and no scope. Live cells outside the box are read one by one
 * ({@link ExistingBlockEntities#get}: existing block entities of loaded chunks only); none is visited twice. Top-level.
 */
public final class CrewShipScan {
    private CrewShipScan() {}

    /** Every existing block entity of the ship (its box, then the live turret cells outside it). Nothing for a null box. */
    public static void forEach(ServerLevel yard, Object ship, Consumer<BlockEntity> visit) {
        AABB b = VsPhysics.localBounds(ship);
        if (b == null || yard == null || visit == null) return;
        int x0 = (int) Math.floor(b.minX), y0 = (int) Math.floor(b.minY), z0 = (int) Math.floor(b.minZ);
        int x1 = (int) Math.floor(b.maxX), y1 = (int) Math.floor(b.maxY), z1 = (int) Math.floor(b.maxZ);
        List<TurretRingBlockEntity> rings = new ArrayList<>();
        ExistingBlockEntities.forEachBox(yard, x0, y0, z0, x1, y1, z1, be -> {
            if (be instanceof TurretRingBlockEntity r && !r.isRemoved()) rings.add(r);
            visit.accept(be);
        });
        for (TurretRingBlockEntity r : rings) {
            for (BlockPos p : r.liveCells()) {
                if (CrewRules.inBox(p.getX(), p.getY(), p.getZ(), x0, y0, z0, x1, y1, z1)) continue;
                BlockEntity be = ExistingBlockEntities.get(yard, p);
                if (be != null && !be.isRemoved()) visit.accept(be);
            }
        }
    }
}
