package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.fleet.FleetRound;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/** Game boundary for {@link EcsThreatClassifier}: entity facts only, no target_ship lookup. */
public final class EcsThreatProbes {
    private EcsThreatProbes() {}

    public static EcsThreatProbe of(Entity e, boolean friendly) {
        if (e == null) return EcsThreatProbe.entity("", "", null, false, friendly, false, false);
        var key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        String path = key == null ? "" : key.getPath().toLowerCase(Locale.ROOT);
        FleetRound round = FleetRound.of(e);
        return EcsThreatProbe.entity(path, e.getClass().getSimpleName().toLowerCase(Locale.ROOT),
                round == null ? null : round.name(),
                ApsInterceptorGuidance.isInterceptor(e), friendly,
                ApsInterceptorGuidance.isBallisticThreat(e), FireControlShellTrace.isCiwsCannonShell(e));
    }

    public static EcsThreatVerdict classify(Entity e, boolean friendly) {
        return EcsThreatClassifier.classify(of(e, friendly));
    }
}
