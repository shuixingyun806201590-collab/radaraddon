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

/**
 * 2D vector canvas for the threat HUD: SVG-like affine stack, strokes as quads with a soft glow pass,
 * concave fills by ear clipping. Coordinates are icon units; the base transform maps them to GUI pixels.
 */
public final class ThreatCanvas {
    private final Matrix4f pose;
    private final float minPx;
    private final ArrayDeque<double[]> stack = new ArrayDeque<>();
    private double a = 1, b = 0, c = 0, d = 1, e = 0, f = 0;
    private BufferBuilder buf;
    public float alpha = 1;
    public int ink = 0xFFB15C, flame = 0xFFF1C4;

    public ThreatCanvas(Matrix4f pose, float minPx) { this.pose = pose; this.minPx = minPx; }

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
    public void push() { stack.push(new double[]{a, b, c, d, e, f, alpha}); }
    public void pop() { double[] s = stack.pop(); a = s[0]; b = s[1]; c = s[2]; d = s[3]; e = s[4]; f = s[5]; alpha = (float) s[6]; }
    public void translate(double x, double y) { e += a * x + c * y; f += b * x + d * y; }
    public void scale(double sx, double sy) { a *= sx; b *= sx; c *= sy; d *= sy; }
    public void scale(double s) { scale(s, s); }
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
        buf.vertex(pose, (float) x, (float) y, 0).color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, A).endVertex();
    }
    private void quad(double x1, double y1, double x2, double y2, double w, int rgb, float al) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-6) return;
        double nx = -dy / len * w / 2, ny = dx / len * w / 2;
        vtx(x1 + nx, y1 + ny, rgb, al); vtx(x2 + nx, y2 + ny, rgb, al); vtx(x2 - nx, y2 - ny, rgb, al);
        vtx(x1 + nx, y1 + ny, rgb, al); vtx(x2 - nx, y2 - ny, rgb, al); vtx(x1 - nx, y1 - ny, rgb, al);
    }

    /* ---- strokes ---- */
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
        int[] idx = new int[n];
        for (int k = 0; k < n; k++) idx[k] = area > 0 ? k : n - 1 - k;
        int m = n, guard = 0;
        float aa = al * alpha;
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
                vtx(xs[p0], ys[p0], rgb, aa); vtx(xs[p1], ys[p1], rgb, aa); vtx(xs[p2], ys[p2], rgb, aa);
                System.arraycopy(idx, k + 1, idx, k, m - k - 1);
                m--; cut = true;
                break;
            }
            if (!cut) break;
        }
        if (m == 3) { vtx(xs[idx[0]], ys[idx[0]], rgb, aa); vtx(xs[idx[1]], ys[idx[1]], rgb, aa); vtx(xs[idx[2]], ys[idx[2]], rgb, aa); }
    }
    private static boolean inTri(double px, double py, double ax, double ay, double bx, double by, double cx, double cy) {
        double d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by), d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy), d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0, pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }

    /* ---- styles from the demo (sil = 20% fill + .7 outline, dl = .5, thk = 1.15, hot = flame fill) ---- */
    public void sil(String d) { sil(d, .20f, 1f); }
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
        fill(r, ink, dark ? .06f : .20f);
        stroke(r, true, .7, ink, 1f);
    }
    public void circleSil(double cx, double cy, double r) { double[] c = circle(cx, cy, r, r); fill(c, ink, .2f); stroke(c, true, .7, ink, 1f); }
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
    private static double[] circle(double cx, double cy, double rx, double ry) {
        int n = 16;
        double[] p = new double[2 * n];
        for (int k = 0; k < n; k++) { double t = k * Math.PI * 2 / n; p[2 * k] = cx + Math.cos(t) * rx; p[2 * k + 1] = cy + Math.sin(t) * ry; }
        return p;
    }
}
