package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.munition.runtime.MunitionContact;
import com.yourname.radaraddon.munition.runtime.MunitionContactDecision;
import com.yourname.radaraddon.munition.runtime.MunitionContactState;
import com.yourname.radaraddon.munition.runtime.MunitionPenetrationAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * HE commits the original warhead. AP uses the shared penetration adapter and must not call the
 * old penetrator tick or nudge. Cluster release is {@link OrdinanceSubmunitionHook}; this batch
 * does not enable it.
 */
public final class OrdinanceContact {
    private OrdinanceContact() {}

    public static MunitionContactDecision commit(ServerLevel level, Entity representation,
                                                 MunitionContact contact, MunitionContactState state) {
        if (representation instanceof OrdinanceMissileEntity missile
                && OrdinanceAssembly.armorPiercing(missile.layout())) {
            return MunitionPenetrationAdapter.commit(level, representation, contact, state);
        }
        return MunitionContactDecision.DETONATE;
    }
}
