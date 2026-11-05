package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrHeatIndex;
import com.yourname.radaraddon.radar.AirTargetCheck;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Read-only, caller-rate-limited launch diagnosis; never supplies a launch cue. */
public final class IrVirtualDiagnostic {
    private IrVirtualDiagnostic() {}

    public static String describe(ServerLevel level, long target, Vec3 origin, Vec3 nose, IrRackView view) {
        var cached = VsShipCache.get(level, target);
        if (cached.isEmpty()) return "target-cache-missing";
        var ship = cached.get();
        Vec3 to = ship.pos().subtract(origin);
        double engine = IrHeatIndex.heatOfShip(level, target);
        double apparent = IrSignature.apparent(IrSignature.ship(engine, ship.vel(), to, IrSeekerSpec.AAM.frontAspect), to.length());
        return String.format(java.util.Locale.ROOT,
                "range=%.1f nose=%.1f axis=%.1f air=%s engine=%.0f apparent=%.3f threshold=%.3f los=%s capture=%s age=%d cue=%s cacheAge=%d",
                to.length(), IrSeekerLogic.angleDeg(nose, to), IrSeekerLogic.angleDeg(view == null ? null : view.axis, to),
                AirTargetCheck.isAir(level, target), engine, apparent, IrSeekerSpec.AAM.lockApparent,
                SensorScanOps.irClear(level, origin, ship.pos()), view == null ? "NOT_OBSERVED" : view.detail,
                view == null ? -1 : level.getGameTime() - view.tick, view == null || view.cue == null ? "none" : view.cue.key(),
                level.getGameTime() - ship.updateTick());
    }
}
