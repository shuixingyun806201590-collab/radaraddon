package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 内置教案。雷达站、基础发射单元是长课。
 * 磁盘 {@code schematics/2.nbt} / {@code lesson_launch_unit.nbt} 优先于占位块。
 */
public final class LessonLibrary {

    private LessonLibrary() {}

    public static LessonSpec get(String id) {
        if (id == null || id.isBlank()) return null;
        String key = id.trim().toLowerCase();
        int slash = key.indexOf(':');
        if (slash >= 0) key = key.substring(slash + 1);
        if ("radar_station".equals(key) || "search_radar".equals(key)) {
            return radarStation();
        }
        if ("launch_unit".equals(key) || "launch".equals(key) || "fire_unit".equals(key)
                || "basic_launch".equals(key)) {
            return LessonLaunch.build();
        }
        if ("iff".equals(key) || "iff_datalink".equals(key) || "coop".equals(key)
                || "a_b".equals(key)) {
            return LessonIff.build();
        }
        if ("vls".equals(key) || "vls_missile".equals(key) || "vertical".equals(key)
                || "groundmissile".equals(key)) {
            return LessonVls.build();
        }
        if ("missile_rack".equals(key) || "missile".equals(key) || "stores".equals(key)) {
            return missileRack();
        }
        LessonSpec gal2 = LessonGal2Ground.get(key);
        if (gal2 == null) gal2 = LessonGal2Fleet.get(key);
        if (gal2 == null) gal2 = LessonGal2Extra.get(key);
        if (gal2 != null) return gal2;
        return LessonGear.get(key);
    }

    public static LessonSpec radarStation() {
        LessonSpec s = new LessonSpec("radar_station", "简易雷达站");
        s.yaw = 42f;
        s.pitch = 26f;
        s.zoom = 0.82f;
        List<LessonCell> sch = LessonCreateNbt.loadNamed("lesson_radar_station");
        if (sch.isEmpty()) sch = LessonCreateNbt.loadNamed("lesson_radar_antenna");
        if (sch.isEmpty()) sch = LessonCreateNbt.loadNamed("1");
        LessonStationIdx idx;
        if (sch.isEmpty()) {
            addSea(s);
            idx = stampProcedural(s);
        } else {
            idx = stampSchematic(s, sch);
        }
        s.spinX = idx.ant >= 0 ? s.cells.get(idx.ant).x + 0.5f : 12.5f;
        s.spinY = idx.ant >= 0 ? s.cells.get(idx.ant).y + 0.55f : 2.55f;
        s.spinZ = idx.ant >= 0 ? s.cells.get(idx.ant).z + 0.5f : 11.5f;
        s.hasSpin = true;

        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                LessonHulls.hostileShip(), 0.42f, 21.5f, 1.15f, 5.2f, 210f));
        s.actor(LessonActor.flyby("air", "air", "SPARROW",
                LessonHulls.aircraft(), 0.40f,
                -2f, 6.4f, 17.5f, 90f,
                27f, 6.4f, 17.5f, 0.004f));
        addCues(s, idx);
        return s;
    }

    public static LessonSpec missileRack() {
        LessonSpec s = new LessonSpec("missile_rack", "导弹挂架");
        s.yaw = 50f;
        s.pitch = 24f;
        s.zoom = 0.94f;
        addSea(s);
        BlockState deck = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState edge = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        for (int x = 7; x <= 16; x++) {
            for (int z = 7; z <= 13; z++) {
                boolean rim = x == 7 || z == 7 || x == 16 || z == 13;
                s.add(new LessonCell(x, 1, z, rim ? edge : deck).tagged("deck", false));
            }
        }
        int ant = s.cells.size();
        s.add(new LessonCell(8, 2, 9, facing("radaraddon:radar_antenna", Direction.UP)).tagged("antenna", false));
        s.add(new LessonCell(8, 2, 8, axisOrBars("create:shaft", Direction.Axis.Z)).tagged("shaft", false));
        s.add(new LessonCell(8, 3, 9, facing("radaraddon:radar_feed", Direction.DOWN)).tagged("feed", true));
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        s.add(new LessonCell(7, 3, 9, dish).tagged("dish", true));
        s.add(new LessonCell(9, 3, 9, dish).tagged("dish", true));
        s.add(new LessonCell(8, 3, 8, dish).tagged("dish", true));
        s.add(new LessonCell(8, 3, 10, dish).tagged("dish", true));
        int search = s.cells.size();
        s.add(new LessonCell(10, 2, 12, facing("radaraddon:search_radar", Direction.SOUTH)).tagged("search", false));
        int rackEmpty = s.cells.size();
        s.add(new LessonCell(14, 2, 10, facing("radaraddon:rack", Direction.EAST)).tagged("rack_empty", false));
        int rackLoaded = s.cells.size();
        s.add(new LessonCell(14, 2, 10, facing("radaraddon:close_missile_1rack", Direction.EAST)).tagged("rack_loaded", false));
        s.spinX = 8.5f;
        s.spinY = 2.55f;
        s.spinZ = 9.5f;
        s.hasSpin = true;
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                LessonHulls.hostileShip(), 0.42f, 21.5f, 1.15f, 4.2f, 210f));
        s.actor(LessonActor.flyby("shot", "air", "AAM",
                LessonHulls.tinyMissile(), 0.34f,
                14.6f, 3.05f, 10.5f, 90f,
                21.4f, 2.35f, 4.4f, 0.022f));
        s.cue(beat(0, "挂架必须跟雷达同船。上一课的锅还在——很多弹没有锁就射不出去。",
                range(0, search), "", -1, -1, ant, 48f, 26f));
        s.cue(beat(120, "空挂架。创造栏那块光架子。空着手右键不会变成带弹的。",
                one(rackEmpty), "burst", rackEmpty, -1, rackEmpty, 32f, 20f));
        s.cue(beat(250, "手里拿对应导弹再右键，架子会变成这种带弹的。漏斗和 Create 机械臂也能装。",
                new int[0], "burst", rackLoaded, -1, rackLoaded, 28f, 18f)
                .withGui("", "load", false));
        s.cue(beat(390, "还是那台搜索。挂架自己不找人。右键打开，先看整页。",
                new int[0], "burst", search, -1, search, 46f, 24f)
                .withGui("search", "search_on", false)
                .withFocus("full"));
        s.cue(beat(520, "SCAN。对面那艘是接触。没有这步，后面 ARM 也是瞎按。",
                new int[0], "scan", search, -1, -1, 54f, 18f)
                .withGui("search", "scan", true)
                .withFocus("ppi")
                .withActor("hostile"));
        s.cue(beat(660, "点航迹锁定。这一发近距弹要锁才能走。",
                new int[0], "ping", search, search, -1, 40f, 20f)
                .withGui("search", "lock", true)
                .withFocus("tracks")
                .withActor("hostile"));
        s.cue(beat(800, "弹药页。机载叫 STORES，舰上火控 WEAPONS 也是同一套挂架。左边格子，底栏 ARM / FIRE。",
                new int[0], "", -1, -1, rackLoaded, 36f, 22f)
                .withGui("stores", "stores", false)
                .withFocus("stores"));
        s.cue(beat(940, "MASTER ARM。安全销没拔，FIRE 没反应。",
                new int[0], "", -1, -1, -1, 34f, 22f)
                .withGui("stores", "arm", true)
                .withFocus("arm"));
        s.cue(beat(1080, "有锁、有弹、ARM 开，才离架。离架后挂架变回空的，再拿导弹右键装填。",
                new int[0], "shot", rackLoaded, -1, rackEmpty, 58f, 16f)
                .withGui("stores", "fire", true)
                .withFocus("fire")
                .withActor("hostile,shot"));
        s.cue(beat(1240, "记住：空挂架拿对导弹右键；同船雷达锁；再 ARM/FIRE。空格暂停，R 重播。",
                new int[0], "ring", search, -1, -1, 46f, 24f)
                .withGui("stores", "dock", false)
                .withActor("hostile"));
        return s;
    }

    private static void addSea(LessonSpec s) {
        addSea(s, Set.of());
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

    private static long packXz(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void addPad(LessonSpec s) {
        BlockState deck = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState edge = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        for (int x = 9; x <= 15; x++) {
            for (int z = 9; z <= 15; z++) {
                boolean rim = x == 9 || z == 9 || x == 15 || z == 15;
                s.add(new LessonCell(x, 1, z, rim ? edge : deck).tagged("deck", false));
            }
        }
    }

    private static LessonStationIdx stampProcedural(LessonSpec s) {
        addPad(s);
        LessonStationIdx idx = new LessonStationIdx();
        idx.pad0 = 0;
        idx.padLast = s.cells.size() - 1;
        idx.ant = s.cells.size();
        s.add(new LessonCell(12, 2, 11, facing("radaraddon:radar_antenna", Direction.UP)).tagged("antenna", false));
        idx.shaft = s.cells.size();
        s.add(new LessonCell(12, 2, 10, axisOrBars("create:shaft", Direction.Axis.Z)).tagged("shaft", false));
        idx.shaftLast = idx.shaft;
        idx.dish0 = s.cells.size();
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState rim = Blocks.IRON_BLOCK.defaultBlockState();
        for (int x = 10; x <= 14; x++) {
            for (int z = 9; z <= 13; z++) {
                boolean border = x == 10 || x == 14 || z == 9 || z == 13;
                if (x == 12 && z == 11) continue;
                s.add(new LessonCell(x, 3, z, border ? rim : dish).tagged("dish", true));
            }
        }
        idx.feed = s.cells.size();
        s.add(new LessonCell(12, 3, 11, facing("radaraddon:radar_feed", Direction.DOWN)).tagged("feed", true));
        idx.dishLast = s.cells.size() - 1;
        addDefaultConsoles(s, idx);
        return idx;
    }

    private static LessonStationIdx stampSchematic(LessonSpec s, List<LessonCell> raw) {
        int ax = -1, ay = 0, az = 0;
        for (LessonCell c : raw) {
            if ("antenna".equals(roleById(c))) {
                ax = c.x;
                ay = c.y;
                az = c.z;
                break;
            }
        }
        int dx;
        int dy;
        int dz;
        if (ax < 0) {
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            int minY = Integer.MAX_VALUE;
            for (LessonCell c : raw) {
                minX = Math.min(minX, c.x);
                minZ = Math.min(minZ, c.z);
                maxX = Math.max(maxX, c.x);
                maxZ = Math.max(maxZ, c.z);
                minY = Math.min(minY, c.y);
            }
            dx = 12 - (minX + maxX) / 2;
            dy = 2 - minY;
            dz = 12 - (minZ + maxZ) / 2;
        } else {
            dx = 12 - ax;
            dy = 2 - ay;
            dz = 11 - az;
        }

        List<LessonCell> deck = new ArrayList<>();
        List<LessonCell> antenna = new ArrayList<>();
        List<LessonCell> shaft = new ArrayList<>();
        List<LessonCell> dish = new ArrayList<>();
        List<LessonCell> feed = new ArrayList<>();
        List<LessonCell> search = new ArrayList<>();
        List<LessonCell> track = new ArrayList<>();
        List<LessonCell> other = new ArrayList<>();
        for (LessonCell c : raw) {
            int x = c.x + dx;
            int y = c.y + dy;
            int z = c.z + dz;
            String role = roleOf(c, ax, ay, az);
            boolean spin = "dish".equals(role) || "feed".equals(role);
            LessonCell placed = new LessonCell(x, y, z, c.state, c.materials, role, spin);
            switch (role) {
                case "deck" -> deck.add(placed);
                case "antenna" -> antenna.add(placed);
                case "shaft" -> shaft.add(placed);
                case "feed" -> feed.add(placed);
                case "search" -> search.add(placed);
                case "track" -> track.add(placed);
                case "dish" -> dish.add(placed);
                default -> other.add(placed);
            }
        }

        LessonStationIdx idx = new LessonStationIdx();
        idx.pad0 = 0;
        Set<Long> skipSea = new HashSet<>();
        for (LessonCell c : deck) {
            if (c.y == 0) skipSea.add(packXz(c.x, c.z));
        }
        addSea(s, skipSea);
        if (deck.isEmpty()) addPad(s);
        else for (LessonCell c : deck) s.add(c);
        idx.padLast = s.cells.size() - 1;

        if (!antenna.isEmpty()) {
            idx.ant = s.cells.size();
            for (LessonCell c : antenna) s.add(c);
        }
        if (!shaft.isEmpty()) {
            idx.shaft = s.cells.size();
            for (LessonCell c : shaft) s.add(c);
            idx.shaftLast = s.cells.size() - 1;
        } else if (idx.ant >= 0) {
            idx.shaft = idx.ant;
            idx.shaftLast = idx.ant;
        }
        idx.dish0 = s.cells.size();
        for (LessonCell c : dish) s.add(c);
        if (!feed.isEmpty()) {
            idx.feed = s.cells.size();
            for (LessonCell c : feed) s.add(c);
        }
        idx.dishLast = s.cells.size() - 1;
        if (idx.dish0 > idx.dishLast) {
            idx.dish0 = -1;
            idx.dishLast = -1;
        }
        if (idx.ant < 0 && !other.isEmpty()) {
            idx.ant = s.cells.size();
        }
        for (LessonCell c : other) s.add(c);

        if (search.isEmpty() && track.isEmpty()) {
            addDefaultConsoles(s, idx);
        } else {
            if (!search.isEmpty()) {
                idx.search = s.cells.size();
                for (LessonCell c : search) s.add(c);
            }
            if (!track.isEmpty()) {
                idx.track = s.cells.size();
                for (LessonCell c : track) s.add(c);
            }
        }
        if (idx.feed < 0 && idx.dish0 >= 0) idx.feed = idx.dish0;
        if (idx.ant < 0) idx.ant = Math.max(0, idx.padLast);
        return idx;
    }

    private static void addDefaultConsoles(LessonSpec s, LessonStationIdx idx) {
        idx.search = s.cells.size();
        s.add(new LessonCell(10, 2, 14, facing("radaraddon:search_radar", Direction.SOUTH)).tagged("search", false));
        idx.track = s.cells.size();
        s.add(new LessonCell(14, 2, 14, facing("radaraddon:tracking_radar", Direction.SOUTH)).tagged("track", false));
    }

    private static String roleById(LessonCell c) {
        if (c == null || c.state == null) return "";
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(c.state.getBlock());
        String path = id == null ? "" : id.toString();
        if (path.endsWith(":radar_antenna") || path.endsWith(":mechanical_bearing")) return "antenna";
        if (path.endsWith(":radar_feed")) return "feed";
        if (path.endsWith(":search_radar")) return "search";
        if (path.endsWith(":tracking_radar")) return "track";
        if (path.contains("sensor_display")) return "wall";
        if (path.startsWith("create:") && (path.contains("shaft") || path.contains("cogwheel")
                || path.contains("gearbox") || path.contains("clutch") || path.contains("motor"))) {
            return "shaft";
        }
        if (path.contains("planks") || path.contains("_log") || path.contains("stripped")) {
            return "deck";
        }
        return "";
    }

    private static String roleOf(LessonCell c, int ax, int ay, int az) {
        String known = roleById(c);
        if (!known.isEmpty()) return known;
        if (ax < 0) return "dish";
        int d2 = (c.x - ax) * (c.x - ax) + (c.z - az) * (c.z - az);
        if (c.y >= ay && d2 <= 64) return "dish";
        if (c.y < ay) return "deck";
        return "other";
    }

    private static void addCues(LessonSpec s, LessonStationIdx idx) {
        int ant = idx.ant;
        int feed = idx.feed < 0 ? ant : idx.feed;
        int search = idx.search < 0 ? ant : idx.search;
        int track = idx.track < 0 ? search : idx.track;
        s.cue(beat(0, "先铺甲板。搜索雷达自己不辐射——必须先把天线搭起来。",
                range(0, idx.padLast), "", -1, -1, -1, 46f, 30f));
        s.cue(beat(110, "雷达天线就是机械轴承。朝上放，空着手右键会把前方结构组装成转盘。",
                join(one(ant), range(idx.shaft, idx.shaftLast)), "burst", ant, -1, ant, 28f, 22f));
        s.cue(beat(230, "前方贴反射面，正中插馈源喇叭。没有馈源就不会辐射，PPI 会写 NO FEED。",
                range(idx.dish0, idx.dishLast), "burst", feed, -1, feed, 22f, 18f));
        s.cue(beat(350, "锅越大（方块越多）探得越远、波束越窄。同船，轴承侧面接 Create 轴才能转。",
                new int[0], "scan", ant, -1, ant, 40f, 24f));
        s.cue(beat(460, "控制台装在舰桥，右键打开。先看整页：左边 PPI，右边 MODE/RANGE 和航迹，底栏 PWR / ANT / TO FC。波段在馈源右键调。",
                one(search), "burst", search, -1, search, 48f, 26f)
                .withGui("search", "overview", false)
                .withFocus("full"));
        s.cue(beat(600, "记住底栏 PWR。实机没电整页是黑的。教学里已经打开。",
                new int[0], "", -1, -1, -1, 34f, 22f)
                .withGui("search", "power", true)
                .withFocus("power"));
        s.cue(beat(710, "点底栏 ANT。同船天线出现在这页：ID 栏点 SET 绑到这台搜索雷达。跨船还要点行尾 SHR。",
                new int[0], "", -1, -1, -1, 36f, 22f)
                .withGui("search", "ant", true)
                .withFocus("ant"));
        s.cue(beat(820, "SET 绑上。馈源通了才会辐射。没绑就是 NO FEED。SHR 分享后，对面火控才能远程绑这面碟。",
                new int[0], "burst", feed, -1, feed, 34f, 22f)
                .withGui("search", "bind", true)
                .withFocus("bind"));
        s.cue(beat(930, "波段由馈源频率按 IEEE 分档，不再在这页手点。右键馈源调 GHz 和喇叭方向图宽度。",
                new int[0], "", -1, -1, -1, 32f, 20f)
                .withGui("search", "scan", true)
                .withFocus("ppi"));
        s.cue(beat(1040, "探测距离跟天线面宽×高走。1×1 约 500m，3×3 约 1.5km，9×9 约 6km，12×15 约 9km。教学用 2km。",
                new int[0], "", -1, -1, -1, 32f, 20f)
                .withGui("search", "range_2k", true)
                .withFocus("range"));
        s.cue(beat(1150, "MODE 选 SCAN，转圈找目标。回波会出现在 PPI 上——这就是接触。",
                new int[0], "scan", search, -1, -1, 52f, 20f)
                .withGui("search", "scan", true)
                .withFocus("ppi")
                .withActor("hostile"));
        s.cue(beat(1280, "点右边航迹表锁定。制导弹药才知道往哪飞。",
                new int[0], "ping", search, search, -1, 36f, 22f)
                .withGui("search", "lock", true)
                .withFocus("tracks")
                .withActor("hostile"));
        s.cue(beat(1400, "火控雷达（跟踪）——搜索看见谁，它负责盯死谁。同船、都要电、也用这面天线。先看这块控制台，先别打开火控页。",
                one(track), "burst", track, -1, track, 50f, 24f)
                .withGui("search", "scan", false)
                .withFocus("ppi")
                .withActor("hostile"));
        s.cue(beat(1560, "现在才打开火控。底栏 TO FC：搜索把航迹交给跟踪，输出 STT。近水面和干扰会掉距离。",
                new int[0], "link", search, track, -1, 44f, 22f)
                .withGui("track", "handoff", true)
                .withFocus("handoff"));
        s.cue(beat(1760, "演习：水面目标停在旁边。一架飞机从侧面掠过——PPI 上会出现 AIR。",
                new int[0], "ring", search, -1, -1, 58f, 16f)
                .withGui("combat", "combat", false)
                .withFocus("ppi")
                .withActor("hostile,air"));
        s.cue(beat(1920, "最小站：天线+馈源，再搜索+火控，同船。科技树先研究搜索雷达再产跟踪。空格暂停，R 重播。",
                new int[0], "ring", search, -1, -1, 46f, 26f)
                .withGui("combat", "dock", false)
                .withActor("hostile,air"));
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

    private static BlockState facing(String id, Direction dir) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) return Blocks.IRON_BLOCK.defaultBlockState();
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
        }
        if (st.hasProperty(BlockStateProperties.FACING)) {
            st = st.setValue(BlockStateProperties.FACING, dir);
        }
        return st;
    }

    private static BlockState axisOrBars(String id, Direction.Axis axis) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) return Blocks.IRON_BARS.defaultBlockState();
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.AXIS)) {
            st = st.setValue(BlockStateProperties.AXIS, axis);
        }
        return st;
    }
}
