import com.yourname.radaraddon.campaign.road.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * User 11-12 ("需要照片或者3d给我看"): a piece of a real-terrain road scene (RoadRealChecks) as blocks for tools/ai/mc-render - the
 * ground as the dump has it (grass, dirt, stone, sand under water, water), the road's sections laid in order as the builder lays them
 * (a later op wins), in the game's default palette (CampaignRoadStyle, DIRT style, approximated).
 * Usage: java RoadRealRender <scene.bin.gz> <x> <z> <radius> <out.txt.gz | --list> [--mutation N]   (--list: the runs of each kind)
 */
public class RoadRealRender {
    public static void main(String[] a) throws Exception {
        List<String> args = new ArrayList<>(List.of(a));
        RoadParams p = new RoadParams();
        int mi = args.indexOf("--mutation");
        if (mi >= 0) { p.mutation = Integer.parseInt(args.get(mi + 1)); args.remove(mi + 1); args.remove(mi); }
        RoadScene s = RoadRealChecks.load(new File(args.get(0)));
        int cx = Integer.parseInt(args.get(1)), cz = Integer.parseInt(args.get(2)), r = Integer.parseInt(args.get(3));
        RoadGraph g = RoadChecks.plan(s, p, null);
        if (args.size() > 4 && args.get(4).equals("--list")) {
            for (RoadEdge e : g.edges) {
                if (!e.usable()) continue;
                RoadLine line = RoadCenterline.build(e, p);
                System.out.println("edge " + e.id + " " + line.n + " samples, " + line.x[0] + "," + line.z[0] + " -> " + line.x[line.n - 1] + "," + line.z[line.n - 1]);
                for (int i = 0; i < line.n; ) {
                    int j = i;
                    while (j + 1 < line.n && line.kind[j + 1] == line.kind[i]) j++;
                    if (j - i >= 8) System.out.println("  " + RoadKind.name(line.kind[i]) + " " + (j - i + 1) + ": " + line.x[i] + "," + line.y[i] + "," + line.z[i] + " -> " + line.x[j] + "," + line.y[j] + "," + line.z[j]);
                    i = j + 1;
                }
            }
            return;
        }
        Map<Long, String> laid = new HashMap<>();
        for (RoadEdge e : g.edges) if (e.usable()) e.done = new long[0];
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, p);
            for (int sec = 0; sec < line.sections(RoadSection.SECTION); sec++) {
                List<int[]> ops = new ArrayList<>();
                boolean ok = RoadSection.ops(line, sec, p, RoadGroundProbe.forEdge(s, g, e.id, p), e.id * 977L, (x, y, z, kind, lateral) -> ops.add(new int[]{x, y, z, kind, lateral}));
                if (sec >> 6 >= e.done.length) e.done = java.util.Arrays.copyOf(e.done, (sec >> 6) + 1);
                e.done[sec >> 6] |= 1L << (sec & 63);
                if (!ok) continue;
                for (int[] o : ops) {
                    if (Math.abs(o[0] - cx) > r || Math.abs(o[2] - cz) > r) continue;
                    laid.put(RoadChecks.key3(o[0], o[1], o[2]), state(o[3], o[0], o[1], o[2], o[4], s));
                }
            }
        }
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) { lo = Math.min(lo, s.floor(x, z)); hi = Math.max(hi, Math.max(s.floor(x, z), s.surface(x, z))); }
        int lowRoad = Integer.MAX_VALUE;
        for (long k : laid.keySet()) { int y = (int) (k & 0xfff); if (y > 2048) y -= 4096; hi = Math.max(hi, y + 1); lowRoad = Math.min(lowRoad, y); }
        lo = Math.max(lo - 5, lowRoad - 8);    // a deep sea bed cut off: the picture is about the road
        int n = 0;
        try (PrintWriter out = new PrintWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(args.get(4))), StandardCharsets.UTF_8))) {
            for (int x = cx - r; x <= cx + r; x++)
                for (int z = cz - r; z <= cz + r; z++) {
                    int f = s.floor(x, z), w = s.surface(x, z);
                    // a skin of ground, deep enough to close the face down to its lowest neighbour; at most 6 of water over 6 of sea bed
                    int low = f;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) low = Math.min(low, s.floor(x + d[0], z + d[1]));
                    int from = Math.max(lo, Math.min(f - 4, low - 1)), wet = Math.max(f, w - 6);
                    if (w - 6 > f) from = Math.max(from, w - 12);
                    for (int y = lo; y <= hi; y++) {
                        String b = laid.get(RoadChecks.key3(x, y, z));
                        if (b == null && y >= from) b = y < f - 4 ? "minecraft:stone" : y < f - 1 ? "minecraft:dirt" : y < f ? (w > f ? (w - f > 3 ? "minecraft:gravel" : "minecraft:sand") : "minecraft:grass_block[snowy=false]")
                                : y < w && y >= wet ? "minecraft:water[level=0]" : null;
                        if (b == null || b.equals("air")) continue;
                        out.println(x + " " + y + " " + z + " " + b);
                        n++;
                    }
                }
        }
        System.out.println(args.get(4) + ": " + n + " blocks, y " + lo + ".." + hi + ", " + laid.size() + " road blocks");
    }

    static String state(int op, int x, int y, int z, int lateral, RoadScene s) {
        int r = hash(x, y, z) % 100;
        double n = patch(x, z, 7, 11) + (r - 50) / 330.0;
        String main = "minecraft:stone_bricks", worn = "minecraft:cracked_stone_bricks", weathered = "minecraft:mossy_stone_bricks";
        switch (op) {
            case RoadKind.OP_CLEAR: return "air";
            case RoadKind.OP_DECK: return n > 0.82 ? worn : n < 0.12 ? weathered : main;
            case RoadKind.OP_RAIL: return "minecraft:stone_brick_wall";
            case RoadKind.OP_POST: return "minecraft:chiseled_stone_bricks";
            case RoadKind.OP_LANTERN: return "minecraft:lantern[hanging=false,waterlogged=false]";
            case RoadKind.OP_LIGHT: return "minecraft:lantern[hanging=true,waterlogged=false]";
            case RoadKind.OP_SLAB_TOP: return "minecraft:stone_brick_slab[type=top,waterlogged=false]";
            case RoadKind.OP_PIER: return y < 62 ? (n < 0.5 ? "minecraft:cobbled_deepslate" : "minecraft:deepslate_bricks") : y <= 64 ? (r < 70 ? weathered : main) : n < 0.2 ? weathered : main;
            case RoadKind.OP_LINING: case RoadKind.OP_PORTAL: case RoadKind.OP_RETAIN: return n < 0.2 ? weathered : main;
            case RoadKind.OP_PORTAL_TRIM: return "minecraft:smooth_stone";
            case RoadKind.OP_TRUSS_CHORD: return "minecraft:waxed_cut_copper";
            case RoadKind.OP_TRUSS_WEB: return "minecraft:deepslate_tiles";
            case RoadKind.OP_GIRDER: return "minecraft:polished_deepslate";
            case RoadKind.OP_WALL: return n < 0.4 ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone";
            case RoadKind.OP_DRAIN: return n < 0.15 ? "minecraft:mossy_cobblestone" : "minecraft:gravel";
            case RoadKind.OP_TOPSOIL: return "minecraft:grass_block[snowy=false]";
            case RoadKind.OP_VERGE_PLANT: return r < 55 ? "minecraft:grass" : r < 70 ? "minecraft:dandelion" : r < 82 ? "minecraft:poppy" : "minecraft:oxeye_daisy";
            case RoadKind.OP_LAMP_POST: return "minecraft:oak_fence";
            case RoadKind.OP_NAV_LIGHT: return "minecraft:verdant_froglight[axis=y]";
            case RoadKind.OP_BEACON: return "minecraft:sea_lantern";
            case RoadKind.OP_TOWER: return Math.floorMod(y, 6) < 3 ? "minecraft:quartz_block" : "minecraft:red_concrete";
            case RoadKind.OP_HAY: return "minecraft:hay_block[axis=y]";
            case RoadKind.OP_SANDBAG: return "minecraft:packed_mud";
            case RoadKind.OP_BOOTH: return "minecraft:oak_planks";
            case RoadKind.OP_ROOF: return "minecraft:oak_slab[type=bottom,waterlogged=false]";
            case RoadKind.OP_FLAG: return "minecraft:red_wool";
            case RoadKind.OP_PAD: case RoadKind.OP_SURFACE_TOWN: return n < 0.45 ? "minecraft:cobblestone" : n < 0.8 ? "minecraft:stone_bricks" : "minecraft:andesite";
            case RoadKind.OP_STEP_SLAB: return "minecraft:mud_brick_slab[type=bottom,waterlogged=false]";
            default: break;
        }
        String[] face = {"north", "east", "south", "west"};
        if (op >= RoadKind.OP_STAIR_TOP && op < RoadKind.OP_STAIR_TOP + 4) return "minecraft:stone_brick_stairs[facing=" + face[op - RoadKind.OP_STAIR_TOP] + ",half=top,shape=straight,waterlogged=false]";
        if (op >= RoadKind.OP_BENCH && op < RoadKind.OP_BENCH + 4) return "minecraft:oak_stairs[facing=" + face[op - RoadKind.OP_BENCH] + ",half=bottom,shape=straight,waterlogged=false]";
        if (op >= RoadKind.OP_SIGN && op < RoadKind.OP_SIGN + 4) return "minecraft:oak_fence";
        boolean middle = lateral == 0, rut = lateral == 1;
        if (op == RoadKind.OP_SURFACE_WILD) { if (n < 0.5) return "minecraft:grass_block[snowy=false]"; op = RoadKind.OP_SURFACE; }
        return switch (op) {
            case RoadKind.OP_SURFACE -> middle ? (n < 0.88 ? "minecraft:dirt_path" : "minecraft:coarse_dirt") : rut ? (n < 0.45 ? "minecraft:coarse_dirt" : n < 0.7 ? "minecraft:rooted_dirt" : "minecraft:dirt_path") : n < 0.75 ? "minecraft:dirt_path" : "minecraft:coarse_dirt";
            case RoadKind.OP_SURFACE_EDGE -> n < 0.45 ? "minecraft:coarse_dirt" : n < 0.75 ? "minecraft:dirt_path" : "minecraft:grass_block[snowy=false]";
            case RoadKind.OP_SHOULDER -> n < 0.7 ? "minecraft:grass_block[snowy=false]" : "minecraft:coarse_dirt";
            default -> n < 0.8 ? "minecraft:dirt" : "minecraft:coarse_dirt";
        };
    }

    static int hash(int x, int y, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xBF58476D1CE4E5B9L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27;
        return (int) (h & 0x7fffffff);
    }

    static double patch(int x, int z, int scale, int salt) {
        double fx = x / (double) scale, fz = z / (double) scale;
        int x0 = Math.floorDiv(x, scale), z0 = Math.floorDiv(z, scale);
        double tx = fx - x0, tz = fz - z0;
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        double a = hash(x0, salt, z0) / (double) Integer.MAX_VALUE, b = hash(x0 + 1, salt, z0) / (double) Integer.MAX_VALUE;
        double c = hash(x0, salt, z0 + 1) / (double) Integer.MAX_VALUE, d = hash(x0 + 1, salt, z0 + 1) / (double) Integer.MAX_VALUE;
        return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz;
    }
}
