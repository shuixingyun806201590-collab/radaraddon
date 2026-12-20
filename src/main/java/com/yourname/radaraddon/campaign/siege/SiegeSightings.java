package com.yourname.radaraddon.campaign.siege;

/**
 * GV-21 shared vision (user 11-12 "那么步兵和坦克ai共享视野"): one besieged town's board of fresh sightings - who (a player on foot by
 * entity id, a player's vehicle by ship id), where, when, and who saw it (a town soldier or a defender tank). A soldier's sighting cues
 * the town's tanks (a reported fix: the turret and the commander turn to it, the platoon closes; a round only once the crew sees it
 * itself, GV-14); a tank's sighting goes to the town's soldiers (their search memory: squads converge on it). Fixed-size per town, the
 * oldest entry replaced; nothing saved. Pure Java, top-level; server thread only.
 */
public final class SiegeSightings {
    public static final int SOLDIER = 1, TANK = 2;
    /** What was seen: a player on foot (key = entity id) or a player's vehicle (key = ship id). */
    public static final int PERSON = 1, HULL = 2;
    /** Entries kept per town. */
    public static final int SLOTS = 16;
    /** A sighting cues the other arm this long (ticks): beyond it the spot is a guess, not a report. */
    public static final int FRESH = 40;
    /** The reported fix's error (metres): where a soldier said it was, not where it is. */
    public static final double REPORT_ERR = 4.0;

    private static final int TOWNS = SiegeTankBoard.ZONES;
    private static final long[] KEY = new long[TOWNS * SLOTS];
    private static final int[] KIND = new int[TOWNS * SLOTS], SOURCE = new int[TOWNS * SLOTS];
    private static final long[] AT = new long[TOWNS * SLOTS];
    private static final double[] X = new double[TOWNS * SLOTS], Y = new double[TOWNS * SLOTS], Z = new double[TOWNS * SLOTS];
    private static final int[] REPORTS = new int[TOWNS];

    static {
        clear();
    }

    private SiegeSightings() {
    }

    /** Forget every town's sightings (level unload, server stop). */
    public static void clear() {
        java.util.Arrays.fill(KEY, 0L);
        java.util.Arrays.fill(KIND, 0);
        java.util.Arrays.fill(SOURCE, 0);
        java.util.Arrays.fill(AT, Long.MIN_VALUE);
        java.util.Arrays.fill(REPORTS, 0);
    }

    /** Invalidate only this person's reports. Other players and all vehicles remain visible. */
    public static void forgetPerson(long id){
        for(int i=0;i<KEY.length;i++)if(KIND[i]==PERSON && KEY[i]==id){
            KEY[i]=0;KIND[i]=0;SOURCE[i]=0;AT[i]=Long.MIN_VALUE;
        }
    }

    /** The class of a GroundTrack kind: FOOT (0) a person, anything else (vehicle, helicopter, boat) a hull. */
    public static int cls(int trackKind) {
        return trackKind == 0 ? PERSON : HULL;
    }

    /** {@code kind}: {@link #PERSON} or {@link #HULL}; {@code key}: entity id (person) or ship id (hull). */
    public static void report(int town, int kind, long key, double x, double y, double z, long now, int source) {
        if (town < 0 || town >= TOWNS || key == 0 || !Double.isFinite(x + y + z)) return;
        int base = town * SLOTS, slot = -1;
        long oldest = Long.MAX_VALUE;
        for (int i = base; i < base + SLOTS; i++) {
            if (KEY[i] == key && KIND[i] == kind && SOURCE[i] == source) {
                slot = i;
                break;
            }
            if (AT[i] < oldest) {
                oldest = AT[i];
                slot = i;
            }
        }
        KEY[slot] = key;
        KIND[slot] = kind;
        SOURCE[slot] = source;
        AT[slot] = now;
        X[slot] = x;
        Y[slot] = y;
        Z[slot] = z;
        REPORTS[town]++;
    }

    /**
     * The freshest sighting of (kind, key) in this town by any source but {@code notSource}, no older than {@code maxAge} ticks: its slot
     * index for {@link #x}/{@link #y}/{@link #z}/{@link #at}, or -1.
     */
    public static int fresh(int town, int kind, long key, long now, int maxAge, int notSource) {
        if (town < 0 || town >= TOWNS || key == 0) return -1;
        int best = -1;
        for (int i = town * SLOTS; i < (town + 1) * SLOTS; i++) {
            if (KEY[i] != key || KIND[i] != kind || SOURCE[i] == notSource || AT[i] == Long.MIN_VALUE || now - AT[i] > maxAge || now < AT[i]) continue;
            if (best < 0 || AT[i] > AT[best]) best = i;
        }
        return best;
    }

    public static double x(int slot) {
        return X[slot];
    }

    public static double y(int slot) {
        return Y[slot];
    }

    public static double z(int slot) {
        return Z[slot];
    }

    public static long at(int slot) {
        return AT[slot];
    }

    public static int source(int slot) {
        return SOURCE[slot];
    }

    /** Sightings reported in this town since the last clear (diagnostics). */
    public static int reports(int town) {
        return town < 0 || town >= TOWNS ? 0 : REPORTS[town];
    }
}
