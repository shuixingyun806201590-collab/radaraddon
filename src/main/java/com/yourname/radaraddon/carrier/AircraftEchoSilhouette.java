package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.vs2.ShipEchoProjector;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 幽灵机火控回波：预烘焙战斗机占用图（64×48），近似 IA 机身侧影/俯视。
 * 不做运行时 BBModel 体素（贵且客户端-only）；按 modelId 变体略区分。
 */
public final class AircraftEchoSilhouette {

    private static final Map<String, ShipEchoProjector.EchoMap> CACHE = new ConcurrentHashMap<>();

    private AircraftEchoSilhouette() {}

    public static ShipEchoProjector.EchoMap forModel(ResourceLocation modelId) {
        String key = modelId != null ? modelId.toString() : "default";
        return CACHE.computeIfAbsent(key, AircraftEchoSilhouette::bake);
    }

    /** 写入 ShipEchoProjector 缓存，供 TrackingDataPacket 读取 */
    public static void ensureProjected(long ghostRadarId, ResourceLocation modelId) {
        ShipEchoProjector.EchoMap map = forModel(modelId);
        ShipEchoProjector.putSynthetic(ghostRadarId, map.side(), map.top(), map.dx(), map.dy(), map.dz());
    }

    private static ShipEchoProjector.EchoMap bake(String modelKey) {
        int gw = ShipEchoProjector.GRID_W;
        int gh = ShipEchoProjector.GRID_H;
        byte[] side = new byte[ShipEchoProjector.BYTE_LEN];
        byte[] top = new byte[ShipEchoProjector.BYTE_LEN];

        boolean bomber = modelKey.contains("sbd") || modelKey.contains("ju87")
                || modelKey.contains("il2") || modelKey.contains("d4y");
        // 侧视：机身椭圆 + 机翼薄条 + 垂尾
        int bodyCx = gw / 2;
        int bodyCy = gh / 2 + 2;
        int bodyRx = bomber ? 22 : 18;
        int bodyRy = bomber ? 7 : 5;
        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                double nx = (c - bodyCx) / (double) bodyRx;
                double ny = (r - bodyCy) / (double) bodyRy;
                if (nx * nx + ny * ny <= 1.0) set(side, c, r, gw);

                // 机翼（侧视成细条，中部）
                if (Math.abs(r - bodyCy) <= 1 && Math.abs(c - bodyCx) < bodyRx - 2) {
                    set(side, c, r, gw);
                }
                // 垂尾
                if (c < bodyCx - bodyRx + 4 && c > bodyCx - bodyRx - 2
                        && r >= bodyCy - bodyRy && r <= bodyCy + 8) {
                    set(side, c, r, gw);
                }
                // 螺旋桨盘
                if (c > bodyCx + bodyRx - 3 && Math.abs(r - bodyCy) <= 3) {
                    set(side, c, r, gw);
                }
            }
        }

        // 俯视：细长机身 + 翼展
        int topCx = gw / 2;
        int topCy = gh / 2;
        int fuseLen = bomber ? 24 : 20;
        int wingSpan = bomber ? 28 : 26;
        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                // 机身
                if (Math.abs(r - topCy) <= 2 && Math.abs(c - topCx) < fuseLen / 2) {
                    set(top, c, r, gw);
                }
                // 主翼
                if (Math.abs(c - topCx - 2) <= 3 && Math.abs(r - topCy) < wingSpan / 2) {
                    set(top, c, r, gw);
                }
                // 水平尾翼
                if (c < topCx - fuseLen / 2 + 5 && Math.abs(r - topCy) <= 6
                        && Math.abs(c - (topCx - fuseLen / 2 + 2)) <= 2) {
                    set(top, c, r, gw);
                }
            }
        }

        double dx = bomber ? 14 : 10;
        double dy = bomber ? 4 : 3;
        double dz = bomber ? 18 : 12;
        return new ShipEchoProjector.EchoMap(
                0, modelKey.hashCode(), side, top, true, 1f, dx, dy, dz);
    }

    private static void set(byte[] bits, int col, int row, int gw) {
        if (col < 0 || row < 0 || col >= gw || row >= ShipEchoProjector.GRID_H) return;
        int idx = row * gw + col;
        bits[idx >> 3] |= (byte) (1 << (idx & 7));
    }
}
