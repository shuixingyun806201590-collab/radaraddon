package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 performance budget: at most {@link #PER_TICK} path searches a server tick across all soldiers (vanilla
 * GroundPathNavigation searches synchronously), and each soldier re-plans less often the farther the nearest player is; past
 * {@link #ASLEEP} blocks idle soldiers sleep, active squads use reduced updates (it still counts in its sector). Target looks follow the same falloff.
 * Server thread only. Pure Java, top-level; the static counter is reset by {@link #clear} on level unload.
 */
public final class SoldierPathBudget {
    public static final int PER_TICK = 4;
    /** SOLDIER-2: cells all reach floods (SoldierReach) may visit in one tick, and cover searches (SoldierCover.find) a tick. */
    public static final int FLOOD_PER_TICK = 2000, COVER_PER_TICK = 3;
    public static final double NEAR = 48, MID = 96, ASLEEP = 160;
    /**
     * SOLDIER-4A: line-of-sight / shot rays all soldiers may cast in one tick (a look takes all it needs at once or waits a tick;
     * a shot takes its ray before the trigger is pulled - no round is spent without one). Set from the spark baseline (card 6).
     */
    public static final int RAYS_PER_TICK = 48;
    /** SOLDIER-4A (for SOLDIER-4D1): non-player candidates a look considers at most (the nearest). */
    public static final int NPC_CANDIDATES = 4;
    private static long tick = Long.MIN_VALUE;
    private static int used, floodUsed, coverUsed, raysUsed;
    /** SOLDIER-4D2a: path searches set aside each tick for a player's soldiers catching up with their owner (PL-022: follow first). */
    public static final int FOLLOW_PER_TICK = 1;
    private static int followUsed;
    /** Debug: most rays used in one tick since the last {@link #peakRays} read. */
    private static int raysPeak;

    // Consecutive requests only. No strong references to mobs, levels or chunks.
    // entity -> {eligible tick, last request, squad, granted, consecutive samples, service order}
    private static final java.util.Map<Integer,long[]> waiters=new java.util.LinkedHashMap<>();
    private static final java.util.Map<Integer,Long> served=new java.util.HashMap<>();
    private static final java.util.Set<Integer> due=new java.util.HashSet<>();
    private static long serial;
    private static boolean contention;

    private static void schedule(long now){
        due.clear();
        waiters.values().removeIf(w->w[1]!=now-1);
        boolean reserve=contention;
        contention=false;
        served.values().removeIf(t->t<serial-256);
        if(!reserve)return;
        // Round-robin among squads, oldest member first. An aged request overtakes a new squad.
        for(int k=0;k<PER_TICK && k<waiters.size();k++){
            long best=Long.MAX_VALUE;
            int selected=0;
            for(var e:waiters.entrySet()){
                if(due.contains(e.getKey()))continue;
                long[] r=e.getValue();
                if(r[3]==1 && r[4]<2)continue;
                long score=(now-r[0]>=16?r[0]-now:0)*1024+served.getOrDefault((int)r[2],serial-257)-serial;
                if(score<best || score==best && r[5]<waiters.get(selected)[5]){best=score;selected=e.getKey();}
            }
            if(best==Long.MAX_VALUE)break;
            due.add(selected);
            long[] grant=waiters.get(selected);
            grant[5]=++serial;
            served.put((int)grant[2],serial);
        }
    }
    public static boolean request(long now,int squad,int entity,boolean follow){
        roll(now);
        long[] entry=waiters.computeIfAbsent(entity,k->new long[]{now,now-1,squad,0,0,0});
        if(entry[1]!=now)entry[4]++;
        entry[1]=now;entry[2]=squad;
        boolean priority=follow && followUsed<FOLLOW_PER_TICK;
        boolean reserved=due.remove(entity);
        if(priority || used<PER_TICK && (reserved || used+due.size()<PER_TICK)){
            if(priority)followUsed++;else used++;
            if(!reserved){entry[5]=++serial;served.put(squad,serial);}
            entry[0]=now+1;entry[3]=1;
            return true;
        }
        entry[3]=0;contention=true;
        return false;
    }
    public static void release(int entity){waiters.remove(entity);due.remove(entity);}
    private SoldierPathBudget() {}

    /** Takes one path search for this tick; false when the tick's budget is spent (try again next tick). */
    public static boolean take(long now) {
        roll(now);
        if (used >= PER_TICK) return false;
        used++;
        return true;
    }

    /**
     * SOLDIER-4D2a: a path search for a player's soldier walking after its owner (more than 12 blocks off): first from the tick's
     * own follow slot, then from the shared budget (take). A follower going first never takes the enemy's 4 away.
     */
    public static boolean takeFollow(long now) {
        roll(now);
        if (followUsed < FOLLOW_PER_TICK) { followUsed++; return true; }
        return take(now);
    }

    private static void roll(long now) {
        if (now != tick) { schedule(now);tick = now; used = 0; floodUsed = 0; coverUsed = 0; raysUsed = 0; followUsed = 0; }
    }

    /** Cells a reach flood may visit now (0: the tick's flood budget is spent); the caller reports what it used with {@link #usedFlood}. */
    public static int flood(long now, int want) {
        roll(now);
        return Math.max(0, Math.min(want, FLOOD_PER_TICK - floodUsed));
    }

    public static void usedFlood(long now, int cells) {
        roll(now);
        floodUsed += Math.max(0, cells);
    }

    /** Takes one cover search for this tick; false when the tick's are spent. */
    public static boolean cover(long now) {
        roll(now);
        if (coverUsed >= COVER_PER_TICK) return false;
        coverUsed++;
        return true;
    }

    /** Takes n rays for this tick, all or none. */
    public static boolean ray(long now, int n) {
        roll(now);
        if (n <= 0) return true;
        if (raysUsed + n > RAYS_PER_TICK) return false;
        raysUsed += n;
        if (raysUsed > raysPeak) raysPeak = raysUsed;
        return true;
    }

    /** Debug / spark baseline: the peak rays-per-tick since the last call (resets it). */
    public static int peakRays() {
        int p = raysPeak;
        raysPeak = 0;
        return p;
    }

    /** Ticks between path searches toward a moving goal, by distance to the nearest player. */
    public static int repath(double nearestPlayer) {
        return nearestPlayer < NEAR ? 20 : nearestPlayer < MID ? 40 : 100;
    }

    /** Ticks between target looks (line-of-sight rays and target pick), by distance to the nearest player. */
    public static int look(double nearestPlayer) {
        return nearestPlayer < NEAR ? 5 : nearestPlayer < MID ? 10 : 20;
    }

    /** Too far from every player to think this tick. */
    public static boolean asleep(double nearestPlayer) {
        return nearestPlayer > ASLEEP;
    }

    public static void clear() {
        waiters.clear();served.clear();due.clear();serial=0;contention=false;
        tick = Long.MIN_VALUE;
        used = 0;
        floodUsed = 0;
        coverUsed = 0;
        followUsed = 0;
        raysUsed = 0;
        raysPeak = 0;
    }
}
