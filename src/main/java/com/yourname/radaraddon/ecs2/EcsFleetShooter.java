package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Fleet air-defence launcher (ESSM, SM-6, S-400 / 9M96, Patriot). Fires through
 * {@link FleetLauncherBlockEntity#request} inside a {@link PendingPgBind} scope that names the measured
 * VS platform, exactly like the fire-control radar. These rounds guide on VS ships, so the planner gives
 * them aircraft / drones only.
 */
public final class EcsFleetShooter implements EcsShooter {
    private final FleetLauncherBlockEntity be;

    public EcsFleetShooter(FleetLauncherBlockEntity be) {
        this.be = be;
    }

    public static boolean controllable(FleetLauncherBlockEntity be) {
        return be != null && !be.isRemoved() && be.intact() && be.kind().round.airDefense() && !be.kind().round.airToAir();
    }

    @Override public EcsShooterKind kind() { return EcsShooterKind.FLEET_SAM; }

    @Override public BlockPos pos() { return be.getBlockPos(); }

    private int rack() {
        return be.kind().round.rackKind();
    }

    @Override public EcsShooterState state(ServerLevel level, int index, boolean enabled) {
        Vec3 p = VsShipCache.getBlockWorldPos(level, be.getBlockPos());
        int ammo = be.ammo();
        boolean busy = be.busy();
        String tag = FleetRackKinds.tag(rack());
        return new EcsShooterState(index, kind(), be.getBlockPos().asLong(), tag == null ? be.kind().round.name() : tag,
                p.x, p.y, p.z, busy ? 0 : ammo, ammo, busy ? be.kind().openTicks : 0, 0,
                be.intact() ? (be.structured ? 100 : 50) : 0, enabled, 0f, busy,
                FleetRackKinds.minRange(rack()), FleetRackKinds.maxRange(rack()), null);
    }

    @Override public int fire(ServerLevel level, BlockPos console, EcsTrackView track, Set<BlockPos> excludedVls) {
        long ship = Ecs2Station.shipIdOf(track.id());
        if (ship == 0L || be.getLevel() != level) return -1;
        Vec3 aim = VsShipCache.get(level, ship).map(VsShipCache.CachedShip::pos).orElse(null);
        if (aim == null) return -1;
        boolean ok;
        PendingPgBind.begin(aim, ship);
        try {
            ok = be.request(null, be.getBlockPos(), be.getBlockPos());
        } finally {
            PendingPgBind.end();
        }
        return ok ? 0 : -1;
    }

    @Override public long flightTicks(ServerLevel level, EcsTrackView track) {
        double speed = FleetRackKinds.speedBpt(rack()) * com.yourname.radaraddon.flight.MissileTuning.get(level).speed();
        return be.kind().openTicks + (long) Math.ceil(track.distance() / Math.max(2.0, speed)) + 60;
    }
}
