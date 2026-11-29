package com.yourname.radaraddon.quad;

import com.yourname.radaraddon.ordnance.*;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

public final class QuadAssembly {
    private QuadAssembly() {}

    static void fireNext(ServerLevel level, QuadFrameEntity tail) {
        for (int n = 0; n < 4; n++) {
            int slot = (tail.nextSlot + n) % 4;
            if (tail.part(slot) == QuadPart.ENGINE && "fired".equals(fire(level, tail, slot))) return;
        }
    }

    // A lane is independent of its three neighbours, including its length and GPS target.
    static String fire(ServerLevel level, QuadFrameEntity tail, int slot) {
        if (tail.firing) return "blocked";
        tail.firing = true;
        try {
            return fireLane(level, tail, slot);
        } finally {
            tail.firing = false;
        }
    }

    private static String fireLane(ServerLevel level, QuadFrameEntity tail, int slot) {
        Direction facing = tail.getBlockState().getValue(QuadFrameBlock.FACING);
        List<QuadFrameEntity> frames = new ArrayList<>();
        List<QuadPart> parts = new ArrayList<>();
        for (int i = 0; i < OrdinanceScan.MAX_LEN; i++) {
            BlockPos pos = tail.getBlockPos().relative(facing, i);
            if (!level.hasChunkAt(pos) || !(ExistingBlockEntities.get(level, pos) instanceof QuadFrameEntity frame)
                    || frame.getBlockState().getValue(QuadFrameBlock.FACING) != facing) break;
            QuadPart part = frame.part(slot);
            if (part == null) break;
            frames.add(frame);
            parts.add(part);
            if (part.isHead()) break;
        }
        if (!valid(parts)) return "incomplete";
        Vec3 gps = frames.get(frames.size() - 2).target(slot);
        if (gps == null) return "unprogrammed";

        int n = parts.size();
        Vec3 axis = QuadSlots.vector(facing);
        Vec3 localCenter = QuadSlots.center(tail.getBlockPos(), facing, slot).add(axis.scale((n - 1) * 0.5));
        Object ship = VsPhysics.shipAt(level, tail.getBlockPos());
        Vec3 center = ship == null ? localCenter : VsPhysics.pointToWorld(ship, localCenter, false);
        Vec3 direction = ship == null ? axis : VsPhysics.directionToWorld(ship, axis, false);
        if (center == null || direction == null || !Double.isFinite(center.lengthSqr())
                || !Double.isFinite(direction.lengthSqr()) || direction.lengthSqr() < 1e-8) return "blocked";

        byte[] layout = new byte[n];
        int tanks = 0, charges = 0;
        for (int i = 0; i < n; i++) {
            QuadPart part = parts.get(i);
            layout[i] = (byte) part.layoutKind.ordinal();
            if (part == QuadPart.FUEL) tanks++;
            if (part == QuadPart.CHARGE) charges++;
        }
        int fuel = tanks * (OrdinanceBuild.TANK_CAP / 4);
        OrdinanceBuild build = new OrdinanceBuild(layout, fuel, fuel, 0,
                Math.min(OrdinanceBallisticFlight.RANGE_M, fuel * OrdinanceBuild.RANGE_PER_FUEL),
                OrdinanceBuild.DEFAULT_ACCEL, OrdinanceBuild.DEFAULT_ACCEL, true, parts.get(n - 1).layoutKind, null, false);
        QuadMissileEntity missile = new QuadMissileEntity(QuadRegistry.MISSILE.get(), level);
        missile.setRack(tail.getBlockPos(), facing, slot);
        if (!OrdinanceLaunch.spawnGpsAssembly(level, missile, tail.getBlockPos(), center, direction.normalize(), gps, build, power(charges)))
            return "blocked";
        tail.nextSlot = (slot + 1) % 4;
        for (QuadFrameEntity frame : frames) frame.setPart(slot, null);
        return "fired";
    }

    static float power(int charges) {
        return OrdinanceLaunch.HE_BASE + charges * (OrdinanceLaunch.HE_PER_FILLER / 4.0F);
    }

    static boolean valid(List<QuadPart> parts) {
        int n = parts.size();
        if (n < 5 || parts.get(0) != QuadPart.ENGINE || parts.get(1) != QuadPart.FUEL
                || parts.get(n - 2) != QuadPart.GPS || !parts.get(n - 1).isHead()) return false;
        int i = 1;
        while (i < n - 2 && parts.get(i) == QuadPart.FUEL) i++;
        int firstCharge = i;
        while (i < n - 2 && parts.get(i) == QuadPart.CHARGE) i++;
        return i > firstCharge && i == n - 2;
    }
}
