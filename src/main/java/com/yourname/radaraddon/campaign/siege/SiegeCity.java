package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S3: one town's siege, the rules side. Steps each sector's capture from the head counts, pays holding income, notices a
 * sector taken or lost and the town won, pauses when everyone has left (after {@link #PAUSE_AFTER} with nobody near, the enemy
 * takes back one held sector every {@link #DRIFT_EVERY}, farthest first, the square last), and tells the director what it needs.
 * The runtime (CampaignCitySiege) counts heads, pays, spawns and saves; this class only decides. Saved as one int[] ({@link #pack}).
 * Pure Java, top-level.
 */
public final class SiegeCity {
    public static final int EV_TAKE = 0, EV_LOST = 1, EV_HOLD = 2, EV_WIN = 3;
    public static final double PAUSE_AFTER = 600, DRIFT_EVERY = 600;
    static final int FORMAT = 1;

    public final int zone, sectors;
    public final boolean capital;
    final int[] kinds;
    final double[] reach;
    final boolean[][] touch;
    public final SiegeCapture[] cap;
    public final SiegeIncome income;
    public final SiegeDirector director;
    /** Seconds since the siege began; seconds nobody has been near; seconds into the current drift; the sector taken last. */
    public double clock, away, drift;
    public int lastTaken = -1;
    /** Held sectors taken / lost since the director last looked. */
    int newTaken, newLost;
    /** Events of the last step: {type, sector, cheques}. */
    public final List<int[]> events = new ArrayList<>();

    /**
     * kinds: each sector's SiegeZone kind; reach: each sector seed's distance from the town centre; touch: SiegeSectors.touch.
     */
    public SiegeCity(int zone, boolean capital, int[] kinds, double[] reach, boolean[][] touch, long seed) {
        this.zone = zone;
        this.capital = capital;
        this.sectors = kinds.length;
        this.kinds = kinds.clone();
        this.reach = reach.clone();
        this.touch = touch;
        cap = new SiegeCapture[sectors];
        for (int i = 0; i < sectors; i++) cap[i] = new SiegeCapture();
        income = new SiegeIncome(capital, sectors);
        director = new SiegeDirector(seed);
    }

    public static SiegeCity of(int zone, boolean capital, SiegeSectors sec, int cx, int cz, long seed) {
        int n = sec.zones.size();
        int[] kinds = new int[n];
        double[] reach = new double[n];
        for (int i = 0; i < n; i++) {
            SiegeZone z = sec.zones.get(i);
            kinds[i] = z.kind;
            reach[i] = Math.hypot(z.x - cx, z.z - cz);
        }
        return new SiegeCity(zone, capital, kinds, reach, sec.touch, seed);
    }

    public int held() {
        int h = 0;
        for (SiegeCapture c : cap) if (c.holder == SiegeCapture.OURS) h++;
        return h;
    }

    public boolean won() {
        return income.won;
    }

    double rate(int i) {
        return SiegeCapture.BASE * (capital && kinds[i] == SiegeZone.SQUARE ? SiegeCapture.CAPITAL_SQUARE : 1);
    }

    /**
     * One step of dt seconds. players / enemies: heads per sector (SiegeTally); inTown: a player within the town (radius + 200);
     * near: a player within radius + 300. Fills {@link #events}.
     */
    public void step(int[] players, int[] enemies, boolean inTown, boolean near, double dt) {
        events.clear();
        if (won()) return;
        clock += dt;
        for (int i = 0; i < sectors; i++) {
            int took = cap[i].step(players[i], enemies[i], rate(i), dt);
            if (took > 0) {
                lastTaken = i;
                newTaken++;
                events.add(new int[]{EV_TAKE, i, income.take(i, kinds[i])});
            } else if (took < 0) {
                newLost++;
                events.add(new int[]{EV_LOST, i, 0});
            }
        }
        if (held() == sectors) {
            events.add(new int[]{EV_WIN, -1, income.win()});
            return;
        }
        int pay = income.hold(held(), inTown, dt);
        if (pay > 0) events.add(new int[]{EV_HOLD, -1, pay});
        // nobody near for long: the enemy drifts back in, one held sector at a time
        boolean wasPaused = away >= PAUSE_AFTER;
        away = near ? 0 : away + dt;
        if (wasPaused && away >= PAUSE_AFTER) {
            drift += dt;
            if (drift >= DRIFT_EVERY) {
                drift = 0;
                int back = farthestHeld();
                if (back >= 0) {
                    cap[back].v = -1;
                    cap[back].holder = SiegeCapture.FOE;
                    cap[back].status = SiegeCapture.IDLE;
                    newLost++;
                    events.add(new int[]{EV_LOST, back, 0});
                }
            }
        } else drift = 0;
    }

    /**
     * Test (OP command /campaign siege take): sector i handed to the players now. Fills {@link #events} the way a step does - the
     * take with its reward, then the win if it was the last - so the runtime pays and announces exactly as for a real take.
     */
    public void force(int i) {
        events.clear();
        if (won() || i < 0 || i >= sectors || cap[i].holder == SiegeCapture.OURS && cap[i].v >= 1) return;
        cap[i].v = 1;
        cap[i].holder = SiegeCapture.OURS;
        cap[i].status = SiegeCapture.IDLE;
        lastTaken = i;
        newTaken++;
        events.add(new int[]{EV_TAKE, i, income.take(i, kinds[i])});
        if (held() == sectors) events.add(new int[]{EV_WIN, -1, income.win()});
    }

    public boolean paused() {
        return away >= PAUSE_AFTER;
    }

    /** The held sector farthest from the centre, the square only when nothing else is held; -1 none. */
    public int farthestHeld() {
        int best = -1;
        for (int i = 0; i < sectors; i++) {
            if (cap[i].holder != SiegeCapture.OURS) continue;
            if (best < 0) { best = i; continue; }
            boolean sq = kinds[i] == SiegeZone.SQUARE, bsq = kinds[best] == SiegeZone.SQUARE;
            if (bsq && !sq || sq == bsq && reach[i] > reach[best]) best = i;
        }
        return best;
    }

    /** Where a ground counterattack goes: the sector taken last if it still touches enemy ground, else any held one that does. */
    public int frontTarget() {
        if (lastTaken >= 0 && cap[lastTaken].holder == SiegeCapture.OURS && bordersFoe(lastTaken)) return lastTaken;
        for (int i = 0; i < sectors; i++) if (cap[i].holder == SiegeCapture.OURS && bordersFoe(i)) return i;
        return lastTaken >= 0 && cap[lastTaken].holder == SiegeCapture.OURS ? lastTaken : -1;
    }

    boolean bordersFoe(int i) {
        for (int j = 0; j < sectors; j++) if (touch[i][j] && cap[j].holder != SiegeCapture.OURS) return true;
        return false;
    }

    /** Fills the town's part of the director's input and clears the taken / lost counts. */
    /**
     * The town's defenders when its siege begins (user 11-06 test: "我没看到什么敌人"): one squad of SQUAD_MIN soldiers per player
     * in town (at least one), the square first, then the other sectors from the centre out, within INFANTRY_CAP; each {sector,
     * soldiers}. A squad in every sector was too much for a lone player (SOLDIER-1 balance run 11-06). Tanks for the garrison come
     * from SiegeDirector.garrison and go to the square.
     */
    public int[][] garrisonSquads(int players) {
        int squads = Math.max(1, players);
        Integer[] order = new Integer[sectors];
        for (int i = 0; i < sectors; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> {
            boolean sa = kinds[a] == SiegeZone.SQUARE, sb = kinds[b] == SiegeZone.SQUARE;
            if (sa != sb) return sa ? -1 : 1;
            int c = Double.compare(reach[a], reach[b]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        java.util.List<int[]> out = new java.util.ArrayList<>();
        int left = SiegeDirector.INFANTRY_CAP;
        for (int i : order) {
            if (left < SiegeDirector.SQUAD_MIN || out.size() >= squads) break;
            out.add(new int[]{i, SiegeDirector.SQUAD_MIN});
            left -= SiegeDirector.SQUAD_MIN;
        }
        return out.toArray(new int[0][]);
    }

    /** The square's sector (the garrison's tanks go there), -1 none. */
    public int squareSector() {
        for (int i = 0; i < sectors; i++) if (kinds[i] == SiegeZone.SQUARE) return i;
        return -1;
    }

    /** Where ground counterattacks go while the players hold nothing yet: the sector with the most players in it (-1: nobody in one). */
    public static int busiest(int[] players) {
        int best = -1;
        for (int i = 0; players != null && i < players.length; i++) if (players[i] > 0 && (best < 0 || players[i] > players[best])) best = i;
        return best;
    }

    public void fill(SiegeDirectorInput in) {
        in.held = held();
        in.sectors = sectors;
        in.capital = capital;
        in.newTaken = newTaken;
        in.newLost = newLost;
        in.frontTarget = frontTarget();
        newTaken = newLost = 0;
    }

    // ---------------- save ----------------

    /** The whole state as ints (floats by their bits): format, clock, away, drift, lastTaken, hold paid, won, m, director clock, then per sector v, holder, taken once. */
    public int[] pack() {
        int[] o = new int[9 + 3 * sectors];
        o[0] = FORMAT;
        o[1] = Float.floatToIntBits((float) clock);
        o[2] = Float.floatToIntBits((float) away);
        o[3] = Float.floatToIntBits((float) drift);
        o[4] = lastTaken;
        o[5] = income.holdPaid;
        o[6] = income.won ? 1 : 0;
        o[7] = Float.floatToIntBits((float) director.m);
        o[8] = Float.floatToIntBits((float) director.clock);
        for (int i = 0; i < sectors; i++) {
            o[9 + 3 * i] = Float.floatToIntBits((float) cap[i].v);
            o[10 + 3 * i] = cap[i].holder;
            o[11 + 3 * i] = income.takenOnce[i] ? 1 : 0;
        }
        return o;
    }

    /** Restores a packed state; false (and the state left fresh) when it does not fit this town (another format or sector count). */
    public boolean unpack(int[] o) {
        if (o == null || o.length != 9 + 3 * sectors || o[0] != FORMAT) return false;
        clock = Float.intBitsToFloat(o[1]);
        away = Float.intBitsToFloat(o[2]);
        drift = Float.intBitsToFloat(o[3]);
        lastTaken = o[4] < sectors ? o[4] : -1;
        income.holdPaid = o[5];
        income.won = o[6] == 1;
        director.m = Math.max(SiegeDirector.M_MIN, Math.min(SiegeDirector.M_MAX, Float.intBitsToFloat(o[7])));
        director.clock = Float.intBitsToFloat(o[8]);
        for (int i = 0; i < sectors; i++) {
            cap[i].v = Math.max(-1, Math.min(1, Float.intBitsToFloat(o[9 + 3 * i])));
            int h = o[10 + 3 * i];
            cap[i].holder = h == SiegeCapture.OURS || h == SiegeCapture.NEUTRAL ? h : SiegeCapture.FOE;
            income.takenOnce[i] = o[11 + 3 * i] == 1;
        }
        return true;
    }
}
