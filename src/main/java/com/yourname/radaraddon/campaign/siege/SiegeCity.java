package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import java.util.List;

/** Server-side capture, score and reward clocks for one town. */
public final class SiegeCity {
    public int infantryCap = SiegeDirector.INFANTRY_CAP;
    public static final int EV_TAKE = 0, EV_LOST = 1, EV_HOLD = 2, EV_WIN = 3;
    public static final double PAUSE_AFTER = 600, DRIFT_EVERY = 600;
    static final int FORMAT = 2, EXTRA = 14;
    public static final int DURATION=1800, SCORE_PERIOD=5;
    public final SiegeCommander ours=new SiegeCommander(SiegeCapture.OURS);
    public final SiegeCommander foe=new SiegeCommander(SiegeCapture.FOE);
    public int friendlyHqX,friendlyHqZ,enemyHqX,enemyHqZ,cityRadius;
    public final int hqRadius=SiegeLayout.BASE_RADIUS;
    public int scoreOurs,scoreFoe;
    public double remainingSec=DURATION,scoreAccumSec;
    public boolean lost;
    public boolean conquest;
    public long nextOurs,nextFoe;

    public void headquarters(SiegeLayout layout){
        cityRadius=layout.radius;
        friendlyHqX=layout.friendly.x; friendlyHqZ=layout.friendly.z;
        enemyHqX=layout.enemy.x; enemyHqZ=layout.enemy.z;
    }

    public boolean inBase(int x,int z,boolean friendly){
        return Math.hypot(x-(friendly?friendlyHqX:enemyHqX),z-(friendly?friendlyHqZ:enemyHqZ))<=hqRadius;
    }

    public int enemyHeld(){
        int count=0;
        for(var c:cap)if(c.holder==SiegeCapture.FOE)count++;
        return count;
    }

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
        SiegeCity city=new SiegeCity(zone, capital, kinds, reach, sec.touch, seed);
        if(sec.layout!=null)city.headquarters(sec.layout);
        return city;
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
        if (won() || lost || !(dt>0) || !Double.isFinite(dt)) return;
        // Sample ownership at each scoring boundary, including the last one before overtime.
        while(dt>0 && !won() && !lost) {
            double slice=Math.min(dt,SCORE_PERIOD-scoreAccumSec);
            if(remainingSec>0)slice=Math.min(slice,remainingSec);
            clock+=slice;
            dt-=slice;
            scoreAccumSec+=slice;
            remainingSec=Math.max(0,remainingSec-slice);
            for (int i=0;i<sectors;i++) {
                int previous=cap[i].holder;
                int took=cap[i].step(players[i],enemies[i],rate(i),slice);
                if(took>0){
                    lastTaken=i;
                    newTaken++;
                    events.add(new int[]{EV_TAKE,i,income.take(i,kinds[i])});
                }else if(previous==SiegeCapture.OURS && cap[i].holder!=previous){
                    newLost++;
                    events.add(new int[]{EV_LOST,i,0});
                }
            }
            int blue=held(),red=enemyHeld();
            if(scoreAccumSec>=SCORE_PERIOD){
                scoreOurs+=blue;
                scoreFoe+=red;
                scoreAccumSec=0;
            }
            int pay=income.hold(blue,inTown,slice);
            if(pay>0)events.add(new int[]{EV_HOLD,-1,pay});
            if(remainingSec<=0){
                int result=Integer.compare(scoreOurs,scoreFoe);
                if(result==0)result=Integer.compare(blue,red);
                if(result>0)events.add(new int[]{EV_WIN,-1,income.win()});
                else if(result<0)lost=true;
            }
        }
    }

    public void settle(){
        events.clear();
        if(won() || lost)return;
        remainingSec=0;
        if(scoreOurs>=scoreFoe)events.add(new int[]{EV_WIN,-1,income.win()});
        else lost=true;
    }

    /** Administrative takes change ownership, never the match clock. */
    public void force(int i) {
        events.clear();
        if (won() || lost || i < 0 || i >= sectors || cap[i].holder == SiegeCapture.OURS && cap[i].v >= 1) return;
        cap[i].v = 1;
        cap[i].holder = SiegeCapture.OURS;
        cap[i].status = SiegeCapture.IDLE;
        lastTaken = i;
        newTaken++;
        events.add(new int[]{EV_TAKE, i, income.take(i, kinds[i])});
    }

    public boolean paused() {
        return !conquest && away >= PAUSE_AFTER;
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
     * The town's defenders when its siege begins (user 11-06 test: "我没看到什么敌人"): squads of SQUAD_MIN soldiers, the square
     * first, then the other sectors from the centre out, until INFANTRY_CAP; each {sector, soldiers}. Tanks for the garrison come
     * from SiegeDirector.garrison and go to the square.
     */
    public int[][] garrisonSquads() {
        Integer[] order = new Integer[sectors];
        for (int i = 0; i < sectors; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> {
            boolean sa = kinds[a] == SiegeZone.SQUARE, sb = kinds[b] == SiegeZone.SQUARE;
            if (sa != sb) return sa ? -1 : 1;
            int c = Double.compare(reach[a], reach[b]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        java.util.List<int[]> out = new java.util.ArrayList<>();
        int left = infantryCap;
        for (int i : order) {
            if (left < SiegeDirector.SQUAD_MIN) break;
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
        int n=9+3*sectors;
        int[] o = new int[n+EXTRA];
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
        o[n]=friendlyHqX; o[n+1]=friendlyHqZ; o[n+2]=enemyHqX; o[n+3]=enemyHqZ;
        o[n+4]=cityRadius; o[n+5]=scoreOurs; o[n+6]=scoreFoe;
        o[n+7]=Float.floatToIntBits((float)remainingSec);
        o[n+8]=Float.floatToIntBits((float)scoreAccumSec);
        o[n+9]=conquest?1:0; o[n+10]=lost?1:0;
        o[n+11]=hqRadius;
        o[n+12]=(int)nextOurs; o[n+13]=(int)nextFoe;
        return o;
    }

    public static int savedCount(int[] state) {
        if(state==null || state.length==0 || state[0]!=FORMAT)return 0;
        int cells=state.length-9-EXTRA;
        return cells==9 || cells==12 || cells==15 ? cells/3 : 0;
    }

    public static SiegeZone savedBase(int[] state,boolean friendly){
        if(savedCount(state)==0)return null;
        int i=state.length-EXTRA+(friendly?0:2);
        return new SiegeZone(SiegeZone.HOME,"",state[i],state[i+1],0);
    }

    /** When land was lost, retain the clock, both scores and the surviving approach/centre slots. */
    public boolean restore(int[] state,SiegeLayout layout){
        int old=savedCount(state);
        if(old>sectors){
            int[] reduced=new int[9+3*sectors+EXTRA];
            System.arraycopy(state,0,reduced,0,9);
            reduced[4]=-1;
            for(int i=0;i<sectors;i++){
                int prior=i==sectors/2?old/2:i==sectors-1?old-1:i;
                System.arraycopy(state,9+3*prior,reduced,9+3*i,3);
                if(state[4]==prior)reduced[4]=i;
            }
            System.arraycopy(state,state.length-EXTRA,reduced,reduced.length-EXTRA,EXTRA);
            state=reduced;
        }
        boolean ok=unpack(state);
        headquarters(layout);
        return ok;
    }

    /** Restores a packed state; false (and the state left fresh) when it does not fit this town (another format or sector count). */
    public boolean unpack(int[] o) {
        int n=9+3*sectors;
        if(o==null || o.length==0)return false;
        if(o[0]==1 && conquest){
            if(o.length<9)return false;
            income.holdPaid=o[5];
            for(int k=0;k<sectors && 11+3*k<o.length;k++)income.takenOnce[k]=o[11+3*k]!=0;
            return true;
        }
        if(o.length<n)return false;
        if(o[0]==FORMAT && o.length==n+EXTRA){
            float left=Float.intBitsToFloat(o[n+7]),part=Float.intBitsToFloat(o[n+8]);
            if(!(left>=0 && left<=DURATION && part>=0 && part<SCORE_PERIOD))return false;
            if(o[n+11]!=hqRadius)return false;
            nextOurs=o[n+12]; nextFoe=o[n+13];
            friendlyHqX=o[n]; friendlyHqZ=o[n+1]; enemyHqX=o[n+2]; enemyHqZ=o[n+3];
            cityRadius=o[n+4]; scoreOurs=o[n+5]; scoreFoe=o[n+6];
            remainingSec=left; scoreAccumSec=part; conquest=o[n+9]!=0;lost=o[n+10]!=0;
        }else if(o[0]!=1 || o.length!=n)return false;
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
