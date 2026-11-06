import com.yourname.radaraddon.campaign.city.*;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;

/** CITY-1 previews: a top-down map and an isometric view of the planned blocks on the scene's ground (flat colours, shaded faces). */
final class CityPreview {
    private CityPreview() {}

    static Color colour(String id) {
        if (id == null) return null;
        String s = id.replace("minecraft:", "");
        int b = s.indexOf('[');
        if (b >= 0) s = s.substring(0, b);
        if (s.equals("air")) return null;
        if (s.equals("water")) return new Color(50, 90, 170);
        if (s.contains("glass")) return new Color(170, 210, 230);
        if (s.contains("door")) return new Color(120, 85, 50);
        if (s.contains("lantern")) return new Color(255, 210, 90);
        if (s.contains("bell")) return new Color(230, 190, 60);
        if (s.contains("wool")) return s.startsWith("red") ? new Color(180, 50, 45) : s.startsWith("blue") ? new Color(50, 70, 170) : s.startsWith("green") ? new Color(70, 130, 50) : new Color(220, 200, 60);
        // CITY-6 Rotterdam materials
        if (s.contains("calcite") || s.contains("quartz") || s.contains("diorite") || s.contains("limestone")) return new Color(225, 222, 212);
        if (s.contains("mangrove")) return new Color(125, 50, 40);
        if (s.contains("copper") || s.contains("prismarine")) return new Color(80, 150, 125);
        if (s.contains("leaves") || s.contains("azalea") || s.contains("tulip") || s.contains("potted")) return new Color(70, 120, 45);
        if (s.contains("red_terracotta")) return new Color(145, 62, 48);
        if (s.contains("brown_terracotta")) return new Color(105, 70, 50);
        if (s.contains("glazed_terracotta")) return new Color(190, 200, 205);
        if (s.contains("birch")) return new Color(200, 185, 130);
        if (s.contains("blackstone") || s.contains("black_concrete")) return new Color(40, 38, 42);
        if (s.contains("yellow_concrete")) return new Color(235, 190, 40);
        if (s.contains("bed") || s.contains("carpet") || s.contains("banner")) return new Color(170, 60, 55);
        if (s.contains("mud_brick")) return new Color(140, 105, 80);
        if (s.equals("bricks") || s.startsWith("brick")) return new Color(150, 75, 60);
        if (s.contains("deepslate")) return new Color(65, 65, 72);
        if (s.contains("dark_oak")) return new Color(70, 48, 28);
        if (s.contains("spruce")) return new Color(110, 80, 50);
        if (s.contains("oak")) return new Color(165, 130, 80);
        if (s.contains("white_terracotta") || s.contains("white_concrete")) return new Color(215, 205, 195);
        if (s.contains("light_gray_terracotta")) return new Color(150, 130, 120);
        if (s.contains("mossy")) return new Color(105, 120, 95);
        if (s.contains("polished_andesite")) return new Color(140, 145, 145);
        if (s.contains("andesite")) return new Color(125, 125, 125);
        if (s.contains("smooth_stone")) return new Color(170, 170, 170);
        if (s.contains("cobblestone")) return new Color(115, 115, 115);
        if (s.contains("stone_brick")) return new Color(130, 130, 130);
        if (s.contains("grass")) return new Color(95, 150, 65);
        if (s.contains("dirt")) return new Color(130, 95, 65);
        return new Color(160, 160, 160);
    }

    static void render(CityChecks.Scene s, CityPlan plan, File base) throws Exception {
        int r = plan.radius + 10, size = 2 * r + 1;
        // final world: terrain columns, then the plan's writes on top
        Map<Long, String> world = new HashMap<>();
        int[][] top = new int[size][size];
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int wx = s.cx + x, wz = s.cz + z, g = s.ground(wx, wz);
                top[x + r][z + r] = g;
            }
        plan.forEach((x, y, z, id) -> world.put(key(x, y, z), id));
        // top-down
        int sc = 3;
        BufferedImage map = new BufferedImage(size * sc, size * sc, BufferedImage.TYPE_INT_RGB);
        Graphics2D gm = map.createGraphics();
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int wx = s.cx + x, wz = s.cz + z, g = top[x + r][z + r];
                Color c = null;
                int y0 = g;
                // the first block from above after the plan (planned air below the ground is dug out: look on down, CITY-5 dock)
                for (int y = g + 30; y >= g - 16 && c == null; y--) {
                    c = colour(blockAt(world, top, s, r, wx, y, wz));
                    y0 = y;
                }
                if (c == null) c = Color.BLACK;
                double shade = 0.75 + Math.max(-0.25, Math.min(0.25, (y0 - 70) / 60.0));
                gm.setColor(new Color(clamp(c.getRed() * shade), clamp(c.getGreen() * shade), clamp(c.getBlue() * shade)));
                gm.fillRect((x + r) * sc, (z + r) * sc, sc, sc);
            }
        gm.dispose();
        ImageIO.write(map, "png", new File(base.getPath() + "-map.png"));
        // isometric: visible blocks only (a face shows when its neighbour on that side is empty)
        List<int[]> vis = new ArrayList<>();
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int wx = s.cx + x, wz = s.cz + z, g = top[x + r][z + r];
                for (int y = g - 6; y <= g + 32; y++) {
                    String id = blockAt(world, top, s, r, wx, y, wz);
                    if (colour(id) == null) continue;
                    if (colour(blockAt(world, top, s, r, wx, y + 1, wz)) == null || colour(blockAt(world, top, s, r, wx + 1, y, wz)) == null || colour(blockAt(world, top, s, r, wx, y, wz + 1)) == null)
                        vis.add(new int[]{wx, y, wz});
                }
            }
        vis.sort(Comparator.<int[]>comparingInt(q -> q[0] + q[2]).thenComparingInt(q -> q[1]));
        int t = 3, w = size * 2 * t + 40, hgt = size * t + 70 * t + 40;
        BufferedImage iso = new BufferedImage(w, hgt, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = iso.createGraphics();
        g2.setColor(new Color(200, 220, 235));
        g2.fillRect(0, 0, w, hgt);
        for (int[] q : vis) {
            String id = blockAt(world, top, s, r, q[0], q[1], q[2]);
            Color c = colour(id);
            int x = q[0] - s.cx, z = q[2] - s.cz, y = q[1] - 60;
            int sx = w / 2 + (x - z) * t, sy = 40 + (x + z + 2 * r) * t / 2 + (70 - y) * t - 30 * t;
            Polygon topF = new Polygon(new int[]{sx, sx + t, sx, sx - t}, new int[]{sy - t / 2, sy, sy + t / 2, sy}, 4);
            Polygon left = new Polygon(new int[]{sx - t, sx, sx, sx - t}, new int[]{sy, sy + t / 2, sy + t / 2 + t, sy + t}, 4);
            Polygon right = new Polygon(new int[]{sx, sx + t, sx + t, sx}, new int[]{sy + t / 2, sy, sy + t, sy + t / 2 + t}, 4);
            g2.setColor(c); g2.fill(topF);
            g2.setColor(c.darker()); g2.fill(left);
            g2.setColor(c.darker().darker()); g2.fill(right);
        }
        g2.dispose();
        ImageIO.write(iso, "png", new File(base.getPath() + "-iso.png"));
        if (System.getProperty("city.blocks") != null) {
            dump(world, top, s, r, new File(System.getProperty("city.blocks"), base.getName() + "-blocks.txt.gz"));
            if (!plan.railCurves.isEmpty()) curves(plan, s, new File(System.getProperty("city.blocks"), base.getName() + "-curves.json"));
        }
    }

    /** CITY-28: the freight line's Create curves (JSON, relative to the centre, as RailChecks writes them) for mc-render --curves. */
    static void curves(CityPlan plan, CityChecks.Scene s, File out) throws Exception {
        StringBuilder js = new StringBuilder("[");
        for (double[] c : plan.railCurves) {
            if (js.length() > 1) js.append(",");
            js.append(String.format(java.util.Locale.ROOT, "{\"s1\":[%.4f,%.4f,%.4f],\"s2\":[%.4f,%.4f,%.4f],\"a1\":[%.6f,0,%.6f],\"a2\":[%.6f,0,%.6f],\"track\":\"%s\"}",
                    c[6] - s.cx, c[7], c[8] - s.cz, c[9] - s.cx, c[10], c[11] - s.cz, c[12], c[13], c[14], c[15], CityStation.TRACK_BLOCK));
        }
        java.nio.file.Files.writeString(out.toPath(), js.append("]").toString());
        if (plan.siding != null) {   // the siding's middle, for a preview's crop
            int[] sd = plan.siding;
            java.nio.file.Files.writeString(new File(out.getPath().replace("-curves.json", "-siding.txt")).toPath(),
                    (sd[0] + com.yourname.radaraddon.campaign.rail.RailGeom.DX[sd[2]] * sd[3] / 2 - s.cx) + " " + (sd[1] + com.yourname.radaraddon.campaign.rail.RailGeom.DZ[sd[2]] * sd[3] / 2 - s.cz));
        }
    }

    /** CITY-7: every visible block (terrain surface included) as "x y z state" lines for tools/ai/mc-render (textured previews). */
    static void dump(Map<Long, String> world, int[][] top, CityChecks.Scene s, int r, File out) throws Exception {
        out.getParentFile().mkdirs();
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(out)), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) {
                    int wx = s.cx + x, wz = s.cz + z, g = top[x + r][z + r];
                    for (int y = Math.min(g, 63) - 4; y <= g + 64; y++) {
                        String id = blockAt(world, top, s, r, wx, y, wz);
                        if (id == null || id.endsWith("air")) continue;
                        if (!id.contains(":")) id = "minecraft:" + id;
                        w.write(x + " " + y + " " + z + " " + id + "\n");
                    }
                }
        }
    }

    /** The block at a position after the plan: the plan's write, else terrain (water up to 63, grass top, dirt, stone). */
    static String blockAt(Map<Long, String> world, int[][] top, CityChecks.Scene s, int r, int x, int y, int z) {
        String id = world.get(key(x, y, z));
        if (id != null) return id;
        int lx = x - s.cx + r, lz = z - s.cz + r;
        if (lx < 0 || lz < 0 || lx >= top.length || lz >= top.length) return null;
        int g = top[lx][lz];
        if (y > g) return (y <= 63 && (s.wet(x, z) || g < 63)) || (s.wet(x, z) && y <= s.water(x, z)) ? "water" : null;
        return y == g ? "minecraft:grass_block" : y > g - 3 ? "minecraft:dirt" : "minecraft:stone";
    }

    static long key(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
    }

    static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, v));
    }
}
