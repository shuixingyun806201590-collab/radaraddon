import com.yourname.radaraddon.campaign.road.*;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * RD-3 side elevation of what the builder lays on one edge (offline, synthetic ground): ground and water along the centerline,
 * then every op projected onto the road's length (interior first, the outer face last so it stays visible), 3 px per block.
 * Usage: java RoadElevation outDir. Writes rd3-island-bridge.png (tall arch sea bridge), rd3-strait-truss.png (steel truss) and rd3-ridge-tunnel.png.
 */
public final class RoadElevation {
    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "docs/ai/previews/rd1-roads");
        dir.mkdirs();
        RoadParams p = new RoadParams();
        for (RoadScene s : RoadChecks.scenes()) {
            if (!s.name.equals("island") && !s.name.equals("ridge") && !s.name.equals("strait")) continue;
            RoadGraph g = RoadChecks.plan(s, p, null);
            RoadEdge best = null;
            int bestScore = -1;
            for (RoadEdge e : g.edges) {
                if (!e.usable()) continue;
                int score = s.name.equals("ridge") ? e.cutBlocks : e.bridgeBlocks;
                if (score > bestScore) { bestScore = score; best = e; }
            }
            if (best != null) render(s, best, p, new File(dir, s.name.equals("island") ? "rd3-island-bridge.png" : s.name.equals("strait") ? "rd3-strait-truss.png" : "rd3-ridge-tunnel.png"));
        }
        for (RoadScene s : RoadChecks.scenes()) if (s.name.equals("hills")) crossSection(s, RoadChecks.plan(s, p, null), p, new File(dir, "rd3-hill-cut.png"));
    }

    /**
     * RD-3 round 6: cross-section of the deepest open cut in the hills scene, 8 px per block: natural ground (green, removed ground
     * drawn pale), then the road's ops in the plane across the road at that sample.
     */
    static void crossSection(RoadScene s, RoadGraph g, RoadParams p, File out) throws Exception {
        RoadEdge be = null;
        int bi = -1, bd = -1;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 8; i + 8 < line.n; i++) {
                if (line.kind[i] != RoadKind.CUT && line.kind[i] != RoadKind.GROUND) continue;
                double nx = -line.dz[i], nz = line.dx[i];
                int side = Math.max(s.floor((int) Math.round(line.x[i] + nx * 6), (int) Math.round(line.z[i] + nz * 6)), s.floor((int) Math.round(line.x[i] - nx * 6), (int) Math.round(line.z[i] - nz * 6))) - line.y[i];
                if (side > bd && side < p.clearance + p.tunnelCover) { bd = side; bi = i; be = e; }
            }
        }
        if (be == null) return;
        RoadLine line = RoadCenterline.build(be, p);
        double nx = -line.dz[bi], nz = line.dx[bi];
        int half = 30, y0 = line.y[bi];
        java.util.Map<Long, Integer> ops = new java.util.HashMap<>();
        int sec = bi / RoadSection.SECTION;
        for (int sc = Math.max(0, sec - 1); sc <= Math.min(line.sections(RoadSection.SECTION) - 1, sec + 1); sc++)
            RoadSection.ops(line, sc, p, s, be.id * 977L, (x, y, z, kind, lateral) -> ops.merge(RoadChecks.key3(x, y, z), kind, (a, b) -> a == RoadKind.OP_CLEAR ? b : a));
        int top = y0;
        for (int l = -half; l <= half; l++) top = Math.max(top, s.floor((int) Math.round(line.x[bi] + nx * l), (int) Math.round(line.z[bi] + nz * l)));
        int minY = y0 - 6, maxY = Math.min(y0 + 34, top + 4), px = 8;
        BufferedImage img = new BufferedImage((2 * half + 1) * px, (maxY - minY + 1) * px, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        gr.setColor(new Color(170, 205, 240));
        gr.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int l = -half; l <= half; l++) {
            int x = (int) Math.round(line.x[bi] + nx * l), z = (int) Math.round(line.z[bi] + nz * l), f = s.floor(x, z);
            for (int y = minY; y <= maxY; y++) {
                Integer k = ops.get(RoadChecks.key3(x, y, z));
                Color c = null;
                if (k != null && k != RoadKind.OP_CLEAR) c = color(k, y, 63);
                else if (y < f) c = k != null ? new Color(225, 235, 215) : (y == f - 1 ? new Color(95, 150, 70) : new Color(130, 100, 70));
                if (c == null) continue;
                gr.setColor(c);
                gr.fillRect((l + half) * px, (maxY - y) * px, px - 1, px - 1);
            }
        }
        gr.dispose();
        ImageIO.write(img, "png", out);
        System.out.println("wrote " + out + " (edge " + be.id + " sample " + bi + ", bank " + bd + " over the road)");
    }

    static Color color(int kind, int y, int sea) {
        if (kind == RoadKind.OP_PIER) return y < sea - 1 ? new Color(70, 70, 80) : new Color(128, 128, 128);
        if (kind == RoadKind.OP_DECK || kind == RoadKind.OP_LINING || kind == RoadKind.OP_PORTAL) return new Color(150, 150, 150);
        if (kind == RoadKind.OP_PORTAL_TRIM) return new Color(205, 205, 205);
        if (kind == RoadKind.OP_TRUSS_CHORD) return new Color(200, 110, 70);
        if (kind == RoadKind.OP_TRUSS_WEB) return new Color(60, 60, 66);
        if (kind == RoadKind.OP_GIRDER) return new Color(80, 80, 88);
        if (kind == RoadKind.OP_RAIL) return new Color(120, 120, 120);
        if (kind == RoadKind.OP_POST) return new Color(175, 170, 160);
        if (kind == RoadKind.OP_LANTERN || kind == RoadKind.OP_LIGHT) return new Color(255, 200, 80);
        if (kind >= RoadKind.OP_STAIR_TOP && kind <= RoadKind.OP_SLAB_TOP) return new Color(140, 140, 140);
        if (kind == RoadKind.OP_SURFACE || kind == RoadKind.OP_SURFACE_EDGE) return new Color(170, 140, 90);
        if (kind == RoadKind.OP_SHOULDER || kind == RoadKind.OP_FILL) return new Color(120, 95, 60);
        if (kind == RoadKind.OP_WALL || kind == RoadKind.OP_DRAIN) return new Color(105, 105, 105);
        return null; // clears are drawn as missing ground
    }

    static void render(RoadScene s, RoadEdge e, RoadParams p, File out) throws Exception {
        RoadLine line = RoadCenterline.build(e, p);
        List<int[]> ops = new ArrayList<>();
        for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++)
            RoadSection.ops(line, sec, p, s, e.id * 977L, (x, y, z, kind, lateral) -> ops.add(new int[]{x, y, z, kind, lateral}));
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int i = 0; i < line.n; i++) { minY = Math.min(minY, s.floor(line.x[i], line.z[i])); maxY = Math.max(maxY, Math.max(line.y[i] + 14, s.floor(line.x[i], line.z[i]) + 8)); }
        minY -= 4;
        int px = 3, w = line.n * px, h = (maxY - minY + 1) * px;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D gr = img.createGraphics();
        gr.setColor(new Color(170, 205, 240));
        gr.fillRect(0, 0, w, h);
        int sea = 63;
        java.util.Set<Long> cleared = new java.util.HashSet<>();
        for (int[] o : ops) if (o[3] == RoadKind.OP_CLEAR && o[4] <= p.halfWidth) cleared.add(((long) nearest(line, o[0], o[2]) << 20) | (o[1] & 0xfffff));
        for (int i = 0; i < line.n; i++) {
            int f = s.floor(line.x[i], line.z[i]), su = s.surface(line.x[i], line.z[i]);
            for (int y = minY; y <= maxY; y++) {
                Color c = null;
                if (y < f && !cleared.contains(((long) i << 20) | (y & 0xfffff))) c = new Color(95, 130, 70);
                else if (y >= f && y < su) c = new Color(60, 110, 200);
                if (c != null) { gr.setColor(c); gr.fillRect(i * px, (maxY - y) * px, px, px); }
            }
        }
        ops.sort((a, b) -> Integer.compare(a[4], b[4]));
        for (int[] o : ops) {
            Color c = color(o[3], o[1], sea);
            if (c == null) continue;
            int i = nearest(line, o[0], o[2]);
            gr.setColor(c);
            gr.fillRect(i * px, (maxY - o[1]) * px, px, px);
        }
        gr.dispose();
        ImageIO.write(img, "png", out);
        System.out.println("wrote " + out + " (" + line.n + " samples, " + ops.size() + " ops)");
    }

    static int nearest(RoadLine line, int x, int z) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < line.n; i++) { double d = (line.x[i] - x) * (double) (line.x[i] - x) + (line.z[i] - z) * (double) (line.z[i] - z); if (d < bd) { bd = d; best = i; } }
        return best;
    }
}
