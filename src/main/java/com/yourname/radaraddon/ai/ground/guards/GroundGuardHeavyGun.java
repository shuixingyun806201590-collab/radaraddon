package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.secondary.GroundSecondaryReload;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponAddress;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.GunPodCbc;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsCrewControl;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Z90M heavy station, in a hull or a verified Create/TAOV structure. Native cannon fire cadence is preserved. */
final class GroundGuardHeavyGun implements GroundGuardGun {
    private final ServerLevel level;
    private final long shipId;
    private final RcwsStationBlockEntity station;
    private final WeaponAddress address;
    private boolean controlled, solved;
    private double flightTicks, aimError = 180;

    private GroundGuardHeavyGun(ServerLevel level, long shipId, RcwsStationBlockEntity station, WeaponAddress address) {
        this.level = level; this.shipId = shipId; this.station = station; this.address = address;
    }

    static GroundGuardHeavyGun find(ServerLevel level, long shipId) {
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship == null || !(VsPhysics.shipLevel(level, ship) instanceof ServerLevel yard)) return null;
        RcwsStationBlockEntity[] found = {null};
        CrewShipScan.forEach(yard, ship, be -> {
            if (found[0] == null && be instanceof RcwsStationBlockEntity st && st.heavy() && !st.pod()) found[0] = st;
        });
        if (found[0] != null) return new GroundGuardHeavyGun(level, shipId, found[0], null);
        for (WeaponMount mount : ContraptionWeapons.all(level)) {
            if (mount.motherShipId() == shipId && mount.blockEntity() instanceof RcwsStationBlockEntity st && st.heavy() && !st.pod())
                return new GroundGuardHeavyGun(level, shipId, st, mount.address());
        }
        return null;
    }

    private WeaponMount mount() { return address == null ? null : ContraptionWeapons.resolve(level, address); }
    public boolean available() {
        if (station.isRemoved()) return false;
        if (address != null) {
            WeaponMount mount = mount();
            return mount != null && mount.motherShipId() == shipId && mount.blockEntity() == station;
        }
        return station.getLevel() instanceof ServerLevel yard && ExistingBlockEntities.get(yard, station.getBlockPos()) == station
                && VsPhysics.shipId(VsPhysics.shipAt(yard, station.getBlockPos())) == shipId;
    }
    private <T> T inScope(Supplier<T> action, T unavailable) {
        if (!available()) return unavailable;
        WeaponMount mount = mount();
        return mount == null ? action.get() : ContraptionWeapons.call(mount, action);
    }
    public boolean manual() {
        return inScope(() -> RcwsCrewControl.manual(station) || station.getLevel() instanceof ServerLevel yard
                && CrewGun.crewOwnsMount(yard, address == null ? station.getBlockPos() : mount().original()), true);
    }
    private boolean begin() {
        if (manual() || !(station.getLevel() instanceof ServerLevel yard)) { controlled = false; solved = false; return false; }
        if (!controlled) { RcwsCrewControl.begin(station, yard); controlled = true; }
        reload();
        return true;
    }
    private void reload() {
        long now = level.getGameTime();
        if (station.gunAmmo() > 0) GroundSecondaryReload.reset(station);
        else if (GroundSecondaryReload.ready(station, now, GroundGuardRules.CANNON_RELOAD)
                && station.loadGun(RcwsStationBlockEntity.CANNON_BOX)) GroundSecondaryReload.reset(station);
    }
    public void aim(GroundIfvTarget target) {
        inScope(() -> {
            if (!begin()) return false;
            Vec3 from = station.worldMuzzle();
            if (!finite(from) || !finite(target.position()) || !finite(target.velocity())) { solved = false; return false; }
            Vec3 own = GunPodCbc.shipVelPerTick(VsPhysics.loadedShipById(level, shipId), from);
            var solution = GunPodBallistics.lead(v(from), v(target.position()), v(target.velocity().scale(.05)), v(own));
            solved = solution != null;
            if (!solved) { aimError = 180; return false; }
            flightTicks = solution.ticks();
            Vec3 desired = new Vec3(solution.dir().x(), solution.dir().y(), solution.dir().z());
            ServerLevel yard = (ServerLevel) station.getLevel();
            RcwsCrewControl.aim(station, yard, from.add(desired.scale(100)), level.getGameTime(), GroundGuardRules.yawDps("z90m"));
            RcwsCrewControl.service(station);
            aimError = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, station.worldLook().normalize().dot(desired)))));
            return true;
        }, false);
    }
    public void idle() {
        inScope(() -> {
            solved = false;
            if (manual()) { controlled = false; return false; }
            reload();
            if (controlled && station.getLevel() instanceof ServerLevel yard) RcwsCrewControl.end(station, yard);
            controlled = false;
            return true;
        }, false);
    }
    public Vec3 muzzle() { return inScope(station::worldMuzzle, null); }
    public Vec3[] path() {
        return inScope(() -> {
            if (!solved || flightTicks <= 0 || flightTicks > GunPodBallistics.LIFE) return null;
            Vec3 from = station.worldMuzzle(), look = station.worldLook();
            if (!finite(from) || !finite(look) || look.lengthSqr() < 1.0e-8) return null;
            look = look.normalize();
            Vec3 own = GunPodCbc.shipVelPerTick(VsPhysics.loadedShipById(level, shipId), from);
            var start = v(from.add(look.scale(.45)));
            var velocity = GunPodBallistics.launchVelocity(v(look), v(own));
            Vec3[] path = new Vec3[9]; path[0] = from;
            for (int i = 1; i < path.length; i++) {
                var point = GunPodBallistics.position(start, velocity, flightTicks * i / 8);
                path[i] = new Vec3(point.x(), point.y(), point.z());
            }
            return path;
        }, null);
    }
    public boolean ready() { return inScope(() -> !manual() && solved && aimError <= .75 && station.gunAmmo() > 0 && station.gunLeft() == 0, false); }
    public double aimError() { return aimError; }
    public boolean hasSolution() { return solved; }
    public boolean fire() {
        return inScope(() -> {
            if (!ready() || !(station.getLevel() instanceof ServerLevel yard)) return false;
            int before = station.gunAmmo();
            station.fireGun(yard, null);
            boolean fired = station.gunAmmo() < before;
            if (fired && station.gunAmmo() == 0) reload();
            if (fired) { station.setChanged(); ContraptionWeapons.changed(station); }
            return fired;
        }, false);
    }
    public void release() {
        inScope(() -> {
            if (controlled && !manual() && station.getLevel() instanceof ServerLevel yard) RcwsCrewControl.end(station, yard);
            controlled = false; solved = false; return true;
        }, false);
    }
    public String status() { return "机炮弹 " + station.gunAmmo() + (station.gunAmmo() == 0 ? "；弹箱装填 5.5 秒" : ""); }
    private static boolean finite(Vec3 p) { return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z); }
    private static RcwsBallistics.Vec3d v(Vec3 p) { return p == null ? null : new RcwsBallistics.Vec3d(p.x, p.y, p.z); }
}
