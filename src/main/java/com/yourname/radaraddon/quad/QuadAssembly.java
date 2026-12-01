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
        return fire(new QuadMount(level,null,tail.getBlockPos()),slot,null);
    }

    public static String fire(QuadMount mount,int slot,net.minecraft.world.entity.Entity owner) {
        QuadFrameEntity tail=mount.frame();
        if(tail==null || slot<0 || slot>3) return "incomplete";
        if (tail.firing) return "blocked";
        tail.firing = true;
        try {
            return fireLane(mount,tail,slot,owner);
        } finally {
            tail.firing = false;
        }
    }

    public static QuadLane scan(QuadMount mount,int slot) {
        QuadFrameEntity tail=mount.frame();
        if(tail==null || slot<0 || slot>3) return new QuadLane(List.of(),List.of(),slot);
        Direction facing = tail.getBlockState().getValue(QuadFrameBlock.FACING);
        List<QuadMount> frames = new ArrayList<>();
        List<QuadPart> parts = new ArrayList<>();
        for (int i = 0; i < OrdinanceScan.MAX_LEN; i++) {
            QuadMount at=mount.at(mount.pos().relative(facing,i));
            QuadFrameEntity frame=at.frame();
            if(frame==null || frame.getBlockState().getValue(QuadFrameBlock.FACING)!=facing) break;
            QuadPart part = frame.part(slot);
            if (part == null) break;
            frames.add(at);
            parts.add(part);
            if (part.isHead()) break;
        }
        return new QuadLane(frames,parts,slot);
    }

    private static String fireLane(QuadMount mount,QuadFrameEntity tail,int slot,net.minecraft.world.entity.Entity owner) {
        ServerLevel level=mount.level();
        QuadLane lane=scan(mount,slot);var parts=lane.parts();
        if (!lane.complete()) return "incomplete";
        Vec3 gps = lane.target();
        if (gps == null) return "unprogrammed";

        int n = parts.size();
        Direction facing=tail.getBlockState().getValue(QuadFrameBlock.FACING);
        Vec3 axis = QuadSlots.vector(facing);
        Vec3 localCenter = QuadSlots.center(mount.pos(), facing, slot).add(axis.scale((n - 1) * 0.5));
        Vec3 center=mount.worldPoint(localCenter),tip=mount.worldPoint(localCenter.add(axis));
        Vec3 direction=center==null || tip==null?null:tip.subtract(center);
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
        missile.setOwner(owner);
        missile.setRack(mount.original(), facing, slot);
        if(mount.entity()!=null) missile.setMovingRack(mount.entity(),mount.pos());
        if (!OrdinanceLaunch.spawnGpsAssembly(level, missile, mount.original(), center, direction.normalize(), gps, build, power(charges)))
            return "blocked";
        tail.nextSlot = (slot + 1) % 4;
        for (QuadMount frame : lane.frames()) frame.part(slot, null);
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
