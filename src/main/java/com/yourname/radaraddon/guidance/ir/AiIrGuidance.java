package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.guidance.aam.DecoySim;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** User 11-05: virtual AI FOX2 uses its designated target, not the player's thermal acquisition simulation.
 * Only explicitly stamped AI rounds opt in. Existing steering, physical limits, fuze and IRCM remain shared.
 */
public final class AiIrGuidance {
    public static final String TARGET = "radaraddon_ai_ir_target";
    private AiIrGuidance() {}

    public static void arm(Entity missile, long target) {
        if (missile == null || target <= 0 || !missile.getPersistentData().getBoolean("ai_controlled")
                || AamKind.fromEntity(missile) != AamKind.IR_FOX2) return;
        IrSeekerFlight.cue(missile, target);
        missile.getPersistentData().remove(IrSeekerFlight.NBT_SEARCH_ONLY);
        missile.getPersistentData().putLong(TARGET, target);
    }

    public static boolean owns(Entity missile) {
        return missile != null && missile.getPersistentData().getBoolean("ai_controlled")
                && missile.getPersistentData().getLong(TARGET) > 0 && AamKind.fromEntity(missile) == AamKind.IR_FOX2;
    }

    public static IrSeekerStep sample(ServerLevel level, Entity missile, Vec3 pos, IrSeekerState state, IrSeekerSpec spec) {
        if (!owns(missile) || !VsPhysics.isLiveLevel(level)) return lost(state);
        // Once pulled onto a flare, follow that same cloud until it burns out. Do not snap back to the aircraft.
        if (CountermeasureCloud.isCommitted(missile)) {
            DecoySim flare = CountermeasureCloud.committedSim(level, missile);
            return active(flare) ? track(state, pos, flare(flare)) : lost(state);
        }
        long target = missile.getPersistentData().getLong(TARGET), own = BreadMissileVsSafety.launchShipId(missile);
        if (target == own || own != 0 && IffRegistry.isFriend(level, own, target)) return lost(state);
        var ship = VsShipCache.get(level, target);
        if (ship.isEmpty()) return lost(state);
        var hull = ship.get();
        Vec3 to = hull.pos().subtract(pos);
        if (to.lengthSqr() < 1e-8) return lost(state);
        // Fixed game contrast for countermeasures only. Cold engines, sunlight and capture warmup never block AI tracking.
        double best = IrSignature.apparent(IrSignature.JET, to.length());
        DecoySim chosen = null;
        for (DecoySim decoy : DecoyCloudIndex.query(level, pos, spec.range, CountermeasureCloud.TYPE_FLARE)) {
            if (!active(decoy) || own != 0 && decoy.launchShip == own) continue;
            Vec3 bearing = decoy.pos().subtract(pos);
            if (IrSeekerLogic.angleDeg(to, bearing) > spec.searchHalfDeg) continue;
            double score = IrSignature.apparent(IrSignature.flare(decoy.age), bearing.length()) * (1 - spec.ccm);
            if (score > best) { best = score; chosen = decoy; }
        }
        if (chosen != null) {
            CountermeasureCloud.commit(missile, chosen.id());
            return track(state, pos, flare(chosen));
        }
        IrHeatSource designated = new IrHeatSource(IrHeatSource.SHIP, "ship:" + target, hull.pos(), hull.vel(), best);
        designated.shipId = target;
        return track(state, pos, designated);
    }

    private static boolean active(DecoySim flare) {
        return flare != null && flare.alive() && IrSignature.flare(flare.age) > 0;
    }
    private static IrHeatSource flare(DecoySim flare) {
        return new IrHeatSource(IrHeatSource.FLARE, "flare:" + flare.id(), flare.pos(), flare.vel().scale(20), 1);
    }
    private static IrSeekerStep track(IrSeekerState state, Vec3 pos, IrHeatSource source) {
        Vec3 to = source.pos.subtract(pos);
        state.axis = to.normalize(); state.locked = true; state.key = source.key; state.lostTicks = 0;
        return new IrSeekerStep(IrSeekerStep.TRACK, state.axis, to.length(), source.vel, source);
    }
    private static IrSeekerStep lost(IrSeekerState state) {
        state.locked = false; state.key = "";
        return new IrSeekerStep(IrSeekerStep.LOST, state.axis, 0, Vec3.ZERO, null);
    }
}
