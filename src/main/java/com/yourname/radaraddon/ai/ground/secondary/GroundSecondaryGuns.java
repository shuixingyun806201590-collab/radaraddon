package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgCbcRound;
import com.yourname.radaraddon.bread.block.BreadHmgFire;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsCrewControl;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Native gun adapters. AI cooldown replenishment feeds the actual magazine; firing remains the native weapon path. */
public final class GroundSecondaryGuns {
    private GroundSecondaryGuns() {}

    public static boolean service(ServerLevel level, long shipId, GroundSecondaryRef ref, Vec3 target, Vec3 velocity,
            double range, long now) {
        return service(level, shipId, ref, target, velocity, range, now, 0, null);
    }

    /** Vehicle-specific resupply and an additional current-shot ownership/friendly-infantry veto. */
    public static boolean service(ServerLevel level, long shipId, GroundSecondaryRef ref, Vec3 target, Vec3 velocity,
            double range, long now, int reloadTicks, java.util.function.Predicate<Vec3[]> shotSafety) {
        BlockEntity be = GroundSecondaryMounts.resolve(level, shipId, ref);
        if (be == null) { ref.controlled = false; return false; }
        WeaponMount mount = ref.address == null ? null : ContraptionWeapons.resolve(level, ref.address);
        if (ref.address != null && mount == null) { ref.controlled = false; return false; }
        return mount == null ? operate(level, shipId, ref, be, null, target, velocity, range, now, reloadTicks, shotSafety)
                : ContraptionWeapons.call(mount, () -> operate(level, shipId, ref, be, mount, target, velocity, range, now, reloadTicks, shotSafety));
    }

    private static boolean operate(ServerLevel level, long shipId, GroundSecondaryRef ref, BlockEntity be, WeaponMount mount,
            Vec3 target, Vec3 velocity, double range, long now, int reloadTicks, java.util.function.Predicate<Vec3[]> shotSafety) {
        if (!(be.getLevel() instanceof ServerLevel live) || live.getServer() != level.getServer()) return false;
        BlockPos pos = be.getBlockPos(), address = mount == null ? pos : mount.original();
        if (manual(live, be, address)) { ref.controlled = false; return false; }
        if (GroundUr77Guns.supported(be)) return GroundUr77Guns.service(live, shipId, be, mount, target, velocity, now);
        GroundSecondaryReload.service(be, now, reloadTicks);
        if (target == null || !GroundSecondaryLine.finite(target) || !GroundSecondaryLine.finite(velocity)) {
            if (ref.controlled && be instanceof RcwsStationBlockEntity station) RcwsCrewControl.end(station, live);
            ref.controlled = false;
            return false;
        }
        if (be instanceof BreadHmgGun gun) {
            boolean fired = hmg(ref, live, shipId, be, gun, address,
                    mount == null ? be.getBlockState() : mount.state(), target, velocity, range, now, shotSafety);
            if (fired && reloadTicks > 0) GroundSecondaryReload.service(be, now, reloadTicks);
            return fired;
        }
        if (be instanceof RcwsStationBlockEntity station) {
            if (!ref.controlled) { RcwsCrewControl.begin(station, live); ref.controlled = true; }
            boolean fired = station(ref, live, shipId, station, target, velocity, shotSafety);
            if (fired && reloadTicks > 0) GroundSecondaryReload.service(be, now, reloadTicks);
            return fired;
        }
        return false;
    }

    public static boolean manual(ServerLevel level, BlockEntity be, BlockPos address) {
        if (be instanceof BreadHmgGun gun && gun.operator() != null) return true;
        if (be instanceof RcwsStationBlockEntity station && RcwsCrewControl.manual(station)) return true;
        if (CrewGun.crewOwnsMount(level, address)) return true;
        for (var player : level.getServer().getPlayerList().getPlayers()) {
            if (player.isAlive() && player.containerMenu instanceof HeavymachinegunguiMenu menu && menu.block == be) return true;
        }
        return false;
    }

    private static boolean hmg(GroundSecondaryRef ref, ServerLevel level, long shipId, BlockEntity be, BreadHmgGun gun, BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state, Vec3 target,
            Vec3 targetMps, double range, long now, java.util.function.Predicate<Vec3[]> shotSafety) {
        if (gun.belt() <= 0) return false;
        if (gun.reloadUntil() > now) return false;
        if (!state.hasProperty(BreadHmgBlock.FACING)) return false;
        var facing = state.getValue(BreadHmgBlock.FACING);
        Vec3[] before = BreadHmgAim.pose(level, pos, facing, gun.aimYaw(), gun.aimPitch());
        if (!pose(before) || before[0].distanceToSqr(target) > range * range) return false;
        Object ship = VsPhysics.loadedShipById(level, shipId);
        Vec3 own = VsPhysics.pointVelocity(ship, before[0]);
        if (!GroundSecondaryLine.finite(own)) own = Vec3.ZERO;
        own = own.scale(1.0 / 20.0);
        var solved = GroundSecondaryBallistics.hmg(v(before[0]), v(target), v(targetMps.scale(1.0 / 20.0)), v(own),
                BreadHmgCbcRound.SPEED, BreadHmgCbcRound.LIFE);
        if (solved == null) return false;
        Vec3 desired = mc(solved.direction());
        Vec3 built = BreadHmgAim.toBuilt(level, pos, desired);
        if (!GroundSecondaryLine.finite(built) || built.lengthSqr() < 1e-8) return false;
        double[] rel = BreadHmgRules.relAim(built.x, built.y, built.z, facing.toYRot());
        double[] aim = BreadHmgRules.clampAim(rel[0], rel[1]);
        if (Math.abs(gun.aimYaw() - aim[0]) > .01 || Math.abs(gun.aimPitch() - aim[1]) > .01) {
            gun.setAim(aim[0], aim[1]);
            changed(be);
        }
        Vec3[] after = BreadHmgAim.pose(level, pos, facing, gun.aimYaw(), gun.aimPitch());
        if (!pose(after) || error(after[1], desired) > (ref.supportNpc == null ? GroundSecondaryRules.AIM_TOLERANCE : 2.5)
                || !GroundSecondaryRules.cooled(now, gun.lastShotTick(), gun.fireIntervalTicks())) return false;
        Vec3 spawn = after[0].add(after[1].normalize().scale(BreadHmgCbcRound.SPAWN_AHEAD));
        Vec3 launch = after[1].normalize().scale(BreadHmgCbcRound.SPEED).add(own);
        int segments = Math.max(1, Math.min(8, (int) Math.ceil(solved.ticks() / 8)));
        Vec3[] path = new Vec3[segments + 1];
        path[0] = after[0];
        for (int i = 1; i <= segments; i++) path[i] = mc(GunPodBallistics.position(v(spawn), v(launch), solved.ticks() * i / segments));
        if (!GroundSecondaryLine.clear(level, shipId, path, shotSafety == null ? null : ref.supportNpc) || shotSafety != null && !shotSafety.test(path)) return false;
        boolean fired = BreadHmgFire.fire(level, pos, state, be);
        if (fired) changed(be);
        return fired;
    }

    private static boolean station(GroundSecondaryRef ref, ServerLevel level, long shipId, RcwsStationBlockEntity station, Vec3 target, Vec3 velocity,
            java.util.function.Predicate<Vec3[]> shotSafety) {
        Vec3 from = station.worldMuzzle();
        if (!GroundSecondaryLine.finite(from) || from.distanceToSqr(target) > RcwsBallistics.MG.rangeBlocks() * RcwsBallistics.MG.rangeBlocks()) return false;
        var solved = GroundSecondaryBallistics.rcws(v(from), v(target), v(velocity));
        if (solved == null) return false;
        Vec3 desired = mc(solved.direction());
        if (!RcwsCrewControl.aim(station, level, from.add(desired.scale(100)), level.getGameTime())) return false;
        RcwsCrewControl.service(station);
        from = station.worldMuzzle();
        Vec3 look = station.worldLook();
        if (!GroundSecondaryLine.finite(from) || !GroundSecondaryLine.finite(look) || look.lengthSqr() < 1e-8
                || error(look, desired) > (ref.supportNpc == null ? GroundSecondaryRules.AIM_TOLERANCE : 2.5) || station.gunAmmo() <= 0 || station.gunLeft() > 0) return false;
        Vec3 end = from.add(look.normalize().scale(.45 + solved.ticks() * RcwsBallistics.MG.speedPerTick()));
        Vec3[] path = {from, end};
        if (!GroundSecondaryLine.clear(level, shipId, path, shotSafety == null ? null : ref.supportNpc) || shotSafety != null && !shotSafety.test(path)) return false;
        int before = station.gunAmmo();
        station.fireGun(level, null);
        boolean fired = station.gunAmmo() < before;
        if (fired) changed(station);
        return fired;
    }

    private static void changed(BlockEntity be) {
        be.setChanged();
        if (!ContraptionWeapons.changed(be) && be.getLevel() instanceof ServerLevel level
                && ExistingBlockEntities.get(level, be.getBlockPos()) == be) {
            level.sendBlockUpdated(be.getBlockPos(), be.getBlockState(), be.getBlockState(), 3);
        }
    }

    private static boolean pose(Vec3[] p) {
        return p != null && p.length >= 2 && GroundSecondaryLine.finite(p[0]) && GroundSecondaryLine.finite(p[1]) && p[1].lengthSqr() > 1e-8;
    }

    private static double error(Vec3 a, Vec3 b) {
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.normalize().dot(b.normalize())))));
    }

    private static RcwsBallistics.Vec3d v(Vec3 p) { return new RcwsBallistics.Vec3d(p.x, p.y, p.z); }
    private static Vec3 mc(RcwsBallistics.Vec3d p) { return new Vec3(p.x(), p.y(), p.z()); }
}
