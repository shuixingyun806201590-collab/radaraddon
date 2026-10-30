package com.yourname.radaraddon.client.lesson;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static com.yourname.radaraddon.client.lesson.LessonStage.add;
import static com.yourname.radaraddon.client.lesson.LessonStage.beat;
import static com.yourname.radaraddon.client.lesson.LessonStage.one;
import static com.yourname.radaraddon.client.lesson.LessonStage.put;

/**
 * GAL-2 思索：机载雷达（ANT/扫描/自动跟踪/光电头瞄）、光电吊舱、ECS-2 反导交战站、舰船 AI 核心。
 * 操作、数值、字样都按整合线源码（见任务卡 2026-10-29-gal2-tutorials 第 2 段）。必须顶层类。
 */
public final class LessonGal2Fleet {

    private LessonGal2Fleet() {}

    public static LessonSpec get(String key) {
        return switch (key) {
            case "air_radar", "airborne_scan" -> airRadar();
            case "eo_tgp", "tgp" -> eoPod();
            case "ecs2", "ecs_console" -> ecs();
            case "ship_ai", "ship_ai_core" -> shipAi();
            default -> null;
        };
    }

    private static LessonCue click(LessonCue c, float[] xy) {
        return c.withCursor(xy[0], xy[1], true);
    }

    // ------------------------------------------------------------------ 机载雷达

    public static LessonSpec airRadar() {
        LessonSpec s = new LessonSpec("air_radar", "机载雷达");
        s.yaw = 42f;
        s.pitch = 24f;
        s.zoom = 0.92f;
        LessonStage.sea(s);
        LessonStage.deck(s, 4, 7, 19, 17, 1);
        LessonGal2Ground.airframe(s, 12);
        int aesa = add(s, 17, 3, 12, "radaraddon:aesa_array", Direction.EAST, "aesa");
        int radar = add(s, 15, 4, 12, "radaraddon:airborne_radar", Direction.EAST, "airborne");
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.40f,
                21.2f, 1.15f, 4.4f, 210f));
        s.actor(LessonActor.flyby("air", "air", "SPARROW", LessonHulls.aircraft(), 0.38f,
                -2f, 7.2f, 20.5f, 90f, 26f, 7.2f, 20.5f, 0.003f));

        s.cue(beat(0, "战斗机座舱：机载雷达。飞机得是组装好的 VS 船，不然找不到同机的碟。",
                LessonStage.range(0, radar), "", -1, -1, 42f, 24f));
        s.cue(beat(130, "机头放有源相控阵，朝前，不要馈源。也可以用机械天线+馈源。",
                one(aesa), "burst", aesa, aesa, 30f, 20f));
        s.cue(beat(260, "座舱放机载雷达，朝机头。右键打开屏，同时上电。底栏从左：PWR、模式、2/4/8 km、ANT……",
                one(radar), "burst", radar, radar, 46f, 24f)
                .withGui("air_radar", "power;mode=TWS;rng=8;hmd=0;slew=MAN;az=60;el=20", false));
        s.cue(click(beat(400, "点 ANT：同机 96 格内的碟自动挑。也能在 ID 栏输编号，点 SHR 共享 / EXC 独占远程绑，最远 10 km。",
                new int[0], "", -1, -1, 46f, 24f)
                .withGui("air_radar", "ant", false), LessonAirRadarPainter.at("ant")));
        s.cue(click(beat(530, "SET 绑上，回到主显示。机载是机头前方的扇面，不是舰载那种转圈。",
                new int[0], "burst", aesa, aesa, 46f, 24f)
                .withGui("air_radar", "bind;scan", false)
                .withActor("hostile,air"), LessonAirRadarPainter.at("set")));
        s.cue(click(beat(660, "模式钮循环 TWS → SCR → STT → HMS。TWS 全扫 ±60°×±20°；SCR 是 ±20°×±10° 小框快扫。",
                new int[0], "", -1, -1, 46f, 24f)
                .withGui("air_radar", "mode=SCR;az=20;el=10", false), LessonAirRadarPainter.at("mode")));
        s.cue(click(beat(790, "点 PPI 上的回波或航迹行锁定。锁上后扫描框自己跟着目标（SLEW AUTO），波束丢 4.5 秒才断锁。",
                new int[0], "ping", -1, -1, 46f, 24f)
                .withGui("air_radar", "lock_air;mode=STT;slew=AUTO", false), LessonAirRadarPainter.at("ppi")));
        s.cue(click(beat(920, "底栏 HMD 打开头显。开了头显就不用开屏：F 锁、G 换模式、Y 换距离、[ ] 左右挪扫描。",
                new int[0], "", -1, -1, 46f, 24f)
                .withGui("air_radar", "hmd=1", false), LessonAirRadarPainter.at("hmd")));
        s.cue(beat(1050, "这是头显里的雷达框。按 Alt 出鼠标就能点这些钮。",
                new int[0], "", -1, -1, 40f, 18f)
                .withGui("hud_scope", "mode=STT;rng=8;ground=0;gs=180;key=hud_cue_lock", false));
        s.cue(beat(1180, "; 键开光电头瞄（同机要有光电吊舱）：准星变四角框 EO HMS。",
                new int[0], "", -1, -1, 40f, 18f)
                .withGui("hud_scope", "ha=1;eo=;key=hud_head_aim", false));
        s.cue(beat(1310, "框住 3～400 格内的非友方船，按 F：先闪 EO...，",
                new int[0], "", -1, -1, 40f, 18f)
                .withGui("hud_scope", "eo=acq;key=hud_cue_lock", false));
        s.cue(beat(1420, "变绿 EO LCK 带距离就锁上了。再按 F 解锁。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 40f, 18f)
                .withGui("hud_scope", "eo=lck;key=", false));
        return s;
    }

    // ------------------------------------------------------------------ 光电吊舱

    public static LessonSpec eoPod() {
        LessonSpec s = new LessonSpec("eo_tgp", "光电吊舱");
        s.yaw = 38f;
        s.pitch = 18f;
        s.zoom = 0.95f;
        LessonStage.sea(s);
        LessonStage.deck(s, 4, 7, 19, 17, 1);
        LessonGal2Ground.airframe(s, 12);
        int radar = add(s, 15, 4, 12, "radaraddon:airborne_radar", Direction.EAST, "airborne");
        int pod = add(s, 13, 2, 12, "radaraddon:electroopticalpod_2", Direction.EAST, "eo");
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.40f,
                21.2f, 1.15f, 4.4f, 210f));

        s.cue(beat(0, "光电吊舱 II 型。战斗机推荐这个，老的激光瞄准吊舱是遥控站。",
                LessonStage.range(0, radar), "", -1, -1, 38f, 18f).withActor("hostile"));
        s.cue(beat(130, "挂机腹，朝机头。离吊舱 12 格内右键进；同船 96 格内也行。别人在用时 Shift+右键接管（队友/同机组/OP）。",
                one(pod), "burst", pod, pod, 30f, 12f));
        s.cue(beat(270, "飞的时候按 T（或头显的 EO 钮）直接进吊舱，再按 T 或 ESC 出来。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("hud_scope", "eopod=1;mode=TWS;rng=8;ground=0;gs=170;key=hud_eo", false));
        s.cue(beat(400, "吊舱画面。左上：通道、视场、跟踪状态、激光码。底下两行是按键提示。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "ch=TV;zoom=0;trk=SRCH;laser=0;gps=0;rdy=0;wpn=NO WPN;key=", false));
        s.cue(beat(530, "滚轮换视场 WIDE → NAR3，右上小方块是当前档。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "zoom=2;key=txt:滚轮", false));
        s.cue(beat(660, "十字对准船按 F：虚线框收缩是在截获，",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "trk=ACQ;key=eo_track", false));
        s.cue(beat(770, "变成实角框 PT 就跟住了。斜距 5 km 内。对着空地按 F 是区域跟踪 AREA，G 解除。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "trk=PT;key=", false));
        s.cue(beat(900, "N 切 TV → 红外白热 → 红外黑热。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "ch=WHT;key=eo_channel", false));
        s.cue(beat(1020, "L 开激光，默认码 1688。激光制导弹追这个光斑。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "laser=1;key=eo_laser", false));
        s.cue(beat(1140, "M 把跟踪点存成 GPS 点，GPS 弹按它打。",
                new int[0], "", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "gps=1;key=eo_gps", false));
        s.cue(beat(1260, "1～9 或 Shift+滚轮选挂架，左键或空格发射。P 打开光电控制面板。空格暂停，R 重播。",
                new int[0], "ring", -1, -1, 38f, 18f)
                .withGui("eo_tgp", "rdy=1;wpn=激光制导炸弹 x2;key=eo_panel", false));
        return s;
    }

    // ------------------------------------------------------------------ ECS-2

    public static LessonSpec ecs() {
        LessonSpec s = new LessonSpec("ecs2", "ECS 反导交战站");
        s.yaw = 40f;
        s.pitch = 26f;
        s.zoom = 0.95f;
        LessonStage.sea(s);
        LessonStage.deck(s, 6, 7, 18, 17, 1);
        int ant = add(s, 9, 2, 10, "radaraddon:radar_antenna", Direction.UP, "antenna");
        add(s, 9, 3, 10, "radaraddon:radar_feed", Direction.DOWN, "feed");
        BlockState dish = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
        put(s, 8, 3, 10, dish, "dish");
        put(s, 10, 3, 10, dish, "dish");
        put(s, 9, 3, 9, dish, "dish");
        int antLast = put(s, 9, 3, 11, dish, "dish");
        int console = add(s, 11, 2, 14, "radaraddon:missile_warning", Direction.SOUTH, "ecs");
        int vls = s.cells.size();
        add(s, 15, 2, 10, "radaraddon:groundmissilelaunchertail", Direction.UP, "vls");
        add(s, 15, 3, 10, "radaraddon:groundmissilelaunchertail", Direction.UP, "vls");
        add(s, 15, 4, 10, "radaraddon:groundmissilelauncherhead", Direction.UP, "vls");
        int ciws = add(s, 16, 2, 15, "radaraddon:ciws", Direction.EAST, "ciws");
        s.actor(LessonActor.flyby("hostile", "surf", "ASM", LessonHulls.tinyMissile(), 0.6f,
                26f, 4.2f, 1f, 225f, 13f, 3.2f, 12f, 0.0035f));

        s.cue(beat(0, "舰载反导交战站 ECS。先看船上要有什么。", LessonStage.range(0, antLast), "", -1, -1, 40f, 26f));
        s.cue(beat(110, "雷达天线要带馈源。控制台放舰桥，右键打开。",
                one(console), "burst", console, console, 46f, 26f)
                .withGui("ecs", "page=0;mode=3;pw=0;bound=0;threat=0;card=0;armed=0;ciwsvs=0", false));
        s.cue(click(beat(240, "左下「电源」开机。没绑天线时状态行写：未绑定雷达天线。",
                new int[0], "", -1, -1, 46f, 26f)
                .withGui("ecs", "pw=1", false), LessonEcsPainter.at("power")));
        s.cue(click(beat(370, "天线页：附近已组装、带馈源的天线都列出来，标「推荐」。",
                new int[0], "", -1, -1, 46f, 26f)
                .withGui("ecs", "page=3", false), LessonEcsPainter.at("tab_antenna")));
        s.cue(click(beat(480, "点「一键绑定推荐」。也能输呼号点共享绑定 / 独占绑定。",
                new int[0], "burst", ant, ant, 46f, 26f)
                .withGui("ecs", "bound=1;bindhl=1", false), LessonEcsPainter.at("bind")));
        s.cue(click(beat(610, "武器页：控制台 3 区块内、同一条船的垂发、近防炮自动接入。垂发＝发射头下面接两节尾，装便携反导弹。",
                LessonStage.range(vls, ciws), "burst", vls + 2, vls + 2, 34f, 24f)
                .withGui("ecs", "page=2;armed=1;bindhl=0", false), LessonEcsPainter.at("tab_weapons")));
        s.cue(beat(740, "近防炮要 FE 电（待机 800、开火 9600 FE/t）和弹药：1 铁块 + 1 火药 = 32 发。",
                one(ciws), "burst", ciws, ciws, 34f, 24f));
        s.cue(click(beat(870, "回态势页。全自动：来袭进圈就按准则打。外层舰空、中层垂发 ≤400、内层近防 180。",
                new int[0], "", -1, -1, 50f, 24f)
                .withGui("ecs", "page=0;threat=1", false)
                .withActor("hostile"), LessonEcsPainter.at("tab_situation")));
        s.cue(click(beat(1000, "半自动：右边出推荐方案卡，点确认 / 改派 / 否决。近防炮默认始终自动。",
                new int[0], "", -1, -1, 50f, 24f)
                .withGui("ecs", "mode=2;card=1", false), LessonEcsPainter.at("mode_semi")));
        s.cue(click(beat(1130, "或者底栏「全部确认」。人在舱里按 \\ 也是全部确认。",
                new int[0], "", -1, -1, 50f, 24f)
                .withGui("ecs", "confirmhl=1;key=ecs_confirm", false), LessonEcsPainter.at("confirm")));
        s.cue(click(beat(1260, "准则页：预设、三层半径、每威胁弹数、射法……最后一项「近防打敌舰」管近防炮打不打敌方船体。",
                new int[0], "", -1, -1, 50f, 24f)
                .withGui("ecs", "page=1;key=;confirmhl=0;ciwsvs_hl=1", false), LessonEcsPainter.at("tab_doctrine")));
        s.cue(click(beat(1390, "点一下变「开」。观察模式只看不打；手动要选目标再点「交战所选」。空格暂停，R 重播。",
                new int[0], "", -1, -1, 50f, 24f)
                .withGui("ecs", "ciwsvs=1", false), LessonEcsPainter.at("ciwsvs")));
        return s;
    }

    // ------------------------------------------------------------------ 舰船 AI 核心

    public static LessonSpec shipAi() {
        LessonSpec s = new LessonSpec("ship_ai", "舰船 AI 核心");
        s.yaw = 44f;
        s.pitch = 26f;
        s.zoom = 0.95f;
        LessonStage.sea(s);
        LessonStage.deck(s, 7, 9, 17, 15, 1);
        int core = add(s, 11, 2, 12, "radaraddon:ship_ai_core", Direction.EAST, "core");
        int gun = s.cells.size();
        add(s, 14, 2, 12, "createbigcannons:cannon_mount", Direction.EAST, "gun");
        for (int x = 15; x <= 17; x++) add(s, x, 3, 12, "createbigcannons:cast_iron_cannon_barrel", Direction.EAST, "gun");
        int gunLast = s.cells.size() - 1;
        s.actor(LessonActor.parked("hostile", "surf", "GOLIATH", LessonHulls.hostileShip(), 0.40f,
                21.2f, 1.15f, 4.0f, 210f));

        s.cue(beat(0, "舰船 AI 核心：放在任何组装好的 VS 船上，箭头朝船头。谁放的谁是主人。",
                LessonStage.range(0, core), "burst", core, core, 44f, 26f));
        s.cue(beat(140, "放下就接管：绕放置点 400 米巡逻。火炮用船上真的 CBC 炮。",
                LessonStage.range(gun, gunLast), "burst", gun, gun, 40f, 22f));
        s.cue(beat(270, "右键核心。左边船况：AI 状态、航向航速、模式、目标、火炮 总/装填/瞄准、导弹、本船 IFF。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "flown=1;owner=1;on=1;order=0;roe=0;radius=400;unset=0;tgt=0;centre=1", false));
        s.cue(click(beat(400, "巡逻半径 −/+ 每次 100 米，100～5000。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "radius=500", false), LessonShipCorePainter.at("plus")));
        s.cue(click(beat(520, "命令：巡逻 / 跟随我 / 前往坐标 / 停泊。跟随我＝在你船后方约 260 米、侧面 220 米跟着。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "order=1", false), LessonShipCorePainter.at("follow")));
        s.cue(click(beat(650, "前往坐标：填 X / Z 点箭头，到点停下。停泊就原地停船。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "order=2", false), LessonShipCorePainter.at("arrow")));
        s.cue(click(beat(780, "交战规则：自由开火 / 只还击 / 禁止开火。只还击＝对方先开炮才打，优先打攻击者。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "roe=1", false), LessonShipCorePainter.at("roe1")));
        s.cue(beat(910, "有敌人就转炮。膛里没弹不打，射线上有友军停火。导弹是虚拟弹，慢慢回复。",
                new int[0], "ring", gun, gun, 52f, 18f)
                .withGui("ship_core", "tgt=1", false)
                .withActor("hostile"));
        s.cue(beat(1040, "敌我看 IFF：同码是友军、不同码是敌人。没设 IFF 的船默认不打，开「打无IFF」才打。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "unset=1", false));
        s.cue(beat(1170, "只有主人或 OP 能按；没主人的核心左下有「认领为我的核心」。AI 已启用/停用是总开关。空格暂停，R 重播。",
                new int[0], "", -1, -1, 44f, 26f)
                .withGui("ship_core", "owner=0;flown=6;tgt=0", false));
        return s;
    }
}
