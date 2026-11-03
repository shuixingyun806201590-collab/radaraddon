package com.yourname.radaraddon.campaign.city;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/**
 * CITY-12 showcase: every landmark design side by side on one street running east (the town towers, the lighthouses, the mills,
 * the water towers on its north side, each on its round site as a town gives it) and the four street tree kinds along its south
 * pavement, on flat ground, dumped as "x y z state" lines for tools/ai/mc-render.
 * Usage: java ... com.yourname.radaraddon.campaign.city.CitySkyline out.txt.gz
 */
public final class CitySkyline {
    public static void main(String[] args) throws Exception {
        CityPlan plan = new CityPlan(0, 0, 300);
        int ground = 64, lev = ground, w = 6;
        for (int x = -10; x <= 260; x++)
            for (int z = -w; z <= w; z++) {
                plan.set(x, lev, z, Math.abs(z) <= 4 ? "minecraft:andesite" : "minecraft:polished_andesite");
                plan.street.put(CityPlan.cell(x, z), lev);
                plan.streetKind.put(CityPlan.cell(x, z), Math.abs(z) <= 4 ? 0 : 1);
            }
        String[] pal = CityAngled.PALETTES[0];
        double along = 6;
        for (int d = 0; d < CityLandmarks.TOWERS.length; d++, along += 16) site(plan, 3, d, along, lev, w, pal);
        for (int d = 0; d < CityLandmarks.LIGHTS.length; d++, along += 16) site(plan, 4, d, along, lev, w, pal);
        for (int d = 0; d < CityAngled.MILLS.length; d++, along += 22) site(plan, 1, d, along, lev, w, pal);
        for (int d = 0; d < CityAngled.WATERS.length; d++, along += 16) site(plan, 2, d, along, lev, w, pal);
        // the street trees on the south pavement, three of each kind
        for (int k = 0; k < CityIdentity.TREES.length; k++)
            for (int i = 0; i < 3; i++) CityTrees.tree(plan, 10 + k * 30 + i * 8, lev + 1, w, k, c -> true);
        try (java.io.Writer out = new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(new File(args[0]))), java.nio.charset.StandardCharsets.UTF_8)) {
            for (int x = -30; x <= 290; x++)
                for (int z = -40; z <= 30; z++) for (int y = ground - 3; y <= ground; y++) if (plan.get(x, y, z) == null) out.write(x + " " + y + " " + z + " " + (y == ground ? "minecraft:grass_block[snowy=false]" : "minecraft:dirt") + "\n");
            plan.forEach((x, y, z, id) -> { if (!id.endsWith("air")) { try { out.write(x + " " + y + " " + z + " " + id + "\n"); } catch (java.io.IOException e) { throw new RuntimeException(e); } } });
        }
    }

    /** A landmark of a kind (1 mill, 2 water tower, 3 town tower, 4 lighthouse) and design on its round site north of the street at {@code along}. */
    static void site(CityPlan plan, int kind, int design, double along, int lev, int w, String[] pal) {
        double rad = new double[]{0, 5.7, 4.7, 4.8, 4.8}[kind];
        double body = kind == 1 ? CityAngled.millBody(design) : kind == 2 ? CityAngled.waterBody(design) : kind == 3 ? CityLandmarks.towerBody(design) : CityLandmarks.lightBody(design);
        double nx = 0, nz = -1, ccx = along + 0.5, ccz = -(w + 1.5 + rad);
        Set<Long> cells = new HashSet<>();
        for (int x = (int) Math.floor(ccx - rad) - 1; x <= ccx + rad + 1; x++)
            for (int z = (int) Math.floor(ccz - rad) - 1; z <= ccz + rad + 1; z++) if (Math.hypot(x + 0.5 - ccx, z + 0.5 - ccz) <= rad) cells.add(CityPlan.cell(x, z));
        int facing = CityPlanner.facing(nx, nz);
        int[] step = CityAngled.STEP[facing];
        int dx = (int) Math.floor(ccx - nx * (body - 0.5)), dz = (int) Math.floor(ccz - nz * (body - 0.5)), floor = lev + 1;
        for (long c : cells) plan.set(CityPlan.cellX(c), lev, CityPlan.cellZ(c), "minecraft:stone_bricks");
        for (int z = dz + 1; z < -w; z++) plan.set(dx, lev, z, "minecraft:polished_andesite");   // the path to the pavement
        switch (kind) {
            case 1: CityAngled.mill(design, plan, cells, ccx, ccz, floor, facing, dx, dz, step[0], step[1]); break;
            case 2: CityAngled.water(design, plan, cells, ccx, ccz, floor, facing, dx, dz); break;
            case 3: CityLandmarks.tower(design, plan, cells, ccx, ccz, floor, facing, dx, dz, pal[1], pal[3], "minecraft:deepslate_tiles"); break;
            default: CityLandmarks.light(design, plan, cells, ccx, ccz, floor, facing, dx, dz);
        }
    }
}
