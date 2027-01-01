package com.yourname.radaraddon.campaign.city;

/** CITY-1 planner parameters (blocks). Streets that tanks use have a 9-wide carriageway (user 10-31: tanks need 8 or more). */
public final class CityParams {
    /** New sites scale by area: round(120 * sqrt(10)) and round(300 * sqrt(5)). */
    public static final int TOWN_RADIUS = 380;
    public boolean trunkStreets;
    public boolean trunkEntrance;
    public int radius = 120; // preserve standalone previews and legacy defaults
    /**
     * Carriageway half width and pavement width each side, for main and side streets. CITY-46 (user 11-17 "扩大街道 还是感觉街道不够宽
     * 导致ai坦克之类的寻路困难"): 2 * 5 + 1 = 11 and 2 (15 wall to wall; was 9 and 1, 11: a tank's centre had a band of 3 to keep to).
     */
    public int streetHalf = 5, pavement = 2;
    /** CITY-32 (user 11-09 "需要扩宽主街道 目前的主街道太窄了"): the main street's carriageway half width (CITY-46: 2 * 7 + 1 = 15, with its pavements 19; was 13, 15). */
    public int mainHalf = 7;
    /** Longest climb a street may make: one block in four (tanks, as on the roads). */
    public double maxGrade = 0.25;
    /** A street stops where it would stand more than this above or below the ground. */
    public int streetCut = 11;   // CITY-8: real hills (was 8)
    /** Side streets grow from the main street every this many blocks, up to branchSteps steps of 3 blocks. */
    public int branchEvery = 44, branchSteps = 18;   // CITY-46: 44 (was 40): the side streets 4 wider, the blocks between them as deep
    /** Central square half size. */
    public int plaza = 7;
    /** A lot is used only where its ground lies within these of the floor. */
    public int maxFill = 7, maxCut = 8;   // CITY-8: real hills; deeper lots stand on masonry terraces
    /** Free ground round what is built is sloped 1:1 within blendRadius; more than blendFill/blendCut gets a retaining wall. */
    public int blendRadius = 6, blendFill = 4, blendCut = 5;
    /** CITY-7: streets on a north-south / east-west grid (lots are compass-square: street walls close up). */
    public boolean grid = true;
    /**
     * CITY-26: the town's ground is graded first to this slope (blocks up per block across, at most 1/2: neighbours a block apart at
     * most; a block in three: the streets, a block in four for the tanks, follow it up a hill - the peaks' capital site has 598
     * houses, graded to a block in two 134), the ring of gradeRim outside the radius held as it lies; its streets climb up to
     * gradeStreet, and the free ground round what is built is sloped out to gradeBlend (no wall short of it).
     */
    public double gradeSlope = 0.34, gradeStreet = 0.25;
    public int gradeRim = 16, gradeBlend = 24;
    /** Lamp posts every this many blocks along a street, both sides. */
    public int lampEvery = 12;

    /** Test-only mutation switch (0 = production): each re-creates one wrong behaviour so a check can prove it fails. */
    public int mutation;
    public static final int MUT_NO_GRADE = 1, MUT_NARROW = 2, MUT_DOOR_BACK = 3, MUT_OVERLAP = 4, MUT_IGNORE_BLOCKED = 5, MUT_SPARSE = 6, MUT_NO_HARBOUR = 7,
            MUT_NO_NAVAL = 8, MUT_DOCK_OPEN = 9,
            /** CITY-6: template block states are stamped as written for a north-facing lot (not turned with the lot). */
            MUT_NO_TURN = 10,
            /** CITY-7: one pass of lots at full template depth (gaps in the street walls stay open, as before). */
            MUT_NO_INFILL = 11,
            /** CITY-7: winding streets at any heading, as before the grid. */
            MUT_ORGANIC = 12,
            /** CITY-7: no landmarks or infrastructure (church, park, tram line and stops, factories, street-corner details). */
            MUT_NO_LANDMARKS = 13,
            /** CITY-8: no quays, barges or bridges: streets stop short of the water, a river splits the city (as before). */
            MUT_NO_WATERFRONT = 14,
            /** CITY-9: every turned house of one design, templates repeated next to each other (no variety). */
            MUT_MONOTONE = 15,
            /** CITY-10: the templates in their own colours, no gardens, one road and square paving everywhere. */
            MUT_PLAIN_GROUNDS = 16,
            /** CITY-11: no identity - no walls, no signature landmark, no extra mills, no gasworks; the plain style everywhere. */
            MUT_NO_IDENTITY = 17,
            /** CITY-12: one skyline everywhere - the first design of every landmark, limes only. */
            MUT_ONE_SKYLINE = 18,
            /** CITY-15: a turned house's door on any front wall cell (a corner, a step of a slanting front): a wall behind it, a way round it. */
            MUT_CORNER_DOOR = 19,
            /** CITY-15: turned houses left as empty shells (floors but no stair, no furniture) and back doors kept onto walls. */
            MUT_EMPTY_HOUSES = 20,
            /** CITY-16: streets joined as laid - pockets of earth at junctions, rises without slabs, earth faces under raised streets and lots. */
            MUT_ROUGH_JOINS = 21,
            /** CITY-17 (user 11-03 "城市也要增加一个必定有的建筑 火车站"): no railway station. */
            MUT_NO_STATION = 22,
            /** CITY-19 (user 11-04 "参考二战珍珠港再来点建筑和设施"): the naval base street keeps the ordinary harbour houses. */
            MUT_NO_NAVY_YARD = 23,
            /** CITY-19 (user 11-04 "这土和草方块没清理掉"): the slopes blended over a dug haven (earth hanging over its water). */
            MUT_BLEND_HAVEN = 24,
            /** CITY-20 (user 11-04 "希望港口能更大一点"): the port as it was - a 5-wide pier, havens to 20 x 18, no base pier or moorings. */
            MUT_SMALL_PORT = 25,
            /** CITY-21 (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场"): the capital without its airport. */
            MUT_NO_AIRPORT = 26,
            /** CITY-22 (user 11-04 "然后再丰富一下机场的设施"): the airport without its facilities (hangars, depot, fire station, flak...) nor
             *  (CITY-23, "正好把航站楼里面的内购做一下") the terminal's furnishing. */
            MUT_BARE_AIRPORT = 27,
            /** CITY-21 §11 (user 11-04 "积极主动去改地形 改地形也要专门训练"): the airport's field levelled with no banks round it (a wall). */
            MUT_NO_BANKS = 28,
            /** CITY-24 (user 11-05 "首都带一个中央广场 一个地标 类似于巴黎一样 或者柏林"): the capital with the plain square - no round square,
             *  no landmark, no avenues, the main street grown as in any town. */
            MUT_NO_ETOILE = 29,
            /** CITY-25 (user 11-05 "城内街道还需要一部分的防空建筑 比如说防空炮阵地 使用cbc的大炮装饰 还要加上沙袋掩体之类的"): the capital
             *  without its anti-aircraft positions. */
            MUT_NO_FLAK = 30,
            /** CITY-26 (user 11-05 "我更希望你是把山平缓一点 然后在上面盖有坡度的街道"): the ground as it lies, not graded first. */
            MUT_NO_GRADING = 31,
            /** CITY-26 (user 11-05 "如果是湖泊的话也就是围起来加上栏杆罢了"): the shores of the town's water left as they lie. */
            MUT_OPEN_SHORES = 32,
            /** CITY-26 (user 11-05, in the game: "这里曾经是山顶 所以有些草和花还悬浮在空中"): ground cut or filled without its plants cleared. */
            MUT_LEAVE_PLANTS = 33,
            /** CITY-27 (user 11-05 "识别这个海湾或者说入海口水体来建造大型港口"): no great port on a bay or an estuary (the one pier). */
            MUT_NO_GREAT_PORT = 34,
            /** CITY-28 (user 11-05 "港口接铁路"): the great port without its freight line off the station's track. */
            MUT_NO_FREIGHT = 35,
            /** CITY-29 (user 11-05 "两层码头 + 游艇码头"): the quay one ramp from the water to the port street, not two levels. */
            MUT_ONE_LEVEL_QUAY = 36,
            /** CITY-29: no marina. */
            MUT_NO_MARINA = 37,
            /** CITY-30 (user 11-05 "按地形换城的风格"): the town's colours by its province alone, not by its ground. */
            MUT_NO_TERRAIN_STYLE = 38,
            /** CITY-31 (user 11-05 "开始做自动刷出了"): a town for a player sited anywhere in his zone, not near him. */
            MUT_TOWN_ANYWHERE = 39,
            // PL-016 S4a: anti-aircraft positions in the capital only (as before S4a); a gun's muzzle taken at its barrel's top block
            MUT_FLAK_CAPITAL_ONLY = 40, MUT_MUZZLE_ON_BARREL = 41,
            /** CITY-32: the main street as narrow as the others again. */
            MUT_NARROW_MAIN = 42,
            /** CITY-34: the capital's edge a circle again (every avenue to the radius); the grade over the whole disc again. */
            MUT_ROUND_EDGE = 43, MUT_ROUND_GRADE = 44,
            /** CITY-34: a tram's span wire wherever the street goes, masts or none (over the capital's square). */
            MUT_LOOSE_SPAN = 45,
            /** CITY-34: no fields round the town (the fringe as it lay). */
            MUT_NO_FARMS = 46,
            /** CITY-36: no nature round the town; nature over the town's ground too; every town's nature temperate; earthworks in grass. */
            MUT_NO_NATURE = 47, MUT_NATURE_ANYWHERE = 48, MUT_ONE_CLIMATE = 49, MUT_GRASS_TURF = 50,
            /** CITY-37: no building sites; a site's scaffold without its posts; a site's pit not shored. */
            MUT_NO_SITES = 51, MUT_LOOSE_SCAFFOLD = 52, MUT_UNSHORED_PIT = 53,
            /** CITY-38: no high buildings. */
            MUT_NO_TOWERS = 54,
            /** CITY-39: no gap streets (the ground far from every street left as it is). */
            MUT_NO_GAP_STREETS = 55,
            /** CITY-39: a ravine graded as ground (its cone of cut round it), not filled first. */
            MUT_RAVINE_CONE = 56,
            /** CITY-40: side streets laid however near another runs alongside (blocks a single row of houses deep). */
            MUT_THIN_BLOCKS = 57,
            /** CITY-40: no door bay on a turned house's staircase front (a diagonal street's houses refused). */
            MUT_NO_DOOR_BAY = 58,
            /** CITY-41: no yard buildings. */
            MUT_NO_YARDS = 59,
            /** CITY-41: the yard buildings without their paths to the street. */
            MUT_YARD_NO_PATH = 60,
            /** CITY-42: no big buildings (department stores, blocks of flats, mill). */
            MUT_NO_GRAND = 61,
            /** CITY-42: the department store not kept to a corner (no crossing looked for, its round always at u = 0). */
            MUT_GRAND_NO_CORNER = 62,
            /** CITY-44: no showpieces (CityArt: the Gothic store, the theatre, the House of Specialists, the elevator, the cathedral). */
            MUT_NO_ART = 63,
            /** CITY-43: the templates' patches not stamped (old templates dark inside, banners on air, lanterns hung from nothing). */
            MUT_NO_LIGHTS = 64,
            /** CITY-45: the capital's ruins built whole (its mill and a block of flats as any town's), its theatre and cathedral without their squares. */
            MUT_NO_RUINS = 65,
            /** CITY-46: the streets as narrow as before (carriageways 9 and 13, pavements 1: 11 and 15 wall to wall). */
            MUT_NARROW_STREETS = 66;
    /**
     * The planner version the town is planned as (CityPlanner.forVersion sets an older town's): CITY-34 (v40, user 11-12 "城市边缘的
     * 过渡问题 ... 首都最明显"): the ground nothing is built on given back as it lay (the grade follows the town, not its radius), the
     * capital's edge in lobes, a tram's span wire only where both its masts stand ("电车的铁轨上放的电线莫名其妙在地标上悬空").
     */
    public int version = CityPlanner.VERSION;
    /**
     * CITY-36 (user 11-13 "研究一下怎么做自然景观"): the climate of the land round the town (CityNature.CLIMATES: from the biomes
     * round its site in the game, CampaignCityClimate) - its fringe's trees, reeds, rocks, its earthworks' turf, its hedges (v42).
     */
    public int climate = CityNature.TEMPERATE;
    /** CITY-8: longest river a bridge crosses (water width), and how far beyond the far bank the city goes on. */
    public int bridgeSpan = 40;
    /** CITY-11: the province (the campaign zone) whose style the town takes; -1: by the map region it lies in. */
    public int province = -1;
    public int citySlot = -1; // Campaign zone, for the local civic crest.
    /**
     * CITY-21 (user 11-04 "太小了 可能跑道就要300格 40宽", one capital per world): the capital - a town of CAPITAL_RADIUS with the
     * airport (v52 full-size runway 1000 x 40, legacy 300 x 40) in its outer ring. The campaign makes zone 0's town the capital when a site there has room.
     */
    public boolean capital;
    /**
     * CITY-24 (user 11-05 "房子数可以更大一点"): 260, was 230 - the airport sits further out, the town round the square has the room.
     * CITY-34 (user 11-12 "那其实可以把范围再扩大"): 300 - the round rings only round the old town, a grid of blocks beyond them out
     * to an uneven edge. A capital keeps the radius it was saved with (CampaignCityData), so one sited before is planned as it was.
     */
    public static final int CAPITAL_RADIUS = 671;
    /**
     * CITY-24: a saved town of this radius or more is the capital (230 before CITY-24, 260 since; a market town grows to
     * 120 x CitySiting.MAX_GROWTH = 174 at most): a capital sited before keeps its airport.
     */
    public static final int CAPITAL_SAVED = 200;

    // Old capitals span 200..300. New towns span 380..551 including terrain compensation.
    public static boolean capitalRadius(int radius) {
        return radius >= CAPITAL_SAVED && radius < TOWN_RADIUS || radius >= CAPITAL_RADIUS;
    }

    public boolean mut(int m) {
        return mutation == m;
    }

    public CityParams copy() {
        CityParams p = new CityParams();
        p.trunkStreets = trunkStreets;
        p.trunkEntrance = trunkEntrance;
        p.radius = radius; p.streetHalf = streetHalf; p.mainHalf = mainHalf; p.pavement = pavement; p.maxGrade = maxGrade; p.streetCut = streetCut;
        p.branchEvery = branchEvery; p.branchSteps = branchSteps; p.plaza = plaza; p.maxFill = maxFill; p.maxCut = maxCut;
        p.blendRadius = blendRadius; p.blendFill = blendFill; p.blendCut = blendCut; p.lampEvery = lampEvery; p.grid = grid; p.bridgeSpan = bridgeSpan; p.mutation = mutation; p.province = province; p.capital = capital;
        p.gradeSlope = gradeSlope; p.gradeStreet = gradeStreet; p.gradeRim = gradeRim; p.gradeBlend = gradeBlend;
        p.version = version; p.climate = climate; p.citySlot = citySlot;
        return p;
    }
}
