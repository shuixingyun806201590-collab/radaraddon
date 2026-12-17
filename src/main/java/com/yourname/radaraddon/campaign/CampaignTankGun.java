package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.compat.cbcms.CbcMsDualProps;
import com.yourname.radaraddon.compat.cbcms.CbcMsTankShot;
import com.yourname.radaraddon.firecontrol.FireControlSolution;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/**
 * T-72 main gun (user 10-23): fires a CBCMS standard AP shot ({@link CbcMsTankShot}) with drop and lead from the shot's own
 * ballistics; CBCMS resolves the hit (penetration, block damage, entity damage). The old instant TNT explosion at the aim
 * point is only the fallback when CBCMS or the shot is missing. Top-level class (tick path).
 */
final class CampaignTankGun {
    static final String CBCMS = "cbcmoreshells";
    /** Longest flight solved / allowed (ticks). */
    static final int MAX_TICKS = 200;

    private CampaignTankGun() {}

    /** @param targetVel blocks per second. false = no CBCMS shot fired (the caller falls back). */
    static boolean fire(ServerLevel l, Vec3 muzzle, Vec3 aim, Vec3 targetVel) {
        return fire(l, muzzle, aim, targetVel, 0);
    }

    static boolean fire(ServerLevel l, Vec3 muzzle, Vec3 aim, Vec3 targetVel, long source) {
        if (!ModList.get().isLoaded(CBCMS)) return false;
        CbcMsDualProps p = CbcMsTankShot.props();
        if (p == null) return false;
        FireControlSolution s = FireControlSolver.solveCbc(muzzle, Vec3.ZERO, aim, targetVel, p.vel(), p.gravity(), p.drag(), p.quadratic(), MAX_TICKS);
        // Out of the shot's reach: still fire straight at it (it falls short, as a real round would).
        Vec3 dir = s.ok() ? FireControlSolver.aimDirection(s.yawDeg(), s.pitchDeg()) : aim.subtract(muzzle).normalize();
        int life = s.ok() ? (int) Math.ceil(s.timeOfFlight() * 20) + 40 : MAX_TICKS;
        return CbcMsTankShot.fire(l, muzzle, dir, p, Math.min(MAX_TICKS, life), source);
    }
}
