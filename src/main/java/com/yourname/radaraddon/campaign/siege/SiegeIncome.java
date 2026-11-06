package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 4.4 (user 11-06 "占点有收益"): what one siege pays, in cheques. Holding pays each minute per held sector, up to a cap per
 * siege (so leaving one sector untaken does not farm); taking a sector pays by its kind, a retake a quarter; taking the town pays
 * a pool. Nothing is paid once the town is taken (it is the players' for good). Amounts await the A-tier economy review.
 * Pure Java, top-level; the runtime (S3) splits each amount among the players by presence.
 */
public final class SiegeIncome {
    public static final int HOLD_PER_MIN = 20;
    public static final int HOLD_CAP_TOWN = 6000, HOLD_CAP_CAPITAL = 15000;
    /** By SiegeZone kind: square, airport, station, harbour, home. */
    public static final int[] TAKE = {2000, 1200, 1200, 1200, 800};
    public static final double RETAKE = 0.25;
    public static final int WIN_TOWN = 10000, WIN_CAPITAL = 30000;

    public final boolean capital;
    public final boolean[] takenOnce;
    /** Holding income paid so far this siege (whole cheques) and the fraction carried to the next payment. */
    public int holdPaid;
    private double holdCarry;
    public boolean won;

    public SiegeIncome(boolean capital, int sectors) {
        this.capital = capital;
        this.takenOnce = new boolean[sectors];
    }

    public int holdCap() {
        return capital ? HOLD_CAP_CAPITAL : HOLD_CAP_TOWN;
    }

    /** Holding income for dt seconds with `held` sectors held and someone in town; returns whole cheques to pay now. */
    public int hold(int held, boolean playersInTown, double dt) {
        if (won || !playersInTown || held <= 0) return 0;
        holdCarry += HOLD_PER_MIN * held * dt / 60.0;
        int pay = (int) Math.floor(holdCarry);
        pay = Math.min(pay, holdCap() - holdPaid);
        if (pay <= 0) { if (holdPaid >= holdCap()) holdCarry = 0; return 0; }
        holdCarry -= pay;
        holdPaid += pay;
        return pay;
    }

    /** Reward for the players taking sector i of the given kind. */
    public int take(int i, int kind) {
        if (won) return 0;
        int full = TAKE[kind];
        if (takenOnce[i]) return (int) Math.round(full * RETAKE);
        takenOnce[i] = true;
        return full;
    }

    /** The pool for taking the town (once). */
    public int win() {
        if (won) return 0;
        won = true;
        return capital ? WIN_CAPITAL : WIN_TOWN;
    }
}
