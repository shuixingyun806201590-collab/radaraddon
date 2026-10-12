package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.worldmap.WorldMapCoords;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapTile;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.display.TacOsStratOrder;
import com.yourname.radaraddon.display.TacOsStratShip;
import com.yourname.radaraddon.display.TacOsStratSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * TAC-OS GPS 战略桌：原色地形 + GPS 同款平面船体。
 */
public final class TacOsStratPainter {

    public static final int HIT_NONE = 0;
    public static final int HIT_PLUS = 1;
    public static final int HIT_MINUS = 2;
    public static final int HIT_CTR = 3;
    public static final int HIT_MAP = 4;

    /** 工具条高度（像素）。地图从 y+TOOL_H 起。 */
    public static final int TOOL_H = 12;

    private static final int PHOS = 0xFF3CFF9A;
    private static final int PHOS_DIM = 0xAA2A8858;
    private static final int OWN = 0xFFE8FFE0;
    private static final int SEA = 0xFF0A1820;

    private TacOsStratPainter() {}

    public static void paint(PixelCanvas c, int x, int y, int x1, int y1,
                             WorldMapView view, @Nullable TacOsStratSnap snap, long selected) {
        int w = Math.max(8, x1 - x);
        int h = Math.max(8, y1 - y);
        c.fill(x, y, x1, y1, 0xFF06140E);
        paintTools(c, x, y, w, view);
        int mapY = y + TOOL_H;
        int mapH = Math.max(8, y1 - mapY);
        paintMap(c, x, mapY, w, mapH, view);
        paintOrders(c, x, mapY, w, mapH, view, snap);
        paintShips(c, x, mapY, w, mapH, view, snap, selected);
        if (snap != null && snap.iffCode > 0) {
            PpiText.drawTiny(c, "IFF " + snap.iffCode, x + 2, y1 - 8, PHOS_DIM);
        } else {
            PpiText.drawTiny(c, "NO IFF", x + 2, y1 - 8, 0xFFFF8866);
        }
        int n = snap != null && snap.ships != null ? snap.ships.size() : 0;
        PpiText.drawTiny(c, n + " UNIT", x1 - 40, y1 - 8, PHOS_DIM);
        PpiText.drawTiny(c, "SCRL", x1 - 40, y + 2, 0xFF6A8878);
    }

    private static void paintTools(PixelCanvas c, int x, int y, int w, WorldMapView view) {
        c.fill(x, y, x + w, y + TOOL_H, 0xFF0C1C14);
        btn(c, x + 2, y + 1, 16, 10, "+");
        btn(c, x + 20, y + 1, 16, 10, "-");
        btn(c, x + 38, y + 1, 22, 10, "CTR");
        String z = "x" + (view.pxPerBlock >= 1.0
                ? String.format("%.1f", view.pxPerBlock)
                : String.format("%.2f", view.pxPerBlock));
        PpiText.drawTiny(c, z, x + 64, y + 3, 0xFFB8FFE0);
        PpiText.drawTiny(c, "GPS BOARD", x + 96, y + 3, 0xFF6A8878);
    }

    private static void btn(PixelCanvas c, int x, int y, int bw, int bh, String lab) {
        c.fill(x, y, x + bw, y + bh, 0xFF163C28);
        c.hLine(x, x + bw - 1, y, PHOS);
        c.hLine(x, x + bw - 1, y + bh - 1, PHOS_DIM);
        c.vLine(x, y, y + bh - 1, PHOS);
        c.vLine(x + bw - 1, y, y + bh - 1, PHOS_DIM);
        PpiText.drawTiny(c, lab, x + 4, y + 2, PHOS);
    }

    public static int hitChrome(int px, int py, int bx, int by) {
        if (py < by || py >= by + TOOL_H) return HIT_NONE;
        if (px >= bx + 2 && px < bx + 18) return HIT_PLUS;
        if (px >= bx + 20 && px < bx + 36) return HIT_MINUS;
        if (px >= bx + 38 && px < bx + 60) return HIT_CTR;
        return HIT_NONE;
    }

    public static boolean inMap(int px, int py, int bx, int by, int bw, int bh) {
        return px >= bx && px < bx + bw && py >= by + TOOL_H && py < by + bh;
    }

    @Nullable
    public static Vec3 mapWorld(WorldMapView view, int px, int py, int bx, int by, int bw, int bh) {
        return view.screenToWorld(px, py, bx, by + TOOL_H, bw, Math.max(8, bh - TOOL_H));
    }

    public static long pickShip(@Nullable TacOsStratSnap snap, WorldMapView view,
                                int px, int py, int bx, int by, int bw, int bh) {
        if (snap == null || snap.ships == null) return 0L;
        int mapY = by + TOOL_H;
        int mapH = Math.max(8, bh - TOOL_H);
        long best = 0L;
        double bestD = 16.0;
        for (TacOsStratShip s : snap.ships) {
            if (s == null) continue;
            int[] p = view.worldToScreen(s.x, s.z, bx, mapY, bw, mapH);
            double d = Math.hypot(p[0] - px, p[1] - py);
            double r = Mth.clamp(s.span * view.pxPerBlock * 0.45, 8.0, 22.0);
            if (d <= r && d < bestD) {
                bestD = d;
                best = s.id;
            }
        }
        return best;
    }

    public static long pickOrderDest(@Nullable TacOsStratSnap snap, WorldMapView view,
                                     int px, int py, int bx, int by, int bw, int bh) {
        if (snap == null || snap.orders == null) return 0L;
        int mapY = by + TOOL_H;
        int mapH = Math.max(8, bh - TOOL_H);
        for (TacOsStratOrder o : snap.orders) {
            if (o == null) continue;
            int[] p = view.worldToScreen(o.destX + 0.5, o.destZ + 0.5, bx, mapY, bw, mapH);
            if (Math.hypot(p[0] - px, p[1] - py) <= 6) return o.shipId;
        }
        return 0L;
    }

    private static int[] mapCache = new int[1];
    private static int cacheW;
    private static int cacheH;
    private static long cacheKey = Long.MIN_VALUE;

    private static void paintMap(PixelCanvas c, int x, int y, int w, int h, WorldMapView view) {
        WorldMapEngine.INSTANCE.mapOpen = true;
        WorldMapEngine.INSTANCE.noteView(view, w, h);
        long key = viewKey(view, w, h);
        if (mapCache.length < w * h) mapCache = new int[w * h];
        if (key != cacheKey || cacheW != w || cacheH != h) {
            int lod = view.chooseLod();
            int i = 0;
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    double wx = view.camX + (px - w * 0.5) / view.pxPerBlock;
                    double wz = view.camZ + (py - h * 0.5) / view.pxPerBlock;
                    mapCache[i++] = sample(lod, Mth.floor(wx), Mth.floor(wz));
                }
            }
            cacheKey = key;
            cacheW = w;
            cacheH = h;
        }
        int i = 0;
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                c.set(x + px, y + py, mapCache[i++]);
            }
        }
        if (view.pxPerBlock >= 0.12) {
            int step = view.pxPerBlock >= 0.45 ? WorldMapCoords.TILE : WorldMapCoords.span(1);
            int x0 = (int) Math.floor((view.camX - w * 0.5 / view.pxPerBlock) / step) * step;
            int z0 = (int) Math.floor((view.camZ - h * 0.5 / view.pxPerBlock) / step) * step;
            int x1 = (int) Math.ceil((view.camX + w * 0.5 / view.pxPerBlock) / step) * step;
            int z1 = (int) Math.ceil((view.camZ + h * 0.5 / view.pxPerBlock) / step) * step;
            for (int wx = x0; wx <= x1; wx += step) {
                int sx = x + (int) Math.round((wx - view.camX) * view.pxPerBlock + w * 0.5);
                if (sx < x || sx >= x + w) continue;
                c.vLine(sx, y, y + h - 1, 0x14000000);
            }
            for (int wz = z0; wz <= z1; wz += step) {
                int sy = y + (int) Math.round((wz - view.camZ) * view.pxPerBlock + h * 0.5);
                if (sy < y || sy >= y + h) continue;
                c.hLine(x, x + w - 1, sy, 0x14000000);
            }
        }
    }

    private static long viewKey(WorldMapView view, int w, int h) {
        long cx = Double.doubleToRawLongBits(Math.rint(view.camX * 4.0) * 0.25);
        long cz = Double.doubleToRawLongBits(Math.rint(view.camZ * 4.0) * 0.25);
        long pp = Double.doubleToRawLongBits(Math.rint(view.pxPerBlock * 200.0) / 200.0);
        return cx * 31 + cz * 17 + pp + ((long) w << 20) + h;
    }

    private static int sample(int lod, int wx, int wz) {
        int tx = WorldMapCoords.tile(wx, lod);
        int tz = WorldMapCoords.tile(wz, lod);
        WorldMapTile tile = WorldMapEngine.INSTANCE.peekResident(lod, tx, tz);
        if (tile != null && tile.hasContent()) {
            int col = tile.pixel(WorldMapCoords.pixel(wx, lod), WorldMapCoords.pixel(wz, lod));
            if (lod == 0 && tile.height != null) {
                int lx = WorldMapCoords.pixel(wx, 0);
                int lz = WorldMapCoords.pixel(wz, 0);
                int h0 = tile.height[lz * WorldMapCoords.TILE + lx];
                int hn = lz > 0 ? tile.height[(lz - 1) * WorldMapCoords.TILE + lx] : h0;
                int hw = lx > 0 ? tile.height[lz * WorldMapCoords.TILE + lx - 1] : h0;
                float shade = Mth.clamp(1f + (h0 - hn) * 0.04f + (h0 - hw) * 0.022f, 0.62f, 1.28f);
                int a = (col >>> 24) & 0xFF;
                int r = Math.min(255, Math.max(0, (int) (((col >> 16) & 0xFF) * shade)));
                int g = Math.min(255, Math.max(0, (int) (((col >> 8) & 0xFF) * shade)));
                int b = Math.min(255, Math.max(0, (int) ((col & 0xFF) * shade)));
                return (a << 24) | (r << 16) | (g << 8) | b;
            }
            return col;
        }
        if (lod > 0) {
            return sample(lod - 1, wx, wz);
        }
        return SEA;
    }

    private static void paintShips(PixelCanvas c, int x, int y, int w, int h,
                                   WorldMapView view, @Nullable TacOsStratSnap snap, long selected) {
        if (snap == null || snap.ships == null) return;
        Minecraft mc = Minecraft.getInstance();
        for (TacOsStratShip s : snap.ships) {
            if (s == null) continue;
            int[] p = view.worldToScreen(s.x, s.z, x, y, w, h);
            double reach = Math.max(12.0, s.span * view.pxPerBlock * 0.7);
            if (p[0] < x - reach || p[0] > x + w + reach || p[1] < y - reach || p[1] > y + h + reach) continue;
            boolean drawn = false;
            if (mc.level != null && VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
                try {
                    Object ship = VS2ReflectionHelper.getShipById(mc.level, s.id);
                    if (ship != null) {
                        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
                        if (pos == null) pos = new Vec3(s.x, s.y, s.z);
                        drawn = WorldMapShips.paintPlanar(c, x, y, w, h, view, ship, pos, s.own, s.id == selected);
                    }
                } catch (Throwable ignored) {
                }
            }
            int col = s.id == selected ? 0xFFFFFF66 : (s.own ? OWN : PHOS);
            if (!drawn) {
                int r = s.id == selected ? 5 : 2;
                c.fill(p[0] - r, p[1] - r, p[0] + r + 1, p[1] + r + 1, 0x66101810);
                c.hLine(p[0] - r, p[0] + r, p[1] - r, col);
                c.hLine(p[0] - r, p[0] + r, p[1] + r, col);
                c.vLine(p[0] - r, p[1] - r, p[1] + r, col);
                c.vLine(p[0] + r, p[1] - r, p[1] + r, col);
                c.blend(p[0], p[1], col);
            }
            String lab = s.name == null || s.name.isEmpty() ? (s.own ? "OWN" : "FND") : s.name;
            if (lab.length() > 8) lab = lab.substring(0, 8);
            PpiText.drawTiny(c, lab, Math.min(x + w - 36, p[0] + 6), Math.max(y + 1, p[1] - 8), col);
        }
    }

    private static void paintOrders(PixelCanvas c, int x, int y, int w, int h,
                                    WorldMapView view, @Nullable TacOsStratSnap snap) {
        if (snap == null || snap.orders == null) return;
        long t = System.currentTimeMillis() / 180;
        for (TacOsStratOrder o : snap.orders) {
            if (o == null) continue;
            int[] a = view.worldToScreen(o.fromX + 0.5, o.fromZ + 0.5, x, y, w, h);
            int[] b = view.worldToScreen(o.destX + 0.5, o.destZ + 0.5, x, y, w, h);
            dashed(c, a[0], a[1], b[0], b[1], (t % 2 == 0) ? PHOS : PHOS_DIM);
            c.fill(b[0] - 2, b[1] - 2, b[0] + 3, b[1] + 3, 0xAA102818);
            c.hLine(b[0] - 3, b[0] + 3, b[1] - 3, PHOS);
            c.hLine(b[0] - 3, b[0] + 3, b[1] + 3, PHOS);
            c.vLine(b[0] - 3, b[1] - 3, b[1] + 3, PHOS);
            c.vLine(b[0] + 3, b[1] - 3, b[1] + 3, PHOS);
            String who = o.by == null || o.by.isEmpty() ? "OP" : o.by;
            if (who.length() > 6) who = who.substring(0, 6);
            PpiText.drawTiny(c, "GO " + who, b[0] + 5, b[1] - 6, PHOS);
        }
    }

    private static void dashed(PixelCanvas c, int x0, int y0, int x1, int y1, int col) {
        int dx = x1 - x0;
        int dy = y1 - y0;
        int n = Math.max(1, (int) Math.hypot(dx, dy) / 3);
        for (int i = 0; i < n; i += 2) {
            int ax = x0 + dx * i / n;
            int ay = y0 + dy * i / n;
            int bx = x0 + dx * Math.min(n, i + 1) / n;
            int by = y0 + dy * Math.min(n, i + 1) / n;
            c.line(ax, ay, bx, by, col);
        }
    }
}
