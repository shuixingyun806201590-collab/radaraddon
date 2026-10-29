package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static com.yourname.radaraddon.client.lesson.LessonStage.add;
import static com.yourname.radaraddon.client.lesson.LessonStage.beat;
import static com.yourname.radaraddon.client.lesson.LessonStage.one;
import static com.yourname.radaraddon.client.lesson.LessonStage.put;

/**
 * GAL-2 思索：履带载具、起落架与刹车、航母弹射与阻拦索、模块化转台、巨炮/登机梯/调船、雷达操作台入门（PL-008 第一期）。
 * 操作、数值、字样都按整合线源码（见任务卡 2026-10-29-gal2-tutorials 第 2 段）。必须顶层类。
 */
public final class LessonGal2Ground {

    private LessonGal2Ground() {}

    public static LessonSpec get(String key) {
        return switch (key) {
            case "tracks", "track_vehicle" -> tracks();
            case "gear", "landing_gear" -> gear();
            case "carrier", "emals", "arresting" -> carrier();
            case "tel", "ordinance_tel" -> tel();
            case "naval_misc", "naval_gun", "ladder" -> navalMisc();
            case "radar_console", "console" -> radarConsole();
            default -> null;
        };
    }

    // ------------------------------------------------------------------ 履带

    public static LessonSpec tracks() {
        LessonSpec s = new LessonSpec("tracks", "履带载具");
        s.yaw = 36f;
        s.pitch = 28f;
        s.zoom = 0.92f;
        int g0 = LessonStage.ground(s);
        int g1 = s.cells.size() - 1;
        int left = s.cells.size();
        for (int x = 8; x <= 15; x++) add(s, x, 1, 8, "radaraddon:track_light", Direction.EAST, "track");
        int leftLast = s.cells.size() - 1;
        int right = s.cells.size();
        for (int x = 8; x <= 15; x++) add(s, x, 1, 16, "radaraddon:track_light", Direction.EAST, "track");
        int rightLast = s.cells.size() - 1;
        int drive = s.cells.size();
        add(s, 11, 1, 9, "create:shaft", Direction.NORTH, "shaft");
        add(s, 11, 1, 10, "create:creative_motor", Direction.NORTH, "motor");
        add(s, 11, 1, 15, "create:shaft", Direction.SOUTH, "shaft");
        add(s, 11, 1, 14, "create:creative_motor", Direction.SOUTH, "motor");
        int driveLast = s.cells.size() - 1;
        int hull = LessonStage.deck(s, 8, 9, 15, 15, 2, Blocks.GREEN_TERRACOTTA.defaultBlockState(),
                Blocks.MOSS_BLOCK.defaultBlockState());
        int seat = add(s, 12, 3, 12, "create:white_seat", Direction.EAST, "seat");
        int torch = put(s, 14, 2, 8, Blocks.REDSTONE_TORCH.defaultBlockState(), "redstone");
        int brake = put(s, 9, 1, 9, Blocks.REDSTONE_BLOCK.defaultBlockState(), "redstone");

        s.cue(beat(0, "一块履带方块就是一个负重轮。先看地面。", LessonStage.range(g0, g1), "", -1, -1, 36f, 28f));
        s.cue(beat(120, "朝车头方向连着放一排，同朝向同侧自动连成一条；两头自动变主动轮和诱导轮。",
                LessonStage.range(left, leftLast), "burst", left + 3, left + 3, 30f, 24f));
        s.cue(beat(240, "另一侧再放一排。点已有履带的前/后面会顺着加长，点侧面选左右侧。",
                LessonStage.range(right, rightLast), "burst", right + 3, right + 3, 52f, 24f));
        s.cue(beat(370, "动力只走内侧面：任一格接 Create 轴，整排一起转。转向只靠左右转速差，履带不打方向。",
                LessonStage.range(drive, driveLast), "burst", drive, drive, 40f, 34f));
        s.cue(beat(500, "车体盖上去、放座椅，组装成 VS 船。坐上去才有驾驶 HUD。",
                LessonStage.range(hull, seat), "burst", seat, seat, 42f, 26f));
        s.cue(beat(620, "左下 HUD：档位、转速条、车速、左右履带状态。现在空档 N。",
                new int[0], "", -1, -1, 42f, 24f)
                .withGui("track_hud", "seated=1;gear=N;eng=8;kmh=0;L=ok;R=ok;shift=;repair=;bar=", false));
        s.cue(beat(740, "自动档：前进 6 档、倒车 4 档，自己换。起步 D1。",
                new int[0], "", -1, -1, 42f, 24f)
                .withGui("track_hud", "gear=D1;eng=62;kmh=8", false));
        s.cue(beat(860, "换档那 0.25 秒只有半功率，箭头在闪。爬坡会降档并保持 2 秒。",
                new int[0], "", -1, -1, 42f, 24f)
                .withGui("track_hud", "gear=D3;shift=up;eng=84;kmh=26", false));
        s.cue(beat(990, "潜行+空手右键顶面以外的面：换功率重量比 5～60 hp/t，默认 20。",
                new int[0], "burst", left + 2, left + 2, 34f, 22f)
                .withGui("track_hud", "shift=;bar=radaraddon.wheel.power_set|20", false));
        s.cue(beat(1120, "液气悬挂没有界面：顶面接红石，越强升得越高。潜行空手右键/左键顶面调行程 ±25%。",
                one(torch), "burst", torch, torch, 22f, 30f)
                .withGui("track_hud", "bar=radaraddon.track.hydro.mode.up|6", false));
        s.cue(beat(1250, "内侧面接红石是刹车。停车时 HUD 车速归零。",
                one(brake), "burst", brake, brake, 40f, 34f)
                .withGui("track_hud", "gear=N;eng=10;kmh=0;bar=", false));
        s.cue(beat(1370, "只有穿甲和破甲伤履带。大口径一发就断；断了还开会把履带甩掉。",
                new int[0], "ring", left + 4, left + 4, 34f, 24f)
                .withGui("track_hud", "L=broken", false));
        s.cue(beat(1480, "L 履带脱落。这时只能下车修。",
                new int[0], "", -1, -1, 34f, 24f)
                .withGui("track_hud", "L=off", false));
        s.cue(beat(1590, "下车，手拿 Create 扳手，准星对着坏格按住右键。6 格内有甩掉的履带就接回去，8 秒。",
                new int[0], "burst", left + 4, left + 4, 30f, 22f)
                .withGui("track_hud", "seated=0;repair=relay:35", false));
        s.cue(beat(1700, "车要停稳（≤0.3 m/s）。松手进度留 30 秒；甩掉的不在了就现场拼接，16 秒。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("track_hud", "repair=relay:80", false));
        s.cue(beat(1810, "接好了。再坐上去 HUD 就回到「履带完好」。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 40f, 26f)
                .withGui("track_hud", "repair=;L=ok;bar=radaraddon.track.repair.relaid", false));
        return s;
    }

    // ------------------------------------------------------------------ 起落架

    /** 静态小飞机：机身 y=3 沿 +X，机头 x=17。返回第一格索引。 */
    static int airframe(LessonSpec s, int z) {
        int first = s.cells.size();
        BlockState body = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        BlockState wing = Blocks.GRAY_CONCRETE.defaultBlockState();
        for (int x = 6; x <= 16; x++) put(s, x, 3, z, body, "airframe");
        for (int dz = -4; dz <= 4; dz++) {
            if (dz == 0) continue;
            put(s, 11, 3, z + dz, wing, "airframe");
            put(s, 12, 3, z + dz, wing, "airframe");
        }
        put(s, 6, 4, z, wing, "airframe");
        put(s, 6, 5, z, wing, "airframe");
        put(s, 7, 3, z - 2, wing, "airframe");
        put(s, 7, 3, z + 2, wing, "airframe");
        return first;
    }

    public static LessonSpec gear() {
        LessonSpec s = new LessonSpec("gear", "起落架 · 刹车");
        s.yaw = 40f;
        s.pitch = 22f;
        s.zoom = 0.95f;
        int g0 = LessonStage.ground(s);
        int a0 = airframe(s, 12);
        int radar = add(s, 15, 4, 12, "radaraddon:airborne_radar", Direction.EAST, "airborne");
        int nose = s.cells.size();
        put(s, 16, 2, 12, Blocks.IRON_BARS.defaultBlockState(), "gear_nose");
        put(s, 16, 1, 12, Blocks.BLACK_CONCRETE.defaultBlockState(), "gear_nose");
        int main = s.cells.size();
        put(s, 11, 2, 10, Blocks.IRON_BARS.defaultBlockState(), "gear_main");
        put(s, 11, 1, 10, Blocks.BLACK_CONCRETE.defaultBlockState(), "gear_main");
        put(s, 11, 2, 14, Blocks.IRON_BARS.defaultBlockState(), "gear_main");
        put(s, 11, 1, 14, Blocks.BLACK_CONCRETE.defaultBlockState(), "gear_main");
        int mainLast = s.cells.size() - 1;

        s.cue(beat(0, "飞机自己没腿。今天装腿、踩刹车、收腿。", LessonStage.range(g0, radar), "", -1, -1, 40f, 22f));
        s.cue(beat(130, "起落架当最底层船体放，朝向＝你面朝的方向。前起往前收，主起往后收。（思索里是原版方块示意）",
                LessonStage.range(nose, mainLast), "burst", main, main, 34f, 18f));
        s.cue(beat(260, "红石：前面收起、后面刹车、左右面转向。空手右键支柱下半截加长、上半截缩短，0～3 格。",
                new int[0], "burst", nose, nose, 28f, 16f));
        s.cue(beat(390, "收放和刹车键都挂在机载雷达的头显上。先右键座舱里的机载雷达，底栏点 HMD。",
                one(radar), "burst", radar, radar, 44f, 24f)
                .withGui("air_radar", "power;mode=TWS;rng=8;hmd=0", false));
        float[] hmd = LessonAirRadarPainter.at("hmd");
        s.cue(beat(500, "HMD 灯亮，头显开了。", new int[0], "", -1, -1, 44f, 24f)
                .withGui("air_radar", "hmd=1", false)
                .withCursor(hmd[0], hmd[1], true));
        s.cue(beat(600, "头显雷达框下排右边：GR 是起落架，旁边是刹车钮。CTL 开着才显示字。",
                new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "gear=DN;brake=BRK;brk=0;ground=1;gs=0;mode=TWS;rng=8", false));
        s.cue(beat(730, "= 键：停机刹车，锁上显示 PRK。再按一次松开。",
                new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "brake=PRK;key=hud_park_brake;bar=radaraddon.gear.park_on", false));
        s.cue(beat(860, "` 键按住是轮刹，钮亮着。主起落架刹车；前轮不刹，只转向，最多 60°。",
                new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "brake=BRK;brk=1;gs=35;key=hud_brake;bar=", false));
        s.cue(beat(990, "还在地上就按 ' 收起落架？不收——机轮承重中，离地后才收。",
                new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "brk=0;gs=60;key=hud_gear;bar=radaraddon.gear.hud_wow", false));
        s.cue(beat(1120, "离地了。钮闪 ^，正在收。",
                new int[0], "", -1, -1, 56f, 12f)
                .withGui("hud_scope", "ground=0;gear=MU;gs=85;bar=", false));
        s.cue(beat(1230, "收好显示 UP。", new int[0], "", -1, -1, 56f, 12f)
                .withGui("hud_scope", "gear=UP;key=", false));
        s.cue(beat(1340, "落地前同一个键放下：闪 v，到位 DN。手柄状态不存盘，重进默认放下。空格暂停，R 重播。",
                new int[0], "ring", main, main, 40f, 20f)
                .withGui("hud_scope", "gear=MD;key=hud_gear;bar=radaraddon.gear.hud_down", false));
        s.cue(beat(1450, "", new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "gear=DN;ground=1;gs=20", false));
        return s;
    }

    // ------------------------------------------------------------------ 航母

    public static LessonSpec carrier() {
        LessonSpec s = new LessonSpec("carrier", "弹射 · 阻拦索");
        s.yaw = 30f;
        s.pitch = 30f;
        s.zoom = 0.86f;
        LessonStage.sea(s);
        LessonStage.deck(s, 1, 6, 23, 18, 1, Blocks.GRAY_CONCRETE.defaultBlockState(),
                Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        int track = s.cells.size();
        for (int x = 4; x <= 19; x++) add(s, x, 2, 9, "radaraddon:emals_track", Direction.EAST, "emals");
        int trackLast = s.cells.size() - 1;
        int console = add(s, 3, 2, 12, "radaraddon:emals_controller", Direction.EAST, "emals_ctl");
        int sheaveA = add(s, 16, 2, 7, "radaraddon:arrest_sheave", Direction.SOUTH, "sheave");
        int sheaveB = add(s, 16, 2, 17, "radaraddon:arrest_sheave", Direction.NORTH, "sheave");
        int lens = add(s, 9, 2, 17, "radaraddon:landing_lens", Direction.EAST, "lens");
        s.actor(LessonActor.flyby("launch", "own", "F-1", LessonHulls.lessonJet(), 0.36f,
                4.5f, 2.6f, 9.5f, 90f, 27f, 5.5f, 9.5f, 0.010f));
        s.actor(LessonActor.flyby("trap", "own", "F-2", LessonHulls.lessonJet(), 0.36f,
                -4f, 5.2f, 12.5f, 270f, 17.5f, 2.4f, 12.5f, 0.012f));

        s.cue(beat(0, "甲板上两件事：弹出去，钩回来。", LessonStage.range(0, track - 1), "", -1, -1, 30f, 30f));
        s.cue(beat(130, "电磁弹射轨道朝车头方向铺一条直线，一条就是一台。8～128 格，最后 3 格是梭车刹车区。",
                LessonStage.range(track, trackLast), "burst", track, track, 24f, 26f));
        s.cue(beat(260, "控制台放旁边。贴着轨道就自动用它；远一点就点「绑定轨道」，30 秒内空手右键轨道，512 米内。",
                one(console), "burst", console, console, 36f, 26f));
        float[] bind = LessonEmalsPainter.at("bind");
        s.cue(beat(390, "右键控制台。BIND 框写着绑的是哪条，STATUS 是轨道、状态、末速。",
                new int[0], "", -1, -1, 36f, 26f)
                .withGui("emals", "bind=adjacent;phase=ready;len=16;v=60;s=0;btn=bind", false)
                .withCursor(bind[0], bind[1], true));
        s.cue(beat(520, "绑上了：已绑定船上的轨道。右边 V-S 是末速剖面，竖线是梭车。",
                new int[0], "", -1, -1, 36f, 26f)
                .withGui("emals", "bind=ship;btn=", false));
        s.cue(beat(640, "飞机滑到起点：前轮离起点 1.5 米内、偏中线 1 米内、≤2 m/s。停 1 秒自动挂钩，或按 \\。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("hud_scope", "gear=DN;brake=BRK;ground=1;gs=1;cat=ZONE;catv=60;key=hud_catapult", false));
        s.cue(beat(760, "挂上了，弹射杆对正中，ALGN 在闪。", new int[0], "", -1, -1, 30f, 22f)
                .withGui("hud_scope", "cat=ALIGN;gs=0;key=", false));
        s.cue(beat(860, "LNCH 亮了再按 \\ 弹射。V60 钮换末速 40/50/60/70/80，UNH 脱钩。",
                new int[0], "", -1, -1, 30f, 22f)
                .withGui("hud_scope", "cat=HOOKED;key=hud_catapult", false));
        s.cue(beat(980, "出去了。超 5 g 或 20 MN 会拒绝弹射。控制台底排也能挂钩/弹射/脱钩/V−/V+，红石上升沿也能弹。",
                new int[0], "", -1, -1, 50f, 18f)
                .withGui("emals", "phase=stroke;s=70;btn=fire;key=", false)
                .withActor("launch"));
        s.cue(beat(1110, "阻拦索：两个滑轮座面对面，相距 8～64 格。空手右键换冲程 40/60/80/100 m，潜行右键上线/下线。",
                new int[]{sheaveA, sheaveB}, "burst", sheaveA, sheaveA, 46f, 30f)
                .withGui("emals", "phase=retract;s=0;btn=", false));
        s.cue(beat(1240, "尾钩放机腹下一格、朝机头。按 - 放下（红石也行），松开后自己收。",
                new int[0], "", -1, -1, 40f, 20f)
                .withGui("hud_scope", "cat=;ground=0;gs=70;hook=HOOK;hookon=1;key=hud_tailhook", false));
        s.cue(beat(1370, "≥10 m/s 才挂得住。钩上显示 TRAP；没钩上闪 BOLT，复飞再来。冲过头会断索，换索 20 秒。",
                new int[0], "", -1, -1, 62f, 20f)
                .withGui("hud_scope", "hook=TRAP;ground=1;gs=12;key=", false)
                .withActor("trap"));
        s.cue(beat(1500, "菲涅尔透镜要 7×3 的空地。空手右键调下滑角 3/3.5/4°；没有就绪的索时闪复飞灯。空格暂停，R 重播。",
                one(lens), "burst", lens, lens, 20f, 26f));
        return s;
    }

    // ------------------------------------------------------------------ 模块化转台

    public static LessonSpec tel() {
        LessonSpec s = new LessonSpec("tel", "模块化转台 · 炮手");
        s.yaw = 44f;
        s.pitch = 24f;
        s.zoom = 1.0f;
        LessonStage.sea(s);
        LessonStage.deck(s, 8, 8, 16, 16, 1);
        int tel1 = add(s, 12, 2, 12, "radaraddon:ordinance_tel", Direction.UP, "tel");
        int plat = LessonStage.deck(s, 11, 11, 13, 13, 3, Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        int wall = put(s, 12, 4, 12, Blocks.OAK_PLANKS.defaultBlockState(), "wall");
        int tel2 = add(s, 13, 4, 12, "radaraddon:ordinance_tel", Direction.EAST, "tel");
        int gun = s.cells.size();
        add(s, 14, 4, 12, "createbigcannons:cannon_mount", Direction.EAST, "gun");
        for (int x = 15; x <= 17; x++) add(s, x, 4, 12, "createbigcannons:cast_iron_cannon_barrel", Direction.EAST, "gun");
        int gunLast = s.cells.size() - 1;
        int seat = add(s, 11, 4, 11, "create:white_seat", Direction.EAST, "seat");

        s.cue(beat(0, "模块化转台：强力胶轴承。朝上放＝水平转，贴墙放＝俯仰转。",
                LessonStage.range(0, tel1), "burst", tel1, tel1, 44f, 24f));
        s.cue(beat(130, "前方放结构。空手短按右键：组装 / 拆开。", LessonStage.range(plat, wall), "burst", plat, plat, 40f, 22f));
        s.cue(beat(260, "二级：贴墙再放一个转台（或直接放 CBC 炮座），只连它自己朝向那一面。别用强力胶把它和一级粘一起。最多 5 级。",
                LessonStage.range(tel2, gunLast), "burst", tel2, tel2, 30f, 18f));
        s.cue(beat(400, "长按右键或潜行右键打开设定：目标角、转速 °/s、最小角、最大角，点「应用」。",
                new int[0], "", -1, -1, 44f, 24f)
                .withGui("tel", "axis=yaw;cur=0.0;tgt=0.0;spd=10.0;min=-180.0;max=180.0;asm=1;btn=;focus=", false));
        float[] tgt = LessonTelPainter.at("tgt");
        s.cue(beat(520, "目标角填 45。", new int[0], "", -1, -1, 44f, 24f)
                .withGui("tel", "focus=tgt;tgt=45.0", false)
                .withCursor(tgt[0], tgt[1], true));
        float[] apply = LessonTelPainter.at("apply");
        s.cue(beat(620, "应用。一级按转速慢慢转到 45°。", new int[0], "", -1, -1, 58f, 24f)
                .withGui("tel", "focus=;cur=45.0", false)
                .withCursor(apply[0], apply[1], true));
        float[] fire = LessonTelPainter.at("fire");
        s.cue(beat(740, "「开火」触发上面的炮。也能用 TAOV 视线火控、CC 或控制学来拧角度开火。",
                new int[0], "ring", gun, gun, 52f, 18f)
                .withGui("tel", "btn=fire", false)
                .withCursor(fire[0], fire[1], true));
        s.cue(beat(870, "炮手位：转台结构上的 Create 座椅，坐下自动接管。视线瞄准：左右转一级，上下转二级。",
                one(seat), "burst", seat, seat, 36f, 26f)
                .withGui("tel", "btn=;key=tel_gunner", false));
        s.cue(beat(1000, "按住左键每 4 tick 一发。O 键接管 / 释放。空格暂停，R 重播。",
                new int[0], "ring", gun, -1, 50f, 20f)
                .withGui("tel", "key=tel_gunner", false));
        return s;
    }

    // ------------------------------------------------------------------ 巨炮 / 登机梯 / 调船

    public static LessonSpec navalMisc() {
        LessonSpec s = new LessonSpec("naval_misc", "巨炮 · 登机梯 · 调船");
        s.yaw = 40f;
        s.pitch = 26f;
        s.zoom = 0.9f;
        LessonStage.sea(s);
        LessonStage.deck(s, 3, 6, 21, 18, 1);
        int gun = s.cells.size();
        add(s, 8, 2, 12, "createbigcannons:cannon_mount", Direction.EAST, "gun");
        add(s, 8, 3, 12, "radaraddon:naval_screw_breech", Direction.EAST, "gun");
        add(s, 9, 3, 12, "radaraddon:naval_built_up_chamber", Direction.EAST, "gun");
        for (int x = 10; x <= 14; x++) add(s, x, 3, 12, "radaraddon:naval_cannon_barrel", Direction.EAST, "gun");
        int gunLast = s.cells.size() - 1;
        int fc = add(s, 5, 2, 9, "radaraddon:naval_fire_computer", Direction.EAST, "nfc");
        int jet = s.cells.size();
        BlockState body = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        for (int x = 13; x <= 20; x++) put(s, x, 4, 16, body, "airframe");
        int ladder = s.cells.size();
        put(s, 15, 2, 14, Blocks.SPRUCE_STAIRS.defaultBlockState(), "ladder");
        put(s, 15, 3, 15, Blocks.SPRUCE_STAIRS.defaultBlockState(), "ladder");
        put(s, 15, 2, 13, Blocks.IRON_BARS.defaultBlockState(), "ladder");
        int ladderLast = s.cells.size() - 1;
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.36f,
                21.5f, 1.15f, 3.5f, 210f));

        s.cue(beat(0, "三件小事：巨炮、登机梯、把船叫过来。", LessonStage.range(0, gun - 1), "", -1, -1, 40f, 26f));
        s.cue(beat(130, "巨炮：炮座上接巨炮螺闩、叠层药室、身管。身管截面 3×3，周围一圈要空，不然报「被占用」。",
                LessonStage.range(gun, gunLast), "burst", gun + 3, gun + 3, 34f, 22f));
        s.cue(beat(270, "老档造的巨炮会退成 1 格碰撞的兼容模式：清出空间，重新拆装炮座就好。",
                new int[0], "ring", gun, gun, 34f, 22f));
        s.cue(beat(400, "弹：高爆、穿甲榴弹、穿甲实心弹、核炮弹，配巨炮药包。射击计算机 +SHIP / +GPS / DES / FIRE 算弹道。",
                one(fc), "burst", fc, fc, 46f, 26f).withActor("hostile"));
        s.cue(beat(540, "战斗机登机梯是物品：对着方块用，朝你看的方向放。1～3 格高。（思索里是原版方块示意）",
                LessonStage.range(jet, ladderLast), "burst", ladder, ladder, 30f, 20f));
        s.cue(beat(680, "右键梯子：够得着舱门自动对齐，够不着升半格；潜行右键降 1/4 格。右键底盘推着走，再右键梯子松手。",
                new int[0], "burst", ladder + 1, ladder + 1, 30f, 20f));
        s.cue(beat(820, "潜行右键底盘收回成物品。打它不会坏。它不跟着 VS 船走。",
                new int[0], "", -1, -1, 30f, 20f));
        s.cue(beat(960, "/vote shiptp 船名：把这个名字的船传到你头顶 20 格。重名取最近的，船坞区不行，冷却 2 分钟。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 50f, 30f).withActor("hostile"));
        return s;
    }

    // ------------------------------------------------------------------ 雷达操作台（PL-008 第一期，TK-007 §4.4/§5/§17）

    public static LessonSpec radarConsole() {
        LessonSpec s = new LessonSpec("radar_console", "雷达操作台入门");
        s.yaw = 200f;
        s.pitch = 26f;
        s.zoom = 1.0f;
        LessonStage.ground(s);
        int core = add(s, 16, 1, 12, "radaraddon:console_core", Direction.NORTH, "console_core");
        int ant = add(s, 7, 1, 6, "radaraddon:radar_antenna", Direction.UP, "antenna");
        add(s, 7, 2, 6, "radaraddon:radar_feed", Direction.DOWN, "feed");
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        put(s, 6, 2, 6, dish, "dish");
        put(s, 8, 2, 6, dish, "dish");
        put(s, 7, 2, 5, dish, "dish");
        int antLast = put(s, 7, 2, 7, dish, "dish");
        // search_operator 模板，核心朝北作图：框架 (-1..-4,0,0)、台面 (-1..-4,0,-1)、竖板 (-1..-4,1,0)、椅子 (-2/-3,0,-2)
        int tpl = s.cells.size();
        for (int dx = -1; dx >= -4; dx--) add(s, 16 + dx, 1, 12, "radaraddon:console_frame", null, "console");
        for (int dx = -1; dx >= -4; dx--) add(s, 16 + dx, 1, 11, "radaraddon:console_panel_desk", Direction.UP, "console");
        for (int dx = -1; dx >= -4; dx--) add(s, 16 + dx, 2, 12, "radaraddon:console_panel_wall", Direction.NORTH, "console");
        int seatA = add(s, 14, 1, 10, "radaraddon:console_seat", Direction.SOUTH, "seat");
        add(s, 13, 1, 10, "radaraddon:console_seat", Direction.SOUTH, "seat");
        int tplLast = s.cells.size() - 1;
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.40f,
                3.5f, 1.15f, 20.5f, 30f));

        s.cue(beat(0, "雷达操作台：核心 + 面板 + 部件 + 线缆，自己拼的雷达站。第一期只限创造模式。",
                LessonStage.range(0, core), "burst", core, core, 200f, 26f));
        s.cue(beat(130, "空地放核心，面朝自己。附近要有带馈源的搜索天线：就近自动绑，或核心右键开天线页绑。",
                LessonStage.range(ant, antLast), "burst", ant, ant, 220f, 30f));
        s.cue(beat(260, "拿「操作台说明书」右键核心。模板选「搜索员席」，下面四行是摆法。",
                new int[0], "", -1, -1, 200f, 26f)
                .withGui("console_manual", "core=1;creative=1;btn=", false));
        float[] place = LessonConsoleManualPainter.at("place");
        s.cue(beat(390, "点「摆放模板」。",
                new int[0], "", -1, -1, 200f, 26f)
                .withGui("console_manual", "btn=place", false)
                .withCursor(place[0], place[1], true));
        s.cue(beat(480, "核心左侧 4 列：下排框架、前排台面、上排竖板，台前 2 把椅子；40 个部件、32 条线一次接好。有一格被占就整台不摆。",
                LessonStage.range(tpl, tplLast), "burst", tpl, tpl, 200f, 30f)
                .withGui("console_seat", "pwr=1;tx=1;tws=0;warm=0;ok=0;range=2;ctr=0;half=45;hot=;key=;bar=console.msg.built|14|40|32|0", false));
        s.cue(beat(620, "右键椅子坐下：视角锁向面板，鼠标只移准星。Z 贴近，Shift 离席。PWR、TX 拨杆模板里已经是开。",
                one(seatA), "burst", seatA, seatA, 200f, 22f)
                .withGui("console_seat", "warm=1;bar=;key=txt:Z", false));
        s.cue(beat(740, "预热 3 秒，PWR OK、TX ON 亮，琥珀 PPI 出扫描线和回波。",
                new int[0], "", -1, -1, 200f, 22f)
                .withGui("console_seat", "warm=0;ok=1;key=", false)
                .withActor("hostile"));
        s.cue(beat(870, "准星点部件就是操作：拨杆点一下翻转，旋钮滚轮换档。RANGE 6 档：75 / 500 / 1500 / 3500 / 5000 / 9000 米。",
                new int[0], "", -1, -1, 200f, 22f)
                .withGui("console_seat", "range=4;hot=RANGE;key=txt:滚轮", false));
        s.cue(beat(1000, "扳 TWS 变扇扫；SECTOR 手轮转扇区中心，WIDTH 手轮改半角。手轮右键按住左右拖。",
                new int[0], "", -1, -1, 200f, 22f)
                .withGui("console_seat", "tws=1;ctr=60;half=30;hot=SECTOR;key=", false));
        s.cue(beat(1130, "PWR 拨下去就关机，TX 拨下去是开机不辐射。不接线什么都不会发生——模板替你接好了。",
                new int[0], "", -1, -1, 200f, 22f)
                .withGui("console_seat", "hot=TX", false));
        float[] repair = LessonConsoleManualPainter.at("repair");
        s.cue(beat(1260, "台子被炸了：说明书「修复」按核心快照补回面板、部件、线、椅子，不覆盖别的方块。",
                new int[0], "ring", core, core, 200f, 26f)
                .withGui("console_manual", "btn=repair", false)
                .withCursor(repair[0], repair[1], true));
        float[] save = LessonConsoleManualPainter.at("save");
        s.cue(beat(1390, "故意改小了台子就点「设为完好」。「只接线」是台子自己搭好了、按模板补线。",
                new int[0], "", -1, -1, 200f, 26f)
                .withGui("console_manual", "btn=save", false)
                .withCursor(save[0], save[1], true));
        s.cue(beat(1520, "「操作台布局记录」右键核心存整台，到别处右键地面一键摆出。拆核心时线和布局跟着核心物品走。空格暂停，R 重播。",
                new int[0], "", -1, -1, 200f, 26f)
                .withGui("console_manual", "btn=", false));
        return s;
    }
}
