import com.yourname.radaraddon.campaign.city.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * User 11-12 ("你看还能怎么跑吧 怎么升级 用各种各样地形去测试"): CITY-33's mending run over whole towns on every kind of ground. Each
 * scene's town (synthetic and the real 1.20.1 sites in terrain/) is built on its ground as the plan says, players leave blocks of
 * their own in it, bombs fall (on houses, on streets, anywhere the town built with a face in the open: quays, bridges, banks), water runs into holes beside
 * it, players build into some craters; then the town mends as CampaignCityRepair does - at 24 hours the ground back and scaffolding
 * up (CityRepair.scaffold), at 48 the scaffolding down and the buildings back - and is checked against the town before the bombs.
 * Streets over water and bridge decks count as structures (their paving goes back at 48 hours), not in the street figures.
 * <ul>
 * <li>gates: every block of the town and of common ground the bombs broke is back as it was; no player's block given back, none
 * built after the blast moved; no scaffolding left; scaffolding only ever in empty cells, standing on something, never where a
 * block is still to go back; at 24 hours the streets' paving back (most of it: what CityRepair.kind judged ground);</li>
 * <li>reported: what kind() made of street paving and of house blocks (ground / building), the houses hit with scaffolding beside
 * them, cells water ran into that stay water after the mending.</li>
 * </ul>
 * Usage: java CityBlastChecks [scene...]   (cwd: the repository root)
 */
public class CityBlastChecks {
    static int checks, failed;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; failures.add(what); System.out.println("  FAIL " + what); }
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static int kx(long k) { return (int) (k >> 38) << 6 >> 6; }

    static int kz(long k) { return (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6; }

    static int ky(long k) { return (int) (k & 0xFFF) << 20 >> 20; }

    static long col(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

    static final String AIR = "minecraft:air", WATER = "minecraft:water", SCAFFOLD = "minecraft:scaffolding",
            PLAYER = "minecraft:diamond_block", PLAYER_LATER = "minecraft:oak_planks";

    /** The path of a block state string: "minecraft:stone_brick_stairs[facing=east]" -> "stone_brick_stairs". */
    static String path(String st) {
        int b = st.indexOf('['), c = st.indexOf(':');
        return st.substring(c + 1, b < 0 ? st.length() : b);
    }

    static final String[] SOFT = {"air", "water", "lava", "torch", "lantern", "flower", "fern", "sapling", "carpet", "rail", "button", "lever",
            "pressure_plate", "sign", "banner", "vine", "chain", "cobweb", "candle", "potted", "head", "skull", "dead_bush", "seagrass", "kelp", "lily", "tripwire", "redstone_wire", "snow"};

    /** blocksMotion, roughly (1.20.1: a collision box of 0.73 on average or a full block's height). */
    static boolean solid(String st) {
        String p = path(st);
        if (p.equals("grass") || p.equals("tall_grass")) return false;
        if (p.equals("snow_block")) return true;
        for (String s : SOFT) if (p.contains(s)) return false;
        return true;
    }

    static boolean fluid(String st) {
        String p = path(st);
        return p.equals("water") || p.equals("lava");
    }

    /** The town as built on its ground, and every change since. */
    static final class World implements CityRepair.World {
        final CityChecks.Scene s;
        final CityPlan plan;
        final Map<Long, String> changed = new HashMap<>();

        World(CityChecks.Scene s, CityPlan plan) {
            this.s = s;
            this.plan = plan;
        }

        String natural(int x, int y, int z) {
            int g = s.ground(x, z), w = s.water(x, z);
            if (y <= g) return y >= g - 2 ? "minecraft:dirt" : "minecraft:stone";
            if (w != Integer.MIN_VALUE && y <= w) return WATER;
            return AIR;
        }

        /** As the town built it (its journal) and the ground under it, before any change. */
        String built(int x, int y, int z) {
            String p = plan.get(x, y, z);
            return p != null ? p : natural(x, y, z);
        }

        String at(int x, int y, int z) {
            String c = changed.get(key(x, y, z));
            return c != null ? c : built(x, y, z);
        }

        void set(int x, int y, int z, String st) {
            changed.put(key(x, y, z), st);
        }

        public boolean solid(int x, int y, int z) {
            return CityBlastChecks.solid(at(x, y, z));
        }

        public boolean cover(int x, int y, int z) {
            String st = at(x, y, z);
            return CityBlastChecks.solid(st) && !path(st).contains("leaves");
        }

        public boolean air(int x, int y, int z) {
            return path(at(x, y, z)).equals("air");
        }

        Set<Long> keep = Set.of();

        public boolean keep(int x, int y, int z) {
            return keep.contains(key(x, y, z));
        }
    }

    static final class Rec {
        long pos;
        String state;
        int kind;
        boolean done;
    }

    /** A town's fixtures (Create, Create Big Cannons, the mod's own): locked, the blast does not break them (CampaignProtection). */
    static boolean fixture(String st) {
        return st.startsWith("create") || st.startsWith("radaraddon:") || st.startsWith("steamrails") || st.startsWith("railways:");
    }

    static Map<String, Integer> ids = new HashMap<>();

    static int id(String st) { return ids.computeIfAbsent(st, k -> ids.size()); }

    public static void main(String[] a) throws Exception {
        CityTemplates.all();
        List<CityChecks.Scene> scenes = new ArrayList<>(CityChecks.scenes());
        Set<String> have = new HashSet<>();
        for (CityChecks.Scene s : scenes) have.add(s.name);
        File[] extra = new File("tools/ai/city-tests/terrain").listFiles((d, n) -> n.startsWith("mc-") && n.endsWith(".bin.gz"));
        if (extra != null) {
            java.util.Arrays.sort(extra);
            for (File f : extra) if (!have.contains(f.getName().replace(".bin.gz", ""))) scenes.add(wayIn(CityChecks.real(f.getName())));
        }
        Set<String> only = new HashSet<>(java.util.Arrays.asList(a));
        System.out.printf("%-20s %5s %6s %6s %7s %7s %7s %6s %7s %6s%n", "scene", "bombs", "broken", "street", "grd/st", "bld/hs", "streets", "scaff", "houses", "flood");
        for (CityChecks.Scene s : scenes) {
            if (!only.isEmpty() && !only.contains(s.name)) continue;
            run(s);
        }
        if (WHY || WHYHOUSE) REASONS.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(25).forEach(e -> System.out.println("  why " + e.getValue() + " " + e.getKey()));
        System.out.println("CityBlastChecks checks=" + checks + " failed=" + failed + (failures.isEmpty() ? "" : " " + failures));
        if (failed > 0) System.exit(1);
    }

    /** A site of terrain/ not in CityChecks' scenes gets its way in as the game gives a town one (CitySiting.townEntry, CITY-31). */
    static CityChecks.Scene wayIn(CityChecks.Scene r) {
        int radius = CitySiting.radius(r, r.cx, r.cz, new CityParams().radius);
        CityChecks.Scene s = new CityChecks.Scene(r.name, r.cx, r.cz, CitySiting.townEntry(r, r.cx, r.cz, radius, r.entry), r.ground, null);
        s.waterF = r.waterF;
        return s;
    }

    static final Set<String> GIVEN_UP = new HashSet<>();

    static void run(CityChecks.Scene s) {
        CityPlan plan = CityRoofChecks.plan(s);
        if (plan.size() == 0) {
            // the game gives such a site up and sites the town elsewhere (RD-5): nothing to bomb; a synthetic scene must plan
            if (s.name.startsWith("mc-") && !Set.of("mc-river", "mc-river-hills", "mc-coast", "mc-hills").contains(s.name)) { GIVEN_UP.add(s.name); System.out.println("  SKIP " + s.name + ": the plan comes out empty, the game gives the site up (" + String.join("; ", plan.log).replaceAll("\\s+", " ") + ")"); return; }
            check(false, s.name + ": the town planned");
            return;
        }
        World w = new World(s, plan);
        Random r = new Random(CityChecks.seedOf(s.name) ^ 0xB0B);
        List<long[]> blocks = new ArrayList<>();
        // anywhere the town built with a face in the open - above, or beside it (a shell into a bank's side): a bomb goes off on what it
        // hits, not inside solid fill (CITY-34's fields changed the draw, and one went off 34 down in the fill under a street in mc-jungle)
        plan.forEach((x, y, z, st) -> { if (!st.equals(CityPlan.AIR) && !fixture(st) && (w.air(x, y + 1, z) || w.air(x + 1, y, z) || w.air(x - 1, y, z) || w.air(x, y, z + 1) || w.air(x, y, z - 1))) blocks.add(new long[]{x, y, z}); });
        Map<Long, CityPlan.House> houseAt = new HashMap<>();
        for (CityPlan.House h : plan.houses)
            for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) if (h.cells == null || h.cells.contains(CityPlan.cell(x, z))) houseAt.put(col(x, z), h);
        List<Long> streets = new ArrayList<>(plan.street.keySet());
        // 1. players leave blocks of their own in the town: on streets and in houses
        Set<Long> player = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            int x, y, z;
            if (i % 2 == 0 && !streets.isEmpty()) { long c = streets.get(r.nextInt(streets.size())); x = CityPlan.cellX(c); z = CityPlan.cellZ(c); y = plan.street.get(c) + 1; }
            else if (!plan.houses.isEmpty()) { CityPlan.House h = plan.houses.get(r.nextInt(plan.houses.size())); x = h.doorX; z = h.doorZ; y = h.doorY; }
            else continue;
            if (!w.air(x, y, z)) continue;
            w.set(x, y, z, PLAYER);
            player.add(key(x, y, z));
        }
        // what kind() makes of the fill 5 to 12 under a street - a crater into a high bank reaches it, the bombs here seldom do: ground
        int fill = 0, fillGround = 0;
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            if (structure(s, plan, x, z)) continue;
            for (int y = lev - 12; y <= lev - 5; y++) {
                String st = plan.get(x, y, z);
                if (st == null || !solid(st)) continue;               // the town's fill only, not the ground it stands on
                fill++;
                if (CityRepair.kind(w, x, y, z) == CityRepair.GROUND) fillGround++;
            }
        }
        // gated where the fill runs deep (1000 blocks or more: the hill and real sites 96-99%); by the water a share of it is called a
        // building's (it comes back at 48 hours, not 24: coast 77%, riverside 75%, mc-desert 62% on 11-13) - reported
        System.out.printf("  %s fill 5-12 under the streets: %d of %d judged ground%n", s.name, fillGround, fill);
        check(fill < 1000 || fillGround * 100 >= fill * 90, s.name + ": the fill 5-12 under a street judged ground (" + fillGround + "/" + fill + ", 90% at least where it runs deep)");
        // and of the paving under a cornice, a balcony, an awning (covered, open round it): ground - the bombs seldom hit just there
        int underCover = 0, coverGround = 0;
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey()), lev = e.getValue();
            if (structure(s, plan, x, z) || CityRepairOpen.open(w, x, lev, z) || !CityBlastChecks.solid(w.at(x, lev, z))) continue;
            int around = 0;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if ((dx != 0 || dz != 0) && CityRepairOpen.open(w, x + dx, lev, z + dz)) around++;
            if (around < 3) continue;                                  // a passage under a building is a building's
            underCover++;
            if (CityRepair.kind(w, x, lev, z) == CityRepair.GROUND) coverGround++;
        }
        System.out.printf("  %s paving under a cover, open round it: %d of %d judged ground%n", s.name, coverGround, underCover);
        // (11-13: 80-96 % on the bench's towns; the rule's own-cover-only mutant 40-80 %)
        check(underCover < 20 || coverGround * 100 >= underCover * 75, s.name + ": the paving under a cornice or an awning judged ground (" + coverGround + "/" + underCover + ", 75% at least where there are 20 or more)");
        // 2. bombs; each blast's blocks recorded as CampaignCityRepair does (the world still whole), then broken; water runs in
        Map<Long, Rec> recs = new HashMap<>();
        Map<Long, String> before = new HashMap<>();
        int bombs = 60;
        Set<Long> flooded = new HashSet<>();
        // previews (-Dblast.dump): 14 more bombs on the 48x48 already hit hardest, its houses and streets, for the pictures
        int[] focus = null;
        List<CityPlan.House> focusHouses = new ArrayList<>();
        List<Long> focusStreets = new ArrayList<>();
        for (int b = 0; b < bombs + (DUMP != null ? 14 : 0); b++) {
            int x, y, z;
            double pick = r.nextDouble();
            if (b >= bombs && focus == null) {
                focus = window(recs.keySet(), 48);
                for (CityPlan.House h : plan.houses) if (h.rect[0] >= focus[0] && h.rect[2] < focus[0] + 48 && h.rect[1] >= focus[1] && h.rect[3] < focus[1] + 48) focusHouses.add(h);
                for (long c : streets) if (CityPlan.cellX(c) >= focus[0] + 4 && CityPlan.cellX(c) < focus[0] + 44 && CityPlan.cellZ(c) >= focus[1] + 4 && CityPlan.cellZ(c) < focus[1] + 44) focusStreets.add(c);
            }
            if (b >= bombs && pick < 0.6 && !focusHouses.isEmpty()) {
                CityPlan.House h = focusHouses.get(r.nextInt(focusHouses.size()));
                x = h.rect[0] + r.nextInt(h.rect[2] - h.rect[0] + 1); z = h.rect[1] + r.nextInt(h.rect[3] - h.rect[1] + 1); y = h.floor + 2 + r.nextInt(Math.max(1, h.height));
            } else if (b >= bombs && !focusStreets.isEmpty()) {
                long c = focusStreets.get(r.nextInt(focusStreets.size())); x = CityPlan.cellX(c); z = CityPlan.cellZ(c); y = plan.street.get(c);
            } else if (pick < 0.45 && !plan.houses.isEmpty()) {
                CityPlan.House h = plan.houses.get(r.nextInt(plan.houses.size()));
                x = h.rect[0] + r.nextInt(h.rect[2] - h.rect[0] + 1); z = h.rect[1] + r.nextInt(h.rect[3] - h.rect[1] + 1); y = h.floor + 1 + r.nextInt(Math.max(1, h.height + 2));
            } else if (pick < 0.8 && !streets.isEmpty()) {
                long c = streets.get(r.nextInt(streets.size())); x = CityPlan.cellX(c); z = CityPlan.cellZ(c); y = plan.street.get(c);
            } else {
                long[] q = blocks.get(r.nextInt(blocks.size())); x = (int) q[0]; y = (int) q[1]; z = (int) q[2];
            }
            double rad = 2.5 + r.nextDouble() * 2.5;
            int ri = (int) Math.ceil(rad);
            List<long[]> hit = new ArrayList<>();
            for (int dx = -ri; dx <= ri; dx++)
                for (int dy = -ri; dy <= ri; dy++)
                    for (int dz = -ri; dz <= ri; dz++) {
                        if (dx * dx + dy * dy + dz * dz > rad * rad) continue;
                        String st = w.at(x + dx, y + dy, z + dz);
                        String p = path(st);
                        if (p.equals("air") || fluid(st) || fixture(st) || p.equals("bedrock")) continue;
                        hit.add(new long[]{x + dx, y + dy, z + dz});
                    }
            for (long[] q : hit) {
                long k = key((int) q[0], (int) q[1], (int) q[2]);
                before.putIfAbsent(k, w.at((int) q[0], (int) q[1], (int) q[2]));
                if (recs.containsKey(k)) continue;
                Rec rec = new Rec();
                rec.pos = k;
                rec.state = w.at((int) q[0], (int) q[1], (int) q[2]);
                rec.kind = CityRepair.kind(w, (int) q[0], (int) q[1], (int) q[2]);
                if (WHYHOUSE && rec.kind == CityRepair.GROUND) {
                    CityPlan.House hh = houseAt.get(col((int) q[0], (int) q[2]));
                    if (hh != null && q[1] > hh.floor && plan.get((int) q[0], (int) q[1], (int) q[2]) != null) {
                        int qx = (int) q[0], qy = (int) q[1], qz = (int) q[2], top = qy;
                        while (top < y + 32 && w.solid(qx, top + 1, qz)) top++;
                        String why = "house ground: " + path(rec.state) + " under " + (top - qy) + " to " + path(w.at(qx, top, qz)) + " (" + (qy - hh.floor) + " over the floor, house " + hh.type + ")";
                        REASONS.merge(why.replaceAll("[0-9]+ over the floor", "N over the floor").replaceAll("under [0-9]+", "under N"), 1, Integer::sum);
                        if (SAMPLES.merge(hh.type, 1, Integer::sum) <= 1) {
                            StringBuilder c = new StringBuilder();
                            for (int kk = top + 2; kk >= qy - 2; kk--) c.append(' ').append(kk - qy).append('=').append(path(w.at(qx, kk, qz)));
                            System.out.println("    sample " + s.name + " " + hh.type + " " + x + "," + y + "," + z + " rect " + java.util.Arrays.toString(hh.rect) + " floor " + hh.floor + c);
                        }
                    }
                }
                if (WHY && rec.kind == CityRepair.BUILDING) {
                    Integer lev = plan.street.get(CityPlan.cell((int) q[0], (int) q[2]));
                    if (lev != null && q[1] <= lev && plan.get((int) q[0], (int) q[1], (int) q[2]) != null) why(w, (int) q[0], (int) q[1], (int) q[2], s.name + (q[1] == lev ? "" : " below " + (lev - q[1])));
                }
                recs.put(k, rec);
            }
            for (long[] q : hit) w.set((int) q[0], (int) q[1], (int) q[2], AIR);
            // water runs into the holes beside it (and on down)
            boolean more = true;
            for (int pass = 0; more && pass < 12; pass++) {
                more = false;
                for (long[] q : hit) {
                    int qx = (int) q[0], qy = (int) q[1], qz = (int) q[2];
                    if (!w.air(qx, qy, qz)) continue;
                    boolean wet = fluid(w.at(qx, qy + 1, qz));
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) wet |= fluid(w.at(qx + d[0], qy, qz + d[1]));
                    if (wet) { w.set(qx, qy, qz, WATER); flooded.add(key(qx, qy, qz)); more = true; }
                }
            }
        }
        // previews (-Dblast.dump=<dir>): the 48x48 bombed hardest, before the bombs and after them
        int[] win = DUMP == null ? null : focus;
        if (win != null) {
            Map<Long, String> was = new HashMap<>(before);
            for (long k : flooded) was.putIfAbsent(k, AIR);
            dump(w, s.name + "-0-before", win, k -> was.get(k));
            dump(w, s.name + "-1-bombed", win, k -> null);
        }
        // 3. players build into some craters afterwards
        Set<Long> later = new HashSet<>();
        List<Long> holes = new ArrayList<>(recs.keySet());
        holes.sort(Long::compare);
        for (int i = 0; i < 15 && !holes.isEmpty(); i++) {
            long k = holes.get(r.nextInt(holes.size()));
            if (!w.air(kx(k), ky(k), kz(k))) continue;
            w.set(kx(k), ky(k), kz(k), PLAYER_LATER);
            later.add(k);
        }
        // 4. 24 hours: the ground back, lowest first; scaffolding beside the buildings' damage
        List<Rec> all = new ArrayList<>(recs.values());
        all.sort(Comparator.comparingInt((Rec q) -> ky(q.pos)).thenComparingLong(q -> q.pos));
        for (Rec q : all) if (q.kind == CityRepair.GROUND) { putBack(w, q); q.done = true; }
        Set<Long> pending = new HashSet<>();
        for (Rec q : all) if (!q.done) pending.add(q.pos);
        w.keep = pending;
        Map<Long, List<int[]>> groups = new HashMap<>();
        for (Rec q : all) if (q.kind == CityRepair.BUILDING) groups.computeIfAbsent(col(kx(q.pos) >> 4, kz(q.pos) >> 4), k -> new ArrayList<>()).add(new int[]{kx(q.pos), ky(q.pos), kz(q.pos)});
        List<Long> scaffold = new ArrayList<>();
        int columns = 0;
        boolean scaffoldOk = true;
        String scaffoldBad = "";
        List<Long> order = new ArrayList<>(groups.keySet());
        order.sort(Long::compare);
        for (long g : order) {
            int room = Math.min(CityRepair.SCAFFOLD_PER_CHUNK, Math.max(0, CityRepair.SCAFFOLD_PER_TOWN - columns));
            for (int[] c : CityRepair.scaffold(w, groups.get(g), room)) {
                columns++;
                if (!w.solid(c[0], c[2] - 1, c[1])) { scaffoldOk = false; scaffoldBad = "a column on nothing at " + c[0] + "," + c[2] + "," + c[1]; }
                for (int y = c[2]; y <= c[3]; y++) {
                    if (!w.air(c[0], y, c[1])) break;
                    if (pending.contains(key(c[0], y, c[1]))) { scaffoldOk = false; scaffoldBad = "scaffolding where a block is to go back at " + c[0] + "," + y + "," + c[1]; }
                    w.set(c[0], y, c[1], SCAFFOLD);
                    scaffold.add(key(c[0], y, c[1]));
                }
            }
        }
        // the streets' paving, 24 hours on
        int paving = 0, pavingBack = 0;
        for (Rec q : all) {
            Integer lev = plan.street.get(CityPlan.cell(kx(q.pos), kz(q.pos)));
            if (lev == null || ky(q.pos) != lev || later.contains(q.pos) || !q.state.equals(w.built(kx(q.pos), ky(q.pos), kz(q.pos)))) continue;
            if (structure(s, plan, kx(q.pos), kz(q.pos))) continue;   // a bridge's deck, a quay or boardwalk over water: a structure, 48 hours
            paving++;
            if (w.at(kx(q.pos), ky(q.pos), kz(q.pos)).equals(q.state)) pavingBack++;
        }
        if (win != null) dump(w, s.name + "-2-day1", win, k -> null);
        // 5. 48 hours: the scaffolding down, then the buildings back
        for (long k : scaffold) if (w.at(kx(k), ky(k), kz(k)).equals(SCAFFOLD)) w.set(kx(k), ky(k), kz(k), AIR);
        for (Rec q : all) if (!q.done) { putBack(w, q); q.done = true; }
        if (win != null) dump(w, s.name + "-3-day2", win, k -> null);
        // 6. the town against itself before the bombs
        int wrong = 0, given = 0, moved = 0, left = 0, flood = 0;
        String wrongAt = "";
        for (Map.Entry<Long, String> e : before.entrySet()) {
            long k = e.getKey();
            String now = w.at(kx(k), ky(k), kz(k));
            if (player.contains(k)) { if (now.equals(PLAYER)) given++; continue; }
            if (later.contains(k)) { if (!now.equals(PLAYER_LATER)) moved++; continue; }
            if (!now.equals(e.getValue())) { wrong++; if (wrongAt.isEmpty()) wrongAt = kx(k) + "," + ky(k) + "," + kz(k) + " " + e.getValue() + " -> " + now; }
        }
        for (long k : scaffold) if (w.at(kx(k), ky(k), kz(k)).equals(SCAFFOLD)) left++;
        for (long k : flooded) if (!before.containsKey(k) || fluid(w.at(kx(k), ky(k), kz(k)))) if (fluid(w.at(kx(k), ky(k), kz(k)))) flood++;
        // kind() against what the block was: street paving, house
        int st = 0, stGround = 0, hs = 0, hsBuilding = 0;
        Set<CityPlan.House> hitHouses = new HashSet<>(), scaffolded = new HashSet<>();
        for (Rec q : all) {
            int x = kx(q.pos), y = ky(q.pos), z = kz(q.pos);
            Integer lev = plan.street.get(CityPlan.cell(x, z));
            CityPlan.House h = houseAt.get(col(x, z));
            if (lev != null && y <= lev && plan.get(x, y, z) != null) { if (!structure(s, plan, x, z)) { st++; if (q.kind == CityRepair.GROUND) stGround++; } }
            else if (h != null && y > h.floor && plan.get(x, y, z) != null) { hs++; if (q.kind == CityRepair.BUILDING) hsBuilding++; hitHouses.add(h); }
        }
        for (long k : scaffold) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) { CityPlan.House h = houseAt.get(col(kx(k) + dx, kz(k) + dz)); if (h != null) scaffolded.add(h); }
        }
        int covered = 0;
        for (CityPlan.House h : hitHouses) if (scaffolded.contains(h)) covered++;
        System.out.printf("%-20s %5d %6d %6d %6.0f%% %6.0f%% %6.0f%% %6d %3d/%-3d %6d%n", s.name, bombs, recs.size(), paving,
                st == 0 ? 100.0 : 100.0 * stGround / st, hs == 0 ? 100.0 : 100.0 * hsBuilding / hs, paving == 0 ? 100.0 : 100.0 * pavingBack / paving, columns, covered, hitHouses.size(), flood);
        check(wrong == 0, s.name + ": every block the bombs broke back as it was (" + wrong + " not" + (wrongAt.isEmpty() ? "" : ", first " + wrongAt) + ")");
        check(given == 0, s.name + ": no player's block given back (" + given + ")");
        check(moved == 0, s.name + ": blocks built into the craters afterwards left alone (" + moved + ")");
        check(left == 0, s.name + ": no scaffolding left (" + left + ")");
        check(scaffoldOk, s.name + ": scaffolding only in empty cells, standing, never where a block is to go back (" + scaffoldBad + ")");
        check(paving == 0 || pavingBack * 100 >= paving * 96, s.name + ": at 24 hours the streets' paving back (" + pavingBack + "/" + paving + ", 96% at least)");
        check(hitHouses.isEmpty() || covered * 100 >= hitHouses.size() * 85, s.name + ": scaffolding beside the houses hit (" + covered + "/" + hitHouses.size() + ", 85% at least)");
        // what kind() makes of the town (user 11-12 bench: the first rule gave 71-100% / 89-97% / 87-100%, this one 95-100 / 98-100 / 98-100)
        check(st == 0 || stGround * 100 >= st * 90, s.name + ": street paving and its fill judged ground (" + stGround + "/" + st + ", 90% at least)");
        check(hs == 0 || hsBuilding * 100 >= hs * 96, s.name + ": house blocks judged a building's (" + hsBuilding + "/" + hs + ", 96% at least)");
    }

    static final boolean WHY = System.getProperty("why") != null, WHYHOUSE = System.getProperty("whyhouse") != null;
    static final Map<String, Integer> REASONS = new java.util.TreeMap<>(), SAMPLES = new HashMap<>();

    /** Why kind() called a street's paving a building's (diagnostics, -Dwhy): the rule it failed. */
    static void why(World w, int x, int y, int z, String scene) {
        int top = y;
        while (top < y + 32 && w.solid(x, top + 1, z)) top++;
        String r;
        if (w.solid(x, top + 1, z)) r = "deep: " + path(w.at(x, top + 1, z)) + " over it";
        else {
            String under = "";
            for (int k = y - 1; k >= y - 3 && under.isEmpty(); k--) if (!w.solid(x, k, z)) under = path(w.at(x, k, z)) + (w.changed.containsKey(key(x, k, z)) ? " (an earlier blast)" : "");
            int held = 0, lowest = Math.max(Math.min(top - 3, y), top - 8);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) { boolean on = true; for (int k = top - 1; k >= lowest && on; k--) on = w.solid(x + dx, k, z + dz); if (on) held++; }
            boolean room = false;
            for (int k = y - CityRepair.ROOM_UNDER; k < Math.min(top, y + 6) && !room; k++) { int rr = k < y ? 1 : 2; for (int dx = -rr; dx <= rr; dx++) for (int dz = -rr; dz <= rr; dz++) if (w.air(x + dx, k, z + dz) && !CityRepairOpen.open(w, x + dx, k, z + dz)) room = true; }
            if (under.isEmpty() && held >= 4 && room) r = "room beside it";
            else if (!under.isEmpty()) {
                r = "hollow: " + under + " under";
                if (SAMPLES.merge(r, 1, Integer::sum) <= 3) {
                    StringBuilder col = new StringBuilder();
                    for (int k = y + 2; k >= y - 6; k--) col.append(' ').append(k - y).append('=').append(path(w.at(x, k, z)));
                    long c = CityPlan.cell(x, z);
                    System.out.println("    sample " + scene + " " + x + "," + y + "," + z + " bridge=" + w.plan.bridge.contains(c) + " quay=" + w.plan.quay.contains(c) + " kind=" + w.plan.streetKind.get(c) + " ground=" + w.s.ground(x, z) + " water=" + w.s.water(x, z) + col);
                }
            }
            else if (held < 4) r = "standing up: " + held + "/9 held";
            else {
                String cover = "";
                for (int k = top + 1; k <= top + CityRepair.COVER && cover.isEmpty(); k++) if (w.cover(x, k, z)) cover = path(w.at(x, k, z)) + " +" + (k - top);
                r = "indoors: " + cover.replaceAll("\\+[0-9]+", "");
            }
        }
        REASONS.merge(r, 1, Integer::sum);
    }

    /** A street over water or a bridge cell: a structure (its paving goes back with the buildings, at 48 hours). */
    static boolean structure(CityChecks.Scene s, CityPlan plan, int x, int z) {
        return s.wet(x, z) || plan.bridge.contains(CityPlan.cell(x, z));
    }

    static final String DUMP = System.getProperty("blast.dump");

    /** {x0, z0, size}: the size x size window (8-block steps) holding the most of these positions. */
    static int[] window(java.util.Collection<Long> at, int size) {
        Map<Long, Integer> cells = new HashMap<>();
        for (long k : at) cells.merge(col(Math.floorDiv(kx(k), 8), Math.floorDiv(kz(k), 8)), 1, Integer::sum);
        int best = -1, bx = 0, bz = 0, n = size / 8;
        for (long c : cells.keySet()) {
            int cx = (int) (c >> 32), cz = (int) c;
            for (int ox = cx - n + 1; ox <= cx; ox++)
                for (int oz = cz - n + 1; oz <= cz; oz++) {
                    int sum = 0;
                    for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) sum += cells.getOrDefault(col(ox + i, oz + j), 0);
                    if (sum > best) { best = sum; bx = ox * 8; bz = oz * 8; }
                }
        }
        return new int[]{bx, bz, size};
    }

    /** The window as "x y z state" lines for tools/ai/mc-render (gzip): the town, the ground's top layers (grass on top), water. */
    static void dump(World w, String name, int[] win, java.util.function.LongFunction<String> over) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = win[0]; x < win[0] + win[2]; x++)
            for (int z = win[1]; z < win[1] + win[2]; z++) {
                lo = Math.min(lo, w.s.ground(x, z) - 3);
                hi = Math.max(hi, Math.max(w.s.ground(x, z), w.s.water(x, z)) + 40);
            }
        try (java.io.PrintWriter out = new java.io.PrintWriter(new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(new File(DUMP, name + ".txt.gz"))), "UTF-8"))) {
            for (int x = win[0]; x < win[0] + win[2]; x++)
                for (int z = win[1]; z < win[1] + win[2]; z++)
                    for (int y = lo; y <= hi; y++) {
                        long k = key(x, y, z);
                        String st = over.apply(k);
                        if (st == null) st = w.at(x, y, z);
                        String p = path(st);
                        if (p.equals("air")) continue;
                        if (p.equals("water")) st = "minecraft:water[level=0]";
                        else if (p.equals("scaffolding")) st = "minecraft:scaffolding[bottom=false,distance=0,waterlogged=false]";
                        else if (p.equals("dirt") && w.plan.get(x, y, z) == null && y == w.s.ground(x, z) && path(w.at(x, y + 1, z)).equals("air") && !w.changed.containsKey(k)) st = "minecraft:grass_block[snowy=false]";
                        out.println(x + " " + y + " " + z + " " + st);
                    }
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        System.out.println("  dump " + name + " window " + win[0] + "," + win[1] + " size " + win[2]);
    }

    /** CityRepair.restore as CampaignCityRepair calls it: the journal is the plan (its state there, or none). */
    static void putBack(World w, Rec q) {
        int x = kx(q.pos), y = ky(q.pos), z = kz(q.pos);
        String now = w.at(x, y, z), p = w.plan.get(x, y, z);
        boolean empty = path(now).equals("air") || fluid(now) || path(now).contains("fire");
        int placed = p == null ? -1 : id(p);
        if (CityRepair.restore(id(q.state), placed, empty, CityRepair.ground(path(q.state)))) w.set(x, y, z, q.state);
    }
}
