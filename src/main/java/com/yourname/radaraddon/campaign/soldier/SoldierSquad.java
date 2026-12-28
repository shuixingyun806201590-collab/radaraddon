package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-2 (user 11-09: "交替掩护推进，机枪手负责压制"): one squad's shared state. Fireteam = member index % 2, the MG (member 0)
 * always on overwatch. While the squad is in contact (a member saw an enemy within {@link #CONTACT} ticks) the two teams take
 * turns of {@link #BOUND} ticks: one moves, the other covers; out of contact everyone moves. The objective sector and its point
 * live here too (SoldierObjective). Pure Java, top-level; one per squad, kept by SiegeInfantry.
 */
public final class SoldierSquad {
    // One short, transient copy of the leader's route. Never retain an entity, a Path, or a live Node.
    private final int[] trail=new int[24*3];
    private int trailSize;
    private long trailAt;
    private double trailX,trailZ;
    public void lead(long now,double x,double z){
        trailAt=now;trailSize=0;trailX=x;trailZ=z;
    }
    public boolean waypoint(int x,int y,int z){
        if(trailSize>=trail.length)return false;
        trail[trailSize++]=x;trail[trailSize++]=y;trail[trailSize++]=z;
        return true;
    }
    /** Apply the member's own formation offset. Return a validated flat prefix, or let vanilla search. */
    public int trace(long now,double goalX,double goalZ,int x,int y,int z,SoldierGround world,int[] out){
        double dx=goalX-trailX,dz=goalZ-trailZ;
        if(now<trailAt || now-trailAt>20 || trailSize<6 || dx*dx+dz*dz>100)return 0;
        int ox=(int)Math.round(dx),oz=(int)Math.round(dz);
        int start=-1,best=3;
        for(int i=0;i<trailSize;i+=3){
            if(trail[i+1]!=y)continue;
            int ax=trail[i]+ox-x,az=trail[i+2]+oz-z;
            if(Math.abs(ax)>1 || Math.abs(az)>1)continue;
            int d=ax*ax+az*az;
            if(d<best){best=d;start=i;}
        }
        if(start<0)return 0;
        int size=0;
        for(int i=start;i<trailSize && size+1<out.length;i+=3){
            int nx=trail[i]+ox,nz=trail[i+2]+oz;
            if(nx==x && nz==z)continue;
            if(trail[i+1]!=y || Math.abs(nx-x)>1 || Math.abs(nz-z)>1 || !world.standable(nx,y,nz))break;
            if(nx!=x && nz!=z && (!world.standable(nx,y,z) || !world.standable(x,y,nz)))break;
            out[size++]=x=nx;out[size++]=z=nz;
        }
        return size/2;
    }
    public static final int CONTACT = 60, BOUND = 100;
    public final int id, town;
    public final SquadMind mind;
    /** Explicit server-side roster provenance; ordinary squads and look-alike names never gain support access. */
    public boolean motorized;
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
    /** SOLDIER-4A: call-outs (SoldierShout rate), the squad's duck (SoldierThreats), the first contact of a fight. */
    public long shoutLast = Long.MIN_VALUE / 2;
    public final long[] shoutUrgent = SoldierShout.fresh();
    public final SoldierDuck duck = new SoldierDuck();
    /** SOLDIER-4A: ducking spots taken (x, z) under an aircraft, by the duck serial they belong to. */
    public final java.util.List<double[]> duckTaken = new java.util.ArrayList<>();
    public int duckTakenSerial = -1;

    /** SOLDIER-4A #3: a member of this team is actually moving up (ADVANCE) - refreshed by that member every tick. */
    /** Short cosmetic/stride boost on the current order. Never queues a new destination. */
    public long rushUntil;
    // Stagger shots at the same hull until the previous round can reach it.
    public long armorTarget,armorWait;
    public long boundingUntil = Long.MIN_VALUE / 2;
    public int boundTeam = -1;

    public void bounding(int member, long now) {
        boundingUntil = now + 2;
        boundTeam = relay.teamFor(member);
    }

    /** This member covers a squad mate of the other team who is moving up right now. */
    public boolean overwatch(int member, long now) {
        return now <= boundingUntil && boundTeam >= 0 && relay.teamFor(member) != boundTeam;
    }

    /** May the squad call this line now; if so records it. */
    public boolean shout(int line, long now) {
        if (!SoldierShout.allow(shoutLast, shoutUrgent, now, line)) return false;
        shoutLast = SoldierShout.record(shoutLast, shoutUrgent, now, line);
        return true;
    }

    /** First sighting after a quiet spell (SoldierShout.URGENT_GAP ticks without contact): call CONTACT. */
    public boolean freshContact(long now) {
        return now - lastContact > SoldierShout.URGENT_GAP;
    }

    /** SOLDIER-4A: claims a ducking spot at least SoldierThreats.SPREAD from the others of this duck; false when too close. */
    public boolean takeDuckSpot(double x, double z) {
        if (duckTakenSerial != duck.serial) { duckTaken.clear(); duckTakenSerial = duck.serial; }
        for (double[] t : duckTaken) if (Math.hypot(t[0] - x, t[1] - z) < SoldierThreats.SPREAD) return false;
        duckTaken.add(new double[]{x, z});
        return true;
    }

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
        // Runtime numbers can be reused. Friend squads restore a distinct persistent identity on join.
        mind=new SquadMind(town<0?java.util.UUID.randomUUID():java.util.UUID.nameUUIDFromBytes(
            (town+"/"+id+"/"+(int)x+"/"+(int)z).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        if(town>=0)mind.profile=SquadProfile.seeded(java.util.UUID.nameUUIDFromBytes(
            (town+"/"+ordered+"/"+(int)x+"/"+(int)z).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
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

    // ---- SOLDIER-4B3 (not saved) ----
    /** Claimed cover / firing cells, one per member. */
    public final SoldierDistrict district = new SoldierDistrict();
    public final SoldierRelay relay = new SoldierRelay();
    public long retreatRetry;
    public final SoldierClaims claims = new SoldierClaims();
    /** INF-GRENADE: one wind-up per squad; no static world or entity references. */
    public final SoldierGrenadeGate grenades = new SoldierGrenadeGate();
    /** SOLDIER-ANIM-P: lean-out cells being peeked from, one soldier at a time (claimed at the peek, released at home / death). */
    public final SoldierClaims leanClaims = new SoldierClaims();
    /** The last contact was another side's soldier (watching from cover then does not patrol); the trade's killer was a soldier. */
    public boolean lastContactSoldier, tradeSoldier;

    public void sawEnemy(long now, boolean soldier) {
        lastContact = now;
        lastContactSoldier = soldier;
    }

    public boolean inContact(long now) {
        return now - lastContact <= CONTACT;
    }

    /** May this member move now: out of contact always; in contact only on its team's turn, never the MG. */
    public boolean mayMove(int member, boolean mg, long now) {
        return mayMove(member, mg, now, false);
    }

    /** SOLDIER-4B1: falling back (retreating) the MG bounds too, on its team's turn. */
    public boolean mayMove(int member, boolean mg, long now, boolean retreating) {
        if (!inContact(now)) return true;
        if (mg && !retreating) return false;
        return team(member) == (int) Math.floorMod(now / BOUND, 2L);
    }

    // ---- SOLDIER-4B1: smoke and falling back (not saved) ----

    public static final int HOLD_THROW = 0, RELEASE_NOW = 1, CANCEL = 2;
    /** The trade spot is the real killer's (SiegeInfantry.down's known); force the next objective pass to rewrite the goals. */
    public boolean tradeKnown, forcePick;
    /** Members the squad was spawned with. */
    public int size;
    public boolean smokeSpent;
    public long smokeAt = Long.MIN_VALUE / 2;
    /** A throw on: by which member, from when, to where. */
    public int throwBy = -1;
    public long throwFrom = Long.MIN_VALUE / 2;
    public double throwX, throwY, throwZ;
    public boolean throwPending;
    public boolean retreatDone;
    public long retreatSince = Long.MIN_VALUE / 2, holdUntil = Long.MIN_VALUE / 2;
    public double retreatX, retreatZ;

    /** Running back to the fall-back point (until there or SoldierRetreat.MAX_RUN; arriving sets holdUntil). */
    public boolean retreating(long now) {
        return now >= retreatSince && now - retreatSince < SoldierRetreat.MAX_RUN && holdUntil == Long.MIN_VALUE / 2;
    }

    public boolean holding(long now) {
        return now < holdUntil;
    }

    /**
     * No objective pick, patrol or search for this squad now: falling back, holding, or a run just past MAX_RUN whose hold the
     * next objective pass writes (no one-tick gap).
     */
    public boolean skipPick(long now) {
        return retreating(now) || holding(now) || retreatSince != Long.MIN_VALUE / 2 && holdUntil == Long.MIN_VALUE / 2;
    }

    /** Arrived (or ran long enough): hold HOLD ticks from now. */
    public void hold(long now) {
        holdUntil = now + SoldierRetreat.HOLD;
    }

    public static final int FALL_NONE = 0, FALL_ON = 1, FALL_OVER = 2;

    /** The fall-back starts now toward (x, z) (once per squad); the patrol loop is dropped. */
    public void cancelRetreat() {
        relay.resetOrder();
        retreatSince = holdUntil = Long.MIN_VALUE / 2;
    }

    public void startRetreat(long now, double x, double z) {
        relay.resetOrder();
        retreatDone = true;
        retreatX = x;
        retreatZ = z;
        retreatSince = now;
        holdUntil = Long.MIN_VALUE / 2;
        route = null;
        goalX = x;
        goalZ = z;
    }

    /**
     * One objective pass (once a second) of a fall-back, the squad's centre toPoint from its point: on the way - there or run
     * long enough -> hold (FALL_ON); holding (FALL_ON); the hold just over -> pick again at once, goals rewritten (FALL_OVER);
     * else FALL_NONE.
     */
    public int fallStep(long now, double toPoint) {
        if (retreatSince != Long.MIN_VALUE / 2 && holdUntil == Long.MIN_VALUE / 2) {
            if (SoldierRetreat.over(now - retreatSince, toPoint)) hold(now);
            return FALL_ON;
        }
        if (holding(now)) return FALL_ON;
        if (holdUntil != Long.MIN_VALUE / 2) {
            holdUntil = Long.MIN_VALUE / 2;
            retreatSince = Long.MIN_VALUE / 2;
            lastPick = Long.MIN_VALUE / 2;
            forcePick = true;
            return FALL_OVER;
        }
        return FALL_NONE;
    }

    /** The objective pass keeps the squad's goals: same sector, goals set, not forced to rewrite them. */
    public boolean samePick(int pick, boolean hasGoal) {
        return pick == objective && lastPick > 0 && hasGoal && !forcePick;
    }

    /** Who throws the squad's smoke: the alive non-MG member with the lowest number; all MGs: the lowest alive; none: -1. */
    public static int leader(int[] members, boolean[] mg, boolean[] alive) {
        int best = -1, bestAny = -1;
        for (int i = 0; i < members.length; i++) {
            if (!alive[i]) continue;
            if (bestAny < 0 || members[i] < bestAny) bestAny = members[i];
            if (!mg[i] && (best < 0 || members[i] < best)) best = members[i];
        }
        return best >= 0 ? best : bestAny;
    }

    public void startThrow(int member, long now, double x, double y, double z) {
        throwBy = member;
        throwFrom = now;
        throwX = x;
        throwY = y;
        throwZ = z;
        throwPending = true;
    }

    /** This member's throw this tick: too late -> CANCEL (first), due -> RELEASE_NOW, else HOLD_THROW. Never sets smokeAt. */
    public int throwStep(long now, int member) {
        if (!throwPending || throwBy != member) return HOLD_THROW;
        if (now - throwFrom > SoldierSmoke.THROW_TIMEOUT) { throwPending = false; return CANCEL; }
        if (now >= throwFrom + SoldierSmoke.RELEASE) { throwPending = false; return RELEASE_NOW; }
        return HOLD_THROW;
    }

    /** A throw is on and not stale: a thrower who died or stopped thinking frees the squad after THROW_TIMEOUT (review M1). */
    public boolean pending(long now) {
        return throwPending && now - throwFrom <= SoldierSmoke.THROW_TIMEOUT;
    }

    /** The round is out (its entity added): the squad's smoke gap starts now. */
    public void released(long now) {
        smokeAt = now;
    }
}

