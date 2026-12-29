package com.yourname.radaraddon.company.tech;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.yourname.radaraddon.company.tech.TechCatalog.QuestKind.NONE;
import static com.yourname.radaraddon.company.tech.TechCatalog.cost;
import static com.yourname.radaraddon.company.tech.TechCatalog.node;
import static com.yourname.radaraddon.company.tech.TechCatalog.recipe;

/** CHANNEL 07. Each bundle has one representative recipe and any number of additional factory products.
 * Recipe IDs are stable so orders started with the old catalogue still produce the same items. */
final class TechCatalogSeed {
    private TechCatalogSeed() {}

    // Only original recipes inherit research from a retired technology. Never grant a whole
    // new bundle (e.g. SM-6) just because the old save had a cheaper individual product.
    private static final Map<String, String> PREVIOUS_TECH = new HashMap<>();
    private static final Map<String, String> CREDIT_TARGET = new java.util.LinkedHashMap<>();

    static String previousTech(String recipeId) {
        return PREVIOUS_TECH.get(recipeId);
    }

    static Map<String, String> creditTargets() {
        return java.util.Collections.unmodifiableMap(CREDIT_TARGET);
    }

    // Removed outputs are still owed to players who queued them before the upgrade.
    static int retiredOrderCount(String recipeId) {
        return "ind_rail".equals(recipeId) || "eng_signal".equals(recipeId) ? 6 : 1;
    }

    static String retiredOrderOutput(String recipeId) {
        if (recipeId == null) return null;
        return switch (recipeId) {
            case "ind_store" -> "minecraft:barrel";
            case "eng_storage" -> "minecraft:chest";
            case "eng_survey" -> "minecraft:compass";
            case "ind_feed" -> "minecraft:hopper";
            case "eng_casting" -> "minecraft:blast_furnace";
            case "eng_cutting" -> "minecraft:stonecutter";
            case "eng_cart" -> "minecraft:minecart";
            case "eng_mapping" -> "minecraft:cartography_table";
            case "ind_rail" -> "minecraft:powered_rail";
            case "eng_signal" -> "minecraft:detector_rail";
            case "eng_transfer" -> "minecraft:hopper_minecart";
            case "eng_switch" -> "minecraft:piston";
            case "eng_sort" -> "minecraft:comparator";
            case "eng_relay" -> "minecraft:repeater";
            case "ind_sensor" -> "minecraft:observer";
            case "ind_cart" -> "minecraft:chest_minecart";
            // Dynamic registrations still exist in KgBombRegistry / QuadRegistry in this build.
            // Only orders paid for before these products left the factory may resolve them.
            case "dev_rack_4" -> "radaraddon:kg240_bomb";
            case "dev_rack_5" -> "radaraddon:kg540_bomb";
            case "dev_rack_6" -> "radaraddon:kg870_bomb";
            case "dev_payload_0" -> "radaraddon:fire250_bomb";
            case "dev_payload_1" -> "radaraddon:fire500_bomb";
            case "dev_payload_2" -> "radaraddon:fire1000_bomb";
            case "dev_payload_3" -> "radaraddon:cluster250_bomb";
            case "dev_payload_4" -> "radaraddon:cluster500_bomb";
            case "dev_payload_5" -> "radaraddon:cluster1000_bomb";
            case "dev_quad_0" -> "radaraddon:quad_modular_charge";
            case "dev_quad_1" -> "radaraddon:quad_modular_cluster";
            case "dev_quad_2" -> "radaraddon:quad_modular_engine";
            case "dev_quad_4" -> "radaraddon:quad_modular_fuel";
            case "dev_quad_5" -> "radaraddon:quad_modular_gps";
            case "dev_quad_6" -> "radaraddon:quad_modular_he";
            case "dev_ship_1" -> "radaraddon:steering_gear";
            case "dev_ship_2" -> "radaraddon:engine_telegraph";
            case "torp_he" -> "radaraddon:highexplosivetorpedoitem";
            case "torp_guide" -> "radaraddon:highexplosiveguidedtorpedoitem";
            case "torp_he_blk" -> "radaraddon:highexplosivetorpedoblock";
            case "torp_gd_blk" -> "radaraddon:highexplosiveguidedtorpedoblock";
            default -> null;
        };
    }

    static void install() {
        // Only the sight moved to the starter pack. Keep unfinished dev_rack funding on the heavy racks.
        CREDIT_TARGET.put("dev_rack", "bmb_med");
        firstEra();
        secondEra();
        thirdEra();
        finalEra();
        armyLogistics();
        HeavyRecipes.install();
        // Keep partially paid industry research from pre-bundle worlds, without the vanilla recipes.
        CREDIT_TARGET.putIfAbsent("eng_storage", "ind_build");
        CREDIT_TARGET.putIfAbsent("eng_survey", "ind_build");
        CREDIT_TARGET.putIfAbsent("eng_casting", "ind_tools");
        CREDIT_TARGET.putIfAbsent("eng_cutting", "ind_tools");
        CREDIT_TARGET.putIfAbsent("eng_cart", "ind_tools");
        CREDIT_TARGET.putIfAbsent("eng_mapping", "ind_tools");
        CREDIT_TARGET.putIfAbsent("eng_signal", "ind_freight");
        CREDIT_TARGET.putIfAbsent("eng_transfer", "ind_freight");
        CREDIT_TARGET.putIfAbsent("eng_switch", "ind_freight");
        CREDIT_TARGET.putIfAbsent("eng_sort", "ind_freight");
        CREDIT_TARGET.putIfAbsent("eng_relay", "ind_freight");
    }

    private static void armyLogistics() {
        // dev_radio is the retired ID. Both radios now belong to dev_wheel.
        n("army_fob_base", "基础后勤包", "army_logistics", List.of("dev_wheel"), 450, 10, 5,
                "fob_core", "radaraddon:fob_core", "解锁一体出货终端、军营核心、机场控制端、前线 FOB 和 CBC 机炮弹，可编制步兵班、卡车和步兵战车。", 2, 15);
        n("army_armor_heli", "装甲与陆航包", "army_logistics", List.of("army_fob_base"), 1000, 22, 18,
                "", "radaraddon:heli_rotor", "主战坦克、基础运输直升机，以及搭载机炮或火箭弹的武装直升机。", 6, 15);
        // bmb_jdam includes KH-38MT / Spike and already requires laser and IR via msl_sarh → msl_ir.
        n("army_adv_air", "精锐制导与航空包", "army_logistics", List.of("army_armor_heli", "bmb_jdam"), 2400, 55, 40,
                "", "radaraddon:kh38mt", "航母机场、激光与红外及电视制导陆航编制、固定翼战机与大型运输机。", 10, 15);
    }

    private static void firstEra() {
        n("ind_build", "基础工业与仓储", "industry", List.of(), 200, 4, 2,
                "", "radaraddon:industrial_materials", "工业建材和燃料补给开局即可生产。研究后可继续研发轮履底盘和陆军后勤。", 0, 0);

        n("radar_search", "基础防空感知套件", "radar", List.of(), 350, 8, 3,
                "search_radar", "radaraddon:search_radar", "搜索雷达、跟踪雷达、天线、馈源、传感器屏和 HUD 墙屏。", 0, 3);
        r("search_radar", "搜索雷达", "radar_search", 4, "radaraddon:search_radar", 1, 40);
        r("tracking_radar", "跟踪雷达", "radar_search", 6, "radaraddon:tracking_radar", 1, 50);
        r("radar_antenna", "雷达天线", "radar_search", 4, "radaraddon:radar_antenna", 1, 40, "radar_ant");
        r("radar_feed", "雷达馈源", "radar_search", 4, "radaraddon:radar_feed", 1, 40, "radar_feed");
        r("radar_hud", "传感器屏", "radar_search", 4, "radaraddon:sensor_display", 1, 40, "radar_disp");
        r("radar_hmd", "HUD 墙屏", "radar_search", 4, "radaraddon:hud_display", 1, 40, "radar_disp");

        n("msl_pads", "单兵防空与烟幕包", "radar", List.of(), 450, 10, 5,
                "pads_launcher", "radaraddon:portableantiairmissilelauncher", "便携式防空导弹、反导弹及烟幕发射器与弹药。", 1, 3);
        r("pads_launcher", "单兵防空发射器", "msl_pads", 4, "radaraddon:portableantiairmissilelauncher", 1, 40);
        r("pads_1", "便携防空弹", "msl_pads", 2, "radaraddon:portableantiairmissile", 1, 30);
        r("pads_2", "便携防空 II", "msl_pads", 2, "radaraddon:portableantiairmissile_2", 1, 30);
        r("pads_sam", "便携反导弹", "msl_pads", 2, "radaraddon:portableantimissilemissile", 1, 30);
        r("ecm_smk_lnch", "烟幕发射器", "msl_pads", 2, "radaraddon:smokelaunchersanxing", 1, 30, "ecm_smoke");
        r("ecm_smk_mix", "复合烟幕器", "msl_pads", 4, "radaraddon:multiplesmokelauncherfuhe", 1, 40, "ecm_smoke");
        r("ecm_smk_shs", "沙色烟幕器", "msl_pads", 4, "radaraddon:multiplesmokelauncherfuheshase", 1, 40, "ecm_smoke");
        r("ecm_smk_ammo", "烟幕弹", "msl_pads", 1, "radaraddon:smokelauncherammo", 8, 20, "ecm_smoke");

        n("radar_airborne", "战机驾驶与航电核心包", "aviation", List.of(), 350, 8, 3,
                "dev_scan_0", "radaraddon:sapfir_23", "战斗机座椅、机载雷达、机载火控及 Lv.1 蓝宝石机头雷达。", 0, 6);
        r("dev_scan_0", "Lv.1 蓝宝石 Sapfir-23", "radar_airborne", 6, "radaraddon:sapfir_23", 1, 50, "dev_scan");
        r("airborne_radar", "机载雷达", "radar_airborne", 6, "radaraddon:airborne_radar", 1, 50);
        r("airborne_fcr", "机载火控", "radar_airborne", 8, "radaraddon:airborne_fcr", 1, 60, "radar_fcr");
        r("seatblock", "战斗机座椅", "radar_airborne", 6, "radaraddon:seatblock", 1, 50);

        n("msl_ir", "初级航空挂载包", "aviation", List.of("radar_airborne"), 450, 10, 5,
                "ir_aam", "radaraddon:closemissile_1", "小型和通用航弹、诺顿投弹瞄准器、近距红外空空弹、航空火箭弹和挂架。", 1, 6);
        r("ir_aam", "近距红外弹", "msl_ir", 2, "radaraddon:closemissile_1", 1, 30);
        r("ir_rack", "近距挂架", "msl_ir", 2, "radaraddon:close_missile_1rack", 1, 30);
        r("empty_rack", "空挂架", "msl_ir", 1, "radaraddon:rack", 1, 20);
        r("rkt_ammo", "火箭弹", "msl_ir", 1, "radaraddon:rockets", 4, 20, "msl_rkt");
        r("rkt_pod", "火箭巢", "msl_ir", 2, "radaraddon:rocketpod", 1, 30, "msl_rkt");
        r("rkt_mpod", "中型火箭巢", "msl_ir", 4, "radaraddon:mediumrocketpod", 1, 40, "msl_rkt");
        r("rkt_rack", "火箭挂架", "msl_ir", 2, "radaraddon:rocket_rack", 1, 30, "msl_rkt");
        r("bmb_small", "小航弹", "msl_ir", 1, "radaraddon:littlebombitem", 2, 20, "bmb_small");
        r("bmb_he", "航弹", "msl_ir", 2, "radaraddon:bombitem", 1, 30, "bmb_he");
        r("bmb_he_rack", "航弹挂架", "msl_ir", 2, "radaraddon:bombrack", 1, 30, "bmb_he");
        r("bmb_he_mix", "混装航弹架", "msl_ir", 2, "radaraddon:mixedbombrack", 1, 30, "bmb_he");
        r("dev_rack_0", "诺顿投弹瞄准器", "msl_ir", 4, "radaraddon:norden_bombsight", 1, 40, "dev_rack");

        n("n001", "Lv.2 倒卡机头雷达", "aviation", List.of("radar_airborne"), 600, 14, 6,
                "dev_scan_1", "radaraddon:n001", "替换基础机头雷达的可选方案。", 2, 6);
        r("dev_scan_1", "Lv.2 倒卡 N001", "n001", 8, "radaraddon:n001", 1, 60, "dev_scan");

        n("radar_sonar", "基础舰控、水雷与防雷包", "naval", List.of(), 350, 8, 3,
                "radar_sonar", "radaraddon:sonar", "声纳、舱底泵、潜艇深控、悬停、触发式水雷与投放轨道、鱼雷防护网。", 0, 9);
        r("radar_sonar", "声纳", "radar_sonar", 8, "radaraddon:sonar", 1, 60);
        r("dev_ship_0", "舱底泵", "radar_sonar", 4, "radaraddon:airc_pump", 1, 40, "dev_ship");
        r("dev_ship_3", "潜艇深度控制器", "radar_sonar", 4, "radaraddon:submersible_controller", 1, 40, "dev_ship");
        r("dev_ship_4", "悬停转向器", "radar_sonar", 4, "radaraddon:hover_yaw", 1, 40, "dev_ship");
        r("dev_marine_2", "触发式水雷", "radar_sonar", 4, "radaraddon:ww2_contact_mine", 1, 40, "dev_marine");
        r("mine_rail_release", "水雷投放端", "radar_sonar", 4, "radaraddon:mine_rail_release", 1, 40);
        r("mine_rail_extension", "水雷轨道延长段", "radar_sonar", 4, "radaraddon:mine_rail_extension", 1, 40);
        r("mine_rail_rear", "水雷轨道尾端", "radar_sonar", 4, "radaraddon:mine_rail_rear", 1, 40);
        r("torpedo_net", "鱼雷防护网", "radar_sonar", 4, "radaraddon:torpedo_net", 1, 40);

        n("dev_naval_1", "初级海战火力包", "naval", List.of("radar_sonar"), 450, 10, 5,
                "dev_naval_9", "radaraddon:p15_termit", "冥河反舰、海麻雀舰空及巨炮身管、药室、螺闩与基础炮弹。", 1, 9);
        r("dev_naval_9", "重型反舰飞弹", "dev_naval_1", 16, "radaraddon:p15_termit", 1, 75, "dev_naval");
        r("dev_naval_1", "重型反舰飞弹轨架", "dev_naval_1", 2, "radaraddon:p15_rack", 1, 30, "dev_naval");
        r("dev_naval_2", "重型反舰飞弹箱式发射器", "dev_naval_1", 12, "radaraddon:p15_launcher", 1, 60, "dev_naval");
        r("dev_naval_7", "海麻雀四联装发射箱", "dev_naval_1", 12, "radaraddon:sea_sparrow_quad", 1, 60, "dev_naval");
        r("dev_naval_11", "中型反导导弹（海麻雀）", "dev_naval_1", 8, "radaraddon:rim7_sea_sparrow", 1, 60, "dev_naval");
        r("naval_cannon_barrel", "巨炮身管", "dev_naval_1", 8, "radaraddon:naval_cannon_barrel", 1, 60);
        r("naval_built_up_barrel", "巨炮叠层身管", "dev_naval_1", 12, "radaraddon:naval_built_up_barrel", 1, 60);
        r("naval_built_up_chamber", "巨炮叠层药室", "dev_naval_1", 12, "radaraddon:naval_built_up_chamber", 1, 60);
        r("naval_screw_breech", "巨炮螺闩", "dev_naval_1", 8, "radaraddon:naval_screw_breech", 1, 60);
        r("naval_ap_shell", "巨炮穿甲榴弹", "dev_naval_1", 4, "radaraddon:naval_ap_shell", 1, 40);
        r("naval_he_shell", "巨炮高爆弹", "dev_naval_1", 4, "radaraddon:naval_he_shell", 1, 40);
        r("naval_ap_shot", "巨炮穿甲实心弹", "dev_naval_1", 2, "radaraddon:naval_ap_shot", 1, 30);
        r("naval_powder_charge", "巨炮药包", "dev_naval_1", 1, "radaraddon:naval_powder_charge", 1, 20);

        n("dev_wheel", "轮履底盘、乘员与野外支援包", "ground", List.of("ind_build"), 350, 8, 3,
                "dev_wheel_0", "radaraddon:standard_wheel", "主起落架、前起落架、轮胎、轻重履带、野外通信、伞具与梯绳、乘员座、炮长椅、炮塔组件和潜望镜。部分乘员与炮塔功能仍在完善。", 0, 12);
        r("dev_wheel_0", "标准车轮", "dev_wheel", 4, "radaraddon:standard_wheel", 1, 40);
        r("dev_radio_0", "战术电台", "dev_wheel", 4, "radaraddon:tactical_radio", 1, 40, "dev_radio");
        r("dev_radio_1", "背负电台（放置）", "dev_wheel", 4, "radaraddon:backpack_radio", 1, 40, "dev_radio");
        r("dev_rescue_0", "降落伞包", "dev_wheel", 1, "radaraddon:parachute", 1, 20, "dev_rescue");
        r("dev_rescue_1", "滑翔伞", "dev_wheel", 2, "radaraddon:paraglider", 1, 30, "dev_rescue");
        r("dev_rescue_2", "战斗机登机梯", "dev_wheel", 1, "radaraddon:boarding_ladder", 1, 20, "dev_rescue");
        r("dev_rescue_3", "绳降挂架", "dev_wheel", 2, "radaraddon:rappel_anchor", 1, 30, "dev_rescue");
        r("dev_wheel_1", "小型汽车轮胎", "dev_wheel", 2, "radaraddon:car_tire_small", 1, 30);
        r("dev_wheel_2", "中型汽车轮胎", "dev_wheel", 2, "radaraddon:car_tire_medium", 1, 30);
        r("dev_wheel_3", "大型汽车轮胎", "dev_wheel", 6, "radaraddon:car_tire_large", 1, 50);
        r("dev_landing_1", "主起落架", "dev_wheel", 6, "radaraddon:landing_gear_main", 1, 50, "dev_landing");
        r("dev_landing_3", "前起落架", "dev_wheel", 4, "radaraddon:landing_gear_nose", 1, 40, "dev_landing");
        r("dev_track_0", "大诱导轮", "dev_wheel", 4, "radaraddon:track_big_idler", 1, 40, "dev_track");
        r("dev_track_1", "大主动轮", "dev_wheel", 4, "radaraddon:track_big_sprocket", 1, 40, "dev_track");
        r("dev_track_2", "重型履带", "dev_wheel", 4, "radaraddon:track_heavy", 1, 40, "dev_track");
        r("dev_track_3", "重型克里斯蒂悬挂履带", "dev_wheel", 4, "radaraddon:track_heavy_christie", 1, 40, "dev_track");
        r("dev_track_4", "重型交错负重轮履带", "dev_wheel", 4, "radaraddon:track_heavy_interleave", 1, 40, "dev_track");
        r("dev_track_5", "大号交错负重轮履带", "dev_wheel", 4, "radaraddon:track_heavy_interleave_big", 1, 40, "dev_track");
        r("dev_track_6", "重型 VVSS 履带", "dev_wheel", 4, "radaraddon:track_heavy_vvss", 1, 40, "dev_track");
        r("dev_track_7", "大号重型 VVSS 履带", "dev_wheel", 4, "radaraddon:track_heavy_vvss_big", 1, 40, "dev_track");
        r("dev_track_8", "轻型履带", "dev_wheel", 4, "radaraddon:track_light", 1, 40, "dev_track");
        r("dev_track_9", "轻型克里斯蒂悬挂履带", "dev_wheel", 4, "radaraddon:track_light_christie", 1, 40, "dev_track");
        r("crew_seat_driver", "驾驶员座", "dev_wheel", 2, "radaraddon:crew_seat_driver", 1, 30);
        r("crew_seat_gunner", "炮手座", "dev_wheel", 2, "radaraddon:crew_seat_gunner", 1, 30);
        r("crew_seat_commander", "车长座", "dev_wheel", 2, "radaraddon:crew_seat_commander", 1, 30);
        r("gunner_seat", "炮长椅", "dev_wheel", 2, "radaraddon:gunner_seat", 1, 30);
        r("turret_ring", "炮塔座圈", "dev_wheel", 4, "radaraddon:turret_ring", 1, 40);
        r("turret_elevation", "炮塔高低机", "dev_wheel", 4, "radaraddon:turret_elevation", 1, 40);
        r("turret_trunnion", "炮耳轴", "dev_wheel", 4, "radaraddon:turret_trunnion", 1, 40);
        r("tankperiscope_1", "坦克潜望镜 I", "dev_wheel", 4, "radaraddon:tankperiscope_1", 1, 40);
        r("tankperiscope_2", "坦克潜望镜 II", "dev_wheel", 4, "radaraddon:tankperiscope_2", 1, 40);
        r("tankperiscope_3", "坦克潜望镜 III", "dev_wheel", 4, "radaraddon:tankperiscope_3", 1, 40);

        n("dev_ground_1", "初级陆战武装包", "ground", List.of("dev_wheel"), 450, 10, 5,
                "portable_rpg_item", "radaraddon:portable_rpg_item", "RPG 与破甲弹、高爆弹，三类地雷，机枪、遥控武器站与轻型机炮吊舱。", 1, 12);
        r("portable_rpg_item", "RPG 发射器", "dev_ground_1", 4, "radaraddon:portable_rpg_item", 1, 40);
        r("portableantitankrocket", "RPG 破甲弹", "dev_ground_1", 2, "radaraddon:portableantitankrocket", 1, 30);
        r("portableantitankrocket_2", "RPG 高爆弹", "dev_ground_1", 2, "radaraddon:portableantitankrocket_2", 1, 30);
        r("antitankmine", "高爆地雷", "dev_ground_1", 2, "radaraddon:antitankmine", 1, 30);
        r("firemine", "燃烧地雷", "dev_ground_1", 2, "radaraddon:firemine", 1, 30);
        r("gasmine", "毒气地雷", "dev_ground_1", 2, "radaraddon:gasmine", 1, 30);
        r("heavymachinegun", "重机枪", "dev_ground_1", 4, "radaraddon:heavymachinegun", 1, 40);
        r("hmg_ammo", "机枪子弹", "dev_ground_1", 1, "radaraddon:machinegun_normal_ammunition", 1, 20);
        r("weaponcontrolsystem_2", "机枪遥控武器站", "dev_ground_1", 4, "radaraddon:weaponcontrolsystem_2", 1, 40);
        r("station_general", "通用遥控武器站", "dev_ground_1", 4, "radaraddon:weapon_station_type_1_green", 1, 40);
        r("cannonturret", "轻型机炮吊舱", "dev_ground_1", 4, "radaraddon:cannonturret", 1, 40);
    }

    private static void secondEra() {
        n("ind_tools", "精密加工与产线包", "industry", List.of("ind_build"), 600, 16, 8,
                "", "radaraddon:logistics_dispatch_terminal", "推进精密加工研究，解锁下一阶段的重装物流科技。", 5, 0);

        n("ecm_esm", "电子支援与预警对抗包", "radar", List.of("radar_search"), 900, 20, 15,
                "ecm_esm", "radaraddon:esm", "电子支援、雷达告警、诱饵发射器与热诱弹。", 5, 3);
        r("ecm_esm", "ESM", "ecm_esm", 4, "radaraddon:esm", 1, 40);
        r("ecm_rwr", "导弹预警", "ecm_esm", 4, "radaraddon:missile_warning", 1, 40, "ecm_rwr");
        r("ecm_cm_lnch", "诱饵发射器", "ecm_esm", 2, "radaraddon:countermeasurelauncher", 1, 30, "ecm_cm");
        r("ecm_cm_ammo", "热诱弹", "ecm_esm", 1, "radaraddon:countermeasureammo", 4, 20, "ecm_cm");

        n("radar_track", "火控支援与固定防空套件", "radar", List.of("radar_search"), 1400, 32, 25,
                "pads_cell", "radaraddon:antiairmissilelauncherblock", "坐标指示器、导弹注油机、防空导弹发射器、左右发射架和混装防空架。", 6, 3);
        r("radar_gps", "坐标指示器", "radar_track", 6, "radaraddon:coordinate_designator", 1, 50, "radar_gps");
        r("radar_fueler", "注油机", "radar_track", 6, "radaraddon:missile_fueler", 1, 50, "radar_fuel");
        r("pads_cell", "防空导弹发射器", "radar_track", 6, "radaraddon:antiairmissilelauncherblock", 1, 50, "msl_pads");
        r("pads_left", "防空发射左", "radar_track", 6, "radaraddon:antiairmissilelauncherleft", 1, 50, "msl_pads");
        r("pads_right", "防空发射右", "radar_track", 6, "radaraddon:antiairmissilelauncherright", 1, 50, "msl_pads");
        r("pads_mix", "混装防空架", "radar_track", 6, "radaraddon:mixedmissilelauncher_h_1", 1, 50, "msl_pads");

        n("dev_landing", "进阶起落架与 Lv.3 航电包", "aviation", List.of("radar_airborne"), 700, 16, 12,
                "dev_scan_2", "radaraddon:zhuk_me", "半砖平收、大轮主架与前架、重型多轮架、尾轮等七型起落架，Lv.3 甲虫机头雷达和光电吊舱。", 5, 6);
        r("dev_scan_2", "Lv.3 甲虫 Zhuk-ME", "dev_landing", 12, "radaraddon:zhuk_me", 1, 60, "dev_scan");
        r("dev_landing_0", "半砖平收起落架", "dev_landing", 6, "radaraddon:landing_gear_flat", 1, 50);
        r("dev_landing_2", "大轮主起落架", "dev_landing", 6, "radaraddon:landing_gear_main_big", 1, 50);
        r("dev_landing_4", "大轮前起落架", "dev_landing", 6, "radaraddon:landing_gear_nose_big", 1, 50);
        r("dev_landing_5", "重型侧边多轮起落架", "dev_landing", 8, "radaraddon:landing_gear_pod", 1, 60);
        r("dev_landing_6", "尾轮", "dev_landing", 4, "radaraddon:landing_gear_tail", 1, 40);
        r("dev_landing_7", "大轮尾轮", "dev_landing", 6, "radaraddon:landing_gear_tail_big", 1, 50);
        r("dev_landing_8", "重型串列双轮主起落架", "dev_landing", 8, "radaraddon:landing_gear_tandem", 1, 60);
        r("radar_eopt", "光电吊舱", "dev_landing", 8, "radaraddon:electroopticalpod_2", 1, 60, "radar_eopt");

        n("bmb_med", "中重型常规航弹包", "aviation", List.of("msl_ir"), 700, 16, 12,
                "bmb_med", "radaraddon:medium_bombitem", "常规中型航弹、重型弹架、六发弹舱与 110 千克航弹。", 6, 6);
        r("bmb_med", "中航弹", "bmb_med", 4, "radaraddon:medium_bombitem", 1, 40);
        r("dev_rack_1", "航弹挂架", "bmb_med", 2, "radaraddon:kg_bomb_rack", 1, 30, "dev_rack");
        r("dev_rack_2", "大型六发弹舱", "bmb_med", 12, "radaraddon:kg110_bomb_bay", 1, 60, "dev_rack");
        r("dev_rack_3", "110KG 航弹", "bmb_med", 2, "radaraddon:kg110_bomb", 1, 30, "dev_rack");
        r("bmb_med_rack", "中航弹挂架", "bmb_med", 2, "radaraddon:medium_bombrack", 1, 30);
        r("bmb_med_m1", "中航弹混装 I", "bmb_med", 6, "radaraddon:mixedmediumbombrack_1", 1, 50);
        r("bmb_med_m2", "中航弹混装 II", "bmb_med", 6, "radaraddon:mixedmediumbombrack_2", 1, 50);
        r("bmb_med_m3", "中航弹混装 III", "bmb_med", 6, "radaraddon:mixedmediumbombrack_3", 1, 50);

        n("msl_sarh", "中距空战与空对地打击包", "aviation", List.of("msl_ir"), 1000, 22, 18,
                "sarh_aam", "radaraddon:medium_missile", "近距离格斗导弹二型、半主动与激光制导空空弹、空对地导弹 I 至 IV 型及挂架。", 7, 6);
        r("sarh_aam", "半主动弹", "msl_sarh", 8, "radaraddon:medium_missile", 1, 60);
        r("sarh_rack", "中距挂架", "msl_sarh", 2, "radaraddon:medium_missile_rack", 1, 30);
        r("ir2_aam", "近距离格斗导弹二型（物品）", "msl_sarh", 4, "radaraddon:closemissile_2", 1, 40);
        r("ir2_rack", "近距离格斗导弹二型", "msl_sarh", 2, "radaraddon:close_missile_2rack", 1, 30);
        r("laser_aam", "地狱火 · 激光制导弹", "msl_sarh", 6, "radaraddon:laser_guided_missile", 1, 50, "msl_laser");
        r("laser_rack", "激光挂架", "msl_sarh", 2, "radaraddon:laser_guided_missile_rack", 1, 30, "msl_laser");
        r("mix_rack", "混装挂架", "msl_sarh", 6, "radaraddon:mixedrack", 1, 50, "msl_laser");
        r("mix_lsr_1", "激光混装 I", "msl_sarh", 6, "radaraddon:mixedracklasermissile_1", 1, 50, "msl_laser");
        r("mix_lsr_2", "激光混装 II", "msl_sarh", 6, "radaraddon:mixedracklasermissile_2", 1, 50, "msl_laser");
        r("mix_lsr_3", "激光混装 III", "msl_sarh", 6, "radaraddon:mixedracklasermissile_3", 1, 50, "msl_laser");
        r("mix_lsr_4", "激光混装 IV", "msl_sarh", 6, "radaraddon:mixedracklasermissile_4", 1, 50, "msl_laser");
        r("agm_1", "空对地弹 I", "msl_sarh", 6, "radaraddon:agmmissile_1", 1, 50, "msl_agm");
        r("agm_2", "空对地弹 II", "msl_sarh", 6, "radaraddon:agmmissile_2", 1, 50, "msl_agm");
        r("agm_3", "空对地弹 III", "msl_sarh", 6, "radaraddon:agmmissile_3", 1, 50, "msl_agm");
        r("agm_4", "空对地弹 IV", "msl_sarh", 8, "radaraddon:agmmissile_4", 1, 60, "msl_agm");
        r("agm_rack", "空对地挂架", "msl_sarh", 2, "radaraddon:agm_missile_1rack", 1, 30, "msl_agm");
        r("agm_rack2", "空对地架 II", "msl_sarh", 6, "radaraddon:agm_missile_2rack", 1, 50, "msl_agm");
        r("agm_rack3", "空对地架 III", "msl_sarh", 6, "radaraddon:agm_missile_3rack", 1, 50, "msl_agm");
        r("agm_rack4", "空对地架 IV", "msl_sarh", 6, "radaraddon:agm_missile_4rack", 1, 50, "msl_agm");
        r("agm_mix", "空对地混装架", "msl_sarh", 6, "radaraddon:ag_mmissilemixed_rack", 1, 50, "msl_agm");

        n("radar_nfc", "舰炮火控与光学观瞄套件", "naval", List.of("radar_sonar"), 700, 16, 12,
                "radar_nfc", "radaraddon:naval_fire_computer", "射击计算机、弹道辅助、舰炮镜、炮队镜、现代炮镜与潜望镜。", 5, 9);
        r("radar_nfc", "射击计算机", "radar_nfc", 12, "radaraddon:naval_fire_computer", 1, 60);
        r("radar_ballast", "弹道辅助", "radar_nfc", 8, "radaraddon:ballistic_assist", 1, 60);
        r("radar_cscope", "舰炮瞄准镜", "radar_nfc", 8, "radaraddon:cannon_scope", 1, 60, "radar_scope");
        r("radar_btel", "炮队望远镜", "radar_nfc", 8, "radaraddon:battery_telescope", 1, 60, "radar_scope");
        r("radar_cs1", "现代炮镜 I", "radar_nfc", 8, "radaraddon:cannonscope_1", 1, 60, "radar_scope");
        r("radar_cs2", "现代炮镜 II", "radar_nfc", 8, "radaraddon:cannonscope_2", 1, 60, "radar_scope");
        r("radar_peri", "潜望镜", "radar_nfc", 8, "radaraddon:periscope", 1, 60, "radar_scope");

        n("ecm_gun", "舰炮特种弹与空投布雷包", "naval", List.of("dev_naval_1"), 600, 14, 10,
                "ecm_guided", "radaraddon:guided_shell", "制导炮弹、舰炮导弹、子母弹、空投水雷和布雷航弹。", 6, 9);
        r("ecm_guided", "制导炮弹", "ecm_gun", 8, "radaraddon:guided_shell", 1, 60);
        r("dev_marine_0", "通用挂架（空投水雷）", "ecm_gun", 2, "radaraddon:mk62_rack", 1, 30, "dev_marine");
        r("dev_marine_1", "空投水雷", "ecm_gun", 4, "radaraddon:mk62_quickstrike", 1, 40, "dev_marine");
        r("bmb_mine_ap", "毒气布雷航弹", "ecm_gun", 4, "radaraddon:airmine_ap_item", 1, 40, "bmb_mine");
        r("bmb_mine_at", "高爆布雷航弹", "ecm_gun", 4, "radaraddon:airmine_at_item", 1, 40, "bmb_mine");
        r("bmb_mine_fi", "燃烧布雷航弹", "ecm_gun", 4, "radaraddon:airmine_fire_item", 1, 40, "bmb_mine");
        r("bmb_mine_apr", "毒气布雷挂架", "ecm_gun", 2, "radaraddon:airmine_ap_rack", 1, 30, "bmb_mine");
        r("bmb_mine_atr", "高爆布雷挂架", "ecm_gun", 2, "radaraddon:airmine_at_rack", 1, 30, "bmb_mine");
        r("bmb_mine_fir", "燃烧布雷挂架", "ecm_gun", 2, "radaraddon:airmine_fire_rack", 1, 30, "bmb_mine");
        r("ecm_cmsl", "舰炮导弹", "ecm_gun", 4, "radaraddon:cannon_missile", 1, 40);
        r("ecm_clush", "子母炮弹", "ecm_gun", 4, "radaraddon:cluster_munition", 1, 40);

        n("msl_vls", "鱼叉反舰与早期垂发包", "naval", List.of("dev_naval_1"), 1000, 22, 18,
                "dev_naval_8", "radaraddon:rgm84_harpoon", "鱼叉反舰导弹、垂发弹和弹舱 I 至 III 型、发射器首尾段。", 7, 9);
        r("dev_naval_8", "中型反舰导弹", "msl_vls", 12, "radaraddon:rgm84_harpoon", 1, 60, "dev_naval");
        r("dev_naval_0", "通用挂架（中型反舰导弹）", "msl_vls", 2, "radaraddon:rgm84_rack", 1, 30, "dev_naval");
        r("vls_1", "垂发弹 I", "msl_vls", 8, "radaraddon:groundmissile_1item", 1, 60);
        r("vls_2", "垂发弹 II", "msl_vls", 8, "radaraddon:groundmissile_2item", 1, 60);
        r("vls_3", "垂发弹 III", "msl_vls", 12, "radaraddon:groundmissile_3item", 1, 60);
        r("vls_cell", "垂发弹舱 I", "msl_vls", 8, "radaraddon:groundmissile_1", 1, 60);
        r("vls_cell2", "垂发弹舱 II", "msl_vls", 8, "radaraddon:groundmissile_2", 1, 60);
        r("vls_cell3", "垂发弹舱 III", "msl_vls", 12, "radaraddon:groundmissile_3", 1, 60);
        r("vls_head", "垂发头段", "msl_vls", 8, "radaraddon:groundmissilelauncherhead", 1, 60);
        r("vls_tail", "垂发尾段", "msl_vls", 8, "radaraddon:groundmissilelaunchertail", 1, 60);

        n("dev_rig", "空投补给与工程吊装包", "ground", List.of("dev_wheel"), 650, 14, 12,
                "dev_rig_0", "radaraddon:crane_base", "空投补给与起重吊装组件。", 5, 12);
        r("dev_rig_0", "吊机回转座", "dev_rig", 8, "radaraddon:crane_base", 1, 60);
        r("dev_cargo_0", "物资空投伞", "dev_rig", 2, "radaraddon:cargo_chute", 1, 30, "dev_cargo");
        r("dev_cargo_1", "重型空投伞", "dev_rig", 6, "radaraddon:heavy_cargo_chute", 1, 50, "dev_cargo");
        r("dev_cargo_2", "空投物资箱", "dev_rig", 6, "radaraddon:airdrop_crate", 1, 50, "dev_cargo");
        r("dev_cargo_3", "伞兵钢索", "dev_rig", 4, "radaraddon:static_line_cable", 1, 40, "dev_cargo");
        r("dev_cargo_4", "跳伞指示灯", "dev_rig", 4, "radaraddon:jump_light", 1, 40, "dev_cargo");
        r("dev_rig_1", "伸缩钢臂", "dev_rig", 6, "radaraddon:telescopic_boom", 1, 50);
        r("dev_rig_2", "传动控制座", "dev_rig", 6, "radaraddon:crane_drive", 1, 50);
        r("dev_rig_3", "变幅铰座", "dev_rig", 6, "radaraddon:boom_luff_hinge", 1, 50);
        r("dev_rig_4", "吊臂头", "dev_rig", 6, "radaraddon:crane_boom_head", 1, 50);
        r("dev_rig_5", "吊钩", "dev_rig", 6, "radaraddon:crane_hook", 1, 50);
        r("dev_rig_6", "拉索滑轮", "dev_rig", 6, "radaraddon:crane_cable_sheave", 1, 50);

        n("dev_atgm_2", "反坦克导弹与重机炮武装包", "ground", List.of("dev_ground_1"), 750, 18, 13,
                "antitankmissile_1", "radaraddon:antitankmissile_1", "普通与攻顶反坦克导弹、车载发射器、重型机炮遥控武器站及炮管。", 6, 12);
        r("antitankmissile_1", "反坦克导弹（普通）", "dev_atgm_2", 6, "radaraddon:antitankmissile_1", 1, 50);
        r("antitankmissile_2", "反坦克导弹（攻顶）", "dev_atgm_2", 8, "radaraddon:antitankmissile_2", 1, 60);
        r("atgm_station", "车载反坦克导弹发射器", "dev_atgm_2", 6, "radaraddon:atgm_missilemixedlauncher", 1, 50);
        r("atgm_station_2", "车载反坦克导弹发射器 II", "dev_atgm_2", 6, "radaraddon:atgm_missilemixedlauncher_2", 1, 50);
        r("atgm_station_4", "车载反坦克导弹发射器 IV", "dev_atgm_2", 8, "radaraddon:antitankmissilelaunchersixing", 1, 60);
        r("atgm_left", "车载反坦克导弹发射器（左）", "dev_atgm_2", 6, "radaraddon:antitankmissilelaunchererxing_left", 1, 50);
        r("atgm_right", "车载反坦克导弹发射器（右）", "dev_atgm_2", 6, "radaraddon:antitankmissilelaunchererxing_right", 1, 50);
        r("heavy_station", "重型机炮遥控武器站", "dev_atgm_2", 8, "radaraddon:heavycannonweaponstation", 1, 60);
        r("heavy_barrel", "重型机炮炮管", "dev_atgm_2", 6, "radaraddon:heavycannonweaponstationbarrel", 1, 50);

        n("msl_rkt_mlrs", "远程火箭炮与迫击炮支援包", "ground", List.of("dev_ground_1"), 900, 20, 15,
                "rkt_far_head", "radaraddon:farrocketslauncherhead", "远程火箭炮、六型迫击炮弹与组网战术对讲机。", 7, 12);
        r("rkt_far_head", "远程火箭炮头", "msl_rkt_mlrs", 6, "radaraddon:farrocketslauncherhead", 1, 50, "msl_rkt");
        r("rkt_far_he", "远程爆破火箭", "msl_rkt_mlrs", 6, "radaraddon:farrocketsexplosion", 1, 50, "msl_rkt");
        r("rkt_far_fire", "远程燃烧火箭", "msl_rkt_mlrs", 6, "radaraddon:farrocketsfire", 1, 50, "msl_rkt");
        r("rkt_far_wp", "远程白磷火箭", "msl_rkt_mlrs", 6, "radaraddon:farrocketswp", 1, 50, "msl_rkt");
        r("rkt_far_clu", "远程集束火箭", "msl_rkt_mlrs", 6, "radaraddon:farrocketscluster", 1, 50, "msl_rkt");
        r("rkt_far_lsr", "远程激光火箭", "msl_rkt_mlrs", 8, "radaraddon:farrocketlaserguided", 1, 60, "msl_rkt");
        r("rkt_far_tail", "远程火箭炮尾", "msl_rkt_mlrs", 6, "radaraddon:farrocketslaunchertail", 1, 50, "msl_rkt");
        r("mortarammo", "迫击炮弹", "msl_rkt_mlrs", 1, "radaraddon:mortarammo", 1, 20);
        r("mortarfireammo", "燃烧迫击炮弹", "msl_rkt_mlrs", 2, "radaraddon:mortarfireammo", 1, 30);
        r("mortargasammo", "毒气迫击炮弹", "msl_rkt_mlrs", 2, "radaraddon:mortargasammo", 1, 30);
        r("mortarsmokeammo", "烟雾迫击炮弹", "msl_rkt_mlrs", 1, "radaraddon:mortarsmokeammo", 1, 20);
        r("mortarlaserguidedammo", "激光制导迫击炮弹", "msl_rkt_mlrs", 4, "radaraddon:mortarlaserguidedammo", 1, 40);
        r("mortarairburstammo", "空爆迫击炮弹", "msl_rkt_mlrs", 2, "radaraddon:mortarairburstammo", 1, 30);
        r("firesupportcallermortar", "战术对讲机（组网）", "msl_rkt_mlrs", 4, "radaraddon:firesupportcallermortar", 1, 40);
    }

    private static void thirdEra() {
        n("ind_freight", "重装工业与物流", "industry", List.of("ind_tools"), 1200, 28, 20,
                "", "radaraddon:fuel_supply", "研究重装备物流，为全自动工业控制提供前置条件。", 10, 0);

        n("radar_cbr", "反炮兵与电子战干扰套件", "radar", List.of("radar_track"), 2200, 50, 35,
                "radar_cbr", "radaraddon:counter_battery_radar", "反炮兵雷达、电子战吊舱、地面干扰站与红外对抗组件。", 10, 3);
        r("radar_cbr", "反炮兵雷达", "radar_cbr", 12, "radaraddon:counter_battery_radar", 1, 60);
        r("dev_counter_0", "球头吊舱（外观）", "radar_cbr", 12, "radaraddon:heli_ircm_pod", 1, 60, "dev_counter");
        r("dev_counter_1", "翼尖吊舱（左，外观）", "radar_cbr", 12, "radaraddon:heli_ircm_wingtip_left", 1, 60, "dev_counter");
        r("dev_counter_2", "翼尖吊舱（右，外观）", "radar_cbr", 12, "radaraddon:heli_ircm_wingtip_right", 1, 60, "dev_counter");
        r("dev_counter_3", "电子战吊舱", "radar_cbr", 12, "radaraddon:ew_pod", 1, 60, "dev_counter");
        r("dev_counter_4", "地面干扰站", "radar_cbr", 12, "radaraddon:ground_ew", 1, 60, "dev_counter");

        n("ecm_ciws", "末端近防反导系统包", "radar", List.of("radar_track"), 2800, 65, 45,
                "ecm_ciws", "radaraddon:ciws", "近防炮、海拉姆和小型光束近防塔。", 11, 3);
        r("ecm_ciws", "近防炮", "ecm_ciws", 16, "radaraddon:ciws", 1, 75);
        r("dev_defence_0", "海拉姆近程反导系统", "ecm_ciws", 16, "radaraddon:searam", 1, 75, "dev_defence");
        r("dev_defence_1", "小型光束近防塔", "ecm_ciws", 16, "radaraddon:beam_pd", 1, 75, "dev_defence");

        n("dev_recovery", "Lv.4 无源相控阵与着舰回收包", "aviation", List.of("dev_landing"), 1300, 30, 20,
                "dev_array_0", "radaraddon:n011m_bars", "Lv.4 无源相控阵、反推伞、减速伞、尾钩和菲涅尔透镜。", 10, 6);
        r("dev_array_0", "Lv.4 无源相控阵 N011M", "dev_recovery", 12, "radaraddon:n011m_bars", 1, 60, "dev_array");
        r("dev_recovery_0", "火箭反推伞包", "dev_recovery", 6, "radaraddon:retro_chute", 1, 50);
        r("dev_recovery_1", "战斗机减速伞舱", "dev_recovery", 6, "radaraddon:drag_chute", 1, 50);
        r("dev_recovery_2", "双减速伞舱", "dev_recovery", 6, "radaraddon:twin_drag_chute", 1, 50);
        r("dev_recovery_3", "尾钩", "dev_recovery", 6, "radaraddon:tailhook", 1, 50);
        r("dev_recovery_4", "菲涅尔着舰透镜", "dev_recovery", 12, "radaraddon:landing_lens", 1, 60);

        n("dev_payload", "面杀伤特种航弹包", "aviation", List.of("bmb_med"), 1300, 30, 20,
                "bmb_clu", "radaraddon:clusterbombitem", "燃烧、集束和毒气航弹及挂架。", 11, 6);
        r("bmb_clu", "集束航弹", "dev_payload", 6, "radaraddon:clusterbombitem", 1, 50, "bmb_cluster");
        r("bmb_clu_rack", "集束挂架", "dev_payload", 2, "radaraddon:cluster_bombrack", 1, 30, "bmb_cluster");
        r("bmb_clu_blk", "集束弹体", "dev_payload", 6, "radaraddon:clusterbombblock", 1, 50, "bmb_cluster");
        r("bmb_fire", "燃烧航弹", "dev_payload", 6, "radaraddon:fire_bombitem", 1, 50, "bmb_fire");
        r("bmb_fire_rk", "燃烧挂架", "dev_payload", 2, "radaraddon:fire_bombrack", 1, 30, "bmb_fire");
        r("bmb_fire_blk", "燃烧弹体", "dev_payload", 6, "radaraddon:fire_bomb", 1, 50, "bmb_fire");
        r("bmb_gas", "毒气航弹", "dev_payload", 6, "radaraddon:gasbombitem", 1, 50, "bmb_gas");
        r("bmb_gas_rk", "毒气挂架", "dev_payload", 2, "radaraddon:gasbombrack", 1, 30, "bmb_gas");
        r("bmb_gas_blk", "毒气弹体", "dev_payload", 6, "radaraddon:gasbomb", 1, 50, "bmb_gas");

        n("msl_arh_med", "中距主动空战包", "aviation", List.of("msl_sarh"), 2000, 45, 30,
                "arh_med_aam", "radaraddon:medium_radar_a", "中型中距雷达空空导弹与双联复合导弹挂架。", 13, 6);
        r("arh_med_aam", "中型中距雷达空空导弹", "msl_arh_med", 10, "radaraddon:medium_radar_a", 1, 60);
        r("arh_med_rack", "双联复合导弹挂架", "msl_arh_med", 2, "radaraddon:combined_rack_2", 1, 30);

        n("bmb_jdam", "精确制导炸弹与战术光学打击包", "aviation", List.of("msl_sarh"), 2400, 55, 40,
                "bmb_jdam2", "radaraddon:jdam_2", "精确制导炸弹、钻地弹、高抗弹、战术光学武器及光电数据链多用途空地弹与单挂架、四联挂架。", 12, 6);
        r("bmb_jdam2", "JDAM II", "bmb_jdam", 8, "radaraddon:jdam_2", 1, 60);
        r("eo_link_agm", "光电数据链多用途空地弹", "bmb_jdam", 10, "radaraddon:lmur_305", 1, 60);
        r("eo_link_rack", "光电数据链多用途空地弹单挂架", "bmb_jdam", 2, "radaraddon:lmur_305_rack", 1, 30);
        r("eo_link_quad", "光电数据链多用途空地弹四联挂架", "bmb_jdam", 6, "radaraddon:lmur_305_quad_rack", 1, 50);
        r("dev_tactical_0", "轻型光学飞弹发射箱", "bmb_jdam", 8, "radaraddon:spike_nlos_box", 1, 60, "dev_tactical");
        r("dev_tactical_1", "轻型光学飞弹双联架", "bmb_jdam", 6, "radaraddon:spike_nlos_twin", 1, 50, "dev_tactical");
        r("dev_tactical_2", "通用挂架（KH38MT）", "bmb_jdam", 2, "radaraddon:kh38mt_rack", 1, 30, "dev_tactical");
        r("dev_tactical_3", "APU-6 六联装发射架（旋风）", "bmb_jdam", 12, "radaraddon:vikhr_apu6", 1, 60, "dev_tactical");
        r("dev_tactical_4", "O-25 单管火箭发射筒", "bmb_jdam", 2, "radaraddon:o25_launcher", 1, 30, "dev_tactical");
        r("dev_tactical_5", "轻型光学制导飞弹", "bmb_jdam", 6, "radaraddon:spike_nlos", 1, 50, "dev_tactical");
        r("dev_tactical_6", "KH38MT", "bmb_jdam", 12, "radaraddon:kh38mt", 1, 60, "dev_tactical");
        r("dev_tactical_7", "旋风 激光反坦克导弹", "bmb_jdam", 6, "radaraddon:vikhr", 1, 50, "dev_tactical");
        r("dev_tactical_8", "S-25-O 重型航空火箭弹", "bmb_jdam", 6, "radaraddon:s25o", 1, 50, "dev_tactical");
        r("tv_aam", "电视制导弹", "bmb_jdam", 8, "radaraddon:tvguidedmissile", 1, 60, "msl_tv");
        r("tv_rack", "电视挂架", "bmb_jdam", 2, "radaraddon:tv_guided_missile_rack", 1, 30, "msl_tv");
        r("bmb_jdam1", "JDAM I", "bmb_jdam", 8, "radaraddon:jdam_1", 1, 60);
        r("bmb_jdam_rk", "JDAM 挂架", "bmb_jdam", 2, "radaraddon:jdam_1rack", 1, 30);
        r("bmb_jdam_rk2", "JDAM 挂架 II", "bmb_jdam", 2, "radaraddon:jdam_2rack", 1, 30);
        r("bmb_jdam_m1", "JDAM 混装 I", "bmb_jdam", 8, "radaraddon:mixedjdamrack_1", 1, 60);
        r("bmb_jdam_m2", "JDAM 混装 II", "bmb_jdam", 8, "radaraddon:mixedjdamrack_2", 1, 60);
        r("bmb_jdam_m3", "JDAM 混装 III", "bmb_jdam", 8, "radaraddon:mixedjdamrack_3", 1, 60);
        r("bmb_pen", "钻地航弹", "bmb_jdam", 8, "radaraddon:earthpenetratorbombitem", 1, 60, "bmb_pen");
        r("bmb_pen_rk", "钻地挂架", "bmb_jdam", 2, "radaraddon:earthpenetratorbombrack", 1, 30, "bmb_pen");
        r("bmb_hr", "高抗航弹", "bmb_jdam", 8, "radaraddon:highresistancebomb", 1, 60, "bmb_pen");
        r("bmb_hr_rk", "高抗挂架", "bmb_jdam", 2, "radaraddon:highresistancebombrack", 1, 30, "bmb_pen");

        n("ecm_spec", "舰炮软杀伤弹药包", "naval", List.of("ecm_gun"), 1100, 25, 18,
                "ecm_gas", "radaraddon:gas_shell", "毒气弹、照明弹与增程弹。", 10, 9);
        r("ecm_gas", "毒气弹", "ecm_spec", 2, "radaraddon:gas_shell", 1, 30);
        r("ecm_illum", "照明弹", "ecm_spec", 1, "radaraddon:illumination_shell", 1, 20);
        r("ecm_rap", "增程弹", "ecm_spec", 2, "radaraddon:rap_shell", 1, 30);

        n("dev_deck", "航母电磁弹射与阻拦甲板包", "naval", List.of("radar_nfc"), 1700, 40, 27,
                "dev_deck_0", "radaraddon:arrest_sheave", "阻拦机、电磁弹射轨道和控制台。", 11, 9);
        r("dev_deck_0", "阻拦索滑轮座（阻拦机）", "dev_deck", 12, "radaraddon:arrest_sheave", 1, 60);
        r("dev_deck_1", "电磁弹射轨道", "dev_deck", 12, "radaraddon:emals_track", 1, 60);
        r("dev_deck_2", "电磁弹射控制台", "dev_deck", 12, "radaraddon:emals_controller", 1, 60);

        n("dev_naval_mk41", "MK41 中程舰空垂发包（ESSM）", "naval", List.of("msl_vls"), 2200, 50, 35,
                "dev_naval_4", "radaraddon:mk41_essm_vls", "MK41 ESSM 单元、八单元垂发和 ESSM 导弹。", 12, 9);
        r("dev_naval_4", "中型舰空导弹八单元垂发", "dev_naval_mk41", 32, "radaraddon:mk41_essm_vls", 1, 120, "dev_naval");
        r("dev_naval_3", "中型舰空导弹单元", "dev_naval_mk41", 12, "radaraddon:mk41_essm_cell", 1, 60, "dev_naval");
        r("dev_naval_10", "中型舰空导弹", "dev_naval_mk41", 12, "radaraddon:rim162_essm", 1, 60, "dev_naval");

        n("dev_heavy", "巨型履带与龙门起重包", "ground", List.of("dev_rig"), 1500, 35, 25,
                "dev_heavy_1", "radaraddon:track_giant_road", "巨型履带组件、龙门吊及滑轨。", 10, 12);
        r("dev_heavy_1", "巨型履带负重轮", "dev_heavy", 12, "radaraddon:track_giant_road", 1, 60);
        r("dev_yard_0", "龙门吊行走座", "dev_heavy", 12, "radaraddon:crane_gantry_base", 1, 60, "dev_yard");
        r("dev_yard_1", "龙门吊行走台车", "dev_heavy", 12, "radaraddon:crane_gantry_bogie", 1, 60, "dev_yard");
        r("dev_yard_2", "龙门吊小车座", "dev_heavy", 12, "radaraddon:crane_trolley", 1, 60, "dev_yard");
        r("dev_yard_3", "龙门吊重轨", "dev_heavy", 12, "radaraddon:crane_rail", 1, 60, "dev_yard");
        r("dev_yard_4", "滑轨", "dev_heavy", 12, "radaraddon:slide_rail", 1, 60, "dev_yard");
        r("dev_yard_5", "驱动滑轨", "dev_heavy", 12, "radaraddon:slide_rail_drive", 1, 60, "dev_yard");
        r("dev_heavy_0", "巨型履带诱导轮", "dev_heavy", 12, "radaraddon:track_giant_idler", 1, 60);
        r("dev_heavy_2", "巨型履带主动轮", "dev_heavy", 12, "radaraddon:track_giant_sprocket", 1, 60);
        r("dev_heavy_3", "巨型履带悬挂", "dev_heavy", 12, "radaraddon:track_giant_suspension", 1, 60);

        n("dev_limb", "模块化机械肢系统", "ground", List.of("dev_rig"), 1500, 35, 25,
                "dev_limb_0", "radaraddon:limb_base", "机械肢基座、关节、夹爪、控制台与头盔。", 11, 12);
        r("dev_limb_0", "机械肢基座", "dev_limb", 8, "radaraddon:limb_base", 1, 60);
        r("dev_limb_1", "机械爪", "dev_limb", 8, "radaraddon:limb_claw", 1, 60);
        r("dev_limb_2", "肢体控制头盔", "dev_limb", 4, "radaraddon:limb_helmet", 1, 40);
        r("dev_limb_3", "机械肢关节", "dev_limb", 8, "radaraddon:limb_joint", 1, 60);
        r("dev_limb_4", "机械肢关节 2x2", "dev_limb", 8, "radaraddon:limb_joint_2", 1, 60);
        r("dev_limb_5", "机械肢关节 3x3", "dev_limb", 8, "radaraddon:limb_joint_3", 1, 60);
        r("dev_limb_6", "机械肢关节 5x5", "dev_limb", 8, "radaraddon:limb_joint_5", 1, 60);
        r("dev_limb_7", "大角度机械肢关节", "dev_limb", 8, "radaraddon:limb_joint_wide", 1, 60);
        r("dev_limb_8", "肢体控制站", "dev_limb", 8, "radaraddon:limb_station", 1, 60);

        n("dev_heli", "旋翼与模块飞行器包", "ground", List.of("dev_rig"), 2000, 45, 30,
                "dev_heli_6", "radaraddon:large_heli_rotor_3_blade", "主旋翼、尾桨与四联装拼接框。", 12, 12);
        r("dev_heli_6", "大型主旋翼（3桨）", "dev_heli", 12, "radaraddon:large_heli_rotor_3_blade", 1, 60);
        r("dev_heli_0", "主旋翼（2桨）", "dev_heli", 6, "radaraddon:heli_rotor", 1, 50);
        r("dev_heli_1", "主旋翼（3桨）", "dev_heli", 6, "radaraddon:heli_rotor_3_blade", 1, 50);
        r("dev_heli_2", "主旋翼（4桨）", "dev_heli", 8, "radaraddon:heli_rotor_4_blade", 1, 60);
        r("dev_heli_3", "主旋翼（5桨）", "dev_heli", 8, "radaraddon:heli_rotor_5_blade", 1, 60);
        r("dev_heli_4", "主旋翼（6桨）", "dev_heli", 8, "radaraddon:heli_rotor_6_blade", 1, 60);
        r("dev_heli_5", "大型主旋翼（2桨）", "dev_heli", 12, "radaraddon:large_heli_rotor", 1, 60);
        r("dev_heli_7", "大型主旋翼（4桨）", "dev_heli", 12, "radaraddon:large_heli_rotor_4_blade", 1, 60);
        r("dev_heli_8", "大型主旋翼（5桨）", "dev_heli", 16, "radaraddon:large_heli_rotor_5_blade", 1, 75);
        r("dev_heli_9", "大型主旋翼（6桨）", "dev_heli", 16, "radaraddon:large_heli_rotor_6_blade", 1, 75);
        r("dev_heli_10", "尾桨", "dev_heli", 2, "radaraddon:tail_rotor", 1, 30);
        r("dev_quad_3", "四联装 · 拼接框", "dev_heli", 8, "radaraddon:quad_modular_frame", 1, 60, "dev_quad");
    }

    private static void finalEra() {
        n("ind_control", "全自动工业控制", "industry", List.of("ind_freight"), 2000, 45, 30,
                "", "radaraddon:fob_core", "完成工业控制研究，支持终局工业科技发展。", 15, 0);

        n("radar_aesa", "AESA 有源相控阵大包", "radar", List.of("radar_cbr"), 4500, 100, 60,
                "dev_array_2", "radaraddon:n036_byelka", "有源阵列、Lv.5 雪豹和 Lv.6 松鼠机头雷达。", 15, 3);
        r("dev_array_2", "Lv.6 松鼠 N036", "radar_aesa", 20, "radaraddon:n036_byelka", 1, 90, "dev_array");
        r("dev_array_1", "Lv.5 雪豹 N035", "radar_aesa", 16, "radaraddon:n035_irbis", 1, 75, "dev_array");
        r("aesa", "AESA 阵列", "radar_aesa", 16, "radaraddon:aesa_array", 1, 75);

        n("dev_sam", "S-400 / 爱国者区域防空大包", "radar", List.of("ecm_ciws"), 6500, 140, 75,
                "patriot_radar", "radaraddon:patriot_radar", "S-400、爱国者 PAC-2 与 PAC-3 MSE 弹架、导弹与爱国者雷达。", 16, 3);
        r("patriot_radar", "爱国者雷达", "dev_sam", 20, "radaraddon:patriot_radar", 1, 90);
        r("dev_sam_0", "S-400 40N6 四联装发射架", "dev_sam", 16, "radaraddon:s400_quad_40n6", 1, 75);
        r("dev_sam_1", "S-400 48N6 四联装发射架", "dev_sam", 16, "radaraddon:s400_quad_48n6", 1, 75);
        r("dev_sam_2", "S-400 40N6 单筒发射架", "dev_sam", 12, "radaraddon:s400_single_40n6", 1, 60);
        r("dev_sam_3", "S-400 48N6 单筒发射架", "dev_sam", 12, "radaraddon:s400_single_48n6", 1, 60);
        r("dev_sam_4", "S-400 9M96E2 单筒发射架", "dev_sam", 12, "radaraddon:s400_single_9m96e2", 1, 60);
        r("dev_sam_5", "爱国者 PAC-2 四联装发射架", "dev_sam", 16, "radaraddon:patriot_launcher_pac2", 1, 75);
        r("dev_sam_6", "爱国者 PAC-3 MSE 十二联装发射架", "dev_sam", 20, "radaraddon:patriot_launcher_pac3_mse", 1, 90);
        r("dev_sam_7", "爱国者 PAC-2 单筒发射架", "dev_sam", 12, "radaraddon:patriot_single_pac2", 1, 60);
        r("dev_sam_8", "爱国者 PAC-3 MSE 单筒发射架", "dev_sam", 12, "radaraddon:patriot_single_pac3_mse", 1, 60);
        r("dev_sam_9", "S-400 40N6 远程防空导弹", "dev_sam", 28, "radaraddon:s400_40n6", 1, 105);
        r("dev_sam_10", "S-400 48N6 防空导弹", "dev_sam", 24, "radaraddon:s400_48n6", 1, 90);
        r("dev_sam_11", "S-400 9M96E2 防空导弹", "dev_sam", 16, "radaraddon:s400_9m96e2", 1, 75);
        r("dev_sam_12", "爱国者 PAC-2 防空导弹", "dev_sam", 24, "radaraddon:patriot_pac2", 1, 90);
        r("dev_sam_13", "爱国者 PAC-3 MSE 防空导弹", "dev_sam", 24, "radaraddon:patriot_pac3_mse", 1, 90);

        n("dev_air", "超视距主动空战大包", "aviation", List.of("dev_recovery"), 3500, 80, 50,
                "dev_air_3", "radaraddon:aim54c", "近距离格斗导弹三型、中型先进中距雷达空空导弹、远距离空空导弹一型和二型等弹体及配套挂架。", 15, 6);
        r("dev_air_3", "重型远距离空空导弹", "dev_air", 12, "radaraddon:aim54c", 1, 60);
        r("dev_air_0", "通用挂架（重型远距离空空导弹）", "dev_air", 2, "radaraddon:aim54c_rack", 1, 30);
        r("dev_air_1", "通用挂架（中型远距离空空导弹）", "dev_air", 2, "radaraddon:aim260a_rack", 1, 30);
        r("dev_air_2", "通用挂架（重型远距离空空导弹2型）", "dev_air", 2, "radaraddon:r37m_rack", 1, 30);
        r("dev_air_4", "中型远距离空空导弹", "dev_air", 12, "radaraddon:aim260a", 1, 60);
        r("dev_air_5", "重型远距离空空导弹2型", "dev_air", 16, "radaraddon:r37m", 1, 75);
        r("arh_aam", "远程主动弹", "dev_air", 12, "radaraddon:far_missile_1", 1, 60, "msl_arh");
        r("arh_rack", "远距挂架", "dev_air", 2, "radaraddon:far_missile_1rack", 1, 30, "msl_arh");
        r("arh2_aam", "远距离空空导弹二型（物品）", "dev_air", 12, "radaraddon:far_missile_2", 1, 60);
        r("arh2_rack", "远距离空空导弹二型", "dev_air", 2, "radaraddon:far_missile_2rack", 1, 30);
        r("ir3_aam", "近距离格斗导弹三型", "dev_air", 8, "radaraddon:closemissile_3", 1, 55);
        r("ir3_rack", "近距离格斗导弹三型挂架", "dev_air", 2, "radaraddon:close_missile_3rack", 1, 30);
        r("arh_adv_aam", "中型先进中距雷达空空导弹", "dev_air", 14, "radaraddon:medium_radar_d", 1, 65);
        r("arh_adv_rack", "中型先进中距雷达空空导弹挂架", "dev_air", 2, "radaraddon:medium_radar_d_rack", 1, 30);

        n("dev_special", "反辐射防空压制大包", "aviation", List.of("bmb_jdam"), 3000, 70, 45,
                "dev_special_4", "radaraddon:kh58", "反辐射导弹、LD-10、Kh-58、Kh-31P 及挂架。", 16, 6);
        r("dev_special_4", "重型反辐射导弹", "dev_special", 12, "radaraddon:kh58", 1, 60);
        r("dev_special_0", "通用挂架（轻型反辐射导弹）", "dev_special", 2, "radaraddon:ld10_rack", 1, 30);
        r("dev_special_1", "通用挂架（重型反辐射导弹）", "dev_special", 2, "radaraddon:kh58_rack", 1, 30);
        r("dev_special_2", "通用挂架（重型高速反辐射导弹）", "dev_special", 2, "radaraddon:kh31p_rack", 1, 30);
        r("dev_special_3", "轻型反辐射导弹", "dev_special", 8, "radaraddon:ld10", 1, 60);
        r("dev_special_5", "重型高速反辐射导弹", "dev_special", 16, "radaraddon:kh31p", 1, 75);
        r("arm_aam", "反辐射导弹", "dev_special", 12, "radaraddon:arm_missile", 1, 60, "msl_arm");
        r("arm_rack", "反辐射挂架", "dev_special", 2, "radaraddon:arm_missile_rack", 1, 30, "msl_arm");

        n("dev_large", "重型滑翔与巨型钻地大包", "aviation", List.of("bmb_jdam"), 3500, 80, 50,
                "dev_large_4", "radaraddon:fab9000_umpk", "滑翔炸弹、FAB-3000、FAB-9000、GBU-57 及 UMPK。", 17, 6);
        r("dev_large_4", "FAB-9000 UMPK 滑翔炸弹", "dev_large", 20, "radaraddon:fab9000_umpk", 1, 90);
        r("dev_large_0", "FAB-3000 M54 航弹", "dev_large", 12, "radaraddon:fab3000", 1, 60);
        r("dev_large_1", "FAB-9000 M54 航弹", "dev_large", 16, "radaraddon:fab9000", 1, 75);
        r("dev_large_2", "GBU-57A/B 巨型钻地弹", "dev_large", 16, "radaraddon:gbu57", 1, 75);
        r("dev_large_3", "FAB-3000 UMPK 滑翔炸弹", "dev_large", 16, "radaraddon:fab3000_umpk", 1, 75);
        r("bmb_glide", "滑翔炸弹", "dev_large", 6, "radaraddon:glidebombitem", 1, 50, "bmb_glide");
        r("bmb_glide_rk", "滑翔挂架", "dev_large", 2, "radaraddon:glidebombrack", 1, 30, "bmb_glide");
        r("bmb_glide_m1", "滑翔混装 I", "dev_large", 8, "radaraddon:mixedglidebomb_1", 1, 60, "bmb_glide");
        r("bmb_glide_m2", "滑翔混装 II", "dev_large", 8, "radaraddon:mixedglidebomb_2", 1, 60, "bmb_glide");
        r("bmb_glide_m3", "滑翔混装 III", "dev_large", 8, "radaraddon:mixedglidebomb_3", 1, 60, "bmb_glide");

        n("bmb_nuke", "战略核航弹", "aviation", List.of("dev_large"), 6000, 140, 120,
                "bmb_nuke", "radaraddon:nuclearbombitem", "战略核航弹与挂架，另需 3 枚钻石。", List.of(cost("minecraft:diamond", 3)), 18, 6);
        r("bmb_nuke", "核航弹", "bmb_nuke", 36, "radaraddon:nuclearbombitem", 1, 150);
        r("bmb_nuke_rk", "核航弹挂架", "bmb_nuke", 16, "radaraddon:nuclearbombrack", 1, 75);

        n("dev_ocean", "远洋重型反舰与标准-6 舰空大包", "naval", List.of("dev_naval_mk41"), 4500, 100, 60,
                "dev_ocean_4", "radaraddon:p800_oniks", "3S14 垂发、P-800 宝石、MK41 标准-6 弹舱与导弹。", 15, 9);
        r("dev_ocean_4", "重型反舰导弹", "dev_ocean", 28, "radaraddon:p800_oniks", 1, 105);
        r("dev_naval_5", "重型舰空导弹单元", "dev_ocean", 16, "radaraddon:mk41_sm6_cell", 1, 75, "dev_naval");
        r("dev_naval_6", "重型舰空导弹八单元垂发", "dev_ocean", 32, "radaraddon:mk41_sm6_vls", 1, 120, "dev_naval");
        r("dev_ocean_0", "重型反舰导弹发射筒", "dev_ocean", 12, "radaraddon:p800_canister", 1, 60);
        r("dev_ocean_1", "重型反舰导弹双联发射器", "dev_ocean", 16, "radaraddon:p800_twin_launcher", 1, 75);
        r("dev_ocean_2", "3S14 八单元垂直发射系统", "dev_ocean", 32, "radaraddon:3s14_vls", 1, 120);
        r("dev_ocean_3", "重型舰空导弹发射筒", "dev_ocean", 12, "radaraddon:sm6_canister", 1, 60);
        r("dev_ocean_5", "重型舰空导弹", "dev_ocean", 24, "radaraddon:sm6_standard", 1, 90);

        n("dev_strike", "远程巡航与超音速反舰大包", "naval", List.of("dev_naval_mk41"), 4500, 100, 60,
                "dev_strike_4", "radaraddon:kh32", "巡航导弹、Kh-35U、Kh-32 及空射中型反舰导弹。", 16, 9);
        r("dev_strike_4", "Kh-32 超音速反舰导弹", "dev_strike", 28, "radaraddon:kh32", 1, 105);
        r("dev_strike_0", "通用挂架（Kh-35U 反舰导弹）", "dev_strike", 2, "radaraddon:kh35u_rack", 1, 30);
        r("dev_strike_1", "通用挂架（Kh-32 超音速反舰导弹）", "dev_strike", 2, "radaraddon:kh32_rack", 1, 30);
        r("dev_strike_2", "通用挂架（空射中型反舰导弹）", "dev_strike", 2, "radaraddon:air_medium_antiship_rack", 1, 30);
        r("dev_strike_3", "Kh-35U 亚音速反舰导弹", "dev_strike", 16, "radaraddon:kh35u", 1, 75);
        r("dev_strike_5", "空射中型反舰导弹", "dev_strike", 12, "radaraddon:air_medium_antiship", 1, 60);
        r("cruise_item", "巡航导弹", "dev_strike", 24, "radaraddon:cruisemissileitem", 1, 90, "msl_cruise");
        r("cruise_block", "巡航弹体", "dev_strike", 24, "radaraddon:cruisemissileblock", 1, 90, "msl_cruise");
        r("cruise_rack", "巡航挂架", "dev_strike", 2, "radaraddon:cruisemissilerack", 1, 30, "msl_cruise");

        n("msl_ncruise", "战略核巡航导弹与巨炮核弹", "naval", List.of("dev_strike"), 6000, 140, 120,
                "ncruise_item", "radaraddon:nuclearcruisemissileitem", "核巡航导弹、地面发射器、挂架和巨炮核炮弹，另需 2 枚钻石。", List.of(cost("minecraft:diamond", 2)), 17, 9);
        r("ncruise_item", "核巡航弹", "msl_ncruise", 36, "radaraddon:nuclearcruisemissileitem", 1, 150);
        r("ncruise_gnd", "岸基核巡航", "msl_ncruise", 36, "radaraddon:groundnuclearcruisemissileitem", 1, 150);
        r("ncruise_blk", "核巡航弹体", "msl_ncruise", 36, "radaraddon:nuclearcruisemissile", 1, 150);
        r("ncruise_gblk", "岸基核巡航体", "msl_ncruise", 36, "radaraddon:groundnuclearcruisemissile", 1, 150);
        r("ncruise_rack", "核巡航挂架", "msl_ncruise", 16, "radaraddon:nuclearcruisemissilerack", 1, 75);
        r("naval_nuke_shell", "巨炮核炮弹", "msl_ncruise", 36, "radaraddon:naval_nuke_shell", 1, 150);
    }

    private static void n(String id, String name, String branch, List<String> pre, int cheque, int rp,
                          int minutes, String recipeId, String icon, String blurb, int col, int row) {
        n(id, name, branch, pre, cheque, rp, minutes, recipeId, icon, blurb, List.of(), col, row);
    }

    private static void n(String id, String name, String branch, List<String> pre, int cheque, int rp,
                          int minutes, String recipeId, String icon, String blurb,
                          List<TechCatalog.Cost> mats, int col, int row) {
        node(id, name, branch, pre, cheque, rp, minutes * 60, 0, NONE,
                recipeId, icon, blurb, "", mats, col, row);
    }

    private static void r(String id, String name, String tech, int materials, String out, int n, int sec) {
        recipe(id, name, tech, HeavyRecipes.costs(materials, materials / 2), out, n, sec);
    }

    // The optional final argument names the technology that used to unlock this exact recipe.
    private static void r(String id, String name, String tech, int materials, String out,
                          int n, int sec, String previous) {
        recipe(id, name, tech, HeavyRecipes.costs(materials, materials / 2), out, n, sec);
        PREVIOUS_TECH.put(id, previous);
        // An old investment in a split bundle goes to the earliest matching bundle exactly once.
        CREDIT_TARGET.putIfAbsent(previous, tech);
    }
}
