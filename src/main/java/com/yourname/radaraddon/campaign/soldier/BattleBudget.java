package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.network.SiegeFxPacket.*;

/** Per viewer, including overlapping sieges. Save two of six shot slots for machine guns. */
final class BattleBudget {
    private long tick = -1, voice, whistle, bed, trench;

    boolean trench(long now) {
        // A city signal must not consume the next command from an actual departing platoon.
        if (now < trench) return false;
        whistle = trench = now + 300;
        return true;
    }
    private int shots, distant;

    boolean allow(long now, int type, int flags) {
        return allow(now,type,flags,false);
    }

    boolean allow(long now,int type,int flags,boolean far) {
        switch (type) {
            case DUST: case SHOT:
                if (tick != now) { tick = now; shots = distant = 0; }
                if (shots >= ((flags & MG) != 0 ? 6 : 4)) return false;
                if(far && distant>=2)return false;
                if(far)distant++;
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
            default: return false;
        }
    }
}
