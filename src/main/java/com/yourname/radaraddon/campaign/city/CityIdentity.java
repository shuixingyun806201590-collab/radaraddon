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

    public static final String[] TYPES = {"port", "trade", "fortress", "market", "industry"};
    public static final String[] TYPES_ZH = {"港口城", "商贸城", "要塞城", "集镇", "工业城"};
    public static final int PORT = 0, TRADE = 1, FORTRESS = 2, MARKET = 3, INDUSTRY = 4;

    /** The province: the campaign zone's, or by the 1024-block region the town lies in. */
    static int province(CityParams p, int cx, int cz) {
        if (p.province >= 0) return p.province % PROVINCES.length;
        return Math.floorMod(Math.floorDiv(cx, 1024) * 7 + Math.floorDiv(cz, 1024) * 13, PROVINCES.length);
    }

    /**
     * The town's kind from its ground: the sea within it (open water too wide to bridge) a port, a river a trading town, broken
     * hills (a 10th-90th percentile spread of the ground over 18) a fortress, else a market town; in Limburg a river or plain
     * town is an industrial one. The river comes before the hills.
     */
    static int kind(boolean river, boolean sea, int relief, int province) {
        if (sea) return PORT;
        if (river) return province == 3 ? INDUSTRY : TRADE;   // a river town in the hills still lives by its river
        if (relief > 18) return FORTRESS;
        return province == 3 ? INDUSTRY : MARKET;
    }

    /** "集镇 · 荷兰省" for a kind and province id (as a plan or {@link CityPlanner#who} gives them); "" for unknown ids. */
    public static String zh(String kind, String province) {
        int k = java.util.Arrays.asList(TYPES).indexOf(kind), p = java.util.Arrays.asList(PROVINCES).indexOf(province);
        return k < 0 || p < 0 ? "" : TYPES_ZH[k] + " · " + PROVINCES_ZH[p];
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

    /** A Dutch-sounding name from the seed and the site (two towns of one seed elsewhere differ), ending by the kind; a prefix now and then. */
    public static String name(long seed, int cx, int cz, int kind) {
        Random r = new Random(seed * 0x2545F4914F6CDD1DL + cx * 0x9E3779B97F4A7C15L + cz * 0xC2B2AE3D27D4EB4FL + 17);
        String head = HEADS[r.nextInt(HEADS.length)], mid = MIDS[r.nextInt(MIDS.length)], end = ENDS[kind][r.nextInt(ENDS[kind].length)];
        if (!mid.isEmpty() && head.endsWith(mid.substring(0, 1))) mid = mid.substring(1);
        String name = head + mid + end;
        return r.nextDouble() < 0.2 ? PREFIX[r.nextInt(PREFIX.length)] + name : name;
    }
}
