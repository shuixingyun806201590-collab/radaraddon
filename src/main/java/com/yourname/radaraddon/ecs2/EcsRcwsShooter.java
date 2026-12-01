package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.rcws.RcwsAimSolver;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Remote weapon station gun (MG / 30 mm). Only when nobody operates it; engages slow VS platforms
 * (drones, helicopters) at their measured lead point. Its rounds do not collide with missiles.
 */
public final class EcsRcwsShooter implements EcsShooter {
    private final RcwsStationBlockEntity station;

    public EcsRcwsShooter(RcwsStationBlockEntity station) {
        this.station = station;
    }

    public static boolean controllable(RcwsStationBlockEntity s) {
        return s != null && !s.isRemoved() && !s.pod();
    }

    /** Heavy station fires real CBC autocannon rounds (GP-1, 10 blocks/tick, 220 range); the MG keeps its logical round. */
    private RcwsBallistics.Spec spec() {
        return station.heavy() ? com.yourname.radaraddon.rcws.GunPodBallistics.SPEC : RcwsBallistics.MG;
    }

    public static boolean operated(ServerLevel level, BlockPos pos) {
        if(com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(level,pos)) return true;
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu instanceof RcwsStationMenu m && pos.equals(m.pos())) return true;
        }
        return false;
    }

    @Override public EcsShooterKind kind() { return EcsShooterKind.RCWS; }

    @Override public BlockPos pos() { return station.getBlockPos(); }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 m = station.worldMuzzle();
        boolean manned = operated(level, station.getBlockPos());
        int ammo = station.gunAmmo();
        return new EcsShooterState(index, kind(), station.getBlockPos().asLong(), station.heavy() ? "RCWS-30" : "RCWS-MG",
                m.x, m.y, m.z, manned ? 0 : ammo, ammo, 0, 0, manned ? 50 : 100, enabled && !manned,
                station.yaw(), false, 0, spec().rangeBlocks(), null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        return aimAndFire(level, track, 0) ? 0 : -1;
    }

    /** Aim at the measured track extrapolated by its age, fire when the barrel has caught up. */
    public boolean aimAndFire(ServerLevel level, EcsTrackView t, int ageTicks) {
        if (operated(level, station.getBlockPos())) return false;
        Vec3 muzzle = station.worldMuzzle();
        double age = Math.max(0, ageTicks + t.ageTicks());
        double tx = t.x() + t.vx() * age, ty = t.y() + t.vy() * age, tz = t.z() + t.vz() * age;
        double[] hit = EcsGeometry.intercept(muzzle.x, muzzle.y, muzzle.z, spec().speedPerTick(), tx, ty, tz, t.vx(), t.vy(), t.vz());
        double ax = hit == null ? tx : hit[1], ay = hit == null ? ty : hit[2], az = hit == null ? tz : hit[3];
        RcwsBallistics.Vec3d dir = new RcwsBallistics.Vec3d(ax - muzzle.x, ay - muzzle.y, az - muzzle.z);
        if (Math.sqrt(dir.lengthSqr()) > spec().rangeBlocks()) return false;
        float[] yp = RcwsAimSolver.yawPitch(dir, station.yaw());
        if (yp == null) return false;
        station.aimWorld(level, yp[0], yp[1], false);
        Vec3 look = station.worldLook();
        double len = Math.sqrt(dir.lengthSqr());
        double dot = (look.x * dir.x() + look.y * dir.y() + look.z * dir.z()) / Math.max(1e-6, len * look.length());
        if (dot < Math.cos(Math.toRadians(2.5))) return false;
        station.fireGun(level, null);
        return true;
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        return 20L * 30;
    }
}
