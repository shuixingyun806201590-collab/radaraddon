package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 4.5 (user 11-06: enemy counterattacks and air raids "像求生之路那样的动态平衡导演" - never too hard to take, never so easy
 * there is nothing to do): a stress-driven director. Stress rises with damage, deaths and enemies close by and decays with a 60 s
 * time constant. Each cycle builds up (buys enemy actions from a point budget), peaks, then lets the players breathe; the budget
 * scales with the players present and a difficulty factor that adapts each cycle. While anyone is in town and no enemy is in
 * contact, the enemy never stays idle longer than {@link #MAX_GAP}. Past the soft time the factor is held down and no more ground
 * counterattacks are sent, so the town stays takeable. Deterministic for a seed. Pure Java, top-level.
 */
public final class SiegeDirector {
    public static final int BUILD = 0, PEAK = 1, RELAX = 2;
    public static final int TANKS = 0, INFANTRY = 1, GUN_HELI = 2, AA_HELI = 3, JET = 4, BOMBERS = 5;
    static final String[] NAMES = {"tanks", "infantry", "gun-heli", "aa-heli", "attack-jet", "bombers"};
    /** Points per unit / per event (PL-016 4.5). */
    public static final int[] COST = {3, 1, 4, 4, 6, 10};
    /** Global active armor budget, including reserves in transit. */
    public static final int TANK_CAP = 3;
    /** PL-016 D7: soldiers alive for one town at most, and a squad's size. */
    public static final int INFANTRY_CAP = 40, SQUAD_MIN = 4, SQUAD_MAX = 6;
    public static final double TAU = 60, PEAK_AT = 0.6, CALM_AT = 0.3;
    public static final double BUILD_MAX = 240, PEAK_MAX = 60, RELAX_MIN = 20, RELAX_MAX = 45, EVENT_GAP = 18, MAX_GAP = 150;
    public static final double M_MIN = 0.6, M_MAX = 1.5, M_UP = 0.1, M_DOWN = 0.15;
    /** After this long (s) the factor is held down: the town must stay takeable. */
    public static final double SOFT_TOWN = 30 * 60, SOFT_CAPITAL = 45 * 60, SOFT_M = 0.7;

    public int phase = BUILD;
    /** sinceEvent: since the last order (spaces the build-up's buys); idle: since the last order or enemy contact (the gap rule). */
    public double phaseT, stress, m = 1.0, budget = -1, sinceEvent, idle, clock;
    private int lockTarget = -1;
    private int cycTaken, cycLost, cycDeaths;
    private double cycDamage;
    private long rng;

    public SiegeDirector(long seed) {
        rng = seed ^ 0x5DEECE66DL;
    }

    /** Tanks garrisoning the town when the siege starts: town 1 + n, capital 2 + n, at most {@link #TANK_CAP}. */
    public static int garrison(int players, boolean capital) {
        return Math.min(TANK_CAP, (capital ? 2 : 1) + Math.max(1, players));
    }

    public static final int LARGE_INFANTRY_CAP = 56;

    public static int cityCap(int base, int players, boolean capital, int sectors) {
        if (base == INFANTRY_CAP && (capital || sectors >= 5)) base = LARGE_INFANTRY_CAP;
        return scaled(base, players);
    }

    public static int scaled(int base, int players) {
        return Math.min(64, Math.max(24, Math.min(64, base)) + 6 * (Math.max(1, Math.min(8, players)) - 1));
    }

    /** Budget of one build-up for n players: (12 + 4(n-1)) x m. */
    public static double budgetFor(int players, double m) {
        return (12 + 4 * (Math.max(1, players) - 1)) * m;
    }

    /** One step of dt seconds; returns the action to take now, or null. */
    /** Select one support mission, with independent clocks for the two commands. */
    public static int support(SiegeCommander side,double clock,boolean airThreat,boolean heliBusy,boolean jetBusy){
        if(clock<side.nextAir || side.focus<0 || side.escortCount()==0)return -1;
        if(airThreat && !heliBusy)return AA_HELI;
        if(!side.pressure && !airThreat)return -1;
        if(!jetBusy && (heliBusy || side.threat>=6))return JET;
        if(!heliBusy)return GUN_HELI;
        return jetBusy?-1:JET;
    }

    public SiegeOrder step(SiegeDirectorInput in, double dt) {
        clock += dt;
        int n = Math.max(1, in.players);
        stress = stress * Math.exp(-dt / TAU) + (0.35 * in.newDeaths + 0.6 * in.newDamage) / n + 0.004 * in.enemiesNear * dt / n;
        stress = Math.max(0, Math.min(1, stress));
        cycTaken += in.newTaken; cycLost += in.newLost; cycDeaths += in.newDeaths; cycDamage += in.newDamage;
        if (in.players <= 0) { sinceEvent = 0; idle = 0; return null; }
        if (budget < 0) budget = budgetFor(in.players, m);
        phaseT += dt;
        sinceEvent += dt;
        // "idle" means nothing to fight: contact resets the gap clock
        idle = in.enemiesNear > 0 ? 0 : idle + dt;
        SiegeOrder out = null;
        switch (phase) {
            case BUILD:
                if (sinceEvent >= EVENT_GAP) out = buy(in, false);
                if (stress >= PEAK_AT || phaseT >= BUILD_MAX || budget < cheapest(in)) go(PEAK);
                break;
            case PEAK:
                if (phaseT >= PEAK_MAX) go(RELAX);
                break;
            default:
                if (phaseT >= RELAX_MAX || phaseT >= RELAX_MIN && stress < CALM_AT) { adapt(in); go(BUILD); budget = budgetFor(in.players, m); }
        }
        if (out == null && idle >= MAX_GAP) out = buy(in, true);
        if (out != null) { sinceEvent = 0; idle = 0; }
        return out;
    }

    private void go(int p) {
        phase = p;
        phaseT = 0;
    }

    private void adapt(SiegeDirectorInput in) {
        int n = Math.max(1, in.players);
        if (cycDeaths >= n || cycLost > 0) m -= M_DOWN;
        else if (cycTaken > 0 && cycDeaths == 0 && cycDamage < 0.5 * n) m += M_UP;
        double soft = in.capital ? SOFT_CAPITAL : SOFT_TOWN;
        m = Math.max(M_MIN, Math.min(clock >= soft ? SOFT_M : M_MAX, m));
        cycTaken = cycLost = cycDeaths = 0;
        cycDamage = 0;
    }

    private static int minimumSquad(SiegeDirectorInput in) {
        return in.mechanized ? SQUAD_MAX : SQUAD_MIN;
    }

    private int cheapest(SiegeDirectorInput in) {
        int c = COST[GUN_HELI];
        if (!in.airborne && in.liveTanks < TANK_CAP) c = Math.min(c, COST[TANKS]);
        if (!in.airborne && in.infantry && in.liveInfantry + minimumSquad(in) <= scaled(in.infantryBase, in.players)) c = Math.min(c, COST[INFANTRY] * minimumSquad(in));
        return c;
    }

    /** Picks an action: in the build-up one the budget affords; forced (the gap guarantee) a small one, whatever the budget. */
    private SiegeOrder buy(SiegeDirectorInput in, boolean forced) {
        double money = forced ? COST[GUN_HELI] : budget;
        boolean late = clock >= (in.capital ? SOFT_CAPITAL : SOFT_TOWN);
        boolean tanks = !in.airborne && !late && in.liveTanks < TANK_CAP && money >= COST[TANKS] && in.frontTarget >= 0;
        boolean foot = !in.airborne && !late && in.infantry && in.liveInfantry + minimumSquad(in) <= scaled(in.infantryBase, in.players) && money >= COST[INFANTRY] * minimumSquad(in) && in.frontTarget >= 0;
        int kind;
        if ((tanks || foot) && rand() < 0.55) kind = tanks && (!foot || rand() < 0.6) ? TANKS : INFANTRY;
        else {
            // air: gun helicopters 45, anti-aircraft helicopters 35 (only with someone flying), the rest 20 (capital: jets 12, bombers 8)
            // jets and bombers only attack vehicles (CampaignRuntime.acquire): none while every player is on foot
            double gun = 45, aa = in.playersFlying ? 35 : 0, jet = !in.playersInVehicles ? 0 : in.capital ? 12 : 20, bomb = 0; // airport events are paid from air reserves only
            // Army lift is scheduled independently. The corps has no armour or bomber pool.
            if(in.airborne){gun=45;aa=in.playersFlying?30:0;jet=55;bomb=0;}
            if (money < COST[JET]) jet = 0;
            if (money < COST[BOMBERS]) bomb = 0;
            if (money < COST[GUN_HELI] || in.helicopterOnCooldown) { gun = 0; aa = 0; }
            double sum = gun + aa + jet + bomb, r = rand() * sum;
            if (sum <= 0) {
                if (!tanks && !foot) return null;
                kind = tanks ? TANKS : INFANTRY;
            } else kind = r < gun ? GUN_HELI : r < gun + aa ? AA_HELI : r < gun + aa + jet ? JET : BOMBERS;
        }
        int count = 1, target = -1;
        if (kind == TANKS) {
            count = Math.max(1, Math.min(Math.min(2, TANK_CAP - in.liveTanks), (int) (money / COST[TANKS])));
            target = target(in);
        } else if (kind == INFANTRY) {
            count = Math.max(SQUAD_MIN, Math.min(Math.min(SQUAD_MAX, scaled(in.infantryBase, in.players) - in.liveInfantry), (int) (money / COST[INFANTRY])));
            target = target(in);
        }
        int cost = COST[kind] * (kind == TANKS || kind == INFANTRY ? count : 1);
        if (!forced) budget -= cost;
        return new SiegeOrder(kind, count, target, cost, forced);
    }

    /** One sector at a time once the players hold all but one (PL-016 4.5). */
    private int target(SiegeDirectorInput in) {
        if (in.held >= in.sectors - 1 && lockTarget >= 0) return lockTarget;
        lockTarget = in.frontTarget;
        return in.frontTarget;
    }

    private double rand() {
        rng = (rng * 0x5DEECE66DL + 0xBL) & ((1L << 48) - 1);
        return (rng >>> 17) / (double) (1L << 31);
    }
}
