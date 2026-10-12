package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * GPS 地图标图几何。必须是独立顶层类：挂在 {@link NavalFcCicPainter} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}。
 */
public final class NavalFcCicPlot {
    private final int x;
    private final int y;
    private final int size;
    private final int cx;
    private final int cy;
    private final WorldMapView map;

    public NavalFcCicPlot(int x, int y, int size, WorldMapView map) {
        this.x = x;
        this.y = y;
        this.size = size;
        this.cx = x + size / 2;
        this.cy = y + size / 2;
        this.map = map != null ? map : new WorldMapView();
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int size() {
        return size;
    }

    public int cx() {
        return cx;
    }

    public int cy() {
        return cy;
    }

    public int radius() {
        return Math.max(8, size / 2 - 8);
    }

    public double ox() {
        return map.camX;
    }

    public double oz() {
        return map.camZ;
    }

    public double scale() {
        return map.pxPerBlock;
    }

    public WorldMapView map() {
        return map;
    }

    public int px(double wx) {
        return map.worldToScreen(wx, map.camZ, x, y, size, size)[0];
    }

    public int pz(double wz) {
        return map.worldToScreen(map.camX, wz, x, y, size, size)[1];
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + size && my >= y && my < y + size;
    }

    public boolean onDisk(int sx, int sz, int pad) {
        int p = Math.max(0, pad);
        return sx >= x + p && sx < x + size - p && sz >= y + p && sz < y + size - p;
    }

    /**
     * 矩形裁剪线段。折线必须走这个，禁止把每个顶点独立钳到中心。
     * {@code out = {x0,y0,x1,y1}}。完全在图外返回 false。
     */
    public boolean clipToDisk(int x0, int y0, int x1, int y1, int pad, int[] out) {
        double xmin = x + pad;
        double ymin = y + pad;
        double xmax = x + size - pad;
        double ymax = y + size - pad;
        double dx = x1 - x0;
        double dy = y1 - y0;
        double u0 = 0.0;
        double u1 = 1.0;
        double[] u = {u0, u1};
        if (!clipPair(-dx, x0 - xmin, u)) return false;
        if (!clipPair(dx, xmax - x0, u)) return false;
        if (!clipPair(-dy, y0 - ymin, u)) return false;
        if (!clipPair(dy, ymax - y0, u)) return false;
        out[0] = x0 + (int) Math.round(dx * u[0]);
        out[1] = y0 + (int) Math.round(dy * u[0]);
        out[2] = x0 + (int) Math.round(dx * u[1]);
        out[3] = y0 + (int) Math.round(dy * u[1]);
        return true;
    }

    private static boolean clipPair(double p, double q, double[] u) {
        if (Math.abs(p) < 1e-9) return q >= 0.0;
        double t = q / p;
        if (p < 0.0) {
            if (t > u[1]) return false;
            if (t > u[0]) u[0] = t;
        } else {
            if (t < u[0]) return false;
            if (t < u[1]) u[1] = t;
        }
        return u[0] <= u[1];
    }

    /** [sx, sz, onPlot] onPlot=1 在图内，0 在边框。 */
    public int[] rim(double wx, double wz) {
        int[] p = map.worldToScreen(wx, wz, x, y, size, size);
        int sx = p[0];
        int sz = p[1];
        if (onDisk(sx, sz, 6)) return new int[]{sx, sz, 1};
        double dx = sx - cx;
        double dz = sz - cy;
        double hw = Math.max(4, size / 2.0 - 8);
        double hh = hw;
        double sxAbs = Math.abs(dx);
        double szAbs = Math.abs(dz);
        double s = 1.0;
        if (sxAbs > 1e-6) s = Math.min(s, hw / sxAbs);
        if (szAbs > 1e-6) s = Math.min(s, hh / szAbs);
        return new int[]{cx + (int) Math.round(dx * s), cy + (int) Math.round(dz * s), 0};
    }

    @Nullable
    public Vec3 hitWorld(double mx, double my) {
        return map.screenToWorld(mx, my, x, y, size, size);
    }

    public int hitContact(NavalFcBoard board, double mx, double my) {
        int hit = -1;
        double best = 81;
        int i = 0;
        for (var c : board.contacts) {
            int sx = px(c.x);
            int sz = pz(c.z);
            double d = (mx - sx) * (mx - sx) + (my - sz) * (my - sz);
            if (d < best) {
                best = d;
                hit = i;
            }
            i++;
        }
        return hit;
    }

    /** 点中弹体返回实体 id，未命中返回 0。 */
    public int hitShell(java.util.List<com.yourname.radaraddon.navalfc.NavalFcPlotShell> shells,
                        double mx, double my) {
        if (shells == null || shells.isEmpty()) return 0;
        int hit = 0;
        double best = 100;
        for (var s : shells) {
            if (s.id == 0) continue;
            int sx = px(s.x);
            int sz = pz(s.z);
            if (!onDisk(sx, sz, 10)) continue;
            double d = (mx - sx) * (mx - sx) + (my - sz) * (my - sz);
            if (d < best) {
                best = d;
                hit = s.id;
            }
        }
        return hit;
    }
}
