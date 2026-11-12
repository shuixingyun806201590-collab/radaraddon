import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

/**
 * User 11-12 ("现在看地图城市是很明显的规整圆形"): a town as a map sees it - each column's top block, the town's plan over the ground -
 * and how far out the town changes the ground. For each scene: a gz grid "x z y block" (the top non-air block, the plan's or the
 * ground's; water as minecraft:water) from the centre out to the radius + MARGIN, for tools/ai/mc-render/map_view.py; and per ring
 * of 4 blocks (as a fraction of the radius) the share of dry columns the plan writes to, the share it raises or lowers, the share
 * built on (anything standing over the ground).
 * Usage: java CityMapView <out dir> [scene...]   (classpath as test_city_blast.py's)
 */
public class CityMapView {
    static final int MARGIN = 72;

    public static void main(String[] a) throws Exception {
        CityTemplates.all();
        File dir = new File(a[0]);
        dir.mkdirs();
        Set<String> only = new HashSet<>();
        for (int i = 1; i < a.length; i++) only.add(a[i]);
        List<CityChecks.Scene> scenes = new ArrayList<>(CityChecks.scenes());
        Set<String> have = new HashSet<>();
        for (CityChecks.Scene s : scenes) have.add(s.name);
        File[] extra = new File("tools/ai/city-tests/terrain").listFiles((d, n) -> n.startsWith("mc-") && n.endsWith(".bin.gz"));
        if (extra != null) for (File f : extra) if (!have.contains(f.getName().replace(".bin.gz", ""))) scenes.add(CityBlastChecks.wayIn(CityChecks.real(f.getName())));
        for (CityChecks.Scene s : scenes) {
            if (!only.isEmpty() && !only.contains(s.name)) continue;
            CityPlan plan = plan(s);
            if (plan.size() == 0) { System.out.println(s.name + ": empty plan"); continue; }
            map(s, plan, new File(dir, s.name + "-map.txt.gz"));
        }
    }

    /** As CityRoofChecks plans it; a scene named for a capital as the capital (CITY-21: its radius, the airport). */
    static CityPlan plan(CityChecks.Scene s) {
        if (!s.name.contains("capital")) return CityRoofChecks.plan(s);
        CityParams p = new CityParams();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        p.province = CityChecks.PROVINCE.getOrDefault(s.name, 0);
        return CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
    }

    static void map(CityChecks.Scene s, CityPlan plan, File out) throws Exception {
        int R = plan.radius, E = R + MARGIN;
        Map<Long, int[]> col = new HashMap<>();      // column -> {top non-air plan y, lowest plan y, highest plan y}
        Map<Long, String> topBlock = new HashMap<>();
        plan.forEach((x, y, z, st) -> {
            long c = CityPlan.cell(x, z);
            int[] v = col.computeIfAbsent(c, k -> new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE});
            v[1] = Math.min(v[1], y);
            v[2] = Math.max(v[2], y);
            if (!st.equals(CityPlan.AIR) && y > v[0]) { v[0] = y; topBlock.put(c, st); }
        });
        int rings = E / 4 + 1;
        int[] dry = new int[rings], written = new int[rings], moved = new int[rings], built = new int[rings];
        try (PrintWriter w = new PrintWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(out)), StandardCharsets.UTF_8))) {
            w.println("# " + s.name + " " + plan.cx + " " + plan.cz + " " + R);
            for (int x = plan.cx - E; x <= plan.cx + E; x++)
                for (int z = plan.cz - E; z <= plan.cz + E; z++) {
                    double d = Math.hypot(x - plan.cx, z - plan.cz);
                    if (d > E) continue;
                    long c = CityPlan.cell(x, z);
                    int g = s.ground(x, z), wt = s.water(x, z);
                    int[] v = col.get(c);
                    // the column's top as built: the plan's highest non-air block, or the ground (cleared above it by the plan's air)
                    int top = g;
                    String b = wt != Integer.MIN_VALUE && wt > g ? "minecraft:water" : "minecraft:grass_block";
                    if (wt != Integer.MIN_VALUE && wt > g) top = wt;
                    if (v != null) {
                        if (v[0] != Integer.MIN_VALUE && v[0] >= top) { top = v[0]; b = topBlock.get(c); }
                        else if (v[1] <= g && v[2] >= g) {      // the plan cut the column below the ground: its top the first plan block down
                            int y = g;
                            while (y >= v[1] && CityPlan.AIR.equals(plan.get(x, y, z))) y--;
                            String pb = plan.get(x, y, z);
                            top = y;
                            b = pb != null ? pb : "minecraft:dirt";
                        }
                    }
                    w.println(x + " " + z + " " + top + " " + b);
                    int ring = (int) (d / 4);
                    if (wt != Integer.MIN_VALUE && wt > g) continue;
                    dry[ring]++;
                    if (v != null) written[ring]++;
                    if (top != g) moved[ring]++;
                    if (v != null && v[0] > g + 1) built[ring]++;
                }
        }
        StringBuilder sb = new StringBuilder(s.name + " radius " + R + "  d/R: written% moved% built%\n");
        for (int i = 0; i < rings; i++) {
            if (dry[i] == 0) continue;
            double f = i * 4.0 / R;
            if (f < 0.6) continue;
            sb.append(String.format("  %.2f  %3d %3d %3d%n", f, 100 * written[i] / dry[i], 100 * moved[i] / dry[i], 100 * built[i] / dry[i]));
        }
        System.out.print(sb);
    }
}
