package com.yourname.radaraddon.crew.client;

import java.util.ArrayList;
import java.util.List;

/**
 * SCOPE-M1 (card 3.4, acceptance 4.1 #4): the M1 sight's reticle geometry as filled rectangles {x0, y0, x1, y1} (screen units,
 * x1 / y1 exclusive), proportional to the field-of-view diameter {@code D = round(h × 0.92)} about the screen centre (the line
 * of sight): a centre box of side 0.055 D with a centre dot-cross (arms 0.012 D); short lines above / below / left / right of
 * it from 0.11 D to 0.20 D out; on each side two horizontal lines at y = ±0.055 D from 0.14 D to 0.35 D out; short edge marks
 * at 0.47-0.50 D on the horizontal. Line width max(1, D / 330). The wide thermal view's four corner brackets frame the narrow
 * field ({@link #corners}). Pure. Top-level.
 */
public final class CrewM1Reticle {
    private CrewM1Reticle() {}

    public static final double FIELD = 0.92, BOX = 0.055, DOT = 0.012, SHORT_IN = 0.11, SHORT_OUT = 0.20, SIDE_Y = 0.055,
            SIDE_IN = 0.14, SIDE_OUT = 0.35, EDGE_IN = 0.47, EDGE_OUT = 0.50;

    public static int diameter(int h) {
        return (int) Math.round(h * FIELD);
    }

    public static int thickness(int d) {
        return Math.max(1, d / 330);
    }

    public static List<int[]> lines(int w, int h) {
        List<int[]> out = new ArrayList<>();
        int d = diameter(h), t = thickness(d);
        double cx = w / 2.0, cy = h / 2.0;
        int half = (int) Math.round(BOX * d / 2.0);
        int x0 = (int) Math.round(cx) - half, y0 = (int) Math.round(cy) - half, x1 = x0 + 2 * half, y1 = y0 + 2 * half;
        out.add(new int[]{x0, y0, x1, y0 + t});                    // the box
        out.add(new int[]{x0, y1 - t, x1, y1});
        out.add(new int[]{x0, y0, x0 + t, y1});
        out.add(new int[]{x1 - t, y0, x1, y1});
        int arm = Math.max(1, (int) Math.round(DOT * d));
        int mx = (int) Math.round(cx), my = (int) Math.round(cy);
        out.add(new int[]{mx - arm, my - t / 2, mx + arm + 1, my - t / 2 + t});     // the centre cross
        out.add(new int[]{mx - t / 2, my - arm, mx - t / 2 + t, my + arm + 1});
        int sIn = (int) Math.round(SHORT_IN * d), sOut = (int) Math.round(SHORT_OUT * d);
        out.add(new int[]{mx - t / 2, my - sOut, mx - t / 2 + t, my - sIn});        // short lines
        out.add(new int[]{mx - t / 2, my + sIn, mx - t / 2 + t, my + sOut});
        out.add(new int[]{mx - sOut, my - t / 2, mx - sIn, my - t / 2 + t});
        out.add(new int[]{mx + sIn, my - t / 2, mx + sOut, my - t / 2 + t});
        int yy = (int) Math.round(SIDE_Y * d), xin = (int) Math.round(SIDE_IN * d), xout = (int) Math.round(SIDE_OUT * d);
        for (int sy : new int[]{-1, 1}) {
            out.add(new int[]{mx - xout, my + sy * yy, mx - xin, my + sy * yy + t});   // side lines
            out.add(new int[]{mx + xin, my + sy * yy, mx + xout, my + sy * yy + t});
        }
        int ein = (int) Math.round(EDGE_IN * d), eout = (int) Math.round(EDGE_OUT * d);
        out.add(new int[]{mx - eout, my - t / 2, mx - ein, my - t / 2 + t});        // edge marks
        out.add(new int[]{mx + ein, my - t / 2, mx + eout, my - t / 2 + t});
        return out;
    }

    /**
     * The narrow field's corners in the wide view: four L brackets (two rectangles each) around the half-height
     * {@code (h / 2) × tan(narrowFov / 2) / tan(wideFov / 2)} (vertical FOVs in degrees), the half-width by the aspect.
     */
    public static List<int[]> corners(int w, int h, double wideFovDeg, double narrowFovDeg) {
        List<int[]> out = new ArrayList<>();
        double k = Math.tan(Math.toRadians(narrowFovDeg) / 2) / Math.tan(Math.toRadians(wideFovDeg) / 2);
        int hy = (int) Math.round(h / 2.0 * k), hx = (int) Math.round(w / 2.0 * k);
        int mx = w / 2, my = h / 2, t = thickness(diameter(h)), l = Math.max(3, hy / 4);
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                int cxp = mx + sx * hx, cyp = my + sy * hy;
                out.add(sx < 0 ? new int[]{cxp, cyp - (sy < 0 ? 0 : t), cxp + l, cyp + (sy < 0 ? t : 0)}
                        : new int[]{cxp - l, cyp - (sy < 0 ? 0 : t), cxp, cyp + (sy < 0 ? t : 0)});
                out.add(sy < 0 ? new int[]{cxp - (sx < 0 ? 0 : t), cyp, cxp + (sx < 0 ? t : 0), cyp + l}
                        : new int[]{cxp - (sx < 0 ? 0 : t), cyp - l, cxp + (sx < 0 ? t : 0), cyp});
            }
        }
        return out;
    }

    /** Half-chord of the field circle at row {@code y} (0 outside it): the black surround leaves |x - cx| <= this. */
    /** The readout box's margin inside the field's edge (GUI units). */
    public static final int READOUT_MARGIN = 3;

    /**
     * User 11-19 (the range box overlapped the field's rim): the lowest y the seven-segment box may reach so a box of half
     * width {@code halfW} lies wholly inside the round field, {@link #READOUT_MARGIN} clear of its edge.
     */
    public static int readoutBottom(int w, int h, int halfW) {
        double r = diameter(h) / 2.0 - READOUT_MARGIN, hw = Math.min(Math.max(0, halfW), r - 1);
        return (int) Math.floor(h / 2.0 + Math.sqrt(r * r - hw * hw));
    }

    public static int halfChord(int w, int h, int y) {
        double r = diameter(h) / 2.0, dy = y + 0.5 - h / 2.0;
        return dy * dy >= r * r ? 0 : (int) Math.floor(Math.sqrt(r * r - dy * dy));
    }
}
