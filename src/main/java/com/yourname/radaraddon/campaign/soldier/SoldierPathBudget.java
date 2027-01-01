package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 performance budget: at most {@link #PER_TICK} path searches a server tick across all soldiers (vanilla
 * GroundPathNavigation searches synchronously), and each soldier re-plans less often the farther the nearest player is; past
 * {@link #ASLEEP} blocks idle soldiers sleep, active squads use reduced updates (it still counts in its sector). Target looks follow the same falloff.
 * Server thread only. Pure Java, top-level; the static counter is reset by {@link #clear} on level unload.
 */
public final class SoldierPathBudget {
    public static final int PER_TICK = 16;
    private static final int FAR_PATHS=8, FAR_RAYS=80;
    /** SOLDIER-2: cells all reach floods (SoldierReach) may visit in one tick, and cover searches (SoldierCover.find) a tick. */
    public static final int FLOOD_PER_TICK = 2000, COVER_PER_TICK = 6;
    public static final double NEAR = 64, MID = 96, ASLEEP = 160;
    /**
     * SOLDIER-4A: line-of-sight / shot rays all soldiers may cast in one tick (a look takes all it needs at once or waits a tick;
     * a shot takes its ray before the trigger is pulled - no round is spent without one). Set from the spark baseline (card 6).
     */
    public static final int RAYS_PER_TICK = 176;
    static final int CLOSE_RAYS=24;
    private static int closeLooks,closeShots;
    /** SOLDIER-4A (for SOLDIER-4D1): non-player candidates a look considers at most (the nearest). */
    public static final int NPC_CANDIDATES = 16;
    private static long tick = Long.MIN_VALUE;
    private static int used, floodUsed, coverUsed, raysUsed, sharedUsed;
    /** Read-only server-side counters for a single game tick. */
    public static int paths(long now){return tick==now ? used : 0;}
    public static int covers(long now){return tick==now ? coverUsed : 0;}
    public static int rays(long now){return tick==now ? raysUsed+closeLooks+closeShots : 0;}
    public static int shared(long now){return tick==now ? sharedUsed : 0;}
    static void share(long now){roll(now);sharedUsed++;}
    /** SOLDIER-4D2a: path searches set aside each tick for a player's soldiers catching up with their owner (PL-022: follow first). */
    public static final int FOLLOW_PER_TICK = 1;
    private static int followUsed;
    // Reserve only the previous tick's far demand, so near-only battles can use the entire budget.
    private static int farPaths,farRays,pathDemand,rayDemand,pathReserve,rayReserve;

    private static boolean room(double distance){
        if(distance>NEAR){
            pathDemand=Math.min(FAR_PATHS,pathDemand+1);
            return farPaths<FAR_PATHS && used<PER_TICK;
        }
        return used<PER_TICK-Math.max(0,pathReserve-farPaths);
    }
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
        return request(now,squad,entity,follow,0);
    }
    public static boolean request(long now,int squad,int entity,boolean follow,double distance){
        roll(now);
        long[] entry=waiters.computeIfAbsent(entity,k->new long[]{now,now-1,squad,0,0,0});
        if(entry[1]!=now)entry[4]++;
        entry[1]=now;entry[2]=squad;
        boolean priority=follow && followUsed<FOLLOW_PER_TICK;
        boolean reserved=due.remove(entity);
        if(room(distance) && (priority || reserved || used+due.size()<PER_TICK)){
            if(priority)followUsed++;
            if(distance>NEAR)farPaths++;
            used++;
            if(!reserved){entry[5]=++serial;served.put(squad,serial);}
            entry[0]=now+1;entry[3]=1;
            return true;
        }
        entry[3]=0;contention=true;
        return false;
    }
    /** A failed exact peek must not launch an uncharged second search or jump waiting squads. */
    static boolean retry(long now,double distance){
        roll(now);
        if(!room(distance) || used+due.size()>=PER_TICK)return false;
        if(distance>NEAR)farPaths++;
        used++;
        return true;
    }
    public static void release(int entity){waiters.remove(entity);due.remove(entity);}
    private SoldierPathBudget() {}

    /** Takes one path search for this tick; false when the tick's budget is spent (try again next tick). */
    public static boolean take(long now) {
        roll(now);
        if (!room(0)) return false;
        used++;
        return true;
    }

    /** A direct follow search is charged against the shared ceiling as well. */
    public static boolean takeFollow(long now) { return take(now); }

    private static void roll(long now) {
        if(now==tick)return;
        schedule(now);
        pathReserve=tick==now-1?pathDemand:0;
        rayReserve=tick==now-1?rayDemand:0;
        pathDemand=rayDemand=farPaths=farRays=0;
        tick=now;
        sharedUsed=used=floodUsed=coverUsed=raysUsed=followUsed=0;
        closeLooks=closeShots=0;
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
    public static boolean cover(long now) {return cover(now,0);}
    public static boolean cover(long now,double distance) {
        roll(now);
        if (coverUsed >= (distance<=NEAR?COVER_PER_TICK:3)) return false;
        coverUsed++;
        return true;
    }

    /** Takes n rays for this tick, all or none. */
    public static boolean ray(long now,int n) {return ray(now,n,0);}
    public static boolean ray(long now, int n, double distance) {
        roll(now);
        if (n <= 0) return true;
        if(distance>NEAR){
            rayDemand=Math.min(FAR_RAYS,rayDemand+Math.min(n,FAR_RAYS));
            if(n>FAR_RAYS-farRays || n>RAYS_PER_TICK-raysUsed)return false;
            farRays+=n;
        }else if(n>RAYS_PER_TICK-raysUsed-Math.max(0,rayReserve-farRays))return false;
        raysUsed += n;
        raysPeak=Math.max(raysPeak,rays(now));
        return true;
    }

    /** Only a nearby urban contact may borrow these rays. A look cannot spend the shot reserve. */
    static boolean closeRay(long now,int n,boolean shot){
        if(ray(now,n))return true;
        if(n>CLOSE_RAYS-(shot?closeShots:closeLooks))return false;
        if(shot)closeShots+=n;else closeLooks+=n;
        raysPeak=Math.max(raysPeak,rays(now));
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
        return nearestPlayer <= NEAR ? 20 : nearestPlayer <= MID ? 40 : 55;
    }

    /** Ticks between target looks (line-of-sight rays and target pick), by distance to the nearest player. */
    public static int look(double nearestPlayer) {
        return nearestPlayer <= NEAR ? 5 : nearestPlayer <= MID ? 10 : 24;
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
        raysUsed = sharedUsed = 0;
        closeLooks=closeShots=0;
        raysPeak = 0;
        pathDemand=rayDemand=farPaths=farRays=pathReserve=rayReserve=0;
    }
}
