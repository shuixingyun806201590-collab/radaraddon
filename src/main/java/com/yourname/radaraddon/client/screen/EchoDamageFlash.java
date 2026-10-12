package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.vs2.ShipEchoProjector;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 火控 PROF 回波上的打击损伤标示（类似装甲分析破损格：红闪）。
 * 客户端在 HIT 时根据占用格生成爆炸簇，不依赖协议字段。
 */
public final class EchoDamageFlash {

    public static final class Cell {
        public final int col;
        public final int row;
        public final boolean sideView; // true=SIDE 网格, false=TOP
        public final long untilMs;
        public final boolean core; // 爆心更亮

        Cell(int col, int row, boolean sideView, long untilMs, boolean core) {
            this.col = col;
            this.row = row;
            this.sideView = sideView;
            this.untilMs = untilMs;
            this.core = core;
        }
    }

    private static final List<Cell> CELLS = new ArrayList<>();
    private static final long FLASH_MS = 8000L;

    private EchoDamageFlash() {}

    public static void clear() {
        CELLS.clear();
    }

    public static boolean active() {
        prune();
        return !CELLS.isEmpty();
    }

    /** HIT：按弹着 UV 在 SIDE/TOP 生成损伤簇。along/elev/beam ∈ [0,1]，&lt;0 则回退随机中段。 */
    public static void spawnHit(byte[] side, byte[] top, int gw, int gh, long seed) {
        spawnHitAt(side, top, gw, gh, seed, -1f, -1f, -1f);
    }

    public static void spawnHitAt(byte[] side, byte[] top, int gw, int gh, long seed,
                                  float along, float elev, float beam) {
        prune();
        long until = System.currentTimeMillis() + FLASH_MS;
        boolean any = false;
        if (side != null && side.length > 0 && gw > 0 && gh > 0) {
            any |= spawnOnGrid(side, gw, gh, true, until, seed ^ 0xA5A5_1234L, along, elev);
        }
        if (top != null && top.length > 0 && gw > 0 && gh > 0) {
            any |= spawnOnGrid(top, gw, gh, false, until, seed ^ 0x5A5A_9876L, along, beam);
        }
        if (!any) {
            int w = gw > 0 ? gw : 64;
            int h = gh > 0 ? gh : 48;
            int ec = along >= 0 ? Math.round(along * (w - 1)) : w / 2;
            int er = elev >= 0 ? Math.round(elev * (h - 1)) : h / 2;
            ec = Math.max(0, Math.min(w - 1, ec));
            er = Math.max(0, Math.min(h - 1, er));
            for (int dc = -3; dc <= 3; dc++) {
                for (int dr = -2; dr <= 2; dr++) {
                    if (dc * dc + dr * dr > 12) continue;
                    boolean core = dc * dc + dr * dr <= 2;
                    int c = Math.max(0, Math.min(w - 1, ec + dc));
                    int r = Math.max(0, Math.min(h - 1, er + dr));
                    CELLS.add(new Cell(c, r, true, until, core));
                    CELLS.add(new Cell(c, r, false, until, core));
                }
            }
        }
    }

    private static boolean spawnOnGrid(byte[] bits, int gw, int gh, boolean sideView, long until, long seed,
                                       float uAlong, float uCross) {
        List<int[]> occ = new ArrayList<>();
        for (int c = 0; c < gw; c++) {
            for (int r = 0; r < gh; r++) {
                if (!ShipEchoProjector.getBit(bits, c, r, gw)) continue;
                occ.add(new int[]{c, r});
            }
        }
        if (occ.isEmpty()) return false;

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int ec;
        int er;
        if (uAlong >= 0f && uCross >= 0f) {
            // 弹着 UV → 最近占用格（中段命中应在 col≈半长）
            int wantC = Math.round(uAlong * (gw - 1));
            int wantR = Math.round(uCross * (gh - 1));
            wantC = Math.max(0, Math.min(gw - 1, wantC));
            wantR = Math.max(0, Math.min(gh - 1, wantR));
            int[] best = occ.get(0);
            int bestD = Integer.MAX_VALUE;
            for (int[] p : occ) {
                int d = (p[0] - wantC) * (p[0] - wantC) + (p[1] - wantR) * (p[1] - wantR);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            ec = best[0];
            er = best[1];
        } else {
            // 无 UV：默认中段（col 中部），不要随机尾部
            int midC = gw / 2;
            int midR = gh / 2;
            int[] best = occ.get(0);
            int bestD = Integer.MAX_VALUE;
            for (int[] p : occ) {
                int d = Math.abs(p[0] - midC) * 2 + Math.abs(p[1] - midR);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            ec = best[0];
            er = best[1];
            // 轻微抖动，避免完全重叠
            ec = Math.max(0, Math.min(gw - 1, ec + rng.nextInt(3) - 1));
        }

        int radius = 3 + rng.nextInt(2);
        int added = 0;
        CELLS.add(new Cell(ec, er, sideView, until, true));
        added++;
        for (int[] p : occ) {
            int dc = Math.abs(p[0] - ec);
            int dr = Math.abs(p[1] - er);
            if (dc == 0 && dr == 0) continue;
            if (Math.max(dc, dr) > radius) continue;
            double dist = Math.hypot(dc, dr);
            if (dist > 1.5 && rng.nextFloat() > 0.7f) continue;
            CELLS.add(new Cell(p[0], p[1], sideView, until, dist < 1.4));
            if (++added >= 48) break;
        }
        for (int i = 0; i < 10 && added < 56; i++) {
            int[] p = occ.get(rng.nextInt(occ.size()));
            if (Math.hypot(p[0] - ec, p[1] - er) > radius + 3) continue;
            CELLS.add(new Cell(p[0], p[1], sideView, until - 1200, false));
            added++;
        }
        return true;
    }

    private static boolean isEdge(byte[] bits, int gw, int gh, int c, int r) {
        return !bit(bits, gw, gh, c - 1, r) || !bit(bits, gw, gh, c + 1, r)
                || !bit(bits, gw, gh, c, r - 1) || !bit(bits, gw, gh, c, r + 1);
    }

    private static boolean bit(byte[] bits, int gw, int gh, int c, int r) {
        if (c < 0 || r < 0 || c >= gw || r >= gh) return false;
        return ShipEchoProjector.getBit(bits, c, r, gw);
    }

    private static void prune() {
        long now = System.currentTimeMillis();
        CELLS.removeIf(c -> c.untilMs <= now);
    }

    /**
     * 在已算好的剪影像素矩形上叠红闪。
     * ox/oy/dw/dh 与 {@link RadarEchoPainter} 剪影同坐标系；b 为占用包围盒。
     */
    public static void paintOverSilhouette(GuiGraphics g, RadarEchoPainter.ViewMode view,
                                           int ox, int oy, int dw, int dh,
                                           ShipEchoProjector.Bounds b) {
        prune();
        if (CELLS.isEmpty() || b == null || dw < 2 || dh < 2) return;
        boolean wantSide = view == RadarEchoPainter.ViewMode.SIDE;
        int bw = Math.max(1, b.width());
        int bh = Math.max(1, b.height());
        long now = System.currentTimeMillis();
        double pulse = 0.55 + 0.45 * Math.sin(now / 70.0);

        for (Cell cell : CELLS) {
            if (cell.sideView != wantSide) continue;
            if (cell.col < b.minCol() || cell.col > b.maxCol()) continue;
            if (cell.row < b.minRow() || cell.row > b.maxRow()) continue;

            int relC = cell.col - b.minCol();
            int relR = cell.row - b.minRow();
            int invR = bh - 1 - relR;
            int x0 = ox + relC * dw / bw;
            int x1 = ox + (relC + 1) * dw / bw;
            int y0 = oy + invR * dh / bh;
            int y1 = oy + (invR + 1) * dh / bh;
            if (x1 <= x0) x1 = x0 + 1;
            if (y1 <= y0) y1 = y0 + 1;

            float life = Math.max(0f, Math.min(1f, (cell.untilMs - now) / (float) FLASH_MS));
            float boost = cell.core ? 1f : 0.85f;
            // 更醒目：高不透明红 + 强脉冲
            int a = (int) (0x70 + 0x8F * life * pulse * boost);
            int rgb = cell.core ? 0xFF2200 : 0xFF4422;
            g.fill(x0, y0, x1, y1, (a << 24) | rgb);
            if (cell.core && life > 0.15f) {
                int rim = (int) (0x90 * life * pulse);
                g.fill(x0 - 1, y0 - 1, x1 + 1, y0, (rim << 24) | 0xFFCC44);
                g.fill(x0 - 1, y1, x1 + 1, y1 + 1, (rim << 24) | 0xFFCC44);
                g.fill(x0 - 1, y0, x0, y1, (rim << 24) | 0xFFCC44);
                g.fill(x1, y0, x1 + 1, y1, (rim << 24) | 0xFFCC44);
            }
        }
    }
}
