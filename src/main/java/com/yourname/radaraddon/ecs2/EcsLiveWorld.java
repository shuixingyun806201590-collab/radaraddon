package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.aps.ApsDiagLog;
import com.yourname.radaraddon.aps.ApsEngagementCoordinator;
import com.yourname.radaraddon.aps.ApsMode;
import com.yourname.radaraddon.aps.ApsThreatHint;
import com.yourname.radaraddon.aps.CiwsGunControl;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Live {@link EcsWorld} for one console on one scan. Only loaded chunks and existing block entities. */
public final class EcsLiveWorld implements EcsWorld {
    private final ServerLevel level;
    private final BlockPos console;
    private boolean engageHostileVs;
    private List<EcsShooter> armory = List.of();
    private final Set<BlockPos> excludedVls = new HashSet<>();

    public EcsLiveWorld(ServerLevel level, BlockPos console, boolean engageHostileVs) {
        this.level = level;
        this.console = console;
        this.engageHostileVs = engageHostileVs;
    }

    public ServerLevel level() {
        return level;
    }

    public void engageHostileVs(boolean on) {
        engageHostileVs = on;
    }

    /** Console switch "近防打未知VS" (CiwsUnknownVsRule), passed to the guns on every dispatch. */
    private boolean engageUnknownVs;

    public void engageUnknownVs(boolean on) {
        engageUnknownVs = on;
    }

    private String dimension() {
        return level.dimension().location().toString();
    }

    @Override public long now() {
        return level.getGameTime();
    }

    @Override public List<EcsShooterState> shooters(Set<Long> disabled) {
        armory = EcsArmory.find(level, console);
        excludedVls.clear();
        List<EcsShooterState> out = new ArrayList<>(armory.size());
        for (int i = 0; i < armory.size(); i++) {
            EcsShooter s = armory.get(i);
            boolean on = !disabled.contains(s.pos().asLong());
            if (!on && s.kind() == EcsShooterKind.VLS) excludedVls.add(s.pos());
            out.add(s.state(level, i, on));
        }
        return out;
    }

    @Override public boolean threatAlive(UUID id, long shipId) {
        if (shipId != 0L) return VsShipCache.get(level, shipId).isPresent();
        Entity e = ActiveMissileIndex.resolve(level, id);
        return e != null && e.isAlive() && !e.isRemoved();
    }

    @Override public boolean interceptorFlying(int entityId) {
        return ApsEngagementCoordinator.interceptorFlying(level, entityId);
    }

    @Override public EcsHitReceipt receipt(UUID id) {
        return EcsHitReceipts.get(dimension(), id, level.getGameTime());
    }

    @Override public boolean engagedElsewhere(UUID id) {
        return ApsEngagementCoordinator.engagedElsewhere(level, console, id);
    }

    @Override public int fire(EcsPlanItem item, EcsTrackView track, EcsShooterState shooter) {
        if (item.kind() == EcsShooterKind.VLS) {
            // The bread VLS shooter already picks the best ready cell: ask it once, as before. ART-INT-1 anti-missile
            // launchers (Sea Sparrow box, SeaRAM) answer only when it cannot fire, in armory order.
            boolean vlsAsked = false;
            for (EcsShooter s : armory) {
                if (s.kind() != EcsShooterKind.VLS) continue;
                if (s instanceof EcsVlsShooter) {
                    if (vlsAsked) continue;
                    vlsAsked = true;
                }
                int res = s.fire(level, console, track, excludedVls);
                if (res >= 0) return res;
            }
            return -1;
        }
        if (shooter == null || shooter.index() < 0 || shooter.index() >= armory.size()) return -1;
        EcsShooter s = armory.get(shooter.index());
        return s.kind() == item.kind() ? s.fire(level, console, track, excludedVls) : -1;
    }

    @Override public long expectedFlightTicks(EcsShooterState shooter, EcsTrackView track) {
        if (shooter == null || shooter.index() < 0 || shooter.index() >= armory.size()) return 20L * 13;
        return armory.get(shooter.index()).flightTicks(level, track);
    }

    @Override public void guns(EcsGunPolicy policy, List<EcsTrackView> targets) {
        if (policy == EcsGunPolicy.RELEASE) {
            // RAM-1: ECS off / radar lost hands SeaRAM turrets back to their own mode at once (no waiting for the lease).
            for (EcsShooter s : armory) {
                if (s instanceof EcsSeaRamShooter r) r.release(console);
                else if (s instanceof EcsBeamPdShooter z) z.release(console);
            }
        }
        switch (policy) {
            case RELEASE -> CiwsGunControl.release(level, console);
            case HOLD -> CiwsGunControl.hold(level, console);
            default -> {
                List<ApsThreatHint> hints = new ArrayList<>(targets.size());
                for (EcsTrackView t : targets) {
                    hints.add(new ApsThreatHint(t.id(), t.distance(), t.ttiSec(), t.closing(), new Vec3(t.x(), t.y(), t.z()),
                            t.inbound(), t.closingBpt(), t.cpaM()));
                }
                CiwsGunControl.dispatch(level, console, ApsMode.AUTO, hints, engageHostileVs, engageUnknownVs);
            }
        }
    }

    @Override public void rcws(EcsShooterState station, EcsTrackView target, int ageTicks) {
        if (station == null || station.index() < 0 || station.index() >= armory.size()) return;
        if (armory.get(station.index()) instanceof EcsRcwsShooter r) r.aimAndFire(level, target, ageTicks);
    }

    @Override public double vlsSpeedBpt() {
        return com.yourname.radaraddon.aps.ApsInterceptorGuidance.CRUISE_SPEED
                * com.yourname.radaraddon.flight.MissileTuning.get(level).speed();
    }

    @Override public double samSpeedBpt() {
        return 6.5 * com.yourname.radaraddon.flight.MissileTuning.get(level).speed();
    }

    @Override public double[] interceptorState(int entityId) {
        Entity e = level.getEntity(entityId);
        if (e == null || !e.isAlive()) return null;
        Vec3 p = e.position(), v = e.getDeltaMovement();
        return new double[]{p.x, p.y, p.z, v.x, v.y, v.z};
    }

    @Override public void diag(String category, String message) {
        if (ApsDiagLog.isEnabled()) ApsDiagLog.event(level, console, category, message);
    }
}
