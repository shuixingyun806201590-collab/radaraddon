package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadSerial;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.io.IOException;

/**
 * RD-1 road networks, one graph per control zone, in their own SavedData file {@code radaraddon_campaign_roads} (the campaign's
 * schema-1 file is untouched). Keys: schema, zone<i> (byte blob, RoadSerial), build<i> (construction switch, default on).
 * An unreadable blob is kept verbatim under raw<i> and re-planned, never dropped.
 */
public final class CampaignRoadData extends SavedData {
    static final int ZONES = 4;
    final RoadGraph[] graphs = new RoadGraph[ZONES];
    final boolean[] build = {true, true, true, true};
    private final byte[][] raw = new byte[ZONES][];
    /** Last job summary per zone for /campaign roads status (not saved). */
    final String[] lastRun = {"", "", "", ""};

    public static CampaignRoadData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(CampaignRoadData::load, CampaignRoadData::new, "radaraddon_campaign_roads");
    }

    @Override public CompoundTag save(CompoundTag t) {
        t.putInt("schema", 1);
        for (int i = 0; i < ZONES; i++) {
            if (graphs[i] != null) {
                t.putByteArray("zone" + i, RoadSerial.toBytes(graphs[i]));
                int[] arc = RoadSerial.arcEdges(graphs[i]);   // RD-13: added key; absent = no edge so (saves before 11-09)
                if (arc.length > 0) t.putIntArray("arc" + i, arc);
            }
            else if (raw[i] != null) t.putByteArray("raw" + i, raw[i]);
            t.putBoolean("build" + i, build[i]);
        }
        return t;
    }

    static CampaignRoadData load(CompoundTag t) {
        CampaignRoadData d = new CampaignRoadData();
        for (int i = 0; i < ZONES; i++) {
            if (t.contains("build" + i)) d.build[i] = t.getBoolean("build" + i);
            if (t.contains("raw" + i)) d.raw[i] = t.getByteArray("raw" + i);
            if (!t.contains("zone" + i)) continue;
            byte[] b = t.getByteArray("zone" + i);
            try { d.graphs[i] = RoadSerial.fromBytes(b); if (t.contains("arc" + i)) RoadSerial.arcEdges(d.graphs[i], t.getIntArray("arc" + i)); }
            catch (IOException | RuntimeException bad) { d.raw[i] = b; RadarAddonMod.LOGGER.warn("Campaign road graph of zone {} unreadable ({}); kept raw, will re-plan", i, bad.toString()); }
        }
        return d;
    }

    void put(int zone, RoadGraph g) {
        graphs[zone] = g;
        raw[zone] = null;
        setDirty();
    }
}
