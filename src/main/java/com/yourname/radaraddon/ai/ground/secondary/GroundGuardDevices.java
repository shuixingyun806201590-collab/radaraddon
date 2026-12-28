package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardRules;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.bread.cannon.SmokeLauncherOps;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** The installed N90M/Z90M secondary guns and sealed APS. References always revalidate their exact hull/contraption owner. */
public final class GroundGuardDevices {
    private final long shipId;
    private final net.minecraft.world.level.block.entity.BlockEntity core;
    public static final String APS_REMAINING = "GuardApsRemaining";
    private List<GroundSecondaryRef> devices = List.of();
    private long nextScan = Long.MIN_VALUE;
    private long shots;

    public GroundGuardDevices(long shipId, net.minecraft.world.level.block.entity.BlockEntity core) {
        this.shipId = shipId; this.core = core;
    }

    public int apsRemaining() {
        var data = core.getPersistentData();
        return data.contains(APS_REMAINING) ? Math.max(0, Math.min(4, data.getInt(APS_REMAINING))) : 4;
    }

    public void capApsRemaining(int remaining) {
        int cap = Math.min(apsRemaining(), Math.max(0, Math.min(4, remaining)));
        if (!core.getPersistentData().contains(APS_REMAINING) || core.getPersistentData().getInt(APS_REMAINING) != cap) {
            core.getPersistentData().putInt(APS_REMAINING, cap); core.setChanged();
        }
        if (core.getLevel() instanceof ServerLevel level) {
            int available = cap;
            for (GroundSecondaryRef ref : devices) {
                var be = GroundSecondaryMounts.resolve(level, shipId, ref);
                if (!(be instanceof BreadApsBlockEntity aps)) continue;
                var mount = ref.address == null ? null : ContraptionWeapons.resolve(level, ref.address);
                if (ref.address != null && mount == null) continue;
                final int allocation = available;
                Runnable limit = () -> { aps.sealMagazine(); aps.capSealedRounds(allocation); };
                if (mount == null) limit.run(); else ContraptionWeapons.run(mount, limit);
                available -= Math.min(available, aps.rounds());
            }
        }
    }

    /** Called in the successful native intercept, before that same tick may virtualize this hull. */
    public void apsRoundSpent(ServerLevel level, BreadApsBlockEntity launcher) {
        for (GroundSecondaryRef ref : devices) if (GroundSecondaryMounts.resolve(level, shipId, ref) == launcher) {
            capApsRemaining(apsRemaining() - 1);
            return;
        }
    }

    public void defend(ServerLevel level, long now) {
        if (nextScan == Long.MIN_VALUE || now >= nextScan || now < nextScan - GroundGuardRules.DEVICE_SCAN_INTERVAL) {
            List<GroundSecondaryRef> fresh = GroundSecondaryMounts.scan(level, shipId);
            for (GroundSecondaryRef old : devices) {
                boolean retained = false;
                for (GroundSecondaryRef replacement : fresh) {
                    if (old.block.get() == replacement.block.get()) {
                        replacement.controlled = old.controlled;
                        retained = true;
                        break;
                    }
                }
                if (!retained) GroundTankAps.release(old.block.get());
            }
            devices = fresh;
            nextScan = now + GroundGuardRules.DEVICE_SCAN_INTERVAL;
        }
        int budget = apsRemaining(), actual = 0;
        boolean sawLauncher = false;
        for (GroundSecondaryRef ref : devices) {
            var be = GroundSecondaryMounts.resolve(level, shipId, ref);
            if (be == null) { GroundTankAps.release(ref.block.get()); continue; }
            var mount = ref.address == null ? null : ContraptionWeapons.resolve(level, ref.address);
            if (ref.address != null && mount == null) { GroundTankAps.release(be); continue; }
            if (GroundTankAps.supported(be)) {
                if (!(be instanceof BreadApsBlockEntity aps)) continue;
                sawLauncher = true;
                final int allocation = budget;
                Runnable defense = () -> {
                    aps.sealMagazine();
                    aps.capSealedRounds(allocation);
                    GroundTankAps.service(level, shipId, be, mount, now);
                };
                if (mount == null) defense.run(); else ContraptionWeapons.run(mount, defense);
                int kept = Math.min(budget, aps.rounds());
                actual += kept; budget -= kept;
            }
        }
        if (sawLauncher) {
            capApsRemaining(actual);
            com.yourname.radaraddon.campaign.CampaignGuardAps.reconcile(level, shipId);
        }
    }

    /** Use only a real launcher facing the axis, with the native ammunition and cooldown checks. */
    public boolean screen(ServerLevel level, Vec3 axis) {
        for (var ref : devices) {
            if (!(GroundSecondaryMounts.resolve(level, shipId, ref) instanceof SmokeLauncherBlockEntity rack)
                    || rack.getAmmo() < 1 || !(rack.getLevel() instanceof ServerLevel yard)) continue;
            var mount = ref.address == null ? null : ContraptionWeapons.resolve(level, ref.address);
            if (ref.address != null && mount == null) continue;
            boolean[] fired = {false};
            Runnable launch = () -> {
                var p = rack.getBlockPos();
                var dir = RackVsLaunch.resolve(yard, p.getX(), p.getY(), p.getZ(), 1, 1, 0).dir();
                if (dir != null && new Vec3(dir.x, 0, dir.z).normalize().dot(axis) > .85)
                    fired[0] = SmokeLauncherOps.tryFireCommanded(yard, p);
            };
            if (mount == null) launch.run(); else ContraptionWeapons.run(mount, launch);
            if (fired[0]) return true;
        }
        return false;
    }

    public void attack(ServerLevel level, long now, Vec3 center, GroundIfvTarget target, boolean mayFire) {
        // Only infantry uses the installed machine guns. The native main gun handles armoured hulls.
        GroundIfvTarget foot = mayFire && target != null && target.shipId() == 0 ? target : null;
        boolean sweep = foot != null && foot.npc() && core.getPersistentData().hasUUID("SupportOwner");
        Vec3 point = foot == null ? null : foot.position();
        if (sweep) {
            Vec3 delta = point.subtract(center);
            Vec3 side = new Vec3(-delta.z,0,delta.x).normalize();
            point = point.add(side.scale(.85 * Math.sin((now + shipId) * Math.PI / 14)));
        }
        for (GroundSecondaryRef ref : devices) {
            var be = GroundSecondaryMounts.resolve(level, shipId, ref);
            if (be == null || be instanceof SmokeLauncherBlockEntity || GroundTankAps.supported(be)) continue;
            ref.supportNpc = sweep ? foot.entityUuid() : null;
            if (GroundSecondaryGuns.service(level, shipId, ref, point,
                    foot == null ? Vec3.ZERO : foot.velocity(), GroundGuardRules.RANGE, now,
                    GroundGuardRules.MACHINE_GUN_RELOAD, path -> {
                        GroundIfvTarget current = foot == null ? null : GroundIfvTargets.refresh(level, shipId, center,
                                GroundGuardRules.RANGE, foot);
                        return current != null && !GroundIfvTargets.friendlyInPath(level, shipId, path, current);
                    })) shots++;
        }
    }

    public void release(ServerLevel level, long now) {
        for (GroundSecondaryRef ref : devices) {
            var be = GroundSecondaryMounts.resolve(level, shipId, ref);
            if (be != null) {
                GroundTankAps.release(be);
                // Unloading never creates ammunition or overwrites a player's station control.
                var mount = ref.address == null ? null : ContraptionWeapons.resolve(level, ref.address);
                if (ref.controlled && be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity station
                        && station.getLevel() instanceof ServerLevel yard && (ref.address == null || mount != null)) {
                    Runnable end = () -> {
                        if (!GroundSecondaryGuns.manual(yard, be, mount == null ? be.getBlockPos() : mount.original()))
                            com.yourname.radaraddon.rcws.RcwsCrewControl.end(station, yard);
                    };
                    if (mount == null) end.run(); else ContraptionWeapons.run(mount, end);
                }
            }
        }
        devices = List.of();
        nextScan = Long.MIN_VALUE;
    }

    public long shots() { return shots; }
}
