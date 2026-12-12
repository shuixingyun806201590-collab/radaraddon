package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat;

/** Executes the real pool-reset production method, with instrumented project boundaries. */
public final class PoolResetChecks {
    public static void main(String[] ignored) {
        GroundShipReset.pooled(0);
        GroundShipReset.pooled(-7);
        if (GroundIfvCombat.calls != 0) throw new AssertionError("non-ship reset reached combat");
        GroundShipReset.pooled(73);
        if (GroundIfvCombat.calls != 1 || GroundIfvCombat.last != 73) {
            throw new AssertionError("IFV controller was not forgotten when its ship returned to TAOV pool");
        }
        GroundShipReset.pooled(73);
        if (GroundIfvCombat.calls != 2) throw new AssertionError("reused pooled hull lost reset hook");
        System.out.println("{\"suite\":\"production-pool-reset-hook\",\"checks\":3,\"status\":\"PASS\"}");
    }
}
