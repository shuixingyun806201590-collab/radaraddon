package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Set;

/** Inspect real v56 plan writes on a single descending river and on matched, one-factor controls. */
public final class CityRiverChecks {
    private static final int[] CENTRES = {-86, 0, 86};
    private static final long[] SEEDS = {1, 23, -99, 8123, 90371, 6290741};

    // Half-width, water height above sea, slope (rise per block over the first four bank columns).
    private record River(int half, int rise, int slope) implements CityTerrain {
        static final River COURSE = new River(0, 0, 0);

        private int level(int x, int head, int middle, int delta) {
            if (x < 0) return middle + (head - middle) * Math.max(0, Math.min(18, -x - 34)) / 18;
            return middle + (delta - middle) * Math.max(0, Math.min(18, x - 34)) / 18;
        }
        int bank(int x, int z) {
            return Math.abs(z) - (half == 0 ? level(x, 2, 8, 16) : half);
        }
        int line(int x) { return seaLevel() + (half == 0 ? level(x, 40, 8, 0) : rise); }
        public int seaLevel() { return 63; }
        public int water(int x, int z) { return bank(x, z) <= 0 ? line(x) : Integer.MIN_VALUE; }
        public int ground(int x, int z) {
            int d = bank(x, z);
            if (d <= 0) return line(x) - 2;
            int grade = half == 0 ? level(x, 2, 0, 0) : slope;
            return line(x) + Math.min(d - 1, 4) * grade;
        }
        // Crosses both shallows and dry banks.
        public boolean blocked(int x, int z) { return x % 86 == 0; }
    }

    private static final class Counts {
        int grove, spruce, oak, birch, rocks, sand, mud, cane, pads, weed, vines, litter;
        void add(String id, int height, int distance) {
            if (height == 1) {
                if (distance >= 4 && distance <= 12 && id.contains("_log[")) grove++;
                if (id.startsWith("minecraft:spruce_log")) spruce++;
                if (id.startsWith("minecraft:oak_log")) oak++;
                if (id.startsWith("minecraft:birch_log")) birch++;
                if (id.equals("minecraft:sugar_cane")) cane++;
            }
            switch (id) {
                case "minecraft:gravel", "minecraft:cobblestone", "minecraft:andesite", "minecraft:mossy_cobblestone" -> {
                    if (height == 0) {
                        check(!id.endsWith("cobblestone"), "protected masonry cannot replace a natural surface");
                        rocks++;
                    }
                }
                case "minecraft:sand" -> sand++;
                case "minecraft:mud" -> mud++;
                case "minecraft:lily_pad" -> pads++;
                case "minecraft:seagrass" -> weed++;
                case "minecraft:vine[up=true]" -> vines++;
                case "minecraft:coarse_dirt", "minecraft:podzol" -> litter++;
            }
        }
        void print(String name) {
            System.out.printf("%s spruce=%d broad=%d (oak=%d birch=%d) rock=%d sand=%d mud=%d cane=%d lily=%d weed=%d vines=%d litter=%d inlandTrees4-12=%d%n",
                    name, spruce, oak + birch, oak, birch, rocks, sand, mud, cane, pads, weed, vines, litter, grove);
        }
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    private static CityPlan generate(River r, long seed) {
        CityParams p = new CityParams();
        p.version = 56;
        p.climate = CityNature.TEMPERATE;
        p.radius = r == River.COURSE ? 112 : 56;
        CityPlan plan = new CityPlan(0, 0, p.radius);
        Set<Long> keep = new HashSet<>();
        for (int x = -p.radius; x <= p.radius; x++) keep.add(CityPlan.cell(x, -23));
        CityNature.lay(plan, null, r, p, 0, 0, seed, keep);
        return plan;
    }

    private static void inspect(River r, CityPlan plan, Counts... counts) {
        plan.forEach((x, y, z, id) -> {
            if (r.blocked(x, z) || z == -23 && Math.abs(x) <= plan.radius)
                throw new AssertionError("protected column " + x + "," + z + ": " + id);
            check(plan.natureAt(x, z), "undeclared nature write");
            int g = r.ground(x, z);
            if (id.equals("minecraft:coarse_dirt") || id.equals("minecraft:podzol")) {
                boolean connected = false;
                for (int[] d : CityNature.FOUR) {
                    int a = x + d[0], b = z + d[1], h = r.ground(a, b);
                    if (Math.abs(h - g) <= 1 && id.equals(plan.get(a, h, b))) connected = true;
                }
                check(connected, "isolated litter");
            }
            if (id.equals("minecraft:lily_pad")) check(y == r.water(x, z) + 1, "pad off surface");
            if (id.equals("minecraft:seagrass")) check(y == g + 1 && y <= r.water(x, z), "weed off bed");
            if (id.equals("minecraft:sugar_cane") && y == g + 1) {
                boolean water = false;
                for (int[] d : CityNature.FOUR) if (r.water(x + d[0], z + d[1]) == g) water = true;
                check(water, "dry cane");
            }
            if (id.startsWith("minecraft:vine[")) {
                String up = plan.get(x, y + 1, z);
                check(up != null && up.contains("_leaves"), "unsupported vine");
            }
            // Equal length reaches with identical land area on each bank. Exclude both transitions.
            int distance = r.bank(x, z);
            if (distance < 0 || distance > 24) return;
            if (counts.length == 1) {
                if (Math.abs(x) <= 48) counts[0].add(id, y - g, distance);
            } else {
                for (int i = 0; i < CENTRES.length; i++)
                    if (Math.abs(x - CENTRES[i]) <= 31) counts[i].add(id, y - g, distance);
            }
        });
    }

    private static Counts control(String name, River river) {
        Counts c = new Counts();
        for (long seed : SEEDS) inspect(river, generate(river, seed), c);
        c.print(name);
        return c;
    }

    public static void main(String[] args) {
        Counts high = new Counts(), mid = new Counts(), low = new Counts();
        for (long seed : SEEDS) {
            CityPlan a = generate(River.COURSE, seed);
            inspect(River.COURSE, a, high, mid, low);
            if (seed == SEEDS[0]) {
                CityPlan b = generate(River.COURSE, seed);
                check(a.size() == b.size(), "repeat size");
                a.forEach((x, y, z, id) -> check(id.equals(b.get(x, y, z)), "repeat state"));
            }
        }
        high.print("upstream");
        mid.print("middle");
        low.print("downstream");
        check(high.spruce > high.oak + high.birch && high.spruce > mid.spruce, "upper conifer bias");
        check(mid.oak > 0 && mid.birch > 0 && mid.oak + mid.birch > mid.spruce, "middle mixed stand");
        check(high.rocks > mid.rocks && mid.rocks > low.rocks, "rock bank transition");
        check(low.sand > 0 && low.mud > 0 && low.sand + low.mud > mid.sand + mid.mud, "alluvial banks");
        check(low.cane > mid.cane && mid.cane > high.cane, "reed transition");
        check(low.pads > mid.pads && low.weed > 0 && mid.pads + mid.weed > high.pads + high.weed, "aquatic plants");
        check(low.grove < mid.grove, "open floodplain behind willows");
        check(low.vines > mid.vines && mid.vines > high.vines, "willow curtains");
        check(high.litter + mid.litter + low.litter > 0, "missing shade litter");

        Counts base = control("flat 17", new River(8, 0, 0));
        Counts narrow = control("flat 5", new River(2, 0, 0));
        Counts wide = control("flat 33", new River(16, 0, 0));
        Counts highFlat = control("raised 17", new River(8, 40, 0));
        Counts steep = control("steep 17", new River(8, 0, 3));
        check(narrow.rocks > base.rocks && wide.cane > base.cane && base.cane > narrow.cane, "width alone");
        check(highFlat.spruce > base.spruce && highFlat.rocks > base.rocks, "height alone");
        check(steep.rocks > base.rocks && steep.cane < base.cane, "slope alone");
        System.out.println("CityRiverChecks passed");
    }
}
