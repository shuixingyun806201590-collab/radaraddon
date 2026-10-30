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
