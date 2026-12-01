package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.bearing.*;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;

/** Retained child bearings; preflight before mutations, then reuse Create's inventory-preserving assembly. */
public final class TurretBearings {
    private TurretBearings() {}
    public static boolean supported(BlockEntity be) { return be instanceof TurretElevationBlockEntity || be instanceof RadarAntennaBlockEntity; }
    public static List<MechanicalBearingBlockEntity> bearings(TurretRingBlockEntity ring) {
        List<MechanicalBearingBlockEntity> result = new ArrayList<>();
        for (BlockPos p : ring.liveCells()) {
            var be = ExistingBlockEntities.get(ring.getLevel(), p);
            if (supported(be)) result.add((MechanicalBearingBlockEntity)be);
        }
        return result;
    }
    public static List<MechanicalBearingBlockEntity> prepare(ServerLevel level, BlockPos root, List<BlockPos> cells) throws com.simibubi.create.content.contraptions.AssemblyException {
        List<MechanicalBearingBlockEntity> candidates = new ArrayList<>();
        Set<BlockPos> hubs = new HashSet<>(); hubs.add(root);
        for (BlockPos p : cells) { var be=ExistingBlockEntities.get(level,p); if(supported(be)) { candidates.add((MechanicalBearingBlockEntity)be); hubs.add(p); } }
        Set<BlockPos> reserved = new HashSet<>();
        Set<MechanicalBearingBlockEntity> expected = new HashSet<>();
        for (var be : candidates) {
            Direction face = be.getBlockState().getValue(BearingBlock.FACING);
            if (be instanceof TurretElevationBlockEntity && face.getAxis().isVertical()) throw new IllegalArgumentException("Elevation hub must face sideways: " + be.getBlockPos());
            if (be.isRunning()) continue;
            var search = new BearingContraption(false,face);
            if (!search.assemble(level,be.getBlockPos())) continue;
            expected.add(be);
            for (BlockPos local : search.getBlocks().keySet()) {
                BlockPos p=search.anchor.offset(local);
                if(hubs.contains(p)) throw new IllegalArgumentException("Glue crosses turret bearing boundary at " + p);
                if(!reserved.add(p)) throw new IllegalArgumentException("Turret bearing structures overlap at " + p);
            }
        }
        List<MechanicalBearingBlockEntity> started = new ArrayList<>();
        try {
            for (var be : candidates) {
                if (be.isRunning()) continue;
                be.assemble();
                if (be.isRunning()) started.add(be);
                else if(expected.contains(be)) throw new IllegalArgumentException("Turret child assembly failed at " + be.getBlockPos());
            }
            return started;
        } catch (RuntimeException ex) { rollback(started); throw ex; }
    }
    public static void rollback(List<MechanicalBearingBlockEntity> started) { for(var be:started) be.disassemble(); }
    public static void tick(TurretRingBlockEntity ring) {
        var parent=ring.part(); if(parent==null) return;
        for(var be:bearings(ring)) {
            var child=be.getMovedContraption();
            if(child==null || !child.isAlive()) continue;
            OrdinanceTelNestOps.carryLiveBearing(parent,child,be.getBlockPos(),be.getBlockState().getValue(BearingBlock.FACING));
        }
    }
    public static boolean level(TurretRingBlockEntity ring) {
        boolean ready=true;
        for(var be:bearings(ring)) {
            if(be.isRunning() && be.getMovedContraption()==null) { ready=false; continue; }
            if(be instanceof TurretElevationBlockEntity e) { if(Math.abs(e.targetAngle())>0.001f) e.setTargetAngle(0); }
            if(be.isRunning() && Math.abs(net.minecraft.util.Mth.wrapDegrees(be.getInterpolatedAngle(1)))>0.05f) ready=false;
        }
        return ready;
    }
    public static void disassemble(TurretRingBlockEntity ring) {
        for(var be:bearings(ring)) {
            var child=be.getMovedContraption();
            if(child==null) continue;
            OrdinanceTelNestOps.releaseLiveBearing(child);
            // The parent has returned to built yaw. Forced teardown also uses the original assembly coordinates.
            var at=be.getBlockPos().relative(be.getBlockState().getValue(BearingBlock.FACING));
            child.setAngle(0); child.setPos(at.getX(),at.getY(),at.getZ());
            be.disassemble();
        }
    }
}
