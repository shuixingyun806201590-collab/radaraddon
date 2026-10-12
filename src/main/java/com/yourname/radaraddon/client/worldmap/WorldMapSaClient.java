package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.network.WorldMapSaPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.yourname.radaraddon.network.WorldMapSaMun;

/**
 * 客户端：IFF 友军集合 + 本舰弹药轨迹，给所有 GPS 世界图用。
 */
public final class WorldMapSaClient {

    private static final int TRAIL_MAX = 56;
    private static final int STALE_TICKS = 40;

    private static final Set<Long> FRIENDS = new HashSet<>();
    private static final Map<UUID, WorldMapSaTrack> TRACKS = new HashMap<>();
    private static long lastGameTick;

    private WorldMapSaClient() {}

    public static void clear() {
        FRIENDS.clear();
        TRACKS.clear();
    }

    public static void accept(WorldMapSaPacket pkt) {
        FRIENDS.clear();
        if (pkt.friends != null) {
            for (long id : pkt.friends) {
                if (id > 0) FRIENDS.add(id);
            }
        }
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level != null ? mc.level.getGameTime() : lastGameTick;
        lastGameTick = now;
        Set<UUID> live = new HashSet<>();
        if (pkt.muns != null) {
            for (WorldMapSaMun m : pkt.muns) {
                if (m == null || m.id() == null) continue;
                live.add(m.id());
                WorldMapSaTrack t = TRACKS.computeIfAbsent(m.id(), k -> new WorldMapSaTrack());
                t.type = m.type();
                t.vx = m.vx();
                t.vz = m.vz();
                t.lastTick = now;
                if (t.pts.isEmpty() || dist2(t.pts.peekLast(), m.x(), m.z()) > 4.0) {
                    t.pts.addLast(new Vec3(m.x(), m.y(), m.z()));
                    while (t.pts.size() > TRAIL_MAX) t.pts.removeFirst();
                } else {
                    t.pts.removeLast();
                    t.pts.addLast(new Vec3(m.x(), m.y(), m.z()));
                }
            }
        }
        Iterator<Map.Entry<UUID, WorldMapSaTrack>> it = TRACKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, WorldMapSaTrack> e = it.next();
            if (!live.contains(e.getKey()) && now - e.getValue().lastTick > STALE_TICKS) {
                it.remove();
            }
        }
    }

    public static boolean isFriend(long shipId) {
        if (shipId <= 0) return false;
        if (FRIENDS.contains(shipId)) return true;
        return feedFriend(shipId);
    }

    private static boolean feedFriend(long shipId) {
        return SensorFeedCache.isIffFriend(shipId);
    }

    public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        if (TRACKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        g.enableScissor(x, y, x + w, y + h);
        try {
            for (WorldMapSaTrack t : TRACKS.values()) {
                drawTrack(g, font, x, y, w, h, view, t);
            }
        } finally {
            g.disableScissor();
        }
    }

    private static void drawTrack(GuiGraphics g, Font font, int x, int y, int w, int h,
                                  WorldMapView view, WorldMapSaTrack t) {
        if (t.pts.isEmpty()) return;
        int n = t.pts.size();
        int prevX = Integer.MIN_VALUE, prevY = 0;
        int i = 0;
        for (Vec3 p : t.pts) {
            int[] s = view.worldToScreen(p.x, p.z, x, y, w, h);
            float a = 0.18f + 0.82f * (i / (float) Math.max(1, n - 1));
            int col = withAlpha(RadarWorkstationUi.MIL_AMBER, a);
            if (prevX != Integer.MIN_VALUE) {
                line(g, prevX, prevY, s[0], s[1], col);
            }
            prevX = s[0];
            prevY = s[1];
            i++;
        }
        Vec3 head = t.pts.peekLast();
        int[] s = view.worldToScreen(head.x, head.z, x, y, w, h);
        int col = RadarWorkstationUi.MIL_AMBER;
        g.fill(s[0] - 2, s[1] - 2, s[0] + 3, s[1] + 3, col);
        double sp = Math.hypot(t.vx, t.vz);
        if (sp > 0.02) {
            double lead = Mth.clamp(sp * 20.0 * 2.2, 18.0, 140.0);
            int[] e = view.worldToScreen(head.x + (t.vx / sp) * lead, head.z + (t.vz / sp) * lead, x, y, w, h);
            line(g, s[0], s[1], e[0], e[1], col);
        }
        int spd = (int) Math.round(sp * 20.0);
        String lab = WorldMapSaPacket.typeLabel(t.type) + "  " + spd + "m/s";
        g.drawString(font, lab, s[0] + 6, s[1] - 10, col, false);
        g.drawString(font, "OWN", s[0] + 6, s[1] + 1, RadarWorkstationUi.MIL_PHOS, false);
    }

    private static double dist2(Vec3 a, float x, float z) {
        if (a == null) return 1e9;
        double dx = a.x - x, dz = a.z - z;
        return dx * dx + dz * dz;
    }

    private static int withAlpha(int argb, float a) {
        int aa = Mth.clamp((int) (a * 255f), 24, 255);
        return (aa << 24) | (argb & 0x00FFFFFF);
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        int n = 0;
        while (n++ < 320) {
            g.fill(x, y, x + 1, y + 1, col);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

}
