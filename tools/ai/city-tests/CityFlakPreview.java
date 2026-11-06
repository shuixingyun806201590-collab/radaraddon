import com.yourname.radaraddon.campaign.city.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;

/** PL-016 S4a previews (java -cp <classes>:src/main/resources CityFlakPreview docs/ai/previews/s4a plain): a town's guns as planned (v38), an older town's put round it, close-ups of a heavy and a light position. */
public class CityFlakPreview {
    public static void main(String[] a) throws Exception {
        File out = new File(a[0]);
        out.mkdirs();
        CityChecks.templates();
        CityChecks.Scene s = null;
        for (CityChecks.Scene q : CityChecks.scenes()) if (q.name.equals(a.length > 1 ? a[1] : "plain")) s = q;
        CityParams p = new CityParams();
        p.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
        CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
        map(s, List.of(plan), plan.radius + 14, new File(out, "s4a-" + s.name + "-guns-map.png"), plan.guns, "v38: " + plan.guns.size() + " guns in the town");
        // an older town: planned without its guns (as before S4a), its 8 put round it afterwards
        CityParams old = new CityParams();
        old.province = p.province;
        old.mutation = CityParams.MUT_FLAK_CAPITAL_ONLY;
        CityPlan before = CityPlanner.plan(s, old, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
        List<int[]> sites = CityFlakRetrofit.sites(s, s.cx, s.cz, before.radius, (x, z) -> false);
        CityPlan retro = CityFlakRetrofit.build(s, s.cx, s.cz, before.radius, sites);
        map(s, List.of(before, retro), before.radius + CityFlakRetrofit.RING_OUT + 10, new File(out, "s4a-" + s.name + "-retrofit-map.png"), retro.guns, "built before S4a: " + retro.guns.size() + " guns put round it");
        // close-ups
        for (int kind = 0; kind <= 1; kind++)
            for (int[] f : plan.flak) if (f[0] == kind) { iso(s, plan, f[1], f[2], 12, new File(out, "s4a-" + (kind == 0 ? "heavy" : "light") + "-iso.png"), plan.guns); break; }
        System.out.println("previews in " + out);
    }

    static Map<Long, String> world(List<CityPlan> plans) {
        Map<Long, String> w = new HashMap<>();
        for (CityPlan pl : plans) pl.forEach((x, y, z, id) -> w.put(CityPreview.key(x, y, z), id));
        return w;
    }

    static String at(CityChecks.Scene s, Map<Long, String> w, int x, int y, int z) {
        String id = w.get(CityPreview.key(x, y, z));
        if (id != null) return id;
        if (y <= s.ground(x, z)) return y == s.ground(x, z) ? "minecraft:grass_block" : "minecraft:dirt";
        int wl = s.water(x, z);
        return wl != Integer.MIN_VALUE && y <= wl ? "minecraft:water" : null;
    }

    static void map(CityChecks.Scene s, List<CityPlan> plans, int r, File file, List<int[]> guns, String title) throws Exception {
        Map<Long, String> w = world(plans);
        int sc = 3, size = 2 * r + 1;
        BufferedImage img = new BufferedImage(size * sc, size * sc + 30, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE); g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int wx = s.cx + x, wz = s.cz + z, gr = s.ground(wx, wz);
                Color c = null;
                for (int y = gr + 30; y >= gr - 16 && c == null; y--) { String id = at(s, w, wx, y, wz); if (id != null && !id.equals(CityPlan.AIR)) c = CityPreview.colour(id); }
                if (c == null) c = Color.BLACK;
                g.setColor(c);
                g.fillRect((x + r) * sc, (z + r) * sc + 30, sc, sc);
            }
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(255, 255, 255, 160));
        int rad = plans.get(0).radius;
        g.drawOval((r - rad) * sc, (r - rad) * sc + 30, 2 * rad * sc, 2 * rad * sc);
        for (int[] gun : guns) {
            int px = (gun[0] - s.cx + r) * sc, pz = (gun[2] - s.cz + r) * sc + 30;
            g.setColor(gun[3] == 0 ? new Color(220, 30, 30) : new Color(255, 150, 0));
            g.fillOval(px - 6, pz - 6, 12, 12);
            g.setColor(Color.BLACK);
            g.drawOval(px - 6, pz - 6, 12, 12);
        }
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString(s.name + " - " + title + " (red: heavy gun, orange: autocannon)", 8, 22);
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    static void iso(CityChecks.Scene s, CityPlan plan, int cx, int cz, int r, File file, List<int[]> guns) throws Exception {
        Map<Long, String> w = world(List.of(plan));
        List<int[]> vis = new ArrayList<>();
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) {
                int gr = s.ground(x, z);
                for (int y = gr - 4; y <= gr + 14; y++) {
                    String id = at(s, w, x, y, z);
                    if (id == null || id.equals(CityPlan.AIR) || CityPreview.colour(id) == null) continue;
                    String up = at(s, w, x, y + 1, z), e = at(s, w, x + 1, y, z), so = at(s, w, x, y, z + 1);
                    if (empty(up) || empty(e) || empty(so)) vis.add(new int[]{x, y, z});
                }
            }
        vis.sort(Comparator.<int[]>comparingInt(q -> q[0] + q[2]).thenComparingInt(q -> q[1]));
        int t = 14, size = 2 * r + 1, wd = size * 2 * t + 80, hg = size * t + 30 * t + 80;
        BufferedImage img = new BufferedImage(wd, hg, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(200, 220, 235)); g.fillRect(0, 0, wd, hg);
        int y0 = s.ground(cx, cz);
        Set<Long> muzzles = new HashSet<>();
        for (int[] gun : guns) muzzles.add(CityPreview.key(gun[0], gun[1], gun[2]));
        for (int[] q : vis) {
            Color c = CityPreview.colour(at(s, w, q[0], q[1], q[2]));
            int x = q[0] - cx, z = q[2] - cz, y = q[1] - y0;
            int sx = wd / 2 + (x - z) * t, sy = 40 + (x + z + 2 * r) * t / 2 + (20 - y) * t;
            g.setColor(c); g.fill(new Polygon(new int[]{sx, sx + t, sx, sx - t}, new int[]{sy - t / 2, sy, sy + t / 2, sy}, 4));
            g.setColor(c.darker()); g.fill(new Polygon(new int[]{sx - t, sx, sx, sx - t}, new int[]{sy, sy + t / 2, sy + t / 2 + t, sy + t}, 4));
            g.setColor(c.darker().darker()); g.fill(new Polygon(new int[]{sx, sx + t, sx + t, sx}, new int[]{sy + t / 2, sy, sy + t, sy + t / 2 + t}, 4));
        }
        for (int[] gun : guns) {                                       // the muzzle: where the shells are made
            if (Math.abs(gun[0] - cx) > r || Math.abs(gun[2] - cz) > r) continue;
            int x = gun[0] - cx, z = gun[2] - cz, y = gun[1] - y0;
            int sx = wd / 2 + (x - z) * t, sy = 40 + (x + z + 2 * r) * t / 2 + (20 - y) * t;
            g.setColor(new Color(255, 40, 40)); g.setStroke(new BasicStroke(3f)); g.drawOval(sx - t, sy - t, 2 * t, 2 * t);
        }
        g.setColor(Color.BLACK); g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString(file.getName().contains("heavy") ? "heavy position (8.8 cm style), muzzle circled" : "light pair (2 cm twin style), muzzles circled", 10, 26);
        g.dispose();
        ImageIO.write(img, "png", file);
    }

    static boolean empty(String id) {
        return id == null || id.equals(CityPlan.AIR) || CityPreview.colour(id) == null;
    }
}
