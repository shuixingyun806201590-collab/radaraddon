import com.yourname.radaraddon.campaign.city.CityRepair;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CITY-33 (user 11-09 "城市会缓慢的修复 ... 24小时就会修好（路面）被炸烂的房子会有脚手架装饰 48小时后就完全修好 拆除脚手架"): CityRepair, the
 * rules a built town mends itself by (tools/ai/test_city_repair.py): the clock, ground or building, what goes back, scaffolding.
 */
public class CityRepairChecks {
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    /** A small world: 'S' solid, 'L' leaves (solid, covering nothing), 'W' water (neither solid nor air), else air. */
    static final class Box implements CityRepair.World {
        final Map<Long, Character> m = new HashMap<>();
        final Set<Long> keep = new HashSet<>();

        static long key(int x, int y, int z) {
            return ((long) (x & 0xfffff) << 40) | ((long) (y & 0xfffff) << 20) | (z & 0xfffff);
        }

        Box fill(int x0, int x1, int y0, int y1, int z0, int z1, char c) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                if (c == ' ') m.remove(key(x, y, z)); else m.put(key(x, y, z), c);
            }
            return this;
        }

        public boolean solid(int x, int y, int z) {
            Character c = m.get(key(x, y, z));
            return c != null && (c == 'S' || c == 'L');
        }

        public boolean cover(int x, int y, int z) {
            Character c = m.get(key(x, y, z));
            return c != null && c == 'S';
        }

        public boolean air(int x, int y, int z) {
            return !m.containsKey(key(x, y, z));
        }

        public boolean keep(int x, int y, int z) {
            return keep.contains(key(x, y, z));
        }
    }

    /** Ground to 64 over 0..40 × 0..40; a house: walls x 10..16 × z 10..16, 65..70, a flat roof at 71, inside hollow. */
    static Box town() {
        Box b = new Box().fill(0, 40, 50, 64, 0, 40, 'S');
        b.fill(10, 16, 65, 71, 10, 16, 'S').fill(11, 15, 65, 70, 11, 15, ' ');
        b.fill(30, 30, 65, 68, 30, 30, 'S');                                   // a lamp post on the street
        b.fill(20, 24, 66, 66, 30, 32, 'S').fill(20, 24, 65, 65, 30, 32, ' ');  // an arcade's canopy two over the street
        return b;
    }

    public static void main(String[] a) {
        // ---- the clock
        long H = CityRepair.HOUR;
        check(CityRepair.due(24 * H - 1, 0, 0) == CityRepair.WAITING, "the clock: 24 hours less a tick after the damage: waiting");
        check(CityRepair.due(24 * H, 0, 0) == CityRepair.CREW, "the clock: 24 hours: the ground mended, scaffolding up");
        check(CityRepair.due(48 * H - 1, 0, 0) == CityRepair.CREW, "the clock: 48 hours less a tick: still the crew");
        check(CityRepair.due(48 * H, 0, 0) == CityRepair.MENDED, "the clock: 48 hours: all mended, scaffolding down");
        check(CityRepair.due(50 * H, 30 * H, 0) == CityRepair.WAITING, "the clock: somebody near at hour 30 starts it again (20 quiet hours: waiting)");
        check(CityRepair.due(78 * H, 30 * H, 0) == CityRepair.MENDED, "the clock: 48 quiet hours after the last visit: mended");
        check(CityRepair.due(34 * H, 0, 10 * H) == CityRepair.CREW, "the clock: damage done while nobody was near counts from itself");
        check(CityRepair.STREETS_AFTER == 24000 && CityRepair.HOUSES_AFTER == 48000, "the clock: 24 and 48 Minecraft hours (a day is 24000 ticks)");

        // ---- ground or building
        Box t = town();
        check(CityRepair.kind(t, 5, 64, 5) == CityRepair.GROUND, "kind: a street block is ground");
        check(CityRepair.kind(t, 5, 61, 5) == CityRepair.GROUND, "kind: the fill under a street is ground (a crater goes back with it)");
        check(CityRepair.kind(t, 9, 64, 12) == CityRepair.GROUND, "kind: the pavement against a house is ground");
        check(CityRepair.kind(t, 10, 66, 12) == CityRepair.BUILDING, "kind: a house's wall is a building's");
        check(CityRepair.kind(t, 13, 71, 13) == CityRepair.BUILDING, "kind: its roof is a building's");
        check(CityRepair.kind(t, 13, 64, 13) == CityRepair.BUILDING, "kind: its floor under the roof is a building's");
        check(CityRepair.kind(t, 30, 66, 30) == CityRepair.BUILDING, "kind: a lamp post is a building's (it goes back with the houses)");
        check(CityRepair.kind(t, 22, 64, 31) == CityRepair.BUILDING, "kind: a floor under a canopy two up is a building's");
        Box hill = new Box();
        for (int x = 0; x <= 20; x++) hill.fill(x, x, 40, 60 + x / 2, 0, 20, 'S');
        check(CityRepair.kind(hill, 10, 65, 10) == CityRepair.GROUND, "kind: a street up a hill (1 in 2) is ground");
        Box more = town();
        more.fill(9, 9, 78, 78, 10, 16, 'S');                                   // a cornice 14 over the pavement beside the house
        check(CityRepair.kind(more, 9, 64, 12) == CityRepair.GROUND, "kind: the pavement under a cornice is ground");
        more.fill(3, 7, 68, 71, 3, 7, 'L');                                     // a street tree's crown
        check(CityRepair.kind(more, 5, 64, 5) == CityRepair.GROUND, "kind: the street under a tree's crown is ground (leaves cover nothing)");
        more.fill(30, 40, 60, 64, 0, 10, ' ');                                  // a terrace 4 lower beside the street at x 29
        check(CityRepair.kind(more, 29, 64, 5) == CityRepair.GROUND, "kind: a street at the top of a terrace's drop is ground");
        more.fill(0, 6, 65, 67, 20, 20, 'S');                                   // a garden wall, one thick, 3 high
        check(CityRepair.kind(more, 3, 67, 20) == CityRepair.BUILDING, "kind: a garden wall's top is a building's (it stands up from the ground)");
        check(CityRepair.kind(more, 10, 69, 12) == CityRepair.BUILDING, "kind: a wall's top course under a flat roof is a building's");
        Box row = new Box().fill(0, 40, 50, 64, 0, 40, 'S');                   // two houses sharing a party wall 3 thick
        row.fill(10, 26, 65, 72, 10, 16, 'S').fill(11, 16, 65, 71, 11, 15, ' ').fill(20, 25, 65, 71, 11, 15, ' ');
        check(CityRepair.kind(row, 18, 67, 13) == CityRepair.BUILDING, "kind: a party wall 3 thick between two houses is a building's (rooms beside it)");
        more.fill(18, 18, 67, 67, 4, 8, 'S');                                   // a balcony 3 over the pavement, one deep
        check(CityRepair.kind(more, 18, 64, 6) == CityRepair.GROUND, "kind: the pavement under a balcony is ground");
        Box bridge = new Box().fill(0, 40, 40, 50, 0, 40, 'S').fill(0, 40, 51, 62, 0, 40, 'W').fill(0, 40, 66, 66, 18, 20, 'S');
        check(CityRepair.kind(bridge, 20, 66, 19) == CityRepair.BUILDING, "kind: a narrow bridge deck over water is a building's");
        bridge.fill(0, 40, 66, 66, 10, 28, 'S');
        check(CityRepair.kind(bridge, 20, 66, 19) == CityRepair.BUILDING, "kind: the middle of a deck 19 wide over water is a building's (hollow under)");
        check(CityRepair.kind(t, 12, 71, 12) == CityRepair.BUILDING, "kind: the middle of a flat roof (all roof round it) is a building's");

        // ---- what goes back
        check(CityRepair.restore(7, 7, true, false), "restore: the town's block as it placed it, into air: back");
        check(!CityRepair.restore(7, 7, false, false), "restore: something stands there now (a player built): not back");
        check(!CityRepair.restore(7, 9, true, false), "restore: the town placed another block a player had changed: not back");
        check(CityRepair.restore(3, -1, true, true), "restore: common ground the town never touched (a crater's dirt): back");
        check(!CityRepair.restore(5, -1, true, false), "restore: a player's own block broken in the town: not given back");
        check(CityRepair.ground("dirt") && CityRepair.ground("stone") && CityRepair.ground("grass_block"), "ground: dirt, stone, grass");
        check(!CityRepair.ground("diamond_block") && !CityRepair.ground("oak_planks") && !CityRepair.ground("chest"), "ground: not a player's or a house's block");

        // ---- scaffolding
        Box s = town();
        List<int[]> broken = new ArrayList<>();
        for (int z = 11; z <= 13; z++) for (int y = 66; y <= 68; y++) { broken.add(new int[]{10, y, z}); s.fill(10, 10, y, y, z, z, ' '); }
        broken.add(new int[]{9, 68, 12});   // a sill stone sticking out over the street, broken too
        List<int[]> cols = CityRepair.scaffold(s, broken, 24);
        check(!cols.isEmpty(), "scaffold: a hole in a wall gets scaffolding (" + cols.size() + " columns)");
        Set<Long> holes = new HashSet<>();
        for (int[] q : broken) holes.add(Box.key(q[0], q[1], q[2]));
        boolean stands = true, empty = true, onHole = false, touching = false, beside = true, low = true;
        for (int i = 0; i < cols.size(); i++) {
            int[] c = cols.get(i);
            stands &= s.solid(c[0], c[2] - 1, c[1]);
            for (int y = c[2]; y <= c[3]; y++) { empty &= s.air(c[0], y, c[1]); onHole |= holes.contains(Box.key(c[0], y, c[1])); }
            low &= c[3] <= 69;
            boolean by = false;
            for (int[] q : broken) by |= Math.abs(q[0] - c[0]) + Math.abs(q[2] - c[1]) == 1;
            beside &= by;
            for (int k = 0; k < i; k++) touching |= Math.abs(cols.get(k)[0] - c[0]) <= 1 && Math.abs(cols.get(k)[1] - c[1]) <= 1;
        }
        check(stands, "scaffold: every column stands on a solid block");
        check(empty, "scaffold: every column only in empty cells");
        check(!onHole, "scaffold: no column through a broken block (it goes back there)");
        check(!touching, "scaffold: no two columns in touching cells");
        check(beside, "scaffold: every column beside a broken block");
        check(low, "scaffold: no column higher than one over the highest broken block");
        boolean outside = false;
        for (int[] c : cols) outside |= c[0] <= 9 && c[2] == 65;
        check(outside, "scaffold: a column outside the house, from the street up");
        check(CityRepair.scaffold(s, broken, 1).size() == 1, "scaffold: at most max columns");
        Box h = town();
        h.fill(10, 10, 66, 67, 12, 12, ' ');
        h.fill(8, 8, 68, 68, 12, 12, 'S').fill(9, 9, 68, 68, 11, 11, 'S').fill(9, 9, 68, 68, 13, 13, 'S');   // round a broken sill
        List<int[]> sill = new ArrayList<>(List.of(new int[]{10, 66, 12}, new int[]{10, 67, 12}, new int[]{9, 68, 12}));
        boolean through = false;
        for (int[] c : CityRepair.scaffold(h, sill, 24)) for (int y = c[2]; y <= c[3]; y++) through |= c[0] == 9 && c[1] == 12 && y == 68;
        check(!through, "scaffold: no column through a broken block (a sill over it: it goes back there)");
        Box k = town();
        for (int z = 11; z <= 13; z++) for (int y = 66; y <= 68; y++) k.fill(10, 10, y, y, z, z, ' ');
        List<int[]> wall = new ArrayList<>();
        for (int z = 11; z <= 13; z++) for (int y = 66; y <= 68; y++) wall.add(new int[]{10, y, z});
        for (int z = 9; z <= 15; z++) { k.fill(9, 9, 64, 64, z, z, ' '); k.keep.add(Box.key(9, 64, z)); }   // the street beside it cratered, still to go back
        boolean keepHit = false;
        for (int[] c : CityRepair.scaffold(k, wall, 24)) for (int y = c[2]; y <= c[3]; y++) keepHit |= k.keep(c[0], y, c[1]);
        check(!keepHit, "scaffold: no column in the street's crater still to go back");

        System.out.println("CityRepairChecks checks=" + checks + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
