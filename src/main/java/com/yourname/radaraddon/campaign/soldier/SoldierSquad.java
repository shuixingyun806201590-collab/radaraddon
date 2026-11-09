package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-2 (user 11-09: "交替掩护推进，机枪手负责压制"): one squad's shared state. Fireteam = member index % 2, the MG (member 0)
 * always on overwatch. While the squad is in contact (a member saw an enemy within {@link #CONTACT} ticks) the two teams take
 * turns of {@link #BOUND} ticks: one moves, the other covers; out of contact everyone moves. The objective sector and its point
 * live here too (SoldierObjective). Pure Java, top-level; one per squad, kept by SiegeInfantry.
 */
public final class SoldierSquad {
    public static final int CONTACT = 60, BOUND = 100;
    public final int id, town;
    public int objective = -1, ordered = -1;
    public double goalX, goalZ;
    public long lastContact = Long.MIN_VALUE / 2, lastPick = Long.MIN_VALUE / 2;
    /** SOLDIER-2b: patrol loop (SoldierPatrol), the point it is on, when it may leave it / must give up; searching the town's memory. */
    public java.util.List<double[]> route;
    public int leg;
    public long legSince = Long.MIN_VALUE / 2, leaveAt = Long.MAX_VALUE;
    public boolean searching;
    /** SOLDIER-3: where and when a member last fell (its killer's spot): members close by trade it (SoldierDuel). */
    public double tradeX, tradeY, tradeZ;
    public long tradeAt = Long.MIN_VALUE / 2;

    /** The patrol point now, or null. */
    public double[] waypoint() {
        return route == null || route.isEmpty() ? null : route.get(Math.floorMod(leg, route.size()));
    }

    /**
     * One second of patrol: once most of the squad (members at xs/zs) has reached the point, wait a pause (pause ticks), then the
     * next point; give up on a point after SoldierPatrol.GIVE_UP ticks.
     */
    public void patrolStep(double[] xs, double[] zs, long now, int pause) {
        double[] w = waypoint();
        if (w == null) return;
        if (legSince == Long.MIN_VALUE / 2) legSince = now;
        if (leaveAt == Long.MAX_VALUE && SoldierPatrol.arrived(w[0], w[1], xs, zs)) leaveAt = now + pause;
        if (now >= leaveAt || now - legSince >= SoldierPatrol.GIVE_UP) { leg++; legSince = now; leaveAt = Long.MAX_VALUE; }
    }

    public SoldierSquad(int id, int town, int ordered, double x, double z) {
        this.id = id;
        this.town = town;
        this.ordered = ordered;
        this.objective = ordered;
        goalX = x;
        goalZ = z;
    }

    public static int team(int member) {
        return member % 2;
    }

    public void sawEnemy(long now) {
        lastContact = now;
    }

    public boolean inContact(long now) {
        return now - lastContact <= CONTACT;
    }

    /** May this member move now: out of contact always; in contact only on its team's turn, never the MG. */
    public boolean mayMove(int member, boolean mg, long now) {
        if (!inContact(now)) return true;
        if (mg) return false;
        return team(member) == (int) Math.floorMod(now / BOUND, 2L);
    }
}
