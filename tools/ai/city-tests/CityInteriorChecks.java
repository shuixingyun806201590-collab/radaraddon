import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-15 gates (user 11-03: "建筑物内内饰缺少和单一 有些结构都有点问题 楼梯卡墙或者门后就是堵墙", and a turned house's door in its
 * corner with a way round it): over every template in its own frame and over every planned scene -
 * every door gets through (feet and head free on both sides), no door can be walked round at its level within 4 blocks, every
 * staircase (two or more wooden stairs stepping up one way under a roof) has headroom over each stair, a landing at its top and a
 * way onto its foot; the templates furnished (each street house with furniture, many kinds across them); the turned houses with a
 * stair when they have upper storeys and with furniture.
 */
final class CityInteriorChecks {
    interface Blocks { String at(int x, int y, int z); }

    static final String[] DIRS = {"north", "east", "south", "west"};
    static final int[][] D = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    static boolean open(String b) {
        if (b == null || b.endsWith(":air")) return true;
        String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        if (id.endsWith("_carpet") || id.contains("pressure_plate") || id.contains("rail") || id.contains("torch") || id.endsWith("_sign") || id.endsWith("_banner")
                || id.endsWith("_button") || id.endsWith("lever") || id.equals("minecraft:grass") || id.endsWith("fern") || id.contains("tripwire") || id.equals("minecraft:redstone_wire")
                || id.endsWith("vine") || id.endsWith("ladder") || id.endsWith("_door") || id.endsWith("sapling") || id.equals("minecraft:light")
                || id.endsWith("wheat") || id.endsWith("carrots") || id.endsWith("potatoes") || id.endsWith("beetroots")) return true;
        if (id.endsWith("_trapdoor") && b.contains("open=true")) return true;
        if (id.endsWith("lantern") && b.contains("hanging=true")) return true;
        for (String f : new String[]{"dandelion", "poppy", "orchid", "allium", "azure_bluet", "tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley"}) if (id.endsWith(f) && !id.contains("potted")) return true;
        return false;
    }

    static boolean step(String b) {
        return b != null && (b.contains("_slab[") && b.contains("type=bottom") || b.contains("_stairs[") && b.contains("half=bottom"));
    }

    static int dir(String s) {
        for (int i = 0; i < 4; i++) if (s.contains("facing=" + DIRS[i])) return i;
        return -1;
    }

    static final Set<String> FURN = new HashSet<>(Arrays.asList("barrel", "bookshelf", "chiseled_bookshelf", "smoker", "furnace", "blast_furnace", "cauldron", "water_cauldron",
            "crafting_table", "loom", "composter", "hay_block", "chest", "lectern", "brewing_stand", "anvil", "grindstone", "stonecutter", "cartography_table", "cake",
            "note_block", "jukebox", "campfire", "candle", "pumpkin", "melon", "packed_ice", "moss_block", "yellow_terracotta"));

    static String furniture(String b) {
        if (b == null) return null;
        String id = (b.contains("[") ? b.substring(0, b.indexOf('[')) : b).replace("minecraft:", "");
        if (FURN.contains(id) || id.endsWith("_bed") || id.startsWith("potted_")) return id.endsWith("_bed") ? "bed" : id.startsWith("potted_") ? id : id;
        return null;
    }

    /** {doors not through, doors walked round, flights not climbable} over the given door and stair cells. */
    static int[] audit(Collection<int[]> cells, Blocks b, List<String> where, String name) {
        int[] bad = new int[3];
        for (int[] c : cells) {
            int x = c[0], y = c[1], z = c[2];
            String s = b.at(x, y, z);
            if (s == null) continue;
            if (s.contains("_door[") && s.contains("half=lower") && !s.contains("trapdoor")) {
                int f = dir(s);
                if (f < 0) continue;
                boolean through = true;
                for (int sgn = -1; sgn <= 1; sgn += 2) {
                    String feet = b.at(x + D[f][0] * sgn, y, z + D[f][1] * sgn), head = b.at(x + D[f][0] * sgn, y + 1, z + D[f][1] * sgn);
                    if (!(open(feet) || step(feet)) || !open(head)) through = false;
                }
                if (!through) { bad[0]++; if (where.size() < 8) where.add(name + " door " + x + "," + y + "," + z); continue; }
                // a way round: the two sides joined at its level within 4, not through it or another door
                int ax = x + D[f][0], az = z + D[f][1], bx = x - D[f][0], bz = z - D[f][1];
                if (b.at(ax, y, az) == null || b.at(bx, y, bz) == null) continue;
                ArrayDeque<int[]> q = new ArrayDeque<>();
                Set<Long> seen = new HashSet<>();
                q.add(new int[]{ax, az});
                seen.add(((long) ax << 32) ^ (az & 0xffffffffL));
                boolean round = false;
                while (!q.isEmpty() && !round) {
                    int[] c0 = q.poll();
                    for (int[] d : D) {
                        int nx = c0[0] + d[0], nz = c0[1] + d[1];
                        if (Math.abs(nx - x) > 4 || Math.abs(nz - z) > 4 || (nx == x && nz == z)) continue;
                        String fe = b.at(nx, y, nz), he = b.at(nx, y + 1, nz);
                        if (!(open(fe) || step(fe)) || !open(he) || (fe != null && fe.contains("_door"))) continue;
                        if (!seen.add(((long) nx << 32) ^ (nz & 0xffffffffL))) continue;
                        if (nx == bx && nz == bz) { round = true; break; }
                        q.add(new int[]{nx, nz});
                    }
                }
                if (round) { bad[1]++; if (where.size() < 8) where.add(name + " door walked round " + x + "," + y + "," + z); }
            }
            if (s.contains("_stairs[") && s.contains("half=bottom") && s.matches(".*:(oak|spruce|dark_oak|birch|jungle|mangrove|warped|crimson|acacia|cherry)_stairs\\[.*")) {
                int f = dir(s);
                if (f < 0) continue;
                String prev = b.at(x - D[f][0], y - 1, z - D[f][1]);
                if (prev != null && prev.contains("_stairs[") && prev.contains("facing=" + DIRS[f]) && prev.contains("half=bottom")) continue;
                List<int[]> fl = new ArrayList<>();
                int px = x, py = y, pz = z;
                while (true) {
                    fl.add(new int[]{px, py, pz});
                    String nx = b.at(px + D[f][0], py + 1, pz + D[f][1]);
                    if (nx != null && nx.contains("_stairs[") && nx.contains("facing=" + DIRS[f]) && nx.contains("half=bottom")) { px += D[f][0]; py++; pz += D[f][1]; }
                    else break;
                }
                if (fl.size() < 2) continue;
                boolean covered = false;
                for (int k = 3; k <= 12 && !covered; k++) { String a = b.at(x, y + k, z); if (a != null && !open(a)) covered = true; }
                if (!covered) continue;
                boolean ok = true;
                for (int[] p : fl) for (int k = 1; k <= 2; k++) if (!open(b.at(p[0], p[1] + k, p[2]))) ok = false;
                int[] top = fl.get(fl.size() - 1);
                int lx = top[0] + D[f][0], ly = top[1] + 1, lz = top[2] + D[f][1];
                if (!(open(b.at(lx, ly, lz)) || step(b.at(lx, ly, lz))) || !open(b.at(lx, ly + 1, lz))) ok = false;
                boolean foot = false;
                for (int[] dd : new int[][]{{-D[f][0], -D[f][1]}, {D[(f + 1) % 4][0], D[(f + 1) % 4][1]}, {-D[(f + 1) % 4][0], -D[(f + 1) % 4][1]}}) {
                    String app = b.at(x + dd[0], y, z + dd[1]), head = b.at(x + dd[0], y + 1, z + dd[1]);
                    if ((open(app) || step(app)) && open(head)) foot = true;
                }
                if (!ok || !foot) { bad[2]++; if (where.size() < 8) where.add(name + " flight " + x + "," + y + "," + z + " facing " + DIRS[f]); }
            }
        }
        return bad;
    }

    static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) (y & 0xfffff) << 20) ^ (z & 0xfffff);
    }

    /** The templates, each in its own frame; their furnishing across the board. */
    static void templates() {
        int[] bad = new int[3];
        List<String> where = new ArrayList<>();
        Set<String> kinds = new TreeSet<>();
        int bare = 0, houses = 0;
        List<Integer> counts = new ArrayList<>();
        for (CityTemplates.Template t : CityTemplates.all()) {
            Map<Long, String> at = new HashMap<>();
            List<int[]> cells = new ArrayList<>();
            int furn = 0;
            for (int i = 0; i < t.cells.length; i += 4) {
                String st = CityTemplates.state(t.cells[i + 3]);
                at.put(key(t.cells[i], t.cells[i + 1], t.cells[i + 2]), st);
                if (st.contains("_door[") || st.contains("_stairs[")) cells.add(new int[]{t.cells[i], t.cells[i + 1], t.cells[i + 2]});
                String fu = furniture(st);
                if (fu != null && t.cells[i + 2] < t.core) { furn++; kinds.add(fu); }
            }
            int[] b = audit(cells, (x, y, z) -> at.get(key(x, y, z)), where, "T" + t.index + ":" + t.name);
            for (int k = 0; k < 3; k++) bad[k] += b[k];
            if (t.kind.matches("main|upper|branch|cliff|harbour")) { houses++; counts.add(furn); if (furn < 5) bare++; }
        }
        CityChecks.check(bad[0] == 0, "CITY-15 templates: every door gets through, feet and head free on both sides (" + bad[0] + " not" + (bad[0] > 0 ? " " + where : "") + ")");
        CityChecks.check(bad[1] == 0, "CITY-15 templates: no door can be walked round (" + bad[1] + ")");
        CityChecks.check(bad[2] == 0, "CITY-15 templates: every staircase has headroom, a landing and a way onto it (" + bad[2] + " not" + (bad[2] > 0 ? " " + where : "") + ")");
        Collections.sort(counts);
        int median = counts.isEmpty() ? 0 : counts.get(counts.size() / 2);
        CityChecks.check(bare == 0 && median >= 25, "CITY-15 templates: every street house furnished, 5 pieces at least, 25 in the middling one (" + bare + " of " + houses + " not; median " + median + ")");
        CityChecks.check(kinds.size() >= 30, "CITY-15 templates: 30+ kinds of furniture across the town (" + kinds.size() + ")");
    }

    /** One planned scene: doors and stairs as placed (turned, cut to their lots, among the street furniture); the turned houses' insides. */
    static void scene(String n, CityPlan plan) {
        List<int[]> cells = new ArrayList<>();
        plan.forEach((x, y, z, id) -> { if (id.contains("_door[") || id.contains("_stairs[")) cells.add(new int[]{x, y, z}); });
        List<String> where = new ArrayList<>();
        int[] bad = audit(cells, plan::get, where, n);
        CityChecks.check(bad[0] == 0, n + ": CITY-15 every door gets through (" + bad[0] + " not" + (bad[0] > 0 ? " " + where : "") + ")");
        CityChecks.check(bad[1] == 0, n + ": CITY-15 no door can be walked round (" + bad[1] + (bad[1] > 0 ? " " + where : "") + ")");
        CityChecks.check(bad[2] == 0, n + ": CITY-15 every staircase can be climbed (" + bad[2] + " not" + (bad[2] > 0 ? " " + where : "") + ")");
        int tall = 0, stairs = 0, turned = 0, furnished = 0;
        for (CityPlan.House h : plan.houses) {
            if (!h.type.startsWith("angled:") || h.cells == null || h.type.matches("angled:(spire|lighthouse|windmill|watertower|gasworks).*")) continue;
            turned++;
            boolean st = false;
            int furn = 0;
            for (long c : h.cells)
                for (int y = h.floor; y < h.floor + h.height; y++) {
                    String id = plan.get(CityPlan.cellX(c), y, CityPlan.cellZ(c));
                    if (id == null) continue;
                    if (id.contains("_stairs[") && id.contains("shape=straight") && y < h.floor + 6) st = true;
                    if (furniture(id) != null) furn++;
                }
            if (h.type.matches(".*\\.[2-9]f\\..*")) { tall++; if (st) stairs++; }
            if (furn >= 3) furnished++;
        }
        if (tall > 0) CityChecks.check(stairs >= tall * 0.85, n + ": CITY-15 turned houses with upper storeys have a stair (" + stairs + " of " + tall + ")");
        if (turned > 0) CityChecks.check(furnished >= turned * 0.85, n + ": CITY-15 turned houses furnished (" + furnished + " of " + turned + ")");
    }
}
