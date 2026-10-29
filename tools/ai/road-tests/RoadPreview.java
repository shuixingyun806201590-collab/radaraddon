import com.yourname.radaraddon.campaign.road.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/** Top-down PNG of a scene with its planned roads (hillshade, water, no-go circles, houses, pavement coloured by kind, vertices). */
public final class RoadPreview {
    private RoadPreview() {}

    public static void render(RoadScene s, RoadGraph g, RoadParams p, File out, int scale) throws IOException {
        int w = s.size / scale, h = s.size / scale;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int v : s.floor) { min = Math.min(min, v); max = Math.max(max, v); }
        for (int px = 0; px < w; px++)
            for (int pz = 0; pz < h; pz++) {
                int x = px * scale, z = pz * scale;
                int f = s.floor(x, z), sw = s.surface(x, z);
                int rgb;
                if (sw > f) { int d = Math.min(8, sw - f); rgb = rgb(40 + 10 * (8 - d), 90 + 10 * (8 - d), 200); }
                else {
                    double t = (f - min) / (double) Math.max(1, max - min);
                    int dx = s.floor(x + scale, z) - f, dz = s.floor(x, z + scale) - f;
                    double shade = Math.max(0.55, Math.min(1.25, 1 + 0.08 * (dx - dz)));
                    int r = (int) ((70 + 120 * t) * shade), gg = (int) ((120 + 80 * (1 - t)) * shade), b = (int) ((50 + 40 * t) * shade);
                    if (s.trees.containsKey(RoadScene.key(x, z))) { r = r * 2 / 3; gg = gg * 5 / 6; b = b * 2 / 3; }
                    rgb = rgb(r, gg, b);
                }
                if (s.keep.contains(RoadScene.key(x, z))) rgb = rgb(60, 60, 60);
                if (s.area.blocked(x, z) && x >= 0 && z >= 0 && x < s.size && z < s.size) rgb = blend(rgb, rgb(220, 40, 40), 0.35);
                img.setRGB(px, pz, rgb);
            }
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int i = 0; i < line.n; i++) {
                byte k = line.kind[i];
                int c = switch (k) {
                    case RoadKind.BRIDGE -> rgb(255, 255, 255);
                    case RoadKind.VIADUCT -> rgb(220, 220, 240);
                    case RoadKind.CUT -> rgb(150, 110, 70);
                    case RoadKind.FILL, RoadKind.CAUSEWAY -> rgb(230, 190, 120);
                    case RoadKind.APRON -> rgb(255, 200, 0);
                    case RoadKind.GAP -> rgb(255, 0, 255);
                    default -> rgb(205, 170, 110);
                };
                double nx = -line.dz[i], nz = line.dx[i];
                for (int l = -p.halfWidth; l <= p.halfWidth; l++) {
                    int x = (int) Math.round(line.x[i] + nx * l) / scale, z = (int) Math.round(line.z[i] + nz * l) / scale;
                    if (x >= 0 && z >= 0 && x < w && z < h) img.setRGB(x, z, c);
                }
                if (scale > 1) { int x = line.x[i] / scale, z = line.z[i] / scale; if (x >= 0 && z >= 0 && x < w && z < h) img.setRGB(x, z, c); }
            }
        }
        for (RoadVertex v : g.vertices) {
            int c = v.kind == RoadVertex.GATE ? rgb(0, 255, 255) : v.kind == RoadVertex.DEPOT ? rgb(0, 200, 0) : rgb(255, 40, 40);
            int r = Math.max(3, 8 / scale);
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    int x = v.x / scale + dx, z = v.z / scale + dz;
                    if (dx * dx + dz * dz <= r * r && x >= 0 && z >= 0 && x < w && z < h) img.setRGB(x, z, c);
                }
        }
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
    }

    static int rgb(int r, int g, int b) {
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static int blend(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return rgb(r, g, bl);
    }
}
