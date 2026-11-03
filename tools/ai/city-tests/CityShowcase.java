package com.yourname.radaraddon.campaign.city;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * CITY-9 showcase: the turned houses' kinds side by side on one street at 30 degrees off the compass (every gable and roof, every
 * ground floor, every palette) and the windmill and water tower, on flat ground, dumped as "x y z state" lines for
 * tools/ai/mc-render. Usage: java ... com.yourname.radaraddon.campaign.city.CityShowcase out.txt.gz
 */
public final class CityShowcase {
    public static void main(String[] args) throws Exception {
        CityPlan plan = new CityPlan(0, 0, 200);
        int ground = 64, lev = ground;
        double ang = Math.toRadians(30), tx = Math.cos(ang), tz = Math.sin(ang), nx = -tz, nz = tx;
        // the street: 9 carriageway and a pavement each side, along the angle
        for (double a = -10; a <= 150; a += 0.5)
            for (double l = -5; l <= 5; l += 0.5) {
                int x = (int) Math.floor(a * tx + l * nx), z = (int) Math.floor(a * tz + l * nz);
                plan.set(x, lev, z, Math.abs(l) <= 4 ? "minecraft:andesite" : "minecraft:polished_andesite");
                plan.street.put(CityPlan.cell(x, z), lev);
                plan.streetKind.put(CityPlan.cell(x, z), Math.abs(l) <= 4 ? 0 : 1);
            }
        // one house per roof kind, the ground floors and palettes taking turns; widths 6-10, storeys 2-5
        String[] types = {"merchant", "merchant", "merchant", "merchant", "house", "flats", "villa", "flats", "modern"};
        double along = 0;
        for (int k = 0; k < CityAngled.ROOFS.length; k++) {
            int width = k == 5 || k == 7 ? 10 : k == 6 ? 9 : k == 8 ? 10 : 6 + k % 3;
            CityAngled.Design d = new CityAngled.Design(types[k], k == 8 ? 7 : k % CityAngled.PALETTES.length, k, k == 8 ? CityAngled.HOME : k % 4, k % 3, 2 + k % 2, 2 + (k * 3) % 4, k % 3);
            house(plan, along, 6, width, 12, d, tx, tz, nx, nz, lev);
            along += width;
        }
        // the other palettes and the warehouse on the far side of the street
        along = 0;
        for (int k = 0; k < CityAngled.PALETTES.length; k++) {
            int width = k == 0 ? 11 : 7;
            CityAngled.Design d = k == 0 ? new CityAngled.Design("warehouse", 0, CityAngled.POINT, CityAngled.LOADING, 2, 2, 5, 1)
                    : new CityAngled.Design("shop", k, new int[]{CityAngled.STEPPED, CityAngled.NECK, CityAngled.BELL, CityAngled.SPOUT}[k % 4], CityAngled.SHOP, k % 3, 3, 3 + k % 2, k % 3);
            house(plan, along, -6 - 12, width, 12, d, tx, tz, -nx, -nz, lev);   // facing the street from the other side
            along += width;
        }
        // the windmill and the water tower beyond the row
        mill(plan, 120, 12, tx, tz, nx, nz, lev, 1);
        mill(plan, 100, -14, tx, tz, nx, nz, lev, 2);
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(new File(args[0]))), java.nio.charset.StandardCharsets.UTF_8)) {
            Map<Long, Integer> done = new HashMap<>();
            for (int x = -30; x <= 160; x++)
                for (int z = -40; z <= 110; z++) for (int y = ground - 3; y <= ground; y++) if (plan.get(x, y, z) == null) w.write(x + " " + y + " " + z + " " + (y == ground ? "minecraft:grass_block[snowy=false]" : "minecraft:dirt") + "\n");
            int cut = args.length > 1 ? Integer.parseInt(args[1]) : Integer.MAX_VALUE;   // CITY-15: a cutaway this high over the ground
            plan.forEach((x, y, z, id) -> { if (!id.endsWith("air") && y <= ground + cut) { try { w.write(x + " " + y + " " + z + " " + id + "\n"); } catch (java.io.IOException e) { throw new RuntimeException(e); } } });
        }
    }

    /** A turned house whose front edge starts 6 from the street's middle line at {@code along}, on the side (vx, vz) it runs back to. */
    static void house(CityPlan plan, double along, double unused, int width, int depth, CityAngled.Design d, double tx, double tz, double vx, double vz, int lev) {
        CityAngled.Frame f = new CityAngled.Frame(along * tx + vx * 6, along * tz + vz * 6, tx, tz, vx, vz, width, depth);
        Set<Long> cells = f.cells();
        int facing = CityPlanner.facing(vx, vz);
        int[] step = CityAngled.STEP[facing];
        long door = Long.MIN_VALUE;
        double best = 99;
        int[] side = CityAngled.STEP[(facing + 1) % 4];
        for (long c : cells) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (f.v(x, z) > 1.6 || cells.contains(CityPlan.cell(x + step[0], z + step[1]))) continue;
            // CITY-15: as the planner, a door in a straight piece of wall with a room behind it
            int ix = x - step[0], iz = z - step[1];
            boolean room = cells.contains(CityPlan.cell(ix, iz));
            for (int[] q : CityAngled.STEP) if (!cells.contains(CityPlan.cell(ix + q[0], iz + q[1]))) room = false;
            if (!room || !cells.contains(CityPlan.cell(x + side[0], z + side[1])) || !cells.contains(CityPlan.cell(x - side[0], z - side[1]))) continue;
            double dd = Math.abs(f.u(x, z) - width / 2.0);
            if (dd < best) { best = dd; door = c; }
        }
        if (door == Long.MIN_VALUE)                          // no straight piece of front (the planner would leave the lot): the nearest front cell
            for (long c : cells) {
                int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
                if (f.v(x, z) > 1.6 || cells.contains(CityPlan.cell(x + step[0], z + step[1]))) continue;
                double dd = Math.abs(f.u(x, z) - width / 2.0);
                if (dd < best) { best = dd; door = c; }
            }
        for (long c : cells) plan.set(CityPlan.cellX(c), lev, CityPlan.cellZ(c), "minecraft:stone_bricks");
        CityAngled.build(plan, f, cells, lev + 1, facing, CityPlan.cellX(door), CityPlan.cellZ(door), d);
        CityInteriors.turned(plan, cells, lev + 1, facing, CityPlan.cellX(door), CityPlan.cellZ(door), d);   // CITY-15: stairs and rooms
    }

    static void mill(CityPlan plan, double along, double off, double tx, double tz, double nx, double nz, int lev, int kind) {
        double ccx = along * tx + off * nx, ccz = along * tz + off * nz;
        double rad = kind == 1 ? 5.7 : 4.7;
        Set<Long> cells = new java.util.HashSet<>();
        for (int x = (int) Math.floor(ccx - rad) - 1; x <= ccx + rad + 1; x++)
            for (int z = (int) Math.floor(ccz - rad) - 1; z <= ccz + rad + 1; z++) if (Math.hypot(x + 0.5 - ccx, z + 0.5 - ccz) <= rad) cells.add(CityPlan.cell(x, z));
        double sx0 = off > 0 ? -nx : nx, sz0 = off > 0 ? -nz : nz;
        int facing = CityPlanner.facing(-sx0, -sz0);
        int[] step = CityAngled.STEP[facing];
        double body = kind == 1 ? 4.6 : 3.1;
        int dx = (int) Math.floor(ccx + sx0 * (body - 0.5)), dz = (int) Math.floor(ccz + sz0 * (body - 0.5));
        if (kind == 1) CityAngled.windmill(plan, cells, ccx, ccz, lev + 1, facing, dx, dz, step[0], step[1]);
        else CityAngled.waterTower(plan, cells, ccx, ccz, lev + 1, facing, dx, dz);
    }
}
