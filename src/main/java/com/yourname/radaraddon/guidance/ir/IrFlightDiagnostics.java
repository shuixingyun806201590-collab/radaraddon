package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** At most thirteen DEBUG samples per AI/MANPADS flight; no synchronous file writes or extra scene scans. */
public final class IrFlightDiagnostics {
    private IrFlightDiagnostics() {}
    public static void sample(Entity missile, IrSeekerState seeker, Vec3 velocity) {
        if (!RadarAddonMod.LOGGER.isDebugEnabled() || missile.tickCount > 200 || (missile.tickCount > 5 && missile.tickCount % 20 != 0)) return;
        var tag = missile.getPersistentData();
        if (!tag.getBoolean("ai_controlled") && !tag.getBoolean("radaraddon_manpads")) return;
        RadarAddonMod.LOGGER.debug("[ir-flight] id={} age={} state={} lock={} heatKey={} cueShip={} range={} speed={} errorDeg={}",
                missile.getUUID(), missile.tickCount, seeker.outcome, seeker.locked, seeker.key,
                tag.getLong(IrSeekerFlight.NBT_CUE_SHIP), Math.round(seeker.aimRange),
                Math.round(velocity.length() * 20), Math.round(IrSeekerLogic.angleDeg(velocity, seeker.aimDir)));
    }
}
