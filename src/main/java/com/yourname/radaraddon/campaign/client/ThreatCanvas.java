package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 2D vector canvas for the threat HUD: SVG-like affine stack, strokes as quads with a soft glow pass,
 * concave fills by ear clipping. Coordinates are icon units; the base transform maps them to GUI pixels.
 * Optional rectangle clips (kill HUD wreckage) are kept as one convex screen-space polygon and nest with push/pop.
 */
public final class ThreatCanvas {
    private final Matrix4f pose;
    private final float minPx;
    private final ArrayDeque<double[]> stack = new ArrayDeque<>();
    private final List<double[]> clips = new ArrayList<>();   // parallel to stack; null = no clip
    private double a = 1, b = 0, c = 0, d = 1, e = 0, f = 0;
    private double[] clip;   // convex, positive area, screen space; empty = everything clipped
    private BufferBuilder buf;
    public float alpha = 1, fillA = .20f;
    public int ink = 0xFFB15C, flame = 0xFFF1C4;

    public ThreatCanvas(Matrix4f pose, float minPx) { this.pose = pose; this.minPx = minPx; }

    /*
     * ---- recording (user 11-06 spark: the siege HUD rebuilt the same token rings every frame, ear clipping included) ----
     * A recorder takes the same calls but keeps the triangles' vertices (GUI coordinates before the pose, colour) instead of drawing
     * them; replay() draws a recording under the frame's pose. No GL work while recording: begin()/end() are not called on it.
     */
    private ThreatRecording rec;

    /** A canvas that records what it would draw (see {@link #recording()} and {@link #replay}). */
    public static ThreatCanvas recorder(float minPx) {
        ThreatCanvas c = new ThreatCanvas(null, minPx);
        c.rec = new ThreatRecording();
        return c;
    }

    /** What a recorder recorded (empty for a drawing canvas). */
    public ThreatRecording recording() { return rec == null ? new ThreatRecording() : rec; }

    /** Draws a recording under the given pose (one batch, as begin()/end() would). */
    public static void replay(Matrix4f pose, ThreatRecording r) {
        if (r == null || r.n < 3) return;
        ThreatCanvas c = new ThreatCanvas(pose, 1);
        c.begin();
        for (int i = 0; i < r.n; i++) {
            int argb = r.argb[i];
            c.buf.vertex(pose, r.xy[2 * i], r.xy[2 * i + 1], 0).color((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255).endVertex();
        }
        c.end();
    }

    public void begin() {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
    }

    public void end() {
        BufferUploader.drawWithShader(buf.end());
        RenderSystem.enableCull();
        buf = null;
    }

    /* ---- transforms (SVG semantics: rotate(+deg) is clockwise on screen) ---- */
    public void push() { stack.push(new double[]{a, b, c, d, e, f, alpha, fillA}); clips.add(clip); }
    public void pop() { double[] s = stack.pop(); a = s[0]; b = s[1]; c = s[2]; d = s[3]; e = s[4]; f = s[5]; alpha = (float) s[6]; fillA = (float) s[7]; clip = clips.remove(clips.size() - 1); }

    /** Clip everything drawn until the matching pop() to this local rectangle (intersected with any outer clip). */
    public void clipRect(double x0, double y0, double x1, double y1) {
        double[] q = {tx(x0, y0), ty(x0, y0), tx(x1, y0), ty(x1, y0), tx(x1, y1), ty(x1, y1), tx(x0, y1), ty(x0, y1)};
        if (area(q) < 0) for (int k = 0; k < 2; k++) { double t = q[2 + k]; q[2 + k] = q[6 + k]; q[6 + k] = t; }
        clip = clip == null ? q : clipPoly(q, clip);
    }
    private static double area(double[] p) {
        double s = 0;
        for (int k = 0, n = p.length / 2; k < n; k++) { int j = (k + 1) % n; s += p[2 * k] * p[2 * j + 1] - p[2 * j] * p[2 * k + 1]; }
        return s;
    }
    /** Sutherland-Hodgman: subject polygon cut by a convex clipper of positive area. */
    private static double[] clipPoly(double[] subj, double[] clipper) {
        double[] out = subj;
        int m = clipper.length / 2;
        for (int i = 0; i < m && out.length >= 6; i++) {
            double ax = clipper[2 * i], ay = clipper[2 * i + 1], bx = clipper[2 * ((i + 1) % m)], by = clipper[2 * ((i + 1) % m) + 1];
            int n = out.length / 2, cnt = 0;
            double[] next = new double[out.length + 4];
            for (int k = 0; k < n; k++) {
                int pk = (k + n - 1) % n;
                double cx = out[2 * k], cy = out[2 * k + 1], px = out[2 * pk], py = out[2 * pk + 1];
                double dc = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax), dp = (bx - ax) * (py - ay) - (by - ay) * (px - ax);
                if ((dc >= 0) != (dp >= 0)) {
                    double t = dp / (dp - dc);
                    if (cnt + 2 > next.length) next = Arrays.copyOf(next, next.length * 2);
                    next[cnt++] = px + (cx - px) * t; next[cnt++] = py + (cy - py) * t;
                }
                if (dc >= 0) {
                    if (cnt + 2 > next.length) next = Arrays.copyOf(next, next.length * 2);
                    next[cnt++] = cx; next[cnt++] = cy;
                }
            }
            out = Arrays.copyOf(next, cnt);
        }
        return out.length >= 6 ? out : new double[0];
    }
    public void translate(double x, double y) { e += a * x + c * y; f += b * x + d * y; }
    public void scale(double sx, double sy) { a *= sx; b *= sx; c *= sy; d *= sy; }
    public void scale(double s) { scale(s, s); }
    /** Re-bases the local axes: local x becomes (xx, xy), local y becomes (yx, yy), in the current coordinates (a shear/skew). */
    public void transform(double xx, double xy, double yx, double yy) {
        double na = a * xx + c * xy, nb = b * xx + d * xy, nc = a * yx + c * yy, nd = b * yx + d * yy;
        a = na; b = nb; c = nc; d = nd;
    }
    public void rotate(double deg) {
        double r = Math.toRadians(deg), cs = Math.cos(r), sn = Math.sin(r);
        double na = a * cs + c * sn, nb = b * cs + d * sn, nc = -a * sn + c * cs, nd = -b * sn + d * cs;
        a = na; b = nb; c = nc; d = nd;
    }
    private double tx(double x, double y) { return a * x + c * y + e; }
    private double ty(double x, double y) { return b * x + d * y + f; }
    private double unit() { return Math.sqrt(Math.abs(a * d - b * c)); }

    /* ---- raw output ---- */
    private void vtx(double x, double y, int rgb, float al) {
        int A = (int) (Math.max(0, Math.min(1, al)) * 255);
        if (rec != null) { rec.add((float) x, (float) y, (A << 24) | (rgb & 0xFFFFFF)); return; }
        buf.vertex(pose, (float) x, (float) y, 0).color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, A).endVertex();
    }
    private void quad(double x1, double y1, double x2, double y2, double w, int rgb, float al) {
        if (clip != null) {   // Cyrus-Beck: keep the part of the segment inside the convex clip
            if (clip.length < 6) return;
            double t0 = 0, t1 = 1, dx = x2 - x1, dy = y2 - y1;
            for (int k = 0, n = clip.length / 2; k < n; k++) {
                double ax = clip[2 * k], ay = clip[2 * k + 1], ex = clip[2 * ((k + 1) % n)] - ax, ey = clip[2 * ((k + 1) % n) + 1] - ay;
                double num = ex * (y1 - ay) - ey * (x1 - ax), den = ex * dy - ey * dx;   // inside when num + den*t >= 0
                if (Math.abs(den) < 1e-12) { if (num < 0) return; continue; }
                double t = -num / den;
                if (den > 0) t0 = Math.max(t0, t); else t1 = Math.min(t1, t);
                if (t0 >= t1) return;
            }
            double nx1 = x1 + dx * t0, ny1 = y1 + dy * t0;
            x2 = x1 + dx * t1; y2 = y1 + dy * t1; x1 = nx1; y1 = ny1;
        }
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-6) return;
        double nx = -dy / len * w / 2, ny = dx / len * w / 2;
        vtx(x1 + nx, y1 + ny, rgb, al); vtx(x2 + nx, y2 + ny, rgb, al); vtx(x2 - nx, y2 - ny, rgb, al);
        vtx(x1 + nx, y1 + ny, rgb, al); vtx(x2 - nx, y2 - ny, rgb, al); vtx(x1 - nx, y1 - ny, rgb, al);
    }

    /* ---- strokes ---- */
    /** Single pass for calibrated map strokes. Unlike HUD strokes, these have no implicit halo. */
    void mapLine(double x1,double y1,double x2,double y2,double width,int rgb,float opacity) {
        quad(tx(x1,y1),ty(x1,y1),tx(x2,y2),ty(x2,y2),Math.max(minPx,width*unit()),rgb,opacity*alpha);
    }

    /** Project a pre-triangulated map face without rebuilding an ear-clipping polygon per frame. */
    boolean terrainOnly;
    void mapTriangle(double x0,double y0,double x1,double y1,double x2,double y2,int rgb,float opacity) {
        if(terrainOnly){rgb=0x84ad7f;opacity=.32f;}
        tri(tx(x0,y0),ty(x0,y0),tx(x1,y1),ty(x1,y1),tx(x2,y2),ty(x2,y2),rgb,opacity*alpha);
    }

    public void stroke(double[] pts, boolean closed, double w, int rgb, float al) {
        if (al * alpha <= 0.01f) return;
        int n = pts.length / 2;
        double px = Math.max(w * unit(), minPx);
        for (int pass = 0; pass < 2; pass++) {
            double width = pass == 0 ? Math.max(px * 3, minPx * 3) : px;
            float aa = (pass == 0 ? .22f : 1f) * al * alpha;
            for (int k = 0; k < n - 1 + (closed ? 1 : 0); k++) {
                int j = (k + 1) % n;
                quad(tx(pts[2 * k], pts[2 * k + 1]), ty(pts[2 * k], pts[2 * k + 1]), tx(pts[2 * j], pts[2 * j + 1]), ty(pts[2 * j], pts[2 * j + 1]), width, rgb, aa);
            }
        }
    }
    public void line(double x1, double y1, double x2, double y2, double w, float al) { stroke(new double[]{x1, y1, x2, y2}, false, w, ink, al); }
    public void line(double x1, double y1, double x2, double y2, double w, int rgb, float al) { stroke(new double[]{x1, y1, x2, y2}, false, w, rgb, al); }
    public void dashed(double x1, double y1, double x2, double y2, double dash, double gap, double offset, double w, float al) {
        double len = Math.hypot(x2 - x1, y2 - y1), ux = (x2 - x1) / len, uy = (y2 - y1) / len, period = dash + gap;
        double s = -(((offset % period) + period) % period);
        for (; s < len; s += period) {
            double a0 = Math.max(0, s), a1 = Math.min(len, s + dash);
            if (a1 > a0) line(x1 + ux * a0, y1 + uy * a0, x1 + ux * a1, y1 + uy * a1, w, al);
        }
    }

    /* ---- fills (ear clipping on transformed points) ---- */
    public void fill(double[] pts, int rgb, float al) {
        if (al * alpha <= 0.01f) return;
        int n = pts.length / 2;
        if (n > 1 && pts[0] == pts[2 * n - 2] && pts[1] == pts[2 * n - 1]) n--;
        if (n < 3) return;
        double[] xs = new double[n], ys = new double[n];
        double area = 0;
        for (int k = 0; k < n; k++) { xs[k] = tx(pts[2 * k], pts[2 * k + 1]); ys[k] = ty(pts[2 * k], pts[2 * k + 1]); }
        for (int k = 0; k < n; k++) { int j = (k + 1) % n; area += xs[k] * ys[j] - xs[j] * ys[k]; }
        float aa = al * alpha;
        // Strictly convex quads (rectangles, bands, bars: most HUD fills) split into two triangles straight away: the same pixels as
        // ear clipping covers, without its search and allocations each frame (user 10-24: optimise the contest HUD, same look).
        if (n == 4 && strictlyConvex(xs, ys, area)) {
            tri(xs[0], ys[0], xs[1], ys[1], xs[2], ys[2], rgb, aa);
            tri(xs[0], ys[0], xs[2], ys[2], xs[3], ys[3], rgb, aa);
            return;
        }
        int[] idx = new int[n];
        for (int k = 0; k < n; k++) idx[k] = area > 0 ? k : n - 1 - k;
        int m = n, guard = 0;
        while (m > 3 && guard++ < 4 * n) {
            boolean cut = false;
            for (int k = 0; k < m; k++) {
                int p0 = idx[(k + m - 1) % m], p1 = idx[k], p2 = idx[(k + 1) % m];
                double cross = (xs[p1] - xs[p0]) * (ys[p2] - ys[p0]) - (ys[p1] - ys[p0]) * (xs[p2] - xs[p0]);
                if (cross <= 0) continue;
                boolean inside = false;
                for (int q = 0; q < m && !inside; q++) {
                    int pq = idx[q];
                    if (pq == p0 || pq == p1 || pq == p2) continue;
                    inside = inTri(xs[pq], ys[pq], xs[p0], ys[p0], xs[p1], ys[p1], xs[p2], ys[p2]);
                }
                if (inside) continue;
                tri(xs[p0], ys[p0], xs[p1], ys[p1], xs[p2], ys[p2], rgb, aa);
                System.arraycopy(idx, k + 1, idx, k, m - k - 1);
                m--; cut = true;
                break;
            }
            if (!cut) break;
        }
        if (m == 3) tri(xs[idx[0]], ys[idx[0]], xs[idx[1]], ys[idx[1]], xs[idx[2]], ys[idx[2]], rgb, aa);
    }
    private void tri(double x0, double y0, double x1, double y1, double x2, double y2, int rgb, float aa) {
        if (clip == null) { vtx(x0, y0, rgb, aa); vtx(x1, y1, rgb, aa); vtx(x2, y2, rgb, aa); return; }
        double[] t = {x0, y0, x1, y1, x2, y2};
        if (area(t) < 0) t = new double[]{x0, y0, x2, y2, x1, y1};
        double[] p = clip.length < 6 ? t : clipPoly(t, clip);
        if (clip.length < 6 || p.length < 6) return;
        for (int k = 1; k + 1 < p.length / 2; k++) { vtx(p[0], p[1], rgb, aa); vtx(p[2 * k], p[2 * k + 1], rgb, aa); vtx(p[2 * k + 2], p[2 * k + 3], rgb, aa); }
    }
    /** Every corner turns the same way as the polygon's winding, none straight (a degenerate corner keeps the general path). */
    private static boolean strictlyConvex(double[] xs, double[] ys, double area) {
        if (area == 0) return false;
        for (int k = 0; k < 4; k++) {
            int p0 = (k + 3) % 4, p2 = (k + 1) % 4;
            double cross = (xs[k] - xs[p0]) * (ys[p2] - ys[p0]) - (ys[k] - ys[p0]) * (xs[p2] - xs[p0]);
            if (area > 0 ? cross <= 0 : cross >= 0) return false;
        }
        return true;
    }
    private static boolean inTri(double px, double py, double ax, double ay, double bx, double by, double cx, double cy) {
        double d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by), d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy), d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0, pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }

    /* ---- styles from the demo (sil = 20% fill + .7 outline, dl = .5, thk = 1.15, hot = flame fill) ---- */
    public void sil(String d) { sil(d, fillA, 1f); }
    public void silDark(String d) { sil(d, .06f, 1f); }
    public void sil(String d, float fillA, float al) {
        ThreatPath p = ThreatPath.of(d);
        for (int k = 0; k < p.parts.size(); k++) {
            if (p.closed.get(k)) fill(p.parts.get(k), ink, fillA * al);
            stroke(p.parts.get(k), p.closed.get(k), .7, ink, al);
        }
    }
    public void dl(String d, float al) {
        ThreatPath p = ThreatPath.of(d);
        for (int k = 0; k < p.parts.size(); k++) stroke(p.parts.get(k), p.closed.get(k), .5, ink, al);
    }
    public void dl(String d) { dl(d, .95f); }
    public void rectSil(double x, double y, double w, double h, boolean dark) {
        double[] r = {x, y, x + w, y, x + w, y + h, x, y + h};
        fill(r, ink, dark ? .06f : fillA);
        stroke(r, true, .7, ink, 1f);
    }
    public void circleSil(double cx, double cy, double r) { double[] c = circle(cx, cy, r, r); fill(c, ink, fillA); stroke(c, true, .7, ink, 1f); }
    public void ellipseSil(double cx, double cy, double rx, double ry, float al) { double[] c = circle(cx, cy, rx, ry); fill(c, ink, .2f * al); stroke(c, true, .7, ink, al); }
    public void dot(double cx, double cy, double r) { fill(circle(cx, cy, r, r), ink, 1f); }
    public void hotDot(double cx, double cy, double r, float al) { if (r > 0) fill(circle(cx, cy, r, r), flame, al); }
    public void hotPoly(double[] pts, float al) { fill(pts, flame, al); }
    public void hotRect(double x, double y, double w, double h, float al) { fill(new double[]{x, y, x + w, y, x + w, y + h, x, y + h}, flame, al); }
    public void ring(double cx, double cy, double r, double w, float al) { stroke(circle(cx, cy, r, r), true, w, ink, al); }
    /** Large circle with enough segments to stay round on the world map. */
    public void bigRing(double cx, double cy, double r, double w, int rgb, float al) {
        int n = (int) Math.max(24, Math.min(360, r / 3));
        double[] p = new double[2 * n];
        for (int k = 0; k < n; k++) { double t = k * Math.PI * 2 / n; p[2 * k] = cx + Math.cos(t) * r; p[2 * k + 1] = cy + Math.sin(t) * r; }
        stroke(p, true, w, rgb, al);
    }
    static double[] circle(double cx, double cy, double rx, double ry) {
        int n = 16;
        double[] p = new double[2 * n];
        for (int k = 0; k < n; k++) { double t = k * Math.PI * 2 / n; p[2 * k] = cx + Math.cos(t) * rx; p[2 * k + 1] = cy + Math.sin(t) * ry; }
        return p;
    }
}
