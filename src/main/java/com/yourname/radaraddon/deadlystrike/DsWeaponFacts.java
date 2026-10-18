package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.*;
import net.minecraft.server.level.ServerLevel;

/** A lower bound from observed physical stock; unknown stock never supplies unlimited rounds. */
public final class DsWeaponFacts {
    private DsWeaponFacts() {}

    public static boolean laserReady(ServerLevel level, long host, long target) {
        for (DsWeaponSlot slot : DsLoadoutScan.of(level, host).slots) {
            if (!slot.loaded || !matches(slot, DsActionKind.PGM_RELEASE, DsGuidanceHint.LASER)) continue;
            if (com.yourname.radaraddon.eo.OpticalAiLaunches.requestLaser(level, slot.pos,
                    com.yourname.radaraddon.eo.OpticalWeaponService.rackOrigin(level, slot.pos),
                    com.yourname.radaraddon.eo.OpticalWeaponService.rackDirection(level, slot.pos), host, target) != null) return true;
        }
        return false;
    }

    public static boolean matches(DsWeaponSlot slot, DsActionKind action, DsGuidanceHint hint) {
        if (slot == null) return false;
        if (action != DsActionKind.PGM_RELEASE) return DsSurfaceDriver.match(action, slot);
        if (hint == DsGuidanceHint.GPS) return slot.rackKind == 4 || slot.rackKind == 6 || slot.rackKind == 30;
        if (hint == DsGuidanceHint.LASER) return slot.rackKind == 3 || slot.rackKind == 4 || slot.rackKind == 6 || slot.rackKind == 30;
        return false;
    }

    public static DsWeaponStock stock(ServerLevel level, long host, DsActionKind action, DsGuidanceHint hint) {
        int count = 0; boolean present = false, unknown = false;
        for (DsWeaponSlot slot : DsLoadoutScan.of(level, host).slots) {
            if (!matches(slot, action, hint)) continue;
            present = true;
            if (slot.ammunition < 0) unknown = true;
            else if (slot.loaded) count += slot.ammunition;
        }
        return new DsWeaponStock(action.name(), "PHYSICAL_MOUNT", present, false,
                count > 0 ? count : unknown ? -1 : 0,
                DsFireGate.cooling(level, host, DsPolicyStore.policy(host)) ? 1 : 0);
    }
}
