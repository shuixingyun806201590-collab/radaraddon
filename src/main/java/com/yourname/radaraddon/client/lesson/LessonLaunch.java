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
 * 第二课：基础发射单元。原理图 {@code schematics/2.nbt} /
 * {@code lesson_launch_unit.nbt}。必须顶层类。
 */
public final class LessonLaunch {

    private LessonLaunch() {}

    public static LessonSpec build() {
        LessonSpec s = new LessonSpec("launch_unit", "基础发射单元");
        s.yaw = 48f;
        s.pitch = 22f;
        s.zoom = 0.78f;
        List<LessonCell> sch = LessonCreateNbt.loadNamed("lesson_launch_unit");
        if (sch.isEmpty()) sch = LessonCreateNbt.loadNamed("2");
        LessonLaunchIdx idx = sch.isEmpty() ? stampProcedural(s) : stampSchematic(s, sch);
        if (idx.ant >= 0) {
            LessonCell ant = s.cells.get(idx.ant);
            s.spinX = ant.x + 0.5f;
            s.spinY = ant.y + 0.55f;
            s.spinZ = ant.z + 0.5f;
            s.hasSpin = true;
        }
        if (idx.rackMountEmpty < 0 && idx.rackMountLoaded >= 0) {
            LessonCell loaded = s.cells.get(idx.rackMountLoaded);
            idx.rackMountEmpty = s.cells.size();
            s.add(new LessonCell(loaded.x, loaded.y, loaded.z,
                    facing("radaraddon:rack", Direction.SOUTH)).tagged("rack_mount_empty", false));
        }

        float shotX = cellX(s, idx.rackMountLoaded, 18.5f);
        float shotY = cellY(s, idx.rackMountLoaded, 3.4f);
        float shotZ = cellZ(s, idx.rackMountLoaded, 10.5f);
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                LessonHulls.goliah(), 0.38f, 22.0f, 1.15f, 4.6f, 210f));
        s.actor(LessonActor.flyby("air", "air", "SPARROW",
                LessonHulls.sparrow(), 0.55f,
                -3f, 6.4f, 16.8f, 90f,
                28f, 6.4f, 16.8f, 0.0036f));
        s.actor(LessonActor.flyby("shot", "air", "AAM",
                List.of(), 1f,
                shotX, shotY, shotZ, 70f,
                24.5f, 6.1f, 16.2f, 0.009f));
        addCues(s, idx);
        return s;
    }

    private static void addCues(LessonSpec s, LessonLaunchIdx idx) {
        int ant = idx.ant;
        int feed = idx.feed < 0 ? ant : idx.feed;
        int search = idx.search < 0 ? ant : idx.search;
        int track = idx.track < 0 ? search : idx.track;
        int empty = idx.rackDeckEmpty;
        int loaded = idx.rackDeckLoaded;
        int mount = idx.mount;
        int onMount = idx.rackMountLoaded < 0 ? loaded : idx.rackMountLoaded;
        s.cue(beat(0, "上一课的锅还在。这一课把跟踪雷达真正用起来，再给它接发射单元。",
                range(0, idx.padLast), "", -1, -1, -1, 50f, 26f));
        s.cue(beat(130, "天线和馈源上一课讲过。没馈源不辐射，PPI 会写 NO FEED。",
                join(one(ant), join(one(feed), range(idx.dish0, idx.dishLast))),
                "burst", feed, -1, ant, 28f, 20f));
        s.cue(beat(260, "搜索负责找。跟踪雷达（火控）负责盯死。两台都要电、同船、绑同一面锅。",
                join(one(search), one(track)), "burst", track, -1, track, 44f, 22f));
        s.cue(beat(400, "打开火控。这就是真机那页：左 TGT DATA，中圆 SA，下 PROF，中缝 WEAPONS，右 QUEUE / ENGAGE。波段在馈源上调，底栏只读频率和口径。",
                new int[0], "", -1, -1, track, 40f, 22f)
                .withGui("track", "track", false)
                .withFocus("full"));
        s.cue(beat(540, "先回搜索 SCAN。侧面那架飞机是 AIR。水面那艘是 SURF。别点错。",
                new int[0], "scan", search, -1, -1, 56f, 16f)
                .withGui("search", "scan", true)
                .withFocus("ppi")
                .withActor("hostile,air"));
        s.cue(beat(700, "点航迹表里的 AIR。这一发要打飞机，锁船没用。",
                new int[0], "ping", search, search, -1, 36f, 20f)
                .withGui("search", "lock_air", true)
                .withFocus("tracks")
                .withActor("hostile,air"));
        s.cue(beat(840, "还在搜索页。底栏 TO FC 把 AIR 航迹交给火控。点了先别切页——PPI 上锁还在。",
                new int[0], "link", search, track, -1, 44f, 22f)
                .withGui("search", "handoff", true)
                .withFocus("handoff")
                .withActor("hostile,air"));
        s.cue(beat(1000, "现在才回到火控。QUEUE 里是这条航迹，SA 上有锁。近水面和干扰会掉距离。",
                new int[0], "", -1, -1, -1, 44f, 22f)
                .withGui("track", "track", false)
                .withFocus("queue")
                .withActor("hostile,air"));
        s.cue(beat(1140, "空挂架。可以直接放甲板上，不必先有底座。空着手右键不会变成带弹的。",
                one(empty), "burst", empty, -1, empty, 32f, 18f)
                .withActor("air"));
        s.cue(beat(1280, "手里拿对应导弹再右键，变成带弹的。漏斗和 Create 机械臂也能装。",
                one(loaded), "burst", loaded, -1, loaded, 30f, 18f)
                .withActor("air"));
        s.cue(beat(1420, "火炮底座。挂架中心在底座上方 2 格。空着手右键组装，跟大炮一样俯仰偏航。",
                one(mount), "burst", mount, -1, mount, 38f, 20f)
                .withActor("air"));
        s.cue(beat(1560, "底座上这块已经带着弹。火控 / 机载雷达都能扫到它开火。TAOV 炮塔上的挂架一样。",
                one(onMount), "burst", onMount, -1, onMount, 34f, 18f)
                .withActor("air"));
        s.cue(beat(1700, "火控中缝 WEAPONS。同船挂架都在这：近距离格斗导弹、空挂架。机载叫 STORES，舰上就是这一栏。",
                new int[0], "", -1, -1, onMount, 36f, 22f)
                .withGui("track", "stores", false)
                .withFocus("weapons")
                .withActor("air"));
        s.cue(beat(1840, "点中带弹的那一行。有锁、有弹，右侧出现「发射」。没锁点了也打不出去。",
                new int[0], "", -1, -1, -1, 34f, 22f)
                .withGui("track", "arm", true)
                .withFocus("arm")
                .withActor("air"));
        s.cue(beat(1980, "点「发射」。弹离架，SA 上写 WEAPON AWAY，TOI 在途。",
                new int[0], "shot", onMount, -1, onMount, 58f, 14f)
                .withGui("track", "fire", true)
                .withFocus("fire")
                .withActor("hostile,air,shot"));
        s.cue(beat(2120, "命中。飞机炸开，挂架变回空的，再拿导弹右键装填。",
                new int[0], "ring", onMount, -1, -1, 50f, 18f)
                .withGui("track", "kill_air", false)
                .withFocus("weapons")
                .withActor("hostile"));
        s.cue(beat(2260, "记住：甲板能直接打；底座是为了转；很多弹要火控锁。空格暂停，R 重播。",
                new int[0], "ring", track, -1, -1, 46f, 24f)
                .withGui("track", "dock", false)
                .withActor("hostile"));
    }

    private static LessonLaunchIdx stampSchematic(LessonSpec s, List<LessonCell> raw) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int mx = Integer.MIN_VALUE, my = 0, mz = 0;
        for (LessonCell c : raw) {
            minX = Math.min(minX, c.x);
            minZ = Math.min(minZ, c.z);
            maxX = Math.max(maxX, c.x);
            maxZ = Math.max(maxZ, c.z);
            if ("mount".equals(roleById(c))) {
                mx = c.x;
                my = c.y;
                mz = c.z;
            }
        }
        int dx = 12 - (minX + maxX) / 2;
        int dz = 11 - (minZ + maxZ) / 2;
        Set<Long> skip = new HashSet<>();
        for (LessonCell c : raw) {
            if (c.y == 0) skip.add(packXz(c.x + dx, c.z + dz));
        }
        addSea(s, skip);
        LessonLaunchIdx idx = new LessonLaunchIdx();
        idx.pad0 = s.cells.size();
        idx.dish0 = -1;
        for (LessonCell c : raw) {
            String role = roleOf(c, mx, my, mz);
            if (!"deck".equals(role) && !"sea".equals(role)) continue;
            int i = s.cells.size();
            s.add(new LessonCell(c.x + dx, c.y, c.z + dz, c.state, c.materials, "deck", false));
            idx.padLast = i;
        }
        for (LessonCell c : raw) {
            String role = roleOf(c, mx, my, mz);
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
                case "rack_deck_empty" -> idx.rackDeckEmpty = i;
                case "rack_deck_loaded" -> idx.rackDeckLoaded = i;
                case "mount" -> idx.mount = i;
                case "rack_mount_loaded" -> idx.rackMountLoaded = i;
                case "dish" -> {
                    if (idx.dish0 < 0) idx.dish0 = i;
                    idx.dishLast = i;
                }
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

    private static LessonLaunchIdx stampProcedural(LessonSpec s) {
        addSea(s, Set.of());
        LessonLaunchIdx idx = new LessonLaunchIdx();
        idx.pad0 = s.cells.size();
        BlockState deck = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = 6; x <= 18; x++) {
            for (int z = 6; z <= 16; z++) {
                s.add(new LessonCell(x, 0, z, deck).tagged("deck", false));
            }
        }
        idx.padLast = s.cells.size() - 1;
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
        s.add(new LessonCell(11, 1, 13, facing("radaraddon:search_radar", Direction.SOUTH)).tagged("search", false));
        idx.track = s.cells.size();
        s.add(new LessonCell(13, 1, 13, facing("radaraddon:tracking_radar", Direction.SOUTH)).tagged("track", false));
        idx.rackDeckEmpty = s.cells.size();
        s.add(new LessonCell(14, 1, 10, facing("radaraddon:rack", Direction.SOUTH)).tagged("rack_deck_empty", false));
        idx.rackDeckLoaded = s.cells.size();
        s.add(new LessonCell(16, 1, 10, facing("radaraddon:close_missile_1rack", Direction.SOUTH)).tagged("rack_deck_loaded", false));
        idx.mount = s.cells.size();
        s.add(new LessonCell(18, 1, 10, facing("createbigcannons:cannon_mount", Direction.NORTH)).tagged("mount", false));
        idx.rackMountLoaded = s.cells.size();
        s.add(new LessonCell(18, 3, 10, facing("radaraddon:close_missile_1rack", Direction.SOUTH)).tagged("rack_mount_loaded", false));
        return idx;
    }

    private static String roleById(LessonCell c) {
        if (c == null || c.state == null) return "";
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(c.state.getBlock());
        String path = id == null ? "" : id.toString();
        if (path.endsWith(":radar_antenna") || path.endsWith(":mechanical_bearing")) return "antenna";
        if (path.endsWith(":radar_feed")) return "feed";
        if (path.endsWith(":search_radar")) return "search";
        if (path.endsWith(":tracking_radar")) return "track";
        if (path.endsWith(":cannon_mount") || path.endsWith(":fixed_cannon_mount")) return "mount";
        if (path.endsWith(":rack")) return "rack_deck_empty";
        if (path.contains("close_missile") || path.contains("_1rack") || path.contains("missile") && path.contains("rack")) {
            return "rack_deck_loaded";
        }
        if (path.startsWith("create:") && (path.contains("shaft") || path.contains("cogwheel")
                || path.contains("gearbox") || path.contains("motor"))) {
            return "shaft";
        }
        if (path.contains("white_concrete") || path.contains("planks") || path.contains("_log")) return "deck";
        if (path.contains("light_gray_concrete")) return "dish";
        return "";
    }

    private static String roleOf(LessonCell c, int mx, int my, int mz) {
        String known = roleById(c);
        if ("rack_deck_loaded".equals(known) && mx != Integer.MIN_VALUE
                && c.x == mx && c.z == mz && c.y > my) {
            return "rack_mount_loaded";
        }
        if (!known.isEmpty()) return known;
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
        return i >= 0 && i < s.cells.size() ? s.cells.get(i).y + 0.55f : fb;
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
