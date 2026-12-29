package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Objects;

import static java.lang.Math.*;

/**
 * The five reviewed node buildings. Coordinates are local to the top course of
 * each pad, facing south. No world, position or chunk references are retained.
 */
public final class NodeDesign {
    public static final int COUNT = 5;
    private static final int X = 27, Z = 21;
    private static final int[] HEIGHT = {42, 23, 20, 26, 17};
    private static final Plan[] PLANS = new Plan[COUNT];

    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, BlockState state);
    }

    /** Text form for deterministic blueprint exports and offline visual regressions. */
    @FunctionalInterface
    public interface TextSink {
        void put(int x, int y, int z, String block);
    }

    public static int radius(int index) {
        Objects.checkIndex(index, COUNT);
        return X;
    }

    public static int height(int index) { return HEIGHT[index]; }

    public static boolean onPad(int x, int z) {
        return x >= -X && x <= X && z >= -Z && z <= Z && abs(x) + abs(z) <= X + Z - 4;
    }

    /** Only solid load-bearing members and equipment, never trim, glass or pavement. */
    public static boolean core(int index, int x, int y, int z) {
        if (y <= 0 || y > height(index) || !onPad(x,z)) return false;
        return switch (index) {
            // Signal room and the receiver on the four-arm spider.
            case 0 -> abs(x + 9) <= 1 && y >= 13 && y <= 16 && abs(z) <= 1
                    || abs(x - 15) <= 1 && y >= 35 && y <= 37 && (z == 3 || z == 4);
            // A share of the pressure cap and the front shell of every vessel.
            case 1 -> tankCore(x + 14,y,z - 1,8,16) || tankCore(x - 2,y,z + 10,7,19)
                    || tankCore(x - 15,y,z - 3,7,14);
            // Crown of the reinforced vault and the inner pair of blast doors.
            case 2 -> abs(x) <= 3 && (y == 13 || y == (abs(x) <= 1 ? 14 : 12)) && z >= -1 && z <= 2
                    || abs(x) <= 1 && (y == 7 || y == 8) && (z == 8 || z == 9);
            // Both transformer bodies and the auxiliary switchboard.
            case 3 -> abs(abs(x) - 10) <= 1 && y >= 5 && y <= 7 && abs(z + 2) <= 1
                    || abs(x) <= 1 && (y == 5 || y == 6) && z == -1;
            // Four main portal columns and the overhead crane.
            case 4 -> (abs(x) == 7 || abs(x) == 21) && y >= 3 && y <= 7 && (z == 7 || z == 8)
                    || abs(x) <= 3 && (y == 9 || y == 10) && z == 5;
            default -> throw new IllegalArgumentException("Unknown site " + index);
        };
    }

    private static boolean tankCore(int x, int y, int z, int radius, int roof) {
        return abs(x) <= 1 && ((y == roof || y == roof + 1) && abs(z) <= 1
                || (y == 4 || y == 5) && z == radius);
    }

    /**
     * Stable bottom-up order, one visit per solid, including the full plinth at -1.
     * Use UPDATE_KNOWN_SHAPE when writing to preserve explicit stair and railing states.
     */
    public static void visit(int index, Sink out) {
        Plan p = plan(index);
        BlockState[] palette = Materials.resolve(index, p);
        for (int v : p.cells) out.put((v & 63) - X, ((v >>> 12) & 63) - 1,
                ((v >>> 6) & 63) - Z, palette[v >>> 18]);
    }

    public static void visitNames(int index, TextSink out) {
        Plan p = plan(index);
        for (int v : p.cells) out.put((v & 63) - X, ((v >>> 12) & 63) - 1,
                ((v >>> 6) & 63) - Z, p.names[v >>> 18]);
    }

    // Resolve the vanilla palette only for actual placement, never for geometry checks.
    private static final class Materials {
        private static final BlockState[][] STATES = new BlockState[COUNT][];

        static synchronized BlockState[] resolve(int index, Plan p) {
            if (STATES[index] != null) return STATES[index];
            var state = new BlockState[p.names.length];
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            for (int i = 0; i < state.length; ++i) {
                try {
                    state[i] = BlockStateParser.parseForBlock(blocks, p.names[i], false).blockState();
                } catch (CommandSyntaxException e) {
                    throw new IllegalStateException("Invalid node block " + p.names[i], e);
                }
            }
            return STATES[index] = state;
        }
    }

    // Packed cell: x+27, z+21, y+1 (six bits each), then the palette index.
    // Only occupied voxels survive compilation. Repeated visits never rebuild the model.
    private record Plan(int[] cells, String[] names) {}

    private static synchronized Plan plan(int index) {
        if (PLANS[index] != null) return PLANS[index];
        NodeDesign model = new NodeDesign(height(index));
        model.pad();
        switch (index) {
            case 0 -> model.command();
            case 1 -> model.fuel();
            case 2 -> model.magazine();
            case 3 -> model.substation();
            case 4 -> model.workshop();
            default -> throw new IllegalArgumentException("Unknown site " + index);
        }
        model.put(0, 1, 0, "lodestone");
        var palette = new LinkedHashMap<String,Integer>();
        java.util.function.Function<String,Integer> nextId = ignored -> palette.size();
        int[] cells = new int[4096];
        int count = 0;
        for (int y = -1; y <= height(index); ++y)
            for (int z = -Z; z <= Z; ++z)
                for (int x = -X; x <= X; ++x) {
                    String block = y == -1 ? (onPad(x,z) ? SLATE : null) : model.grid[y][z + Z][x + X];
                    if (block == null) continue;
                    if (count == cells.length) cells = Arrays.copyOf(cells, count * 2);
                    int id = palette.computeIfAbsent(block, nextId);
                    cells[count++] = (x + X) | ((z + Z) << 6) | ((y + 1) << 12) | (id << 18);
                }
        String[] names = palette.keySet().stream().map(k -> "minecraft:" + k).toArray(String[]::new);
        return PLANS[index] = new Plan(Arrays.copyOf(cells, count), names);
    }

    private final String[][][] grid;
    private NodeDesign(int height) {
        grid = new String[height + 1][2 * Z + 1][2 * X + 1];
    }

    private static final int[] SIDES = {-1, 1};
    private static final String
        SLATE = "polished_deepslate", GUN = "gray_concrete",
        IRON = "iron_block", METAL = "polished_andesite", PALE = "smooth_stone",
        WALL = "light_gray_concrete", ENAMEL = "white_concrete", TRIM = "quartz_pillar",
        DARK = "black_concrete", AMBER = "yellow_concrete", RED = "red_concrete",
        PUMP = "orange_terracotta", OLIVE = "green_terracotta", SHADE = "cyan_terracotta",
        GLASS = "cyan_stained_glass", LIGHT = "sea_lantern", PORT = "redstone_block",
        COPPER = "waxed_cut_copper", PATINA = "waxed_weathered_cut_copper",
        LIP = "smooth_stone_slab", CAP = "polished_deepslate_slab",
        PLATE = "polished_andesite_slab", AXLE_X = "basalt[axis=x]", AXLE_Z = "basalt[axis=z]",
        X_RAIL = "iron_bars[east=true,west=true]", Z_RAIL = "iron_bars[north=true,south=true]",
        POST = "polished_deepslate_wall[up=true]", STAIR = "polished_andesite_stairs",
        HOOK = "lightning_rod", TIRE = "black_wool";

    private void put(int x, int y, int z, String b) {
        grid[y][z + Z][x + X] = b;
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, String b) {
        for (int y = y0; y <= y1; y++)
            for (int z = z0; z <= z1; z++)
                for (int x = x0; x <= x1; x++)
                    put(x, y, z, b);
    }

    private void column(int x, int z, int bottom, int top, String b) {
        box(x, bottom, z, x, top, z, b);
    }

    private void span(int x0, int x1, int y, int z, String b) {
        box(x0, y, z, x1, y, z, b);
    }

    private void run(int x, int y, int z0, int z1, String b) {
        box(x, y, z0, x, y, z1, b);
    }

    private static int grain(int x, int z) {
        int n = x * 42331 + z * 73139;
        return ((n * (n ^ 0xb4d7)) >>> 17) % 100;
    }

    // Saw-cut concrete with expansion seams, a cut-corner curb and painted threshold.
    private void pad() {
        for (int z = -Z; z <= Z; z++) for (int x = -X; x <= X; x++) {
            int edge = min(min(X - abs(x), Z - abs(z)), X + Z - 4 - abs(x) - abs(z));
            if (edge < 0) continue;
            int n = grain(x, z);
            String pavement = edge == 0 ? SLATE : edge == 1 ? METAL :
                    x % 9 == 0 || z % 7 == 0 ? "andesite" : n < 5 ? "stone" :
                            n < 11 ? "andesite" : WALL;
            put(x, 0, z, pavement);
        }
    }

    private void bollard(int x, int z) {
        put(x, 1, z, DARK);
        put(x, 2, z, AMBER);
        put(x, 3, z, CAP);
    }

    private void floodlight(int x, int z, int h, int sign) {
        put(x, 1, z, METAL);
        column(x, z, 2, h, POST);
        span(min(x, x + sign * 2), max(x, x + sign * 2), h, z, CAP);
        put(x + 2 * sign, h - 1, z, LIGHT);
        put(x + 2 * sign, h - 2, z, "iron_trapdoor[half=top]");
    }

    // Hand-painted block stencil shared by all five engineering sections.
    private static final String[] DIGIT = {
        "111101101101111", "010110010010111", "111001111100111",
        "111001111001111", "101101111001001", "111100111001111"
    };

    private void number(int cx, int y, int z, int id, String ink) {
        for (int i = 0; i < 15; ++i) {
            if (DIGIT[0].charAt(i) == '1') put(cx - 3 + i % 3, y + 4 - i / 3, z, ink);
            if (DIGIT[id].charAt(i) == '1') put(cx + 1 + i % 3, y + 4 - i / 3, z, ink);
        }
    }

    private void stripe(int x0, int x1, int y, int z) {
        for (int x = x0; x <= x1; ++x)
            put(x, y, z, floorMod(x - y, 4) < 2 ? AMBER : DARK);
    }

    private void skid(int x, int z) {
        box(x - 1, 1, z - 1, x + 1, 1, z + 1, "spruce_slab");
        for (int d = -1; d <= 1; d++)
            run(x + d, 2, z - 1, z + 1, d == 0 ? "stripped_spruce_log[axis=z]" : "spruce_planks");
        span(x - 1, x + 1, 3, z, "chain[axis=x]");
    }

    private void vent(int x, int y, int z) {
        box(x - 2, y, z - 1, x + 2, y + 1, z + 1, METAL);
        for (int i = -1; i <= 1; i++) {
            put(x + i, y + 1, z + 1, "chiseled_deepslate");
            put(x + i, y + 2, z, "iron_trapdoor");
        }
        span(x - 2, x + 2, y + 2, z + 1, PLATE);
    }

    private void command() {
        final int cx = -6;
        // Faceted cast shell, stepped revetments and transverse reinforcement ribs.
        for (int y = 1; y <= 11; y++) {
            int taper = (y - 1) / 2;
            int width = 17 - taper, half = 13 - taper;
            for (int dx = -width; dx <= width; dx++)
                for (int dz = -half; dz <= half; dz++) {
                    int depth = min(min(width - abs(dx), half - abs(dz)),
                            width + half - abs(dx) - abs(dz) - 4);
                    if (depth < 0 || depth > 1 && y < 10) continue;
                    boolean rib = abs(dx) == 6 || abs(dx) == 12 || abs(dz) == 5;
                    String b = y <= 2 || y == 10 ? SLATE : rib ? METAL : y == 11 ? PALE :
                            y == 7 ? SHADE : WALL;
                    put(cx + dx, y, dz, b);
                }
        }
        // Recessed shutter, an inspection visor over the portal and flanking embrasures.
        box(cx - 6, 1, 7, cx + 6, 7, 13, SLATE);
        box(cx - 4, 1, 12, cx + 4, 6, 13, null);
        for (int y = 1; y <= 6; y++) {
            span(cx - 4, cx + 4, y, 11, y % 2 == 0 ? METAL : GUN);
            put(cx, y, 11, DARK);
            for (int d : SIDES) put(cx + d * 5, y, 14, y <= 2 ? AMBER : METAL);
        }
        span(cx - 6, cx + 6, 7, 14, SLATE);
        box(cx - 7, 8, 10, cx + 7, 8, 15, PLATE);
        for (int d : SIDES) {
            span(cx + d * 3 - 1, cx + d * 3 + 1, 6, 13, LIGHT);
            box(cx + d * 9 - 2, 5, 10, cx + d * 9 + 2, 6, 11, DARK);
            span(cx + d * 9 - 1, cx + d * 9 + 1, 6, 11, GLASS);
            span(cx + d * 9 - 2, cx + d * 9 + 2, 7, 11, CAP);
            run(cx + d * 4, 0, 14, 21, ENAMEL);
            bollard(cx + d * 6, 16);
        }
        stripe(cx - 4, cx + 4, 0, 14);
        box(cx - 9, 9, 4, cx + 9, 11, 9, SLATE);
        span(cx - 8, cx + 8, 10, 9, "light_blue_stained_glass");
        for (int i = -8; i <= 8; i += 4) put(cx + i, 10, 9, METAL);
        box(cx - 9, 11, 9, cx + 9, 11, 10, LIP);
        // Rooftop signal room and HVAC plenum.
        box(cx - 8, 12, -5, cx + 2, 17, 2, SHADE);
        number(cx - 3, 12, 2, 1, ENAMEL);
        box(cx - 9, 18, -6, cx + 3, 18, 3, LIP);
        for (int z : new int[]{-4, 1}) vent(cx + 7, 12, z);
        for (int i = 0; i < 2; i++) {
            int x = cx - 8 + i * 9, h = 21 + i * 4;
            column(x, -3, 18, h, "iron_bars");
            put(x, h + 1, -3, HOOK);
            for (int y = 19; y < h; y += 3) span(x - 1, x + 1, y, -3, X_RAIL);
        }
        tower(15, -6);
        // Cable bridge from the antenna feet to the command room.
        for (int z : new int[]{-5, -7}) span(3, 15, 6, z, AXLE_X);
        box(12, 1, 5, 22, 4, 10, METAL);
        vent(15, 5, 7);
        for (int x = 14; x <= 20; x += 2) column(x, 10, 2, 3, SLATE);
        box(11, 5, 9, 23, 5, 11, CAP);
        for (int x = 13; x <= 21; x += 4) bollard(x, 13);
        skid(-21, 13);
        floodlight(-24, 7, 9, 1);
    }

    private void tower(int x, int z) {
        // Four battered legs with cross-braced steel faces and two service landings.
        box(x - 5, 1, z - 5, x + 5, 2, z + 5, SLATE);
        for (int y = 3; y <= 22; ++y) {
            int r = y <= 9 ? 4 : y <= 16 ? 3 : 2;
            int f = y <= 9 ? y - 3 : y <= 16 ? y - 10 : y - 17;
            int q = (int)round(min(3, r) * abs(1 - f / (y <= 16 ? 3.0 : 2.5)));
            for (int d : SIDES) for (int i : SIDES) {
                put(x + d * r, y, z + i * r, y >= 17 ? RED : METAL);
                put(x + d * q, y, z + i * r, SLATE);
                put(x + d * r, y, z + i * q, SLATE);
            }
            put(x, y, z, IRON);
            if (y == 9 || y == 16 || y == 22) {
                box(x - r - 1, y, z - r - 1, x + r + 1, y, z + r + 1, GUN);
                for (int d : SIDES) {
                    span(x - r - 1, x + r + 1, y + 1, z + d * (r + 1), X_RAIL);
                    run(x + d * (r + 1), y + 1, z - r, z + r, Z_RAIL);
                }
            }
        }
        box(x - 2, 23, z - 2, x + 2, 25, z + 2, SLATE);
        box(x - 1, 26, z - 1, x + 1, 32, z + 1, IRON);
        // South-facing, tilted reflector. A rolled rim, segmented panels and four
        // converging arms make the receiver readable even in a distant silhouette.
        for (int dy = -8; dy <= 8; dy++) for (int dx = -10; dx <= 10; dx++) {
            double r = hypot(dx / 10.45, dy / 8.5);
            if (r > 1) continue;
            int p = z + 1 + (int)round(3.25 * r * r - .33 * dy);
            int y = 33 + dy;
            put(x + dx, y, p - 1, r > .87 ? GUN : METAL);
            put(x + dx, y, p, r > .87 ? IRON : dx == 0 || dy == 0 ? PALE : ENAMEL);
        }
        for (int d : SIDES) for (int i : SIDES) {
            int y0 = 33 + d * 5;
            int z0 = z + (d > 0 ? 2 : 5);
            for (int k = 0; k <= 12; k++) {
                double t = k / 12.0;
                put(x + i * (int)round(6 * (1 - t)), (int)round(y0 + (36 - y0) * t),
                        (int)round(z0 + (z + 9 - z0) * t), SLATE);
            }
        }
        box(x - 1, 35, z + 9, x + 1, 37, z + 10, RED);
        put(x, 36, z + 11, LIGHT);
        put(x, 42, z + 1, PORT);
    }

    private void fuel() {
        // Low bund, expansion joints, short service steps and drainage grates.
        for (int d : SIDES) {
            box(-25, 1, d * 18, 25, 2, d * 18, "stone_bricks");
            span(-25, 25, 3, d * 18, PLATE);
            box(d * 25, 1, -17, d * 25, 2, 17, "stone_bricks");
            run(d * 25, 3, -17, 17, PLATE);
            for (int k = -16; k <= 16; k += 8) {
                column(d * 25, k, 1, 3, METAL);
                column(k, d * 18, 1, 3, METAL);
            }
            for (int z = -16; z <= 16; z += 2)
                put(d * 24, 1, z, "iron_trapdoor");
        }
        tank(-14, 1, 8, 16, 1);
        tank(  2,-10, 7, 19, 2);
        tank( 15, 3, 7, 14, 3);
        // High-level inspection catwalk to the rear vessel, braced on one column.
        box(-14, 13, -10, -4, 13, -8, METAL);
        for (int z : new int[]{-10, -8}) span(-14, -4, 14, z, X_RAIL);
        column(-8, -9, 1, 12, AXLE_X);
        run(-14, 13, -9, -6, METAL);
        // Feed and return manifolds run into a pair of flanged pump skids.
        for (int k = 0; k < 2; k++) {
            int z = 12 + k * 2;
            for (int x = -16; x <= 18; ++x) {
                if (x % 5 == 0) put(x, 1, z, SLATE);
                put(x, 2, z, x % 5 == 0 ? METAL : k == 1 ? COPPER : AXLE_X);
            }
            int x = 1 - k * 2;
            run(x, 2, -3, z, k == 0 ? PALE : COPPER);
            for (int d : SIDES) {
                x = d * (14 + 3 * k);
                run(x, 2, 7, z, k == 0 ? AXLE_Z : COPPER);
                column(x, z, 2, 3, IRON);
                put(x, 4, z, RED);
                put(x, 5, z, "iron_trapdoor");
            }
        }
        for (int d : SIDES) {
            int x = d * 6;
            box(x - 2, 1, 11, x + 2, 1, 15, GUN);
            box(x - 1, 2, 12, x + 1, 3, 14, PUMP);
            column(x, 14, 2, 3, "chiseled_deepslate");
            put(x, 4, 13, "lightning_rod");
            bollard(d * 4, 20);
            for (int z = 17; z <= 19; z++)
                column(d * 3, z, 1, 3, SLATE);
            stripe(d * 14 - 3, d * 14 + 3, 2, 18);
        }
        for (int i = 0; i < 3; i++) {
            int y = 1 + i;
            span(-2, 2, y, 20 - i, STAIR + "[facing=north]");
            if (i != 2) span(-2, 2, y, 16 + i, STAIR + "[facing=south]");
        }
        floodlight(-24, 14, 9, 1);
        floodlight(24, -14, 9, -1);
    }

    private void tank(int x, int z, int r, int h, int id) {
        // Hollow shell, rolled ribs, two contrasting safety bands and a conical cap.
        for (int dx = -r - 1; dx <= r + 1; ++dx)
            for (int dz = -r - 1; dz <= r + 1; ++dz) {
                double d = hypot(dx, dz);
                if (d <= r + 1.35) put(x + dx, 1, z + dz, SLATE);
                if (d > r + .45) continue;
                if (d >= r - .84) {
                    for (int y = 2; y <= h; ++y) {
                        String coating = y == 2 || y == h ? METAL :
                                y == 4 || y == h - 3 || y == h - 2 ? RED :
                                y == 3 || y == h - 1 ? PALE : ENAMEL;
                        put(x + dx, y, z + dz, coating);
                    }
                    put(x + dx, h + 1, z + dz, abs(dx) < abs(dz) ? X_RAIL : Z_RAIL);
                }
                put(x + dx, h, z + dz, d >= r - .84 ? METAL : PALE);
                if (d < r - 2.2) put(x + dx, h + 1, z + dz, d < 2.5 ? PALE : LIP);
            }
        // Single digit fits the straight portion of the curved side.
        for (int i = 0; i < 15; ++i)
            if (DIGIT[id].charAt(i) == '1') put(x - 1 + i % 3, 10 - i / 3, z + r, GUN);
        put(x, h + 2, z, METAL);
        put(x, h + 3, z, RED);
        put(x, h + 4, z, "iron_trapdoor");
        column(x + 3, z - 1, h + 1, h + 2, AXLE_Z);
        put(x + 3, h + 3, z - 1, PLATE);
        int side = id == 3 ? 1 : -1;
        int sx = x + side * r;
        column(sx + side, z, 2, h, "ladder[facing=" + (side == 1 ? "east" : "west") + "]");
        for (int y = 4; y <= h; y += 4) {
            run(sx + 2 * side, y, z - 1, z + 1, Z_RAIL);
            for (int d : SIDES) put(sx + side, y, z + d, X_RAIL);
        }
        column(x - 4, z + r, 2, h, IRON);
        for (int y = 2; y <= h; y += 6) put(x - 4, y, z + r, PUMP);
        run(x - 4, h + 1, z + r - 3, z + r, METAL);
    }

    private void magazine() {
        // Elliptical reinforced barrel vault, concealed by an asymmetric grass bank.
        for (int x = -26; x <= 26; ++x) {
            int a = abs(x);
            int vault = a <= 12 ? 4 + (int)round(sqrt(144 - a * a) * .8) : 0;
            for (int z = -20; z <= 13; ++z) {
                int edge = min(26 - a, min(z + 21, 14 - z));
                int cap = min(17, min((z + 21) * 2, (26 - a) * 3 / 2));
                if (a > 12) cap = min(cap, (14 - z) * 2 + (26 - a) / 3);
                if (cap <= 0) continue;
                int soil = cap - (grain(x, z) < 8 && edge >= 5 ? 1 : 0);
                if (a <= 12 && z >= -13 && z <= 9) {
                    box(x, max(1, vault - 1), z, x, vault, z, SLATE);
                    if (a >= 11 || z == -13) column(x, z, 1, vault, SLATE);
                    if (z >= 6) soil = min(soil, vault + 9 - z);
                } else if (a <= 12 && z > 9) continue;
                column(x, z, (a <= 12 && z >= -13) ? vault + 1 : 1, soil - 1, "dirt");
                if (soil > vault || a > 12 || z < -13)
                    put(x, soil, z, grain(x, z) < 6 ? "coarse_dirt" : "grass_block");
            }
        }
        // Double portal with battered retaining wings. No live explosives.
        for (int x = -23; x <= 23; ++x) {
            int a = abs(x);
            int top = a <= 12 ? 4 + (int)round(sqrt(144 - a * a) * .8) : max(1, 18 - a);
            if (a <= 12) {
                box(x, 1, 9, x, top, 11, WALL);
                box(x, max(1, top - 1), 10, x, top, 12, METAL);
                put(x, top + 1, 11, LIP);
                if (a >= 9) column(x, 12, 1, top, SLATE);
            } else {
                int z = 12 + (a - 12) / 3;
                box(x, 1, z - 2, x, top + 1, z, "stone_bricks");
                put(x, top + 2, z, PLATE);
            }
        }
        box(-8, 1, 8, 8, 8, 13, SLATE);
        box(-6, 1, 10, 6, 7, 13, null);
        for (int y = 1; y <= 7; ++y) {
            span(-6, 6, y, 9, y % 2 == 0 ? SHADE : OLIVE);
            put(0, y, 9, DARK);
            for (int d : SIDES) {
                put(5 * d, y, 9, GUN);
                span(7 * d - (d < 0 ? 1 : 0), 7 * d + (d > 0 ? 1 : 0), y, 14,
                        y % 4 < 2 ? AMBER : DARK);
            }
        }
        for (int y = 8; y <= 9; ++y) stripe(-8, 8, y, 14);
        box(-9, 10, 12, 9, 10, 15, CAP);
        box(-4, 10, 10, 4, 14, 12, SHADE);
        number(0, 10, 12, 3, ENAMEL);
        for (int d : SIDES) {
            span(d * 4 - 1, d * 4 + 1, 7, 13, LIGHT);
            run(6 * d, 0, 12, 21, AMBER);
            for (int z = 15; z <= 19; z += 4) bollard(9 * d, z);
            vent(6 * d, 18, -4);
            box(4 * d - 1, 16, -5, 4 * d + 1, 17, -3, METAL);
            floodlight(22 * d, 16, 9, -d);
        }
        stripe(-6, 6, 0, 13);
        for (int z = 15; z <= 19; z += 2) span(-1, 1, 0, z, ENAMEL);
        for (int x : new int[]{-17, -13, 15, 19}) skid(x, 17);
        skid(-15, 20);
    }

    private void substation() {
        // Concrete switchyard on a gravel bed. Bonded steel perimeter, offset gate.
        for (int x = -24; x <= 24; x++) for (int z = -17; z <= 17; z++)
            if (abs(z - 6) > 1 && abs(x) > 2)
                put(x, 0, z, grain(x, z) < 12 ? "cobblestone" : "gravel");
        for (int d : SIDES) {
            for (int x = -25; x <= 25; x++) {
                if (d > 0 && abs(x) < 5) continue;
                column(x, 18 * d, 1, 2, x % 5 == 0 ? METAL : X_RAIL);
                if (x % 5 == 0) put(x, 3, 18 * d, CAP);
            }
            for (int z = -17; z <= 17; z++)
                column(25 * d, z, 1, 2, z % 6 == 0 ? METAL : Z_RAIL);
            column(5 * d, 18, 1, 4, SLATE);
            put(5 * d, 5, 18, LIGHT);
            bollard(4 * d, 20);
            run(2 * d, 0, 9, 21, AMBER);
            transformer(d * 10, -2);
            gantryLeg(d * 20, -12);
        }
        box(-23, 18, -13, 23, 18, -11, SLATE);
        for (int z : new int[]{-13, -11}) {
            span(-23, 23, 21, z, METAL);
            for (int x = -22; x <= 22; ++x)
                put(x, 19 + floorMod(x, 4) / 2, z, IRON);
        }
        for (int x = -22; x <= 22; x += 4) run(x, 21, -13, -11, METAL);
        // Two independent banks of three phases, each ending at an outdoor bushing.
        for (int side : SIDES) for (int k = -1; k <= 1; k++) {
            int x = 10 * side + 4 * k;
            column(x, -11, 15, 17, "quartz_pillar");
            put(x, 14, -11, COPPER);
            for (int z = -10; z <= -2; z++) {
                int y = (int)round(14 - (z + 11) / 4.5 - 2 * sin((z + 11) * PI / 9));
                put(x, y, z, "chain[axis=z]");
            }
            put(x, 12, -2, COPPER);
            put(x, 22, -12, IRON);
            column(x, -12, 23, 24, "end_rod");
        }
        for (int x = -20; x <= 20; x += 4) put(x, 21, -11, COPPER);
        // Rectifier, porcelain bottles, copper links and outgoing breakers.
        for (int x = 6; x <= 21; x += 5) {
            box(x - 1, 1, 9, x + 1, 2, 13, METAL);
            for (int z : new int[]{9, 13}) {
                column(x, z, 3, 6, COPPER);
                for (int y : new int[]{4, 6}) put(x, y, z, TRIM);
                put(x, 7, z, PATINA);
            }
            run(x, 7, 10, 12, "chain[axis=z]");
            put(x, 3, 11, AMBER);
        }
        for (int z : new int[]{9, 13}) span(6, 21, 8, z, AXLE_X);
        box(-22, 1, 7, -7, 7, 15, SHADE);
        box(-23, 8, 6, -6, 8, 16, LIP);
        vent(-16, 9, 10);
        number(-17, 2, 15, 4, ENAMEL);
        box(-11, 1, 15, -8, 5, 15, SLATE);
        box(-10, 3, 15, -9, 4, 15, GLASS);
        span(-11, -8, 6, 15, AMBER);
        // Yellow lightning flash over the auxiliary breaker cabinet.
        box(-2, 1, -3, 2, 6, -1, GUN);
        for (int y = 1; y <= 5; ++y)
            put(y <= 2 ? y - 1 : y - 4, y, -1, AMBER);
        span(-1, 1, 3, -1, AMBER);
        floodlight(23, 15, 9, -1);
    }

    private void transformer(int x, int z) {
        box(x - 7, 1, z - 5, x + 7, 1, z + 5, SLATE);
        box(x - 5, 2, z - 3, x + 5, 7, z + 3, PATINA);
        box(x - 6, 8, z - 4, x + 6, 8, z + 4, GUN);
        for (int side : SIDES) {
            for (int dx = -5; dx <= 5; dx += 2)
                column(x + dx, z + side * 4, 2, 7, "basalt");
            for (int y = 2; y <= 7; y += 5)
                span(x - 5, x + 5, y, z + side * 4, METAL);
            column(x + 6 * side, z + 1, 2, 9, COPPER);
            put(x + 6 * side, 10, z + 1, PLATE);
            for (int dz = -3; dz <= 3; dz += 2)
                column(x + 6 * side, z + dz, 2, 7, METAL);
        }
        for (int dx = -4; dx <= 4; dx += 4) {
            put(x + dx, 9, z, IRON);
            put(x + dx, 10, z, "polished_blackstone_wall[up=true]");
            put(x + dx, 11, z, TRIM);
            column(x + dx, z + 3, 9, 10, COPPER);
            put(x + dx, 11, z + 3, "end_rod");
        }
        span(x - 4, x + 4, 10, z - 3, "quartz_pillar[axis=x]");
        for (int dx : SIDES) put(x + dx * 3, 9, z - 3, METAL);
    }

    private void gantryLeg(int x, int z) {
        box(x - 3, 1, z - 3, x + 3, 2, z + 3, METAL);
        for (int y = 3; y <= 17; y++) {
            int q = abs((y - 3) % 4 - 2);
            for (int side : SIDES) {
                for (int d : SIDES) {
                    put(x + 2 * side, y, z + 2 * d, GUN);
                    put(x + q * side, y, z + 2 * d, METAL);
                    put(x + 2 * side, y, z + q * d, METAL);
                }
                if ((y - 3) % 4 == 0) {
                    span(x - 2, x + 2, y, z + 2 * side, SLATE);
                    run(x + 2 * side, y, z - 2, z + 2, SLATE);
                }
            }
        }
        column(x, z, 19, 25, "iron_bars");
        put(x, 26, z, PORT);
    }

    private void workshop() {
        // Three high open bays. Exposed lattice trusses, raised skylights and
        // cantilever eaves keep the crane and service vehicles visible from the apron.
        for (int x : new int[]{-21, -7, 7, 21}) {
            for (int z : new int[]{-15, -4, 7}) {
                box(x - 1, 1, z - 1, x + 1, 2, z + 1, METAL);
                column(x, z, 3, 12, SLATE);
                column(x, z + 1, 3, 11, GUN);
                for (int d : SIDES)
                    for (int k = 1; k <= 3; k++)
                        put(x + d * k, 8 + k, z, SLATE);
                if (z == 7) {
                    put(x, 2, 8, AMBER);
                    put(x, 3, 8, DARK);
                    put(x, 4, 8, AMBER);
                    put(x, 9, 8, LIGHT);
                }
            }
            run(x, 12, -16, 9, GUN);
            run(x, 0, 9, 20, ENAMEL);
            bollard(x, 11);
        }
        box(-21, 1, -16, 21, 10, -16, SHADE);
        for (int x : new int[]{-14, 0, 14}) {
            box(x - 5, 6, -16, x + 5, 8, -16, GLASS);
            span(x - 6, x + 6, 10, 8, GUN);
            for (int z : new int[]{-15, -4, 7}) {
                span(x - 6, x + 6, 11, z, SLATE);
                span(x - 6, x + 6, 12, z, AMBER);
                for (int dx = -6; dx <= 6; dx++)
                    column(x + dx, z, 13, 15 - abs(dx) / 2, dx % 3 == 0 ? METAL : X_RAIL);
            }
            for (int dx = -7; dx <= 7; ++dx) {
                int y = 16 - abs(dx) / 2;
                for (int z = -17; z <= 9; ++z) {
                    boolean window = (z >= -13 && z <= -10 || z >= -3 && z <= 1) && abs(dx) < 5;
                    put(x + dx, y, z, window ? GLASS : z % 5 == 0 ? SHADE : METAL);
                    if (z == 9 || z == -17) put(x + dx, y - 1, z, SLATE);
                }
                if (dx == 0) run(x, 17, -17, 9, LIP);
            }
            for (int z : new int[]{-10, -2, 5}) {
                for (int d : SIDES) column(x + d * 2, z, 12, 14, "chain");
                span(x - 2, x + 2, 11, z, LIGHT);
            }
            for (int z : new int[]{10, 14, 18}) span(x - 1, x + 1, 0, z, AMBER);
            stripe(x - 5, x + 5, 0, 9);
        }
        // Louvred end wall of the equipment store, striped crane rail and chain fall.
        box(8, 1, 4, 20, 9, 5, GUN);
        for (int y = 1; y <= 8; ++y)
            span(9, 19, y, 5, y % 2 == 0 ? METAL : WALL);
        number(14, 3, 5, 5, GUN);
        span(-6, 6, 9, 5, AMBER);
        span(-6, 6, 10, 5, AMBER);
        stripe(-2, 2, 9, 6);
        column(0, 6, 5, 8, "chain");
        put(0, 4, 6, AMBER);
        put(1, 4, 6, "polished_blackstone_stairs[facing=east]");
        // Cabinet stacks, the workbench and tyres on the rear wall.
        for (int x = -19; x <= 5; x += 4) {
            box(x, 1, -14, x + 2, 2, -12, x % 3 == 0 ? RED : METAL);
            span(x, x + 2, 3, -12, IRON);
        }
        for (int z = -12; z <= 0; z += 4) {
            tireRack(5, z);
            tireRack(-19, z);
        }
        truck(-14, 14, OLIVE, false);
        truck(0, -1, PUMP, true);
        truck(14, 19, SHADE, false);
        skid(-4, 15);
        skid(2, 14);
        for (int x : new int[]{-24, 24}) {
            for (int z = -8; z <= 4; z += 6) skid(x, z);
            floodlight(x, 14, 8, -Integer.signum(x));
        }
    }

    private void tireRack(int x, int z) {
        for (int y = 1; y <= 4; ++y) put(x, y, z, TIRE);
        put(x, 5, z, CAP);
    }

    /** Parked block sculptures. z is the front bumper. */
    private void truck(int x, int z, String paint, boolean crane) {
        box(x - 2, 2, z - 12, x + 2, 2, z - 1, DARK);
        for (int d : SIDES) {
            for (int axle : new int[]{z - 2, z - 8, z - 11}) {
                int wx = x + 3 * d;
                column(wx, axle, 1, 3, TIRE);
                run(wx, 2, axle - 1, axle + 1, TIRE);
                put(wx, 2, axle, "polished_basalt[axis=x]");
                run(wx, 4, axle - 1, axle + 1, CAP);
            }
            run(x + 2 * d, 1, z - 11, z - 2, DARK);
            put(x + 2 * d, 3, z, LIGHT);
            put(x + 3 * d, 5, z - 1, DARK);
        }
        box(x - 2, 3, z - 4, x + 2, 4, z - 1, paint);
        box(x - 2, 5, z - 4, x + 2, 5, z - 2, "black_stained_glass");
        for (int d : SIDES) put(x + 2 * d, 5, z - 2, paint);
        put(x, 5, z - 2, GUN);
        box(x - 2, 6, z - 4, x + 2, 6, z - 1, PLATE);
        span(x - 2, x + 2, 2, z, GUN);
        span(x - 1, x + 1, 3, z, "chiseled_deepslate");
        put(x, 2, z, ENAMEL);
        box(x - 2, 3, z - 12, x + 2, 3, z - 5, METAL);
        if (crane) {
            box(x - 1, 4, z - 10, x + 1, 6, z - 8, PUMP);
            box(x - 1, 7, z - 11, x + 1, 7, z - 4, AMBER);
            for (int k = -2; k <= 1; k++) put(x + k, 4, z - 12, k % 2 == 0 ? DARK : AMBER);
            put(x, 8, z - 8, PORT);
        } else {
            box(x - 2, 4, z - 12, x + 2, 5, z - 5, paint);
            for (int i = 5; i <= 12; ++i)
                span(x - 2, x + 2, 6, z - i, i % 3 == 0 ? SLATE : "brown_terracotta");
            box(x - 1, 7, z - 12, x + 1, 7, z - 5, CAP);
        }
    }
}
