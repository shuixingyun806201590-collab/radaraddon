package com.yourname.radaraddon.campaign.city;

import java.util.Random;

/**
 * CITY-11 (user 11-03 "怎么让玩家更有探索的感觉 并且每个地点的城市有特色"): who a town is.
 * <ul>
 * <li>Its province (the campaign zone, or the map region it lies in): a regional style the towns of that part of the world share -
 * Holland's red brick under dark tiles and stepped gables, Zeeland's yellow brick and white plaster under clay pantiles and bell
 * gables, Friesland's dark clinker under red pantiles and spout gables, Limburg's grey stone and cream under blackstone and neck
 * gables. A town follows its province's colours most of the time and varies within them by its seed.</li>
 * <li>Its kind, by where it stands: a port on the sea, a trading town on a river, a fortress town walled on the hills, a market
 * town with its windmills on the plain, and in Limburg's coal country an industrial town. Each has its own landmark that shows
 * from afar (a lighthouse, a great spire, the walls and a spire, mills, a gasworks with its chimney).</li>
 * <li>Its name, Dutch-sounding, from its seed (the same seed, the same name; nothing stored), its ending by its kind.</li>
 * </ul>
 */
public final class CityIdentity {
    private CityIdentity() {
    }

    public static final String[] PROVINCES = {"holland", "zeeland", "friesland", "limburg"};
    public static final String[] PROVINCES_ZH = {"荷兰省", "泽兰", "弗里斯兰", "林堡"};
    /** Per province: the turned houses' two main palettes (CityAngled.PALETTES), the templates' wall, roof (CityPlanner.WALLS,
     *  ROOFS_T), quartz trim, the favourite gable (CityAngled.ROOFS), the road. */
    static final int[][] PALETTES = {{0, 1}, {2, 3}, {5, 8}, {6, 4}};
    static final int[] WALL = {0, 2, 1, 0}, ROOF = {0, 3, 3, 1}, GABLE = {CityAngled.STEPPED, CityAngled.BELL, CityAngled.SPOUT, CityAngled.NECK}, ROAD = {0, 1, 1, 2};
    static final boolean[] QUARTZ = {false, true, true, false};

    /**
     * CITY-12 (user 11-03 "继续多样化升级"): per province the town tower, lighthouse, mill, water tower and street tree it builds
     * most (first) and otherwise (second): Holland's stacked lanterns and tower mills under limes, Zeeland's spires and post
     * mills under elms, Friesland's saddlebacks and smock mills under poplars, Limburg's helmets and post mills under cherries.
     */
    static final int[][] TOWER = {{CityLandmarks.LANTAARN, CityLandmarks.SPITS}, {CityLandmarks.SPITS, CityLandmarks.KOEPEL}, {CityLandmarks.ZADELDAK, CityLandmarks.SPITS}, {CityLandmarks.KOEPEL, CityLandmarks.LANTAARN}};
    static final int[][] LIGHT = {{CityLandmarks.ROODWIT, CityLandmarks.VIERKANT}, {CityLandmarks.VIERKANT, CityLandmarks.ROODWIT}, {CityLandmarks.GIETIJZER, CityLandmarks.ROODWIT}, {CityLandmarks.ROODWIT, CityLandmarks.GIETIJZER}};
    static final int[][] MILL = {{CityAngled.STELLING, CityAngled.ACHTKANT}, {CityAngled.STELLING, CityAngled.STANDERD}, {CityAngled.ACHTKANT, CityAngled.STELLING}, {CityAngled.STANDERD, CityAngled.STELLING}};
    static final int[][] WATER = {{CityAngled.BAKSTEEN, CityAngled.BETON}, {CityAngled.BAKSTEEN, CityAngled.WSQUARE}, {CityAngled.WSQUARE, CityAngled.BAKSTEEN}, {CityAngled.BETON, CityAngled.WSQUARE}};
    public static final String[] TREES = {"linde", "iep", "populier", "sierkers"};
    public static final int LINDE = 0, IEP = 1, POPULIER = 2, SIERKERS = 3;
    static final int[][] TREE = {{LINDE, IEP}, {IEP, POPULIER}, {POPULIER, LINDE}, {SIERKERS, LINDE}};

    /** The first of a province's pair two times in three, by the town's seed (salt: which choice). */
    static int pick(int[][] table, int province, long seed, int salt) {
        return table[province][CityFort.hash(seed, province, 900 + salt, 17) < 0.67 ? 0 : 1];
    }

    /**
     * CITY-30 (user 11-05 "按地形换城的风格"): the town's style by its ground, over its province's (the province keeps its name, its
     * skyline's designs): a hill town (its ground spread over 18) grey stone and cream under dark blackstone, neck gables, basalt
     * setts, elms; a town on the sea white plaster and yellow brick under red clay, bell gables, quartz trim, clinker, poplars; a
     * river town red brick and white-trimmed brick under dark tiles, stepped gables, setts, limes; a plain town its province's.
     * Each attribute most of the time (STYLE_ODDS), so two towns of one ground still differ.
     */
    public static final String[] STYLES = {"plain", "hill", "coast", "river"};
    public static final String[] STYLES_ZH = {"平原", "山城：石砌、黑瓦、颈式山墙", "海滨：白灰黄砖、红瓦、钟形山墙", "河港：红砖、深色瓦、阶梯山墙"};
    public static final int PLAIN = 0, HILL = 1, COAST = 2, RIVER = 3;
    /** Per style (plain unused): the turned houses' two main palettes (CityAngled.PALETTES), the templates' wall (CityPlanner.WALLS,
     *  3 stone brick), roof (ROOFS_T), quartz trim, gable, road, street trees. */
    static final int[][] STYLE_PALETTES = {{}, {6, 4}, {3, 2}, {0, 1}};
    static final int[] STYLE_WALL = {0, 3, 2, 0}, STYLE_ROOF = {0, 1, 3, 0}, STYLE_GABLE = {0, CityAngled.NECK, CityAngled.BELL, CityAngled.STEPPED}, STYLE_ROAD = {0, 2, 1, 0};
    static final boolean[] STYLE_QUARTZ = {false, false, true, false};
    static final int[][] STYLE_TREE = {{}, {IEP, SIERKERS}, {POPULIER, IEP}, {LINDE, POPULIER}};
    static final double STYLE_ODDS = 0.85;

    /** The style of a town's ground: the hills (a spread over 18) first, then a river, then the sea; else the plain. */
    static int style(boolean river, boolean sea, int relief) {
        return relief > 18 ? HILL : river ? RIVER : sea ? COAST : PLAIN;
    }

    public static final String[] TYPES = {"port", "trade", "fortress", "market", "industry"};
    public static final String[] TYPES_ZH = {"港口城", "商贸城", "要塞城", "集镇", "工业城"};
    public static final int PORT = 0, TRADE = 1, FORTRESS = 2, MARKET = 3, INDUSTRY = 4;

    /** Four interleaved cultural regions, with jittered centres to avoid straight borders.
     * No survey order, game time, or slot number enters a region's identity. */
    public static int mainlandProvince(long world, int x, int z) {
        int size = 4608, a = Math.floorDiv(x, size), b = Math.floorDiv(z, size);
        long best = Long.MAX_VALUE;
        int province = 0;
        for (int i = a - 1; i <= a + 1; i++) for (int j = b - 1; j <= b + 1; j++) {
            long key = CitySites.mix(world, i, j);
            long dx = (long)i * size + size / 2 + (key & 2047) - 1024 - x;
            long dz = (long)j * size + size / 2 + ((key >>> 16) & 2047) - 1024 - z;
            long dist = dx * dx + dz * dz;
            if (dist < best) {
                best = dist;
                province = ((i & 1) + 2 * (j & 1) + (int)world) & 3;
            }
        }
        return province;
    }

    /** Terrain and access to shipping influence the economy independently of the palette. */
    static int role(boolean river, boolean sea, int relief, int province, long seed) {
        if (!river && relief > 18) return FORTRESS;
        int roll = Math.floorMod(CitySites.mix(seed, 54, 37), 100);
        int industry = (river ? 29 : sea ? 34 : 17) + (province == 3 ? 20 : 0);
        if (roll < industry) return INDUSTRY;
        if (river || sea && roll < 83) return TRADE;
        return MARKET;
    }

    /** The province: the campaign zone's, or by the 1024-block region the town lies in. */
    static int province(CityParams p, int cx, int cz) {
        if (p.province >= 0) return p.province % PROVINCES.length;
        return Math.floorMod(Math.floorDiv(cx, 1024) * 7 + Math.floorDiv(cz, 1024) * 13, PROVINCES.length);
    }

    /**
     * The town's kind from its ground: a river a trading town, broken hills (a 10th-90th percentile spread of the ground over 18)
     * a fortress, else a market town; in Limburg a river or plain town is an industrial one. The river comes before the hills.
     * CITY-14 (user 11-03 "那就默认每个城都有个港口就行"): the sea makes no kind - every town on the sea has its harbour and its
     * lighthouse besides its kind's works (the campaign sites its towns on the coast mostly: one world's four came out four ports
     * with four like lighthouses); "port" is kept in TYPES only as the harbour name endings.
     */
    static int kind(boolean river, boolean sea, int relief, int province) {
        if (river) return province == 3 ? INDUSTRY : TRADE;   // a river town in the hills still lives by its river
        if (relief > 18) return FORTRESS;
        return province == 3 ? INDUSTRY : MARKET;
    }

    /** "集镇 · 荷兰省" for a kind and province id (as a plan or {@link CityPlanner#who} gives them); "" for unknown ids. */
    public static String zh(String kind, String province) {
        int k = java.util.Arrays.asList(TYPES).indexOf(kind), p = java.util.Arrays.asList(PROVINCES).indexOf(province);
        return k < 0 || p < 0 ? "" : TYPES_ZH[k] + " · " + PROVINCES_ZH[p];
    }

    /**
     * As above; the capital "首都 · 泽兰" whatever kind its ground gave it (in the game, user 11-05 "这个显示把首都说成集镇了": its
     * kind, from its ground, still names it and picks its works).
     */
    public static String zh(String kind, String province, boolean capital) {
        int p = java.util.Arrays.asList(PROVINCES).indexOf(province);
        return capital && p >= 0 ? "首都 · " + PROVINCES_ZH[p] : zh(kind, province);
    }

    private static final String[] HEADS = {"Ber", "Bro", "Del", "Gar", "Hel", "Kor", "Lin", "Mar", "Nor", "Ols", "Ros", "Schel", "Ste", "Vel", "Wes", "Zwa",
            "Ame", "Bree", "Dui", "Ede", "Ger", "Hoog", "Lee", "Mid", "Oos", "Rij", "Sloot", "Ter", "Vlie", "Wier", "Gaas", "Kat", "Lop", "Ny", "Sto", "Waal"};
    private static final String[] MIDS = {"", "", "", "en", "er", "ke", "in", "el", "e"};
    private static final String[][] ENDS = {
            {"haven", "sluis", "zijl", "duin", "hoek"},          // port
            {"dam", "brug", "veer", "drecht", "oord"},           // trade
            {"burg", "stein", "schans", "berg", "vest"},         // fortress
            {"dorp", "wijk", "horst", "veen", "molen"},          // market
            {"hoven", "werf", "lo", "geest", "heem"}};           // industry
    private static final String[] PREFIX = {"Nieuw-", "Oud-", "Groot-", "Sint-", "Klein-"};

    /** A Dutch-sounding name from the seed and the site (two towns of one seed elsewhere differ), ending by the kind (PORT: a harbour's endings); a prefix now and then. */
    public static String name(long seed, int cx, int cz, int kind) {
        Random r = new Random(seed * 0x2545F4914F6CDD1DL + cx * 0x9E3779B97F4A7C15L + cz * 0xC2B2AE3D27D4EB4FL + 17);
        String head = HEADS[r.nextInt(HEADS.length)], mid = MIDS[r.nextInt(MIDS.length)], end = ENDS[kind][r.nextInt(ENDS[kind].length)];
        if (!mid.isEmpty() && head.endsWith(mid.substring(0, 1))) mid = mid.substring(1);
        String name = head + mid + end;
        return r.nextDouble() < 0.2 ? PREFIX[r.nextInt(PREFIX.length)] + name : name;
    }
}
