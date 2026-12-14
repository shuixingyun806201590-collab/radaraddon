package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.AirborneScanWire;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.radar.AirborneScanSchedule;

/** HUD and antenna share the same fractional game clock, including interleaved dwells. */
public final class AirborneBeam {
    private AirborneBeam() {}

    public static float[] sample(AirborneScanWire w, double tick) {
        int dwellTicks = AirborneRadarProfile.fromId(w.profileId).dwellTicks;
        double beamTick = tick + w.stagger;
        if (w.interleaved && !w.following) beamTick = AirborneScanSchedule.searchTick(beamTick, dwellTicks);
        return AirborneScanRaster.beamAt(beamTick, w.volAzHalf, w.volElHalf, dwellTicks);
    }
}
