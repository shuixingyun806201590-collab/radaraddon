package com.yourname.radaraddon.company.tech;

import java.util.List;

import static com.yourname.radaraddon.company.tech.TechCatalog.QuestKind.NONE;
import static com.yourname.radaraddon.company.tech.TechCatalog.cost;
import static com.yourname.radaraddon.company.tech.TechCatalog.node;
import static com.yourname.radaraddon.company.tech.TechCatalog.recipe;

/**
 * 公司大厅内置科技。布局来自 2026-08-30 世界存档 /gal tech 编辑结果。
 * 节点 id 保持不变。已从默认树拿掉：补给航线 / 激光吊舱 / 击沉验证 / 红外二型 / 远距二型 / 反坦克 / EMP。
 * AI 方块（ecm_ai 等）不进默认树。
 */
final class TechCatalogSeed {

    private TechCatalogSeed() {}

    static void install() {
        engineering();
        radarMain();
        radarAux();
        missilesAir();
        missilesStrike();
        bombs();
        ecm();
        equipment();
    }

    private static void engineering() {
        n("ind_build","基础工程建设","industry",List.of(),8,4,90,0,NONE,
                "ind_store","minecraft:barrel","解锁仓储木桶。后续园区建设的前置研究。",0,-2);
        n("ind_tools","精密加工","industry",List.of("ind_build"),24,16,480,0,NONE,
                "ind_feed","minecraft:hopper","解锁漏斗，支持自动装卸物品。",4,-2);
        n("ind_freight","轨道物流","industry",List.of("ind_tools"),48,32,1200,0,NONE,
                "ind_rail","minecraft:powered_rail","解锁动力铁轨与运输矿车。",8,-2);
        n("ind_control","自动化控制","industry",List.of("ind_freight"),96,64,2400,0,NONE,
                "ind_sensor","minecraft:observer","解锁侦测器。",12,-2);
        n("eng_storage","仓储管理","industry",List.of("ind_build"),8,4,90,0,NONE,
                "eng_storage","minecraft:chest","解锁工厂生产储物箱。",0,-3);
        r("eng_storage","储物箱","eng_storage",List.of(cost("minecraft:oak_planks",8)),"minecraft:chest",1,15);
        n("eng_survey","地表测绘","industry",List.of("ind_build"),10,6,120,0,NONE,
                "eng_survey","minecraft:compass","解锁工厂生产指南针。",0,-4);
        r("eng_survey","指南针","eng_survey",List.of(cost("minecraft:iron_ingot",4), cost("minecraft:redstone",1)),"minecraft:compass",1,15);
        n("eng_casting","冶金工艺","industry",List.of("ind_tools"),22,14,480,0,NONE,
                "eng_casting","minecraft:blast_furnace","解锁工厂生产高炉。",4,-3);
        r("eng_casting","高炉","eng_casting",List.of(cost("minecraft:iron_ingot",5), cost("minecraft:furnace",1), cost("minecraft:smooth_stone",3)),"minecraft:blast_furnace",1,30);
        n("eng_cutting","材料切削","industry",List.of("ind_tools"),18,12,360,0,NONE,
                "eng_cutting","minecraft:stonecutter","解锁工厂生产切石机。",4,-4);
        r("eng_cutting","切石机","eng_cutting",List.of(cost("minecraft:iron_ingot",1), cost("minecraft:stone",3)),"minecraft:stonecutter",1,30);
        n("eng_cart","车体装配","industry",List.of("ind_tools"),20,12,420,0,NONE,
                "eng_cart","minecraft:minecart","解锁工厂生产矿车。",4,-5);
        r("eng_cart","矿车","eng_cart",List.of(cost("minecraft:iron_ingot",5)),"minecraft:minecart",1,30);
        n("eng_mapping","地图制图","industry",List.of("ind_tools"),18,10,300,0,NONE,
                "eng_mapping","minecraft:cartography_table","解锁工厂生产制图台。",4,-6);
        r("eng_mapping","制图台","eng_mapping",List.of(cost("minecraft:paper",2), cost("minecraft:oak_planks",4)),"minecraft:cartography_table",1,30);
        n("eng_signal","线路信号","industry",List.of("ind_freight"),38,28,900,0,NONE,
                "eng_signal","minecraft:detector_rail","解锁工厂生产探测铁轨。",8,-3);
        r("eng_signal","探测铁轨","eng_signal",List.of(cost("minecraft:iron_ingot",6), cost("minecraft:stone_pressure_plate",1), cost("minecraft:redstone",1)),"minecraft:detector_rail",6,45);
        n("eng_transfer","移动装卸","industry",List.of("ind_freight"),42,30,960,0,NONE,
                "eng_transfer","minecraft:hopper_minecart","解锁工厂生产漏斗矿车。",8,-4);
        r("eng_transfer","漏斗矿车","eng_transfer",List.of(cost("minecraft:hopper",1), cost("minecraft:minecart",1)),"minecraft:hopper_minecart",1,45);
        n("eng_switch","机械传动","industry",List.of("ind_freight"),36,24,800,0,NONE,
                "eng_switch","minecraft:piston","解锁工厂生产活塞。",8,-5);
        r("eng_switch","活塞","eng_switch",List.of(cost("minecraft:oak_planks",3), cost("minecraft:cobblestone",4), cost("minecraft:iron_ingot",1), cost("minecraft:redstone",1)),"minecraft:piston",1,45);
        n("eng_sort","分拣控制","industry",List.of("ind_freight"),48,32,1200,0,NONE,
                "eng_sort","minecraft:comparator","解锁工厂生产红石比较器。",8,-6);
        r("eng_sort","红石比较器","eng_sort",List.of(cost("minecraft:stone",3), cost("minecraft:redstone_torch",3), cost("minecraft:quartz",1)),"minecraft:comparator",1,45);
        n("eng_relay","信号中继","industry",List.of("ind_freight"),40,26,960,0,NONE,
                "eng_relay","minecraft:repeater","解锁工厂生产红石中继器。",8,-7);
        r("eng_relay","红石中继器","eng_relay",List.of(cost("minecraft:stone",3), cost("minecraft:redstone_torch",2), cost("minecraft:redstone",1)),"minecraft:repeater",1,45);
        r("ind_store","仓储木桶","ind_build",List.of(cost("minecraft:oak_planks",7)),"minecraft:barrel",1,10);
        r("ind_feed","漏斗","ind_tools",List.of(cost("minecraft:iron_ingot",5),cost("minecraft:chest",1)),"minecraft:hopper",1,20);
        r("ind_rail","动力铁轨","ind_freight",List.of(cost("minecraft:gold_ingot",6),cost("minecraft:redstone",1),cost("minecraft:stick",1)),"minecraft:powered_rail",6,30);
        r("ind_cart","运输矿车","ind_freight",List.of(cost("minecraft:iron_ingot",5),cost("minecraft:chest",1)),"minecraft:chest_minecart",1,30);
        r("ind_sensor","侦测器","ind_control",List.of(cost("minecraft:cobblestone",6),cost("minecraft:redstone",2),cost("minecraft:quartz",1)),"minecraft:observer",1,20);
    }

    private static void equipment() {
        n("dev_radio","野外通信","field",List.of("ind_build"),12,8,180,0,NONE,
                "dev_radio_0","radaraddon:tactical_radio","工厂新增 2 项产品，点击配方查看完整目录。",4,17);
        r("dev_radio_0","战术电台","dev_radio",sen(5, 2, 3),"radaraddon:tactical_radio",1,15);
        r("dev_radio_1","背负电台（放置）","dev_radio",sen(5, 2, 3),"radaraddon:backpack_radio",1,15);
        n("dev_rescue","高空作业","field",List.of("ind_build"),12,8,180,0,NONE,
                "dev_rescue_0","radaraddon:parachute","工厂新增 4 项产品，点击配方查看完整目录。",4,18);
        r("dev_rescue_0","降落伞包","dev_rescue",sen(5, 2, 3),"radaraddon:parachute",1,15);
        r("dev_rescue_1","滑翔伞","dev_rescue",sen(5, 2, 3),"radaraddon:paraglider",1,15);
        r("dev_rescue_2","战斗机登机梯","dev_rescue",sen(5, 2, 3),"radaraddon:boarding_ladder",1,15);
        r("dev_rescue_3","绳降挂架","dev_rescue",sen(5, 2, 3),"radaraddon:rappel_anchor",1,15);
        n("dev_cargo","空投运输","field",List.of("dev_rescue"),28,18,600,0,NONE,
                "dev_cargo_0","radaraddon:cargo_chute","工厂新增 5 项产品，点击配方查看完整目录。",8,19);
        r("dev_cargo_0","物资空投伞","dev_cargo",sen(10, 5, 4),"radaraddon:cargo_chute",1,60);
        r("dev_cargo_1","重型空投伞","dev_cargo",sen(10, 5, 4),"radaraddon:heavy_cargo_chute",1,60);
        r("dev_cargo_2","空投物资箱","dev_cargo",sen(10, 5, 4),"radaraddon:airdrop_crate",1,60);
        r("dev_cargo_3","伞兵钢索","dev_cargo",sen(10, 5, 4),"radaraddon:static_line_cable",1,60);
        r("dev_cargo_4","跳伞指示灯","dev_cargo",sen(10, 5, 4),"radaraddon:jump_light",1,60);
        n("dev_rig","吊装机械","field",List.of("ind_tools"),28,18,600,0,NONE,
                "dev_rig_0","radaraddon:crane_base","工厂新增 7 项产品，点击配方查看完整目录。",8,20);
        r("dev_rig_0","吊机回转座","dev_rig",sen(10, 5, 4),"radaraddon:crane_base",1,60);
        r("dev_rig_1","伸缩钢臂","dev_rig",sen(10, 5, 4),"radaraddon:telescopic_boom",1,60);
        r("dev_rig_2","传动控制座","dev_rig",sen(10, 5, 4),"radaraddon:crane_drive",1,60);
        r("dev_rig_3","变幅铰座","dev_rig",sen(10, 5, 4),"radaraddon:boom_luff_hinge",1,60);
        r("dev_rig_4","吊臂头","dev_rig",sen(10, 5, 4),"radaraddon:crane_boom_head",1,60);
        r("dev_rig_5","吊钩","dev_rig",sen(10, 5, 4),"radaraddon:crane_hook",1,60);
        r("dev_rig_6","拉索滑轮","dev_rig",sen(10, 5, 4),"radaraddon:crane_cable_sheave",1,60);
        n("dev_yard","龙门起重","field",List.of("dev_rig"),56,36,1500,0,NONE,
                "dev_yard_0","radaraddon:crane_gantry_base","工厂新增 6 项产品，点击配方查看完整目录。",12,21);
        r("dev_yard_0","龙门吊行走座","dev_yard",gold(16, 8, 3),"radaraddon:crane_gantry_base",1,135);
        r("dev_yard_1","龙门吊行走台车","dev_yard",gold(16, 8, 3),"radaraddon:crane_gantry_bogie",1,135);
        r("dev_yard_2","龙门吊小车座","dev_yard",gold(16, 8, 3),"radaraddon:crane_trolley",1,135);
        r("dev_yard_3","龙门吊重轨","dev_yard",gold(16, 8, 3),"radaraddon:crane_rail",1,135);
        r("dev_yard_4","滑轨","dev_yard",gold(16, 8, 3),"radaraddon:slide_rail",1,135);
        r("dev_yard_5","驱动滑轨","dev_yard",gold(16, 8, 3),"radaraddon:slide_rail_drive",1,135);
        n("dev_limb","机械肢","field",List.of("eng_switch"),56,36,1500,0,NONE,
                "dev_limb_0","radaraddon:limb_base","工厂新增 9 项产品，点击配方查看完整目录。",12,22);
        r("dev_limb_0","机械肢基座","dev_limb",gold(16, 8, 3),"radaraddon:limb_base",1,135);
        r("dev_limb_1","机械爪","dev_limb",gold(16, 8, 3),"radaraddon:limb_claw",1,135);
        r("dev_limb_2","肢体控制头盔","dev_limb",gold(16, 8, 3),"radaraddon:limb_helmet",1,135);
        r("dev_limb_3","机械肢关节","dev_limb",gold(16, 8, 3),"radaraddon:limb_joint",1,135);
        r("dev_limb_4","机械肢关节 2x2","dev_limb",gold(16, 8, 3),"radaraddon:limb_joint_2",1,135);
        r("dev_limb_5","机械肢关节 3x3","dev_limb",gold(16, 8, 3),"radaraddon:limb_joint_3",1,135);
        r("dev_limb_6","机械肢关节 5x5","dev_limb",gold(16, 8, 3),"radaraddon:limb_joint_5",1,135);
        r("dev_limb_7","大角度机械肢关节","dev_limb",gold(16, 8, 3),"radaraddon:limb_joint_wide",1,135);
        r("dev_limb_8","肢体控制站","dev_limb",gold(16, 8, 3),"radaraddon:limb_station",1,135);
        n("dev_wheel","轮式底盘","vehicle",List.of("ind_build"),12,8,180,0,NONE,
                "dev_wheel_0","radaraddon:standard_wheel","工厂新增 4 项产品，点击配方查看完整目录。",4,23);
        r("dev_wheel_0","标准车轮","dev_wheel",sen(5, 2, 3),"radaraddon:standard_wheel",1,15);
        r("dev_wheel_1","小型汽车轮胎（半径 0.7 格）","dev_wheel",sen(5, 2, 3),"radaraddon:car_tire_small",1,15);
        r("dev_wheel_2","中型汽车轮胎（半径 1 格）","dev_wheel",sen(5, 2, 3),"radaraddon:car_tire_medium",1,15);
        r("dev_wheel_3","大型汽车轮胎（半径 1.5 格）","dev_wheel",sen(5, 2, 3),"radaraddon:car_tire_large",1,15);
        n("dev_track","履带底盘","vehicle",List.of("dev_wheel"),28,18,600,0,NONE,
                "dev_track_0","radaraddon:track_big_idler","工厂新增 10 项产品，点击配方查看完整目录。",8,24);
        r("dev_track_0","大诱导轮（放在重型履带排车头格前面 / 车尾格","dev_track",sen(10, 5, 4),"radaraddon:track_big_idler",1,60);
        r("dev_track_1","大主动轮（放在重型履带排车头格前面 / 车尾格","dev_track",sen(10, 5, 4),"radaraddon:track_big_sprocket",1,60);
        r("dev_track_2","重型履带","dev_track",sen(10, 5, 4),"radaraddon:track_heavy",1,60);
        r("dev_track_3","重型克里斯蒂悬挂履带","dev_track",sen(10, 5, 4),"radaraddon:track_heavy_christie",1,60);
        r("dev_track_4","重型交错负重轮履带","dev_track",sen(10, 5, 4),"radaraddon:track_heavy_interleave",1,60);
        r("dev_track_5","大号交错负重轮履带（虎式，拿同一个方块点它加一","dev_track",sen(10, 5, 4),"radaraddon:track_heavy_interleave_big",1,60);
        r("dev_track_6","重型 VVSS 履带（模块式，谢尔曼式蜗卷弹簧","dev_track",sen(10, 5, 4),"radaraddon:track_heavy_vvss",1,60);
        r("dev_track_7","大号重型 VVSS 履带（模块式，4 格一组，","dev_track",sen(10, 5, 4),"radaraddon:track_heavy_vvss_big",1,60);
        r("dev_track_8","轻型履带","dev_track",sen(10, 5, 4),"radaraddon:track_light",1,60);
        r("dev_track_9","轻型克里斯蒂悬挂履带","dev_track",sen(10, 5, 4),"radaraddon:track_light_christie",1,60);
        n("dev_heavy","大型底盘","vehicle",List.of("dev_track"),56,36,1500,0,NONE,
                "dev_heavy_0","radaraddon:track_giant_idler","工厂新增 4 项产品，点击配方查看完整目录。",12,25);
        r("dev_heavy_0","巨型履带诱导轮（3×3×4）","dev_heavy",gold(16, 8, 3),"radaraddon:track_giant_idler",1,135);
        r("dev_heavy_1","巨型履带负重轮（2×2×4，正上方要放悬挂）","dev_heavy",gold(16, 8, 3),"radaraddon:track_giant_road",1,135);
        r("dev_heavy_2","巨型履带主动轮（3×3×4，轴线两头哪头都能接","dev_heavy",gold(16, 8, 3),"radaraddon:track_giant_sprocket",1,135);
        r("dev_heavy_3","巨型履带悬挂（2×1×4，放在负重轮正上方）","dev_heavy",gold(16, 8, 3),"radaraddon:track_giant_suspension",1,135);
        n("dev_landing","起落装置","vehicle",List.of("dev_wheel"),28,18,600,0,NONE,
                "dev_landing_0","radaraddon:landing_gear_flat","工厂新增 9 项产品，点击配方查看完整目录。",8,26);
        r("dev_landing_0","半砖平收起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_flat",1,60);
        r("dev_landing_1","主起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_main",1,60);
        r("dev_landing_2","大轮主起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_main_big",1,60);
        r("dev_landing_3","前起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_nose",1,60);
        r("dev_landing_4","大轮前起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_nose_big",1,60);
        r("dev_landing_5","重型侧边多轮起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_pod",1,60);
        r("dev_landing_6","尾轮","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_tail",1,60);
        r("dev_landing_7","大轮尾轮","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_tail_big",1,60);
        r("dev_landing_8","重型串列双轮主起落架","dev_landing",sen(10, 5, 4),"radaraddon:landing_gear_tandem",1,60);
        n("dev_recovery","减速回收","vehicle",List.of("dev_landing"),56,36,1500,0,NONE,
                "dev_recovery_0","radaraddon:retro_chute","工厂新增 5 项产品，点击配方查看完整目录。",12,27);
        r("dev_recovery_0","火箭反推伞包","dev_recovery",gold(16, 8, 3),"radaraddon:retro_chute",1,135);
        r("dev_recovery_1","战斗机减速伞舱","dev_recovery",gold(16, 8, 3),"radaraddon:drag_chute",1,135);
        r("dev_recovery_2","双减速伞舱","dev_recovery",gold(16, 8, 3),"radaraddon:twin_drag_chute",1,135);
        r("dev_recovery_3","尾钩","dev_recovery",gold(16, 8, 3),"radaraddon:tailhook",1,135);
        r("dev_recovery_4","菲涅尔着舰透镜","dev_recovery",gold(16, 8, 3),"radaraddon:landing_lens",1,135);
        n("dev_heli","旋翼工程","vehicle",List.of("ind_tools"),56,36,1500,0,NONE,
                "dev_heli_0","radaraddon:heli_rotor","工厂新增 11 项产品，点击配方查看完整目录。",12,28);
        r("dev_heli_0","主旋翼（2桨）","dev_heli",gold(16, 8, 3),"radaraddon:heli_rotor",1,135);
        r("dev_heli_1","主旋翼（3桨）","dev_heli",gold(16, 8, 3),"radaraddon:heli_rotor_3_blade",1,135);
        r("dev_heli_2","主旋翼（4桨）","dev_heli",gold(16, 8, 3),"radaraddon:heli_rotor_4_blade",1,135);
        r("dev_heli_3","主旋翼（5桨）","dev_heli",gold(16, 8, 3),"radaraddon:heli_rotor_5_blade",1,135);
        r("dev_heli_4","主旋翼（6桨）","dev_heli",gold(16, 8, 3),"radaraddon:heli_rotor_6_blade",1,135);
        r("dev_heli_5","大型主旋翼（2桨）","dev_heli",gold(16, 8, 3),"radaraddon:large_heli_rotor",1,135);
        r("dev_heli_6","大型主旋翼（3桨）","dev_heli",gold(16, 8, 3),"radaraddon:large_heli_rotor_3_blade",1,135);
        r("dev_heli_7","大型主旋翼（4桨）","dev_heli",gold(16, 8, 3),"radaraddon:large_heli_rotor_4_blade",1,135);
        r("dev_heli_8","大型主旋翼（5桨）","dev_heli",gold(16, 8, 3),"radaraddon:large_heli_rotor_5_blade",1,135);
        r("dev_heli_9","大型主旋翼（6桨）","dev_heli",gold(16, 8, 3),"radaraddon:large_heli_rotor_6_blade",1,135);
        r("dev_heli_10","尾桨","dev_heli",gold(16, 8, 3),"radaraddon:tail_rotor",1,135);
        n("dev_ship","船舶操控","vehicle",List.of("ind_tools"),28,18,600,0,NONE,
                "dev_ship_0","radaraddon:airc_pump","工厂新增 5 项产品，点击配方查看完整目录。",8,29);
        r("dev_ship_0","舱底泵","dev_ship",sen(10, 5, 4),"radaraddon:airc_pump",1,60);
        r("dev_ship_1","舵机","dev_ship",sen(10, 5, 4),"radaraddon:steering_gear",1,60);
        r("dev_ship_2","车钟","dev_ship",sen(10, 5, 4),"radaraddon:engine_telegraph",1,60);
        r("dev_ship_3","潜艇深度控制器","dev_ship",sen(10, 5, 4),"radaraddon:submersible_controller",1,60);
        r("dev_ship_4","悬停转向器","dev_ship",sen(10, 5, 4),"radaraddon:hover_yaw",1,60);
        n("dev_deck","甲板调度","vehicle",List.of("dev_ship"),56,36,1500,0,NONE,
                "dev_deck_0","radaraddon:arrest_sheave","工厂新增 3 项产品，点击配方查看完整目录。",12,30);
        r("dev_deck_0","阻拦索滑轮座（阻拦机）","dev_deck",gold(16, 8, 3),"radaraddon:arrest_sheave",1,135);
        r("dev_deck_1","电磁弹射轨道","dev_deck",gold(16, 8, 3),"radaraddon:emals_track",1,135);
        r("dev_deck_2","电磁弹射控制台","dev_deck",gold(16, 8, 3),"radaraddon:emals_controller",1,135);
        n("dev_quad","模块飞行器","vehicle",List.of("ind_tools"),56,36,1500,0,NONE,
                "dev_quad_0","radaraddon:quad_modular_charge","工厂新增 7 项产品，点击配方查看完整目录。",12,31);
        r("dev_quad_0","四联装模块化导弹 · 装药段","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_charge",1,135);
        r("dev_quad_1","四联装模块化导弹 · 集束弹头","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_cluster",1,135);
        r("dev_quad_2","四联装模块化导弹 · 发动机","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_engine",1,135);
        r("dev_quad_3","四联装模块化导弹 · 拼接框","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_frame",1,135);
        r("dev_quad_4","四联装模块化导弹 · 燃料段","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_fuel",1,135);
        r("dev_quad_5","四联装模块化导弹 · GPS 制导段","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_gps",1,135);
        r("dev_quad_6","四联装模块化导弹 · 高爆弹头","dev_quad",gold(16, 8, 3),"radaraddon:quad_modular_he",1,135);
        n("dev_scan","机载扫描","radar",List.of("radar_airborne"),56,36,1500,0,NONE,
                "dev_scan_0","radaraddon:sapfir_23","工厂新增 3 项产品，点击配方查看完整目录。",12,32);
        r("dev_scan_0","机载雷达","dev_scan",gold(16, 8, 3),"radaraddon:sapfir_23",1,135);
        r("dev_scan_1","倒卡雷达","dev_scan",gold(16, 8, 3),"radaraddon:n001",1,135);
        r("dev_scan_2","机械扫描雷达","dev_scan",gold(16, 8, 3),"radaraddon:zhuk_me",1,135);
        n("dev_array","先进阵列","radar",List.of("radar_aesa"),96,64,3600,0,NONE,
                "dev_array_0","radaraddon:n011m_bars","工厂新增 3 项产品，点击配方查看完整目录。",16,33);
        r("dev_array_0","无源相控阵雷达","dev_array",diaRed(24, 12, 1),"radaraddon:n011m_bars",1,240);
        r("dev_array_1","高性能无源相控阵雷达","dev_array",diaRed(24, 12, 1),"radaraddon:n035_irbis",1,240);
        r("dev_array_2","有源相控阵雷达","dev_array",diaRed(24, 12, 1),"radaraddon:n036_byelka",1,240);
        n("dev_counter","机载对抗","ecm",List.of("ecm_rwr"),56,36,1500,0,NONE,
                "dev_counter_0","radaraddon:heli_ircm_pod","工厂新增 5 项产品，点击配方查看完整目录。",12,34);
        r("dev_counter_0","球头吊舱（外观）","dev_counter",gold(16, 8, 3),"radaraddon:heli_ircm_pod",1,135);
        r("dev_counter_1","翼尖吊舱（左，外观）","dev_counter",gold(16, 8, 3),"radaraddon:heli_ircm_wingtip_left",1,135);
        r("dev_counter_2","翼尖吊舱（右，外观）","dev_counter",gold(16, 8, 3),"radaraddon:heli_ircm_wingtip_right",1,135);
        r("dev_counter_3","电子战吊舱","dev_counter",gold(16, 8, 3),"radaraddon:ew_pod",1,135);
        r("dev_counter_4","地面干扰站","dev_counter",gold(16, 8, 3),"radaraddon:ground_ew",1,135);
        n("dev_defence","末端防御","ecm",List.of("ecm_ciws"),96,64,3600,0,NONE,
                "dev_defence_0","radaraddon:searam","工厂新增 2 项产品，点击配方查看完整目录。",16,35);
        r("dev_defence_0","海拉姆近程反导系统","dev_defence",diaRed(24, 12, 1),"radaraddon:searam",1,240);
        r("dev_defence_1","小型光束近防塔","dev_defence",diaRed(24, 12, 1),"radaraddon:beam_pd",1,240);
        n("dev_naval","舰载装备","missile",List.of("msl_vls"),56,36,1500,0,NONE,
                "dev_naval_0","radaraddon:rgm84_rack","工厂新增 12 项产品，点击配方查看完整目录。",12,36);
        r("dev_naval_0","通用挂架（中型反舰导弹）","dev_naval",gold(16, 8, 3),"radaraddon:rgm84_rack",1,135);
        r("dev_naval_1","重型反舰飞弹轨架","dev_naval",gold(16, 8, 3),"radaraddon:p15_rack",1,135);
        r("dev_naval_2","重型反舰飞弹箱式发射器","dev_naval",gold(16, 8, 3),"radaraddon:p15_launcher",1,135);
        r("dev_naval_3","中型舰空导弹单元","dev_naval",gold(16, 8, 3),"radaraddon:mk41_essm_cell",1,135);
        r("dev_naval_4","中型舰空导弹八单元垂发","dev_naval",gold(16, 8, 3),"radaraddon:mk41_essm_vls",1,135);
        r("dev_naval_5","重型舰空导弹单元","dev_naval",gold(16, 8, 3),"radaraddon:mk41_sm6_cell",1,135);
        r("dev_naval_6","重型舰空导弹八单元垂发","dev_naval",gold(16, 8, 3),"radaraddon:mk41_sm6_vls",1,135);
        r("dev_naval_7","海麻雀四联装发射箱","dev_naval",gold(16, 8, 3),"radaraddon:sea_sparrow_quad",1,135);
        r("dev_naval_8","中型反舰导弹","dev_naval",gold(16, 8, 3),"radaraddon:rgm84_harpoon",1,135);
        r("dev_naval_9","重型反舰飞弹","dev_naval",gold(16, 8, 3),"radaraddon:p15_termit",1,135);
        r("dev_naval_10","中型舰空导弹","dev_naval",gold(16, 8, 3),"radaraddon:rim162_essm",1,135);
        r("dev_naval_11","中型反导导弹（海麻雀）","dev_naval",gold(16, 8, 3),"radaraddon:rim7_sea_sparrow",1,135);
        n("dev_ocean","远洋装备","missile",List.of("dev_naval"),96,64,3600,0,NONE,
                "dev_ocean_0","radaraddon:p800_canister","工厂新增 6 项产品，点击配方查看完整目录。",16,37);
        r("dev_ocean_0","重型反舰导弹发射筒","dev_ocean",diaRed(24, 12, 1),"radaraddon:p800_canister",1,240);
        r("dev_ocean_1","重型反舰导弹双联发射器","dev_ocean",diaRed(24, 12, 1),"radaraddon:p800_twin_launcher",1,240);
        r("dev_ocean_2","3S14 八单元垂直发射系统","dev_ocean",diaRed(24, 12, 1),"radaraddon:3s14_vls",1,240);
        r("dev_ocean_3","重型舰空导弹发射筒","dev_ocean",diaRed(24, 12, 1),"radaraddon:sm6_canister",1,240);
        r("dev_ocean_4","重型反舰导弹","dev_ocean",diaRed(24, 12, 1),"radaraddon:p800_oniks",1,240);
        r("dev_ocean_5","重型舰空导弹","dev_ocean",diaRed(24, 12, 1),"radaraddon:sm6_standard",1,240);
        n("dev_tactical","战术装备","missile",List.of("msl_agm"),56,36,1500,0,NONE,
                "dev_tactical_0","radaraddon:spike_nlos_box","工厂新增 9 项产品，点击配方查看完整目录。",12,38);
        r("dev_tactical_0","轻型光学飞弹发射箱","dev_tactical",gold(16, 8, 3),"radaraddon:spike_nlos_box",1,135);
        r("dev_tactical_1","轻型光学飞弹双联架","dev_tactical",gold(16, 8, 3),"radaraddon:spike_nlos_twin",1,135);
        r("dev_tactical_2","通用挂架（KH38MT）","dev_tactical",gold(16, 8, 3),"radaraddon:kh38mt_rack",1,135);
        r("dev_tactical_3","APU-6 六联装发射架（旋风）","dev_tactical",gold(16, 8, 3),"radaraddon:vikhr_apu6",1,135);
        r("dev_tactical_4","O-25 单管火箭发射筒","dev_tactical",gold(16, 8, 3),"radaraddon:o25_launcher",1,135);
        r("dev_tactical_5","轻型光学制导飞弹","dev_tactical",gold(16, 8, 3),"radaraddon:spike_nlos",1,135);
        r("dev_tactical_6","KH38MT","dev_tactical",gold(16, 8, 3),"radaraddon:kh38mt",1,135);
        r("dev_tactical_7","旋风 激光反坦克导弹","dev_tactical",gold(16, 8, 3),"radaraddon:vikhr",1,135);
        r("dev_tactical_8","S-25-O 重型航空火箭弹","dev_tactical",gold(16, 8, 3),"radaraddon:s25o",1,135);
        n("dev_air","先进空战","missile",List.of("msl_arh"),96,64,3600,0,NONE,
                "dev_air_0","radaraddon:aim54c_rack","工厂新增 6 项产品，点击配方查看完整目录。",16,39);
        r("dev_air_0","通用挂架（重型远距离空空导弹）","dev_air",diaRed(24, 12, 1),"radaraddon:aim54c_rack",1,240);
        r("dev_air_1","通用挂架（中型远距离空空导弹）","dev_air",diaRed(24, 12, 1),"radaraddon:aim260a_rack",1,240);
        r("dev_air_2","通用挂架（重型远距离空空导弹2型）","dev_air",diaRed(24, 12, 1),"radaraddon:r37m_rack",1,240);
        r("dev_air_3","重型远距离空空导弹","dev_air",diaRed(24, 12, 1),"radaraddon:aim54c",1,240);
        r("dev_air_4","中型远距离空空导弹","dev_air",diaRed(24, 12, 1),"radaraddon:aim260a",1,240);
        r("dev_air_5","重型远距离空空导弹2型","dev_air",diaRed(24, 12, 1),"radaraddon:r37m",1,240);
        n("dev_strike","远程装备","missile",List.of("msl_cruise"),96,64,3600,0,NONE,
                "dev_strike_0","radaraddon:kh35u_rack","工厂新增 6 项产品，点击配方查看完整目录。",16,40);
        r("dev_strike_0","通用挂架（Kh-35U 反舰导弹）","dev_strike",diaRed(24, 12, 1),"radaraddon:kh35u_rack",1,240);
        r("dev_strike_1","通用挂架（Kh-32 超音速反舰导弹）","dev_strike",diaRed(24, 12, 1),"radaraddon:kh32_rack",1,240);
        r("dev_strike_2","通用挂架（空射中型反舰导弹）","dev_strike",diaRed(24, 12, 1),"radaraddon:air_medium_antiship_rack",1,240);
        r("dev_strike_3","Kh-35U 亚音速反舰导弹","dev_strike",diaRed(24, 12, 1),"radaraddon:kh35u",1,240);
        r("dev_strike_4","Kh-32 超音速反舰导弹","dev_strike",diaRed(24, 12, 1),"radaraddon:kh32",1,240);
        r("dev_strike_5","空射中型反舰导弹","dev_strike",diaRed(24, 12, 1),"radaraddon:air_medium_antiship",1,240);
        n("dev_special","特种装备","missile",List.of("msl_arm"),96,64,3600,0,NONE,
                "dev_special_0","radaraddon:ld10_rack","工厂新增 6 项产品，点击配方查看完整目录。",16,41);
        r("dev_special_0","通用挂架（轻型反辐射导弹）","dev_special",diaRed(24, 12, 1),"radaraddon:ld10_rack",1,240);
        r("dev_special_1","通用挂架（重型反辐射导弹）","dev_special",diaRed(24, 12, 1),"radaraddon:kh58_rack",1,240);
        r("dev_special_2","通用挂架（重型高速反辐射导弹）","dev_special",diaRed(24, 12, 1),"radaraddon:kh31p_rack",1,240);
        r("dev_special_3","轻型反辐射导弹","dev_special",diaRed(24, 12, 1),"radaraddon:ld10",1,240);
        r("dev_special_4","重型反辐射导弹","dev_special",diaRed(24, 12, 1),"radaraddon:kh58",1,240);
        r("dev_special_5","重型高速反辐射导弹","dev_special",diaRed(24, 12, 1),"radaraddon:kh31p",1,240);
        n("dev_sam","区域防空","missile",List.of("msl_vls"),96,64,3600,0,NONE,
                "dev_sam_0","radaraddon:s400_quad_40n6","工厂新增 14 项产品，点击配方查看完整目录。",16,42);
        r("dev_sam_0","S-400 40N6 四联装发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_quad_40n6",1,240);
        r("dev_sam_1","S-400 48N6 四联装发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_quad_48n6",1,240);
        r("dev_sam_2","S-400 40N6 单筒发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_single_40n6",1,240);
        r("dev_sam_3","S-400 48N6 单筒发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_single_48n6",1,240);
        r("dev_sam_4","S-400 9M96E2 单筒发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_single_9m96e2",1,240);
        r("dev_sam_5","爱国者 PAC-2 四联装发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_launcher_pac2",1,240);
        r("dev_sam_6","爱国者 PAC-3 MSE 十二联装发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_launcher_pac3_mse",1,240);
        r("dev_sam_7","爱国者 PAC-2 单筒发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_single_pac2",1,240);
        r("dev_sam_8","爱国者 PAC-3 MSE 单筒发射架","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_single_pac3_mse",1,240);
        r("dev_sam_9","S-400 40N6 远程防空导弹","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_40n6",1,240);
        r("dev_sam_10","S-400 48N6 防空导弹","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_48n6",1,240);
        r("dev_sam_11","S-400 9M96E2 防空导弹","dev_sam",diaRed(24, 12, 1),"radaraddon:s400_9m96e2",1,240);
        r("dev_sam_12","爱国者 PAC-2 防空导弹","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_pac2",1,240);
        r("dev_sam_13","爱国者 PAC-3 MSE 防空导弹","dev_sam",diaRed(24, 12, 1),"radaraddon:patriot_pac3_mse",1,240);
        n("dev_rack","航空挂载","bomb",List.of("bmb_he"),28,18,600,0,NONE,
                "dev_rack_0","radaraddon:norden_bombsight","工厂新增 7 项产品，点击配方查看完整目录。",8,43);
        r("dev_rack_0","诺顿投弹瞄准器","dev_rack",sen(10, 5, 4),"radaraddon:norden_bombsight",1,60);
        r("dev_rack_1","航弹挂架","dev_rack",sen(10, 5, 4),"radaraddon:kg_bomb_rack",1,60);
        r("dev_rack_2","大型六发弹舱（110/240/540/870K","dev_rack",sen(10, 5, 4),"radaraddon:kg110_bomb_bay",1,60);
        r("dev_rack_3","110KG 航弹","dev_rack",sen(10, 5, 4),"radaraddon:kg110_bomb",1,60);
        r("dev_rack_4","240KG 航弹","dev_rack",sen(10, 5, 4),"radaraddon:kg240_bomb",1,60);
        r("dev_rack_5","540KG 航弹","dev_rack",sen(10, 5, 4),"radaraddon:kg540_bomb",1,60);
        r("dev_rack_6","870KG 航弹","dev_rack",sen(10, 5, 4),"radaraddon:kg870_bomb",1,60);
        n("dev_payload","特种挂载","bomb",List.of("bmb_cluster"),56,36,1500,0,NONE,
                "dev_payload_0","radaraddon:fire250_bomb","工厂新增 6 项产品，点击配方查看完整目录。",12,44);
        r("dev_payload_0","250KG 燃烧航弹","dev_payload",gold(16, 8, 3),"radaraddon:fire250_bomb",1,135);
        r("dev_payload_1","500KG 燃烧航弹","dev_payload",gold(16, 8, 3),"radaraddon:fire500_bomb",1,135);
        r("dev_payload_2","1000KG 燃烧航弹","dev_payload",gold(16, 8, 3),"radaraddon:fire1000_bomb",1,135);
        r("dev_payload_3","250KG 常规集束航弹","dev_payload",gold(16, 8, 3),"radaraddon:cluster250_bomb",1,135);
        r("dev_payload_4","500KG 常规集束航弹","dev_payload",gold(16, 8, 3),"radaraddon:cluster500_bomb",1,135);
        r("dev_payload_5","1000KG 常规集束航弹","dev_payload",gold(16, 8, 3),"radaraddon:cluster1000_bomb",1,135);
        n("dev_large","重型挂载","bomb",List.of("bmb_glide"),96,64,3600,0,NONE,
                "dev_large_0","radaraddon:fab3000","工厂新增 5 项产品，点击配方查看完整目录。",16,45);
        r("dev_large_0","FAB-3000 M54 航弹","dev_large",diaRed(24, 12, 1),"radaraddon:fab3000",1,240);
        r("dev_large_1","FAB-9000 M54 航弹","dev_large",diaRed(24, 12, 1),"radaraddon:fab9000",1,240);
        r("dev_large_2","GBU-57A/B 巨型钻地弹","dev_large",diaRed(24, 12, 1),"radaraddon:gbu57",1,240);
        r("dev_large_3","FAB-3000 UMPK 滑翔炸弹","dev_large",diaRed(24, 12, 1),"radaraddon:fab3000_umpk",1,240);
        r("dev_large_4","FAB-9000 UMPK 滑翔炸弹","dev_large",diaRed(24, 12, 1),"radaraddon:fab9000_umpk",1,240);
        n("dev_marine","海上布设","bomb",List.of("bmb_mine"),56,36,1500,0,NONE,
                "dev_marine_0","radaraddon:mk62_rack","工厂新增 3 项产品，点击配方查看完整目录。",12,46);
        r("dev_marine_0","通用挂架（空投水雷）","dev_marine",gold(16, 8, 3),"radaraddon:mk62_rack",1,135);
        r("dev_marine_1","空投水雷","dev_marine",gold(16, 8, 3),"radaraddon:mk62_quickstrike",1,135);
        r("dev_marine_2","触发式水雷","dev_marine",gold(16, 8, 3),"radaraddon:ww2_contact_mine",1,135);
    }

    private static void radarMain() {
        n("radar_search", "搜索雷达", "radar", List.of(),
                12, 8, 180, 0, NONE, "search_radar", "radaraddon:search_radar",
                "舰载搜索雷达。解锁工厂生产搜索雷达。", 0, 6);
        n("radar_track", "跟踪火控", "radar", List.of("radar_search"),
                28, 20, 900, 0, NONE, "tracking_radar", "radaraddon:tracking_radar",
                "跟踪火控雷达，为防空与制导提供锁。", 3, 2);
        n("radar_airborne", "机载雷达", "radar", List.of("radar_track"),
                56, 40, 2400, 0, NONE, "airborne_radar", "radaraddon:airborne_radar",
                "机载雷达，给空中平台态势与火控。", 11, 0);
        n("radar_aesa", "AESA", "radar", List.of("radar_airborne"),
                120, 90, 14400, 0, NONE, "aesa", "radaraddon:aesa_array",
                "有源相控阵阵列。", 11, 1);
        n("radar_fcr", "机载火控", "radar", List.of("radar_airborne"),
                70, 50, 3600, 0, NONE, "airborne_fcr", "radaraddon:airborne_fcr",
                "机载火控雷达，空中平台的锁与发射。", 17, 0);

        r("search_radar", "搜索雷达", "radar_search", sen(12, 8, 4), "radaraddon:search_radar", 1, 40);
        r("tracking_radar", "跟踪雷达", "radar_track", gold(16, 12, 4), "radaraddon:tracking_radar", 1, 55);
        r("airborne_radar", "机载雷达", "radar_airborne", gold(14, 16, 6), "radaraddon:airborne_radar", 1, 70);
        r("aesa", "AESA 阵列", "radar_aesa", diaRed(20, 24, 2), "radaraddon:aesa_array", 1, 90);
        r("airborne_fcr", "机载火控", "radar_fcr", gold(18, 20, 8), "radaraddon:airborne_fcr", 1, 80);
    }

    private static void radarAux() {
        n("radar_ant", "雷达天线", "radar", List.of("radar_search"),
                8, 6, 120, 0, NONE, "radar_antenna", "radaraddon:radar_antenna",
                "搜索雷达的反射面。已研究搜索即可补。", 0, 5);
        n("radar_feed", "雷达馈源", "radar", List.of("radar_ant"),
                10, 8, 150, 0, NONE, "radar_feed", "radaraddon:radar_feed",
                "天线焦点上的发射/接收喇叭。", 1, 5);
        n("radar_sonar", "声纳", "radar", List.of("radar_search"),
                22, 16, 600, 0, NONE, "radar_sonar", "radaraddon:sonar",
                "水下搜索。鱼雷前置。", 4, 7);
        n("radar_gps", "坐标指示器", "radar", List.of("radar_track"),
                32, 24, 1200, 0, NONE, "radar_gps", "radaraddon:coordinate_designator",
                "GPS / 坐标指示器，给精确制导喂点。", 5, 3);
        n("radar_cbr", "反炮兵", "radar", List.of("radar_track"),
                40, 30, 1800, 0, NONE, "radar_cbr", "radaraddon:counter_battery_radar",
                "反炮兵雷达，测来袭弹道。", 5, 1);
        n("radar_fuel", "导弹注油", "radar", List.of("radar_track"),
                24, 18, 720, 0, NONE, "radar_fueler", "radaraddon:missile_fueler",
                "垂发注油机。发射前把弹舱加满。", 3, 1);
        n("radar_nfc", "射击计算机", "radar", List.of("radar_track"),
                48, 36, 2400, 0, NONE, "radar_nfc", "radaraddon:naval_fire_computer",
                "舰炮射击计算机。顺带解锁弹道辅助。", 12, 2);
        n("radar_eopt", "光电吊舱", "radar", List.of("radar_airborne"),
                36, 28, 1500, 0, NONE, "radar_eopt", "radaraddon:electroopticalpod_2",
                "光电观瞄吊舱。", 17, 1);
        n("radar_disp", "态势屏", "radar", List.of("radar_search"),
                18, 12, 480, 0, NONE, "radar_hud", "radaraddon:sensor_display",
                "传感器屏与 HUD 墙屏，把雷达画到舰桥。", 5, 6);
        n("radar_scope", "观瞄镜", "radar", List.of("radar_nfc"),
                26, 18, 900, 0, NONE, "radar_cscope", "radaraddon:cannon_scope",
                "舰炮瞄准镜、炮队望远镜、潜望镜。", 12, 3);

        r("radar_antenna", "雷达天线", "radar_ant", sen(8, 4, 2), "radaraddon:radar_antenna", 1, 25);
        r("radar_feed", "雷达馈源", "radar_feed", sen(6, 6, 2), "radaraddon:radar_feed", 1, 25);
        r("radar_sonar", "声纳", "radar_sonar", gold(12, 10, 2), "radaraddon:sonar", 1, 45);
        r("radar_gps", "坐标指示器", "radar_gps", gold(10, 12, 4), "radaraddon:coordinate_designator", 1, 50);
        r("radar_cbr", "反炮兵雷达", "radar_cbr", gold(16, 14, 4), "radaraddon:counter_battery_radar", 1, 60);
        r("radar_fueler", "注油机", "radar_fuel", sen(14, 8, 6), "radaraddon:missile_fueler", 1, 50);
        r("radar_nfc", "射击计算机", "radar_nfc", gold(16, 16, 6), "radaraddon:naval_fire_computer", 1, 70);
        r("radar_ballast", "弹道辅助", "radar_nfc", gold(10, 12, 4), "radaraddon:ballistic_assist", 1, 45);
        r("radar_eopt", "光电吊舱", "radar_eopt", gold(12, 14, 4), "radaraddon:electroopticalpod_2", 1, 55);
        r("radar_hud", "传感器屏", "radar_disp", sen(8, 8, 4), "radaraddon:sensor_display", 1, 30);
        r("radar_hmd", "HUD 墙屏", "radar_disp", sen(8, 8, 4), "radaraddon:hud_display", 1, 30);
        r("radar_cscope", "舰炮瞄准镜", "radar_scope", gold(8, 8, 2), "radaraddon:cannon_scope", 1, 35);
        r("radar_btel", "炮队望远镜", "radar_scope", gold(8, 8, 2), "radaraddon:battery_telescope", 1, 35);
        r("radar_cs1", "现代炮镜 I", "radar_scope", sen(8, 6, 2), "radaraddon:cannonscope_1", 1, 30);
        r("radar_cs2", "现代炮镜 II", "radar_scope", sen(10, 8, 2), "radaraddon:cannonscope_2", 1, 32);
        r("radar_peri", "潜望镜", "radar_scope", gold(10, 8, 2), "radaraddon:periscope", 1, 40);
    }

    private static void missilesAir() {
        n("msl_ir", "红外近距", "missile", List.of(),
                14, 10, 240, 0, NONE, "ir_aam", "radaraddon:closemissile_1",
                "近距红外空空弹。顺带解锁空架。", 0, 12);
        n("msl_sarh", "半主动", "missile", List.of("msl_ir"),
                36, 28, 1800, 0, NONE, "sarh_aam", "radaraddon:medium_missile",
                "半主动雷达制导中距弹。", 7, 13);
        n("msl_arh", "主动 FOX-3", "missile", List.of("msl_sarh"),
                90, 70, 21600, 0, NONE, "arh_aam", "radaraddon:far_missile_1",
                "主动雷达远距弹。", 12, 13);
        n("msl_laser", "激光空空", "missile", List.of("msl_ir"),
                28, 20, 900, 0, NONE, "laser_aam", "radaraddon:laser_guided_missile",
                "激光制导空空弹，追光斑。也解锁混装挂架。", 7, 10);
        n("msl_arm", "反辐射", "missile", List.of("msl_arh"),
                80, 60, 10800, 0, NONE, "arm_aam", "radaraddon:arm_missile",
                "反辐射导弹，打正在辐射的雷达。", 16, 13);

        r("ir_aam", "近距红外弹", "msl_ir", war(6, 8, 4), "radaraddon:closemissile_1", 1, 25);
        r("ir_rack", "近距挂架", "msl_ir", sen(8, 4, 2), "radaraddon:close_missile_1rack", 1, 20);
        r("empty_rack", "空挂架", "msl_ir", sen(6, 2, 2), "radaraddon:rack", 1, 15);
        r("sarh_aam", "半主动弹", "msl_sarh", warG(8, 10, 2), "radaraddon:medium_missile", 1, 40);
        r("sarh_rack", "中距挂架", "msl_sarh", sen(10, 4, 2), "radaraddon:medium_missile_rack", 1, 25);
        r("arh_aam", "远程主动弹", "msl_arh", warG(10, 14, 4), "radaraddon:far_missile_1", 1, 55);
        r("arh_rack", "远距挂架", "msl_arh", sen(12, 6, 2), "radaraddon:far_missile_1rack", 1, 30);
        r("laser_aam", "激光空空弹", "msl_laser", warG(8, 8, 2), "radaraddon:laser_guided_missile", 1, 35);
        r("laser_rack", "激光挂架", "msl_laser", sen(10, 6, 2), "radaraddon:laser_guided_missile_rack", 1, 25);
        r("mix_rack", "混装挂架", "msl_laser", sen(12, 6, 4), "radaraddon:mixedrack", 1, 30);
        r("mix_lsr_1", "激光混装 I", "msl_laser", sen(12, 6, 4), "radaraddon:mixedracklasermissile_1", 1, 32);
        r("mix_lsr_2", "激光混装 II", "msl_laser", sen(12, 6, 4), "radaraddon:mixedracklasermissile_2", 1, 32);
        r("mix_lsr_3", "激光混装 III", "msl_laser", sen(12, 6, 4), "radaraddon:mixedracklasermissile_3", 1, 32);
        r("mix_lsr_4", "激光混装 IV", "msl_laser", sen(12, 6, 4), "radaraddon:mixedracklasermissile_4", 1, 32);
        r("arm_aam", "反辐射导弹", "msl_arm", warG(10, 12, 4), "radaraddon:arm_missile", 1, 50);
        r("arm_rack", "反辐射挂架", "msl_arm", sen(12, 6, 2), "radaraddon:arm_missile_rack", 1, 30);
    }

    private static void missilesStrike() {
        n("msl_agm", "空对地", "missile", List.of("msl_ir"),
                40, 30, 2400, 0, NONE, "agm_1", "radaraddon:agmmissile_1",
                "空对地导弹家族。含各型挂架。", 16, 11);
        n("msl_tv", "电视制导", "missile", List.of("msl_agm"),
                50, 40, 3600, 0, NONE, "tv_aam", "radaraddon:tvguidedmissile",
                "人在回路的光学导弹。", 23, 11);
        n("msl_vls", "垂发导弹", "missile", List.of("msl_ir"),
                48, 36, 3600, 0, NONE, "vls_1", "radaraddon:groundmissile_1item",
                "舰/岸垂发。发射前用注油机加油。", 23, 12);
        n("msl_cruise", "巡航导弹", "missile", List.of("msl_agm"),
                90, 70, 14400, 0, NONE, "cruise_item", "radaraddon:cruisemissileitem",
                "远程巡航导弹，GPS 或锁舰。", 23, 10);
        n("msl_ncruise", "核巡航", "missile", List.of("msl_cruise"),
                160, 120, 28800, 0, NONE, "ncruise_item", "radaraddon:nuclearcruisemissileitem",
                "核巡航。晚游戏，材料含钻石。",
                List.of(cost("minecraft:diamond", 2)), 31, 10);
        n("msl_pads", "便携防空", "missile", List.of("msl_ir"),
                18, 12, 400, 0, NONE, "pads_1", "radaraddon:portableantiairmissile",
                "肩射防空 / 反导，以及舰载防空发射单元。", 5, 14);
        n("msl_rkt", "火箭弹", "missile", List.of("msl_ir"),
                16, 12, 360, 0, NONE, "rkt_ammo", "radaraddon:rockets",
                "无制导火箭与远程火箭炮。", 2, 15);
        n("msl_torp", "鱼雷", "missile", List.of("radar_sonar"),
                30, 22, 1200, 0, NONE, "torp_he", "radaraddon:highexplosivetorpedoitem",
                "直航与制导鱼雷。需先研究声纳。", 6, 7);

        r("agm_1", "空对地弹 I", "msl_agm", war(8, 10, 4), "radaraddon:agmmissile_1", 1, 35);
        r("agm_2", "空对地弹 II", "msl_agm", war(9, 11, 4), "radaraddon:agmmissile_2", 1, 38);
        r("agm_3", "空对地弹 III", "msl_agm", warG(10, 12, 2), "radaraddon:agmmissile_3", 1, 42);
        r("agm_4", "空对地弹 IV", "msl_agm", warG(11, 13, 3), "radaraddon:agmmissile_4", 1, 45);
        r("agm_rack", "空对地挂架", "msl_agm", sen(10, 4, 2), "radaraddon:agm_missile_1rack", 1, 25);
        r("agm_rack2", "空对地架 II", "msl_agm", sen(10, 4, 2), "radaraddon:agm_missile_2rack", 1, 25);
        r("agm_rack3", "空对地架 III", "msl_agm", sen(10, 4, 2), "radaraddon:agm_missile_3rack", 1, 25);
        r("agm_rack4", "空对地架 IV", "msl_agm", sen(10, 4, 2), "radaraddon:agm_missile_4rack", 1, 25);
        r("agm_mix", "空对地混装架", "msl_agm", sen(12, 6, 4), "radaraddon:ag_mmissilemixed_rack", 1, 30);
        r("tv_aam", "电视制导弹", "msl_tv", warG(10, 10, 3), "radaraddon:tvguidedmissile", 1, 45);
        r("tv_rack", "电视挂架", "msl_tv", sen(10, 6, 2), "radaraddon:tv_guided_missile_rack", 1, 28);
        r("vls_1", "垂发弹 I", "msl_vls", war(8, 12, 4), "radaraddon:groundmissile_1item", 1, 40);
        r("vls_2", "垂发弹 II", "msl_vls", warG(10, 14, 2), "radaraddon:groundmissile_2item", 1, 48);
        r("vls_3", "垂发弹 III", "msl_vls", warG(12, 16, 4), "radaraddon:groundmissile_3item", 1, 55);
        r("vls_cell", "垂发弹舱 I", "msl_vls", sen(16, 8, 4), "radaraddon:groundmissile_1", 1, 50);
        r("vls_cell2", "垂发弹舱 II", "msl_vls", sen(16, 8, 4), "radaraddon:groundmissile_2", 1, 52);
        r("vls_cell3", "垂发弹舱 III", "msl_vls", sen(16, 8, 4), "radaraddon:groundmissile_3", 1, 55);
        r("vls_head", "垂发头段", "msl_vls", sen(12, 6, 4), "radaraddon:groundmissilelauncherhead", 1, 40);
        r("vls_tail", "垂发尾段", "msl_vls", sen(12, 6, 4), "radaraddon:groundmissilelaunchertail", 1, 40);
        r("cruise_item", "巡航导弹", "msl_cruise", warG(14, 16, 6), "radaraddon:cruisemissileitem", 1, 70);
        r("cruise_block", "巡航弹体", "msl_cruise", sen(18, 10, 4), "radaraddon:cruisemissileblock", 1, 60);
        r("cruise_rack", "巡航挂架", "msl_cruise", sen(14, 8, 4), "radaraddon:cruisemissilerack", 1, 45);
        r("ncruise_item", "核巡航弹", "msl_ncruise", diaWar(16, 20, 2), "radaraddon:nuclearcruisemissileitem", 1, 90);
        r("ncruise_gnd", "岸基核巡航", "msl_ncruise", diaWar(18, 22, 2), "radaraddon:groundnuclearcruisemissileitem", 1, 90);
        r("ncruise_blk", "核巡航弹体", "msl_ncruise", diaRed(20, 16, 1), "radaraddon:nuclearcruisemissile", 1, 80);
        r("ncruise_gblk", "岸基核巡航体", "msl_ncruise", diaRed(20, 16, 1), "radaraddon:groundnuclearcruisemissile", 1, 80);
        r("ncruise_rack", "核巡航挂架", "msl_ncruise", sen(16, 10, 4), "radaraddon:nuclearcruisemissilerack", 1, 55);
        r("pads_1", "便携防空弹", "msl_pads", war(5, 8, 3), "radaraddon:portableantiairmissile", 1, 22);
        r("pads_2", "便携防空 II", "msl_pads", war(6, 9, 3), "radaraddon:portableantiairmissile_2", 1, 26);
        r("pads_launcher", "单兵防空发射器", "msl_pads", sen(8, 4, 2), "radaraddon:portableantiairmissilelauncher", 1, 28);
        r("pads_sam", "便携反导弹", "msl_pads", war(7, 10, 4), "radaraddon:portableantimissilemissile", 1, 30);
        r("pads_cell", "舰载防空单元", "msl_pads", sen(14, 6, 4), "radaraddon:antiairmissilelauncherblock", 1, 40);
        r("pads_left", "防空发射左", "msl_pads", sen(12, 6, 4), "radaraddon:antiairmissilelauncherleft", 1, 38);
        r("pads_right", "防空发射右", "msl_pads", sen(12, 6, 4), "radaraddon:antiairmissilelauncherright", 1, 38);
        r("pads_mix", "混装防空架", "msl_pads", sen(14, 6, 4), "radaraddon:mixedmissilelauncher_h_1", 1, 42);
        r("rkt_ammo", "火箭弹", "msl_rkt", war(4, 10, 2), "radaraddon:rockets", 4, 20);
        r("rkt_pod", "火箭巢", "msl_rkt", sen(8, 4, 2), "radaraddon:rocketpod", 1, 22);
        r("rkt_mpod", "中型火箭巢", "msl_rkt", sen(10, 6, 2), "radaraddon:mediumrocketpod", 1, 28);
        r("rkt_rack", "火箭挂架", "msl_rkt", sen(8, 4, 2), "radaraddon:rocket_rack", 1, 22);
        r("rkt_far_he", "远程爆破火箭", "msl_rkt", war(8, 14, 4), "radaraddon:farrocketsexplosion", 1, 35);
        r("rkt_far_fire", "远程燃烧火箭", "msl_rkt", war(8, 12, 4), "radaraddon:farrocketsfire", 1, 35);
        r("rkt_far_wp", "远程白磷火箭", "msl_rkt", war(8, 12, 4), "radaraddon:farrocketswp", 1, 38);
        r("rkt_far_clu", "远程集束火箭", "msl_rkt", war(9, 14, 4), "radaraddon:farrocketscluster", 1, 40);
        r("rkt_far_lsr", "远程激光火箭", "msl_rkt", warG(10, 12, 2), "radaraddon:farrocketlaserguided", 1, 45);
        r("rkt_far_head", "远程火箭炮头", "msl_rkt", sen(16, 6, 4), "radaraddon:farrocketslauncherhead", 1, 40);
        r("rkt_far_tail", "远程火箭炮尾", "msl_rkt", sen(16, 6, 4), "radaraddon:farrocketslaunchertail", 1, 40);
        r("torp_he", "爆破鱼雷", "msl_torp", war(8, 12, 2), "radaraddon:highexplosivetorpedoitem", 1, 40);
        r("torp_guide", "制导鱼雷", "msl_torp", warG(10, 12, 3), "radaraddon:highexplosiveguidedtorpedoitem", 1, 50);
        r("torp_he_blk", "爆破鱼雷管", "msl_torp", sen(14, 6, 4), "radaraddon:highexplosivetorpedoblock", 1, 45);
        r("torp_gd_blk", "制导鱼雷管", "msl_torp", sen(16, 8, 4), "radaraddon:highexplosiveguidedtorpedoblock", 1, 50);
    }

    private static void bombs() {
        n("bmb_small", "小航弹", "bomb", List.of(),
                10, 8, 180, 0, NONE, "bmb_small", "radaraddon:littlebombitem",
                "轻型航弹。工厂航弹线的起点。", 0, 8);
        n("bmb_he", "航弹", "bomb", List.of("bmb_small"),
                16, 12, 360, 0, NONE, "bmb_he", "radaraddon:bombitem",
                "通用爆破航弹。", 7, 8);
        n("bmb_med", "中航弹", "bomb", List.of("bmb_he"),
                24, 18, 720, 0, NONE, "bmb_med", "radaraddon:medium_bombitem",
                "中型航弹。", 19, 8);
        n("bmb_cluster", "集束航弹", "bomb", List.of("bmb_he"),
                28, 20, 900, 0, NONE, "bmb_clu", "radaraddon:clusterbombitem",
                "集束航弹。", 13, 9);
        n("bmb_fire", "燃烧航弹", "bomb", List.of("bmb_he"),
                22, 16, 600, 0, NONE, "bmb_fire", "radaraddon:fire_bombitem",
                "燃烧航弹。", 14, 7);
        n("bmb_gas", "毒气航弹", "bomb", List.of("bmb_he"),
                22, 16, 600, 0, NONE, "bmb_gas", "radaraddon:gasbombitem",
                "着地铺开毒雾。防毒面具可免。", 16, 7);
        n("bmb_mine", "布雷航弹", "bomb", List.of("bmb_he"),
                24, 16, 720, 0, NONE, "bmb_mine_ap", "radaraddon:airmine_ap_item",
                "凝固汽油弹外形，离地抛洒 30 枚地雷（毒气/高爆/燃烧）。长按挂架打开冷发射菜单调抛洒高度。", 15, 7);
        n("bmb_jdam", "JDAM", "bomb", List.of("bmb_med"),
                48, 36, 2400, 0, NONE, "bmb_jdam1", "radaraddon:jdam_1",
                "GPS / 激光复合制导炸弹。", 23, 7);
        n("bmb_glide", "滑翔炸弹", "bomb", List.of("bmb_jdam"),
                56, 42, 3600, 0, NONE, "bmb_glide", "radaraddon:glidebombitem",
                "远程滑翔炸弹。", 25, 5);
        n("bmb_pen", "钻地航弹", "bomb", List.of("bmb_med"),
                60, 44, 4800, 0, NONE, "bmb_pen", "radaraddon:earthpenetratorbombitem",
                "钻地与高抗航弹。", 27, 8);
        n("bmb_nuke", "核航弹", "bomb", List.of("bmb_jdam", "bmb_pen"),
                180, 140, 28800, 0, NONE, "bmb_nuke", "radaraddon:nuclearbombitem",
                "核航弹。需 JDAM 与钻地都研究完。",
                List.of(cost("minecraft:diamond", 3)), 31, 7);

        r("bmb_small", "小航弹", "bmb_small", war(4, 8, 2), "radaraddon:littlebombitem", 2, 20);
        r("bmb_he", "航弹", "bmb_he", war(6, 12, 2), "radaraddon:bombitem", 1, 25);
        r("bmb_he_rack", "航弹挂架", "bmb_he", sen(8, 4, 2), "radaraddon:bombrack", 1, 20);
        r("bmb_he_mix", "混装航弹架", "bmb_he", sen(10, 6, 2), "radaraddon:mixedbombrack", 1, 26);
        r("bmb_med", "中航弹", "bmb_med", war(8, 14, 3), "radaraddon:medium_bombitem", 1, 32);
        r("bmb_med_rack", "中航弹挂架", "bmb_med", sen(10, 4, 2), "radaraddon:medium_bombrack", 1, 24);
        r("bmb_med_m1", "中航弹混装 I", "bmb_med", sen(12, 6, 2), "radaraddon:mixedmediumbombrack_1", 1, 28);
        r("bmb_med_m2", "中航弹混装 II", "bmb_med", sen(12, 6, 2), "radaraddon:mixedmediumbombrack_2", 1, 28);
        r("bmb_med_m3", "中航弹混装 III", "bmb_med", sen(12, 6, 2), "radaraddon:mixedmediumbombrack_3", 1, 28);
        r("bmb_clu", "集束航弹", "bmb_cluster", war(8, 16, 4), "radaraddon:clusterbombitem", 1, 35);
        r("bmb_clu_rack", "集束挂架", "bmb_cluster", sen(10, 4, 2), "radaraddon:cluster_bombrack", 1, 24);
        r("bmb_clu_blk", "集束弹体", "bmb_cluster", sen(12, 6, 2), "radaraddon:clusterbombblock", 1, 30);
        r("bmb_fire", "燃烧航弹", "bmb_fire", war(6, 10, 4), "radaraddon:fire_bombitem", 1, 28);
        r("bmb_fire_rk", "燃烧挂架", "bmb_fire", sen(8, 4, 2), "radaraddon:fire_bombrack", 1, 22);
        r("bmb_fire_blk", "燃烧弹体", "bmb_fire", sen(10, 4, 2), "radaraddon:fire_bomb", 1, 26);
        r("bmb_gas", "毒气航弹", "bmb_gas", war(6, 10, 4), "radaraddon:gasbombitem", 1, 28);
        r("bmb_gas_rk", "毒气挂架", "bmb_gas", sen(8, 4, 2), "radaraddon:gasbombrack", 1, 22);
        r("bmb_gas_blk", "毒气弹体", "bmb_gas", sen(10, 4, 2), "radaraddon:gasbomb", 1, 26);
        r("bmb_mine_ap", "毒气布雷航弹", "bmb_mine", war(6, 10, 4), "radaraddon:airmine_ap_item", 1, 30);
        r("bmb_mine_at", "高爆布雷航弹", "bmb_mine", war(8, 12, 4), "radaraddon:airmine_at_item", 1, 32);
        r("bmb_mine_fi", "燃烧布雷航弹", "bmb_mine", war(6, 10, 6), "radaraddon:airmine_fire_item", 1, 30);
        r("bmb_mine_apr", "毒气布雷挂架", "bmb_mine", sen(8, 4, 2), "radaraddon:airmine_ap_rack", 1, 22);
        r("bmb_mine_atr", "高爆布雷挂架", "bmb_mine", sen(8, 4, 2), "radaraddon:airmine_at_rack", 1, 22);
        r("bmb_mine_fir", "燃烧布雷挂架", "bmb_mine", sen(8, 4, 2), "radaraddon:airmine_fire_rack", 1, 22);
        r("bmb_jdam1", "JDAM I", "bmb_jdam", warG(10, 12, 3), "radaraddon:jdam_1", 1, 45);
        r("bmb_jdam2", "JDAM II", "bmb_jdam", warG(12, 14, 4), "radaraddon:jdam_2", 1, 50);
        r("bmb_jdam_rk", "JDAM 挂架", "bmb_jdam", sen(12, 6, 2), "radaraddon:jdam_1rack", 1, 30);
        r("bmb_jdam_rk2", "JDAM 挂架 II", "bmb_jdam", sen(12, 6, 2), "radaraddon:jdam_2rack", 1, 32);
        r("bmb_jdam_m1", "JDAM 混装 I", "bmb_jdam", sen(14, 6, 2), "radaraddon:mixedjdamrack_1", 1, 34);
        r("bmb_jdam_m2", "JDAM 混装 II", "bmb_jdam", sen(14, 6, 2), "radaraddon:mixedjdamrack_2", 1, 34);
        r("bmb_jdam_m3", "JDAM 混装 III", "bmb_jdam", sen(14, 6, 2), "radaraddon:mixedjdamrack_3", 1, 34);
        r("bmb_glide", "滑翔炸弹", "bmb_glide", warG(12, 12, 4), "radaraddon:glidebombitem", 1, 50);
        r("bmb_glide_rk", "滑翔挂架", "bmb_glide", sen(12, 6, 2), "radaraddon:glidebombrack", 1, 30);
        r("bmb_glide_m1", "滑翔混装 I", "bmb_glide", sen(14, 6, 2), "radaraddon:mixedglidebomb_1", 1, 34);
        r("bmb_glide_m2", "滑翔混装 II", "bmb_glide", sen(14, 6, 2), "radaraddon:mixedglidebomb_2", 1, 34);
        r("bmb_glide_m3", "滑翔混装 III", "bmb_glide", sen(14, 6, 2), "radaraddon:mixedglidebomb_3", 1, 34);
        r("bmb_pen", "钻地航弹", "bmb_pen", warG(12, 14, 4), "radaraddon:earthpenetratorbombitem", 1, 55);
        r("bmb_pen_rk", "钻地挂架", "bmb_pen", sen(14, 6, 2), "radaraddon:earthpenetratorbombrack", 1, 32);
        r("bmb_hr", "高抗航弹", "bmb_pen", warG(12, 12, 4), "radaraddon:highresistancebomb", 1, 50);
        r("bmb_hr_rk", "高抗挂架", "bmb_pen", sen(14, 6, 2), "radaraddon:highresistancebombrack", 1, 32);
        r("bmb_nuke", "核航弹", "bmb_nuke", diaWar(16, 24, 3), "radaraddon:nuclearbombitem", 1, 90);
        r("bmb_nuke_rk", "核航弹挂架", "bmb_nuke", sen(16, 8, 4), "radaraddon:nuclearbombrack", 1, 50);
    }

    private static void ecm() {
        n("ecm_esm", "电子支援ESM", "ecm", List.of("radar_search"),
                16, 12, 300, 0, NONE, "ecm_esm", "radaraddon:esm",
                "电子支援措施，侦收敌方辐射。", 5, 5);
        n("ecm_rwr", "导弹预警ECM", "ecm", List.of("ecm_esm"),
                24, 18, 720, 0, NONE, "ecm_rwr", "radaraddon:missile_warning",
                "来袭导弹告警。", 8, 5);
        n("ecm_cm", "热诱弹", "ecm", List.of("ecm_rwr"),
                20, 14, 480, 0, NONE, "ecm_cm_lnch", "radaraddon:countermeasurelauncher",
                "箔条/热焰诱饵发射器与弹药。", 10, 5);
        n("ecm_smoke", "烟幕弹", "ecm", List.of("ecm_esm"),
                14, 10, 300, 0, NONE, "ecm_smk_lnch", "radaraddon:smokelaunchersanxing",
                "烟幕发射器与弹药。", 7, 4);
        n("ecm_ciws", "近防炮", "ecm", List.of("ecm_rwr", "radar_track"),
                56, 40, 3600, 0, NONE, "ecm_ciws", "radaraddon:ciws",
                "近防炮，末端硬杀伤。需预警与跟踪雷达。", 10, 3);
        n("ecm_gun", "舰炮特种弹", "ecm", List.of("radar_nfc"),
                36, 28, 1800, 0, NONE, "ecm_guided", "radaraddon:guided_shell",
                "制导炮弹、舰炮导弹、子母弹。需射击计算机。", 17, 2);
        n("ecm_spec", "软杀伤弹", "ecm", List.of("ecm_gun"),
                40, 30, 2400, 0, NONE, "ecm_gas", "radaraddon:gas_shell",
                "毒气弹、照明弹、火箭增程弹。", 17, 3);

        r("ecm_esm", "ESM", "ecm_esm", gold(10, 12, 2), "radaraddon:esm", 1, 35);
        r("ecm_rwr", "导弹预警", "ecm_rwr", gold(12, 10, 2), "radaraddon:missile_warning", 1, 40);
        r("ecm_cm_lnch", "诱饵发射器", "ecm_cm", sen(10, 6, 2), "radaraddon:countermeasurelauncher", 1, 30);
        r("ecm_cm_ammo", "热诱弹", "ecm_cm", war(4, 8, 4), "radaraddon:countermeasureammo", 4, 18);
        r("ecm_smk_lnch", "烟幕发射器", "ecm_smoke", sen(8, 4, 2), "radaraddon:smokelaunchersanxing", 1, 25);
        r("ecm_smk_mix", "复合烟幕器", "ecm_smoke", sen(12, 6, 4), "radaraddon:multiplesmokelauncherfuhe", 1, 32);
        r("ecm_smk_shs", "沙色烟幕器", "ecm_smoke", sen(12, 6, 4), "radaraddon:multiplesmokelauncherfuheshase", 1, 32);
        r("ecm_smk_ammo", "烟幕弹", "ecm_smoke", war(3, 6, 2), "radaraddon:smokelauncherammo", 8, 16);
        r("ecm_ciws", "近防炮", "ecm_ciws", gold(20, 16, 8), "radaraddon:ciws", 1, 75);
        r("ecm_guided", "制导炮弹", "ecm_gun", gold(10, 12, 4), "radaraddon:guided_shell", 1, 45);
        r("ecm_cmsl", "舰炮导弹", "ecm_gun", warG(10, 12, 4), "radaraddon:cannon_missile", 1, 50);
        r("ecm_clush", "子母炮弹", "ecm_gun", war(10, 14, 4), "radaraddon:cluster_munition", 1, 48);
        r("ecm_gas", "毒气弹", "ecm_spec", gold(8, 14, 4), "radaraddon:gas_shell", 1, 45);
        r("ecm_illum", "照明弹", "ecm_spec", sen(8, 8, 4), "radaraddon:illumination_shell", 1, 35);
        r("ecm_rap", "增程弹", "ecm_spec", warG(10, 12, 2), "radaraddon:rap_shell", 1, 42);
    }

    private static List<TechCatalog.Cost> sen(int iron, int red, int copper) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:redstone", red), cost("minecraft:copper_ingot", copper));
    }

    private static List<TechCatalog.Cost> gold(int iron, int red, int goldN) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:redstone", red), cost("minecraft:gold_ingot", goldN));
    }

    private static List<TechCatalog.Cost> war(int iron, int gp, int red) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:gunpowder", gp), cost("minecraft:redstone", red));
    }

    private static List<TechCatalog.Cost> warG(int iron, int gp, int goldN) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:gunpowder", gp), cost("minecraft:gold_ingot", goldN));
    }

    private static List<TechCatalog.Cost> diaRed(int iron, int red, int diamond) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:redstone", red), cost("minecraft:diamond", diamond));
    }

    private static List<TechCatalog.Cost> diaWar(int iron, int gp, int diamond) {
        return List.of(cost("minecraft:iron_ingot", iron), cost("minecraft:gunpowder", gp), cost("minecraft:diamond", diamond));
    }

    private static void n(String id, String name, String branch, List<String> pre,
                          int cheque, int rp, int time, int quest, TechCatalog.QuestKind q,
                          String recipeId, String icon, String blurb, int col, int row) {
        node(id, name, branch, pre, cheque, rp, time, quest, q, recipeId, icon, blurb, "", List.of(), col, row);
    }

    private static void n(String id, String name, String branch, List<String> pre,
                          int cheque, int rp, int time, int quest, TechCatalog.QuestKind q,
                          String recipeId, String icon, String blurb, List<TechCatalog.Cost> mats, int col, int row) {
        node(id, name, branch, pre, cheque, rp, time, quest, q, recipeId, icon, blurb, "", mats, col, row);
    }

    private static void r(String id, String name, String tech, List<TechCatalog.Cost> in, String out, int n, int sec) {
        recipe(id, name, tech, in, out, n, sec);
    }
}
