package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;

/** Four small, destructible static objectives. No containers, explosives, spawners or combat units. */
final class RoadTargetPlan {
    static final int KINDS = 4, RADIUS = 5, KEEP_CLEAR = 192, SPACING = 320;
    static final int COLUMNS = 9 * 7, HEIGHT = 7;
    static final long COOLDOWN_MS = 6L * 60 * 60 * 1000;
    static final List<RoadTargetPlan> TYPES = List.of(
            new RoadTargetPlan(0), new RoadTargetPlan(1), new RoadTargetPlan(2), new RoadTargetPlan(3));

    final List<RoadTargetCell> cells;
    final List<RoadTargetCell> vital;
    private final RoadTargetCell[] volume = new RoadTargetCell[COLUMNS * HEIGHT];

    RoadTargetCell at(int column, int height) {
        return volume[column * HEIGHT + height];
    }

    static boolean covered(int x, int z, double px, double pz, double range) {
        double dx = x - px, dz = z - pz, r = range + RADIUS + 1;
        return dx * dx + dz * dz <= r * r;
    }

    static boolean cleared(int remaining, int total) {
        return total > 0 && remaining >= 0 && remaining * 2 <= total;
    }

    static boolean canBuild(long deadline, long now, boolean nearPlayer) {
        return now >= deadline && !nearPlayer;
    }

    static int freeSlot(int district, int usedMask, int start) {
        if (district < 0) return -1;
        for (int i = 0; i < KINDS; i++) {
            int kind = Math.floorMod(start + i, KINDS);
            if ((usedMask & (1 << kind)) == 0) return district * KINDS + kind;
        }
        return -1;
    }

    private RoadTargetPlan(int type) {
        var blocks = new ArrayList<RoadTargetCell>();
        for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++)
            blocks.add(new RoadTargetCell(x, 0, z, z == -3 && Math.abs(x) == 4 ?
                    "yellow_terracotta" : "andesite", false));
        switch (type) {
            case 0 -> { // Supply tent. The stacked cargo under the canvas is the objective.
                for (int z = -1; z <= 2; z++) {
                    row(blocks, 1, z, ".oCC.CCo.");
                    row(blocks, 2, z, ".oC...Co.");
                    row(blocks, 3, z, ".gg...gg.");
                    row(blocks, 4, z, "..ggggg..");
                }
                row(blocks, 1, -2, "cc.....cc");
                row(blocks, 3, 3, ".ggggggg.");
                row(blocks, 2, 3, ".ggggggg.");
                row(blocks, 1, 3, ".ggggggg.");
            }
            case 1 -> { // Supply truck pair. The cabs and engine blocks sit between the wheels.
                for (int z = -2; z <= 2; z++) {
                    row(blocks, 1, z, z == -2 || z == 2 ? ".btb.btb." : "..t...t..");
                    row(blocks, 2, z, z < 0 ? ".GGG.GGG." : ".ttt.ttt.");
                    row(blocks, 3, z, z < 0 ? ".wWw.wWw." : ".ccc.ccc.");
                    if (z < 0) row(blocks, 4, z, ".ggg.ggg.");
                }
                row(blocks, 2, -3, ".yty.yty.");
            }
            case 2 -> { // Paired striped fuel tanks with a shared delivery line.
                for (int y = 1; y <= 4; y++) {
                    boolean stripe = y == 3;
                    row(blocks, y, -1, stripe ? "..s...s.." : "..R...R..");
                    row(blocks, y,  0, stripe ? ".sss.sss." : ".RRR.RRR.");
                    row(blocks, y,  1, stripe ? "..s...s.." : "..R...R..");
                }
                row(blocks, 1, -2, "..ttttt..");
                row(blocks, 2, -2, "....y....");
                row(blocks, 5, 0, "..t...t..");
            }
            case 3 -> { // Guardhouse, striped checkpoint arm and a short signal mast.
                for (int z = 0; z <= 2; z++) {
                    row(blocks, 1, z, ".GGG.....");
                    row(blocks, 2, z, z == 0 ? ".gWg....." : ".g.g.....");
                    row(blocks, 3, z, ".www.....");
                }
                for (int z = -1; z <= 3; z++) row(blocks, 4, z, "ttttt....");
                row(blocks, 1, -2, "....t...t");
                row(blocks, 2, -2, "....rsrsr");
                for (int y = 1; y <= 5; y++) row(blocks, y, 2, ".......o.");
                row(blocks, 6, 2, "......rr.");
            }
            default -> throw new IllegalArgumentException("Unknown roadside objective " + type);
        }
        cells = List.copyOf(blocks);
        vital = cells.stream().filter(RoadTargetCell::vital).toList();
        for (var cell : cells) {
            int column = (cell.x() + 4) * 7 + cell.z() + 3;
            volume[column * HEIGHT + cell.y()] = cell;
        }
    }

    private static void row(List<RoadTargetCell> blocks, int y, int z, String pattern) {
        if (pattern.length() != 9) throw new IllegalArgumentException(pattern);
        for (int i = 0; i < 9; i++) {
            char c = pattern.charAt(i);
            if (c == '.') continue;
            String block = switch (Character.toLowerCase(c)) {
                case 'o' -> "dark_oak_log";
                case 'c' -> "stripped_spruce_wood";
                case 'g' -> "green_terracotta";
                case 'b' -> "black_concrete";
                case 't' -> "polished_deepslate";
                case 'w' -> "cyan_stained_glass";
                case 's' -> "white_concrete";
                case 'y' -> "yellow_concrete";
                case 'r' -> "red_terracotta";
                default -> throw new IllegalArgumentException(pattern);
            };
            blocks.add(new RoadTargetCell(i - 4, y, z, block, Character.isUpperCase(c)));
        }
    }
}
