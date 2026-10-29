package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static com.yourname.radaraddon.client.lesson.LessonStage.add;
import static com.yourname.radaraddon.client.lesson.LessonStage.beat;
import static com.yourname.radaraddon.client.lesson.LessonStage.one;
import static com.yourname.radaraddon.client.lesson.LessonStage.put;

/**
 * GAL-2 思索（第二批，原目录"以后的课"）：声纳与制导鱼雷、舰载固定相控阵、重磅炸弹与机炮吊舱。
 * 操作、数值、字样按整合线源码（任务卡 2026-10-29-gal2-tutorials 第 2 段）。必须顶层类。
 */
public final class LessonGal2Extra {

    private LessonGal2Extra() {}

    public static LessonSpec get(String key) {
        return switch (key) {
            case "sonar_torpedo", "torpedo" -> sonar();
            case "fixed_array", "naval_array", "patriot" -> fixedArray();
            case "heavy_bombs", "fab", "gun_pod" -> heavyBombs();
            default -> null;
        };
    }

    private static LessonCue click(LessonCue c, float[] xy) {
        return c.withCursor(xy[0], xy[1], true);
    }

    // ------------------------------------------------------------------ 声纳 · 鱼雷

    public static LessonSpec sonar() {
        LessonSpec s = new LessonSpec("sonar_torpedo", "声纳 · 鱼雷");
        s.yaw = 40f;
        s.pitch = 26f;
        s.zoom = 0.95f;
        LessonStage.sea(s);
        LessonStage.deck(s, 6, 9, 18, 15, 1);
        int sonar = add(s, 10, 2, 12, "radaraddon:sonar", Direction.EAST, "sonar");
        int tube = add(s, 17, 1, 16, "radaraddon:highexplosiveguidedtorpedoblock", Direction.EAST, "tube");
        int lever = put(s, 17, 2, 15, Blocks.REDSTONE_BLOCK.defaultBlockState(), "redstone");
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.40f,
                21.5f, 1.15f, 4.0f, 210f));
        s.actor(LessonActor.flyby("shot", "own", "TORP", LessonHulls.tinyMissile(), 0.5f,
                17.5f, 0.6f, 17.5f, 0f, 21.5f, 0.6f, 4.5f, 0.006f));

        s.cue(beat(0, "声纳：水下听船，不是雷达。", LessonStage.range(0, sonar), "burst", sonar, sonar, 40f, 26f)
                .withActor("hostile"));
        s.cue(beat(130, "右键声纳打开界面，手里拿什么都行。默认被动，开机前是 OFFLINE。",
                new int[0], "", -1, -1, 40f, 26f)
                .withGui("sonar", "pwr=0;mode=PASSIVE;hydro=0;lock=0;heard=0;hud=0", false));
        s.cue(click(beat(260, "右下 OFF / CLICK 开机；点黑着的显示区也行。",
                new int[0], "", -1, -1, 40f, 26f)
                .withGui("sonar", "pwr=1", false), LessonSonarPainter.at("power")));
        s.cue(beat(380, "被动：滚轮转水听器，扇区半角 12°，量程 750 米。",
                new int[0], "", -1, -1, 40f, 26f)
                .withGui("sonar", "hydro=-10;key=txt:滚轮", false));
        s.cue(beat(500, "扇区扫到船，颜色变红，回波出来了。",
                new int[0], "", -1, -1, 40f, 26f)
                .withGui("sonar", "hydro=-42;heard=1", false));
        s.cue(click(beat(620, "M 键或 MODE 钮切主动：量程 1500 米，还能扫出 400 米内的海底，滚轮升降切片。主动会发声，128 格内听得见。",
                new int[0], "", -1, -1, 40f, 26f)
                .withGui("sonar", "mode=ACTIVE;key=txt:M", false), LessonSonarPainter.at("mode")));
        s.cue(click(beat(770, "点回波锁定：黄圈和距离。再点一下解锁；连续 16 次扫不到自动断锁。",
                new int[0], "ping", sonar, -1, 40f, 26f)
                .withGui("sonar", "lock=1;key=", false), LessonSonarPainter.at("target")));
        s.cue(beat(900, "制导鱼雷管：手拿鱼雷右键装填，最多 9 发。空手右键打开管里的格子。",
                one(tube), "burst", tube, tube, 30f, 20f));
        s.cue(beat(1030, "给红石就发射。红石一直开着，它每 1.5 秒发一条直到打空——只要一条就给短脉冲。",
                one(lever), "burst", lever, lever, 52f, 18f)
                .withActor("shot"));
        s.cue(beat(1160, "鱼雷先认本船声纳的锁，没有就找 96 格内开着并锁着的声纳。直航鱼雷不跟锁，上升沿发一次、方块用掉。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 44f, 22f)
                .withGui("sonar", "lock=1", false));
        return s;
    }

    // ------------------------------------------------------------------ 固定相控阵

    public static LessonSpec fixedArray() {
        LessonSpec s = new LessonSpec("fixed_array", "固定相控阵");
        s.yaw = 30f;
        s.pitch = 22f;
        s.zoom = 0.95f;
        LessonStage.sea(s);
        LessonStage.deck(s, 5, 7, 19, 17, 1);
        int face = s.cells.size();
        for (int x = 9; x <= 13; x++) {
            for (int y = 2; y <= 5; y++) {
                boolean edgeX = x == 9 || x == 13;
                boolean edgeY = y == 2 || y == 5;
                String id = edgeX && edgeY ? "radaraddon:naval_corner" : edgeX || edgeY ? "radaraddon:naval_edge" : "radaraddon:naval_panel";
                if (x == 11 && y == 4) continue;
                add(s, x, y, 10, id, Direction.SOUTH, "array");
            }
        }
        int faceLast = s.cells.size() - 1;
        int core = add(s, 11, 4, 10, "radaraddon:naval_core", Direction.SOUTH, "array_core");
        int radar = add(s, 15, 2, 14, "radaraddon:airborne_radar", Direction.SOUTH, "airborne");
        s.actor(LessonActor.flyby("air", "air", "SPARROW", LessonHulls.aircraft(), 0.38f,
                -2f, 8.2f, 21.5f, 90f, 26f, 8.2f, 21.5f, 0.003f));

        s.cue(beat(0, "舰载固定相控阵：一块块拼出阵面，中间放雷达核心。", LessonStage.range(0, face - 1),
                "", -1, -1, 30f, 22f));
        s.cue(beat(130, "放下自动朝向你；贴着已有的块放会对齐吸边，潜行放就不继承。下一排要前后错开一格。",
                LessonStage.range(face, faceLast), "burst", face + 2, face + 2, 24f, 18f));
        s.cue(beat(260, "只有核心会扫描，面板、直边、切角是外壳。阵面拼大不加射程。",
                one(core), "burst", core, core, 30f, 20f));
        s.cue(beat(390, "空手右键任意一块：阵面设置。安装方位、倾角、面内旋转、三个微移、宽高。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("array", "core=1;on=1;patriot=0;yaw=0.000;w=1.0000;msg=;focus=-1", false));
        s.cue(click(beat(510, "角度 ±180°，微移 ±2 格，宽高 0.25～2。填好点完成。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("array", "focus=0;yaw=30.000", false), LessonArrayPainter.at("yaw")));
        s.cue(click(beat(630, "复制数值，到别的块上粘贴，一面墙一次对齐。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("array", "focus=-1;msg=array.radaraddon.copied", false), LessonArrayPainter.at("copy")));
        s.cue(click(beat(750, "核心才有状态键：已启用 / 已关闭。爱国者雷达是已展开 / 已收拢，展开后 2 秒才稳。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("array", "msg=;on=0", false), LessonArrayPainter.at("state")));
        s.cue(click(beat(880, "驱动它的是机载雷达控制台：同船 48 格内自动挑；别处的阵面在 ANT 页绑。",
                one(radar), "burst", radar, radar, 40f, 22f)
                .withGui("air_radar", "power;ant;mode=TWS;rng=8;hmd=0;slew=MAN;az=60;el=20", false),
                LessonAirRadarPainter.at("ant")));
        s.cue(click(beat(1010, "绑上就是前向 ±60° 的阵面雷达，STT 收到 ±8°。空格暂停，R 重播。",
                new int[0], "scan", core, -1, 40f, 22f)
                .withGui("air_radar", "bind;scan", false)
                .withActor("air"), LessonAirRadarPainter.at("set")));
        return s;
    }

    // ------------------------------------------------------------------ 重磅炸弹 · 机炮吊舱

    public static LessonSpec heavyBombs() {
        LessonSpec s = new LessonSpec("heavy_bombs", "重磅炸弹 · 机炮吊舱");
        s.yaw = 40f;
        s.pitch = 22f;
        s.zoom = 0.95f;
        LessonStage.ground(s);
        LessonGal2Ground.airframe(s, 12);
        int radar = add(s, 15, 4, 12, "radaraddon:airborne_radar", Direction.EAST, "airborne");
        int empty = add(s, 11, 2, 12, "radaraddon:rack", Direction.EAST, "rack_empty");
        int loaded = add(s, 11, 2, 12, "radaraddon:fab9000_rack", Direction.EAST, "rack_loaded");
        BlockState target = Blocks.STONE_BRICKS.defaultBlockState();
        int tgt = s.cells.size();
        for (int x = 19; x <= 22; x++) for (int z = 18; z <= 21; z++) put(s, x, 1, z, target, "target");
        int tgtLast = s.cells.size() - 1;
        s.actor(LessonActor.flyby("shot", "own", "FAB-9000", LessonHulls.tinyMissile(), 0.7f,
                11.5f, 1.6f, 12.5f, 45f, 20.5f, 1.2f, 19.5f, 0.012f));

        s.cue(beat(0, "重磅炸弹：FAB-3000、FAB-9000、GBU-57。一枚一组，在「重型航弹」创造栏。",
                LessonStage.range(0, radar), "", -1, -1, 40f, 22f));
        s.cue(beat(130, "机腹放一个空挂架，手拿炸弹右键，它就变成带弹的挂架。",
                one(empty), "burst", empty, empty, 30f, 12f));
        s.cue(beat(260, "装上了。任何红石信号都会投下，挂架变回空的。",
                one(loaded), "burst", loaded, loaded, 30f, 12f)
                .withGui("", "load", false));
        s.cue(beat(390, "飞的时候用头显：, / N 换挂架，FAB 显示 BOMB、GBU-57 显示 PEN，X 投弹。FAB 不制导，按 CCRP 算落点。",
                new int[0], "", -1, -1, 40f, 22f)
                .withGui("hud_scope", "mode=TWS;rng=8;ground=0;gs=160;key=hud_fire", false));
        s.cue(beat(520, "GBU-57 能制导：吊舱装定的 GPS 点或激光。钻进第一层方块后就不再修正。",
                new int[0], "", -1, -1, 40f, 22f)
                .withGui("hud_scope", "key=hud_eo", false));
        s.cue(beat(650, "投下。威力：FAB-3000 53、FAB-9000 77、GBU-57 64；GBU-57 是钻地弹。",
                LessonStage.range(tgt, tgtLast), "shot", loaded, -1, 56f, 26f)
                .withGui("", "fire", false));
        s.cue(beat(800, "轻型机炮吊舱：手拿机炮弹药箱右键装填，打空了才能再装，一次 100 发。",
                new int[0], "", -1, -1, 36f, 18f));
        s.cue(beat(930, "拿现代炮镜右键吊舱绑定，把炮镜放在地上再右键它进遥控画面，按住左键开火。要装 CBC 才有机炮弹。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 40f, 22f));
        return s;
    }
}
