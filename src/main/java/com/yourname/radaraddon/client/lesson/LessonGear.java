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
import java.util.function.ToIntFunction;

/**
 * 目录课：单件雷达/光电。玩家之后把 Create 原理图放到
 * 游戏目录 {@code schematics/lesson_<id>.nbt} 就会换外观。
 * 必须顶层类。
 */
public final class LessonGear {

    private LessonGear() {}

    public static LessonSpec get(String key) {
        if (key == null || key.isBlank()) return null;
        return switch (key) {
            case "tracking_radar", "track" -> tracking();
            case "counter_battery", "cbr", "counter_battery_radar" -> counterBattery();
            case "naval_fc", "naval_fire_computer" -> navalFc();
            case "airborne_radar", "airborne" -> airborne();
            case "aesa_array", "aesa" -> aesa();
            case "airborne_fcr", "fcr" -> airborneFcr();
            case "eo_pod", "electroopticalpod_2", "electroopticalpod" -> eoPod();
            case "hud_display", "hud" -> hud();
            case "sonar" -> sonar();
            case "esm" -> esm();
            case "missile_warning", "ecs" -> missileWarning();
            case "coordinate", "coordinate_designator", "designator", "gps" -> designator();
            default -> null;
        };
    }

    private static LessonSpec tracking() {
        return build("tracking_radar", "跟踪雷达", true, false,
                new String[]{"lesson_tracking_radar", "tracking_radar"},
                new String[]{
                        "跟踪雷达（火控）——搜索看见谁，它负责盯死谁。同船、都要电。",
                        "也绑同一面天线。没有搜索交过来的航迹，经常两眼一抹黑。",
                        "搜索底栏 TO FC 把接触交给它，输出 STT。近水面和干扰会掉距离。",
                        "科技树：先研究搜索雷达，跟踪是下一节点。空格暂停，R 重播。"
                },
                (s) -> {
                    int ant = miniAnt(s, 8, 9);
                    int g = add(s, 12, 2, 12, "radaraddon:tracking_radar", Direction.SOUTH, "track");
                    spinAt(s, ant);
                    return g;
                });
    }

    private static LessonSpec counterBattery() {
        return build("counter_battery", "反炮兵雷达", true, false,
                new String[]{"lesson_counter_battery", "lesson_counter_battery_radar", "counter_battery_radar"},
                new String[]{
                        "反炮兵雷达。同船必须有雷达天线，不然截获不到弹道。",
                        "截获敌方 CBC 炮弹，反推阵地和射速。态势上标 CBR。",
                        "TO COMP 把 cue 填进射击计算机，让本舰炮回打。",
                        "不加载远程块。空格暂停，R 重播。"
                },
                (s) -> {
                    int ant = miniAnt(s, 8, 9);
                    int g = add(s, 12, 2, 12, "radaraddon:counter_battery_radar", Direction.SOUTH, "cbr");
                    spinAt(s, ant);
                    return g;
                });
    }

    private static LessonSpec navalFc() {
        return build("naval_fc", "射击计算机", true, false,
                new String[]{"lesson_naval_fc", "lesson_naval_fire_computer", "naval_fire_computer"},
                new String[]{
                        "射击计算机。同船 TAOV 视线火控和模块化弹道导弹进一张 CIC 标图台。",
                        "搜索雷达 TO 把接触交给它（只填 cue）。计划板 SEMI 默认，AUTO 齐射。",
                        "弹道导弹：低空突防贴地约 15 格，高空突防高抛冲刺。炮组仍是低伸/高抛。",
                        "炮队镜 G 推点。有射击数据链时可把 cue 拷到友舰。",
                        "船上现放新方块。空格暂停，R 重播。"
                },
                (s) -> {
                    add(s, 10, 2, 12, "radaraddon:search_radar", Direction.SOUTH, "search");
                    return add(s, 13, 2, 12, "radaraddon:naval_fire_computer", Direction.SOUTH, "nfc");
                });
    }

    private static LessonSpec airborne() {
        return build("airborne_radar", "机载雷达", true, true,
                new String[]{"lesson_airborne_radar", "airborne_radar"},
                new String[]{
                        "机载雷达是战斗机座舱终端：TWS / SCR / STT，头瞄锁定。",
                        "朝向机头放。绑机头 AESA，或者机械天线+馈源。已放方块默认朝北。",
                        "F 头瞄锁。可把画面投到机载 HUD 屏，不投墙屏也行。",
                        "同船才能看见接触。空格暂停，R 重播。"
                },
                (s) -> {
                    add(s, 12, 2, 8, "radaraddon:aesa_array", Direction.SOUTH, "aesa");
                    return add(s, 12, 2, 12, "radaraddon:airborne_radar", Direction.SOUTH, "air");
                });
    }

    private static LessonSpec aesa() {
        return build("aesa_array", "有源相控阵", false, true,
                new String[]{"lesson_aesa_array", "aesa_array"},
                new String[]{
                        "机载 AESA。阵面朝向就是 120° 前向锥，随飞机/VS 转，不转锅。",
                        "不需要馈源。装在机头朝前。同船机载雷达自动绑定。",
                        "骨骼 array 可动。PPI 是前向扇，不是舰载那种转圈 SCAN。",
                        "机头朝前放置。空格暂停，R 重播。"
                },
                (s) -> add(s, 12, 2, 10, "radaraddon:aesa_array", Direction.SOUTH, "aesa"));
    }

    private static LessonSpec airborneFcr() {
        return build("airborne_fcr", "机载火控雷达", true, true,
                new String[]{"lesson_airborne_fcr", "airborne_fcr"},
                new String[]{
                        "机载火控是双座武器官座。从属同船机载雷达，不管转锅。",
                        "专管挂架 / 光电 / 反辐射 / 投弹。外观跟驾驶员座舱同一套。",
                        "默认同船驾驶员雷达。光电或头瞄可以给驾驶员喊黄框。",
                        "STORES 在这一侧。空格暂停，R 重播。"
                },
                (s) -> {
                    add(s, 10, 2, 12, "radaraddon:airborne_radar", Direction.SOUTH, "air");
                    return add(s, 13, 2, 12, "radaraddon:airborne_fcr", Direction.SOUTH, "fcr");
                });
    }

    private static LessonSpec eoPod() {
        return build("eo_pod", "光电吊舱", true, true,
                new String[]{"lesson_eo_pod", "lesson_electroopticalpod_2", "electroopticalpod_2"},
                new String[]{
                        "光电吊舱 II 型。战斗机推荐光电站，不是过时的激光瞄准吊舱。",
                        "F 对准 VS：先绿框识别，再锁。斜距大约 2048。同时只锁一个。",
                        "开 L 给激光弹/LGB 追光斑；GPS/JDAM 写落点。巡航 MITL 按住 Alt 拖白框。",
                        "无锁也能射部分弹。空格暂停，R 重播。"
                },
                (s) -> {
                    add(s, 12, 2, 10, "minecraft:iron_bars", Direction.UP, "pylon");
                    return add(s, 12, 3, 10, "radaraddon:electroopticalpod_2", Direction.SOUTH, "eo");
                });
    }

    private static LessonSpec hud() {
        return build("hud_display", "机载 HUD 屏", false, false,
                new String[]{"lesson_hud_display", "hud_display"},
                new String[]{
                        "机载 HUD 屏。青色半透明玻璃，只绑机载雷达，不画 PPI 扇形。",
                        "姿态梯、IAS、AGL、航向带、目标框。对准不抢滚轮和右键。",
                        "放置自动绑本船机载雷达。相邻可拼。潜行右键拆或解绑。",
                        "已放的屏不用重放。空格暂停，R 重播。"
                },
                (s) -> {
                    add(s, 11, 2, 12, "radaraddon:hud_display", Direction.SOUTH, "hud");
                    return add(s, 12, 2, 12, "radaraddon:hud_display", Direction.SOUTH, "hud");
                });
    }

    private static LessonSpec sonar() {
        return build("sonar", "声纳", true, false,
                new String[]{"lesson_sonar", "sonar"},
                new String[]{
                        "声纳。水下看船，不是雷达。右键打开 PPI。",
                        "主动脉冲扫过接触会回波。HUD 开了关界面仍显示磷光船体。",
                        "制导鱼雷装进鱼雷管，声纳 PPI 锁船后红石发射；直航鱼雷不跟锁。在途鱼雷 PPI 标 T。",
                        "同船。空格暂停，R 重播。"
                },
                (s) -> add(s, 12, 2, 12, "radaraddon:sonar", Direction.SOUTH, "sonar"));
    }

    private static LessonSpec esm() {
        return build("esm", "电子支援设备", true, true,
                new String[]{"lesson_esm", "esm"},
                new String[]{
                        "电子支援。报朝本舰飞来的弹药，不报友军弹和本舰弹。",
                        "搜索照射、火控锁、来袭三档音。机载 RWR 只在打开该台 HUD 才响。",
                        "开自动后有火控锁或来袭时，指挥本舰热诱弹发射器抛洒。",
                        "ESM 自己不喷诱饵实体。空格暂停，R 重播。"
                },
                (s) -> add(s, 12, 2, 12, "radaraddon:esm", Direction.SOUTH, "esm"));
    }

    private static LessonSpec missileWarning() {
        return build("missile_warning", "舰载反导交战站", true, true,
                new String[]{"lesson_missile_warning", "missile_warning"},
                new String[]{
                        "舰载反导交战站 ECS。来袭清单、AUTO / SEMI、近防炮开关。",
                        "AUTO 忽略本舰和友军弹。底栏 CIWS VS 决定近防炮打不打 AI 舰体。",
                        "垂发反导由这台分配。GPS 态势图同一套 WorldMap。",
                        "空格暂停，R 重播。"
                },
                (s) -> add(s, 12, 2, 12, "radaraddon:missile_warning", Direction.SOUTH, "ecs"));
    }

    private static LessonSpec designator() {
        return build("coordinate", "坐标指示器", true, false,
                new String[]{"lesson_coordinate", "lesson_coordinate_designator", "coordinate_designator"},
                new String[]{
                        "坐标指示器。给武器装定舰船或世界坐标，走卫星图不是墙屏。",
                        "右键打开控制台。Shift+右键进 RTS 俯视：身体不动，WASD 移镜。",
                        "F 锁定准星下的船；没船则锁地表。坐标会同步到附近发射架。",
                        "空格暂停，R 重播。"
                },
                (s) -> add(s, 12, 2, 12, "radaraddon:coordinate_designator", Direction.SOUTH, "gps"));
    }

    private static LessonSpec build(String id, String title, boolean hostile, boolean air,
                                    String[] nbtNames, String[] texts, ToIntFunction<LessonSpec> scene) {
        LessonSpec s = new LessonSpec(id, title);
        s.yaw = 48f;
        s.pitch = 24f;
        s.zoom = 0.95f;
        int gear;
        if (stampNbt(s, nbtNames)) {
            gear = firstGear(s);
        } else {
            addSea(s);
            addPad(s);
            gear = scene.applyAsInt(s);
        }
        if (gear < 0) gear = Math.max(0, s.cells.size() - 1);
        if (hostile) {
            s.actor(LessonActor.parked("hostile", "surf", "GOLIATH",
                    LessonHulls.hostileShip(), 0.40f, 21.2f, 1.15f, 4.4f, 210f));
        }
        if (air) {
            s.actor(LessonActor.flyby("air", "air", "SPARROW",
                    LessonHulls.aircraft(), 0.38f,
                    -2f, 6.2f, 16.5f, 90f,
                    26f, 6.2f, 16.5f, 0.004f));
        }
        int last = s.cells.size() - 1;
        String a1 = hostile ? "hostile" : "";
        String a2 = air ? (a1.isEmpty() ? "air" : "hostile,air") : a1;
        s.cue(new LessonCue(0, texts[0], range(0, last), "burst", gear, -1, gear, 46f, 26f));
        if (texts.length > 1) {
            s.cue(new LessonCue(140, texts[1], new int[0], "", -1, -1, gear, 34f, 20f)
                    .withActor(a2));
        }
        if (texts.length > 2) {
            s.cue(new LessonCue(280, texts[2], new int[0], "ring", gear, -1, -1, 52f, 18f)
                    .withActor(a2));
        }
        if (texts.length > 3) {
            s.cue(new LessonCue(420, texts[3], new int[0], "", -1, -1, -1, 44f, 24f)
                    .withActor(a2));
        }
        return s;
    }

    private static boolean stampNbt(LessonSpec s, String[] names) {
        List<LessonCell> raw = List.of();
        for (String n : names) {
            raw = LessonCreateNbt.loadNamed(n);
            if (!raw.isEmpty()) break;
        }
        if (raw.isEmpty()) return false;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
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
        for (LessonCell c : raw) {
            String role = roleOf(c);
            boolean spin = "dish".equals(role) || "feed".equals(role);
            s.add(new LessonCell(c.x + dx, c.y, c.z + dz, c.state, c.materials, role, spin));
        }
        for (LessonCell c : s.cells) {
            if ("antenna".equals(c.role)) {
                s.spinX = c.x + 0.5f;
                s.spinY = c.y + 0.55f;
                s.spinZ = c.z + 0.5f;
                s.hasSpin = true;
                break;
            }
        }
        return true;
    }

    private static int firstGear(LessonSpec s) {
        for (int i = 0; i < s.cells.size(); i++) {
            String r = s.cells.get(i).role;
            if (r != null && !r.isBlank() && !"sea".equals(r) && !"deck".equals(r)) return i;
        }
        return Math.max(0, s.cells.size() - 1);
    }

    private static String roleOf(LessonCell c) {
        if (c == null || c.state == null) return "gear";
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(c.state.getBlock());
        String path = id == null ? "" : id.toString();
        if (path.endsWith(":radar_antenna") || path.endsWith(":mechanical_bearing")) return "antenna";
        if (path.endsWith(":radar_feed")) return "feed";
        if (path.contains("planks") || path.contains("_log") || path.contains("concrete")) return "deck";
        if (path.contains("prismarine") || path.contains("terracotta")) return "sea";
        return "gear";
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

    private static void addPad(LessonSpec s) {
        BlockState deck = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState edge = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        for (int x = 8; x <= 15; x++) {
            for (int z = 8; z <= 14; z++) {
                boolean rim = x == 8 || z == 8 || x == 15 || z == 14;
                s.add(new LessonCell(x, 1, z, rim ? edge : deck).tagged("deck", false));
            }
        }
    }

    private static int miniAnt(LessonSpec s, int x, int z) {
        int ant = add(s, x, 2, z, "radaraddon:radar_antenna", Direction.UP, "antenna");
        add(s, x, 2, z - 1, "create:shaft", Direction.NORTH, "shaft");
        add(s, x, 3, z, "radaraddon:radar_feed", Direction.DOWN, "feed");
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        s.add(new LessonCell(x - 1, 3, z, dish).tagged("dish", true));
        s.add(new LessonCell(x + 1, 3, z, dish).tagged("dish", true));
        s.add(new LessonCell(x, 3, z - 1, dish).tagged("dish", true));
        s.add(new LessonCell(x, 3, z + 1, dish).tagged("dish", true));
        return ant;
    }

    private static void spinAt(LessonSpec s, int ant) {
        if (ant < 0 || ant >= s.cells.size()) return;
        LessonCell c = s.cells.get(ant);
        s.spinX = c.x + 0.5f;
        s.spinY = c.y + 0.55f;
        s.spinZ = c.z + 0.5f;
        s.hasSpin = true;
    }

    private static int add(LessonSpec s, int x, int y, int z, String id, Direction dir, String role) {
        int i = s.cells.size();
        boolean spin = "feed".equals(role) || "dish".equals(role);
        s.add(new LessonCell(x, y, z, facing(id, dir)).tagged(role, spin));
        return i;
    }

    private static int[] range(int a, int bInclusive) {
        if (a < 0 || bInclusive < a) return new int[0];
        int n = bInclusive - a + 1;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = a + i;
        return out;
    }

    private static long packXz(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static BlockState facing(String id, Direction dir) {
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) {
            if ("create:shaft".equals(id)) return Blocks.IRON_BARS.defaultBlockState();
            return Blocks.IRON_BLOCK.defaultBlockState();
        }
        BlockState st = block.defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && dir.getAxis().isHorizontal()) {
            st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
        }
        if (st.hasProperty(BlockStateProperties.FACING)) {
            st = st.setValue(BlockStateProperties.FACING, dir);
        }
        if (st.hasProperty(BlockStateProperties.AXIS) && dir.getAxis() != null) {
            st = st.setValue(BlockStateProperties.AXIS, dir.getAxis());
        }
        return st;
    }
}
