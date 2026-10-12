package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 压制束判定：在束内必雪花；高接近率 HDN 保火控锁。顶层类。
 */
public final class EwJamEval {
    public static final EwJamEval NONE = new EwJamEval(false, false);

    public final boolean inBeam;
    public final boolean hdn;

    public EwJamEval(boolean inBeam, boolean hdn) {
        this.inBeam = inBeam;
        this.hdn = hdn;
    }

    public static EwJamEval at(ServerLevel sl, Vec3 radarWorld, @Nullable Vec3 radarVel) {
        if (sl == null || radarWorld == null) return NONE;
        if (!JammingRegistry.isVictimJammed(sl, radarWorld)) return NONE;
        EwJamSpot spot = JammingRegistry.covering(sl, radarWorld);
        if (spot == null) return new EwJamEval(true, false);
        var jammer = VsShipCache.get(sl, spot.jammerShipId);
        if (jammer.isEmpty()) return new EwJamEval(true, false);
        Vec3 from = jammer.get().pos();
        Vec3 fromVel = jammer.get().vel() != null ? jammer.get().vel() : Vec3.ZERO;
        Vec3 toVel = radarVel != null ? radarVel : Vec3.ZERO;
        double cl = EwBurnThrough.closing(from, radarWorld, fromVel, toVel);
        return new EwJamEval(true, cl > EwBurnThrough.FAST_CLOSING);
    }
}
