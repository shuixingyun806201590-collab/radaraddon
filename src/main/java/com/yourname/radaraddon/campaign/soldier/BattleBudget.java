package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** Per viewer, including overlapping sieges. Save two of six shot slots for machine guns. */
final class BattleBudget {
    private long tick = -1, voice, whistle, bed, shell;
    private int shots;

    boolean allow(long now, int type, int flags) {
        switch (type) {
            case DUST: case SHOT:
                if (tick != now) { tick = now; shots = 0; }
                if (shots >= ((flags & MG) != 0 ? 6 : 4)) return false;
                shots++;
                return true;
            case VOICE:
                if (now < voice) return false;
                voice = now + 8;
                return true;
            case WHISTLE:
                if (now < whistle) return false;
                whistle = now + 260;
                return true;
            case BED:
                if (now < bed) return false;
                bed = now + 18;
                return true;
            case MORTAR: case DISTANT:
                if (now < shell) return false;
                shell = now + 18;
                return true;
            default: return false;
        }
    }
}
