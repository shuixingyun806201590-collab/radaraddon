package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ShipYardPreviewPacket;
import com.yourname.radaraddon.shipyard.ShipYardPreviewData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 船坞/回收站按需预览缓存（列表快照只带 meta）。 */
public final class ShipYardPreviewClient {

    private static final Map<UUID, ShipYardPreviewData> CACHE = new HashMap<>();
    private static final Set<UUID> PENDING = new HashSet<>();

    private ShipYardPreviewClient() {}

    public static void apply(ShipYardPreviewPacket pkt) {
        if (pkt == null || pkt.storageId == null) return;
        PENDING.remove(pkt.storageId);
        if (pkt.data != null) CACHE.put(pkt.storageId, pkt.data);
    }

    public static ShipYardPreviewData get(UUID id) {
        return id == null ? null : CACHE.get(id);
    }

    public static void requestIfBlank(UUID id, byte[] topRgb) {
        if (id == null) return;
        if (id.getMostSignificantBits() == 0 && id.getLeastSignificantBits() == 0) return;
        if (CACHE.containsKey(id) || PENDING.contains(id)) return;
        if (!ShipYardPreviewData.isBlankRgb(topRgb)) return;
        PENDING.add(id);
        RadarAddonNetwork.INSTANCE.sendToServer(ShipYardPreviewPacket.request(id));
    }

    public static Pack peek(UUID id, byte[] top, byte[] side, byte[] front, byte[] back,
                            byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                            byte[] notes) {
        ShipYardPreviewData d = get(id);
        if (d == null) {
            return new Pack(top, side, front, back, topElev, sideElev, topLayer, sideLayer, notes);
        }
        return new Pack(d.top, d.side, d.front, d.back, d.topElev, d.sideElev, d.topLayer, d.sideLayer, d.notes);
    }

    public static Pack resolve(UUID id, byte[] top, byte[] side, byte[] front, byte[] back,
                               byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                               byte[] notes) {
        requestIfBlank(id, top);
        return peek(id, top, side, front, back, topElev, sideElev, topLayer, sideLayer, notes);
    }

    public record Pack(byte[] top, byte[] side, byte[] front, byte[] back,
                       byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                       byte[] notes) {}
}
