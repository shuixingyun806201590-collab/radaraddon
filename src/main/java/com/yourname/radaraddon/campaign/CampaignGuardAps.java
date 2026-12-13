package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;

/** The four-round budget belongs to the campaign identity, including while its physical hull is virtualized. */
public final class CampaignGuardAps {
    private CampaignGuardAps() {}

    /** Called only after the AI lease has certified the exact launcher and parent ship; also after each spent round. */
    public static void reconcile(ServerLevel level, long shipId, BreadApsBlockEntity launcher) {
        if (launcher == null || !launcher.sealedMagazine()) return;
        reconcile(level, shipId);
    }

    /** The controller calls this again after observing its complete current magazine, before the tick can virtualize it. */
    public static void reconcile(ServerLevel level, long shipId) {
        if (level == null || shipId <= 0 || !VsPhysics.isLiveLevel(level)
                || !level.getServer().isSameThread()) return;
        CampaignSavedData data = CampaignSavedData.get(level);
        CampaignUnit unit = data.byShip(shipId);
        if (unit == null || !unit.live() || !unit.alive()
                || !("radaraddon:n90m".equals(unit.blueprint) || "radaraddon:z90m".equals(unit.blueprint))) return;
        int observed = GroundGuardCombat.apsRemaining(level, shipId);
        if (observed < 0) return; // A not-yet-initialized core is not an empty magazine.
        int before = unit.guardApsRemaining;
        int retained = unit.keepGuardApsBudget(observed);
        GroundGuardCombat.capApsRemaining(level, shipId, retained);
        if (before != retained) data.setDirty();
    }

    /** Final checkpoint before an existing campaign identity drops/replaces its physical representation. */
    static void capture(ServerLevel level, CampaignSavedData data, CampaignUnit unit, long shipId) {
        if (unit == null || shipId <= 0
                || !("radaraddon:n90m".equals(unit.blueprint) || "radaraddon:z90m".equals(unit.blueprint))) return;
        int remaining = GroundGuardCombat.apsRemaining(level, shipId);
        if (remaining < 0) return;
        int before = unit.guardApsRemaining;
        if (before != unit.keepGuardApsBudget(remaining)) data.setDirty();
    }
}
