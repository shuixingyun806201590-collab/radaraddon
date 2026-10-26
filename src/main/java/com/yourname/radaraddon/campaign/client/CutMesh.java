package com.yourname.radaraddon.campaign.client;

import java.util.ArrayList;
import java.util.List;

/**
 * The 3D contest cut-ins' lens and flat cel-shaded mesh painter (the preview's frontLens / strkMesh, docs/ai/previews/
 * campaign-contest-hud.html): the strike-package cut's Tu-22M3s and Su-35s (StrikeCut) and the MLRS cut's Smerch and rockets
 * (MlrsCut). lens() sets the frame's camera {x, y, z, yaw deg, pitch deg, zoom} and screen centre; pr() projects through it (as
 * ContestHud.frontProj). Render thread only; top-level class, no lambdas.
 */
final class CutMesh {
    static final double F = ContestHud.ZONE_F;
    static final int RIM = 0xFFD0A0;

    // the frame being drawn (render thread only)
    static double[] cam;
    private static double pcx, pcy;

    private CutMesh() {}

    static void lens(double[] c, double cx, double cy) {
        cam = c;
        pcx = cx;
        pcy = cy;
    }

    /** World metres to {screen x, screen y, depth}; the depth is not clamped (callers cull). */
    static double[] pr(double x, double y, double z) { return ContestHud.frontProj(cam, pcx, pcy, x, y, z); }

    static double[] pr(double[] p) { return pr(p[0], p[1], p[2]); }

    /**
     * One body at P (nose f, up up) in the cuts' flat style: each part's sections and tiles in one flat tone, a cel highlight where
     * the light falls and the lens sees it, depth-sorted (each body of revolution one item: no seams, nothing slips between); the
     * silhouette nudged toward the light in a warm rim under it. haze mixes everything toward hazeCol (distance).
     */
    static void mesh(ThreatCanvas c, double[] P, double[] f, double[] up, CutPart[] parts, double[] light, int[][] pal, double haze, int hazeCol) {
        double[] c0 = pr(P);
        if (c0[2] < 2) return;
        double[] s = {f[1] * up[2] - f[2] * up[1], f[2] * up[0] - f[0] * up[2], f[0] * up[1] - f[1] * up[0]};
        double kz = F * cam[5] / c0[2];
        int nk = kz > 2.5 ? 16 : 10;
        boolean subOn = kz > 2.5;
        List<double[]> polys = new ArrayList<>();
        List<double[]> keys = new ArrayList<>();   // {depth, colour}
        for (CutPart pt : parts) {
            int base = tone(ContestHud.mix(pal[pt.col][0], pal[pt.col][1], .42), haze, hazeCol), hi = tone(pal[pt.col][1], haze, hazeCol);
            for (int side = pt.mir ? -1 : 1; side <= 1; side += 2) {
                if (pt.tube != null) tube(pt, side, P, f, s, up, nk, light, pal, haze, hazeCol, base, hi, polys, keys);
                else flat(pt, side, P, f, s, up, subOn, light, base, hi, polys, keys);
            }
        }
        int n = polys.size();
        int[] idx = new int[n];
        for (int i = 0; i < n; i++) {   // far to near (insertion sort: a few hundred tiles, no comparator class on the render path)
            int j = i;
            double di = keys.get(i)[0];
            while (j > 0 && keys.get(idx[j - 1])[0] < di) { idx[j] = idx[j - 1]; j--; }
            idx[j] = i;
        }
        double[] sp = pr(P[0] + light[0] * 4, P[1] + light[1] * 4, P[2] + light[2] * 4);
        if (sp[2] > .8) {   // the rim: the whole silhouette nudged toward the light in a warm tone, under the body
            double dx = sp[0] - c0[0], dy = sp[1] - c0[1], dl = Math.hypot(dx, dy), o = Math.min(1.6, Math.max(.4, .05 * kz));
            if (dl < 1e-9) dl = 1;
            int rim = tone(RIM, haze, hazeCol);
            c.push();
            c.translate(dx / dl * o, dy / dl * o);
            for (int i = 0; i < n; i++) c.fill(polys.get(idx[i]), rim, .5f);
            c.pop();
        }
        for (int i = 0; i < n; i++) c.fill(polys.get(idx[i]), (int) keys.get(idx[i])[1], 1f);
    }

    private static void tube(CutPart pt, int side, double[] P, double[] f, double[] s, double[] up, int nk, double[] light, int[][] pal, double haze, int hazeCol,
                             int base, int hi, List<double[]> polys, List<double[]> keys) {
        int ns = pt.tube.length;
        double[][] wx = new double[ns][], nx = new double[ns][], sx = new double[ns][];   // per section: world points, normals, screen {x, y, depth}
        for (int i = 0; i < ns; i++) {
            double[] st = pt.tube[i];
            double bb = st.length > 4 ? st[4] : 0;
            wx[i] = new double[3 * nk];
            nx[i] = new double[3 * nk];
            sx[i] = new double[3 * nk];
            for (int k = 0; k < nk; k++) {
                double q = k * Math.PI * 2 / nk, cq = Math.cos(q), sq = Math.sin(q);
                double[] w = world(P, f, s, up, xf(pt, side, st[0], bb + st[1] * cq, st[3] + st[2] * sq, true));
                double[] n = dir(f, s, up, xf(pt, side, 0, cq / Math.max(.05, st[1]), sq / Math.max(.05, st[2]), false));
                double[] p = pr(w);
                System.arraycopy(w, 0, wx[i], 3 * k, 3);
                System.arraycopy(n, 0, nx[i], 3 * k, 3);
                System.arraycopy(p, 0, sx[i], 3 * k, 3);
            }
        }
        double ds = 0;
        int dn = 0;
        List<double[]> body = new ArrayList<>(), lit = new ArrayList<>();
        for (int i = 0; i + 1 < ns; i++) {   // one hull per section pair
            boolean near = false;
            for (int k = 0; k < nk && !near; k++) near = sx[i][3 * k + 2] < .8 || sx[i + 1][3 * k + 2] < .8;
            if (near) continue;
            double[] all = new double[4 * nk], hp = new double[4 * nk];
            int na = 0, nh = 0;
            for (int r = 0; r < 2; r++) for (int k = 0; k < nk; k++) {
                if (pt.half && k > nk / 2) continue;   // a canopy: only the dome above its base, the rest is inside the fuselage
                double[] S = sx[i + r], N = nx[i + r], Wp = wx[i + r];
                all[na++] = S[3 * k];
                all[na++] = S[3 * k + 1];
                ds += S[3 * k + 2];
                dn++;
                if (dot(N, 3 * k, light) > .2 && sees(N, 3 * k, Wp)) { hp[nh++] = S[3 * k]; hp[nh++] = S[3 * k + 1]; }
            }
            body.add(ContestHud.frontHull(java.util.Arrays.copyOf(all, na)));
            if (nh >= 6) lit.add(ContestHud.frontHull(java.util.Arrays.copyOf(hp, nh)));
        }
        if (dn > 0) {
            double dep = ds / dn + pt.bias;
            for (double[] p : body) { polys.add(p); keys.add(new double[]{dep, base}); }
            for (double[] p : lit) { polys.add(p); keys.add(new double[]{dep - 1e-3, hi}); }
        }
        for (int end = 0; end < 2; end++) {   // an intake, nozzle or tube mouth, a hub
            int cap = end == 0 ? pt.cap0 : pt.cap1, ri = end == 0 ? 0 : ns - 1;
            if (cap < 0) continue;
            double[] cn = dir(f, s, up, xf(pt, side, end == 0 ? 1 : -1, 0, 0, false));
            if (!sees(cn, 0, wx[ri])) continue;
            double[] ring = new double[2 * nk];
            double dep = 0;
            boolean near = false;
            for (int k = 0; k < nk; k++) { ring[2 * k] = sx[ri][3 * k]; ring[2 * k + 1] = sx[ri][3 * k + 1]; dep += sx[ri][3 * k + 2]; near |= sx[ri][3 * k + 2] < .8; }
            if (near) continue;
            polys.add(ring);
            keys.add(new double[]{dep / nk + pt.bias - 2e-3, tone(pal[cap][0], haze, hazeCol)});
        }
    }

    private static void flat(CutPart pt, int side, double[] P, double[] f, double[] s, double[] up, boolean subOn, double[] light, int base, int hi,
                             List<double[]> polys, List<double[]> keys) {
        double[][] gl = new double[4][];
        for (int m = 0; m < 4; m++) gl[m] = xf(pt, side, pt.flat[m][0], pt.flat[m][1], pt.flat[m][2], true);
        double ax = gl[2][0] - gl[0][0], ay = gl[2][1] - gl[0][1], az = gl[2][2] - gl[0][2], bx = gl[3][0] - gl[1][0], by = gl[3][1] - gl[1][1], bz = gl[3][2] - gl[1][2];
        double[] nw = dir(f, s, up, new double[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx});
        double[] ctr = at(P, f, s, up, gl, .5, .5);
        if (!sees(nw, 0, ctr)) { nw[0] = -nw[0]; nw[1] = -nw[1]; nw[2] = -nw[2]; }   // a thin surface shows either face
        int col = dot(nw, 0, light) > .2 ? hi : base, n = subOn ? pt.sub : 1;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            double[] q = new double[8];
            double dep = 0;
            boolean near = false;
            for (int m = 0; m < 4; m++) {
                double u = (i + (m == 1 || m == 2 ? 1 : 0)) / (double) n, v = (j + (m >= 2 ? 1 : 0)) / (double) n;
                double[] p = pr(at(P, f, s, up, gl, u, v));
                q[2 * m] = p[0];
                q[2 * m + 1] = p[1];
                dep += p[2];
                near |= p[2] < .8;
            }
            if (near) continue;
            polys.add(q);
            keys.add(new double[]{dep / 4 + pt.bias, col});
        }
    }

    /** A point on a quad's surface: u along its 0-1 (and 3-2) edges, v from the first of those to the second, in the world. */
    private static double[] at(double[] P, double[] f, double[] s, double[] up, double[][] g, double u, double v) {
        double[] p = new double[3];
        for (int j = 0; j < 3; j++) {
            double a = g[0][j] + (g[1][j] - g[0][j]) * u, b = g[3][j] + (g[2][j] - g[3][j]) * u;
            p[j] = a + (b - a) * v;
        }
        return world(P, f, s, up, p);
    }

    /** A part's point (or direction) in the body frame: turned and moved, then mirrored across b = 0. */
    private static double[] xf(CutPart pt, int side, double a, double b, double cc, boolean point) {
        double x = a, y = b, z = cc;
        if (pt.r != null) {
            double[][] R = pt.r;
            x = R[0][0] * a + R[0][1] * b + R[0][2] * cc;
            y = R[1][0] * a + R[1][1] * b + R[1][2] * cc;
            z = R[2][0] * a + R[2][1] * b + R[2][2] * cc;
        }
        if (point) { x += pt.tr[0]; y += pt.tr[1]; z += pt.tr[2]; }
        return new double[]{x, side * y, z};
    }

    private static double[] world(double[] P, double[] f, double[] s, double[] up, double[] v) {
        return new double[]{P[0] + f[0] * v[0] + s[0] * v[1] + up[0] * v[2], P[1] + f[1] * v[0] + s[1] * v[1] + up[1] * v[2], P[2] + f[2] * v[0] + s[2] * v[1] + up[2] * v[2]};
    }

    private static double[] dir(double[] f, double[] s, double[] up, double[] v) {
        return unit(f[0] * v[0] + s[0] * v[1] + up[0] * v[2], f[1] * v[0] + s[1] * v[1] + up[1] * v[2], f[2] * v[0] + s[2] * v[1] + up[2] * v[2]);
    }

    private static double dot(double[] n, int o, double[] v) { return n[o] * v[0] + n[o + 1] * v[1] + n[o + 2] * v[2]; }

    /** The lens is on the side normal n (at n[o..]) faces, seen from the point w (at w[o..]). */
    private static boolean sees(double[] n, int o, double[] w) {
        return n[o] * (cam[0] - w[o]) + n[o + 1] * (cam[1] - w[o + 1]) + n[o + 2] * (cam[2] - w[o + 2]) > 0;
    }

    static int tone(int col, double haze, int hazeCol) { return haze > .005 ? ContestHud.mix(col, hazeCol, haze) : col; }

    static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-12) l = 1;
        return new double[]{x / l, y / l, z / l};
    }

    /* ---------------- fills ---------------- */

    /**
     * A filled ellipse with more corners as it grows (big smoke, cloud and glow would show a 16-gon), as a fan of convex quads (centre
     * and three rim points): ThreatCanvas splits those straight away, where a many-sided polygon goes through ear clipping - a few
     * thousand discs a frame.
     */
    static void ellipse(ThreatCanvas c, double x, double y, double rx, double ry, int col, float al) {
        double r = Math.max(rx, ry);
        int n = r < 20 ? 16 : r < 80 ? 24 : 40;
        double step = Math.PI * 2 / n;
        for (int k = 0; k < n; k += 2) {
            double a0 = k * step, a1 = a0 + step, a2 = a1 + step;
            c.fill(new double[]{x, y, x + Math.cos(a0) * rx, y + Math.sin(a0) * ry, x + Math.cos(a1) * rx, y + Math.sin(a1) * ry, x + Math.cos(a2) * rx, y + Math.sin(a2) * ry}, col, al);
        }
    }

    static void disc(ThreatCanvas c, double x, double y, double r, int col, float al) { ellipse(c, x, y, r, r, col, al); }

    /** A vertical gradient through colour stops at the given fractions. */
    static void grad(ThreatCanvas c, double x, double y, double w, double h, double[] at, int[] cols) {
        int rows = 24;
        for (int r = 0; r < rows; r++) {
            double v = (r + .5) / rows;
            int k = 0;
            while (k < at.length - 2 && v > at[k + 1]) k++;
            c.fill(ContestHud.rect(x, y + h * r / rows, w, h / rows + .3), ContestHud.mix(cols[k], cols[k + 1], Math.max(0, Math.min(1, (v - at[k]) / (at[k + 1] - at[k])))), 1f);
        }
    }

    /**
     * A radial glow: discs from the rim inward, each adding what the falloff gains over its ring, so the stacked alpha follows the
     * stops (fractions of R, alphas, colours) like a canvas radial gradient.
     */
    static void glow(ThreatCanvas c, double x, double y, double R, double[] at, double[] alpha, int[] cols, int rings) {
        for (int i = rings; i >= 1; i--) {
            double r0 = (double) i / rings, r1 = (double) (i - 1) / rings;
            double a = stop(at, alpha, r1) - stop(at, alpha, r0);
            if (a > .002) disc(c, x, y, R * r0, colAt(at, cols, (r0 + r1) / 2), (float) a);
        }
    }

    private static double stop(double[] at, double[] v, double u) {
        int k = 0;
        while (k < at.length - 2 && u > at[k + 1]) k++;
        return v[k] + (v[k + 1] - v[k]) * Math.max(0, Math.min(1, (u - at[k]) / (at[k + 1] - at[k])));
    }

    private static int colAt(double[] at, int[] cols, double u) {
        int k = 0;
        while (k < at.length - 2 && u > at[k + 1]) k++;
        return ContestHud.mix(cols[k], cols[k + 1], Math.max(0, Math.min(1, (u - at[k]) / (at[k + 1] - at[k]))));
    }
}
