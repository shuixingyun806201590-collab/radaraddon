package com.yourname.radaraddon.campaign;

import static com.yourname.radaraddon.campaign.CampaignAssemblyWindow.*;

/** Offline check, no game or VS initialization. */
public final class CampaignAssemblyChecks {
    public static void main(String[] args) {
        for (long clock : new long[]{0, 1, 1L << 32}) {
            long until = -1;
            for (int i = 0; i < MAX_WAIT; i++) {
                if (!mayWait(clock + i, until, false)) throw new AssertionError("early fallback");
                if (mayWait(clock + i, until, true)) throw new AssertionError("split formation");
                until = deadline(clock + i, until);
                if (until != clock + MAX_WAIT) throw new AssertionError("pool churn");
            }
            if (mayWait(until, until, false) || mayWait(until + 20, until, false))
                throw new AssertionError("unbounded wait");
        }
        System.out.println("PASS assembly readiness deadline, pool churn and immediate formation mates");
    }
}
