package com.yourname.radaraddon.fleet;

/**
 * Own rack kinds for the fleet-catalog rounds (FCR-W1, 10-26). Before this every new round reported an old bread kind
 * (S-400 / PAC = 12 "垂发防空弹", SM-6 / ESSM / anti-ship = 5 "巡航导弹", ARM = 15, AAM = 17), so the fire-control
 * weapon list grouped them into one row with the bread round's name and range.
 *
 * <p>Codes are appended only (60..77; DsWeaponSlot already uses 50..52). Behaviour that used to branch on the old code
 * still does: {@link #base} maps a new code back to it, and every rack-kind predicate runs on {@code base(kind)}.
 * Pure Java on purpose (no Minecraft types): the javac stub test compiles it alone, and client and server share it.
 */
public final class FleetRackKinds {
    public static final byte HARPOON = 60;
    public static final byte ONIKS = 61;
    public static final byte TERMIT = 62;
    public static final byte KH35U = 63;
    public static final byte KH32 = 64;
    public static final byte ESSM = 65;
    public static final byte SM6 = 66;
    public static final byte S400_40N6 = 67;
    public static final byte S400_48N6 = 68;
    public static final byte S400_9M96E2 = 69;
    public static final byte PAC2 = 70;
    public static final byte PAC3_MSE = 71;
    public static final byte AIM54 = 72;
    public static final byte AIM260 = 73;
    public static final byte R37M = 74;
    public static final byte LD10 = 75;
    public static final byte KH58 = 76;
    public static final byte KH31P = 77;
    /**
     * ART-INT-1: medium anti-missile launcher (Sea Sparrow box, FleetRound.SEA_SPARROW). Not a fleet code (79 sits past
     * UR-77's 78, outside FIRST..LAST): it has no fleet table row; LaserPodRackScan.KIND_ANTI_MISSILE names it.
     */
    public static final byte ANTI_MISSILE = 79;
    public static final byte MEDIUM_RADAR_A = 83;
    public static final byte MEDIUM_RADAR_D = 87;
    /** Single-rail Type 3 keeps its own profile and range through base(). */
    public static final byte CLOSE_3 = 88;
    public static final byte FIRST = HARPOON;
    public static final byte LAST = KH31P;

    /** FleetRadarGuidance switches to its terminal (seeker) branch inside this many blocks. */
    public static final double TERMINAL_BLOCKS = 120.0;

    // Indexed by code - FIRST. roundId = FleetRound.id; range / speed copy FleetRound (test_fleet_weapon_split checks).
    private static final String[] ROUND = {
            "rgm84_harpoon", "p800_oniks", "p15_termit", "kh35u", "kh32", "rim162_essm", "sm6_standard",
            "s400_40n6", "s400_48n6", "s400_9m96e2", "patriot_pac2", "patriot_pac3_mse",
            "aim54c", "aim260a", "r37m", "ld10", "kh58", "kh31p"};
    /** The bread kind whose firing / lock / AI rules the round used before the split. */
    private static final byte[] BASE = {5, 5, 5, 5, 5, 5, 5, 12, 12, 12, 12, 12, 17, 17, 17, 15, 15, 15};
    private static final String[] ZH = {
            "中型反舰导弹", "重型反舰导弹", "重型反舰飞弹", "Kh-35U 亚音速反舰导弹", "Kh-32 超音速反舰导弹",
            "中型舰空导弹", "重型舰空导弹",
            "S-400 40N6 远程防空导弹", "S-400 48N6 防空导弹", "S-400 9M96E2 防空导弹",
            "爱国者 PAC-2 防空导弹", "爱国者 PAC-3 MSE 防空导弹",
            "重型远距离空空导弹", "中型远距离空空导弹", "重型远距离空空导弹2型",
            "轻型反辐射导弹", "重型反辐射导弹", "重型高速反辐射导弹"};
    private static final String[] TAG = {
            "ASM-M", "ASM-H", "ASR-H", "KH35", "KH32", "SAM-M", "SAM-HV",
            "40N6", "48N6", "9M96", "PAC2", "PAC3", "AAM-H", "AAM-MD", "AAM-H2", "ARM-L", "ARM-H", "ARM-HS"};
    private static final float[] RANGE = {
            8000, 9000, 6000, 8500, 11000, 4800, 9000, 10500, 8500, 6200, 7200, 6500, 8500, 8000, 11000, 4500, 7000, 6500};
    /** Minimum safe range (blocks): booster / arming run before the round can turn onto the target. */
    private static final float[] MIN_RANGE = {
            300, 500, 400, 300, 600, 60, 150, 200, 120, 40, 80, 40, 150, 100, 200, 200, 300, 300};
    private static final double[] SPEED_BPT = {
            1.6, 5.6, 1.8, 1.7, 9.0, 7.0, 8.0, 9.0, 8.0, 7.0, 7.0, 8.0, 8.0, 9.0, 10.0, 4.6, 6.0, 6.4};
    private static final String[] MID = {
            "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链",
            "惯导+火控数据链", "惯导+火控数据链",
            "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链",
            "惯导+火控数据链", "惯导+火控数据链", "惯导+火控数据链", "被动寻源", "被动寻源", "被动寻源"};
    private static final String[] TERMINAL = {
            "主动雷达·掠海", "主动雷达·掠海", "主动雷达", "主动雷达·掠海", "主动雷达",
            "主动雷达", "主动雷达",
            "主动雷达", "主动雷达", "主动雷达", "主动雷达", "主动雷达",
            "主动雷达", "主动雷达", "主动雷达", "被动反辐射", "被动反辐射", "被动反辐射"};

    private FleetRackKinds() {}
    public static boolean imported(int kind) { return (kind >= 80 && kind <= 84) || kind == MEDIUM_RADAR_D; }
    // The second active medium round is single-rail only. Never fold the intervening codes into this table.
    private static int importedIndex(int kind) { return kind == MEDIUM_RADAR_D ? 5 : kind - 80; }
    private static final String[] IMPORTED={"light_ir_a","light_ir_b","light_ir_c","medium_radar_a","air_medium_antiship","medium_radar_d"};
    private static final String[] IMPORTED_TAG={"IR-A","IR-B","IR-C","RAD-A","ASM-A","RAD-D"};
    private static final String[] IMPORTED_ZH={"轻型近距红外空空导弹一型","轻型近距红外空空导弹二型","轻型近距红外空空导弹三型","中型中距雷达空空导弹","空射中型反舰导弹","中型先进中距雷达空空导弹"};

    public static boolean isFleet(int kind) {
        int k = kind & 0xFF;
        return k >= FIRST && k <= LAST;
    }

    private static int idx(int kind) {
        return (kind & 0xFF) - FIRST;
    }

    /** Old bread kind for a fleet code; any other kind unchanged. Every behaviour branch on a rack kind uses this. */
    public static byte base(byte kind) {
        return (byte) base((int) kind);
    }

    public static int base(int kind) {
        return switch (kind) {
            case 80 -> 13;
            case 81, 82 -> 16;
            case MEDIUM_RADAR_A, MEDIUM_RADAR_D -> 20;
            case 84 -> 5;
            default -> isFleet(kind) ? BASE[idx(kind)] : kind;
        };
    }

    /** Aircraft IR rails only. Imported rounds inherit their host rail's seeker tier. */
    public static boolean isCloseIr(int kind) {
        int k = base(kind);
        return k == 13 || k == 16 || k == CLOSE_3;
    }

    /** Rack kind for a FleetRound id; 0 when the round keeps its legacy kind (Spike 33, Mk 62 1, Kh-38MT 46, Vikhr 47, S-25-O 48). */
    public static byte ofRound(String roundId) {
        if (roundId == null) return 0;
        for (int i = 0; i < ROUND.length; i++) if (ROUND[i].equals(roundId)) return (byte) (FIRST + i);
        return 0;
    }

    public static String roundId(int kind) {
        return kind==84?"air_medium_antiship":isFleet(kind) ? ROUND[idx(kind)] : null;
    }

    public static String zhName(int kind) {
        return imported(kind) ? IMPORTED_ZH[importedIndex(kind)] : isFleet(kind) ? ZH[idx(kind)] : null;
    }

    public static String tag(int kind) {
        return imported(kind) ? IMPORTED_TAG[importedIndex(kind)] : isFleet(kind) ? TAG[idx(kind)] : null;
    }

    /** Translation key of the round item (lang zh_cn / en_us already carry it). */
    public static String nameKey(int kind) {
        return imported(kind) ? "item.radaraddon."+IMPORTED[importedIndex(kind)] : isFleet(kind) ? "item.radaraddon." + ROUND[idx(kind)] : null;
    }

    public static float maxRange(int kind) {
        if(kind==84)return 8000f;
        return isFleet(kind) ? RANGE[idx(kind)] : 0f;
    }

    public static float minRange(int kind) {
        if(kind==84)return 300f;
        return isFleet(kind) ? MIN_RANGE[idx(kind)] : 0f;
    }

    public static double speedBpt(int kind) {
        if(kind==84)return 1.6;
        return isFleet(kind) ? SPEED_BPT[idx(kind)] : 0.0;
    }

    public static String midGuidance(int kind) {
        return isFleet(kind) ? MID[idx(kind)] : null;
    }

    public static String terminalGuidance(int kind) {
        return isFleet(kind) ? TERMINAL[idx(kind)] : null;
    }

    /**
     * Whether the round needs the fire-control radar to keep illuminating after launch. None of the fleet rounds does in
     * this game: the target is bound at launch and the round flies on it (active terminal / passive ARM).
     */
    public static boolean needsIllumination(int kind) {
        return false;
    }

    public static boolean isSam(int kind) {
        int b = base(kind);
        return isFleet(kind) && (b == 12 || (kind & 0xFF) == ESSM || (kind & 0xFF) == SM6);
    }

    /** SM-6: the heavy ship-to-air round that gets its own fire-control panel. */
    public static boolean isHeavyNavalSam(int kind) {
        return (kind & 0xFF) == SM6;
    }

    public static boolean isAntiShip(int kind) {
        return kind==84 || isFleet(kind) && base(kind) == 5 && !isSam(kind);
    }

    /** Fleet rounds on the anti-ship / SAM kind 5: radar / INS seekers, no EO; the targeting pod neither lists nor cues them. */
    public static boolean isFleetRadarKind(int kind) {
        return kind==84 || isFleet(kind) && base(kind) == 5;
    }

    /** Same time-to-impact estimate the FCR fire handler reports at launch (FcrWeaponActionPacket). */
    public static float etaSec(double speedBpt, double range) {
        float speed = (float) (speedBpt * 20.0);
        return (float) Math.max(1.2, Math.min(480.0, range / Math.max(8f, speed)));
    }

    public static float etaSec(int kind, double range) {
        return etaSec(speedBpt(kind), range);
    }

    /** 0 = in envelope; 1 = beyond max range; 2 = inside minimum safe range. The FCR "射程/安全距不利" uses the same test. */
    public static int envelope(float maxRange, float minRange, double range) {
        if (range > maxRange) return 1;
        if (minRange > 0 && range < minRange) return 2;
        return 0;
    }

    public static int envelope(int kind, double range) {
        return envelope(maxRange(kind), minRange(kind), range);
    }
}
