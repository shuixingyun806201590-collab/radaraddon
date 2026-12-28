package com.yourname.radaraddon.limb;

import net.minecraft.server.level.ServerLevel;

/** Read only. Native HMG increments this counter only on a new shot and belt debit. */
public final class BionicGunsTest {
    public static boolean locked(ServerLevel level,long id,long target) {
        return target>0 && (StalkerUnit.lockedHull(id)==target || StalkerUnit.authorizedHull(level,id,target));
    }
    public static int shots(long id,long target) {
        return StalkerUnit.hullShots(id,target);
    }
}
