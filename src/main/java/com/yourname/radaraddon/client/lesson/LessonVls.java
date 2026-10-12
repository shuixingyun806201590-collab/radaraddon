package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 第四课：垂发导弹。原理图 {@code schematics/4.nbt} / {@code lesson_vls.nbt}。必须顶层类。
 */
public final class LessonVls {

    private LessonVls() {}

    public static LessonSpec build() {
        LessonSpec s = new LessonSpec("vls", "垂发导弹");
        s.yaw = 52f;
        s.pitch = 24f;
        s.zoom = 0.70f;
        List<LessonCell> sch = LessonCreateNbt.loadNamed("lesson_vls");
        if (sch.isEmpty()) sch = LessonCreateNbt.loadNamed("4");
        LessonVlsIdx idx = sch.isEmpty() ? stampProcedural(s) : stampSchematic(s, sch);
        if (idx.ant >= 0) {
            LessonCell ant = s.cells.get(idx.ant);
            s.spinX = ant.x + 0.5f;
            s.spinY = ant.y + 0.55f;
            s.spinZ = ant.z + 0.5f;
            s.hasSpin = true;
        }
        float hx = 21.6f, hy = 1.15f, hz = 18.4f;
        float sx0 = cellX(s, idx.vls0, 16.5f);
        float sy0 = cellY(s, idx.vls0, 2.4f);
        float sz0 = cellZ(s, idx.vls0, 10.5f);
        float sx1 = cellX(s, idx.vls1, sx0 + 1f);
        float sy1 = cellY(s, idx.vls1, sy0);
        float sz1 = cellZ(s, idx.vls1, sz0);
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                LessonHulls.goliah(), 0.36f, hx, hy, hz, 28f));
        s.actor(LessonActor.vls("shot", "air", "VLS",
                List.of(), 1f,
                sx0, sy0, sz0, 0f,
                hx, hy + 1.1f, hz, 0.0062f));
        s.actor(LessonActor.vls("shot2", "air", "VLS",
                List.of(), 1f,
                sx1, sy1, sz1, 0f,
                hx, hy + 1.1f, hz, 0.0062f));
        addCues(s, idx);
        return s;
    }

    private static void addCues(LessonSpec s, LessonVlsIdx idx) {
        int ant = idx.ant;
        int feed = idx.feed < 0 ? ant : idx.feed;
        int search = idx.search < 0 ? ant : idx.search;
        int track = idx.track < 0 ? search : idx.track;
        int fueler = idx.fueler;
        int gps = idx.gps;
        int vls0 = idx.vls0;
        int vls1 = idx.vls1 < 0 ? vls0 : idx.vls1;
        s.cue(beat(0, "A 舰垂发站。甲板先铺上。对面那艘以后才出现，是 B。",
                range(0, idx.padLast), "", -1, -1, -1, 52f, 26f));
        s.cue(beat(120, "天线和传动。没轴承转不了锅。",
                join(one(ant), range(idx.shaft, idx.shaft)), "burst", ant, -1, ant, 30f, 20f));
        s.cue(beat(240, "反射面加馈源。没馈源 PPI 写 NO FEED，后面锁不到。",
                join(one(feed), range(idx.dish0, idx.dishLast)), "burst", feed, -1, feed, 26f, 18f));
        s.cue(beat(360, "搜索找目标，火控盯死并发射。两台都要电、同船、绑这面锅。",
                join(one(search), one(track)), "burst", track, -1, track, 44f, 22f));
        s.cue(beat(500, "油路：创造储罐、机械泵。柴油或汽油都能给垂发加注。",
                join(one(idx.tank), one(idx.pump)), "burst", idx.tank, -1, idx.tank, 36f, 20f));
        s.cue(beat(640, "导弹注油机。邻罐/管道会吸油，有 FE 更快。没油时火控那一行只有「注油」，点发射会被拒。",
                one(fueler), "burst", fueler, -1, fueler, 32f, 18f));
        s.cue(beat(780, "陆基垂发单元。创造栏那块就是。满油射程约 10000 格，空油射不出去。",
                join(one(vls0), one(vls1)), "burst", vls0, -1, vls0, 28f, 16f));
        s.cue(beat(920, "垂发坐标指示器。没有火控锁的时候，用它在 GPS 地图上点目标，再「发送到火控」。",
                one(gps), "burst", gps, -1, gps, 34f, 18f));
        s.cue(beat(1060, "B 出现了。A 打 B。两种发射装置：火控雷达，或坐标指示器。先走火控这条。",
                new int[0], "ring", -1, -1, -1, 56f, 14f)
                .withActor("hostile"));
        s.cue(beat(1200, "打开搜索。跟真机同一页。SCAN，等扫线照到 GOLIATH。",
                new int[0], "scan", search, -1, -1, 54f, 16f)
                .withGui("search", "scan", true)
                .withFocus("ppi")
                .withActor("hostile"));
        s.cue(beat(1360, "点航迹锁 B。这一发先走火控，不走指示器。",
                new int[0], "ping", search, search, -1, 40f, 18f)
                .withGui("search", "lock_hostile", true)
                .withFocus("tracks")
                .withActor("hostile"));
        s.cue(beat(1520, "还在搜索。底栏 TO FC 把航迹交给火控。这一页先别切。",
                new int[0], "link", search, track, -1, 42f, 16f)
                .withGui("search", "handoff", true)
                .withFocus("handoff")
                .withActor("hostile"));
        s.cue(beat(1680, "现在才打开火控。WEAPONS 是陆基垂发高爆。油 0%，右侧是「注油」不是「发射」。点它。",
                new int[0], "", -1, -1, fueler, 38f, 20f)
                .withGui("track", "fire", true)
                .withFocus("fire")
                .withActor("hostile"));
        s.cue(beat(1840, "点「注油」。弹出的是真机那页注油机：左 VLS CELLS，右油面和射程。",
                one(fueler), "burst", fueler, -1, fueler, 32f, 18f)
                .withGui("fueler", "fueler", true)
                .withFocus("fueler")
                .withActor("hostile"));
        s.cue(beat(2000, "点 +10 / 全部同调。桶右键、邻罐、管道都能加。有电更快。油面往上涨，射程跟着走。",
                new int[0], "", -1, -1, -1, 30f, 18f)
                .withGui("fueler", "fuel", true)
                .withFocus("fuel")
                .withActor("hostile"));
        s.cue(beat(2160, "100%。射程到满包线。关掉注油机，回火控。",
                new int[0], "", -1, -1, -1, 34f, 18f)
                .withGui("fueler", "fuel_full", false)
                .withFocus("fueler")
                .withActor("hostile"));
        s.cue(beat(2320, "火控那一行变成「发射」。有锁、有油才能打。弹会先垂直爬升，再转向 B。",
                new int[0], "", -1, -1, vls0, 36f, 20f)
                .withGui("track", "track", false)
                .withFocus("fire")
                .withActor("hostile"));
        s.cue(beat(2480, "点「发射」。出管向上，再压向 GOLIATH。SA 写 WEAPON AWAY。",
                new int[0], "shot", vls0, -1, vls0, 62f, 18f)
                .withGui("track", "fire", true)
                .withFocus("fire")
                .withActor("hostile,shot"));
        s.cue(beat(2680, "命中。记住：没油只有注油；满油才发射；弹道是先升后转，不是平射。",
                new int[0], "ring", -1, -1, -1, 52f, 16f)
                .withGui("track", "kill_hostile", false)
                .withFocus("wide"));
        s.cue(beat(2840, "B 再来一次。这次不用火控锁航迹，改走坐标指示器的 GPS。",
                new int[0], "ring", gps, -1, gps, 50f, 16f)
                .withGui("", "respawn_hostile", false)
                .withActor("hostile"));
        s.cue(beat(3000, "打开垂发目标指示器。跟真机同一页：左 GPS 地图，右 DESIGNATE / CONTACTS，底栏 发送到火控。",
                one(gps), "burst", gps, -1, gps, 40f, 18f)
                .withGui("gps", "gps", false)
                .withFocus("gps")
                .withActor("hostile"));
        s.cue(beat(3160, "地图中央是本舰 A。琥珀点是 B GOLIATH。点它：STANDBY 变 TRACK，右侧 SAT FEED 锁上。",
                new int[0], "", -1, -1, -1, 38f, 16f)
                .withGui("gps", "designate", true)
                .withFocus("designate")
                .withActor("hostile"));
        s.cue(beat(3320, "点「发送到火控」。指示器把这个 GPS 点推进附近火控的队列，当虚拟目标。左侧会有青色散状波束指向 B。",
                new int[0], "", -1, -1, gps, 48f, 14f)
                .withGui("gps", "send_fc", true)
                .withFocus("send_fc")
                .withActor("hostile"));
        s.cue(beat(3480, "火控 QUEUE 里是这个 GPS 目标。WEAPONS 再点「发射」。还是垂直爬升再转向。",
                new int[0], "shot", vls1, -1, vls1, 62f, 16f)
                .withGui("track", "fire", true)
                .withFocus("fire")
                .withActor("hostile,shot2"));
        s.cue(beat(3680, "命中。两条路：火控锁航迹，或指示器 GPS 发送到火控。都要先注油。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, -1, 50f, 18f)
                .withGui("track", "kill_hostile", false)
                .withFocus("wide"));
    }

    private static LessonVlsIdx stampSchematic(LessonSpec s, List<LessonCell> raw) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (LessonCell c : raw) {
            minX = Math.min(minX, c.x);
            minZ = Math.min(minZ, c.z);
            maxX = Math.max(maxX, c.x);
            maxZ = Math.max(maxZ, c.z);
        }
        int dx = 12 - (minX + maxX) / 2;
        int dz = 11 - (minZ + maxZ) / 2;
        Set<Long> skip = new HashSet<>();
        for (LessonCell c : raw) {
            if (c.y == 0) skip.add(packXz(c.x + dx, c.z + dz));
        }
        addSea(s, skip);
        LessonVlsIdx idx = new LessonVlsIdx();
        idx.pad0 = s.cells.size();
        idx.dish0 = -1;
        for (LessonCell c : raw) {
            String role = roleOf(c);
            if (!"deck".equals(role) && !"sea".equals(role)) continue;
            int i = s.cells.size();
            s.add(new LessonCell(c.x + dx, c.y, c.z + dz, c.state, c.materials, "deck", false));
            idx.padLast = i;
        }
        for (LessonCell c : raw) {
            String role = roleOf(c);
            if ("deck".equals(role) || "sea".equals(role)) continue;
            int x = c.x + dx;
            int y = c.y;
            int z = c.z + dz;
            boolean spin = "dish".equals(role) || "feed".equals(role);
            int i = s.cells.size();
            s.add(new LessonCell(x, y, z, c.state, c.materials, role, spin));
            switch (role) {
                case "antenna" -> idx.ant = i;
                case "feed" -> idx.feed = i;
                case "search" -> idx.search = i;
                case "track" -> idx.track = i;
                case "fueler" -> idx.fueler = i;
                case "tank" -> idx.tank = i;
                case "pump" -> idx.pump = i;
                case "gps" -> idx.gps = i;
                case "vls" -> {
                    if (idx.vls0 < 0) idx.vls0 = i;
                    else idx.vls1 = i;
                }
                case "dish" -> {
                    if (idx.dish0 < 0) idx.dish0 = i;
                    idx.dishLast = i;
                }
                case "shaft" -> idx.shaft = i;
                default -> {
                }
            }
        }
        if (idx.padLast < idx.pad0) idx.padLast = Math.max(idx.pad0, s.cells.size() - 1);
        if (idx.dish0 < 0) {
            idx.dish0 = idx.ant;
            idx.dishLast = idx.feed < 0 ? idx.ant : idx.feed;
        }
        return idx;
    }

    private static LessonVlsIdx stampProcedural(LessonSpec s) {
        addSea(s, Set.of());
        LessonVlsIdx idx = new LessonVlsIdx();
        idx.pad0 = s.cells.size();
        BlockState deck = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState ink = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = 6; x <= 18; x++) {
            for (int z = 6; z <= 16; z++) {
                boolean rim = x == 6 || z == 6 || x == 18 || z == 16;
                s.add(new LessonCell(x, 0, z, rim ? ink : deck).tagged("deck", false));
            }
        }
        idx.padLast = s.cells.size() - 1;
        idx.shaft = s.cells.size();
        s.add(new LessonCell(10, 1, 10, facing("create:creative_motor", Direction.EAST)).tagged("shaft", false));
        s.add(new LessonCell(11, 1, 10, axis("create:shaft", Direction.Axis.X)).tagged("shaft", false));
        s.add(new LessonCell(12, 1, 10, axis("create:gearbox", Direction.Axis.Z)).tagged("shaft", false));
        idx.ant = s.cells.size();
        s.add(new LessonCell(12, 2, 10, facing("radaraddon:radar_antenna", Direction.UP)).tagged("antenna", false));
        idx.dish0 = s.cells.size();
        s.add(new LessonCell(11, 3, 10, dish).tagged("dish", true));
        s.add(new LessonCell(12, 3, 10, dish).tagged("dish", true));
        s.add(new LessonCell(13, 3, 10, dish).tagged("dish", true));
        idx.feed = s.cells.size();
        s.add(new LessonCell(12, 3, 11, facing("radaraddon:radar_feed", Direction.SOUTH)).tagged("feed", true));
        idx.dishLast = idx.feed;
        idx.search = s.cells.size();
        s.add(new LessonCell(10, 1, 13, facing("radaraddon:search_radar", Direction.SOUTH)).tagged("search", false));
        idx.track = s.cells.size();
        s.add(new LessonCell(14, 1, 13, facing("radaraddon:tracking_radar", Direction.SOUTH)).tagged("track", false));
        idx.tank = s.cells.size();
        s.add(new LessonCell(8, 1, 10, facing("create:creative_fluid_tank", Direction.UP)).tagged("tank", false));
        idx.pump = s.cells.size();
        s.add(new LessonCell(8, 1, 11, facing("create:mechanical_pump", Direction.SOUTH)).tagged("pump", false));
        idx.fueler = s.cells.size();
        s.add(new LessonCell(8, 1, 12, facing("radaraddon:missile_fueler", Direction.SOUTH)).tagged("fueler", false));
        idx.gps = s.cells.size();
        s.add(new LessonCell(16, 1, 13, facing("radaraddon:coordinate_designator", Direction.SOUTH)).tagged("gps", false));
        idx.vls0 = s.cells.size();
        s.add(new LessonCell(15, 1, 10, facing("mianbaos_modernwarfare:groundmissile_1", Direction.UP)).tagged("vls", false));
        idx.vls1 = s.cells.size();
        s.add(new LessonCell(16, 1, 10, facing("mianbaos_modernwarfare:groundmissile_1", Direction.UP)).tagged("vls", false));
        return idx;
    }

    private static String roleOf(LessonCell c) {
        if (c == null || c.state == null) return "";
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(c.state.getBlock());
        String path = id == null ? "" : id.toString();
        if (path.endsWith(":radar_antenna") || path.endsWith(":mechanical_bearing")) return "antenna";
        if (path.endsWith(":radar_feed")) return "feed";
        if (path.endsWith(":search_radar")) return "search";
        if (path.endsWith(":tracking_radar")) return "track";
        if (path.endsWith(":missile_fueler")) return "fueler";
        if (path.endsWith(":coordinate_designator")) return "gps";
        if (path.contains("groundmissile")) return "vls";
        if (path.contains("fluid_tank") || path.contains("fluidtank")) return "tank";
        if (path.contains("mechanical_pump") || path.endsWith(":pump")) return "pump";
        if (path.startsWith("create:") && (path.contains("shaft") || path.contains("cogwheel")
                || path.contains("gearbox") || path.contains("motor") || path.contains("kinetic"))) {
            return "shaft";
        }
        if (path.contains("white_concrete") || path.contains("black_concrete")
                || path.contains("planks") || path.contains("_log")) return "deck";
        if (path.contains("light_gray_concrete")) return "dish";
        return "other";
    }

    private static void addSea(LessonSpec s, Set<Long> skipXz) {
        BlockState seaA = Blocks.DARK_PRISMARINE.defaultBlockState();
        BlockState seaB = Blocks.PRISMARINE.defaultBlockState();
        BlockState seaC = Blocks.CYAN_TERRACOTTA.defaultBlockState();
        for (int x = 0; x <= 24; x++) {
            for (int z = 0; z <= 24; z++) {
                if (skipXz != null && skipXz.contains(packXz(x, z))) continue;
                BlockState sea = ((x + z) & 1) == 0 ? seaA : seaB;
                if (x == 0 || z == 0 || x == 24 || z == 24) sea = seaC;
                s.add(new LessonCell(x, 0, z, sea).tagged("sea", false));
            }
        }
    }

    private static LessonCue beat(int at, String text, int[] reveal, String fx, int fxCell,
                                  int pingTo, int outline, float yaw, float pitch) {
        return new LessonCue(at, text, reveal, fx, fxCell, pingTo, outline, yaw, pitch);
    }

    private static int[] range(int a, int bInclusive) {
        if (a < 0 || bInclusive < a) return new int[0];
        int n = bInclusive - a + 1;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = a + i;
        return out;
    }

    private static int[] one(int i) {
        return i < 0 ? new int[0] : new int[]{i};
    }

    private static int[] join(int[] a, int[] b) {
        if (a == null || a.length == 0) return b == null ? new int[0] : b;
        if (b == null || b.length == 0) return a;
        int[] out = new int[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static long packXz(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static float cellX(LessonSpec s, int i, float fb) {
        return i >= 0 && i < s.cells.size() ? s.cells.get(i).x + 0.5f : fb;
    }

    private static float cellY(LessonSpec s, int i, float fb) {
        return i >= 0 && i < s.cells.size() ? s.cells.get(i).y + 1.05f : fb;
    }

    private static float cellZ(LessonSpec s, int i, float fb) {
        return i >= 0 && i < s.cells.size() ? s.cells.get(i).z + 0.5f : fb;
    }

    private static BlockState facing(String id, Direction dir) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) return Blocks.IRON_BLOCK.defaultBlockState();
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && dir.getAxis().isHorizontal()) {
            st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
        }
        if (st.hasProperty(BlockStateProperties.FACING)) {
            st = st.setValue(BlockStateProperties.FACING, dir);
        }
        if (st.hasProperty(BlockStateProperties.VERTICAL_DIRECTION) && dir.getAxis().isVertical()) {
            st = st.setValue(BlockStateProperties.VERTICAL_DIRECTION, dir);
        }
        return st;
    }

    private static BlockState axis(String id, Direction.Axis axis) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) return Blocks.IRON_BARS.defaultBlockState();
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.AXIS)) {
            st = st.setValue(BlockStateProperties.AXIS, axis);
        }
        return st;
    }
}
