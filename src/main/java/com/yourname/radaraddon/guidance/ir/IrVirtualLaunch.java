package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrCaptureKey;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Optional pre-launch thermal observation for virtual AI rounds; absence does not forbid their original shot window. */
public final class IrVirtualLaunch {
    private static final long SEEKER_KEY = 0x4149464f58320000L;
    private IrVirtualLaunch() {}

    public static IrCue capture(ServerLevel level, long ownShip, long targetShip, Vec3 origin, Vec3 nose) {
        if (!VsPhysics.isLiveLevel(level) || ownShip <= 0 || targetShip <= 0 || ownShip == targetShip
                || origin == null || nose == null || nose.lengthSqr() < 1e-8) return null;
        var target = VsShipCache.get(level, targetShip);
        if (target.isEmpty()) return null;
        if (level.getGameTime() % 200 == 0) IrRackSeeker.prune(level.getGameTime());
        // A radar cue can point the seeker within its gimbal; it cannot invent heat or override a flare/sun lock.
        IrRackView view = IrRackSeeker.observe(level, new IrCaptureKey(ownShip, SEEKER_KEY),
                origin, nose, target.get().pos().subtract(origin), IrSeekerSpec.AAM, ownShip, null, true);
        long age = level.getGameTime() - view.tick;
        return age >= 0 && age <= IrRackSeeker.FRESH_TICKS && matches(view, targetShip) ? view.cue : null;
    }

    static boolean matches(IrRackView view, long targetShip) {
        return view != null && view.captured() && view.cue.kind == IrHeatSource.SHIP && view.cue.shipId == targetShip;
    }

    /** Latest observation only: diagnostic callers must not advance the seeker or consume scan budget. */
    public static IrRackView last(long ownShip) {
        return IrRackSeeker.last(new IrCaptureKey(ownShip, SEEKER_KEY));
    }
}
