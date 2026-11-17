import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-46 (user 11-17 "扩大街道 还是感觉街道不够宽 导致ai坦克之类的寻路困难"): the streets as a tank sees them. A T-72 is 5 wide and
 * 7 long; the ground AI keeps its centre 3.75 from anything (GV-2's clearance), and turns on the spot within its half diagonal
 * (4.3). Over a town's street cells (the carriageway and pavements: nothing else is counted as ground a tank may take), every
 * cell with something standing on it 1 or 2 over the street (a lamp post, a mast, a tree, a bench, a step higher than a slab) is
 * in the way, as is every cell off the streets:
 * <ul>
 * <li>a street's middle samples where the tank's centre fits (clearance 3.75 to the nearest cell in the way's edge);</li>
 * <li>of those, the ones where it turns on the spot (clearance 4.8: its half diagonal and half a block);</li>
 * <li>the ones joined to the middle of the town (the square) through cells where the centre fits.</li>
 * </ul>
 * From v51 (CITY-46: the side streets 15 wall to wall, the main street 19) every scene: 97 % and more of the samples fit and are
 * joined, 90 % and more turn on the spot (MUT_NARROW_STREETS 66 lays them as before: 11 and 15).
 */
final class CityTankChecks {
    private CityTankChecks() {}

    static final double FIT = 3.75 + 0.5, TURN = 4.3 + 0.5;
    static final boolean WHY = System.getenv("TANK_WHY") != null;

    /** Something a tank cannot drive through, standing on a street cell. */
    static boolean inWay(String b) {
        if (b == null || b.endsWith(":air")) return false;
        String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        if (id.endsWith("_slab") && !b.contains("type=double")) return false;   // a half step: climbed
        if (id.endsWith("_carpet") || id.contains("rail") || id.contains("pressure_plate") || id.endsWith("snow") || id.endsWith("grass") || id.endsWith("fern")
                || id.contains("torch") || id.endsWith("_button") || id.endsWith("tripwire") || id.endsWith("redstone_wire") || id.endsWith("lever")) return false;
        for (String f : new String[]{"dandelion", "poppy", "orchid", "allium", "bluet", "tulip", "daisy", "cornflower", "lily_of_the_valley", "sapling"}) if (id.endsWith(f)) return false;
        return true;
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (plan.size() == 0 || plan.street.isEmpty()) return;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long c : plan.street.keySet()) {
            int x = (int) (c >> 32), z = (int) c;
            x0 = Math.min(x0, x); z0 = Math.min(z0, z); x1 = Math.max(x1, x); z1 = Math.max(z1, z);
        }
        x0 -= 6; z0 -= 6; x1 += 6; z1 += 6;
        int nx = x1 - x0 + 1, nz = z1 - z0 + 1;
        boolean[] free = new boolean[nx * nz];
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), lev = e.getValue();
            if (inWay(plan.get(x, lev + 1, z)) || inWay(plan.get(x, lev + 2, z))) continue;
            free[(x - x0) * nz + (z - z0)] = true;
        }
        // distance from every free cell's centre to the nearest cell in the way (exact, by rings up to 8)
        double[] clear = new double[nx * nz];
        for (int i = 0; i < nx; i++)
            for (int k = 0; k < nz; k++) {
                if (!free[i * nz + k]) continue;
                double best = 9;
                for (int r = 1; r <= 8 && r < best + 1; r++)
                    for (int di = -r; di <= r; di++)
                        for (int dk = -r; dk <= r; dk++) {
                            if (Math.max(Math.abs(di), Math.abs(dk)) != r) continue;
                            int a = i + di, b = k + dk;
                            boolean way = a < 0 || b < 0 || a >= nx || b >= nz || !free[a * nz + b];
                            if (way) best = Math.min(best, Math.hypot(di, dk));
                        }
                clear[i * nz + k] = best;
            }
        // the street's middle samples
        List<int[]> samples = new ArrayList<>();
        int atEdge = 0;
        long seed = CityChecks.seedOf(s.name);
        for (CityPlan.Street st : allStreets(plan))
            for (int i = 0; i < st.n(); i += 2) {
                // not the last 5 at either end: a street's end (a dead end's cap, the town's edge where the road goes on) is not a width
                if (Math.hypot(st.x[i] - st.x[0], st.z[i] - st.z[0]) < 5 || Math.hypot(st.x[i] - st.x[st.n() - 1], st.z[i] - st.z[st.n() - 1]) < 5) continue;
                int x = (int) Math.round(st.x[i]), z = (int) Math.round(st.z[i]);
                if (x < x0 || z < z0 || x > x1 || z > z1 || !plan.street.containsKey(CityPlan.cell(x, z))) continue;
                // nor where the tank's reach crosses the town's edge (as the carriageway check): the street stops there, open land beyond
                boolean edge = false;
                for (int dx = -5; dx <= 5 && !edge; dx++)
                    for (int dz = -5; dz <= 5 && !edge; dz++)
                        if (Math.hypot(dx, dz) <= FIT + 0.5 && Math.hypot(x + dx - s.cx, z + dz - s.cz) > Math.min(p.radius, CityPlanner.edge(p, seed, s.cx, s.cz, s.entry, x + dx, z + dz)) - 1) edge = true;
                if (edge) { atEdge++; continue; }
                samples.add(new int[]{x, z});
            }
        // joined to the square: flood from the fitting cell nearest the town's middle
        int start = -1;
        double sd = 1e9;
        for (int i = 0; i < nx; i++)
            for (int k = 0; k < nz; k++) {
                if (clear[i * nz + k] < FIT) continue;
                double d = Math.hypot(i + x0 - s.cx, k + z0 - s.cz);
                if (d < sd) { sd = d; start = i * nz + k; }
            }
        boolean[] joined = new boolean[nx * nz];
        if (start >= 0) {
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(start);
            joined[start] = true;
            while (!q.isEmpty()) {
                int c = q.poll(), i = c / nz, k = c % nz;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int a = i + d[0], b = k + d[1];
                    if (a < 0 || b < 0 || a >= nx || b >= nz) continue;
                    int j = a * nz + b;
                    if (joined[j] || clear[j] < FIT) continue;
                    joined[j] = true;
                    q.add(j);
                }
            }
        }
        int fit = 0, turn = 0, join = 0;
        Map<String, Integer> why = new TreeMap<>();
        for (int[] c : samples) {
            int j = (c[0] - x0) * nz + (c[1] - z0);
            if (WHY && clear[j] < FIT) {                          // what is in the way nearest a sample the tank does not fit on
                double bd = 9; String what = "?";
                for (int di = -5; di <= 5; di++) for (int dk = -5; dk <= 5; dk++) {
                    int a = c[0] - x0 + di, b = c[1] - z0 + dk;
                    if (a < 0 || b < 0 || a >= nx || b >= nz || free[a * nz + b]) continue;
                    double d = Math.hypot(di, dk);
                    if (d >= bd) continue;
                    bd = d;
                    Integer lev = plan.street.get(CityPlan.cell(c[0] + di, c[1] + dk));
                    if (lev == null) { Integer kind = plan.streetKind.get(CityPlan.cell(c[0] + di, c[1] + dk)); what = "off the street" + (plan.lots.contains(CityPlan.cell(c[0] + di, c[1] + dk)) ? " (a lot)" : "") + (kind != null ? " kind " + kind : ""); }
                    else { String b1 = plan.get(c[0] + di, lev + 1, c[1] + dk), b2 = plan.get(c[0] + di, lev + 2, c[1] + dk); String w = inWay(b1) ? b1 : b2; what = w == null ? "?" : w.replaceAll("\\[.*", ""); }
                }
                why.merge(what, 1, Integer::sum);
            }
            if (clear[j] >= FIT) fit++;
            if (clear[j] >= TURN) turn++;
            if (joined[j]) join++;
        }
        int n = Math.max(1, samples.size());
        if (System.getenv("TANK_MAP") != null) {                   // a picture: black off the streets, red in the way, grey too narrow, orange fits apart, green joined
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(nx, nz, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < nx; i++)
                for (int k = 0; k < nz; k++) {
                    int j = i * nz + k, rgb;
                    boolean st = plan.street.containsKey(CityPlan.cell(i + x0, k + z0));
                    if (!st) rgb = plan.lots.contains(CityPlan.cell(i + x0, k + z0)) ? 0x40406a : s.wet(i + x0, k + z0) ? 0x10305a : 0x101010; else if (!free[j]) rgb = 0xd02020; else if (joined[j]) rgb = 0x30b040; else if (clear[j] >= FIT) rgb = 0xe08020; else rgb = 0x707070;
                    img.setRGB(i, k, rgb);
                }
            for (int[] c : samples) {                              // the samples the tank's centre does not fit on: blue
                int j = (c[0] - x0) * nz + (c[1] - z0);
                if (clear[j] < FIT) img.setRGB(c[0] - x0, c[1] - z0, 0x3060ff);
            }
            try {
                javax.imageio.ImageIO.write(img, "png", new java.io.File(System.getenv("TANK_MAP") + "-" + s.name + ".png"));
                StringBuilder sb = new StringBuilder();                // and what stands in the way, by picture cell
                for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
                    int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), lev = e.getValue();
                    String b1 = plan.get(x, lev + 1, z), b2 = plan.get(x, lev + 2, z);
                    if (inWay(b1) || inWay(b2)) sb.append(x - x0).append(' ').append(z - z0).append(' ').append(inWay(b1) ? b1 : b2).append(" | ").append(b2).append('\n');
                }
                java.nio.file.Files.writeString(java.nio.file.Path.of(System.getenv("TANK_MAP") + "-" + s.name + ".txt"), sb);
            } catch (java.io.IOException ignored) {}
        }
        if (WHY) System.out.println("    " + s.name + " in the way of the samples a tank does not fit on: " + why);
        System.out.printf("  %s CITY-46 tank: %d street samples (%d more by the town's edge), fit %.1f%%, turn %.1f%%, joined %.1f%% (streets %d/%d wide)%n", s.name, samples.size(), atEdge,
                100.0 * fit / n, 100.0 * turn / n, 100.0 * join / n, 2 * p.streetHalf + 1 + 2 * p.pavement, 2 * Math.max(p.streetHalf, p.mainHalf) + 1 + 2 * p.pavement);
        if (p.version < 51) return;
        CityChecks.check(fit * 100 >= n * 97 && join * 100 >= n * 97 && turn * 100 >= n * 90,
                s.name + ": CITY-46 the streets wide enough for a tank: its centre fits on 97% of their middle and all of that joined to the square, it turns on the spot on 90% (fit "
                        + fit + ", joined " + join + ", turns " + turn + " of " + n + ")");
    }

    static List<CityPlan.Street> allStreets(CityPlan plan) {
        List<CityPlan.Street> out = new ArrayList<>(plan.streets);
        return out;
    }
}
