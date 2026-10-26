package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.linecharge.LineChargeBlastPacket;
import com.yourname.radaraddon.linecharge.LineChargeSyncPacket;

/** Reached only through SafeClientDispatch (reflection), so packet classes hold no client references. */
public final class LineChargeClientHooks {
    private LineChargeClientHooks(){}
    public static void sync(LineChargeSyncPacket m){LineChargeClientLines.sync(m);}
    public static void blast(LineChargeBlastPacket m){LineChargeClientLines.blast(m);}
}
