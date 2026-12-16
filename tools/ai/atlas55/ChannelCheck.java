package com.yourname.radaraddon.campaign.city;

import java.util.Map;

/** Exercise the actual final block writes, including quays, barges and street grading. */
public final class ChannelCheck {
    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    static final class Valley implements CityTerrain {
        final int bank, depth, width;
        final boolean bend;
        Valley(int bank, int depth, int width, boolean bend) {
            this.bank = bank; this.depth = depth; this.width = width; this.bend = bend;
        }
        int mid(int x) { return 67 + (bend ? (int) Math.round(12 * Math.sin(x / 19.0)) : 0); }
        @Override public int ground(int x, int z) {
            if (water(x, z) == Integer.MIN_VALUE) return bank;
            return z < 0 ? 62 : 63 - depth;
        }
        @Override public int water(int x, int z) {
            return Math.abs(z - mid(x)) <= width / 2 || x >= -3 && x <= 3 && Math.abs(z + 23) <= 2
                    || x >= -16 && x <= 16 && z == -40 ? 63 : Integer.MIN_VALUE;
        }
        @Override public int seaLevel() { return 63; }
    }

    static void hydro() {
        CityTerrain t = new CityChannels(new Valley(66, 1, 3, false), 0, 0, 120);
        CityTerrain d = CityPlanner.drained(t);
        check(d.wet(0, 67) && d.wet(0, -40), "shallow channel drained");
        check(!d.wet(0, -23) && d.ground(0, -23) == 63, "isolated pool not drained");
        CityGrading.Surface grade = CityGrading.grade(t, 0, 0, 120, 16, .34, 12);
        check(grade.ponds.contains(CityPlan.cell(0, -23)), "small pool missed");
        check(!grade.ponds.contains(CityPlan.cell(0, -40)), "narrow stream graded as land");
        CityEarthworks earth = CityEarthworks.around(t, Map.of(CityPlan.cell(0, 65), 80), k -> false, 12);
        for (long c : earth.banks.keySet()) check(!t.channel(CityPlan.cellX(c), CityPlan.cellZ(c)), "airport bank in river");
        CityTerrain wet = new CityTerrain() {
            public int ground(int x, int z) { return 62; }
            public int water(int x, int z) { return 63; }
            public int seaLevel() { return 63; }
        };
        CityParams p = new CityParams(); p.capital = true; p.radius = 300;
        p.version = 54;
        check(CityPlanner.airportPlace(wet, p, 0, 0, 0, k -> false, 1, true, Integer.MAX_VALUE, 32, 32, true) != null, "legacy runway changed");
        p.version = 55;
        check(CityPlanner.airportPlace(wet, p, 0, 0, 0, k -> false, 1, true, Integer.MAX_VALUE, 32, 32, true) == null, "runway reclaimed channel");
        System.out.println("hydrology, airport and legacy control passed");
    }

    static void city(Valley t, int r) {
        CityParams p = new CityParams(); p.radius = r; p.province = 0; p.version = 55;
        CityPlan town = CityPlanner.plan(t, p, 0, 0, -r-12, 0, t.bank, 21);
        check(town.size() > 0, "empty plan");
        int bridges = 0, min = t.width, size = 2*r + 1;
        boolean[][] open = new boolean[size][size];
        for (int x = -r; x <= r; x++) {
            int n = 0;
            for (int z = t.mid(x)-t.width/2; z <= t.mid(x)+t.width/2; z++) {
                String b = town.get(x, 63, z);
                boolean water = b == null || b.equals("minecraft:water");
                long cell = CityPlan.cell(x, z);
                check(!town.ponds.contains(cell) && !town.lots.contains(cell), "land in channel at " + x + "," + z);
                if (town.bridge.contains(cell)) {
                    bridges++;
                    check(water, "blocked bridge " + x + "," + z + " " + b);
                    for (int y = 64; y <= 65; y++) {
                        String m = town.get(x, y, z);
                        check(m == null || m.equals(CityPlan.AIR), "low bridge " + x + "," + y + "," + z + " " + m);
                    }
                }
                if (water) { n++; open[x+r][z+r] = true; }
            }
            min = Math.min(n, min);
        }
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        queue.add(t.mid(-r)+r);
        boolean reached = false;
        while (!queue.isEmpty()) {
            int i = queue.poll(), x = i/size, z = i%size;
            if (!open[x][z]) continue;
            open[x][z] = false;
            if (x == size-1) { reached = true; break; }
            if (x > 0) queue.add(i-size);
            queue.add(i+size); queue.add(i-1); queue.add(i+1);
        }
        System.out.println("bank=" + t.bank + " depth=" + t.depth + " width=" + t.width + " bend=" + t.bend
                + " bridgeColumns=" + bridges + " minOpen=" + min + " connected=" + reached);
        check(reached && min > 0, "disconnected channel");
        if (!t.bend) check(bridges > 0, "missing bridge");
    }

    public static void main(String[] args) {
        hydro();
        city(new Valley(64, 9, 25, false), 220);
        city(new Valley(66, 1, 5, true), 140);
        city(new Valley(70, 2, 15, true), 150);
    }
}
