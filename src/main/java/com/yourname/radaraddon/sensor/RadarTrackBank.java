package com.yourname.radaraddon.sensor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared TWS coast / STT high-rate lock. Positions stay on RCS-weighted centroids. */
public final class RadarTrackBank {
    public static final int TWS_COAST = 80;
    public static final int STT_COAST = 12;

    private final Map<Long, RadarTrack> tracks = new LinkedHashMap<>();
    private long sttId;

    public void update(RadarFrame frame, int nowTick, RadarQueryMode mode) {
        if (frame == null) return;
        boolean stt = mode == RadarQueryMode.STT || mode == RadarQueryMode.PITBULL;
        int coastMax = stt ? STT_COAST : TWS_COAST;
        for (RadarSpan s : frame.spans) {
            RadarTrack t = tracks.get(s.shipId);
            if (t == null) {
                tracks.put(s.shipId, new RadarTrack(s.shipId, s.cx, s.cy, s.cz, s.vx, s.vy, s.vz, s.snr, nowTick, mode));
            } else {
                t.x = s.cx;
                t.y = s.cy;
                t.z = s.cz;
                t.vx = s.vx;
                t.vy = s.vy;
                t.vz = s.vz;
                t.snr = s.snr;
                t.lastTick = nowTick;
                t.coastAge = 0;
                t.mode = mode;
            }
        }
        Iterator<Map.Entry<Long, RadarTrack>> it = tracks.entrySet().iterator();
        while (it.hasNext()) {
            RadarTrack t = it.next().getValue();
            if (nowTick == t.lastTick) continue;
            t.coastAge = nowTick - t.lastTick;
            t.x += t.vx * (1.0 / 20.0);
            t.y += t.vy * (1.0 / 20.0);
            t.z += t.vz * (1.0 / 20.0);
            if (t.coastAge > coastMax) {
                it.remove();
            } else if (stt && sttId != 0 && t.shipId != sttId) {
                it.remove();
            }
        }
    }

    public void setStt(long id) {
        this.sttId = id;
        if (id == 0) return;
        tracks.keySet().removeIf(k -> k != id);
    }

    public RadarTrack get(long id) {
        return tracks.get(id);
    }

    public List<RadarTrack> all() {
        return new ArrayList<>(tracks.values());
    }

    public void clear() {
        tracks.clear();
        sttId = 0;
    }
}
