import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-4 A-tier economy review: counts the Create / CBC blocks a planned city would put in the world (per scene at the checks'
 * seed, a seed sweep on the coast, and the CITY-3 snapshot path), and how many plan operations share a chunk with them (the
 * window in which a mined block could be placed again by a restart). Read-only: nothing in the planner is changed.
 * Usage: java CityModBlocks [seeds]
 */
public final class CityModBlocks {
    static String base(String id) { int b = id.indexOf('['); return b < 0 ? id : id.substring(0, b); }

    static Map<String, Integer> count(CityPlan plan) {
        Map<String, Integer> out = new TreeMap<>();
        plan.forEach((x, y, z, id) -> { if (!id.startsWith("minecraft:")) out.merge(base(id), 1, Integer::sum); });
        return out;
    }

    /** Operations per chunk for every chunk holding a mod block: {chunkKey → ops}. */
    static Map<String, Integer> chunkOps(CityPlan plan) {
        Map<Long, Integer> ops = new HashMap<>();
        Set<Long> modChunks = new HashSet<>();
        plan.forEach((x, y, z, id) -> { long c = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL); ops.merge(c, 1, Integer::sum); if (!id.startsWith("minecraft:")) modChunks.add(c); });
        Map<String, Integer> out = new TreeMap<>();
        for (long c : modChunks) out.put((int) (c >> 32) + "," + (int) c, ops.get(c));
        return out;
    }

    public static void main(String[] args) {
        int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 12;
        CityParams p = new CityParams();
        System.out.println("| scene | houses | blocks | mod blocks (base id → count) | ops in chunks holding mod blocks |");
        System.out.println("|---|---|---|---|---|");
        for (CityChecks.Scene s : CityChecks.scenes()) {
            CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, 1234);
            System.out.println("| " + s.name + " | " + plan.houses.size() + " | " + plan.size() + " | " + count(plan) + " | " + chunkOps(plan) + " |");
        }
        // coast, many seeds: the most a city can hold
        CityChecks.Scene coast = null;
        for (CityChecks.Scene s : CityChecks.scenes()) if (s.name.equals("coast")) coast = s;
        Map<String, Integer> max = new TreeMap<>();
        int withBattery = 0, withCrane = 0, total = 0;
        for (long seed = 1; seed <= seeds; seed++) {
            CityPlan plan = CityPlanner.plan(coast, p, coast.cx, coast.cz, coast.entry, seed);
            Map<String, Integer> c = count(plan);
            for (Map.Entry<String, Integer> e : c.entrySet()) max.merge(e.getKey(), e.getValue(), Math::max);
            if (c.containsKey(CityBlocks.MOUNT)) withBattery++;
            if (c.containsKey(CityBlocks.GIRDER)) withCrane++;
            int sum = 0; for (int v : c.values()) sum += v;
            total = Math.max(total, sum);
        }
        System.out.println();
        System.out.println("coast, seeds 1.." + seeds + ": battery in " + withBattery + ", crane in " + withCrane + "; per-id maximum " + max + "; most mod blocks in one city " + total);
        // CITY-3 path: planned on a snapshot from a road end, as the game does it
        CityHeights hts = new CityHeights(coast.cx - CityHeights.span(p.radius) / 2, coast.cz - CityHeights.span(p.radius) / 2, CityHeights.span(p.radius), 63);
        for (int x = hts.x0; x < hts.x0 + hts.size; x++) for (int z = hts.z0; z < hts.z0 + hts.size; z++) hts.set(x, z, coast.ground(x, z), coast.water(x, z));
        int rx = coast.cx - p.radius - 6, rz = coast.cz, ry = coast.ground(rx, rz);
        CityPlan snap = CityPlanner.plan(hts, p, coast.cx, coast.cz, rx, rz, ry, 1234);
        System.out.println("coast via CITY-3 snapshot + road end: " + count(snap) + " (" + snap.size() + " blocks)");
        // the blocked-column path: a player's block on the battery → planned again with those columns blocked
        CityPlan again = CityPlanner.plan(hts, p, coast.cx, coast.cz, rx, rz, ry, 1234);
        int[] bx = {Integer.MIN_VALUE}, bz = {0};
        again.forEach((x, y, z, id) -> { if (id.startsWith(CityBlocks.MOUNT)) { bx[0] = x; bz[0] = z; } });
        if (bx[0] != Integer.MIN_VALUE) {
            for (int x = bx[0] - 1; x <= bx[0] + 1; x++) for (int z = bz[0] - 1; z <= bz[0] + 1; z++) hts.blocked.add(CityPlan.cell(x, z));
            CityPlan replanned = CityPlanner.plan(hts, p, coast.cx, coast.cz, rx, rz, ry, 1234);
            System.out.println("coast with the mount's columns blocked (someone's block there): " + count(replanned));
        }
    }
}
