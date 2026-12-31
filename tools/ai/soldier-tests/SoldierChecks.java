import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;
import com.yourname.radaraddon.campaign.soldier.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * PL-016 S8 (SOLDIER-1) offline checks over the real production rule classes (campaign/soldier pure classes and the order
 * class): brain state machine, gun timing, shot scatter / line of sight, target choice, small vehicle damage, squads and the
 * per-town cap, the order queue, tank yield, cover, the client pose clock, the path budget, a director run with infantry, and
 * source contracts (own PathfinderMob, no raider class, own goal only, not saved, top-level types, queue wired, art present).
 * Usage: java SoldierChecks <repo root> [section ...]; exit 1 on any failure.
 */
public final class SoldierChecks {
    static int pass, fail;
    static Path root;

    static void check(boolean ok, String what) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + what); }
    }

    static void wardrobe() {
        int[] pair={0,2,3,1,0};
        for(int m=0;m<5;m++)for(int seed=0;seed<2;seed++) {
            int variant=SoldierOutfit.select(m==0?SoldierKind.LMG:SoldierKind.RIFLE,false,m,false,false,seed);
            check(variant==pair[m]*2+seed,"wardrobe: ordinary squad role and variation");
            check(SoldierOutfit.mobile(variant)==(m==1||m==2),"wardrobe: two mobile roles");
            check(SoldierOutfit.select(0,false,m,true,false,seed)==8+seed,"wardrobe: airlift role");
            check(SoldierOutfit.select(0,true,m,false,false,seed)==0,"wardrobe: legacy marked role");
            check(SoldierOutfit.select(0,false,m,false,true,seed)==(MechanizedSquad.hasProp(m)?4:0)+seed,
                    "wardrobe: mechanized carriers");
        }
        for(int i=0;i<10;i++)check(SoldierOutfit.find(SoldierOutfit.name(i))==i,"wardrobe: NBT round trip");
        check(SoldierOutfit.find("")==-1 && SoldierOutfit.find("future")==-1,"wardrobe: legacy/unknown save");
        SoldierRigState r=new SoldierRigState();
        r.frame=new float[18*9];r.rests=new float[18*3];r.pelvis=1;r.spine=6;r.torso=7;
        r.rightForearm=13;r.leftForearm=15;
        System.arraycopy(new int[]{2,4,3,5,12,14,16,9},0,r.proneNodes,0,8);
        for(int variant:new int[]{4,6})for(int t=0;t<=32;t++){
            Arrays.fill(r.frame,0);
            SoldierFlourish.apply(r,variant,3,SoldierPose.THROW,false,t,1,t,-1,0,0);
            if(t==0||t==6||t==18||t==32)check(Arrays.equals(r.frame,new float[r.frame.length]),"wardrobe: hand anchor "+t);
            else if(t>6)check(r.frame[6*9+3]!=0,"wardrobe: wind-up and recovery");
        }
        for(int seed=0;seed<2;seed++){
            r.lowerClip=SoldierRigPlan.CROUCH;Arrays.fill(r.frame,0);
            SoldierFlourish.apply(r,2,seed,SoldierPose.CROUCH,false,1,-1,-1,-1,0,0);
            check(r.frame[r.proneNodes[seed]*9+3]>65 && r.frame[r.proneNodes[1-seed]*9+3]<10,"wardrobe: planted knee");
        }
        for(int rope:new int[]{0,1,7,14,16,30,100}){
            Arrays.fill(r.frame,0);r.frame[16*9+6]=1;
            SoldierFlourish.apply(r,8,0,SoldierPose.HOLD,false,10,1,-1,1,rope,0);
            check(r.frame[16*9+6]==0 && r.frame[2*9+4]>0 && r.frame[4*9+4]<0,"wardrobe: seated hips and free hands");
            for(float v:r.frame)if(!Float.isFinite(v))check(false,"wardrobe: finite transport pose");
        }
    }

    static void motor() {
        int[] roster=MotorSquad.roster(0);
        check(Arrays.stream(roster).filter(role->role==MotorSquad.GRENADIER).count()==3,"three grenadier IDs");
        check(MotorSquad.label(11,MotorSquad.GRENADIER).equals("枪榴弹兵")&&MotorSquad.label(8,SoldierKind.RIFLE).equals("步枪兵"),"role independent of slot");
        check(Arrays.stream(roster).allMatch(role->SoldierKind.valid(MotorSquad.baseKind(role))),"bounded base kind");
        Map<String,Integer> roles=new HashMap<>();
        for(int i=0;i<MotorSquad.SIZE;i++) roles.merge(MotorSquad.role(i),1,Integer::sum);
        check(roles.equals(Map.of("队长",1,"火箭筒兵",4,"机枪手",3,"枪榴弹兵",3,"步枪兵",2)),"motor: exact roster");
        check(MotorSquad.room(0)&&MotorSquad.room(13)&&!MotorSquad.room(14)&&!MotorSquad.room(26),"motor: full groups only");
        SoldierGround floor=new SoldierGround(){
            public boolean solid(int x,int y,int z){return false;}
            public boolean standable(int x,int y,int z){return x>=0&&x<5&&z>=0&&z<5;}
        };
        int[][] cells=MotorSquad.cells(floor,0,0,0);
        Set<String> occupied=new HashSet<>();
        for(int[] pair:cells) occupied.add(Arrays.toString(pair));
        check(occupied.size()==13,"motor: unique positions");
        check(MotorSquad.cells(floor,-4,0,-4)==null,"motor: wait for space");
    }

    public static void main(String[] a) throws Exception {
        check(!FriendRules.full(true,11,31) && FriendRules.full(true,12,12), "one transport per player");
        check(!FriendRules.full(false,14,31) && FriendRules.full(false,15,15), "independent regular cap");
        check(FriendRules.full(true,0,32) && FriendRules.full(false,0,32), "server caps");
        root = Path.of(a.length > 0 ? a[0] : ".");
        Set<String> only = new HashSet<>(Arrays.asList(a).subList(Math.min(1, a.length), a.length));
        if (only.isEmpty() || only.contains("wardrobe")) wardrobe();
        if (only.isEmpty() || only.contains("motor")) motor();
        if (only.isEmpty() || only.contains("brain")) brain();
        if (only.isEmpty() || only.contains("gun")) gun();
        if (only.isEmpty() || only.contains("shot")) shot();
        if (only.isEmpty() || only.contains("targets")) targets();
        if (only.isEmpty() || only.contains("squads")) squads();
        if (only.isEmpty() || only.contains("queue")) queue();
        if (only.isEmpty() || only.contains("yield")) yieldTank();
        if (only.isEmpty() || only.contains("cover")) cover();
        if (only.isEmpty() || only.contains("pose")) pose();
        if (only.isEmpty() || only.contains("budget")) budget();
        if (only.isEmpty() || only.contains("sim")) sim();
        if (only.isEmpty() || only.contains("contract")) contract();
        if (only.isEmpty() || only.contains("soldier2")) soldier2();
        if (only.isEmpty() || only.contains("soldier2b")) soldier2b();
        if (only.isEmpty() || only.contains("soldier3")) soldier3();
        if (only.isEmpty() || only.contains("soldier4a")) soldier4a();
        if (only.isEmpty() || only.contains("soldier4d1")) soldier4d1();
        if (only.isEmpty() || only.contains("soldierfix1")) soldierfix1();
        if (only.isEmpty() || only.contains("soldier4as")) soldier4as();
        if (only.isEmpty() || only.contains("soldier4d2a")) soldier4d2a();
        if (only.isEmpty() || only.contains("soldier4b1")) soldier4b1();
        if (only.isEmpty() || only.contains("soldier4b3")) soldier4b3();
        if (only.isEmpty() || only.contains("anim")) anim();
        if (only.isEmpty() || only.contains("animp")) animPeek();
        if (only.isEmpty() || only.contains("anim2")) anim2(root);
        if (only.isEmpty() || only.contains("peek")) peekTempo();
        System.out.println("soldier checks: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---------------- brain ----------------

    static SoldierSense sense() {
        return new SoldierSense();
    }

    static void brain() {
        Random rng = new Random(1);
        // nothing in sight, a far point: walk; there: hold
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s = sense();
        s.goal = true;
        b.step(s, rng);
        check(b.state == SoldierBrain.MOVE && b.pose == SoldierPose.WALK && b.go == SoldierBrain.GO_GOAL && !b.fire, "brain: walks to the squad point");
        s.atGoal = true;
        b.step(s, rng);
        check(b.state == SoldierBrain.HOLD && b.pose == SoldierPose.HOLD && b.go == SoldierBrain.GO_NONE, "brain: holds at the point");

        // a target: shoulder 24 ticks, then fire; never before the raise
        b = new SoldierBrain(SoldierKind.RIFLE);
        s = sense();
        s.target = true;
        s.targetDist = 30;
        int first = -1;
        for (int t = 0; t < 60; t++) {
            b.step(s, rng);
            check(b.pose == SoldierPose.AIM, "brain: aim pose while engaging (t=" + t + ")");
            if (b.fire && first < 0) first = t;
        }
        check(first == SoldierKind.RAISE - 1, "brain: first round right after the 24-tick raise (got " + first + ")");

        // friendly in the line of fire: no round
        b = new SoldierBrain(SoldierKind.RIFLE);
        s.friendlyInLine = true;
        int shots = 0;
        for (int t = 0; t < 100; t++) if (b.step(s, rng).fire) shots++;
        check(shots == 0, "brain: holds fire with a friendly in the line");
        s.friendlyInLine = false;

        // empty magazine: reload pose for the reload time, no fire, then raise again
        b = new SoldierBrain(SoldierKind.RIFLE);
        int t = 0;
        while (b.gun.rounds > 0 && t < 2000) { b.step(s, rng); t++; }
        check(b.gun.reloading(), "brain: empty magazine starts a reload");
        int reloadTicks = 0, fireDuring = 0;
        while (b.gun.reloading() && reloadTicks < 1000) {
            b.step(s, rng);
            reloadTicks++;
            if (b.fire) fireDuring++;
            if (b.gun.reloading()) check(b.pose == SoldierPose.RELOAD, "brain: reload pose during reload");
        }
        check(reloadTicks == SoldierKind.RELOAD[SoldierKind.RIFLE] - 1 || reloadTicks == SoldierKind.RELOAD[SoldierKind.RIFLE], "brain: reload lasts the kind's 64 ticks (got " + reloadTicks + ")");
        check(fireDuring == 0, "brain: no round while reloading");
        check(b.gun.rounds == SoldierKind.MAGAZINE[SoldierKind.RIFLE], "brain: magazine full after the reload");
        int again = -1;
        for (int k = 0; k < 40; k++) if (b.step(s, rng).fire) { again = k; break; }
        check(again >= SoldierKind.RAISE - 2, "brain: raises again before firing after a reload (fired at " + again + ")");

        // a tank in the way beats everything
        b = new SoldierBrain(SoldierKind.LMG);
        s = sense();
        s.target = true;
        s.yieldTank = true;
        b.step(s, rng);
        check(b.state == SoldierBrain.YIELD && b.go == SoldierBrain.GO_ASIDE && !b.fire, "brain: steps aside for a tank first");

        // hit in the open with cover near: run to cover, then fight
        b = new SoldierBrain(SoldierKind.RIFLE);
        s = sense();
        s.target = true;
        s.hurt = true;
        s.coverNear = true;
        b.step(s, rng);
        check(b.state == SoldierBrain.COVER && b.go == SoldierBrain.GO_COVER, "brain: runs to cover when hit in the open");
        s.inCover = true;
        b.step(s, rng);
        check(b.state == SoldierBrain.ENGAGE, "brain: fights from cover");
        // no endless dodging: after a run, the rest timer keeps it fighting
        s.inCover = false;
        b.step(s, rng);
        check(b.state == SoldierBrain.ENGAGE, "brain: no second cover run right after one");
        // the shoulder SAM never runs off to cover
        SoldierBrain v = new SoldierBrain(SoldierKind.VERBA);
        s = sense();
        s.target = true;
        s.hurt = true;
        s.coverNear = true;
        v.step(s, rng);
        check(v.state == SoldierBrain.ENGAGE, "brain: shoulder SAM keeps tracking under fire");

        // MG suppression after the target ducks; the rifle stops
        SoldierBrain mg = new SoldierBrain(SoldierKind.LMG), rf = new SoldierBrain(SoldierKind.RIFLE);
        s = sense();
        s.target = true;
        for (int k = 0; k < 30; k++) { mg.step(s, rng); rf.step(s, rng); }
        s.target = false;
        int mgShots = 0, rfShots = 0, lastMg = -1;
        for (int k = 0; k < 80; k++) {
            if (mg.step(s, rng).fire) { mgShots++; lastMg = k; check(mg.suppress, "brain: MG rounds after losing sight are suppression"); }
            if (rf.step(s, rng).fire) rfShots++;
        }
        check(mgShots > 0 && lastMg < SoldierBrain.SUPPRESS, "brain: MG suppresses for up to 30 ticks (" + mgShots + " rounds, last " + lastMg + ")");
        check(rfShots == 0, "brain: rifleman does not fire blind");
        check(rf.state != SoldierBrain.ENGAGE && rf.pose != SoldierPose.AIM, "brain: rifleman lowers after the search time");

        // shoulder SAM: no launch without the seeker's hold; launch after 30 ticks of hold; then the long cooldown
        v = new SoldierBrain(SoldierKind.VERBA);
        s = sense();
        s.target = true;
        int launches = 0;
        for (int k = 0; k < 200; k++) if (v.step(s, rng).fire) launches++;
        check(launches == 0, "brain: shoulder SAM never launches without a seeker hold");
        s.locked = true;
        int at = -1;
        for (int k = 0; k < 200; k++) if (v.step(s, rng).fire) { launches++; if (at < 0) at = k; }
        check(launches == 1 && at == SoldierKind.VERBA_LOCK - 1, "brain: one launch after 30 ticks of hold (at " + at + ", " + launches + " launches)");
        check(v.gun.reloading() && v.gun.reloadLeft > SoldierKind.RELOAD[SoldierKind.VERBA] - 200, "brain: launcher cooldown after a launch");
        int during = 0;
        while (v.gun.reloading()) if (v.step(s, rng).fire) during++;
        check(during == 0, "brain: no second launch inside the cooldown");

        // low magazine and nothing in sight: tops up
        b = new SoldierBrain(SoldierKind.RIFLE);
        b.gun.rounds = 5;
        s = sense();
        b.step(s, rng);
        check(b.state == SoldierBrain.RELOAD, "brain: reloads a low magazine in a lull");
    }

    // ---------------- gun ----------------

    static void gun() {
        for (int kind = 0; kind < 3; kind++) {
            Random rng = new Random(7 + kind);
            SoldierGun g = new SoldierGun(kind);
            List<Integer> fireTicks = new ArrayList<>();
            for (int t = 0; t < 20 * 60; t++) {
                g.tick(true);
                if (g.ready()) { g.fire(rng); fireTicks.add(t); }
            }
            // rate inside a burst never above the kind's
            int minGap = Integer.MAX_VALUE;
            for (int i = 1; i < fireTicks.size(); i++) minGap = Math.min(minGap, fireTicks.get(i) - fireTicks.get(i - 1));
            check(minGap >= SoldierKind.INTERVAL[kind], SoldierKind.ART[kind] + ": never faster than its rate (min gap " + minGap + ")");
            // bursts: runs of INTERVAL gaps
            List<Integer> bursts = new ArrayList<>();
            int run = 1;
            for (int i = 1; i < fireTicks.size(); i++) {
                int gap = fireTicks.get(i) - fireTicks.get(i - 1);
                if (gap == SoldierKind.INTERVAL[kind] && kind != SoldierKind.SNIPER) run++;
                else { bursts.add(run); run = 1; }
            }
            int lo = Integer.MAX_VALUE, hi = 0;
            for (int i = 0; i < bursts.size() - 1; i++) { lo = Math.min(lo, bursts.get(i)); hi = Math.max(hi, bursts.get(i)); }
            if (kind == SoldierKind.SNIPER) check(hi == 1, "marksman: single shots");
            else check(lo >= 1 && hi <= SoldierKind.BURST[kind][1] && hi >= SoldierKind.BURST[kind][0], SoldierKind.ART[kind] + ": bursts within " + Arrays.toString(SoldierKind.BURST[kind]) + " (" + lo + ".." + hi + ")");
            double perMin = fireTicks.size();
            System.out.printf("  %s: %d rounds/min sustained (with reloads)%n", SoldierKind.ART[kind], fireTicks.size());
            check(perMin > 0, SoldierKind.ART[kind] + ": fires");
        }
        // MG holds longer bursts than the rifle; rifle and MG sustain more than the marksman
        check(SoldierKind.BURST[SoldierKind.LMG][0] > SoldierKind.BURST[SoldierKind.RIFLE][1], "MG bursts longer than the rifle's (suppression)");
        check(SoldierKind.MAGAZINE[SoldierKind.LMG] > SoldierKind.MAGAZINE[SoldierKind.RIFLE], "MG box bigger than the rifle magazine");
        check(SoldierKind.DAMAGE[SoldierKind.SNIPER] > 2 * SoldierKind.DAMAGE[SoldierKind.RIFLE] && SoldierKind.RANGE[SoldierKind.SNIPER] > SoldierKind.RANGE[SoldierKind.LMG], "marksman: far, single, heavy");
        // anchors: under the player's mounted MG round (4.0); the marksman does not one-shot a bare player (20)
        check(SoldierKind.DAMAGE[SoldierKind.RIFLE] < 4.0f && SoldierKind.DAMAGE[SoldierKind.LMG] < 4.0f, "gunner rounds stay under the mounted MG's 4.0");
        check(SoldierKind.DAMAGE[SoldierKind.SNIPER] < 20f / 2, "marksman needs three hits on a bare player");
        // no raise, no fire
        SoldierGun g = new SoldierGun(SoldierKind.RIFLE);
        for (int t = 0; t < SoldierKind.RAISE - 1; t++) { g.tick(true); check(!g.ready(), "gun: not ready before the raise (" + t + ")"); }
        g.tick(false);
        check(g.raised == 0, "gun: dropping the aim resets the raise");
        // verba: one missile, then the cooldown
        g = new SoldierGun(SoldierKind.VERBA);
        for (int t = 0; t < SoldierKind.RAISE; t++) g.tick(true);
        check(g.ready(), "verba: ready after the raise");
        g.fire(new Random(1));
        check(g.reloading() && g.reloadLeft == SoldierKind.RELOAD[SoldierKind.VERBA] && g.rounds == 0, "verba: launch empties the tube, cooldown starts");
        check(SoldierKind.RELOAD[SoldierKind.VERBA] >= 5 * 100, "verba: cooldown well over a player's MANPADS 100 ticks");
        check(SoldierKind.RANGE[SoldierKind.VERBA] == 400, "verba: range = MANPADS lock range 400");
    }

    // ---------------- shot ----------------

    static void shot() {
        Random rng = new Random(3);
        double[] o = {0, 1.5, 0}, t = {0, 1.5, 100};
        for (int kind = 0; kind < 3; kind++) {
            double sum = 0, sum2 = 0;
            int n = 4000;
            for (int i = 0; i < n; i++) {
                double[] d = SoldierShot.scatter(o, t, SoldierShot.sigma(kind, false), rng);
                double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d[2]))));
                sum += ang;
                sum2 += ang * ang;
                check(Math.abs(Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]) - 1) < 1e-9, "shot: unit direction");
            }
            double rms = Math.sqrt(sum2 / n), expect = SoldierKind.SIGMA_DEG[kind] * Math.sqrt(2);
            check(Math.abs(rms - expect) < 0.08 * expect, SoldierKind.ART[kind] + ": scatter rms " + String.format("%.3f", rms) + " ~ sigma*sqrt2 " + String.format("%.3f", expect));
            double walking = 0;
            for (int i = 0; i < n; i++) {
                double[] d = SoldierShot.scatter(o, t, SoldierShot.sigma(kind, true), rng);
                double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d[2]))));
                walking += ang * ang;
            }
            check(Math.sqrt(walking / n) > 1.8 * rms, SoldierKind.ART[kind] + ": walking doubles the scatter");
        }
        // hit chance on a player-sized box at 100: marksman >> rifle
        double[] box = {-0.4, 0.6, 99.7, 0.4, 2.4, 100.3};
        int hitR = 0, hitS = 0, n = 4000;
        for (int i = 0; i < n; i++) {
            if (SoldierShot.enter(o, SoldierShot.scatter(o, t, SoldierShot.sigma(SoldierKind.RIFLE, false), rng), box, 200) >= 0) hitR++;
            if (SoldierShot.enter(o, SoldierShot.scatter(o, t, SoldierShot.sigma(SoldierKind.SNIPER, false), rng), box, 200) >= 0) hitS++;
        }
        double[] t40 = {0, 1.5, 40}, box40 = {-0.4, 0.6, 39.7, 0.4, 2.4, 40.3};
        int hit40 = 0, hitM40 = 0;
        for (int i = 0; i < n; i++) {
            if (SoldierShot.enter(o, SoldierShot.scatter(o, t40, SoldierShot.sigma(SoldierKind.RIFLE, false), rng), box40, 200) >= 0) hit40++;
            if (SoldierShot.enter(o, SoldierShot.scatter(o, t40, SoldierShot.sigma(SoldierKind.LMG, false), rng), box40, 200) >= 0) hitM40++;
        }
        System.out.printf("  hit chance on a standing player: at 40 rifle %.0f%%, MG %.0f%%; at 100 rifle %.0f%%, marksman %.0f%%%n",
                100.0 * hit40 / n, 100.0 * hitM40 / n, 100.0 * hitR / n, 100.0 * hitS / n);
        check(hitS > 0.8 * n && hitR < 0.2 * n, "shot: marksman accurate at 100, rifle not");
        check(hit40 > 0.15 * n && hit40 < 0.7 * n && hitM40 < hit40, "shot: rifle at 40 hits a fair share, the MG less (area fire)");
        // box entry geometry
        check(Math.abs(SoldierShot.enter(o, new double[]{0, 0, 1}, box, 200) - 99.7) < 1e-9, "shot: enters the box at its near face");
        check(SoldierShot.enter(o, new double[]{0, 0, 1}, box, 50) < 0, "shot: box beyond range is not hit");
        check(SoldierShot.enter(o, new double[]{0, 0, -1}, box, 200) < 0, "shot: box behind is not hit");
        // line of sight: what the round meets first
        check(SoldierShot.judge(40, -1, false) == SoldierShot.BODY, "judge: open line hits the body");
        check(SoldierShot.judge(40, 20, false) == SoldierShot.BLOCK, "judge: wall in front stops the round");
        check(SoldierShot.judge(40, 20, true) == SoldierShot.HULL, "judge: a hull in front takes the round");
        check(SoldierShot.judge(15, 20, false) == SoldierShot.BODY, "judge: body in front of the wall is hit");
        check(SoldierShot.judge(-1, -1, false) == SoldierShot.MISS, "judge: nothing on the ray is a miss");
    }

    // ---------------- targets ----------------

    static SoldierContact c(int type, long id, double dist) {
        return new SoldierContact(type, id, dist, true, false);
    }

    static void targets() {
        List<SoldierContact> l = new ArrayList<>(List.of(c(SoldierContact.AIR, 1, 200), c(SoldierContact.GROUND, 2, 30), c(SoldierContact.PERSON, 3, 60)));
        check(SoldierTargets.pick(SoldierKind.VERBA, l, 0) == 0, "targets: shoulder SAM takes the aircraft");
        check(SoldierTargets.pick(SoldierKind.RIFLE, l, 0) == 2, "targets: rifleman takes the person on foot before a nearer vehicle");
        List<SoldierContact> air = List.of(c(SoldierContact.AIR, 1, 30));
        for (int k = 0; k < 3; k++) check(SoldierTargets.pick(k, air, 0) < 0, SoldierKind.ART[k] + ": never shoots an aircraft");
        List<SoldierContact> ground = List.of(c(SoldierContact.GROUND, 2, 30), c(SoldierContact.PERSON, 3, 30));
        check(SoldierTargets.pick(SoldierKind.VERBA, ground, 0) < 0, "targets: shoulder SAM never shoots a person or a ground vehicle");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(c(SoldierContact.GROUND, 2, 30)), 0) == 0, "targets: rifleman takes a vehicle with no person");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(c(SoldierContact.GROUND, 2, 70)), 0) < 0, "targets: vehicle only inside 80% of the range");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(new SoldierContact(SoldierContact.PERSON, 3, 30, true, true)), 0) < 0, "targets: never the campaign side / an exempt player");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(new SoldierContact(SoldierContact.PERSON, 3, 30, false, false)), 0) < 0, "targets: no line of sight, no target");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(c(SoldierContact.PERSON, 3, 80)), 0) < 0, "targets: rifle range 72");
        check(SoldierTargets.pick(SoldierKind.SNIPER, List.of(c(SoldierContact.PERSON, 3, 130)), 0) == 0, "targets: marksman reaches 130");
        check(SoldierTargets.pick(SoldierKind.VERBA, List.of(c(SoldierContact.AIR, 1, 390)), 0) == 0 && SoldierTargets.pick(SoldierKind.VERBA, List.of(c(SoldierContact.AIR, 1, 410)), 0) < 0, "targets: shoulder SAM 400");
        // sticky: keep the current target unless a person comes in at under half its distance
        List<SoldierContact> two = List.of(c(SoldierContact.PERSON, 3, 30), c(SoldierContact.PERSON, 4, 50));
        check(SoldierTargets.pick(SoldierKind.RIFLE, two, 4) == 1, "targets: keeps its current target");
        List<SoldierContact> close = List.of(c(SoldierContact.PERSON, 3, 20), c(SoldierContact.PERSON, 4, 50));
        check(SoldierTargets.pick(SoldierKind.RIFLE, close, 4) == 0, "targets: switches to a person at under half the distance");
        // VS vehicles take only small damage: rare chips of soft blocks
        for (int k = 0; k < 3; k++) check(SoldierKind.VEHICLE_CHIP[k] > 0 && SoldierKind.VEHICLE_CHIP[k] <= 0.2, SoldierKind.ART[k] + ": chip chance small (" + SoldierKind.VEHICLE_CHIP[k] + ")");
        check(SoldierKind.CHIP_HARDNESS <= 2.0f, "vehicle damage: only blocks up to planks hardness");
        check(SoldierShot.judge(30, 10, true) == SoldierShot.HULL, "vehicle damage: a round on a hull never reaches the crew behind it");
    }

    // ---------------- squads, cap, queue ----------------

    static int count(int[] k, int kind) {
        int n = 0;
        for (int x : k) if (x == kind) n++;
        return n;
    }

    static void squads() {
        for (int n = 1; n <= 9; n++) {
            int[] k = SoldierSquads.compose(n, false);
            check(k.length >= 4 && k.length <= 6, "squad of " + n + " clamped to 4..6 (" + k.length + ")");
            check(count(k, SoldierKind.LMG) == 1, "squad: one MG");
            check(count(k, SoldierKind.SNIPER) == (k.length >= 5 ? 1 : 0), "squad: a marksman from five");
            check(count(k, SoldierKind.VERBA) == 0, "squad: no shoulder SAM with nobody flying");
            check(count(SoldierSquads.compose(n, true), SoldierKind.VERBA) == 1, "squad: one shoulder SAM when someone flies");
        }
        check(SoldierSquads.size(6, 1) == 4 && SoldierSquads.size(6, 2) == 5 && SoldierSquads.size(6, 3) == 6 && SoldierSquads.size(4, 4) == 4 && SoldierSquads.size(9, 9) == 6,
                "squad: size 4..6 and at most 3 + players");
        check(SoldierSquads.size(6, 1) < 5, "squad: a lone player's squad alone cannot block a capture (5)");
        check(SoldierSquads.room(0) == 24 && SoldierSquads.room(20) == 4 && SoldierSquads.room(24) == 0 && SoldierSquads.room(30) == 0, "cap: 24 a town");
        check(SoldierSquads.canOrder(20) && !SoldierSquads.canOrder(21), "cap: director may order while a whole squad fits");
        Set<String> spots = new HashSet<>();
        for (int i = 0; i < 6; i++) { double[] o = SoldierSquads.offset(i, 6); spots.add(Math.round(o[0] * 10) + "," + Math.round(o[1] * 10)); }
        check(spots.size() == 6, "squad: members' points all differ");
    }

    static void queue() {
        // one mixed squad per director order (kind 0); split on our side
        int[] k6 = SoldierRoster.squad(6, 3, 0, true);
        check(k6.length == 6 && count(k6, SoldierKind.LMG) == 1 && count(k6, SoldierKind.SNIPER) == 1 && count(k6, SoldierKind.VERBA) == 1 && count(k6, SoldierKind.RIFLE) == 3,
                "squad: 6 = 1 MG, 1 marksman, 1 shoulder SAM, 3 riflemen (" + Arrays.toString(k6) + ")");
        check(SoldierRoster.squad(6, 1, 0, false).length == 4, "squad: a lone player gets four");
        check(SoldierRoster.squad(6, 3, 21, false).length == 3, "squad: trimmed to the room under 24");
        int[] k2 = SoldierRoster.squad(6, 3, 22, true);
        check(k2.length == 2 && k2[0] == SoldierKind.LMG && k2[1] == SoldierKind.VERBA, "squad: two places left keep the MG and the shoulder SAM (" + Arrays.toString(k2) + ")");
        check(SoldierRoster.squad(6, 3, 24, true).length == 0, "squad: a full town spawns nothing");
        // spawn sectors: enemy-held next to the target first
        boolean[][] touch = new boolean[5][5];
        touch[0][1] = touch[1][0] = touch[0][2] = touch[2][0] = true;
        int[] holder = {1, 1, -1, -1, 0};   // target 0 ours; 1 ours (touching); 2 foe (touching); 3 foe; 4 neutral
        check(SoldierRoster.spawnOrder(0,touch,holder).equals(List.of(2,3)), "spawn: only enemy zones, adjacent first");
        check(SoldierRoster.spawnOrder(0,touch,new int[]{-2,-2,-2,-2,-2}).isEmpty(), "spawn: unknown is not enemy");
        int[] opening = {-1,-1,-1,-1,-1};
        check(SoldierRoster.spawnOrder(0,touch,opening).equals(List.of(1,2,3,4)), "spawn: walk from other zones");
        check(SoldierRoster.spawnOrder(0,touch,new int[]{1,-1,1,0,1}).isEmpty(), "spawn: no final sector reinforcements");
        check(SoldierRoster.spawnOrder(0,touch,new int[]{-1,1,1,0,1}).isEmpty(), "spawn: no final sector garrison");
        check(SoldierRoster.spawnOrder(-1,touch,opening).isEmpty(), "spawn: invalid destination");
        // a resumed siege (soldiers are not saved) re-garrisons the enemy-held sectors, square first, within 24
        int[] rk = {4, 4, 0, 2, 4, 4, 4, 4};          // sector kinds: the square is sector 2
        int[] rh = {-1, 1, -1, -1, 0, -1, -1, -1};    // sector 1 ours, sector 4 neutral
        List<int[]> rg = SoldierRoster.resumeGarrison(rk, rh, 0);
        check(rg.size() == 6 && rg.get(0)[0] == 2, "resume: square first, one squad per enemy-held sector (" + rg.size() + ")");
        boolean onlyFoe = true;
        for (int[] q : rg) onlyFoe &= rh[q[0]] == -1 && q[1] == 4;
        check(onlyFoe, "resume: no squad in a sector the players hold or contest");
        int[] all = new int[8]; Arrays.fill(all, -1);
        int[] k8 = new int[8];
        check(SoldierRoster.resumeGarrison(k8, all, 0).size() == 6, "resume: never more than 24 (6 squads of 4)");
        check(SoldierRoster.resumeGarrison(rk, new int[]{1, 1, 1, 1, 1, 1, 1, 1}, 0).isEmpty(), "resume: a town the players hold everywhere gets none");
        // spawn floor band: trust the sector's level near the real surface, else search under the surface (a level of 0)
        int[] bd = SoldierRoster.band(70, 72);
        check(bd[0] == 72 && bd[1] == 62, "band: street band round a trusted level (" + Arrays.toString(bd) + ")");
        bd = SoldierRoster.band(70, 85);
        check(bd[0] == 76 && bd[1] == 62, "band: a roof well above the level is skipped (" + Arrays.toString(bd) + ")");
        bd = SoldierRoster.band(0, 68);
        check(bd[0] == 68 && bd[1] == 56, "band: a seed level of 0 falls back to the surface (" + Arrays.toString(bd) + ")");
        check(bd[1] > 6, "band: never searches the deep underground for a bogus level");
        check(SoldierRoster.PER_SECOND >= 6 && SoldierRoster.PER_SECOND <= 8, "spawn: a whole opening garrison (6 squads) is taken in one second, more waits");
        // an opening garrison of 6 squads of 4 for one player: all fit under 24 and none is trimmed below 4
        int open = 0;
        for (int i = 0; i < 6; i++) { int[] k = SoldierRoster.squad(4, 1, open, false); check(k.length == 4, "garrison: squad " + i + " of 4 kept whole"); open += k.length; }
        check(open == 24 && SoldierRoster.squad(4, 1, open, false).length == 0, "garrison: 6 x 4 = 24, a seventh squad gets no room");
        // take: every fresh order off the head, stale dropped
        ArrayDeque<CampaignSiegeInfantryOrder> q = new ArrayDeque<>();
        q.add(new CampaignSiegeInfantryOrder(1, 0, 5, 0, 0, 0, 100));
        q.add(new CampaignSiegeInfantryOrder(7, 0, 4, 2, 0, 0, 0));   // stale at clock 700
        q.add(new CampaignSiegeInfantryOrder(2, 0, 6, 1, 0, 0, 690));
        List<CampaignSiegeInfantryOrder> dropped = new ArrayList<>();
        List<CampaignSiegeInfantryOrder> got = SoldierRoster.take(q, 700, SoldierRoster.ORDER_TTL, dropped);
        check(got.size() == 2 && got.get(0).town == 1 && got.get(1).town == 2, "queue: fresh orders taken oldest first");
        check(dropped.size() == 1 && dropped.get(0).town == 7, "queue: stale order dropped");
        check(q.isEmpty(), "queue: taking empties the queue (taken = accepted)");
        // cap holds over many orders
        int alive = 0;
        for (int i = 0; i < 20; i++) {
            alive += SoldierRoster.squad(6, 4, alive, i % 2 == 0).length;
            check(alive <= SoldierSquads.CAP, "cap: never more than 24 alive (" + alive + ")");
        }
        check(alive == SoldierSquads.CAP, "cap: fills up to 24");
    }

    // ---------------- yield, cover ----------------

    static void yieldTank() {
        // tank at origin driving +x at 0.2 blocks a tick
        check(SoldierYield.inWay(10, 1, 0, 0, 0.2, 0), "yield: soldier in the lane ahead");
        check(!SoldierYield.inWay(10, 6, 0, 0, 0.2, 0), "yield: soldier off the lane stays");
        check(!SoldierYield.inWay(-10, 0, 0, 0, 0.2, 0), "yield: soldier behind stays");
        check(SoldierYield.inWay(2, 2, 0, 0, 0, 0), "yield: soldier right by a standing tank moves");
        check(!SoldierYield.inWay(10, 0, 0, 0, 0, 0), "yield: standing tank's lane is not reserved");
        double[] a = SoldierYield.aside(10, 1, 0, 0, 0.2, 0);
        check(!SoldierYield.inWay(a[0], a[1], 0, 0, 0.2, 0) && a[1] > 0, "yield: the step leaves the lane on the soldier's side");
        double[] b = SoldierYield.aside(2, 0, 0, 0, 0, 0);
        check(!SoldierYield.inWay(b[0], b[1], 0, 0, 0, 0), "yield: the step leaves a standing tank's reach");
    }

    /** A flat floor at y=0 (feet at y=1) with given solid cells. */
    static SoldierGround grid(Set<String> walls) {
        return new SoldierGround() {
            public boolean solid(int x, int y, int z) { return y == 0 || walls.contains(x + "," + y + "," + z); }
            public boolean standable(int x, int y, int z) { return y == 1 && !walls.contains(x + "," + y + "," + z) && !walls.contains(x + "," + (y + 1) + "," + z); }
        };
    }

    static void cover() {
        Set<String> walls = new HashSet<>();
        for (int z = -2; z <= 2; z++) { walls.add("4," + 2 + "," + z); walls.add("4," + 1 + "," + z); }   // wall along x=4, 2 high
        SoldierGround g = grid(walls);
        // threat far east (+x)
        check(SoldierCover.covered(g, 3, 1, 0, 40, 0), "cover: behind the wall from an eastern threat");
        check(!SoldierCover.covered(g, 3, 1, 0, -40, 0), "cover: the wall does nothing against a western threat");
        check(!SoldierCover.covered(g, 0, 1, 8, 40, 0), "cover: open ground is not cover");
        int[] f = SoldierCover.find(g, 0, 1, 0, 40, 0, false, 0, 0);
        check(f != null && f[0] == 3 && Math.abs(f[2]) <= 2, "cover: finds the cell behind the wall (" + Arrays.toString(f) + ")");
        check(SoldierCover.find(grid(new HashSet<>()), 0, 1, 0, 40, 0, false, 0, 0) == null, "cover: none on an open plain");
        // sandbags: a single block at chest height (feet + 1) counts
        Set<String> bag = new HashSet<>(Set.of("6,2,5"));
        check(SoldierCover.covered(grid(bag), 5, 1, 5, 40, 5), "cover: sandbag at chest height counts");
    }

    // ---------------- pose clock ----------------

    static void pose() {
        float[] f = SoldierPose.frame(SoldierPose.AIM, SoldierPose.HOLD, 10, 0, 0);
        check(f[0] == SoldierPose.AIM && f[1] == 10, "pose: raising plays the aim clip from 0");
        f = SoldierPose.frame(SoldierPose.AIM, SoldierPose.HOLD, 300, 0, 0);
        check(f[0] == SoldierPose.AIM && f[1] >= 24 && f[1] <= 48, "pose: stays shouldered (24..48) while aiming");
        f = SoldierPose.frame(SoldierPose.HOLD, SoldierPose.AIM, 5, 0, 0);
        check(f[0] == SoldierPose.AIM && f[1] > 48 && f[1] < 72, "pose: leaving aim lowers on the aim clip");
        f = SoldierPose.frame(SoldierPose.HOLD, SoldierPose.AIM, 30, 30, 0);
        check(f[0] == SoldierPose.HOLD, "pose: then holds");
        f = SoldierPose.frame(SoldierPose.RELOAD, SoldierPose.AIM, 4, 0, 0);
        check(f[0] == SoldierPose.AIM && f[1] > 48, "pose: lowers fast before a reload");
        f = SoldierPose.frame(SoldierPose.RELOAD, SoldierPose.AIM, 64, 0, 0);
        check(f[0] == SoldierPose.RELOAD && Math.abs(f[1] - 64) < 1e-3, "pose: reload still ends with the server's 64 ticks");
        f = SoldierPose.frame(SoldierPose.RELOAD, SoldierPose.HOLD, 200, 0, 0);
        check(f[0] == SoldierPose.RELOAD && f[1] == 64, "pose: reload clip plays once");
        float last = Float.NEGATIVE_INFINITY;
        boolean mono = true;
        for (float t = 0; t < 72; t += 0.5f) {
            float[] g = SoldierPose.frame(SoldierPose.RELOAD, SoldierPose.AIM, t, 0, 0);
            float key = g[0] == SoldierPose.AIM ? g[1] - 72 : g[1];
            if (key < last - 1e-4) mono = false;
            last = key;
        }
        check(mono, "pose: aim->reload never jumps back");
        f = SoldierPose.frame(SoldierPose.WALK, SoldierPose.HOLD, 3, 0, SoldierPose.STRIDE * 1.5f);
        check(f[0] == SoldierPose.WALK && Math.abs(f[1] - 12) < 1e-3, "pose: walk loop follows the feet");
        f = SoldierPose.frame(SoldierPose.HOLD, SoldierPose.WALK, 3, 100, 0);
        check(f[0] == SoldierPose.HOLD && Math.abs(f[1] - 4) < 1e-3, "pose: hold loops on 48 ticks");
        // model ids exist for every kind and pose (VERBA has no reload clip: hold)
        for (int k = 0; k < SoldierKind.COUNT; k++)
            for (int p = 0; p < 4; p++) {
                String id = SoldierKind.model(k, p);
                check(Files.exists(root.resolve("src/main/resources/assets/radaraddon/sam_models/" + id + ".json"))
                        && Files.exists(root.resolve("src/main/resources/assets/radaraddon/textures/sam/" + id + ".png")), "art present: " + id);
            }
        check(SoldierKind.model(SoldierKind.VERBA, SoldierPose.RELOAD).equals("soldier_verba_hold"), "pose: verba reload shows hold");
    }

    // ---------------- budget ----------------

    static void budget() {
        SoldierPathBudget.clear();
        int ok = 0;
        for (int i = 0; i < 10; i++) if (SoldierPathBudget.take(5)) ok++;
        check(ok == SoldierPathBudget.PER_TICK, "budget: 4 path searches a tick (" + ok + ")");
        check(SoldierPathBudget.take(6), "budget: next tick has a new budget");
        check(SoldierPathBudget.repath(10) < SoldierPathBudget.repath(70) && SoldierPathBudget.repath(70) < SoldierPathBudget.repath(150), "budget: re-plans less often far from players");
        check(SoldierPathBudget.look(10) < SoldierPathBudget.look(150), "budget: looks less often far from players");
        check(SoldierPathBudget.asleep(200) && !SoldierPathBudget.asleep(100), "budget: asleep past 160");
        // 24 soldiers all wanting a path every tick: worst case per tick stays 4
        SoldierPathBudget.clear();
        int worst = 0;
        for (long t = 0; t < 100; t++) { int n = 0; for (int s = 0; s < 24; s++) if (SoldierPathBudget.take(t)) n++; worst = Math.max(worst, n); }
        check(worst == 4, "budget: 24 soldiers never search more than 4 paths a tick");
    }

    // ---------------- director with infantry ----------------

    /**
     * Director + infantry gates (user 11-06: the siege keeps its current difficulty - a garrison squad in every sector, ground
     * orders to the players' sector before they hold one; the old "weak lone player takes a town within 60 min >= 90%" gate is
     * withdrawn). Gates are the values measured with these rules on SOLDIER-1's model (card section 4) with a margin, so they
     * catch a change in the rules or the consumer, not real play times. Per group {town?, players, skill index}:
     * {min won within 60 min, min won within 120 min, min mean minutes, max mean minutes}.
     */
    static final double[][] SIM_GATES = {
            // measured 11-06: town weak solo 27/200 within 60, 200/200 within 120, mean 70.6; medium pair 200/200, 37.3; strong four 16.4
            {0, 1, 0, 15, 180, 55, 85}, {0, 2, 1, 190, 195, 30, 45}, {0, 4, 2, 195, 200, 10, 22},
            // capital weak solo 0/200 within 60, 197/200 within 120, mean 96.5; medium pair 150/200, 200/200, 55.3; strong four 23.3
            {1, 1, 0, 0, 180, 80, 110}, {1, 2, 1, 120, 190, 45, 65}, {1, 4, 2, 195, 200, 15, 30},
    };

    static void sim() {
        double[] skills = {0.6, 1.0, 1.6};
        for (double[] g : SIM_GATES) {
            boolean capital = g[0] > 0;
            int n = (int) g[1];
            double skill = skills[(int) g[2]];
            int runs = 200, won60 = 0, won120 = 0, maxFoot = 0, footOrders = 0, minOpening = Integer.MAX_VALUE;
            double sumT = 0, maxGap = 0;
            for (int i = 0; i < runs; i++) {
                SoldierSiegeSim s = new SoldierSiegeSim(n, skill, capital, 1000L * n + i + (capital ? 77 : 0));
                if (s.time >= 0 && s.time <= 3600) won60++;
                if (s.time >= 0) won120++;
                sumT += s.time < 0 ? 7200 : s.time;
                maxGap = Math.max(maxGap, s.maxGap);
                maxFoot = Math.max(maxFoot, s.maxFoot);
                minOpening = Math.min(minOpening, s.opening);
                footOrders += s.footOrders;
                check(s.maxFoot <= SoldierSquads.CAP, "sim: never more than 24 soldiers");
                check(s.maxGap <= 150, "sim: idle gap <= 150 s");
            }
            double mean = sumT / runs / 60;
            String who = (capital ? "capital " : "town ") + n + "p skill " + skill;
            System.out.printf("  sim %s: mean %.1f min, won<=60min %d/%d, won<=120min %d/%d, max gap %.0f s, max soldiers %d, opening garrison %d, squads/run %.1f%n",
                    who, mean, won60, runs, won120, runs, maxGap, maxFoot, minOpening, footOrders / (double) runs);
            check(minOpening == Math.min(SoldierSquads.CAP, (capital ? 8 : 6) * 4), "sim: opening garrison is a squad of 4 a sector up to 24 (" + who + ": " + minOpening + ")");
            check(won60 >= g[3], "sim gate: " + who + " won within 60 min " + won60 + " >= " + (int) g[3]);
            check(won120 >= g[4], "sim gate: " + who + " won within 120 min " + won120 + " >= " + (int) g[4]);
            check(mean >= g[5] && mean <= g[6], "sim gate: " + who + " mean " + String.format("%.1f", mean) + " min in [" + g[5] + ", " + g[6] + "]");
            check(footOrders > 0 || n == 1 && capital, "sim: the director does order infantry once it exists (" + who + ")");
        }
    }

    // ---------------- SOLDIER-2 ----------------

    /** Vanilla armour (CombatRules.getDamageAfterAbsorb) and enchantment protection (EPF, capped 20), for the damage checks. */
    static float afterArmour(float dmg, float armour, float toughness, int epf) {
        float f = 2.0f + toughness / 4.0f;
        float g = Math.max(0, Math.min(20.0f, Math.max(armour / 5.0f, armour - dmg / f)));
        float after = dmg * (1.0f - g / 25.0f);
        return after * (1.0f - Math.min(20, epf) / 25.0f);
    }

    static int hits(float perHit, float health) {
        int n = 0;
        while (health > 1e-4) { health -= perHit; n++; if (n > 99) break; }
        return n;
    }

    static SoldierGround room(String[] plan) {
        // plan rows: '#' wall (solid, full height), '.' floor (indoor, roofed), 'o' open sky floor, 'D' wooden door (passable)
        return new SoldierGround() {
            char at(int x, int z) { return z < 0 || z >= plan.length || x < 0 || x >= plan[z].length() ? ' ' : plan[z].charAt(x); }
            public boolean solid(int x, int y, int z) { return y == 0 || at(x, z) == '#' && y <= 3; }
            public boolean standable(int x, int y, int z) { char c = at(x, z); return y == 1 && (c == '.' || c == 'o' || c == 'D'); }
            public boolean open(int x, int y, int z) { return at(x, z) == 'o'; }
        };
    }

    static void soldier2() {
        // A damage: user 11-09 "伤害无视护甲，大约 4~5 发打死玩家，机枪 6 发，狙击枪 3 发"
        int[] want = {5, 6, 3};
        for (int k = 0; k < 3; k++) {
            int bare = hits(SoldierKind.PLAYER_DAMAGE[k], 20);
            check(bare == want[k], SoldierKind.ART[k] + ": " + bare + " rounds kill a bare player (want " + want[k] + ")");
            // soldier_shot bypasses armour and enchantments: a diamond-and-protection-IV player takes the same rounds
            check(hits(SoldierKind.PLAYER_DAMAGE[k], 20) == want[k], SoldierKind.ART[k] + ": same rounds through diamond + Protection IV (armour bypassed)");
        }
        check(hits(SoldierKind.PLAYER_DAMAGE[0], 20) >= 4 && hits(SoldierKind.PLAYER_DAMAGE[0], 20) <= 5, "rifle: 4-5 rounds");
        // what the old path did (mob attack, armour counts) to a diamond + Protection IV player: far more rounds
        int oldRifle = hits(afterArmour(SoldierKind.DAMAGE[0], 20, 8, 16), 20);
        System.out.printf("  old path vs diamond+Prot IV: rifle %d rounds (now %d)%n", oldRifle, want[0]);
        check(oldRifle > 8, "old mob-attack path needed > 8 rifle rounds through diamond + Protection IV (" + oldRifle + ")");
        check(SoldierKind.DAMAGE[0] == 3.0f && SoldierKind.DAMAGE[1] == 2.5f && SoldierKind.DAMAGE[2] == 9.0f, "non-player damage table unchanged");

        // B spawn reachability: a sealed room is refused, a room with a door or a way to the open passes, open streets pass
        SoldierGround sealed = room(new String[]{"#####", "#...#", "#...#", "#####", "ooooo", "ooooo"});
        check(SoldierReach.check(sealed, 2, 1, 1, 320) == SoldierReach.SEALED, "reach: a sealed room is refused");
        SoldierGround door = room(new String[]{"#####", "#...#", "#...#", "##D##", "ooooo", "ooooo", "ooooo"});
        check(SoldierReach.ok(SoldierReach.check(door, 2, 1, 1, 320)), "reach: a room with a wooden door to the street passes");
        String[] street = new String[8];
        java.util.Arrays.fill(street, "oooooooo");
        check(SoldierReach.check(room(street), 3, 1, 3, 320) == SoldierReach.OPEN_AREA, "reach: an open street passes");
        SoldierGround pit = room(new String[]{"#####", "#ooo#", "#ooo#", "#####"});
        check(SoldierReach.check(pit, 2, 1, 1, 320) == SoldierReach.TOO_SMALL, "reach: a walled yard of 6 cells is refused");
        check(SoldierReach.check(sealed, 2, 1, 1, 320) != SoldierReach.WAY_OUT && !SoldierReach.ok(SoldierReach.check(sealed, 2, 1, 1, 320)), "reach: sealed never ok");
        int[] used = new int[1];
        SoldierReach.check(door, 2, 1, 1, 320, used);
        check(used[0] > 0 && used[0] <= 320, "reach: reports the cells it visited (" + used[0] + ")");
        // unloaded target sector: the nearest loaded enemy-held sector instead; none loaded: wait
        boolean[][] touch = new boolean[4][4];
        int[] foe = {-1, -1, -1, 1};
        double[] sx = {0, 100, 40, 10}, sz = {0, 0, 0, 0};
        check(SoldierRoster.spawnOrder(0, touch, foe, new boolean[]{false, true, true, true}, sx, sz).equals(List.of(2, 1)),
                "spawn: unloaded target -> nearest loaded enemy-held sectors (" + SoldierRoster.spawnOrder(0, touch, foe, new boolean[]{false, true, true, true}, sx, sz) + ")");
        check(SoldierRoster.spawnOrder(0, touch, foe, new boolean[]{true, true, true, true}, sx, sz).equals(List.of(2,1)), "spawn: never use loaded target");
        check(SoldierRoster.spawnOrder(0, touch, foe, new boolean[]{false, false, false, true}, sx, sz).isEmpty(), "spawn: nothing enemy-held loaded -> wait");

        // stuck: no headway for 5 s -> repath; three in 30 s -> rescue; moving resets
        SoldierStuck st = new SoldierStuck();
        int got = SoldierStuck.OK;
        long t = 0;
        for (; t <= 120 && got == SoldierStuck.OK; t += 10) got = st.update(5, 5, t, true);
        check(got == SoldierStuck.REPATH, "stuck: 5 s without headway asks for another path");
        int rescues = 0;
        for (; t <= 600; t += 10) if (st.update(5, 5, t, true) == SoldierStuck.RESCUE) rescues++;
        check(rescues >= 1, "stuck: repeated jams ask for a rescue");
        SoldierStuck mv = new SoldierStuck();
        boolean any = false;
        for (long u = 0; u < 600; u += 10) any |= mv.update(u * 0.05, 0, u, true) != SoldierStuck.OK;
        check(!any, "stuck: a soldier making headway is never flagged");
        SoldierStuck idle = new SoldierStuck();
        boolean idleFlag = false;
        for (long u = 0; u < 600; u += 10) idleFlag |= idle.update(0, 0, u, false) != SoldierStuck.OK;
        check(!idleFlag, "stuck: a soldier that does not want to move is never flagged");

        // objective: a sector the players are taking first (nearest), else the ordered one; never a sector the players hold
        int[] holder = {-1, 1, 0, -1}, players = {0, 2, 1, 1};
        double[] dist = {10, 5, 80, 30};
        check(SoldierObjective.pick(holder, players, dist, 0) == 3, "objective: nearest sector the players are taking (" + SoldierObjective.pick(holder, players, dist, 0) + ")");
        check(SoldierObjective.pick(holder, new int[]{0, 2, 0, 0}, dist, 0) == 0, "objective: players only in their own sector -> the ordered sector");

        // squad bounding: in contact the teams take turns, the MG never moves; out of contact everyone moves
        SoldierSquad q = new SoldierSquad(1, 0, 0, 0, 0);
        check(q.mayMove(1, false, 1000) && q.mayMove(0, true, 1000), "squad: out of contact everyone moves");
        q.sawEnemy(1000);
        boolean mgMoved = false, t1 = false, t2 = false;
        for (long u = 1000; u < 1000 + SoldierSquad.CONTACT; u += 5) {
            mgMoved |= q.mayMove(0, true, u);
            boolean a1 = q.mayMove(1, false, u), a2 = q.mayMove(2, false, u);
            check(a1 != a2, "squad: one team moves while the other covers (t=" + u + ")");
            t1 |= a1;
            t2 |= a2;
        }
        check(!mgMoved, "squad: the MG stays on overwatch in contact");

        // brain: moves up on its team's turn after a short fight, hunts a lost target, patrols when holding, repositions
        Random rng = new Random(5);
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense sn = new SoldierSense();
        sn.target = true;
        sn.tacticPoint = true;
        sn.mayMove = false;
        for (int k = 0; k < SoldierBrain.ENGAGE_MIN + 5; k++) b.step(sn, rng);
        check(b.state == SoldierBrain.ENGAGE, "brain: holds while the other team moves");
        sn.mayMove = true;
        b.step(sn, rng);
        check(b.state == SoldierBrain.ADVANCE && b.go == SoldierBrain.GO_TACTIC && b.pose == SoldierPose.RUSH, "brain: moves up on its team's turn (SOLDIER-4A: rushing)");
        int adv = 0;
        while (b.state == SoldierBrain.ADVANCE && adv < 200) { b.step(sn, rng); adv++; }
        check(adv <= SoldierBrain.ADVANCE_RUN && b.state == SoldierBrain.ENGAGE, "brain: a move up is short, then it fights again (" + adv + ")");
        SoldierBrain mgB = new SoldierBrain(SoldierKind.LMG);
        for (int k = 0; k < 200; k++) { mgB.step(sn, rng); check(mgB.state != SoldierBrain.ADVANCE, "brain: the MG never moves up (t=" + k + ")"); }
        // reposition: a long fight from one spot with cover near changes cover
        SoldierBrain rp = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense rs = new SoldierSense();
        rs.target = true;
        rs.coverNear = true;
        rs.mayMove = false;
        boolean moved = false;
        for (int k = 0; k < SoldierBrain.REPOSITION[1] + 10 && !moved; k++) moved = rp.step(rs, rng).state == SoldierBrain.COVER;
        check(moved, "brain: changes cover after a fight from one spot");
        // hunt: lost target -> to the last seen spot, then the objective
        SoldierBrain h = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense hs = new SoldierSense();
        hs.target = true;
        for (int k = 0; k < 40; k++) h.step(hs, rng);
        hs.target = false;
        hs.searchPoint = true;
        hs.goal = true;
        for (int k = 0; k < SoldierBrain.AIM_HOLD + 2; k++) h.step(hs, rng);
        check(h.state == SoldierBrain.HUNT && h.go == SoldierBrain.GO_SEARCH, "brain: lost target -> hunts the last seen spot");
        hs.atSearch = true;
        h.step(hs, rng);
        check(h.state == SoldierBrain.MOVE, "brain: then gets on with the objective");
        // patrol: holding at the point moves about after a while
        SoldierBrain pt = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense ps = new SoldierSense();
        ps.goal = true;
        ps.atGoal = true;
        boolean patrolled = false;
        for (int k = 0; k < SoldierBrain.PATROL_AFTER[1] + 5 && !patrolled; k++) patrolled = pt.step(ps, rng).state == SoldierBrain.PATROL;
        check(patrolled && pt.go == SoldierBrain.GO_PATROL, "brain: holding at the point, it moves about the sector");

        // accuracy: close is tight, far loose, walking looser, the first second on a target looser
        double nearS = SoldierShot.sigma(SoldierKind.RIFLE, false, 10, 100), farS = SoldierShot.sigma(SoldierKind.RIFLE, false, 70, 100);
        check(nearS < farS && farS >= 2 * nearS * 1.9, "accuracy: rifle much looser far than near (" + nearS + " / " + farS + ")");
        check(SoldierShot.sigma(SoldierKind.RIFLE, true, 30, 100) > SoldierShot.sigma(SoldierKind.RIFLE, false, 30, 100), "accuracy: walking looser");
        check(SoldierShot.sigma(SoldierKind.RIFLE, false, 30, 0) > SoldierShot.sigma(SoldierKind.RIFLE, false, 30, 100), "accuracy: no instant lock");
        check(SoldierShot.sigma(SoldierKind.SNIPER, false, 100, 100) < SoldierShot.sigma(SoldierKind.RIFLE, false, 30, 100), "accuracy: the marksman stays accurate far");

        // budget: 33 soldiers all asking at once in one tick
        SoldierPathBudget.clear();
        int paths = 0, cells = 0, covers = 0;
        for (int s2 = 0; s2 < 33; s2++) {
            if (SoldierPathBudget.take(900)) paths++;
            int c = SoldierPathBudget.flood(900, SoldierReach.MAX_NODES);
            SoldierPathBudget.usedFlood(900, c);
            cells += c;
            if (SoldierPathBudget.cover(900)) covers++;
        }
        System.out.printf("  33 soldiers in one tick: %d path searches, %d flood cells, %d cover searches%n", paths, cells, covers);
        check(paths <= SoldierPathBudget.PER_TICK && cells <= SoldierPathBudget.FLOOD_PER_TICK && covers <= SoldierPathBudget.COVER_PER_TICK,
                "budget: 33 soldiers stay within 4 paths, 2000 flood cells, 3 cover searches a tick");
        check(SoldierPathBudget.take(901) && SoldierPathBudget.flood(901, 10) == 10, "budget: next tick starts fresh");

        // contract: both shot paths deal the player table as soldier_shot; the spawn search checks reachability
        String fire = src("campaign/soldier/SoldierFire.java"), dmg = src("campaign/soldier/SoldierDamage.java"), inf = src("campaign/soldier/SiegeInfantry.java");
        check(fire.contains("SoldierDamage.source(l, soldier), SoldierKind.PLAYER_DAMAGE[kind]"), "contract: hitscan hits players with soldier_shot and the player table");
        check(dmg.contains("LivingAttackEvent") && dmg.contains("ewewukek.musketmod") && dmg.contains("PLAYER_DAMAGE[s.kind()]"), "contract: Musket Mod bullets on players become soldier_shot");
        check(Files.exists(root.resolve("src/main/resources/data/radaraddon/damage_type/soldier_shot.json"))
                && src2("src/main/resources/data/minecraft/tags/damage_type/bypasses_armor.json").contains("radaraddon:soldier_shot")
                && src2("src/main/resources/data/minecraft/tags/damage_type/bypasses_enchantments.json").contains("radaraddon:soldier_shot"), "contract: soldier_shot bypasses armour and enchantments");
        check(inf.contains("SoldierReach.check(") && inf.contains("openOnly"), "contract: the spawn search needs a way out and prefers the open");
        check(src("campaign/soldier/SoldierBrainGoal.java").contains("group().relocate(") && src("campaign/soldier/SiegeGroup.java").contains("SiegeInfantry.relocate("), "contract: a shut-in soldier is placed again (via its group, 4D1)");
    }

    static void soldier2b() {
        // search map (The Last of Us style): spreads from the last known spot, searched cells cleared, members split
        SoldierSearch m = new SoldierSearch();
        check(!m.active(0) && m.assign(1, 0, 0, 0) == null, "search: nothing known, nothing to search");
        m.sighting(100, 100, 1000);
        check(m.active(1000) && m.ring(1000) == 0, "search: a sighting starts it at its own cell");
        double[] a1 = m.assign(1, 90, 100, 1000);
        check(a1 != null && Math.hypot(a1[0] - 100, a1[1] - 100) < SoldierSearch.CELL, "search: first the last known spot (" + Arrays.toString(a1) + ")");
        check(m.assign(2, 90, 100, 1000) == null, "search: at first only that cell, already claimed");
        check(m.ring(1000 + 3 * SoldierSearch.SPREAD) == 3 && m.ring(1000 + 99 * SoldierSearch.SPREAD) == SoldierSearch.RINGS, "search: spreads a ring every 4 s, at most 5");
        long t2 = 1000 + 2 * SoldierSearch.SPREAD;
        double[] b1 = m.assign(2, 90, 100, t2), c1 = m.assign(3, 110, 100, t2);
        check(b1 != null && c1 != null && (b1[0] != c1[0] || b1[1] != c1[1]), "search: two soldiers get different cells");
        check(Arrays.equals(m.assign(2, 90, 100, t2), b1), "search: a soldier keeps its claimed cell until it is searched");
        m.visit(b1[0], b1[1]);
        check(m.searched(b1[0], b1[1]), "search: a cell a soldier reaches is searched");
        double[] b2 = m.assign(2, b1[0], b1[1], t2);
        check(b2 != null && !Arrays.equals(b2, b1), "search: then the next unsearched cell");
        check(!m.active(1000 + SoldierSearch.FORGET + 1), "search: over after 60 s without news");
        check(!m.heard(0, 0, 1000 + 20), "search: a sound does not override a fresh sighting");
        check(m.heard(0, 0, 1000 + SoldierSearch.SOUND_AFTER + 1) && !m.seen && m.x == 0, "search: a sound moves an older memory");
        // the whole open area searched: nothing left to assign
        SoldierSearch small = new SoldierSearch();
        small.sighting(4, 4, 0);
        small.visit(4, 4);
        check(small.assign(1, 4, 4, 0) == null, "search: all open cells searched -> nothing assigned");

        // patrol loop: ring points plus a point toward each enemy-held neighbour, in angle order
        List<double[]> r = SoldierPatrol.route(0, 0, new double[]{100}, new double[]{0}, new Random(3));
        check(r.size() == 5, "patrol: 4 ring points + 1 toward the neighbour (" + r.size() + ")");
        boolean toward = false;
        for (double[] p : r) toward |= Math.abs(p[0] - 100 * SoldierPatrol.TOWARD) < 1e-6 && Math.abs(p[1]) < 1e-6;
        check(toward, "patrol: a point part way toward the enemy-held neighbour");
        double last = -9;
        boolean ordered = true;
        for (double[] p : r) { double ang = Math.atan2(p[1], p[0]); ordered &= ang >= last; last = ang; }
        check(ordered, "patrol: points in angle order (the loop does not cross itself)");
        // squad patrol: waits a pause once most arrive, then the next point; gives up on an unreachable point
        SoldierSquad q = new SoldierSquad(1, 0, 0, 0, 0);
        q.route = r;
        double[] w0 = q.waypoint();
        q.patrolStep(new double[]{500}, new double[]{500}, 0, 60);
        check(q.waypoint() == w0, "patrol: not there yet -> same point");
        q.patrolStep(new double[]{w0[0], w0[0], 300}, new double[]{w0[1], w0[1], 300}, 20, 60);
        check(q.waypoint() == w0, "patrol: most arrived -> pause first");
        q.patrolStep(new double[]{w0[0], w0[0], 300}, new double[]{w0[1], w0[1], 300}, 90, 60);
        check(q.waypoint() != w0, "patrol: after the pause -> next point");
        double[] w1 = q.waypoint();
        q.patrolStep(new double[]{999}, new double[]{999}, 90 + SoldierPatrol.GIVE_UP + 1, 60);
        check(q.waypoint() != w1, "patrol: an unreachable point is given up");

        // brain: a search cell long after the sighting still sends the soldier hunting, one spot after another
        Random rng = new Random(9);
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense sn = new SoldierSense();
        sn.goal = true;
        sn.atGoal = true;
        for (int k = 0; k < 2000; k++) b.step(sn, rng);   // long calm
        sn.searchPoint = true;
        b.step(sn, rng);
        check(b.state == SoldierBrain.HUNT, "brain: a search cell from the town's memory sends a calm soldier hunting");
        sn.atSearch = true;
        b.step(sn, rng);
        check(b.state != SoldierBrain.HUNT, "brain: at the cell it stops");
        sn.atSearch = false;
        b.step(sn, rng);
        check(b.state == SoldierBrain.HUNT, "brain: the next cell starts a fresh hunt");

        // contract: hearing and sightings feed the town's memory; patrol loop and search drive the squads
        String inf = src("campaign/soldier/SiegeInfantry.java"), goal = src("campaign/soldier/SoldierBrainGoal.java"), hear = src("campaign/soldier/SoldierHearing.java");
        check(hear.contains("PlayLevelSoundEvent.AtEntity") && hear.contains("PlayLevelSoundEvent.AtPosition") && hear.contains("SiegeInfantry.heard("), "contract: loud player sounds are heard");
        String grp = src("campaign/soldier/SiegeGroup.java");
        check(goal.contains("group().sighted(") && goal.contains("group().visited(") && goal.contains("group().searchSpot(")
                && grp.contains("SiegeInfantry.sighted(") && grp.contains("SiegeInfantry.visited(") && grp.contains("SiegeInfantry.searchSpot("), "contract: soldiers report, search and are assigned cells (via SiegeGroup, 4D1)");
        check(inf.contains("SoldierPatrol.route(") && inf.contains("patrolStep(") && inf.contains("q.searching ="), "contract: squads patrol their loop or search");
        check(Files.exists(root.resolve("docs/ai/reference/soldier-ai-research.md")), "contract: the research note is in the repo");
    }

    static void soldier3() {
        // RPG: the rocket leads and lifts for a moving vehicle (vanilla arrow flight)
        Random rng = new Random(11);
        double[][] cases = {{40, 0, 0, 0}, {60, 0, 0.3, 0}, {80, 0, -0.25, 0.1}, {30, 0, 0.4, 0.2}, {85, 0, 0.2, -0.2}};
        for (double[] c : cases) {
            double[] from = {0, 65, 0}, at = {0, 64, c[0]}, vel = {c[2], 0, c[3]};
            double[] dir = SoldierRocket.aim(from, at, vel);
            // fly it and find the closest pass to the moving target
            double best = Double.MAX_VALUE;
            for (int t = 1; t < 120; t++) {
                double[] p = SoldierRocket.position(from, dir, t), q = {at[0] + vel[0] * t, at[1] + vel[1] * t, at[2] + vel[2] * t};
                best = Math.min(best, Math.sqrt(Math.pow(p[0] - q[0], 2) + Math.pow(p[1] - q[1], 2) + Math.pow(p[2] - q[2], 2)));
            }
            check(best < 1.5, "rocket: leads a vehicle at " + c[0] + " m moving (" + c[2] + ", " + c[3] + ") - passes within " + String.format("%.2f", best));
        }
        double[] straight = SoldierRocket.aim(new double[]{0, 65, 0}, new double[]{0, 65, 80}, new double[]{0, 0, 0});
        check(straight[1] > 0.02, "rocket: lifts for the drop at 80 m (" + straight[1] + ")");
        // RPG targets: players' ground vehicles only, not too close, not people, not aircraft
        List<SoldierContact> l = new ArrayList<>(List.of(c(SoldierContact.PERSON, 3, 30), c(SoldierContact.AIR, 1, 50), c(SoldierContact.GROUND, 2, 60)));
        check(SoldierTargets.pick(SoldierKind.RPG, l, 0) == 2, "RPG: takes the ground vehicle, not the person or the aircraft");
        check(SoldierTargets.pick(SoldierKind.RPG, List.of(c(SoldierContact.GROUND, 2, 6)), 0) < 0, "RPG: never a vehicle inside 10 m (blast, backblast)");
        check(SoldierTargets.pick(SoldierKind.RPG, List.of(c(SoldierContact.GROUND, 2, 85)), 0) == 0, "RPG: full 90 m range on vehicles");
        check(SoldierTargets.pick(SoldierKind.RIFLE, List.of(c(SoldierContact.GROUND, 2, 70)), 0) < 0, "rifle still only shoots vehicles inside 80% of its range");
        // squads: one RPG when players ride ground vehicles, alongside the shoulder SAM when someone flies
        int[] k1 = SoldierSquads.compose(5, false, true), k2 = SoldierSquads.compose(6, true, true), k3 = SoldierSquads.compose(6, false, false);
        check(count(k1, SoldierKind.RPG) == 1 && count(k1, SoldierKind.LMG) == 1 && count(k1, SoldierKind.SNIPER) == 1, "squad: RPG for players in vehicles (" + Arrays.toString(k1) + ")");
        check(count(k2, SoldierKind.RPG) == 1 && count(k2, SoldierKind.VERBA) == 1, "squad: RPG and shoulder SAM together (" + Arrays.toString(k2) + ")");
        check(count(k3, SoldierKind.RPG) == 0, "squad: no RPG with nobody in a vehicle");
        check(SoldierKind.RELOAD[SoldierKind.RPG] >= 120 && SoldierKind.MAGAZINE[SoldierKind.RPG] == 1, "RPG: one rocket, a long reload");
        check(SoldierKind.model(SoldierKind.RPG, SoldierPose.RELOAD).equals("soldier_rpg_hold"), "RPG: reload shows hold (no reload clip)");
        // the RPG's own model: built by tools/ai/build_soldier_rpg.py, files present
        for (String pose : new String[]{"hold", "walk", "aim"})
            check(Files.exists(root.resolve("src/main/resources/assets/radaraddon/sam_models/soldier_rpg_" + pose + ".json"))
                    && Files.exists(root.resolve("src/main/resources/assets/radaraddon/textures/sam/soldier_rpg_" + pose + ".png")), "RPG art: soldier_rpg_" + pose);

        // user 11-09: the RPG shells a player's last seen spot - only after a sighting, fresh, in range, clear, no friend near, rarely
        double rng90 = SoldierKind.RANGE[SoldierKind.RPG];
        check(!SoldierRocket.shell(false, 10, 40, rng90, true, false, 0.0), "RPG shell: never on a sound alone (the player must have been seen)");
        check(!SoldierRocket.shell(true, SoldierRocket.SHELL_FRESH + 1, 40, rng90, true, false, 0.0), "RPG shell: never on an old sighting");
        check(!SoldierRocket.shell(true, 10, 6, rng90, true, false, 0.0) && !SoldierRocket.shell(true, 10, 95, rng90, true, false, 0.0), "RPG shell: only 10-90 m");
        check(!SoldierRocket.shell(true, 10, 40, rng90, false, false, 0.0), "RPG shell: needs a clear line to the spot");
        check(!SoldierRocket.shell(true, 10, 40, rng90, true, true, 0.0), "RPG shell: never with a soldier near the spot");
        check(SoldierRocket.shell(true, 10, 40, rng90, true, false, 0.0), "RPG shell: otherwise it may");
        int shots = 0;
        for (int i = 0; i < 1000; i++) if (SoldierRocket.shell(true, 10, 40, rng90, true, false, i / 1000.0)) shots++;
        check(shots > 50 && shots < 200, "RPG shell: a small chance each try (" + shots + "/1000)");
        check(src("campaign/soldier/SoldierBrainGoal.java").contains("SoldierRocket.shell("), "contract: the RPG soldier tries shelling last seen spots");

        // CS2 duels: peek choice, peek spots, reaction, counter-strafe
        check(SoldierDuel.choose(true, false, false, false, 0.1) == SoldierDuel.NONE, "duel: nothing known, no peek");
        check(SoldierDuel.choose(false, true, true, false, 0.9) == SoldierDuel.WIDE, "duel: a trade always swings wide");
        check(SoldierDuel.choose(false, true, false, false, 0.1) == SoldierDuel.NONE, "duel: no peek from the open");
        int wideHold = 0, wideMove = 0;
        for (int i = 0; i < 100; i++) { if (SoldierDuel.choose(true, true, false, true, i / 100.0) == SoldierDuel.WIDE) wideHold++; if (SoldierDuel.choose(true, true, false, false, i / 100.0) == SoldierDuel.WIDE) wideMove++; }
        check(wideHold > wideMove, "duel: a player holding an angle gets the wide swing more often (" + wideHold + " vs " + wideMove + ")");
        double[] sh = SoldierDuel.peekPoint(0, 0, 0, 20, SoldierDuel.SHOULDER, 1), wd = SoldierDuel.peekPoint(0, 0, 0, 20, SoldierDuel.WIDE, 1);
        check(Math.abs(Math.hypot(sh[0], sh[1]) - SoldierDuel.SHOULDER_OFF) < 1e-6 && Math.abs(sh[1]) < 1e-6, "duel: a shoulder peek steps just out to the side");
        check(Math.abs(Math.abs(wd[0]) - SoldierDuel.WIDE_OFF) < 1e-6 && Math.abs(wd[1] - SoldierDuel.WIDE_FORWARD) < 1e-6, "duel: a wide swing goes far out and a little forward");
        check(SoldierDuel.peekPoint(0, 0, 0, 20, SoldierDuel.WIDE, -1)[0] == -SoldierDuel.peekPoint(0, 0, 0, 20, SoldierDuel.WIDE, 1)[0], "duel: either side");
        check(SoldierDuel.react(true) < SoldierDuel.react(false), "duel: pre-aimed answers faster");
        check(SoldierDuel.choose(true, true, false, false, SoldierDuel.SHOULDER, 0.1) == SoldierDuel.WIDE, "duel: bait with a shoulder peek, then swing wide");
        int sh0 = 0;
        for (int i = 0; i < 100; i++) if (SoldierDuel.choose(true, true, false, false, i / 100.0) == SoldierDuel.SHOULDER) sh0++;
        check(sh0 >= 60, "duel: without knowing where the holder sits, mostly a shoulder (jiggle) peek (" + sh0 + ")");
        check(!SoldierDuel.mayFire(0) && SoldierDuel.mayFire(SoldierDuel.STOP_TICKS), "duel: counter-strafe before firing");

        // brain: hold the angle, then peek, a shoulder peek comes back; reaction time; no round while moving
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense sn = new SoldierSense();
        sn.target = true;
        sn.inCover = true;
        for (int i = 0; i < 40; i++) b.step(sn, rng);
        sn.target = false;
        sn.searchPoint = true;
        int st = -1;
        for (int i = 0; i < SoldierBrain.AIM_HOLD + 3; i++) st = b.step(sn, rng).state;
        check(st == SoldierBrain.ANGLE && b.pose == SoldierPose.AIM && b.aiming, "brain: holds the angle from cover, weapon up");
        sn.peek = SoldierDuel.SHOULDER;
        for (int i = 0; i < SoldierDuel.ANGLE_MAX + 2 && b.state != SoldierBrain.PEEK; i++) b.step(sn, rng);
        check(b.state == SoldierBrain.PEEK && b.go == SoldierBrain.GO_PEEK, "brain: then peeks");
        sn.atPeek = true;
        sn.atOrigin = false;
        for (int i = 0; i < SoldierDuel.SHOULDER_LOOK + 2; i++) b.step(sn, rng);
        check(b.state == SoldierBrain.RETURN && b.go == SoldierBrain.GO_RETURN, "brain: a shoulder peek looks, then goes back");
        // reaction: a pre-aimed soldier (from ANGLE) fires sooner than a fresh one
        int pre = firstShot(true), fresh = firstShot(false);
        check(pre >= 0 && fresh >= 0 && pre < fresh, "brain: pre-aimed fires first (" + pre + " vs " + fresh + " ticks)");
        // counter-strafe: no round while moving
        SoldierBrain mv = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense ms = new SoldierSense();
        ms.target = true;
        ms.stoppedTicks = 0;
        int moving = 0;
        for (int i = 0; i < 80; i++) if (mv.step(ms, rng).fire) moving++;
        check(moving == 0, "brain: never fires while moving (counter-strafe)");
        // the RPG never moves up rifle-style and does not peek
        SoldierBrain rpg = new SoldierBrain(SoldierKind.RPG);
        SoldierSense rs = new SoldierSense();
        rs.target = true;
        rs.tacticPoint = true;
        boolean adv = false;
        for (int i = 0; i < 200; i++) adv |= rpg.step(rs, rng).state == SoldierBrain.ADVANCE;
        check(!adv, "RPG: no rifle-style moving up");
        check(rpg.gun.fired >= 1 && rpg.gun.fired <= 2, "RPG: fires its rocket, then the long reload (" + rpg.gun.fired + ")");
        SoldierBrain steady = new SoldierBrain(SoldierKind.RPG);
        SoldierSense contact = new SoldierSense();
        contact.target = contact.seen = true;
        contact.targetDist = 35;
        contact.stoppedTicks = 10;
        java.util.Random replayRandom = new java.util.Random(31L);
        for (int tick = 0; tick < 1200; tick++) steady.step(contact, replayRandom);
        check(steady.gun.fired >= 9 && steady.gun.fired <= 10,
                "RPG: continuous visible contact over 1200 ticks (" + steady.gun.fired + ")");

        // contract
        String goal = src("campaign/soldier/SoldierBrainGoal.java"), fire = src("campaign/soldier/SoldierFire.java");
        check(fire.contains("FarrocketexplosiontansheEntity") && fire.contains("SoldierRocket.aim("), "contract: the RPG fires this mod's HE rocket, led and lifted");
        check(goal.contains("SoldierDuel.choose(") && goal.contains("sense.stoppedTicks"), "contract: the goal feeds peeks and counter-strafe");
        check(src("campaign/soldier/SiegeSoldier.java").contains("SiegeInfantry.down("), "contract: a fallen soldier calls the trade");
    }

    /** Ticks from a target appearing to the first round, for a soldier whose weapon is already up (pre-aimed) or not. */
    static int firstShot(boolean preAimed) {
        Random rng = new Random(2);
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s = new SoldierSense();
        if (preAimed) {
            s.target = true;
            s.inCover = true;
            for (int i = 0; i < 40; i++) b.step(s, rng);
            s.target = false;
            s.searchPoint = true;
            for (int i = 0; i < SoldierBrain.AIM_HOLD + 5; i++) b.step(s, rng);   // holding the angle, weapon up
        }
        s.target = true;
        for (int i = 0; i < 80; i++) if (b.step(s, rng).fire) return i;
        return -1;
    }

    static String src2(String rel) {
        try { return Files.readString(root.resolve(rel), StandardCharsets.UTF_8); } catch (Exception e) { return ""; }
    }

    // ---------------- source contracts ----------------

    static String src(String rel) {
        try { return Files.readString(root.resolve("src/main/java/com/yourname/radaraddon/" + rel), StandardCharsets.UTF_8); }
        catch (Exception e) { return ""; }
    }

    static void contract() {
        String soldier = src("campaign/soldier/SiegeSoldier.java");
        // SOLDIER-4D2a (card 4.7, authorised rewrite, same meaning): the soldier is its own PathfinderMob through SoldierMob
        check(soldier.contains("extends SoldierMob") && src("campaign/soldier/SoldierMob.java").contains("extends PathfinderMob implements SoldierBody"), "contract: soldier is its own PathfinderMob");
        for (String bad : new String[]{"Raider", "AbstractIllager", "Pillager", "PatrollingMonster", "Monster", "Enemy", "AbstractVillager"})
            check(!java.util.regex.Pattern.compile("\\b(extends|implements)\\s+[^{]*\\b" + bad + "\\b").matcher(soldier).find(), "contract: not a " + bad);
        check(!soldier.contains("import net.minecraft.world.entity.raid") && !soldier.contains("import net.minecraft.world.entity.monster"), "contract: no raid / monster imports");
        String goals = soldier.substring(Math.max(0, soldier.indexOf("registerGoals")));
        goals = goals.substring(0, Math.max(0, goals.indexOf("\n    }")));
        check(goals.contains("new SoldierBrainGoal(this)") && !goals.contains("targetSelector") && goals.split("addGoal", -1).length == 2, "contract: one goal, its own, no target selector");
        check(soldier.matches("(?s).*boolean shouldBeSaved\\(\\)\\s*\\{\\s*return false;.*"), "contract: never saved to the chunk");
        check(soldier.contains("removeWhenFarAway") && soldier.contains("checkDespawn"), "contract: vanilla despawn off");
        String content = src("campaign/soldier/SoldierContent.java");
        check(content.contains("\"siege_soldier\"") && content.contains("MobCategory.MISC") && content.contains("EntityAttributeCreationEvent"), "contract: new ID siege_soldier, MISC, attributes registered");
        // top-level rule: no nested types in the soldier package (EventBus / tick / render types)
        try (var files = Files.walk(root.resolve("src/main/java/com/yourname/radaraddon/campaign/soldier"))) {
            for (Path p : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String s = Files.readString(p, StandardCharsets.UTF_8);
                int types = 0;
                var m = java.util.regex.Pattern.compile("(?m)^\\s*(public |private |protected )?(static )?(final )?(abstract )?(class|interface|enum|record) \\w+").matcher(s);
                while (m.find()) types++;
                check(types == 1, "contract: top-level only in " + p.getFileName() + " (" + types + " type declarations)");
                check(!s.contains("new SoldierGround() {"), "contract: no anonymous ground in production " + p.getFileName());
            }
        } catch (Exception e) { check(false, "contract: walk soldier package " + e); }
        String content2 = src("campaign/soldier/SoldierContent.java");
        check(content2.contains("CampaignCitySiege.infantry = new SoldierSource()"), "contract: soldiers plug into the siege seam");
        String source = src("campaign/soldier/SoldierSource.java");
        check(source.contains("implements SiegeInfantrySource"), "contract: SoldierSource implements the siege's interface");
        String inf = src("campaign/soldier/SiegeInfantry.java");
        check(inf.contains("CampaignCitySiege.infantryOrders"), "contract: consumes the siege's infantry queue");
        check(inf.contains("tally.enemy(sec,"), "contract: soldiers counted in the sector tally");
        check(inf.contains("enabled = CampaignCitySiege.enabled(d);") && java.util.regex.Pattern.compile("if \\(!enabled\\) \\{[^}]*clearAll\\(\\);").matcher(inf).find(),
                "contract: city_siege off clears soldiers");
        check(inf.contains("CampaignCitySiege.besieged("), "contract: a soldier lives only while its town is besieged");
        check(inf.contains("LevelEvent.Unload"), "contract: level unload forgets the register");
        check(source.contains("SiegeInfantry.clear(town)"), "contract: the siege's end() clears the town");
        String fire = src("campaign/soldier/SoldierFire.java");
        check(fire.contains("AntiairmissiletansheEntity") && fire.contains("IrSeekerSpec.MANPADS") && fire.contains("IrSeekerFlight.cue"), "contract: shoulder SAM reuses the man-portable IR missile and seeker");
        check(fire.contains("RcwsGuns.chipSoft") && fire.contains("VEHICLE_CHIP"), "contract: VS hulls only get soft chips");
        check(!fire.contains("new ResourceLocation(\"radaraddon\", \"soldier"), "contract: no new sound ids");
        String rend = src("campaign/soldier/client/SiegeSoldierRenderer.java");
        // SOLDIER-4A-S (card: the one old assertion allowed to change, same meaning): this frame's clip first, hold while parsing
        check(rend.contains("SamModels.rawSoldierBlend(") && rend.contains("SoldierPose.HOLD") && rend.contains("SoldierLod.level("), "contract: renderer draws as soon as this frame's clip (or hold) is parsed");
        String cl = src("campaign/soldier/client/SoldierClient.java");
        check(cl.contains("value = Dist.CLIENT") && cl.contains("EntityRenderersEvent.RegisterRenderers") && cl.contains("registerEntityRenderer(SoldierContent.SOLDIER"), "contract: renderer registered on the client mod bus");
        check(!src("campaign/soldier/SoldierContent.java").contains("Dist.CLIENT"), "contract: the entity type itself registers on both sides");
        check(inf.contains("no spawn place for") && inf.contains("tries turned down"), "contract: a squad with no place logs why");
        check(inf.contains("if (SEEN.add(town)) resume(l, town, sec);"), "contract: a siege resumed after a restart re-queues its garrison");
        check(src("campaign/soldier/SoldierCommands.java").contains("literal(\"soldiers\")") && inf.contains("static String testSquad("), "contract: /campaign siege soldiers [n] test command");
        check(rend.contains("soldier renderer ready") && rend.contains("MISSING"), "contract: client logs whether the soldier models are there");
        try (var files = Files.walk(root.resolve("src/main/java/com/yourname/radaraddon/campaign/soldier"))) {
            for (Path p : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java") && !x.getFileName().toString().equals("SoldierPlayers.java"))::iterator)
                check(!Files.readString(p, StandardCharsets.UTF_8).contains(".players()"), "contract: fake players filtered (SoldierPlayers) in " + p.getFileName());
        } catch (Exception e) { check(false, "contract: walk for players() " + e); }
        check(src("campaign/soldier/SoldierPlayers.java").contains("isForgeFakePlayer"), "contract: SoldierPlayers drops fake players (TAOV AiBoundFakePlayer)");
        String goal = src("campaign/soldier/SoldierBrainGoal.java");
        check(goal.contains("SoldierPathBudget.request(") && goal.contains("SoldierPathBudget.asleep(") && goal.contains("interruptMove(team,now,"), "contract: path budget and sleep used");
        check(goal.contains("CampaignGepardGun.friendlyInLine") && goal.contains("group().friendInLine(") && src("campaign/soldier/SiegeGroup.java").contains("Another soldier of the town stands within a metre of the line of fire"), "contract: holds fire over friendlies (soldiers via the group, campaign hulls)");
    }

    // ---------------- SOLDIER-4A: call-outs, new poses, ducking (aircraft / blast), rifle suppression, ray budget ----------------

    static void soldier4a() {
        // regression (fails on the old code: clamp knew 0-3 only)
        check(SoldierPose.clamp(7) == 7 && SoldierPose.clamp(10) == 10 && SoldierPose.clamp(11) == SoldierPose.HOLD, "4a: clamp keeps the new poses");
        // fallback and flat
        check(SoldierPose.fallback(SoldierPose.SIGNAL) == SoldierPose.AIM && SoldierPose.fallback(SoldierPose.THROW) == SoldierPose.AIM, "4a: sign / throw fall back to aim");
        check(SoldierPose.fallback(SoldierPose.CROUCH) == SoldierPose.WALK && SoldierPose.fallback(SoldierPose.RUSH) == SoldierPose.WALK
                && SoldierPose.fallback(SoldierPose.DRAG) == SoldierPose.WALK, "4a: crouch / rush / drag fall back to walk");
        check(SoldierPose.fallback(SoldierPose.PRONE) == SoldierPose.HOLD && SoldierPose.fallback(SoldierPose.DOWNED) == SoldierPose.HOLD
                && SoldierPose.flat(SoldierPose.PRONE) && SoldierPose.flat(SoldierPose.DOWNED) && !SoldierPose.flat(SoldierPose.CROUCH), "4a: prone / downed fall back to hold, laid flat");
        for (int p = 0; p <= 3; p++) check(SoldierPose.fallback(p) == p, "4a: delivered pose " + p + " maps to itself");
        // clip lengths
        check(SoldierPose.frame(SoldierPose.SIGNAL, 0, 100, 0, 0)[1] == SoldierPose.SIGNAL_LEN && SoldierPose.SIGNAL_LEN == 20, "4a: sign plays once (20)");
        check(SoldierPose.frame(SoldierPose.THROW, 0, 100, 0, 0)[1] == SoldierPose.THROW_LEN && SoldierPose.THROW_LEN == 18, "4a: throw plays once (18)");
        check(SoldierPose.frame(SoldierPose.PRONE, 0, 5, 0, 0)[1] == 5 && SoldierPose.frame(SoldierPose.PRONE, 0, 500, 0, 0)[1] == SoldierPose.PRONE_DROP, "4a: prone drops then holds its last frame");
        check(SoldierPose.frame(SoldierPose.CROUCH, 0, 9, 0, 3.3f, true)[1] == 0, "4a: a still crouch holds frame 0");
        float c1 = SoldierPose.frame(SoldierPose.CROUCH, 0, 9, 0, SoldierPose.STRIDE * 0.5f, false)[1];
        float r1 = SoldierPose.frame(SoldierPose.RUSH, 0, 9, 0, SoldierPose.STRIDE * 0.5f, false)[1];
        float d1 = SoldierPose.frame(SoldierPose.DRAG, 0, 9, 0, SoldierPose.STRIDE * 0.5f, false)[1];
        check(Math.abs(c1 - 8) < 1e-3 && Math.abs(r1 - 5) < 1e-3 && Math.abs(d1 - 10) < 1e-3, "4a: crouch 16 / rush 10 / drag 20 per stride");
        check(SoldierPose.frame(SoldierPose.AIM, SoldierPose.SIGNAL, 1, 0, 0)[1] == SoldierPose.SHOULDERED, "4a: back to aim from a sign: already shouldered");
        check(SoldierKind.model(SoldierKind.RIFLE, SoldierPose.PRONE).equals("soldier_rifle_prone")
                && SoldierKind.model(SoldierKind.RPG, SoldierPose.SIGNAL).equals("soldier_rpg_signal"), "4a: new pose model names (4F)");

        // call-out rate
        long[] u = SoldierShout.fresh();
        long last = Long.MIN_VALUE / 2;
        check(SoldierShout.allow(last, u, 1000, SoldierShout.CONTACT), "4a: first call allowed");
        last = SoldierShout.record(last, u, 1000, SoldierShout.CONTACT);
        check(!SoldierShout.allow(last, u, 1059, SoldierShout.RELOAD) && SoldierShout.allow(last, u, 1060, SoldierShout.RELOAD), "4a: one ordinary call a squad per 60 ticks");
        check(SoldierShout.allow(last, u, 1001, SoldierShout.COVERING) && SoldierShout.allow(last, u, 1001, SoldierShout.IN_POSITION), "4a: replies never held back");
        check(SoldierShout.record(last, u, 1001, SoldierShout.COVERING) == last, "4a: a reply does not move the squad clock");
        check(SoldierShout.allow(last, u, 1001, SoldierShout.MAN_DOWN), "4a: man down skips the 60-tick gap");
        last = SoldierShout.record(last, u, 1001, SoldierShout.MAN_DOWN);
        check(!SoldierShout.allow(last, u, 1200, SoldierShout.MAN_DOWN) && SoldierShout.allow(last, u, 1201, SoldierShout.MAN_DOWN), "4a: man down at most once per 200 ticks");
        check(SoldierShout.allow(last, u, 1002, SoldierShout.ARTY) && SoldierShout.allow(last, u, 1002, SoldierShout.DRONE), "4a: each urgent line on its own clock");
        check(!SoldierShout.allow(last, u, 5000, SoldierShout.NONE), "4a: line 0 is never called");
        // encoding, display window, wrap, client lag
        int code = SoldierShout.encode(SoldierShout.FLANK, 123456789L);
        check(SoldierShout.line(code) == SoldierShout.FLANK, "4a: encode / decode the line");
        check(SoldierShout.showing(code, 123456789L) && SoldierShout.showing(code, 123456789L + 39) && !SoldierShout.showing(code, 123456789L + 40), "4a: shown 40 ticks");
        check(SoldierShout.showing(code, 123456789L - 5) && !SoldierShout.showing(code, 123456789L - 11), "4a: client 5 ticks behind still shows; 11 does not");
        long wrapAt = (1L << 24) * 7 - 3;
        int w = SoldierShout.encode(SoldierShout.ARTY, wrapAt);
        check(SoldierShout.showing(w, wrapAt + 10) && SoldierShout.age(w, wrapAt + 10) == 10, "4a: 24-bit wrap");
        check(!SoldierShout.showing(0, 0) && !SoldierShout.showing(SoldierShout.encode(SoldierShout.NONE, 50), 50), "4a: line 0 not drawn");
        check(SoldierShout.key(SoldierShout.MAN_DOWN).equals("radaraddon.soldier.shout.man_down"), "4a: translation key");

        // blast rule (3-D)
        check(SoldierThreats.blastHits(24, 0, 0) && !SoldierThreats.blastHits(25, 0, 0), "4a: blast 24 hits, 25 does not");
        check(!SoldierThreats.blastHits(0, 30, 0), "4a: an air burst 30 overhead does not");
        // aircraft rule
        check(SoldierThreats.airQualifies(48, 6) && SoldierThreats.airQualifies(10, 39), "4a: low close aircraft qualifies");
        check(!SoldierThreats.airQualifies(49, 20) && !SoldierThreats.airQualifies(10, 5) && !SoldierThreats.airQualifies(10, 40), "4a: far / parked / high do not");
        check(SoldierSide.own(SoldierSide.ENEMY, SoldierSide.ENEMY, false) && SoldierSide.own(SoldierSide.ENEMY, SoldierSide.NONE, true) && !SoldierSide.own(SoldierSide.ENEMY, SoldierSide.NONE, false), "4a: the campaign's own rounds do not count (SoldierSide.own, 4D1)");
        // duck: blast idempotent, cap, aircraft cooldown, blast overrides aircraft
        SoldierDuck d = new SoldierDuck();
        check(d.blast(100, 1, 2, 3) && d.kind == SoldierThreats.BLAST && d.until == 100 + SoldierThreats.BLAST_HOLD, "4a: blast starts a duck");
        long u1 = d.until;
        check(!d.blast(100, 9, 9, 9) && d.until == u1 && d.x == 1, "4a: the same blast twice changes nothing");
        d.blast(200, 0, 0, 0);
        check(d.until == 340, "4a: a later blast extends");
        for (long t = 210; t < 500; t += 10) d.blast(t, 0, 0, 0);
        check(d.until == 100 + SoldierThreats.MAX, "4a: never past 400 from the first");
        check(d.blast(500, 7, 0, 0) && d.x == 7, "4a: after it ran out a blast starts a new duck");
        SoldierDuck a = new SoldierDuck();
        check(a.air(1000) && a.kind == SoldierThreats.AIR, "4a: aircraft starts a duck");
        for (long t = 1020; t < 1400; t += 20) a.air(t);
        check(a.until == 1000 + SoldierThreats.MAX, "4a: aircraft duck capped at 400");
        a.expire(1400);
        check(!a.air(1420) && !a.air(1799) && a.air(1800), "4a: aircraft cool-down 400 after the duck");
        SoldierDuck b2 = new SoldierDuck();
        b2.air(10);
        check(b2.blast(20, 0, 0, 0) && b2.kind == SoldierThreats.BLAST, "4a: a blast takes over an aircraft duck");
        check(!b2.air(30) && b2.kind == SoldierThreats.BLAST, "4a: an aircraft does not replace a blast duck");
        Random rng = new Random(4);
        for (int i = 0; i < 200; i++) { int pr = SoldierThreats.prone(rng); check(pr >= 40 && pr <= 80, "4a: prone 40-80"); }

        // brain: duck order and return fire
        SoldierBrain br = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense sn = new SoldierSense();
        sn.duck = SoldierThreats.BLAST;
        sn.duckProne = true;
        br.step(sn, rng);
        check(br.state == SoldierBrain.DUCK && br.pose == SoldierPose.PRONE && br.go == SoldierBrain.GO_NONE && br.stateName().equals("duck"), "4a: blast: flat");
        sn.yieldTank = true;
        br.step(sn, rng);
        check(br.state == SoldierBrain.YIELD, "4a: yield > duck");
        sn.yieldTank = false;
        br.gun.reload();
        br.step(sn, rng);
        check(br.state == SoldierBrain.DUCK, "4a: duck > reload (reload runs on meanwhile)");
        sn.target = true;
        br.step(sn, rng);
        check(br.state == SoldierBrain.DUCK, "4a: only an RPG's old spot (target, nothing seen) -> still ducking");
        sn.seen = true;
        br.step(sn, rng);
        check(br.state == SoldierBrain.RELOAD, "4a: target in sight while reloading -> normal choice (reload)");
        SoldierBrain br2 = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s2 = new SoldierSense();
        s2.duck = SoldierThreats.AIR;
        s2.target = true;
        s2.seen = true;
        br2.step(s2, rng);
        check(br2.state == SoldierBrain.ENGAGE, "4a: target in sight under an aircraft -> fights on");
        s2.target = false;
        s2.seen = false;
        s2.duckSpot = true;
        br2.step(s2, rng);
        check(br2.state == SoldierBrain.DUCK && br2.go == SoldierBrain.GO_DUCK && br2.pose == SoldierPose.CROUCH, "4a: aircraft: crouch-walks to a roof");
        s2.atDuckSpot = true;
        br2.step(s2, rng);
        check(br2.go == SoldierBrain.GO_NONE && br2.pose == SoldierPose.CROUCH && !br2.fire, "4a: under the roof: still, no fire");
        SoldierBrain br3 = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s3 = new SoldierSense();
        s3.duck = SoldierThreats.BLAST;
        s3.duckSpot = true;
        br3.step(s3, rng);
        check(br3.state == SoldierBrain.DUCK && br3.go == SoldierBrain.GO_DUCK && br3.pose == SoldierPose.RUSH, "4a: after the blast: runs to cover");

        // rifle suppression #3: only with all conditions; 3 rounds per 30 ticks
        int[] fired = suppress(true, true, true, SoldierKind.RIFLE, 90);
        check(fired[0] == 9, "4a: rifle suppression 3 rounds every 30 ticks (got " + fired[0] + " in 90)");
        check(fired[1] == 1, "4a: suppression start reported once");
        check(suppress(false, true, true, SoldierKind.RIFLE, 90)[0] == 0, "4a: no suppression when nobody bounds");
        check(suppress(true, false, true, SoldierKind.RIFLE, 90)[0] == 0, "4a: no suppression on a stale / traded sighting");
        check(suppress(true, true, false, SoldierKind.RIFLE, 90)[0] == 0, "4a: no suppression with the weapon down");
        check(suppress(true, true, true, SoldierKind.SNIPER, 90)[0] == 0, "4a: riflemen only");

        // no "shock": a squad mate falling changes no fire interval (user 11-17)
        check(SoldierKind.INTERVAL[SoldierKind.RIFLE] == 2 && SoldierKind.PAUSE[SoldierKind.RIFLE][0] > 0, "4a: fire intervals unchanged");

        // ray budget: all or none; a refused shot spends nothing
        SoldierPathBudget.clear();
        check(SoldierPathBudget.ray(5000, SoldierPathBudget.RAYS_PER_TICK - 2) && !SoldierPathBudget.ray(5000, 3) && SoldierPathBudget.ray(5000, 2)
                && !SoldierPathBudget.ray(5000, 1), "4a: rays all or none per tick");
        check(SoldierPathBudget.ray(5001, 1), "4a: next tick rays again");
        SoldierBrain br4 = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s4 = new SoldierSense();
        s4.target = true;
        s4.shotRay = () -> false;
        for (int k = 0; k < 80 && br4.gun.fired == 0; k++) br4.step(s4, rng);
        int rounds = br4.gun.rounds;
        check(br4.gun.fired == 0 && rounds == SoldierKind.MAGAZINE[SoldierKind.RIFLE] && br4.gun.ready(), "4a: no ray: no shot, no round spent, still ready");
        s4.shotRay = () -> true;
        br4.step(s4, rng);
        check(br4.fire && br4.gun.fired == 1, "4a: ray back: fires");

        // roof search: nearest covered cell, spread from a taken spot
        Set<String> walls = new HashSet<>();
        SoldierGround open = grid(walls);
        SoldierGround roofed = new SoldierGround() {
            public boolean solid(int x, int y, int z) { return open.solid(x, y, z); }
            public boolean standable(int x, int y, int z) { return open.standable(x, y, z); }
            public boolean open(int x, int y, int z) { return !(x >= 3 && x <= 9 && z == 0); }
        };
        int[] used = new int[1];
        int[] r = SoldierRoof.find(roofed, 0, 1, 0, 64, (x, z) -> true, used);
        check(r != null && r[0] == 3 && r[2] == 0 && used[0] <= 64, "4a: nearest roofed cell");
        int[] r2 = SoldierRoof.find(roofed, 4, 1, 0, 64, (x, z) -> Math.abs(x - 3) >= 5, used);
        check(r2 != null && r2[0] >= 8, "4a: a squad mate's spot pushes the next one >= 5 away");
        SoldierGround sky = new SoldierGround() {
            public boolean solid(int x, int y, int z) { return open.solid(x, y, z); }
            public boolean standable(int x, int y, int z) { return open.standable(x, y, z); }
            public boolean open(int x, int y, int z) { return true; }
        };
        check(SoldierRoof.find(sky, 0, 1, 0, 64, (x, z) -> true, used) == null && used[0] == 64, "4a: no roof within the budget: none, budget used");
        SoldierSquad q = new SoldierSquad(1, 0, 0, 0, 0);
        q.duck.air(10);
        check(q.takeDuckSpot(0, 0) && !q.takeDuckSpot(3, 3) && q.takeDuckSpot(5, 0), "4a: duck spots 5 apart");
        q.duck.expire(10_000);
        q.duck.air(10_000);
        check(q.takeDuckSpot(1, 1), "4a: a new duck clears the claims");
        check(q.shout(SoldierShout.CONTACT, 100) && !q.shout(SoldierShout.RELOAD, 120) && q.shout(SoldierShout.COVERING, 121), "4a: squad call rate");
        q.lastContact = 0;
        check(q.freshContact(201) && !q.freshContact(200), "4a: contact call after 200 quiet ticks");

        // review fixes: state call-outs, answers, man down, ducking rules, real bounding, shot rays
        check(SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 2, false) == SoldierShout.MOVING
                && SoldierShout.answer(SoldierShout.MOVING) == SoldierShout.COVERING, "4a: even member moving up: 'moving', answered 'covering'");
        check(SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 1, false) == SoldierShout.FLANK
                && SoldierShout.answer(SoldierShout.FLANK) == SoldierShout.NONE, "4a: odd member moving up: 'flanking', no answer");
        check(SoldierShout.forState(SoldierBrain.ADVANCE, SoldierBrain.ADVANCE, 2, true) == SoldierShout.NONE, "4a: no repeat while still moving up");
        check(SoldierShout.inPosition(1, 2) && !SoldierShout.inPosition(1, 2.1) && !SoldierShout.inPosition(2, 0), "4a: 'in position' for the flanker within 2");
        check(SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.RELOAD, 0, true) == SoldierShout.RELOAD
                && SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.RELOAD, 0, false) == SoldierShout.NONE, "4a: 'reloading' only with a mate within 8");
        check(SoldierShout.nearestWithin(new double[]{30, 12, 5, 24}, 24) == 2 && SoldierShout.nearestWithin(new double[]{25, 30}, 24) == -1, "4a: man down: the nearest within 24");
        check(SoldierThreats.follows(SoldierThreats.AIR, false, false) && !SoldierThreats.follows(SoldierThreats.AIR, true, false)
                && SoldierThreats.follows(SoldierThreats.BLAST, true, false), "4a: the shoulder SAM does not duck for aircraft (it does for blasts)");
        check(!SoldierThreats.follows(SoldierThreats.BLAST, false, true) && !SoldierThreats.follows(SoldierThreats.NONE, false, false), "4a: a direct hit leaves the duck");
        check(SoldierThreats.phase(0, 60) == SoldierThreats.PHASE_PRONE && SoldierThreats.phase(59, 60) == SoldierThreats.PHASE_PRONE
                && SoldierThreats.phase(60, 60) == SoldierThreats.PHASE_RUN && SoldierThreats.phase(120, 60) == SoldierThreats.PHASE_RUN
                && SoldierThreats.phase(121, 60) == SoldierThreats.PHASE_STAY, "4a: blast phases: flat, run 60 to cover, stay");
        SoldierDuck ab = new SoldierDuck();
        ab.air(0);
        ab.blast(50, 0, 0, 0);
        ab.expire(1000);
        check(!ab.air(300) && !ab.air(500), "4a: a blast over an aircraft duck keeps the aircraft cool-down");
        SoldierSquad qs = new SoldierSquad(2, 0, 0, 0, 0);
        check(!qs.overwatch(0, 100) && !qs.overwatch(1, 100), "4a: nobody moving up: no overwatch");
        qs.bounding(1, 100);
        check(qs.overwatch(0, 101) && qs.overwatch(2, 102) && !qs.overwatch(3, 101) && !qs.overwatch(0, 103), "4a: overwatch only for the other team while a mate really bounds");
        // review r2 R2-1: in the goal's order (no ray all along) nobody fires - rifle, MG, rifle suppressing from an angle
        for (int kind : new int[]{SoldierKind.RIFLE, SoldierKind.LMG, SoldierKind.SNIPER}) {
            SoldierBrain bz = new SoldierBrain(kind);
            SoldierSense sz = new SoldierSense();
            sz.target = true;
            sz.seen = true;
            int[] taken = {0};
            sz.shotRay = () -> { taken[0]++; return false; };
            for (int k = 0; k < 400; k++) bz.step(sz, rng);
            check(bz.gun.fired == 0 && bz.gun.rounds == SoldierKind.MAGAZINE[kind] && taken[0] > 0, "4a: no rays all along -> no shot over 400 ticks, kind " + kind);
            int[] calls = {0};
            sz.shotRay = () -> { calls[0]++; return true; };
            for (int k = 0; k < 400; k++) bz.step(sz, rng);
            check(bz.gun.fired > 0 && calls[0] == bz.gun.fired, "4a: one ray per round fired, none taken for shots not fired, kind " + kind);
        }
        int[] sup = suppressNoRay(false, false);
        check(sup[0] == 0 && sup[1] > 0, "4a: rifle suppression also waits for its ray");
        int[] ang = suppressNoRay(true, false);
        check(ang[0] == 0 && ang[1] > 0 && ang[2] == SoldierBrain.ANGLE, "4a: suppression from an angle also waits for its ray (stays on the angle)");
        int[] angOk = suppressNoRay(true, true);
        check(angOk[0] == 9 && angOk[2] == SoldierBrain.ANGLE, "4a: suppression from an angle: 3 rounds per 30 ticks, still holding the angle (got " + angOk[0] + ")");
        check(SoldierPose.frame(SoldierPose.AIM, SoldierPose.AIM, 1, 0, 0)[1] == SoldierPose.SHOULDERED, "4a: fallback sign (aim after aim) does not re-raise");
    }

    /** A rifleman suppressing (all conditions) with no ray ever: {rounds fired, rays asked}. */
    static int[] suppressNoRay(boolean fromCover, boolean rays) {
        Random rng = new Random(9);
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s = new SoldierSense();
        s.target = true;
        s.seen = true;
        for (int k = 0; k < SoldierKind.RAISE + 2; k++) b.step(s, rng);
        int before = b.gun.fired;
        int[] asked = {0};
        s.shotRay = () -> { asked[0]++; return rays; };
        s.target = false;
        s.seen = false;
        s.overwatch = true;
        s.seenFresh = true;
        s.inCover = fromCover;
        s.searchPoint = fromCover;
        for (int k = 0; k < 90; k++) b.step(s, rng);
        return new int[]{b.gun.fired - before, asked[0], b.state};
    }

    /** Ticks a rifleman through a lost target with the given conditions; {rounds fired, suppression starts}. */
    static int[] suppress(boolean overwatch, boolean fresh, boolean raised, int kind, int ticks) {
        Random rng = new Random(9);
        SoldierBrain b = new SoldierBrain(kind);
        SoldierSense s = new SoldierSense();
        s.target = true;
        s.seen = true;
        for (int k = 0; k < SoldierKind.RAISE + 2; k++) b.step(s, rng);
        if (!raised) b.gun.reload();
        while (b.gun.reloading() && raised) b.step(s, rng);
        int before = b.gun.fired, starts = 0;
        s.target = false;
        s.seen = false;
        s.overwatch = overwatch;
        s.seenFresh = fresh;
        for (int k = 0; k < ticks; k++) {
            b.step(s, rng);
            if (b.suppressStart) starts++;
        }
        return new int[]{b.gun.fired - before, starts};
    }

    // ---------------- SOLDIER-4D1: side / body / group (behaviour unchanged) ----------------

    /** The baseline rule for the campaign's soldiers (SiegeSoldier.friendly / SoldierThreats.ownSource at 52fbe4d6f; ownSource removed in 4D1 review). */
    static boolean baseline(boolean fromSoldier, boolean stamped) {
        return fromSoldier || stamped;
    }

    static void soldier4d1() {
        int[] sides = {SoldierSide.NONE, SoldierSide.ENEMY, SoldierSide.FRIENDLY};
        // truth tables: for an ENEMY target / listener every cell equals the baseline (fromSoldier = the source is an ENEMY soldier)
        for (int src : sides)
            for (boolean st : new boolean[]{false, true}) {
                boolean base = baseline(src == SoldierSide.ENEMY, st);
                check(SoldierSide.immune(SoldierSide.ENEMY, src, st) == base, "4d1: immune(ENEMY, " + src + ", " + st + ") = baseline");
                check(SoldierSide.own(SoldierSide.ENEMY, src, st) == base, "4d1: own(ENEMY, " + src + ", " + st + ") = baseline");
                check(!SoldierSide.immune(SoldierSide.NONE, src, st) && !SoldierSide.own(SoldierSide.NONE, src, st), "4d1: a non-soldier target is never immune");
                check(SoldierSide.immune(SoldierSide.FRIENDLY, src, st) == (src == SoldierSide.FRIENDLY), "4d1: FRIENDLY spared only by its own side (" + src + ", " + st + ")");
                check(SoldierSide.own(SoldierSide.FRIENDLY, src, st) == (src == SoldierSide.FRIENDLY), "4d1: FRIENDLY listener: own blasts only (" + src + ", " + st + ")");
            }
        // pinned for 4D2
        check(!SoldierSide.immune(SoldierSide.FRIENDLY, SoldierSide.NONE, true), "4d1: campaign fire (stamped) hurts the player's soldiers");
        check(!SoldierSide.immune(SoldierSide.FRIENDLY, SoldierSide.NONE, false), "4d1: a player hurts their own soldiers (user 11-17)");
        check(SoldierSide.immune(SoldierSide.FRIENDLY, SoldierSide.FRIENDLY, false), "4d1: friendly soldiers do not hurt each other");
        // regression: the old formula spares a FRIENDLY target hit by an ENEMY soldier; the new rule does not
        boolean old = baseline(true, false);
        check(old && !SoldierSide.immune(SoldierSide.FRIENDLY, SoldierSide.ENEMY, false), "4d1: regression - old formula immune, new rule not (FRIENDLY hit by ENEMY)");
        // hostile
        check(SoldierSide.hostile(SoldierSide.ENEMY, SoldierSide.FRIENDLY) && SoldierSide.hostile(SoldierSide.FRIENDLY, SoldierSide.ENEMY), "4d1: different sides hostile");
        check(!SoldierSide.hostile(SoldierSide.ENEMY, SoldierSide.ENEMY) && !SoldierSide.hostile(SoldierSide.FRIENDLY, SoldierSide.FRIENDLY), "4d1: same side not hostile");
        for (int a : sides) for (int b : sides) check(SoldierSide.hostile(a, b) == (a != SoldierSide.NONE && b != SoldierSide.NONE && a != b), "4d1: hostile(" + a + ", " + b + ")");
        // stamp
        for (int t : new int[]{-1, 0, 3, 1002}) {
            long st = SoldierSide.stamp(SoldierSide.ENEMY, t);
            check(st == -870000L - Math.max(0, t) && st < 0, "4d1: ENEMY stamp = SOURCE - town (" + t + ")");
            check(SoldierSide.stamp(SoldierSide.FRIENDLY, t) == 0 && SoldierSide.stamp(SoldierSide.NONE, t) == 0, "4d1: no stamp off the campaign side");
        }
        check(SoldierSide.SOURCE == -870000L, "4d1: SOURCE unchanged");

        // contracts (code only, comments stripped)
        String goal = code(src("campaign/soldier/SoldierBrainGoal.java"));
        check(!goal.contains("SiegeSoldier") && !goal.contains("SiegeInfantry") && !goal.contains("SiegeSightings"), "4d1: the brain goal knows only SoldierBody / SoldierGroup");
        check(!code(src("campaign/soldier/SoldierThreatEvents.java")).contains("SiegeSightings") && !code(src("campaign/soldier/SoldierThreatEvents.java")).contains("instanceof SiegeSoldier"), "4d1: threat events go by side");
        String ss = src("campaign/soldier/SiegeSoldier.java");
        // SOLDIER-4D2a (card 4.7, authorised rewrite): SiegeSoldier extends SoldierMob, which is the PathfinderMob and the SoldierBody
        String sm = src("campaign/soldier/SoldierMob.java");
        check(ss.contains("extends SoldierMob") && sm.contains("public abstract class SoldierMob extends PathfinderMob implements SoldierBody"), "4d1: SiegeSoldier is a SoldierBody");
        String ssc = code(ss).replaceAll("\\s+", " ");
        for (String g : new String[]{"public PathfinderMob mob() { return this; }", "public int side() { return SoldierSide.ENEMY; }", "public int squad() { return squad; }", "public int member() { return member; }",
                "public boolean hasGoal() { return hasGoal; }", "public double goalX() { return goalX; }", "public double goalZ() { return goalZ; }",
                "public long stamp() { return SoldierSide.stamp(SoldierSide.ENEMY, town); }", "public SoldierGroup group() { return front!=null?front:SiegeGroup.INSTANCE; }",
                "boolean stamped = direct != null && direct.getPersistentData().contains(\"CampaignSource\");"})
            check(ssc.contains(g), "4d1: SiegeSoldier pins " + g);
        String te = code(src("campaign/soldier/SoldierThreatEvents.java")).replaceAll("\\s+", " ");
        check(te.contains("return e != null && SoldierSide.own(SoldierSide.ENEMY, e instanceof SoldierBody b ? b.side() : SoldierSide.NONE, e.getPersistentData().contains(\"CampaignSource\"));"), "4d1: own() pinned");
        String dm = code(src("campaign/soldier/SoldierDamage.java")).replaceAll("\\s+", " ");
        // SOLDIER-4D2a (card 4.7, authorised rewrite): the Musket rule is SoldierSide.musket (its table tested in soldier4d2a)
        check(dm.contains("if (isShot(d) || !(d.getEntity() instanceof SoldierBody s)) return;") && dm.contains("switch (SoldierSide.musket(s.side(), kind, side))")
                && dm.contains("FarCoordEntityGuard.isForgeFakePlayer(p) ? SoldierSide.T_FAKE : SoldierSide.T_PLAYER"), "4d1: Musket attack filter pinned");
        String gi = code(src("campaign/soldier/SoldierGroup.java")).replaceAll("\\s+", " ");
        check(gi.contains("default boolean mayThink(SoldierBody b) { return true; }") && !src("campaign/soldier/SiegeGroup.java").contains("mayThink"), "4d1: mayThink default true, not overridden for the town");
        String gc = code(src("campaign/soldier/SiegeGroup.java"));
        check(gc.contains("for (SiegeSoldier o : SiegeInfantry.of(s.town())) {") && gc.contains("if (o == s || !o.isAlive()) continue;")
                && gc.contains("if (along < 0.5 || along > len) continue;") && gc.contains("if (r.subtract(u.scale(along)).lengthSqr() < 1.0) return true;"), "4d1: friendInLine keeps the town-wide line check (code, whole statements)");
        check(code(ss).contains("return SoldierSide.immune(SoldierSide.ENEMY, from, stamped);")
                && code(ss).contains("int from = source.getEntity() instanceof SoldierBody b ? b.side() : direct instanceof SoldierBody d ? d.side() : SoldierSide.NONE;"),
                "4d1: friendly() is only the adapter onto SoldierSide.immune (side of the source, stamp)");
        for (String m : new String[]{"public void setSoldierPose(int pose)", "public void shout(int line, long now)", "public boolean hitDirectlySince(int ticks)", "public boolean recentlyHurt()"})
            check(src("campaign/soldier/SoldierMob.java").contains(m), "4d1: public " + m);   // SOLDIER-4D2a (card 4.7): moved to SoldierMob
        String fire = src("campaign/soldier/SoldierFire.java"), mus = src("campaign/soldier/SoldierMusket.java"), dmg = src("campaign/soldier/SoldierDamage.java");
        check(fire.contains("shoot(ServerLevel l, SoldierBody soldier,") && fire.contains("rocket(ServerLevel l, SoldierBody soldier,") && fire.contains("launch(ServerLevel l, SoldierBody soldier,")
                && mus.contains("fire(ServerLevel l, SoldierBody soldier,") && dmg.contains("source(ServerLevel l, SoldierBody soldier)"), "4d1: fire / musket / damage take a SoldierBody");
        check(fire.split("if \\(soldier\\.stamp\\(\\) != 0\\)", -1).length - 1 == 2 && mus.contains("if (soldier.stamp() != 0)") && !code(fire).contains("Math.max(0, s.town())"), "4d1: stamps written only when non-zero, from the body");
        // SiegeGroup forwards one line each, to the named SiegeInfantry method
        String grp = src("campaign/soldier/SiegeGroup.java");
        String[][] fwd = {{"squad(SoldierBody b)", "return SiegeInfantry.squad(of(b));"}, {"mates(SoldierBody b)", "return SiegeInfantry.of(of(b).town());"},
                {"aside(SoldierBody b)", "return SiegeInfantry.aside(of(b));"}, {"searchSpot(SoldierBody b, long now)", "return SiegeInfantry.searchSpot(of(b), now);"},
                {"visited(SoldierBody b)", "SiegeInfantry.visited(of(b));"}, {"searchOf(SoldierBody b)", "return SiegeInfantry.searchOf(of(b).town());"},
                {"relocate(ServerLevel l, SoldierBody b)", "return SiegeInfantry.relocate(l, of(b));"}};
        for (String[] f : fwd) {
            int at = grp.indexOf(f[0]);
            String body = at < 0 ? "" : grp.substring(grp.indexOf('{', at) + 1, grp.indexOf('}', at)).trim();
            check(body.equals(f[1]), "4d1: SiegeGroup." + f[0] + " forwards in one line (" + body + ")");
        }
        check(!grp.contains("SiegeInfantry.search("), "4d1: searchOf never creates a memory");
        // frozen public signatures used outside the package
        String inf = src("campaign/soldier/SiegeInfantry.java");
        for (String sig : new String[]{"public static void clear(int town)", "public static int aliveInSquad(int key, int squad)", "public static int spawnContest(", "public static final String[] WHY", "public static void reported(int town, double x, double z, long now)"})
            check(inf.contains(sig), "4d1: frozen signature " + sig);
        check(src("campaign/soldier/SoldierThreatEvents.java").contains("public static void blast(Level level, Explosion x)"), "4d1: frozen CBC hook signature");
    }

    /** Source without comments (contract checks look at code only). */
    static String code(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    // ---------------- SOLDIER-FIX1: seated players' shipyard coordinates (TK-004) ----------------

    // ---------------- SOLDIER-4A-S: smooth motion ----------------

    static boolean near(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    static void soldier4as() {
        // 1 blend weight: smoothstep over 4 ticks
        float[] at = {0, 1, 2, 3, 4, 5};
        float[] want = {0, 0.15625f, 0.5f, 0.84375f, 1, 1};
        for (int i = 0; i < at.length; i++) check(near(SoldierBlend.weight(at[i]), want[i], 1e-6), "4as: weight(" + at[i] + ") = " + want[i]);
        check(SoldierBlend.weight(-1) == 0 && SoldierBlend.weight(Float.NaN) == 0, "4as: weight of a negative / NaN time is 0");
        // 2 angles by the short way
        float a = SoldierBlend.angle(170, -170, 0.5f);
        check(near(Math.abs(SoldierBlend.wrap(a)), 180, 1e-3), "4as: 170 -> -170 halfway is 180, not 0");
        check(near(SoldierBlend.angle(10, 30, 0.25f), 15, 1e-4), "4as: 10 -> 30 a quarter way is 15");
        // 3 drawn yaw
        float y = SoldierBlend.approachYaw(0, 90, 1, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        check(y > 0 && y <= 30 + 1e-4, "4as: a 90 deg turn moves at most 30 deg in a tick");
        float small = SoldierBlend.approachYaw(0, 5, 1, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        check(near(small, 5 * (1 - Math.exp(-2)), 0.01), "4as: a 5 deg turn follows 5(1-e^-2) in a tick");
        float wrapTurn = SoldierBlend.approachYaw(170, -170, 1, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        check(wrapTurn > 170, "4as: 170 -> -170 turns the short way (through 180)");
        check(SoldierBlend.approachYaw(12, 80, 0, 30, 0.5f) == 12 && SoldierBlend.approachYaw(12, 80, -1, 30, 0.5f) == 12, "4as: no time, no turn");
        float tgt = 0, cur = 0, err = 0;
        for (int t = 0; t < 40; t++) { tgt += 20; cur = SoldierBlend.approachYaw(cur, tgt, 1, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU); err = Math.abs(SoldierBlend.wrap(tgt - cur)); }
        check(err <= 25, "4as: a steady 20 deg/tick turn is followed within 25 deg (got " + err + ")");
        // 4 prone / crouch amounts
        float f = 0;
        for (int t = 0; t < 6; t++) f = SoldierBlend.amount(f, true, 1, SoldierBlend.FLAT_DOWN, SoldierBlend.FLAT_UP);
        check(near(f, 0.5, 1e-5), "4as: lying down is half way after 6 ticks");
        for (int t = 0; t < 6; t++) f = SoldierBlend.amount(f, true, 1, SoldierBlend.FLAT_DOWN, SoldierBlend.FLAT_UP);
        check(near(f, 1, 1e-5), "4as: flat after 12 ticks");
        for (int t = 0; t < 4; t++) f = SoldierBlend.amount(f, false, 1, SoldierBlend.FLAT_DOWN, SoldierBlend.FLAT_UP);
        check(near(f, 0.5, 1e-5), "4as: getting up is half way after 4 ticks");
        float c = SoldierBlend.amount(SoldierBlend.amount(0, true, 1, SoldierBlend.CROUCH_DOWN, SoldierBlend.CROUCH_UP), true, 1, SoldierBlend.CROUCH_DOWN, SoldierBlend.CROUCH_UP);
        check(near(c, 0.5, 1e-5), "4as: half crouched after 2 ticks");
        // 5 recoil
        check(SoldierBlend.kick(0, 0) == 0 && near(SoldierBlend.kick(0.5f, 0), 0.5, 1e-6) && near(SoldierBlend.kick(1, 0), 1, 1e-6), "4as: kick rises to full over a tick");
        float mid = SoldierBlend.kick(2.5f, 0);
        check(mid > 0 && mid < 1 && SoldierBlend.kick(4, 0) == 0 && SoldierBlend.kick(5, 0) == 0, "4as: kick falls back to none by 4 ticks");
        // a burst: a shot every 2 ticks, each from the value it finds - never back to 0 between shots
        int shotAt = -1000;
        float from = 0, low = 1;
        for (int t = 0; t <= 11; t++) {
            if (t % 2 == 0) { from = SoldierBlend.kick(t - shotAt, from); shotAt = t; }
            if (t >= 2 && t <= 10) {
                for (float sub = 0; sub < 1; sub += 0.25f) low = Math.min(low, SoldierBlend.kick(t + sub - shotAt, from));
            }
        }
        check(low >= 0.4f, "4as: a 6-round burst keeps the kick at or above 0.4 between rounds (low " + low + ")");
        check(SoldierBlend.kick(0 - (-1000), 0) == 0 && SoldierBlend.kick(3 - (-1000), 0) == 0, "4as: a new soldier (last shot -1000) has no kick");
        check(!SoldierBlend.shot(0) && SoldierBlend.shot(1), "4as: the fired count that comes with the spawn (tick 0) is not a shot");
        // 6 frame gap
        check(near(SoldierBlend.clampDt(10, 9.5f), 0.5, 1e-6), "4as: dt 0.5");
        check(SoldierBlend.clampDt(0.3f, Float.NaN) == -1, "4as: never drawn -> first frame");
        check(SoldierBlend.clampDt(5, 9) == -1, "4as: entity rebuilt (age went back) -> first frame");
        check(SoldierBlend.clampDt(20, 10) == -1, "4as: a hitch over 4 ticks -> first frame");
        // 7 anti-flicker: only stopping waits
        check(SoldierPose.settle(SoldierPose.WALK, SoldierPose.HOLD, 5) == SoldierPose.WALK && SoldierPose.settle(SoldierPose.WALK, SoldierPose.HOLD, 6) == SoldierPose.HOLD,
                "4as: walk -> hold waits until the walk lasted 6 ticks");
        check(SoldierPose.settle(SoldierPose.RUSH, SoldierPose.CROUCH, 5) == SoldierPose.RUSH && SoldierPose.settle(SoldierPose.RUSH, SoldierPose.CROUCH, 6) == SoldierPose.CROUCH,
                "4as: rush -> crouch waits the same");
        check(SoldierPose.settle(SoldierPose.HOLD, SoldierPose.WALK, 0) == SoldierPose.WALK && SoldierPose.settle(SoldierPose.CROUCH, SoldierPose.WALK, 0) == SoldierPose.WALK
                && SoldierPose.settle(SoldierPose.AIM, SoldierPose.WALK, 0) == SoldierPose.WALK, "4as: starting to move goes at once");
        check(SoldierPose.settle(SoldierPose.CROUCH, SoldierPose.PRONE, 0) == SoldierPose.PRONE && SoldierPose.settle(SoldierPose.HOLD, SoldierPose.AIM, 0) == SoldierPose.AIM
                && SoldierPose.settle(SoldierPose.WALK, SoldierPose.AIM, 0) == SoldierPose.AIM && SoldierPose.settle(SoldierPose.WALK, SoldierPose.PRONE, 0) == SoldierPose.PRONE,
                "4as: aim, prone go at once");
        // glue (source contract): the goal writes poses through settle and keeps its clock with the sleep branch; fired() at the
        // three places a weapon goes off; the renderer draws through the blend with its own state on the soldier
        String goal = src("campaign/soldier/SoldierBrainGoal.java");
        check(goal.contains("int next = SoldierPose.settle(poseNow, want, poseHeld);") && goal.contains("body.setSoldierPose(next);")
                && goal.contains("poseNow = SoldierPose.HOLD;"), "4as: contract: poses written through settle; sleep keeps the clock");
        String fire = src("campaign/soldier/SoldierFire.java");
        check(fire.split("soldier\\.fired\\(\\);", -1).length - 1 == 3, "4as: contract: fired() where a round, a missile and a rocket leave");
        String rend = src("campaign/soldier/client/SiegeSoldierRenderer.java");
        check(rend.contains("SoldierBlend.clampDt(age, soldier.lastAge)") && rend.contains("SamModels.ready(target)") && rend.contains("soldier.blendLast.clone()")
                && rend.contains("SoldierBlend.approachYaw(") && rend.contains("SoldierBlend.kick(age - soldier.clientShotAt"), "4as: contract: the renderer blends, eases yaw and kicks");
        // the drawn blend's own short-way wrap (fleet/client SamNode, which may not use the soldier package) is SoldierBlend.wrap's
        String node = src("fleet/client/SamNode.java");
        check(node.contains("private static float wrapDeg(float a){float r=(a+180f)%360f;if(r<0)r+=360f;return r-180f;}")
                && node.contains("rx=from[o+3]+wrapDeg(rx-from[o+3])*w;ry=from[o+4]+wrapDeg(ry-from[o+4])*w;rz=from[o+5]+wrapDeg(rz-from[o+5])*w;"),
                "4as: contract: SamNode blends rotations the short way with SoldierBlend.wrap's formula");
        for (float v : new float[]{-540, -181, -180, -1, 0, 179.9f, 180, 359, 725}) {
            float r = (v + 180f) % 360f;
            if (r < 0) r += 360f;
            check(SoldierBlend.wrap(v) == r - 180f, "4as: SamNode.wrapDeg formula == SoldierBlend.wrap at " + v);
        }
    }

    // ---------------- SOLDIER-4D2a: the player's soldiers, both sides fighting ----------------

    static String body(String src, String head) {
        int i = src.indexOf(head);
        if (i < 0) return "";
        int depth = 0, j = src.indexOf('{', i);
        for (int k = j; k < src.length(); k++) {
            char c = src.charAt(k);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(i, k + 1);
        }
        return "";
    }

    static void soldier4d2a() {
        int E = SoldierSide.ENEMY, F = SoldierSide.FRIENDLY, N = SoldierSide.NONE;
        // 1 sides
        check(!SoldierSide.immune(F, E, false) && !SoldierSide.immune(F, N, false) && !SoldierSide.immune(F, N, true) && !SoldierSide.immune(F, E, true)
                && SoldierSide.immune(F, F, false), "4d2a: a friendly soldier is spared only by its own side (players, the campaign hurt it)");
        check(!SoldierSide.immune(E, F, false) && SoldierSide.stamp(F, 7) == 0, "4d2a: the player's soldiers hurt the campaign's; their rounds carry no stamp");
        check(SoldierSide.hittable(E, true, N) && SoldierSide.hittable(E, false, F) && !SoldierSide.hittable(E, false, E), "4d2a: the campaign hits players and the player's soldiers, not its own");
        check(!SoldierSide.hittable(F, true, N) && SoldierSide.hittable(F, false, E) && !SoldierSide.hittable(F, false, F), "4d2a: the player's soldiers hit the campaign's only (never players)");
        check(!SoldierSide.hittable(E, false, N) && !SoldierSide.hittable(F, false, N), "4d2a: nobody hits a pet / crewman / paratrooper");
        check(SoldierSide.musket(E, SoldierSide.T_FAKE, N) == SoldierSide.M_PASS && SoldierSide.musket(F, SoldierSide.T_FAKE, N) == SoldierSide.M_PASS, "4d2a: musket: an AI seat (fake player) as before");
        check(SoldierSide.musket(E, SoldierSide.T_PLAYER, N) == SoldierSide.M_PLAYER, "4d2a: musket: the campaign's bullet on a player -> player table");
        check(SoldierSide.musket(F, SoldierSide.T_PLAYER, N) == SoldierSide.M_CANCEL, "4d2a: musket: the player's soldier's bullet on a player -> cancelled");
        check(SoldierSide.musket(F, SoldierSide.T_SOLDIER, E) == SoldierSide.M_NPC && SoldierSide.musket(E, SoldierSide.T_SOLDIER, F) == SoldierSide.M_NPC, "4d2a: musket: on the other side's soldier -> NPC table");
        check(SoldierSide.musket(E, SoldierSide.T_SOLDIER, E) == SoldierSide.M_CANCEL && SoldierSide.musket(E, SoldierSide.T_OTHER, N) == SoldierSide.M_CANCEL
                && SoldierSide.musket(F, SoldierSide.T_OTHER, N) == SoldierSide.M_CANCEL, "4d2a: musket: own side / other things -> cancelled");
        // 2 targets
        SoldierContact soldier = new SoldierContact(SoldierContact.SOLDIER, 11, 30, true, false);
        for (int k : new int[]{SoldierKind.RIFLE, SoldierKind.LMG, SoldierKind.SNIPER}) check(SoldierTargets.allowed(k, soldier, SoldierKind.RANGE[k]), "4d2a: gunner " + k + " may shoot a soldier");
        for (int k : new int[]{SoldierKind.VERBA, SoldierKind.RPG}) check(!SoldierTargets.allowed(k, soldier, SoldierKind.RANGE[k]), "4d2a: launcher " + k + " never shoots a soldier");
        List<SoldierContact> tie = List.of(new SoldierContact(SoldierContact.PERSON, 1, 30, true, false), new SoldierContact(SoldierContact.SOLDIER, 2, 30, true, false));
        List<SoldierContact> tie2 = List.of(tie.get(1), tie.get(0));
        check(SoldierTargets.pick(SoldierKind.RIFLE, tie, 0) == 0 && SoldierTargets.pick(SoldierKind.RIFLE, tie2, 0) == 0, "4d2a: a soldier scores as a person (a tie keeps the first)");
        List<SoldierContact> sw = List.of(new SoldierContact(SoldierContact.GROUND, 50, 40, true, false), new SoldierContact(SoldierContact.SOLDIER, 3, 15, true, false));
        check(SoldierTargets.pick(SoldierKind.RIFLE, sw, 50) == 1, "4d2a: a soldier under half the kept vehicle's distance takes over");
        check(SoldierTargets.keepId(5, 6, 7) == 5 && SoldierTargets.keepId(0, 6, 7) == 6 && SoldierTargets.keepId(0, 0, 7) == 7 && SoldierTargets.keepId(0, 0, 0) == 0, "4d2a: keep the person, else the soldier, else the hull");
        // 3 nearest
        double[] d = {40, 5, 60, 12, 51, 3, 49, 20, 8, 70};
        int[] nn = SoldierTargets.nearest(d, 50, 4);
        check(nn.length == 4 && nn[0] == 5 && nn[1] == 1 && nn[2] == 8 && nn[3] == 3, "4d2a: nearest 4 within 50, nearest first (" + Arrays.toString(nn) + ")");
        check(SoldierTargets.nearest(new double[]{60, 70}, 50, 4).length == 0, "4d2a: none within range");
        // 4 friendly rules
        int R = SoldierKind.RIFLE, L = SoldierKind.LMG;
        int[][] as = FriendRules.assign(new int[]{R, R, L, R, R, R, R, L});
        int[] per = new int[2];
        for (int[] x : as) per[x[0]]++;
        check(per[0] == 5 && per[1] == 3, "4d2a: 8 soldiers -> 5+3");
        check(as[2][0] == 0 && as[2][1] == 0 && as[7][1] == 0, "4d2a: the MG gunner takes member 0");
        double[] be = FriendRules.behind(10, 20, 0);   // facing +z
        check(near(be[0], 10, 1e-9) && near(be[1], 16, 1e-9), "4d2a: 4 blocks behind someone facing +z");
        double[] g0 = FriendRules.goal(null, null, true, 10, 20, 0, 50, 50, 0, 4);
        check(Math.hypot(g0[0] - 10, g0[1] - 16) <= 0.5, "4d2a: following: member 0's point is behind the owner");
        double[] g1 = FriendRules.goal(null, null, false, 10, 20, 0, 50, 51, 2, 4);
        check(g1[0] == 50 && g1[1] == 51, "4d2a: owner not in the world (seated / offline / unknown): stay where it stands");
        double[] ga = FriendRules.goal(new double[]{100, 100}, new double[]{0, 0}, true, 10, 20, 0, 50, 50, 0, 4);
        double[] gh = FriendRules.goal(null, new double[]{0, 0}, true, 10, 20, 0, 50, 50, 0, 4);
        check(ga[0] == 100 && ga[1] == 100 && gh[0] == 0 && gh[1] == 0, "4d2a: attack before hold before follow");
        FriendRules.resetSquadIds();
        int id1 = FriendRules.nextSquadId(), id2 = FriendRules.nextSquadId();
        check(id1 == 1_000_000 && id2 == 1_000_001, "4d2a: squad ids from 1 000 000, never repeated");
        check(SoldierKind.friendly(L) == L && SoldierKind.friendly(R) == R && SoldierKind.friendly(SoldierKind.SNIPER) == R && SoldierKind.friendly(SoldierKind.VERBA) == R
                && SoldierKind.friendly(SoldierKind.RPG) == R && SoldierKind.friendly(99) == R && SoldierKind.friendly(-3) == R, "4d2a: a player's soldier is an MG gunner or a rifleman");
        double[] eye = {0, 1.6, 0}, aim = {0, 1.6, 20};
        check(SoldierShot.nearLine(eye, aim, List.of(new double[]{0.5, 1.6, 10}), 1.0), "4d2a: someone half a block off the line at 10 blocks blocks it");
        check(!SoldierShot.nearLine(eye, aim, List.of(new double[]{0, 1.6, -3}), 1.0) && !SoldierShot.nearLine(eye, aim, List.of(new double[]{0, 1.6, 25}), 1.0)
                && !SoldierShot.nearLine(eye, aim, List.of(new double[]{1.5, 1.6, 10}), 1.0), "4d2a: behind the eye, past the aim, 1.5 off: not in the way");
        SoldierCells wall = (x, y, z) -> z >= 10 ? SoldierShot.CELL_SOLID : SoldierShot.CELL_FREE;
        int[] m = SoldierShot.march(0.5, 1.5, 0.5, new double[]{0, 0, 1}, 0.5, 64, wall);
        check(m != null && m[2] == 9, "4d2a: march stops on the last free cell before the wall");
        SoldierCells hole = (x, y, z) -> z >= 5 ? SoldierShot.CELL_UNLOADED : SoldierShot.CELL_FREE;
        check(SoldierShot.march(0.5, 1.5, 0.5, new double[]{0, 0, 1}, 0.5, 64, hole) == null, "4d2a: an unloaded chunk first: no point");
        check(SoldierShot.march(0.5, 1.5, 0.5, new double[]{0, 0, 1}, 0.5, 64, (x, y, z) -> SoldierShot.CELL_FREE) == null, "4d2a: nothing within 64: no point");
        // 5 room and path budget
        check(FriendRules.room(0, 0, 4) == 4 && FriendRules.room(13, 0, 4) == 2 && FriendRules.room(0, 30, 4) == 2 && FriendRules.room(15, 0, 1) == 0 && FriendRules.room(0, 0, 16) == 15,
                "4d2a: room - 15 each, 32 in all, at most 15 at once");
        SoldierPathBudget.clear();
        long t = 777;
        int got = 0;
        for (int i = 0; i < 6; i++) if (SoldierPathBudget.takeFollow(t)) got++;
        check(got == 5, "4d2a: a follower gets its own slot plus the shared 4 (5), not a 6th");
        t++;
        boolean f1 = SoldierPathBudget.takeFollow(t);
        int shared = 0;
        for (int i = 0; i < 5; i++) if (SoldierPathBudget.take(t)) shared++;
        check(f1 && shared == 4, "4d2a: a follower first does not take the enemy's 4");
        t++;
        int plain = 0;
        for (int i = 0; i < 5; i++) if (SoldierPathBudget.take(t)) plain++;
        check(plain == 4, "4d2a: take alone: 4 a tick (unchanged)");
        SoldierPathBudget.clear();
        check(SoldierKind.NPC_DAMAGE.length == SoldierKind.COUNT && SoldierKind.NPC_DAMAGE[SoldierKind.RIFLE] == 4.5f && SoldierKind.NPC_DAMAGE[SoldierKind.LMG] == 3.4f,
                "4d2a: the NPC table (4-5 rounds a 20-health soldier)");
        // 6 contracts (structure only)
        String fs = code(src("campaign/soldier/FriendlySoldier.java"));
        String save = body(fs, "public void addAdditionalSaveData(CompoundTag tag)");
        // SOLDIER-4B3 (card r1 approved): FsHoldYaw added, written only with FsHold
        check(save.contains("super.addAdditionalSaveData(tag);") && save.split("tag\\.put", -1).length - 1 == 5
                        && save.contains("if (paratrooper()) tag.putBoolean(\"FsPara\", true);")
                        && fs.contains("entityData.set(AIRBORNE, tag.getBoolean(\"FsPara\"))")
                        && save.contains("OWNER") && save.contains("KIND") && save.contains("HOLD")
                        && save.contains("if (hold != null) tag.putFloat(HOLD_YAW, holdYaw);") && fs.contains("HOLD_YAW = \"FsHoldYaw\""),
                "4d2a: contract: saves super, then only FsOwner / FsKind / optional FsPara / FsHold / FsHoldYaw (with FsHold only)");
        check(fs.contains("OWNER = \"FsOwner\", KIND = \"FsKind\", HOLD = \"FsHold\""), "4d2a: contract: the three keys' names");
        check(body(fs, "public boolean removeWhenFarAway(double distance)").contains("return false;") && fs.contains("public void checkDespawn()")
                && body(fs, "public boolean canBeLeashed(").contains("return false;") && body(fs, "public boolean canChangeDimensions()").contains("return false;"),
                "4d2a: contract: never despawns, no leash, no portal");
        check(body(fs, "public void tick()").contains("owner == null) discard();"), "4d2a: contract: nobody's soldier leaves at once");
        check(body(fs, "public void onAddedToWorld()").contains("VS2ReflectionHelper.isLiveMinecraftLevel(l)) FriendGroup.join(this);"), "4d2a: contract: joins live levels only");
        check(fs.contains("extends SoldierMob"), "4d2a: contract: FriendlySoldier extends SoldierMob");
        // the same checks as the campaign soldier's contract (no raider / illager / pillager / monster / enemy / villager, no raid or monster imports)
        for (String file : new String[]{"campaign/soldier/FriendlySoldier.java", "campaign/soldier/SoldierMob.java"}) {
            String text = src(file);
            for (String bad : new String[]{"Raider", "AbstractIllager", "Pillager", "PatrollingMonster", "Monster", "Enemy", "AbstractVillager"})
                check(!java.util.regex.Pattern.compile("\\b(extends|implements)\\s+[^{]*\\b" + bad + "\\b").matcher(text).find(), "4d2a: contract: " + file + " not a " + bad);
            check(!text.contains("import net.minecraft.world.entity.raid") && !text.contains("import net.minecraft.world.entity.monster"), "4d2a: contract: " + file + " no raid / monster imports");
        }
        String goal = code(src("campaign/soldier/SoldierBrainGoal.java"));
        String lf = body(goal, "private void lookFriendly(");
        check(!lf.isEmpty() && !lf.contains("SoldierPlayers") && !lf.contains("pickGround") && !lf.contains("pickAir") && !lf.contains("CampaignIntel"), "4d2a: contract: the player's soldier looks at NPCs only");
        String fire = code(src("campaign/soldier/SoldierFire.java"));
        check(fire.contains("if (soldier.side() == SoldierSide.ENEMY && rng.nextDouble() < SoldierKind.VEHICLE_CHIP[kind]) RcwsGuns.chipSoft(l, from, hit);"), "4d2a: contract: only the campaign's rounds chip a hull");
        check(fire.contains("if (SoldierSide.hittable(soldier.side(), true, SoldierSide.NONE)) for (ServerPlayer p : SoldierPlayers.of(l)) {"), "4d2a: contract: players in the round's way only where hittable");
        String fg = code(src("campaign/soldier/FriendGroup.java"));
        check(body(fg, "public void sighted(").replaceAll("\\s+", "").endsWith("{}"), "4d2a: contract: no town memory, no shared vision");
        check(body(fg, "public static void unload(").contains("REG.remove(l)") && body(fg, "public static void stopped(").contains("REG.clear();"), "4d2a: contract: registers cleared on unload / stop");
        check(body(fg, "static void down(").contains("if (killer instanceof SoldierMob k && SoldierSide.hostile(k.side(), s.side())) {"), "4d2a: contract: a trade only from another side's soldier");
        check(code(src("campaign/soldier/SoldierBodies.java")).contains("if (o.level() == l) pool.add(o);"), "4d2a: contract: targets in this level only");
        check(body(fg, "public boolean friendInLine(").contains("SoldierPlayers.of(l)") && body(fg, "public boolean friendInLine(").contains("SoldierPlayers.at(l, p)"), "4d2a: contract: every player (world position) blocks the line");
        check(code(src("campaign/soldier/SiegeSoldier.java")).matches("(?s).*boolean shouldBeSaved\\(\\)\\s*\\{\\s*return false;.*"), "4d2a: contract: the campaign's soldier still never saved");
    }

    static void soldierfix1() {
        check(SoldierWhere.WORLD_LIMIT == com.yourname.radaraddon.crew.CrewRules.WORLD_LIMIT, "fix1: world limit = CrewRules.WORLD_LIMIT");
        int[] calls = {0};
        double[] town = {100, 64, 100};
        // only a seated player: raw position in the shipyard, converted 20 blocks from the town's centre
        java.util.function.Supplier<double[]> conv = () -> { calls[0]++; return new double[]{120, 70, 100}; };
        double[] seated = SoldierWhere.pick(2.87e7, 64, 2.87e7, conv);
        check(seated != null && seated[0] == 120 && seated[2] == 100 && calls[0] == 1, "fix1: a seated player is where the hull is");
        double[][] pts = {seated};
        double near = SoldierWhere.nearest(pts, town[0], town[2]);
        check(near == 20 && !SoldierPathBudget.asleep(near) && SoldierPathBudget.look(near) == 5, "fix1: soldiers near a seated player are awake, looking every 5 ticks");
        check(SoldierWhere.count(pts, town[0], town[2], 30) == 1, "fix1: the seated player counts in town");
        // the old way (raw shipyard position) - what the card fixes
        double[][] raw = {{2.87e7, 64, 2.87e7}};
        check(SoldierPathBudget.asleep(SoldierWhere.nearest(raw, town[0], town[2])) && SoldierWhere.count(raw, town[0], town[2], 30) == 0,
                "fix1: (old way) raw shipyard position: asleep, nobody in town");
        // conversion fails (still shipyard / NaN / null): skipped
        check(SoldierWhere.pick(2.87e7, 64, 2.87e7, () -> new double[]{2.87e7, 64, 2.87e7}) == null, "fix1: conversion still in the shipyard -> skipped");
        check(SoldierWhere.pick(2.87e7, 64, 2.87e7, () -> new double[]{Double.NaN, 64, 0}) == null, "fix1: conversion NaN -> skipped");
        check(SoldierWhere.pick(2.87e7, 64, 2.87e7, () -> null) == null, "fix1: no conversion -> skipped");
        double[][] none = {};
        check(SoldierPathBudget.asleep(SoldierWhere.nearest(none, 0, 0)) && SoldierWhere.count(none, 0, 0, 30) == 0, "fix1: nobody: asleep, none in town");
        // a walking player: raw, no conversion
        calls[0] = 0;
        double[] walk = SoldierWhere.pick(10, 64, -20, conv);
        check(walk != null && walk[0] == 10 && walk[1] == 64 && walk[2] == -20 && calls[0] == 0, "fix1: a walking player: raw position, never converted");
        // cache: once per tick per player, failures cached, new tick recomputes, clear recomputes
        SoldierWhereCache c = new SoldierWhereCache();
        java.util.UUID a = new java.util.UUID(1, 2), b = new java.util.UUID(3, 4);
        c.get(5, a, () -> new double[]{1, 2, 3});
        c.get(5, a, () -> new double[]{9, 9, 9});
        check(c.computed() == 1 && c.get(5, a, () -> null)[0] == 1, "fix1: one conversion per tick");
        c.get(5, b, () -> null);
        c.get(5, b, () -> null);
        check(c.computed() == 2 && c.get(5, b, () -> new double[]{1, 1, 1}) == null, "fix1: a failed conversion is cached too");
        check(c.get(6, a, () -> new double[]{7, 7, 7})[0] == 7 && c.computed() == 3, "fix1: next tick recomputes");
        c.clear();
        check(c.get(6, a, () -> new double[]{8, 8, 8})[0] == 8 && c.computed() == 4, "fix1: clear recomputes");
        // sectors by the siege's own rule (SiegeTally.sectorOf): tank near the ground in, aircraft 30 up out, walker 25 under the roof out
        java.util.Set<Long> cells = new java.util.HashSet<>();
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) cells.add(com.yourname.radaraddon.campaign.city.CityPlan.cell(x, z));
        com.yourname.radaraddon.campaign.siege.SiegeSectors sec = com.yourname.radaraddon.campaign.siege.SiegeSectors.cut(
                java.util.List.of(new com.yourname.radaraddon.campaign.siege.SiegeZone(com.yourname.radaraddon.campaign.siege.SiegeZone.SQUARE, "A", 0, 0, 64)), cells);
        check(com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, 5, 66, 5, 64, false) == 0, "fix1: tank driver near the ground: in the sector");
        check(com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, 5, 94, 5, 64, true) == -1, "fix1: aircraft 30 above the ground: not taking the sector");
        check(com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, 5, 76, 5, 64, true) == -1
                && com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, 5, 76, 5, 64, false) == 0, "fix1: 12 up: aboard an aircraft out (FLY), on a roof in (review L4)");
        check(com.yourname.radaraddon.campaign.siege.SiegeTally.sectorOf(sec, 5, 64, 5, 89, false) == -1, "fix1: walker 25 under the roof top: not taking the sector");
        // hull exit (review L1): from inside a 10 x 4 box looking +x, leaves after 5; outside: 0
        check(Math.abs(SoldierWhere.exit(0, 0, 1, 0, -5, -2, 5, 2) - 5) < 1e-9 && Math.abs(SoldierWhere.exit(0, 0, 0, -1, -5, -2, 5, 2) - 2) < 1e-9
                && SoldierWhere.exit(9, 0, 1, 0, -5, -2, 5, 2) == 0 && SoldierWhere.exit(9, 0, -1, 0, -5, -2, 5, 2) == 0, "fix1: hull exit distance along the look (outside, even facing the hull: 0)");
        // contract: the soldier package reads world positions (raw reads only on the whitelist, card 2.4; each exactly once - review M2)
        String[][] files = {{"campaign/soldier/SiegeInfantry.java", "var k = killer.position();", "SoldierWhere.inWorld(p.getX(), p.getZ())"},
                {"campaign/soldier/SiegeGroup.java"}, {"campaign/soldier/SoldierHearing.java"},
                {"campaign/soldier/SoldierBrainGoal.java", "p.position().add(0, p.getBbHeight() * 0.62, 0)", "p.distanceToSqr(s) <= r * r"}};
        java.util.regex.Pattern rawRead = java.util.regex.Pattern.compile("(\\b(p|killer|sp)|\\(\\(ServerPlayer\\)\\s*\\w+\\))\\.(getX|getY|getZ|position|getPosition|blockPosition|distanceToSqr|getEyePosition)\\(");
        for (String[] f : files) {
            String code = code(src(f[0]));
            check(!code.contains("CampaignIntel.playerPos("), "fix1: " + f[0] + " goes through SoldierPlayers.at, never playerPos directly");
            for (int i = 1; i < f.length; i++) {
                check(code.split(java.util.regex.Pattern.quote(f[i]), -1).length - 1 == 1, "fix1: whitelist entry exactly once: " + f[i]);
                code = code.replace(f[i], "");
            }
            java.util.regex.Matcher m = rawRead.matcher(code);
            boolean found = m.find();
            check(!found, "fix1: " + f[0] + " reads no raw player position" + (found ? " (found: " + code.substring(Math.max(0, m.start() - 40), Math.min(code.length(), m.end() + 30)).replace('\n', ' ') + ")" : ""));
        }
        String inf = code(src("campaign/soldier/SiegeInfantry.java")), hear = code(src("campaign/soldier/SoldierHearing.java"));
        String sp = code(src("campaign/soldier/SoldierPlayers.java"));
        check(inf.contains("if (SoldierWhere.inWorld(k.x, k.z)) at = k;") && inf.contains("if (player && known) sighted(s, at.x, at.z, now);"), "fix1: down() pinned (other killers in-world only; memory only when known)");
        check(sp.contains("SoldierWhere.pick(p.getX(), p.getY(), p.getZ(), () -> {") && sp.contains("Vec3 c = CampaignIntel.playerPos(p);"), "fix1: SoldierPlayers.at converts through playerPos inside pick");
        check(inf.split("double\\[\\]\\[\\] pts = SoldierPlayers\\.points\\(l, near\\);", -1).length - 1 == 2, "fix1: spawnPoint and spawnContest take the players' world points");
        check(hear.contains("private static long lastTick = Long.MIN_VALUE / 2;") && hear.split("lastTick = Long\\.MIN_VALUE / 2;", -1).length - 1 == 2
                && inf.contains("SoldierHearing.clear();"), "fix1: hearing throttle starts at MIN_VALUE / 2 and resets to it on unload (review H1)");
        check(inf.contains("if (hull != null) {") && inf.contains("int gx = Mth.floor(me.x + look.x * out), gz = Mth.floor(me.z + look.z * out);")
                && inf.contains("if (box != null && SoldierWhere.inWorld(box.minX, box.minZ))"), "fix1: testSquad pushes off any hull, fallback past it (review M1 / L1)");
        check(inf.contains("SoldierPlayers.WHERE.clear();"), "fix1: the cache is cleared on unload");
        check(hear.contains("BlastWorldPoint.worldOrNull(l, at)") && hear.contains("if (at == null || !SoldierWhere.inWorld(at.x, at.z)) return;"), "fix1: a hull sound is put in the world and checked again");
        check(inf.contains("SiegeTally.sectorOf(sec, w.x, w.y, w.z, ground(l, w.x, w.y, w.z), CampaignIntel.airborne(l, p))"), "fix1: objectives use the siege's capture rule");
    }

    // ---------------- SOLDIER-4B1: smoke, falling back, fan bounds ----------------

    /** Flat floor (feet at y=1), sky above every cell except the roofed ones ("x,z"). */
    static SoldierGround openGround(Set<String> roofed) {
        return new SoldierGround() {
            public boolean solid(int x, int y, int z) { return y == 0; }
            public boolean standable(int x, int y, int z) { return y == 1; }
            public boolean open(int x, int y, int z) { return !roofed.contains(x + "," + z); }
        };
    }

    /** A rifleman brain that has fought (ENGAGE) long enough to move up, then the sense for the next step. */
    static SoldierBrain fought(int kind, SoldierSense sn, Random rng) {
        SoldierBrain b = new SoldierBrain(kind);
        sn.target = true;
        sn.seen = true;
        sn.tacticPoint = true;
        sn.mayMove = false;
        sn.shotRay = () -> false;   // no round: no reload in the way (a launcher reloads for long after its one shot)
        for (int k = 0; k < SoldierBrain.ENGAGE_MIN + 5; k++) b.step(sn, rng);
        sn.mayMove = true;
        return b;
    }

    /** Steps a brain n times; true when it was ever in one of the states. */
    static boolean ever(SoldierBrain b, SoldierSense sn, Random rng, int n, int... states) {
        boolean hit = false;
        for (int k = 0; k < n; k++) { b.step(sn, rng); for (int st : states) hit |= b.state == st; }
        return hit;
    }

    static void soldier4b1() {
        Random rng = new Random(41);
        // 1 smoke blocks sight
        check(SoldierSmoke.blocks(0.09) && !SoldierSmoke.blocks(0.1), "4b1: transmission 0.09 blocks, 0.1 does not");
        int[] asked = {0};
        check(!SoldierSmoke.sees(false, () -> { asked[0]++; return 1.0; }) && asked[0] == 0, "4b1: a blocked ray never asks the smoke field");
        check(SoldierSmoke.sees(true, () -> { asked[0]++; return 1.0; }) && asked[0] == 1, "4b1: a clear ray asks the smoke field once");
        check(!SoldierSmoke.sees(true, () -> 0.05), "4b1: a clear ray through thick smoke: not seen");
        check(SoldierSmoke.sees(true, () -> 0.1), "4b1: transmission exactly 0.1: seen");
        // 2 open run
        SoldierGround open = openGround(Set.of());
        check(SoldierSmoke.openRun(open, 0, 1, 0, 10, 0) == 10, "4b1: 10 open cells straight (start out, end in)");
        check(SoldierSmoke.openRun(openGround(Set.of("4,0", "5,0", "6,0")), 0, 1, 0, 10, 0) == 7, "4b1: 3 roofed cells in the middle -> 7");
        check(SoldierSmoke.openRun(open, 3, 1, 3, 3, 3) == 0, "4b1: same cell -> 0");
        check(SoldierSmoke.openRun(open, 0, 1, 0, 5, 5) == 5, "4b1: diagonal (0,0)->(5,5) Bresenham -> 5");
        SoldierGround noFloor = new SoldierGround() {
            public boolean solid(int x, int y, int z) { return false; }
            public boolean standable(int x, int y, int z) { return false; }
            public boolean open(int x, int y, int z) { return true; }
        };
        check(SoldierSmoke.openRun(noFloor, 0, 1, 0, 10, 0) == 0, "4b1: a cell with no floor within one step is not open");
        // screen point
        double[] sp = SoldierSmoke.screenPoint(0, 0, 10, 0, 5, 40);
        check(near(sp[0], 5, 1e-9) && near(sp[1], 5, 1e-9), "4b1: smoke 5 blocks from the run's middle toward the enemy (" + Arrays.toString(sp) + ")");
        sp = SoldierSmoke.screenPoint(0, 0, 10, 0, 5, 2);
        check(near(sp[0], 5, 1e-9) && near(sp[1], 1, 1e-9), "4b1: enemy closer than 5 to the middle -> half way to it");
        // 3 want
        check(SoldierSmoke.want(8, 64, 20, 1200), "4b1: want: all four hold");
        check(!SoldierSmoke.want(7, 64, 20, 1200), "4b1: want: run too short");
        check(!SoldierSmoke.want(8, 64.01, 20, 1200), "4b1: want: enemy too far from the spot");
        check(!SoldierSmoke.want(8, 64, 20.01, 1200), "4b1: want: thrower out of reach");
        check(!SoldierSmoke.want(8, 64, 20, 1199) && SoldierSmoke.want(8, 64, 20, 1200), "4b1: want: 1199 ticks since the last smoke no, 1200 yes");
        // 4 lob (expected values from an independent script, same physics; card 4.4)
        double[][] lobWant = {{5, -2, .419, 15.7}, {5, 0, .515, 12.5}, {10, -2, .669, 20.1}, {10, 0, .750, 17.7}, {10, 2, .875, 15.0},
                {15, -2, .865, 23.7}, {15, 0, .936, 21.7}, {15, 2, 1.030, 19.5}, {20, -2, 1.032, 26.9}, {20, 0, 1.096, 25.1}, {20, 2, 1.174, 23.2}};
        for (double[] w : lobWant) {
            double[] r = SoldierSmoke.lob(w[0], w[1]);
            check(r != null && near(r[0], w[2], 0.01) && near(r[1], w[3], 1.0), "4b1: lob " + (int) w[0] + " blocks, dy " + (int) w[1] + " -> " + (r == null ? "null" : String.format("%.3f / %.1f", r[0], r[1])));
        }
        check(SoldierSmoke.lob(5, 2) == null, "4b1: lob 5 blocks up 2: out of reach on the way down (nearest landing ~5.4)");
        check(SoldierSmoke.lob(25, 0) == null && SoldierSmoke.lob(25, 2) == null, "4b1: lob 25 blocks: faster than 1.2 -> null");
        check(SoldierSmoke.lob(0, 0) == null && SoldierSmoke.lob(10, Double.NaN) == null, "4b1: lob: no distance / NaN height -> null");
        // 5 fan
        Set<String> walls = new HashSet<>();
        walls.add("11,2,0");   // chest-high block east of cell (10,1,0): cover from the east
        SoldierGround fg = grid(walls);
        int[] used = new int[1];
        int[] c = SoldierCover.fan(fg, 0, 1, 0, 1, 0, 8, 12, 100, 0, used);
        check(c != null && c[0] == 10 && c[1] == 1 && c[2] == 0, "4b1: fan: the cover 10 blocks ahead (" + Arrays.toString(c) + ")");
        int ring = 0;
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) { double d = Math.hypot(x, z); if (d >= 8 && d <= 12 && Math.toDegrees(Math.abs(Math.atan2(z, x))) <= 45) ring++; }
        check(used[0] == ring && ring <= SoldierCover.FAN_CELLS, "4b1: fan: looks at every column of the ring (" + used[0] + " / " + ring + ")");
        Set<String> side = new HashSet<>();
        side.add("6,2,9");   // cover at (5,1,9): about 61 degrees off the direction
        SoldierGround sg = grid(side);
        check(SoldierCover.covered(sg, 5, 1, 9, 100, 0), "4b1: (setup) the 60-degree cell is cover");
        check(SoldierCover.fan(sg, 0, 1, 0, 1, 0, 8, 12, 100, 0, used) == null, "4b1: fan: cover only outside the 45-degree fan -> null");
        int[] viaFind = SoldierCover.find(sg, 5, 1, 8, 100, 0, false, 0, 0);
        int[] ah = SoldierCover.ahead(sg, 0, 1, 0, 1, 0, 8, 12, 100, 0, 5, 8, used);
        check(viaFind != null && ah != null && Arrays.equals(ah, viaFind), "4b1: ahead: no fan cover -> the old search's (" + Arrays.toString(ah) + ")");
        SoldierCover.fan(fg, 0, 1, 0, 1, 0, 8, 20, 100, 0, used);
        check(used[0] == SoldierCover.FAN_CELLS, "4b1: fan: at most FAN_CELLS columns (" + used[0] + ")");
        used[0] = 7;
        check(SoldierCover.fan(fg, 0, 1, 0, 1, 0, 8, 6, 100, 0, used) == null && used[0] == 0, "4b1: fan: rMax < rMin -> null, nothing looked at");
        // 6 trigger
        check(SoldierRetreat.trigger(1, 4, 200, false), "4b1: 4-man squad down to 1, contact 200 ticks ago: fall back");
        check(!SoldierRetreat.trigger(2, 4, 0, false), "4b1: down to 2 of 4: no");
        check(!SoldierRetreat.trigger(0, 2, 0, false) && !SoldierRetreat.trigger(1, 2, 0, false), "4b1: a 2-man squad never");
        check(!SoldierRetreat.trigger(1, 4, 0, true), "4b1: fallen back once already: no");
        check(!SoldierRetreat.trigger(1, 4, 201, false), "4b1: contact 201 ticks ago: no");
        check(SoldierRetreat.trigger(2, 6, 0, false) && !SoldierRetreat.trigger(3, 6, 0, false), "4b1: 6-man squad: 2 left yes, 3 no");
        // 7 points
        double[][] cand = SoldierRetreat.candidates(0, 0, 0, 30);   // threat north (+z): back is -z
        check(cand.length == 10 && near(cand[0][0], 0, 1e-9) && near(cand[0][1], -24, 1e-9), "4b1: first point 24 straight back");
        check(near(Math.hypot(cand[5][0], cand[5][1]), 12, 1e-9) && near(cand[5][1], -12, 1e-9), "4b1: then the same at 12");
        check(SoldierRetreat.choose(cand, i -> i != 0) == 1 && near(Math.toDegrees(Math.atan2(cand[1][0], -cand[1][1])), -30, 1e-6) || SoldierRetreat.choose(cand, i -> i != 0) == 1 && near(Math.abs(Math.toDegrees(Math.atan2(cand[1][0], -cand[1][1]))), 30, 1e-6),
                "4b1: straight back refused -> the +30 degree point");
        check(SoldierRetreat.choose(cand, i -> false) == -1, "4b1: none fits -> -1");
        double[][] same = SoldierRetreat.candidates(5, 5, 5, 5);
        check(near(same[0][0], 29, 1e-9) && near(same[0][1], 5, 1e-9), "4b1: threat on the centre -> away along +x");
        check(SoldierRetreat.over(0, 6) && !SoldierRetreat.over(599, 6.1) && SoldierRetreat.over(600, 50), "4b1: the run ends there (6 blocks) or after 600 ticks");
        // threat point
        double[][] seen = {{1, 1}, null, {9, 9}};
        long[] at = {100, 500, 300};
        double[] th = SoldierRetreat.threat(false, 50, 50, seen, at);
        check(th != null && th[0] == 9, "4b1: no known killer: the latest own sighting");
        th = SoldierRetreat.threat(true, 50, 60, seen, at);
        check(th != null && th[0] == 50 && th[1] == 60, "4b1: a known killer's spot first");
        check(SoldierRetreat.threat(false, 50, 50, new double[][]{null, null}, new long[]{1, 2}) == null, "4b1: nothing known: no threat (no fall-back)");
        // 8 brain while falling back / holding
        SoldierSense hs = new SoldierSense();
        hs.goal = true;
        hs.searchPoint = true;
        SoldierBrain hb = new SoldierBrain(SoldierKind.RIFLE);
        check(ever(hb, hs, rng, 3, SoldierBrain.HUNT), "4b1: (control) a lost target's spot: HUNT");
        hs = new SoldierSense();
        hs.goal = true;
        hs.searchPoint = true;
        hs.fallback = true;
        hb = new SoldierBrain(SoldierKind.RIFLE);
        check(!ever(hb, hs, rng, 30, SoldierBrain.HUNT, SoldierBrain.PATROL, SoldierBrain.ANGLE, SoldierBrain.PEEK) && hb.state == SoldierBrain.MOVE, "4b1: falling back, nothing in sight: MOVE, never HUNT");
        for (boolean fb : new boolean[]{false, true}) {
            // ANGLE: lost a target from cover with its spot known
            SoldierSense an = new SoldierSense();
            SoldierBrain ab = fought(SoldierKind.RIFLE, an, rng);
            an.target = false; an.seen = false; an.searchPoint = true; an.inCover = true; an.goal = true; an.fallback = fb;
            boolean angled = ever(ab, an, rng, 40, SoldierBrain.ANGLE);
            check(angled != fb, "4b1: " + (fb ? "falling back: no ANGLE" : "(control) ANGLE from cover"));
            // PEEK: lost a target, a peek offered
            SoldierSense pk = new SoldierSense();
            SoldierBrain pb = fought(SoldierKind.RIFLE, pk, rng);
            pk.target = false; pk.seen = false; pk.peek = SoldierDuel.SHOULDER; pk.goal = true; pk.fallback = fb;
            boolean peeked = ever(pb, pk, rng, 40, SoldierBrain.PEEK);
            check(peeked != fb, "4b1: " + (fb ? "falling back: no PEEK" : "(control) PEEK"));
            // PATROL: holding at the point
            SoldierSense pt = new SoldierSense();
            pt.goal = true; pt.atGoal = true; pt.fallback = fb;
            boolean patrolled = ever(new SoldierBrain(SoldierKind.RIFLE), pt, rng, 200, SoldierBrain.PATROL);
            check(patrolled != fb, "4b1: " + (fb ? "holding the fall-back point: no PATROL" : "(control) PATROL when holding"));
        }
        // bounding: every kind falls back, only riflemen move up otherwise; holding = the usual rule
        for (int k : new int[]{SoldierKind.LMG, SoldierKind.RPG}) {
            SoldierSense rs = new SoldierSense();
            SoldierBrain rb = fought(k, rs, rng);
            rs.retreating = true; rs.fallback = true;
            check(ever(rb, rs, rng, 5, SoldierBrain.ADVANCE), "4b1: falling back: kind " + k + " bounds");
            SoldierSense ns = new SoldierSense();
            SoldierBrain nb = fought(k, ns, rng);
            check(!ever(nb, ns, rng, 100, SoldierBrain.ADVANCE), "4b1: (control) kind " + k + " never moves up otherwise");
            SoldierSense hd = new SoldierSense();
            SoldierBrain hdb = fought(k, hd, rng);
            hd.fallback = true;
            check(!ever(hdb, hd, rng, 100, SoldierBrain.ADVANCE), "4b1: holding the fall-back point: kind " + k + " does not bound (no running on past it)");
        }
        SoldierSquad q = new SoldierSquad(9, 0, 0, 0, 0);
        q.sawEnemy(1000);
        long mgTurn = 1000 + (Math.floorMod(1000 / SoldierSquad.BOUND, 2L) == 0 ? 0 : SoldierSquad.BOUND);
        mgTurn = 1000;
        while (Math.floorMod(mgTurn / SoldierSquad.BOUND, 2L) != 0) mgTurn++;
        q.sawEnemy(mgTurn);
        check(q.mayMove(0, true, mgTurn, true) && !q.mayMove(0, true, mgTurn, false) && !q.mayMove(0, true, mgTurn), "4b1: falling back the MG bounds on team 0's turn (not otherwise)");
        // squad fall-back clock
        SoldierSquad f = new SoldierSquad(10, 0, 2, 0, 0);
        f.objective = 2;
        f.lastPick = 50;
        check(!f.skipPick(100) && f.fallStep(100, 0) == SoldierSquad.FALL_NONE, "4b1: no fall-back: nothing skipped");
        f.route = new ArrayList<>();
        f.startRetreat(100, 0, -24);
        check(f.retreatDone && f.route == null && f.goalZ == -24, "4b1: start: once, patrol loop dropped, goal is the point");
        check(f.retreating(120) && f.skipPick(120) && f.fallStep(120, 30) == SoldierSquad.FALL_ON && f.retreating(140), "4b1: on the way: skipped");
        check(f.fallStep(160, 5) == SoldierSquad.FALL_ON && !f.retreating(161) && f.holding(161) && f.skipPick(161), "4b1: there: holding (not retreating), still skipped");
        check(f.fallStep(160 + SoldierRetreat.HOLD - 1, 5) == SoldierSquad.FALL_ON, "4b1: holds 600 ticks");
        check(f.fallStep(160 + SoldierRetreat.HOLD, 5) == SoldierSquad.FALL_OVER && !f.skipPick(160 + SoldierRetreat.HOLD) && f.forcePick && f.lastPick == Long.MIN_VALUE / 2, "4b1: hold over: pick again at once, goals forced");
        f.lastPick = 160 + SoldierRetreat.HOLD + 20;   // the next objective pass stamps lastPick before it asks samePick
        check(!f.samePick(2, true), "4b1: forced: the same sector with goals set is written again");
        f.forcePick = false;
        f.lastPick = 2000;
        check(f.samePick(2, true) && !f.samePick(1, true) && !f.samePick(2, false), "4b1: (control) otherwise the same sector with goals is kept");
        check(f.fallStep(3000, 99) == SoldierSquad.FALL_NONE, "4b1: after the hold: nothing more");
        SoldierSquad g = new SoldierSquad(11, 0, 0, 0, 0);
        g.startRetreat(0, 0, -24);
        check(g.fallStep(SoldierRetreat.MAX_RUN, 40) == SoldierSquad.FALL_ON && g.holding(SoldierRetreat.MAX_RUN + 1), "4b1: a run that never gets there holds after 600 ticks");
        // leader
        check(SoldierSquad.leader(new int[]{0, 1, 3}, new boolean[]{true, false, false}, new boolean[]{true, true, true}) == 1, "4b1: leader: the lowest non-MG");
        check(SoldierSquad.leader(new int[]{0, 1}, new boolean[]{true, false}, new boolean[]{true, false}) == 0, "4b1: leader: only the MG left -> it");
        check(SoldierSquad.leader(new int[]{0, 1}, new boolean[]{true, false}, new boolean[]{false, false}) == -1, "4b1: leader: nobody -> -1");
        // throw clock
        SoldierSquad t = new SoldierSquad(12, 0, 0, 0, 0);
        t.startThrow(1, 1000, 5, 1, 5);
        check(t.throwStep(1005, 2) == SoldierSquad.HOLD_THROW && t.throwPending, "4b1: throw: not the thrower -> nothing");
        check(t.throwStep(1005, 1) == SoldierSquad.HOLD_THROW, "4b1: throw: +5 not yet");
        long before = t.smokeAt;
        check(t.throwStep(1006, 1) == SoldierSquad.RELEASE_NOW && t.smokeAt == before && !t.throwPending, "4b1: throw: +6 release, the gap not started yet");
        t.released(1006);
        check(t.smokeAt == 1006, "4b1: throw: the gap starts when the round is in the level");
        check(t.throwStep(1007, 1) == SoldierSquad.HOLD_THROW, "4b1: throw: after the release nothing more");
        SoldierSquad t2 = new SoldierSquad(13, 0, 0, 0, 0);
        t2.startThrow(1, 1000, 5, 1, 5);
        long b2 = t2.smokeAt;
        check(t2.throwStep(1041, 1) == SoldierSquad.CANCEL && !t2.throwPending && t2.smokeAt == b2, "4b1: throw: first asked at +41 -> dropped (late first), no gap");
        // review M1: a thrower who never releases (died) frees the squad after the timeout
        SoldierSquad t3 = new SoldierSquad(14, 0, 0, 0, 0);
        t3.startThrow(1, 1000, 5, 1, 5);
        check(t3.pending(1040) && !t3.pending(1041) && t3.throwPending, "4b1: a throw nobody steps is stale after 40 ticks (pending false, a new throw may start)");
        // review M3: where the next bound goes
        check(SoldierRetreat.tacticMode(true, true, false, false) == SoldierRetreat.TACTIC_KEEP && SoldierRetreat.tacticMode(true, true, true, true) == SoldierRetreat.TACTIC_KEEP, "4b1: a bound on its way keeps its spot");
        check(SoldierRetreat.tacticMode(false, false, true, true) == SoldierRetreat.TACTIC_BACK && SoldierRetreat.tacticMode(true, false, true, false) == SoldierRetreat.TACTIC_BACK, "4b1: falling back: every kind bounds away");
        check(SoldierRetreat.tacticMode(false, true, false, false) == SoldierRetreat.TACTIC_FORWARD && SoldierRetreat.tacticMode(false, true, false, true) == SoldierRetreat.TACTIC_NONE, "4b1: holding / normal: riflemen forward, MG and launchers none (never backwards)");
        // review L6: an old killer spot is not the threat
        check(SoldierRetreat.tradeFresh(true, 0) && SoldierRetreat.tradeFresh(true, 200) && !SoldierRetreat.tradeFresh(true, 201) && !SoldierRetreat.tradeFresh(false, 10), "4b1: the trade spot counts only fresh (200 ticks) and known");
        // review L5: no one-tick gap when a run times out before the pass writes the hold
        SoldierSquad g2 = new SoldierSquad(15, 0, 0, 0, 0);
        g2.startRetreat(0, 0, -24);
        check(!g2.retreating(SoldierRetreat.MAX_RUN) && g2.skipPick(SoldierRetreat.MAX_RUN), "4b1: a run past MAX_RUN still skips the pick until the hold is written");
        // throwing: no shot, nothing taken
        SoldierSense ts = new SoldierSense();
        SoldierBrain tb = fought(SoldierKind.RIFLE, ts, rng);
        ts.mayMove = false;
        int[] rays = {0};
        ts.shotRay = () -> { rays[0]++; return true; };
        ts.throwing = true;
        boolean fired = false;
        for (int k = 0; k < 30; k++) { tb.step(ts, rng); fired |= tb.fire; check(tb.pose == SoldierPose.THROW && tb.go == SoldierBrain.GO_NONE, "4b1: throwing: the throw pose, standing (t=" + k + ")"); }
        check(!fired && rays[0] == 0, "4b1: throwing: no shot, no ray taken (" + rays[0] + ")");
        ts.throwing = false;
        boolean firedAfter = false;
        for (int k = 0; k < 60; k++) { tb.step(ts, rng); firedAfter |= tb.fire; }
        check(firedAfter, "4b1: (control) the same fight fires once not throwing");
        // 9 shouts
        long[] u = SoldierShout.fresh();
        long last = SoldierShout.record(Long.MIN_VALUE / 2, u, 1000, SoldierShout.CONTACT);
        check(SoldierShout.urgent(SoldierShout.FALL_BACK) && SoldierShout.allow(last, u, 1001, SoldierShout.FALL_BACK), "4b1: fall back skips the 60-tick gap");
        last = SoldierShout.record(last, u, 1001, SoldierShout.FALL_BACK);
        check(!SoldierShout.allow(last, u, 1200, SoldierShout.FALL_BACK) && SoldierShout.allow(last, u, 1201, SoldierShout.FALL_BACK), "4b1: fall back at most once per 200 ticks");
        check(!SoldierShout.urgent(SoldierShout.SMOKE), "4b1: smoke is an ordinary line");
        check(SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 2, false, true) == SoldierShout.NONE
                && SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 2, false, false) == SoldierShout.MOVING
                && SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 2, false) == SoldierShout.MOVING, "4b1: a smoked bound: the bounder calls nothing (the thrower calls smoke); else moving");
        check(SoldierShout.forState(SoldierBrain.ENGAGE, SoldierBrain.ADVANCE, 1, false, true) == SoldierShout.FLANK, "4b1: a flanker still calls flanking");
    }

    // ---------------- SOLDIER-4B3: burst sums, firing positions, claims, chase, brain ----------------

    /** A 2-high wall: cells (x, 1, z) and (x, 2, z) for each listed (x, z). */
    static Set<String> wall2(int[][] cols) {
        Set<String> w = new HashSet<>();
        for (int[] c : cols) { w.add(c[0] + ",1," + c[1]); w.add(c[0] + ",2," + c[1]); }
        return w;
    }

    static void soldier4b3() {
        Random rng = new Random(43);
        // 1 burst sums
        SoldierBurst b = new SoldierBurst();
        for (int k = 0; k < 5; k++) check(!b.add(7, 3f, 100 + 2 * k, false), "4b3: same target adds (" + k + ")");
        check(!b.due(108 + 10, false) && b.due(108 + 11, false), "4b3: due GAP 11 ticks after the last hit (not 10)");
        check(b.due(109, true), "4b3: due at once when the burst is over");
        float[] t = b.take(119);
        check(t != null && t[0] == 7 && t[1] == 15f && t[2] == 5 && !b.pending(), "4b3: take: target, sum 5 x 3, 5 hits, then empty");
        // a sum dealt (at 119); the same target's next sum is not dealt within GAP of it, even with its burst over (batch r1)
        b.add(7, 3f, 120, false);
        check(!b.due(121, true) && !b.due(129, true) && b.due(130, true), "4b3: the next sum on the same target waits GAP after the last deal");
        b.take(130);
        b.add(9, 3f, 131, false);
        check(b.due(131, true), "4b3: another target is not held by that wait");
        b.take(131);   // 9 dealt at 131; 7 at 130
        b.add(7, 3f, 133, false);
        check(!b.due(135, true) && b.due(141, true), "4b3: a burst spraying targets in turn: 7's next sum still waits GAP after 7's own deal");
        b.clear();
        b.add(7, 3f, 200, false);
        check(b.add(8, 3f, 202, false) && b.target() == 7, "4b3: another target: settle the old one first");
        b.clear();
        b.add(7, 3f, 300, true);
        check(!b.due(301, true), "4b3: a Musket ball's sum ignores the burst's end (the ball lands after it)");
        b.add(7, 3f, 310, true);
        b.add(7, 3f, 320, true);
        b.add(7, 3f, 330, true);
        check(b.due(340, false), "4b3: due HOLD_MAX 40 after the first hit even while hits go on");
        check(!b.stale(330 + 100) && b.stale(330 + 101), "4b3: stale (dropped) 100 ticks after the last hit");
        // 3 firing positions: a 2-high wall at x = 4, z -2..2; the threat east
        SoldierGround g = grid(wall2(new int[][]{{4, -2}, {4, -1}, {4, 0}, {4, 1}, {4, 2}}));
        int[] side = SoldierFirePos.side(g, 3, 1, 2, 40, 0);
        check(side != null && side[0] == 3 && side[2] == 3, "4b3: wall end: lean out past the end (" + Arrays.toString(side) + ")");
        check(!SoldierFirePos.is(g, 3, 1, 0, 40, 0), "4b3: middle of the wall: no lean-out (both sides covered)");
        check(!SoldierFirePos.is(g, 0, 1, 8, 40, 0), "4b3: open ground: no firing position");
        int[] s30 = SoldierFirePos.side(g, 3, 1, 2, 40, 2.5 + 36.5 * Math.tan(Math.toRadians(30)));
        int[] s45 = SoldierFirePos.side(g, 3, 1, 2, 40, 2.5 + 36.5);
        check(s30 != null && s30[2] == 3 && s30[0] == 3 && s45 != null && s45[2] == 3 && s45[0] == 3, "4b3: oblique threats (30, 45 degrees): the wall on x -> lean out along z");
        // second row behind a z-wall (wall along z = 0, x -6..6): the lean-out's line runs into another block
        int[][] zw = new int[13][];
        for (int x = -6; x <= 6; x++) zw[x + 6] = new int[]{x, 0};
        Set<String> zset = wall2(zw);
        SoldierGround gz = grid(zset);
        check(!SoldierFirePos.is(gz, 3, 1, -1, 20, 20), "4b3: behind the middle of a z-wall: none (lean-outs covered)");
        check(SoldierFirePos.is(gz, 6, 1, -1, 20, 20), "4b3: at the z-wall's end: a firing position (lean out to x = 7)");
        Set<String> blocked = new HashSet<>(zset);
        blocked.add("8,2,1");
        check(!SoldierFirePos.is(grid(blocked), 6, 1, -1, 20, 20), "4b3: a block on the lean-out's chest line further on (the wall's next row): none");
        Set<String> diag = wall2(new int[][]{{4, 1}});   // only the diagonal block toward a threat at 45 degrees
        check(!SoldierFirePos.is(grid(diag), 3, 1, 0, 40, 36.5), "4b3: covered only by a diagonal block: none");
        // clear line: the first half block counts; unloaded blocks
        SoldierGround own = grid(Set.of("1,2,0"));
        check(!SoldierFirePos.clearLine(own, 1.2, 2.5, 0.5, 30, 0.5, 6), "4b3: clear line: a solid cell at the first half block blocks");
        SoldierGround unl = new SoldierGround() {
            public boolean solid(int x, int y, int z) { return y == 0; }
            public boolean standable(int x, int y, int z) { return y == 1; }
            public boolean loaded(int x, int z) { return x < 3; }
        };
        check(!SoldierFirePos.clearLine(unl, 0.5, 2.5, 0.5, 30, 0.5, 6) && SoldierFirePos.clearLine(unl, 0.5, 2.5, 0.5, -30, 0.5, 6), "4b3: clear line: an unloaded chunk blocks");
        // fan and near: firing positions only, claims skipped, near stops at its cap
        int[] used = new int[1];
        int[] f = SoldierFirePos.fan(g, -6, 1, 2, 1, 0, 8, 12, 40, 0, null, 0, 0, used);
        check(f != null && SoldierFirePos.is(g, f[0], f[1], f[2], 40, 0), "4b3: fan finds a firing position (" + Arrays.toString(f) + ")");
        SoldierClaims cl = new SoldierClaims();
        if (f != null) cl.take(f[0] + .5, f[2] + .5, 1, 0);
        int[] f2 = SoldierFirePos.fan(g, -6, 1, 2, 1, 0, 8, 12, 40, 0, cl, 2, 0, used);
        check(f2 == null || f != null && Math.hypot(f2[0] - f[0], f2[2] - f[2]) >= SoldierClaims.SPACING, "4b3: fan skips a mate's claim");
        int[] n1 = SoldierFirePos.near(g, 1, 1, 2, 40, 0, 8, null, 0, 0, used);
        check(n1 != null && n1[0] == 3 && n1[2] == 2, "4b3: near: the nearest firing position all round (" + Arrays.toString(n1) + ")");
        SoldierFirePos.near(grid(Set.of()), 0, 1, 0, 40, 0, 20, null, 0, 0, used);
        check(used[0] == 170, "4b3: near stops at 170 columns (" + used[0] + ")");
        // a lean-out cell that is itself covered (a block beside it toward an oblique threat) though its line cuts the corner clear
        Set<String> cov = wall2(new int[][]{{4, 0}, {3, 2}});
        check(SoldierFirePos.clearLine(grid(cov), 3.5, 2.5, 1.5, 40.5, 37.5, 6) && !SoldierFirePos.is(grid(cov), 3, 1, 0, 40.5, 37.5), "4b3: a covered lean-out cell is none, its line clear or not");
        // 4 claims
        SoldierClaims c = new SoldierClaims();
        c.take(10.5, 10.5, 1, 0);
        check(!c.free(10.5, 11.5, 2, 0) && c.free(10.5, 12.5, 2, 0) && c.free(10.5, 10.5, 1, 0), "4b3: claims: 2 blocks apart, own claim free for itself");
        c.refresh(1, 20, 20, 10);
        check(c.of(1) != null, "4b3: claims: far away on the way there - kept");
        c.refresh(1, 10.6, 10.6, 20);
        c.refresh(1, 10.6, 12.0, 30);
        check(c.of(1) != null, "4b3: claims: arrived, still within 3 - kept");
        c.refresh(1, 10.6, 14.0, 40);
        check(c.of(1) == null, "4b3: claims: arrived then over 3 away - released");
        c.take(30.5, 30.5, 5, 0);
        c.refresh(5, 30.5, 30.6, 150);
        check(!c.free(30.5, 31.5, 6, 300), "4b3: claims: renewed while in place (150 + 200 > 300)");
        c.take(1.5, 1.5, 3, 0);
        check(!c.free(1.5, 2.5, 4, 200) && c.free(1.5, 2.5, 4, 201), "4b3: claims: expire 200 ticks after the last renewal");
        c.release(3);
        check(c.of(3) == null, "4b3: claims: released on death");
        // 8 chase
        double[] ls = {5, 1, 5}, fp = {4, 1, 4}, sp = {9, 1, 9}, prev = {1, 1, 1};
        int[] asked = {0};
        check(SoldierChase.hunt(false, false, ls, fp, true, () -> { asked[0]++; return sp; }, prev) == ls && asked[0] == 0, "4b3: chase a player: the last seen spot (as before)");
        check(SoldierChase.hunt(false, true, ls, fp, true, () -> sp, prev) == fp && SoldierChase.hunt(false, true, ls, null, true, () -> sp, prev) == null, "4b3: chase a soldier: its firing position only (none: stay)");
        check(SoldierChase.hunt(false, true, null, fp, true, () -> sp, prev) == sp && SoldierChase.hunt(false, false, null, null, false, () -> sp, prev) == prev, "4b3: no last spot: the search cell as before");
        check(SoldierChase.hunt(true, false, ls, fp, true, () -> sp, prev) == null, "4b3: a target in sight: no hunt");
        check(SoldierChase.lastKnown(true, true) && !SoldierChase.lastKnown(false, true) && !SoldierChase.lastKnown(true, false), "4b3: lastKnown only for a lost soldier");
        check(SoldierChase.offset(0, 4) == -3 && SoldierChase.offset(3, 4) == 3 && SoldierChase.offset(1, 1) == 2 * (1 - 0) && SoldierChase.offset(0, 1) == 0, "4b3: trade offsets spread from the middle");
        check(SoldierDuel.standoff(199, 8, 100) && !SoldierDuel.standoff(200, 8, 100) && !SoldierDuel.standoff(10, 8.1, 100) && !SoldierDuel.standoff(10, 4, 99), "4b3: stand-off: lost < 10 s, within 8, no sight 5 s");
        // 5 weak: no forward bound; falling back still bounds
        SoldierSense ws = new SoldierSense();
        SoldierBrain wb = fought(SoldierKind.RIFLE, ws, rng);
        ws.weak = true;
        check(!ever(wb, ws, rng, 60, SoldierBrain.ADVANCE), "4b3: under half health: no move up");
        SoldierSense wr = new SoldierSense();
        SoldierBrain wrb = fought(SoldierKind.RIFLE, wr, rng);
        wr.weak = true; wr.retreating = true; wr.fallback = true;
        check(ever(wrb, wr, rng, 5, SoldierBrain.ADVANCE), "4b3: under half health but falling back: still bounds");
        SoldierSense wc = new SoldierSense();
        SoldierBrain wcb = fought(SoldierKind.RIFLE, wc, rng);
        check(ever(wcb, wc, rng, 60, SoldierBrain.ADVANCE), "4b3: (control) full health moves up");
        // 7 exposed fight -> firing position
        SoldierSense ex = new SoldierSense();
        SoldierBrain exb = fought(SoldierKind.RIFLE, ex, rng);
        ex.mayMove = false; ex.firePosNear = true;
        check(ever(exb, ex, rng, 5, SoldierBrain.COVER), "4b3: fighting in the open with a firing position near: go there");
        SoldierSense ex2 = new SoldierSense();
        SoldierBrain exb2 = fought(SoldierKind.RIFLE, ex2, rng);
        ex2.mayMove = false; ex2.firePosNear = true; ex2.inCover = true;
        check(!ever(exb2, ex2, rng, 30, SoldierBrain.COVER), "4b3: (control) already in cover: stays");
        // 6 watch: a shoulder look from HOLD, back again; no patrol while watching; never before a hunt
        SoldierSense wp = new SoldierSense();
        wp.goal = true; wp.atGoal = true;
        SoldierBrain wpb = new SoldierBrain(SoldierKind.RIFLE);
        wpb.step(wp, rng);
        wp.watchPeek = true; wp.peekLook = 11;
        wpb.step(wp, rng);
        check(wpb.state == SoldierBrain.PEEK && wpb.peekType == SoldierDuel.SHOULDER, "4b3: watch: a shoulder look out from HOLD");
        wp.watchPeek = false; wp.atPeek = true;
        int looked = 0;
        while (wpb.state == SoldierBrain.PEEK && looked < 60) { wpb.step(wp, rng); looked++; }
        check(looked >= 11 && wpb.state == SoldierBrain.RETURN, "4b3: watch: looks peekLook ticks, then back (" + looked + ")");
        SoldierSense np = new SoldierSense();
        np.goal = true; np.atGoal = true; np.noPatrol = true;
        check(!ever(new SoldierBrain(SoldierKind.RIFLE), np, rng, 200, SoldierBrain.PATROL), "4b3: watching in a soldier fight: no patrol");
        SoldierSense hp = new SoldierSense();
        hp.goal = true; hp.searchPoint = true; hp.watchPeek = true;
        SoldierBrain hpb = new SoldierBrain(SoldierKind.RIFLE);
        hpb.step(hp, rng);
        check(hpb.state == SoldierBrain.HUNT, "4b3: a hunt goes before a watch look");
        // 8 the angle on a lost soldier's spot without a hunt point
        SoldierSense an = new SoldierSense();
        SoldierBrain ab = fought(SoldierKind.RIFLE, an, rng);
        an.target = false; an.seen = false; an.inCover = true; an.goal = true; an.lastKnown = true; an.searchPoint = false;
        check(ever(ab, an, rng, 40, SoldierBrain.ANGLE), "4b3: lost soldier, no firing position: still holds the angle (lastKnown)");
        SoldierSense an2 = new SoldierSense();
        SoldierBrain ab2 = fought(SoldierKind.RIFLE, an2, rng);
        an2.target = false; an2.seen = false; an2.inCover = true; an2.goal = true;
        check(!ever(ab2, an2, rng, 40, SoldierBrain.ANGLE), "4b3: (control) nothing known: no angle");
        // review M7: a wide swing with the peek still offered and nothing seen leaves PEEK by PEEK_RUN, then rests
        SoldierSense ws7 = new SoldierSense();
        SoldierBrain wb7 = fought(SoldierKind.LMG, ws7, rng);
        ws7.target = false; ws7.seen = false; ws7.peek = SoldierDuel.WIDE; ws7.atPeek = true;
        int inPeek = 0;
        for (int k = 0; k < 200; k++) { wb7.step(ws7, rng); if (wb7.state == SoldierBrain.PEEK) inPeek++; else if (inPeek > 0) break; }
        check(inPeek > 0 && inPeek <= SoldierDuel.PEEK_RUN + 1, "4b3: a wide swing does not stay out past PEEK_RUN (" + inPeek + " ticks)");
        // crouched wait
        SoldierSense cw = new SoldierSense();
        cw.crouchWait = true;
        SoldierBrain cwb = new SoldierBrain(SoldierKind.RIFLE);
        cwb.step(cw, rng);
        check(cwb.state == SoldierBrain.HOLD && cwb.pose == SoldierPose.CROUCH, "4b3: waiting behind cover: crouched (pose only)");
        // claim(): taken only when elsewhere (an unchanged claim keeps its arrival)
        SoldierClaims cc = new SoldierClaims();
        cc.claim(4.5, 4.5, 1, 0);
        cc.refresh(1, 4.5, 4.5, 10);
        cc.claim(4.5, 4.5, 1, 20);
        cc.refresh(1, 4.5, 8.0, 30);
        check(cc.of(1) == null, "4b3: claim() of the same cell keeps the arrival (left 3.5 after arriving: released)");
        cc.claim(9.5, 9.5, 1, 40);
        check(cc.of(1) != null && cc.of(1)[0] == 9.5, "4b3: claim() of another cell replaces the claim");
        // 8 the lost-soldier track (review M1 / M6)
        SoldierChaseTrack<String> tr = new SoldierChaseTrack<>();
        tr.aim();
        tr.noAim(true, true);
        check(tr.pending(), "4b3: track: a soldier lost - one search pending");
        tr.found(null);
        tr.noAim(true, true);
        check(!tr.pending() && tr.hunt() == null, "4b3: track: searched once at the loss, not again while it stays lost");
        check(!tr.forget(100, false) && tr.forget(SoldierDuel.PEEK_WINDOW, false), "4b3: track: the spot kept until PEEK_WINDOW after the sighting");
        check(tr.forget(10, true), "4b3: track: back to holding with no firing position: back to the old hunt");
        SoldierChaseTrack<String> tp = new SoldierChaseTrack<>();
        tp.aim();
        tp.noAim(false, true);
        check(!tp.pending(), "4b3: track: a player lost - no firing-position search (the old hunt)");
        SoldierChaseTrack<String> tt = new SoldierChaseTrack<>();
        tt.trade(true);
        check(tt.pending() && !tt.forget(0, true), "4b3: track: a trade long after the last fight (brain.lost large) still hunts - judged by the kill's age");
        tt.found("fp");
        check("fp".equals(tt.hunt()) && !tt.forget(30, true), "4b3: track: a trade's firing position is kept while holding");
        tt.aim();
        check(tt.hunt() == null && !tt.pending(), "4b3: track: a target in sight ends the hunt");
        check(SoldierChase.noPatrol(true, true) && !SoldierChase.noPatrol(true, false) && !SoldierChase.noPatrol(false, true), "4b3: no patrol only watching after a soldier contact");
        // 6 a watch look does not restart the hold clock (review M4): looks as often as PEEK_REST allows (a player contact, patrol
        // allowed) - every one of 20 soldiers patrols within 300 ticks (restarting the clock each look: about half would not)
        int patrols = 0;
        for (int b2 = 0; b2 < 20; b2++) {
            Random wr2 = new Random(1000 + b2);
            SoldierSense wl = new SoldierSense();
            wl.goal = true; wl.atGoal = true;
            SoldierBrain wlb = new SoldierBrain(SoldierKind.RIFLE);
            for (int k = 0; k < 300; k++) {
                wl.watchPeek = wlb.state == SoldierBrain.HOLD;
                wl.atPeek = wlb.state == SoldierBrain.PEEK;
                wl.atOrigin = wlb.state == SoldierBrain.RETURN;
                wlb.step(wl, wr2);
                if (wlb.state == SoldierBrain.PATROL) { patrols++; break; }
            }
        }
        check(patrols == 20, "4b3: watch looks as often as allowed (a player contact): every soldier still patrols (" + patrols + "/20)");
        // claims taken on commitment only (review M2, contract)
        String gl = code(src("campaign/soldier/SoldierBrainGoal.java"));
        check(gl.split("claims\\.take\\(", -1).length == 1 && gl.contains("brain.state == SoldierBrain.ADVANCE && tactic != null) squad.claims.claim(")
                && gl.contains("brain.go == SoldierBrain.GO_COVER && cover != null) squad.claims.claim("), "4b3: contract: claims only when committing (a bound, a cover run, the hunt)");
        // claims view: a mate's claimed cell is not standable for the cover search; own claim is
        SoldierClaims vc = new SoldierClaims();
        SoldierGround open = grid(Set.of());
        vc.take(2.5, 2.5, 1, 0);
        check(!vc.view(open, 2, 0).standable(2, 1, 2) && vc.view(open, 1, 0).standable(2, 1, 2) && vc.view(open, 2, 0).standable(5, 1, 2), "4b3: claims view hides a mate's cell only");
        // 2 the Musket path and the glue (contracts)
        String dmg = code(src("campaign/soldier/SoldierDamage.java"));
        String mnpc = dmg.substring(dmg.indexOf("case SoldierSide.M_NPC ->"), dmg.indexOf("default ->", dmg.indexOf("case SoldierSide.M_NPC ->")));
        check(mnpc.contains("if (s instanceof SoldierMob m && m.isAlive()) SoldierFire.addHit(l, m, target, SoldierKind.NPC_DAMAGE[s.kind()], true);")
                && mnpc.contains("else target.hurt(l.damageSources().mobAttack(s.mob()), SoldierKind.NPC_DAMAGE[s.kind()]);"), "4b3: contract: Musket M_NPC from a living soldier goes into its burst as a ball sum");
        check(dmg.contains("case SoldierSide.M_CANCEL -> e.setCanceled(true);") && dmg.contains("case SoldierSide.M_PLAYER -> { e.setCanceled(true); target.hurt(source(l, s), SoldierKind.PLAYER_DAMAGE[s.kind()]); }"),
                "4b3: contract: the other Musket branches as before");
        String fire = code(src("campaign/soldier/SoldierFire.java"));
        check(fire.contains("else if (s instanceof SoldierMob shooter) addHit(l, shooter, body, SoldierKind.NPC_DAMAGE[kind] * scale, false);")
                && fire.contains("if (body instanceof ServerPlayer) body.hurt(SoldierDamage.source(l, soldier), SoldierKind.PLAYER_DAMAGE[kind] * scale);")
                && fire.contains("if(!musket && !shells)strike(l,soldier,body,kind,power);")
                && fire.contains("boolean musket = kit==0 && SoldierMusket.fire(")
                && fire.contains("float power=kit==5?1.7f:kit==3?1.35f:1f;")
                && fire.contains("if(block!=null && block.miss())weights[victim]+=SoldierShot.pelletScale(best);"), "4b3: contract: hitscan on a soldier into the burst; players as before");
        check(body(code(src("campaign/soldier/SiegeSoldier.java")), "public void die(DamageSource source)").replaceAll("\\s+", " ").contains("{ SoldierFire.flush(this); super.die(source);")
                && body(code(src("campaign/soldier/FriendlySoldier.java")), "public void die(DamageSource source)").replaceAll("\\s+", " ").contains("{ SoldierFire.flush(this); super.die(source);"), "4b3: contract: a dying shooter's burst lands first");
        String goal = code(src("campaign/soldier/SoldierBrainGoal.java"));
        check(goal.indexOf("SoldierFire.settle(l, m, burstOver())") >= 0 && goal.indexOf("SoldierFire.settle(l, m, burstOver())") < goal.indexOf("SoldierPathBudget.asleep(near)"), "4b3: contract: a due sum settles before the sleep check");
        check(goal.contains("&& !(squad.tradeSoldier && tradeTaken == squad.tradeAt))"), "4b3: contract: a player's kill is rewritten as the trade spot as before (review N1)");
        check(goal.contains("if (squad != null && squad.tradeSoldier && seenAt == squad.tradeAt)"), "4b3: contract: trade offsets only on a soldier's kill");
        check(goal.contains("sense.atPeek = peekSpot != null && sameCell(peekSpot);") && goal.contains("sense.atOrigin = peekOrigin == null || sameCell(peekOrigin);"),
                "4b3: contract: at the peek / back home by the cell (a 1-block lean-out is not 'home')");
        check(goal.contains("Path exact = s.getNavigation().createPath(BlockPos.containing(tx, ty, tz), 0);"), "4b3: contract: a peek / its way back paths to the cell itself (accuracy 0)");
        String fsl = code(src("campaign/soldier/FriendlySoldier.java"));
        check(body(fsl, "public void readAdditionalSaveData(CompoundTag tag)").contains("holdYaw = tag.contains(HOLD_YAW) ? tag.getFloat(HOLD_YAW) : yBodyRot;"), "4b3: contract: FsHoldYaw read, an older save takes the body's way");
        String fg = code(src("campaign/soldier/FriendGroup.java"));
        check(fg.contains("s.holdYaw = yaw;") && fg.contains("s.holdYaw = p.getYRot();"), "4b3: contract: attack and hold orders set the way to watch");
    }

    // ---------------- SOLDIER-ANIM2: every kind, every pose ----------------

    static void anim2(java.nio.file.Path root) {
        int R = SoldierRigPlan.RELOAD, H = SoldierRigPlan.HIGH_READY, L = SoldierRigPlan.LOW_READY;
        boolean all = true;
        for (int p = SoldierPose.HOLD; p <= SoldierPose.LAST; p++) all &= SoldierRigPlan.covers(p);
        check(all, "anim2: every pose drawn by the rig");
        check(SoldierRigPlan.clipFor(SoldierKind.VERBA, R) == L && SoldierRigPlan.clipFor(SoldierKind.RPG, H) == L && SoldierRigPlan.clipFor(SoldierKind.RPG, R) == L
                && SoldierRigPlan.clipFor(SoldierKind.VERBA, H) == L && SoldierRigPlan.clipFor(SoldierKind.LMG, R) == R && SoldierRigPlan.clipFor(SoldierKind.SNIPER, H) == H
                && SoldierRigPlan.clipFor(SoldierKind.RIFLE, SoldierRigPlan.SIGNAL) == SoldierRigPlan.SIGNAL, "anim2: launchers have no reload / high ready, the others do");
        check(SoldierRigPlan.model(SoldierKind.VERBA, R).equals("soldier_verba_rigs_hold") && SoldierRigPlan.model(SoldierKind.LMG, SoldierRigPlan.THROW).equals("soldier_lmg_rigs_throw"),
                "anim2: model(kind, clip) applies clipFor");
        // the builder's table and files (rig_kinds.txt) against has()
        try {
            java.util.Set<String> lines = new java.util.HashSet<>(Files.readAllLines(root.resolve("tools/ai/soldier-tests/rig_kinds.txt")));
            boolean same = true, files = true;
            for (int k = 0; k < SoldierKind.COUNT; k++)
                for (int c = 0; c < SoldierRigPlan.NAMES.length; c++) {
                    String id = SoldierRigPlan.model(SoldierKind.ART[k], c);
                    boolean in = lines.contains(SoldierKind.ART[k] + " " + SoldierRigPlan.NAMES[c]);
                    same &= in == SoldierRigPlan.has(k, c);
                    files &= Files.exists(root.resolve("src/main/resources/assets/radaraddon/sam_models/" + id + ".json")) == SoldierRigPlan.has(k, c);
                }
            check(same && lines.size() == count(), "anim2: rig_kinds.txt is has()'s table");
            check(files, "anim2: a clip file exactly where has() says");
            java.util.Set<String> blend = new java.util.HashSet<>(Files.readAllLines(root.resolve("tools/ai/soldier-tests/rig_blend.txt")));
            java.util.Set<String> mine = new java.util.HashSet<>();
            for (String[] e : SoldierRigPlan.minBlendRows()) mine.add(String.join(" ", e));
            boolean lookup = true;
            for (String[] e : SoldierRigPlan.minBlendRows()) {
                int k = java.util.Arrays.asList(SoldierKind.ART).indexOf(e[0]);
                int a = java.util.Arrays.asList(SoldierRigPlan.NAMES).indexOf(e[2]), b = java.util.Arrays.asList(SoldierRigPlan.NAMES).indexOf(e[3]);
                lookup &= SoldierRigPlan.minBlend(k, e[1].equals("upper"), a, b) == Integer.parseInt(e[4]);
            }
            check(blend.equals(mine) && lookup && SoldierRigPlan.minBlend(SoldierKind.RIFLE, true, SoldierRigPlan.AIM, L) == 0, "anim2: minBlend is rig_blend.txt's table");
        } catch (java.io.IOException ex) {
            check(false, "anim2: rig tables readable (" + ex + ")");
        }
        // upper clip and tick: a sign / throw from the change (not the aim's lowering), clamped; launchers breathe for a reload
        float[] u = SoldierRigPlan.upperPick(SoldierKind.RIFLE, SoldierPose.SIGNAL, 1.5f, 100, SoldierPose.AIM, 50);
        check(u[0] == SoldierRigPlan.SIGNAL && u[1] == 1.5f, "anim2: AIM -> SIGNAL: the sign's own clip from its first tick (" + u[0] + " " + u[1] + ")");
        u = SoldierRigPlan.upperPick(SoldierKind.RIFLE, SoldierPose.SIGNAL, 99, 1000, SoldierPose.SIGNAL, 20);
        check(u[1] == SoldierPose.SIGNAL_LEN, "anim2: the sign's tick clamped to its length");
        u = SoldierRigPlan.upperPick(SoldierKind.LMG, SoldierPose.THROW, 3, 1000, SoldierPose.AIM, 50);
        check(u[0] == SoldierRigPlan.THROW && u[1] == 3, "anim2: THROW's own clip on the change's clock");
        u = SoldierRigPlan.upperPick(SoldierKind.VERBA, SoldierPose.RELOAD, 10, 70, SoldierPose.RELOAD, 10);
        check(u[0] == R && u[1] == SoldierPose.mod(70, SoldierPose.HOLD_LOOP), "anim2: a launcher's reload breathes in low ready (tick on the age)");
        u = SoldierRigPlan.upperPick(SoldierKind.RIFLE, SoldierPose.AIM, 3, 70, SoldierPose.AIM, 3);
        check(u[0] == SoldierRigPlan.AIM && u[1] == SoldierPose.SHOULDERED, "anim2: aim at the shouldered frame");
        check(SoldierRigPlan.aims(SoldierRigPlan.SIGNAL) && SoldierRigPlan.aims(SoldierRigPlan.THROW) && !SoldierRigPlan.aims(L), "anim2: the pelvis faces the aim through a sign / throw");
        // stance: what a static sign / aim / reload kneels or stands on
        int c = stanceRun(SoldierPose.CROUCH, SoldierPose.SIGNAL, SoldierPose.AIM);
        check(SoldierRigPlan.lower(SoldierPose.AIM, c, false, 0) == SoldierRigPlan.CROUCH, "anim2: CROUCH -> SIGNAL -> AIM kneels");
        c = stanceRun(SoldierPose.CROUCH, SoldierPose.AIM, SoldierPose.SIGNAL, SoldierPose.AIM);
        check(SoldierRigPlan.lower(SoldierPose.AIM, c, false, 0) == SoldierRigPlan.CROUCH, "anim2: CROUCH -> AIM -> SIGNAL -> AIM kneels");
        c = stanceRun(SoldierPose.HOLD, SoldierPose.AIM, SoldierPose.SIGNAL);
        check(SoldierRigPlan.lower(SoldierPose.SIGNAL, c, false, 0) == SoldierRigPlan.STAND, "anim2: HOLD -> AIM -> SIGNAL stands");
        c = stanceRun(SoldierPose.CROUCH, SoldierPose.AIM, SoldierPose.RELOAD);
        check(SoldierRigPlan.lower(SoldierPose.RELOAD, c, false, 0) == SoldierRigPlan.CROUCH, "anim2: CROUCH -> AIM -> RELOAD kneels");
        // a peek's settled stance written back: an odd (standing) peek into a reload stands on
        int carried = SoldierRigPlan.stanceOf(SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, true, 1));
        carried = SoldierRigPlan.stance(carried, SoldierPose.RELOAD, SoldierPose.AIM);
        check(SoldierRigPlan.lower(SoldierPose.RELOAD, carried, false, 0) == SoldierRigPlan.STAND, "anim2: an odd peek (standing) into a reload stands");
        // a sign over a peek's aim does not change the legs (the renderer maps SIGNAL to AIM for the peek)
        check(SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, true, 1) == SoldierRigPlan.STAND
                && SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, true, 2) == SoldierRigPlan.CROUCH, "anim2: a sign in a peek keeps the peek's stand / kneel");
        check(SoldierRigPlan.lower(SoldierPose.DRAG, SoldierPose.HOLD, true, 0) == SoldierRigPlan.WALK_LOW && SoldierRigPlan.lower(SoldierPose.DOWNED, SoldierPose.HOLD, false, 0) == SoldierRigPlan.STAND
                && SoldierRigPlan.upper(SoldierPose.PRONE) == L, "anim2: drag walks low, downed / prone stand (laid flat), low ready");
        // lying: flat eases in over 12 ticks, out over 8; extras: twist / lean scale by (1 - flat), no kick flat or dead
        float fl = SoldierRig.flatStep(0, SoldierPose.PRONE, 6, false);
        check(near(fl, 0.5, 1e-6) && SoldierRig.flatStep(1, SoldierPose.HOLD, 4, false) == 0.5f && SoldierRig.flatStep(0, SoldierPose.PRONE, 1, true) == 1f
                && SoldierRig.flatStep(0, SoldierPose.AIM, 5, false) == 0f, "anim2: lying eases in 12 / out 8 ticks, from the pose");
        float[] e = SoldierRig.extras(40, 10, 0.8f, 0.5f, false);
        check(near(e[0], 20, 1e-6) && near(e[1], 5, 1e-6) && e[2] == 0, "anim2: half flat - half twist and lean, no kick");
        e = SoldierRig.extras(40, 10, 0.8f, 0, true);
        check(e[0] == 40 && e[2] == 0, "anim2: dead - no kick");
        e = SoldierRig.extras(40, 10, 0.8f, 0, false);
        check(e[0] == 40 && e[1] == 10 && near(e[2], 0.8, 1e-6), "anim2: standing - all as is");
        // legs' turn: recenter when idle, follow the step during an active loop
        check(SoldierGait.legTarget(40, 10, true, true, 0.1f, SoldierGait.FORWARD, 1, 1) == 10 && SoldierGait.legTarget(40, 10, false, false, 0, SoldierGait.FORWARD, 0, 0) == 10
                && SoldierGait.legTarget(40, 10, true, true, 0, SoldierGait.FORWARD, 1, 0) == 10
                && Math.abs(SoldierGait.legTarget(40, 10, true, true, 0, SoldierGait.FORWARD, 1, Math.tan(Math.toRadians(20))) - 30) < 1e-3,
                "anim2: the legs' world yaw - the pelvis' lying and standing, the movement's stepping");
        // a body turning on the run: the legs keep the movement's yaw in the world (the pelvis' turn does not carry them)
        float l0 = SoldierGait.legTarget(0, 0, true, true, 0, SoldierGait.FORWARD, 1, Math.tan(Math.toRadians(30)));
        float l20 = SoldierGait.legTarget(0, 20, true, true, 0, SoldierGait.FORWARD, Math.cos(Math.toRadians(10)), Math.sin(Math.toRadians(10)));
        check(Math.abs(l0 - 30) < 1e-3 && Math.abs(l20 - 30) < 1e-3, "anim2: the same movement, the pelvis turned 20: the legs' world yaw stays (" + l0 + ", " + l20 + ")");
        check(SoldierGait.legOffsetOf(100, 0) == (float) SoldierGait.LEG_MAX && SoldierGait.legOffsetOf(-30, 10) == -40 && SoldierGait.legOffsetOf(350, 0) == -10,
                "anim2: the legs' turn from the pelvis, within +-55, wrapped");
        // r8 (battle2): the legs follow the drawn clip's axis - a run drawn while the movement's kind is still the strafe's turns them
        // toward the motion (53 degrees left: -53), not 90 degrees off it (+37)
        check(SoldierRigPlan.legKind(SoldierRigPlan.RUN) == SoldierGait.FORWARD && SoldierRigPlan.legKind(SoldierRigPlan.WALK_LOW) == SoldierGait.FORWARD
                && SoldierRigPlan.legKind(SoldierRigPlan.STRAFE_L) == SoldierGait.STRAFE && SoldierRigPlan.legKind(SoldierRigPlan.STRAFE_R) == SoldierGait.STRAFE
                && SoldierRigPlan.legKind(SoldierRigPlan.STAND) == SoldierGait.FORWARD, "anim2: the legs' kind is the drawn lower clip's");
        double fwd53 = Math.cos(Math.toRadians(53)), left53 = -Math.sin(Math.toRadians(53));
        float runLegs = SoldierGait.legTarget(-82, -82, true, true, 0, SoldierRigPlan.legKind(SoldierRigPlan.RUN), fwd53, left53);
        // r8: a forward clip - the legs take the movement's way or its back, whichever is nearer their own yaw (no jump as the
        // movement passes square to the pelvis): movement 89 / 91 degrees right of the pelvis, legs at -50 -> back (-91 / -89)
        float sq1 = SoldierGait.legTarget(-50, 0, true, true, 0, SoldierGait.FORWARD, Math.cos(Math.toRadians(89)), Math.sin(Math.toRadians(89)));
        float sq2 = SoldierGait.legTarget(-50, 0, true, true, 0, SoldierGait.FORWARD, Math.cos(Math.toRadians(91)), Math.sin(Math.toRadians(91)));
        float fwdNear = SoldierGait.legTarget(60, 0, true, true, 0, SoldierGait.FORWARD, Math.cos(Math.toRadians(91)), Math.sin(Math.toRadians(91)));
        check(Math.abs(sq1 + 91) < 1e-3 && Math.abs(sq2 + 89) < 1e-3 && Math.abs(fwdNear - 91) < 1e-3,
                "anim2: a forward clip's legs - the nearer of the movement's way and its back (" + sq1 + ", " + sq2 + ", " + fwdNear + ")");
        check(Math.abs(runLegs - (-82 - 53)) < 1e-3, "anim2: a run 53 degrees left of the pelvis turns the legs to it (" + runLegs + ")");
        check(SoldierRigPlan.startPhase(SoldierRigPlan.STAND, SoldierRigPlan.RUN, 0.6) == 0 && SoldierRigPlan.startPhase(SoldierRigPlan.NONE, SoldierRigPlan.WALK_LOW, 0.3) == 0
                && Math.abs(SoldierRigPlan.startPhase(SoldierRigPlan.RUN, SoldierRigPlan.STRAFE_L, 0.6) - 0.225) < 1e-9 && SoldierRigPlan.startPhase(SoldierRigPlan.RUN, SoldierRigPlan.STAND, 0.6) == 0.6
                && SoldierRigPlan.startPhase(SoldierRigPlan.RUN, SoldierRigPlan.WALK_LOW, 0.6) == 0.6
                && Math.abs(SoldierRigPlan.startPhase(SoldierRigPlan.STRAFE_L, SoldierRigPlan.STRAFE_R, 0.6) - 0.9125) < 1e-9
                && Math.abs(SoldierRigPlan.startPhase(SoldierRigPlan.STRAFE_R, SoldierRigPlan.STRAFE_L, 0.8) - 0.1125) < 1e-9
                && SoldierRigPlan.startPhase(SoldierRigPlan.RUN, SoldierRigPlan.RUN, 0.6) == 0.6
                && SoldierRigPlan.startPhase(SoldierRigPlan.STRAFE_L, SoldierRigPlan.STRAFE_L, 0.4) == 0.4,   // code review M3: called every frame
                "anim2: a loop from standing starts at phase 0; between loops the phase carries on, shifted (sideways / left-right)");
        // code review S2 / S4: a frame after one the rig did not draw starts afresh; an upper blend's nominal length
        check(!SoldierRig.resumed(10f, 10.5f, 0.5f) && !SoldierRig.resumed(10.5f, 10.5f, 0f) && SoldierRig.resumed(9f, 10.5f, 0.5f)
                && SoldierRig.resumed(Float.NaN, 10.5f, 0.5f), "anim2: the rig resumes afresh after a frame it did not draw");
        check(SoldierRig.upperSpan(SoldierRig.MOUNT, 4) == SoldierRig.MOUNT_END && SoldierRig.upperSpan(SoldierRig.OUT_QUAD, 4) == 4
                && SoldierRig.upperSpan(SoldierRig.OUT_QUAD, 2) == SoldierPeekView.LEAN_IN && SoldierRig.upperSpan(-1, 5) == 5,
                "anim2: an upper blend's nominal length - its curve's or its own");
        // code review M2: the renderer's glue (not compiled here) - the source contract
        String rig = src("campaign/soldier/client/SoldierRigRenderer.java");
        int lastAt = rig.indexOf("System.arraycopy(r.frame, 0, r.last, 0, r.frame.length)");
        check(rig.contains("int peekPose = want == SoldierPose.SIGNAL ? SoldierPose.AIM : want;")
                && rig.contains("SoldierRigPlan.lowerPeek(peekPose,"), "anim2 contract: a hand sign over the peek's aim is the aim (lowerPeek gets AIM)");
        check(rig.contains("if (pv.peek && peekPose == SoldierPose.AIM && !stepping) r.carried = SoldierRigPlan.stanceOf(lowerClip);"),
                "anim2 contract: a peek's settled stand / kneel is the stance carried");
        check(lastAt > 0 && rig.indexOf("SoldierRig.slew(r.last, r.frame") < lastAt && lastAt < rig.indexOf("SoldierRig.extras(")
                && rig.indexOf("SoldierRig.extras(") < rig.indexOf("SoldierRig.turnLegs(r.frame"),
                "anim2 contract: the blend base copied after the slew, before twist / lean / kick / legs");
        int compensate = rig.indexOf("SoldierRig.turnLegs(r.frame");
        check(rig.contains("SoldierBlend.wrap(headYaw - bodyYaw)")
                && rig.indexOf("SoldierFlourish.apply(") < compensate && rig.indexOf("s.action.apply(") < compensate
                && rig.indexOf("s.fieldPose.apply(") < compensate && rig.indexOf("r.inertia.apply(") < compensate
                && compensate < rig.indexOf("SoldierWardrobe.draw("), "anim2: compensate after local layers and inertia");
        check(rig.contains("int legKind = SoldierRigPlan.legKind(lowerClip);") && rig.contains("SoldierGait.advance(r.phase, legKind,")
                && rig.contains("r.flat, legKind, fs[0], fs[1])"), "anim2 contract: the legs' turn and phase by the drawn clip (r8)");
        check(rig.contains("r.lowerFromClip = SoldierRigPlan.liveSource(first, r.lowerFrom != null, r.lowerClip);")
                && rig.contains("SoldierRig.liveRef(r.lowerFrom, r.lowerFromPrev, r.lower, refPrev, wl,"), "anim2 contract: the live source and its reference (r8)");
        check(rig.contains("SoldierRig.resumed(s.rig.drawnAge, age, dt)") && rig.contains("SoldierRigPlan.has(kind, SoldierRigPlan.HIGH_READY)"),
                "anim2 contract: resumed afresh; high ready only for the kinds that have it");
        check(SoldierRigPlan.backTo(SoldierRigPlan.WALK_LOW, SoldierRigPlan.WALK_LOW, 0.7, 0) == 0.7 && SoldierRigPlan.backTo(-1, SoldierRigPlan.WALK_LOW, 0.7, 0) == 0
                && SoldierRigPlan.backTo(SoldierRigPlan.RUN, SoldierRigPlan.WALK_LOW, 0.7, 0.2) == 0.2, "anim2: back to the loop a blend still plays - its phase carries on");
        check(rig.contains("if (r.lowerFrom != null) r.phase = SoldierRigPlan.backTo(r.lowerFromClip,"), "anim2 contract: backTo applied while a blend runs");
        // r8 (card review M2): a one-frame stand between runs is not drawn; a stand wanted a tick is
        check(SoldierRigPlan.settle(SoldierRigPlan.RUN, SoldierRigPlan.STAND, 0.5f) == SoldierRigPlan.RUN && SoldierRigPlan.settle(SoldierRigPlan.RUN, SoldierRigPlan.STAND, 1f) == SoldierRigPlan.STAND
                && SoldierRigPlan.settle(SoldierRigPlan.STRAFE_L, SoldierRigPlan.CROUCH, 0f) == SoldierRigPlan.STRAFE_L && SoldierRigPlan.settle(SoldierRigPlan.STAND, SoldierRigPlan.RUN, 0f) == SoldierRigPlan.RUN
                && SoldierRigPlan.settle(SoldierRigPlan.RUN, SoldierRigPlan.WALK_LOW, 0f) == SoldierRigPlan.WALK_LOW && SoldierRigPlan.settle(SoldierRigPlan.STAND, SoldierRigPlan.CROUCH, 0f) == SoldierRigPlan.CROUCH,
                "anim2: a loop goes to a static clip only once wanted a tick");
        check(rig.contains("lowerClip = SoldierRigPlan.settle(r.lowerClip, lowerClip,") && rig.indexOf("if (first) { r.lowerFrom = null; r.upperFrom = null; }") > 0
                && rig.indexOf("if (first) { r.lowerFrom = null; r.upperFrom = null; }") < rig.indexOf("float wl = "), "anim2 contract: settle drawn; a gap ends the blends before the weights");
        // r8: a loop source not itself in a blend keeps playing under the lower blend; frozen otherwise
        check(SoldierRigPlan.liveSource(false, false, SoldierRigPlan.RUN) == SoldierRigPlan.RUN && SoldierRigPlan.liveSource(false, false, SoldierRigPlan.STRAFE_L) == SoldierRigPlan.STRAFE_L
                && SoldierRigPlan.liveSource(true, false, SoldierRigPlan.RUN) == -1 && SoldierRigPlan.liveSource(false, true, SoldierRigPlan.RUN) == -1
                && SoldierRigPlan.liveSource(false, false, SoldierRigPlan.STAND) == -1 && SoldierRigPlan.liveSource(false, false, SoldierRigPlan.CROUCH) == -1,
                "anim2: the lower blend's source plays on - a loop, not mid-blend, not the first frame");
        // blend length from the turn: 60 -> 4, 90 -> 5, 105 -> 6, huge -> 8; none from nothing
        check(blendFor(60) == 4 && blendFor(90) == 5 && blendFor(105) == 6 && blendFor(175) == 8 && SoldierRig.blendTicks(null, new float[9], new boolean[]{true}, true, new float[3]) == 4,
                "anim2: blendTicks by the largest turn (" + blendFor(60) + " " + blendFor(90) + " " + blendFor(105) + " " + blendFor(175) + ")");
        check(SoldierRig.weight(2, 4) == 0.5f && SoldierRig.weight(3, 6) == 0.5f && SoldierRig.weight(6, 6) == 1 && SoldierRig.weight(0, 6) == 0, "anim2: the blend's smoothstep over T");
        check(SoldierRigPlan.SIGNAL_BLEND_MAX + 5 + 4 + 5 <= SoldierPose.SIGNAL_LEN, "anim2: the sign is held >= 4 ticks after its longest blend");
        // card r8: the slew limit - a blend's node turns at most the target's own turn + 30 a tick; the target alone passes free
        {
            boolean[] up = {true};
            float[] rest = new float[3];
            float[] last = node9(0), out = node9(80), ref = node9(80), refPrev = node9(78);
            float left = SoldierRig.slew(last, out, ref, refPrev, up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            check(Math.abs(out[4] - 32) < 0.05 && Math.abs(left - 48) < 0.1, "anim2: a jump of 80 cut to the target's 2 + 30 (" + out[4] + ", left " + left + ")");
            float[] o2 = node9(40), l2 = node9(0), r2 = node9(40), p2 = node9(0);
            SoldierRig.slew(l2, o2, r2, p2, up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            check(Math.abs(o2[4] - 40) < 1e-3, "anim2: following a target that turns 40 a tick itself is not cut");
            float[] o3 = node9(80), l3 = node9(0);
            SoldierRig.slew(l3, o3, node9(80), node9(80), up, true, rest, 0.5f, SoldierRig.SLEW_LIMIT);
            check(Math.abs(o3[4] - 15) < 0.05, "anim2: half a tick - half the limit (" + o3[4] + ")");
            float[] o4 = node9(80), l4 = node9(0);
            SoldierRig.slew(l4, o4, node9(80), node9(80), new boolean[]{false}, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            check(o4[4] == 80, "anim2: the other layer's nodes untouched");
            // r8: a live source turning 80 a tick at weight 0.5 (target still): the reference is both clips at that weight (40 a tick),
            // so the drawn mix is not cut; against the target alone it would be cut to 30
            float[] nowR = new float[9], prevR = new float[9], o5 = new float[9];
            SoldierRig.liveRef(node9(80), node9(0), node9(0), node9(0), 0.5f, up, true, nowR, prevR);
            SoldierRig.blend(node9(80), node9(0), 0.5f, up, true, o5);
            SoldierRig.slew(node9(0), o5, nowR, prevR, up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            float[] o6 = o5.clone();
            o6[4] = 40;
            SoldierRig.slew(node9(0), o6, node9(0), node9(0), up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            check(Math.abs(nowR[4] - 40) < 1e-3 && Math.abs(prevR[4]) < 1e-3 && Math.abs(o5[4] - 40) < 1e-3 && Math.abs(o6[4] - 30) < 0.05,
                    "anim2: a live source's own turn passes the slew (" + o5[4] + "), the target's alone would cut it (" + o6[4] + ")");
            // a chain: the drawn pose mid-blend, the target running away fast on three axes - every frame within the target's own
            // turn + 30, and the drawn pose catches up (left shrinking)
            float[] lastC = {0, 0, 0, 10, -20, 5, 1, 1, 1};
            float prevLeft = Float.MAX_VALUE;
            boolean within = true, closing = true;
            float[] refP = {0, 0, 0, 60, 40, -30, 1, 1, 1};
            for (int t = 1; t <= 12; t++) {
                float[] refN = {0, 0, 0, 60 + 8 * t, 40 + 5 * t, -30 - 3 * t, 1, 1, 1};
                float[] o = refN.clone();
                float lft = SoldierRig.slew(lastC, o, refN, refP, up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
                within &= SoldierRig.nodeAngle(lastC, o, 0, rest) <= SoldierRig.nodeAngle(refP, refN, 0, rest) + SoldierRig.SLEW_LIMIT + 1e-3;
                closing &= lft <= prevLeft + 1e-3;
                prevLeft = lft;
                lastC = o;
                refP = refN;
            }
            check(within && closing && prevLeft < 0.5f, "anim2: a chained blend chasing a moving target - within the limit each frame, caught up (" + prevLeft + ")");
            // near the gimbal lock (pitch 89): still within the limit (the shortest arc, not the Euler path)
            float[] lg = {0, 0, 0, 0, 89, 0, 1, 1, 1}, og = {0, 0, 0, 170, 89, -150, 1, 1, 1};
            float[] rg = og.clone();
            SoldierRig.slew(lg, og, rg, rg, up, true, rest, 1f, SoldierRig.SLEW_LIMIT);
            check(SoldierRig.nodeAngle(lg, og, 0, rest) <= SoldierRig.SLEW_LIMIT + 1e-3, "anim2: the limit holds near the gimbal lock (" + SoldierRig.nodeAngle(lg, og, 0, rest) + ")");
            check(SoldierRig.approachTwist(-60, 60, 1) == -30 && SoldierRig.approachTwist(-60, 60, 4) == 60 && SoldierRig.approachTwist(10, 20, 0) == 10,
                    "anim2: the twist swings through 0 at 30 a tick (review r8 S3)");
        }
    }

    /** One node's nine values turned deg about Y (scale 1). */
    static float[] node9(float deg) {
        float[] v = new float[9];
        v[4] = deg;
        v[6] = v[7] = v[8] = 1;
        return v;
    }

    static int count() {
        int n = 0;
        for (int k = 0; k < SoldierKind.COUNT; k++) for (int c = 0; c < SoldierRigPlan.NAMES.length; c++) if (SoldierRigPlan.has(k, c)) n++;
        return n;
    }

    /** The carried stance after a run of poses (the renderer's rule: stance(carried, pose, before) at each change). */
    static int stanceRun(int... poses) {
        int carried = poses[0];
        for (int i = 1; i < poses.length; i++) carried = SoldierRigPlan.stance(carried, poses[i], poses[i - 1]);
        return carried;
    }

    /** blendTicks for one node turned deg about Y (rest 0). */
    static int blendFor(float deg) {
        float[] a = new float[9], b = new float[9];
        a[6] = a[7] = a[8] = b[6] = b[7] = b[8] = 1;
        b[4] = deg;
        return SoldierRig.blendTicks(a, b, new boolean[]{true}, true, new float[3]);
    }

    // ---------------- SOLDIER-ANIM: gait, leg IK, layered rig ----------------

    static void anim() {
        // gait: the pelvis frame (yaw 0 faces +z; right hand is -x)
        double[] fs = SoldierGait.local(0, 1, 0);
        check(near(fs[0], 1, 1e-9) && near(fs[1], 0, 1e-9), "anim: moving +z facing yaw 0 is forward");
        fs = SoldierGait.local(-1, 0, 0);
        check(near(fs[0], 0, 1e-9) && near(fs[1], 1, 1e-9), "anim: moving -x facing yaw 0 is to the right");
        fs = SoldierGait.local(1, 0, 90);   // yaw 90 faces -x
        check(near(fs[0], -1, 1e-9) && near(fs[1], 0, 1e-9), "anim: moving +x facing yaw 90 is backwards");
        // kind: folded theta, hysteresis
        int F = SoldierGait.FORWARD, S = SoldierGait.STRAFE;
        check(SoldierGait.kind(F, -1, 0.05) == F, "anim: walking backwards stays the forward kind (theta folded)");
        check(SoldierGait.kind(F, 0.1, 1) == S && SoldierGait.kind(F, -0.1, -1) == S, "anim: a side step is a strafe");
        double t50 = Math.tan(Math.toRadians(50)), t40 = Math.tan(Math.toRadians(40)), t30 = Math.tan(Math.toRadians(30)), t60 = Math.tan(Math.toRadians(60));
        check(SoldierGait.kind(F, 1, t50) == F && SoldierGait.kind(F, 1, t60) == S, "anim: forward -> strafe only above 55 degrees");
        check(SoldierGait.kind(S, 1, t40) == S && SoldierGait.kind(S, 1, t30) == F, "anim: strafe -> forward only below 35 degrees (hysteresis)");
        check(SoldierGait.kind(S, 0, 0) == S && SoldierGait.kind(F, 0, 0) == F, "anim: standing keeps the kind");
        check(SoldierGait.clip(S, 0.2, 0) == SoldierGait.CLIP_STRAFE_R && SoldierGait.clip(S, -0.2, 0) == SoldierGait.CLIP_STRAFE_L && SoldierGait.clip(F, 0.9, 2) == SoldierGait.CLIP_FORWARD, "anim: strafe side by s");
        // phase: signed forward, |s| on a strafe, still when still, wraps
        check(near(SoldierGait.advance(0.2, F, 0.25, 0, 1), 0.45, 1e-9), "anim: forward advances by f / stride");
        check(near(SoldierGait.advance(0.2, F, -0.25, 0, 1), 0.95, 1e-9), "anim: backwards moves the phase back (wraps to 0.95)");
        check(near(SoldierGait.advance(0.2, S, 0.05, -0.3, 1), 0.5, 1e-9), "anim: a strafe advances by |s|");
        check(SoldierGait.advance(0.7, F, 0, 0, 1) == 0.7, "anim: standing freezes the phase");
        check(SoldierGait.advance(0.7, F, 5e-5, 0, 1) == 0.7 && SoldierGait.advance(0.7, F, 0.3, 0, 0) == 0.7, "anim: a jitter under STILL and a zero stride leave the phase");
        check(near(SoldierGait.advance(0.9, F, 0.3, 0, 1), 0.2, 1e-9), "anim: the phase wraps past 1");
        // IK: reachable -> foot on target; knee bends back (knee forward); out of reach -> straight at the target
        double L1 = 0.375, L2 = 0.375;
        double[][] targets = {{0, 0.6}, {0.2, 0.55}, {-0.15, 0.5}, {0.3, 0.3}, {0, 0.1}};
        for (double[] tg : targets) {
            double[] a = SoldierIk.twoBone(L1, L2, tg[0], tg[1]);
            double[] f = SoldierIk.foot(L1, L2, a[0], a[1]);
            check(Math.hypot(f[0] - tg[0], f[1] - tg[1]) <= 0.01 && a[1] <= 0, "anim: IK foot on (" + tg[0] + ", " + tg[1] + "), knee bent back (" + String.format("%.1f %.1f", a[0], a[1]) + ")");
            // knee point is forward of the hip-foot line
            double ka = Math.toRadians(a[0]);
            double kx = L1 * Math.sin(ka), ky = L1 * Math.cos(ka);
            double cross = tg[0] * ky - tg[1] * kx;   // < 0: knee on the forward side of the line from hip to foot
            check(cross < 1e-9, "anim: knee points forward for (" + tg[0] + ", " + tg[1] + ")");
        }
        double[] far = SoldierIk.twoBone(L1, L2, 0.3, 2.0);
        check(far[1] == 0 && near(far[0], Math.toDegrees(Math.atan2(0.3, 2.0)), 1e-9), "anim: out of reach: straight toward the target");
        // rig: layers by mask, twist clamp, kick on spine and chest only
        float[] lower = new float[3 * SoldierRig.STRIDE], upper = new float[3 * SoldierRig.STRIDE], out = new float[3 * SoldierRig.STRIDE];
        for (int k = 0; k < lower.length; k++) { lower[k] = 1; upper[k] = 2; }
        SoldierRig.merge(lower, upper, new boolean[]{false, true, true}, out);
        check(out[0] == 1 && out[8] == 1 && out[9] == 2 && out[26] == 2, "anim: each node from its own layer");
        check(SoldierRig.twist(100, 0) == SoldierRig.TWIST_MAX && SoldierRig.twist(-100, 0) == -SoldierRig.TWIST_MAX && SoldierRig.twist(30, 0) == 30, "anim: twist clamped to +-60");
        check(SoldierRig.twist(170, -170) == -20, "anim: twist takes the short way (wrapped)");
        float[] f9 = new float[4 * SoldierRig.STRIDE];
        SoldierRig.apply(f9, 1, 2, 30, 1);
        check(f9[1 * 9 + 4] == -30 && f9[1 * 9 + 3] == SoldierRig.KICK_SPINE && f9[2 * 9 + 3] == SoldierRig.KICK_TORSO, "anim: spine turns by -twist (model Y), kick tips spine and chest back");
        boolean others = true;
        for (int k = 0; k < f9.length; k++) if (k != 13 && k != 12 && k != 21 && k != 20) others &= f9[k] == 0;
        check(others && f9[2 * 9 + 2] == SoldierRig.KICK_BACK, "anim: nothing else moved by twist / kick (ANIM-P: the chest also back, weapon and arms with it)");
        check(SoldierRig.pelvisTarget(true, 40, 10) == 40 && SoldierRig.pelvisTarget(false, 40, 10) == 10, "anim: pelvis faces the aim while aiming, else the body");
        // layer blend: only this layer's nodes, rotations the short way, w >= 1 / no snapshot -> as it is
        float[] cur = new float[2 * 9], fr = new float[2 * 9], bo = new float[2 * 9];
        cur[3] = 10; fr[3] = 350; cur[0] = 1; fr[0] = 0; cur[9] = 5; fr[9] = -5;
        java.util.Arrays.fill(bo, 99);
        SoldierRig.blend(fr, cur, 0.5f, new boolean[]{false, true}, false, bo);
        check(near(SoldierBlend.wrap(bo[3]), 0, 1e-4) && near(bo[0], 0.5, 1e-6) && bo[9] == 99, "anim: lower blend the short way (350 -> 10 half way = 0), upper node untouched");
        SoldierRig.blend(null, cur, 0.2f, new boolean[]{false, true}, true, bo);
        check(bo[9] == 5 && near(SoldierBlend.wrap(bo[3]), 0, 1e-4), "anim: no snapshot: the clip as it is, only the upper layer written");
        // clip plan
        int P_HOLD = SoldierPose.HOLD, P_WALK = SoldierPose.WALK, P_AIM = SoldierPose.AIM, P_REL = SoldierPose.RELOAD, P_CR = SoldierPose.CROUCH;
        check(SoldierRigPlan.lower(P_WALK, P_HOLD, true, SoldierGait.CLIP_FORWARD) == SoldierRigPlan.RUN && SoldierRigPlan.lower(P_WALK, P_HOLD, false, 0) == SoldierRigPlan.STAND, "anim: walk: run, stopped (settle) stand");
        check(SoldierRigPlan.lower(P_AIM, P_HOLD, true, SoldierGait.CLIP_STRAFE_L) == SoldierRigPlan.STRAFE_L && SoldierRigPlan.lower(P_AIM, P_HOLD, true, SoldierGait.CLIP_FORWARD) == SoldierRigPlan.WALK_LOW, "anim: aiming on the move: strafe or walk low by the gait");
        check(SoldierRigPlan.lower(P_REL, P_CR, false, 0) == SoldierRigPlan.CROUCH && SoldierRigPlan.lower(P_AIM, P_HOLD, false, 0) == SoldierRigPlan.STAND, "anim: still after a crouch: crouched, else standing");
        check(SoldierRigPlan.lower(P_CR, P_HOLD, false, 0) == SoldierRigPlan.CROUCH && SoldierRigPlan.lower(P_HOLD, P_HOLD, false, 0) == SoldierRigPlan.STAND, "anim: crouch / hold");
        // SOLDIER-ANIM2 (card 4.2): this sample-era check ("prone / signal not covered") is superseded - every pose is drawn
        check(SoldierRigPlan.covers(SoldierPose.SIGNAL) && SoldierRigPlan.lower(SoldierPose.PRONE, P_HOLD, false, 0) == SoldierRigPlan.STAND, "anim: prone / signal covered (ANIM2)");
        check(SoldierRigPlan.upper(P_AIM) == SoldierRigPlan.AIM && SoldierRigPlan.upper(P_WALK) == SoldierRigPlan.LOW_READY && SoldierRigPlan.aims(SoldierRigPlan.RELOAD) && !SoldierRigPlan.aims(SoldierRigPlan.LOW_READY), "anim: upper clips");
        check(SoldierRigPlan.model("rifle", SoldierRigPlan.STRAFE_R).equals("soldier_rifle_rigs_strafer") && SoldierRigPlan.loops(SoldierRigPlan.RUN) && !SoldierRigPlan.loops(SoldierRigPlan.CROUCH), "anim: model names match build_soldier_rig.py");
    }

    // ---------------- SOLDIER-ANIM-P: easing, the peek as the client tells it, kneel turns ----------------

    static void animPeek() {
        // curves: end points; quads monotone; the mount rises to its peak by 5 ticks, then down to 1 by 7
        check(SoldierRig.ease(SoldierRig.OUT_QUAD, 0) == 0 && SoldierRig.ease(SoldierRig.OUT_QUAD, 1) == 1 && SoldierRig.ease(SoldierRig.IN_OUT_QUAD, 0) == 0
                && SoldierRig.ease(SoldierRig.IN_OUT_QUAD, 1) == 1 && SoldierRig.ease(SoldierRig.MOUNT, 0) == 0 && SoldierRig.ease(SoldierRig.MOUNT, 7) == 1, "animp: curve end points");
        boolean mono = true;
        float a = 0, b = 0;
        for (int k = 1; k <= 100; k++) {
            float x = k / 100f, oa = SoldierRig.ease(SoldierRig.OUT_QUAD, x), ob = SoldierRig.ease(SoldierRig.IN_OUT_QUAD, x);
            mono &= oa >= a && ob >= b;
            a = oa; b = ob;
        }
        check(mono && SoldierRig.ease(SoldierRig.OUT_QUAD, 0.5f) > 0.5f + 0.2f, "animp: quads monotone; out-quad front-loaded (not linear)");
        float peak = 0, peakT = 0, prev = -1;
        boolean up = true, down = true;
        for (int k = 0; k <= 80; k++) {
            float t = k / 10f, v = SoldierRig.ease(SoldierRig.MOUNT, t);
            if (v > peak) { peak = v; peakT = t; }
            if (t <= SoldierRig.MOUNT_PEAK_T && prev >= 0) up &= v >= prev - 1e-6f;
            if (t > SoldierRig.MOUNT_PEAK_T && t <= SoldierRig.MOUNT_END) down &= v <= prev + 1e-6f;
            prev = v;
        }
        check(up && down && peak >= 1.06f && peak <= 1.10f && Math.abs(peakT - 5) <= 0.5f, "animp: mount curve up to " + peak + " at " + peakT + ", then down to 1");
        // review (foot slip): the legs turn toward the movement so it runs along the clip's axis, within +-55
        check(Math.abs(SoldierGait.legOffset(SoldierGait.FORWARD, 1, 0)) < 1e-6 && Math.abs(SoldierGait.legOffset(SoldierGait.FORWARD, 1, Math.tan(Math.toRadians(30))) - 30) < 1e-3
                && Math.abs(SoldierGait.legOffset(SoldierGait.FORWARD, -1, Math.tan(Math.toRadians(30))) + 30) < 1e-3, "animp: forward legs turn by the movement's angle (backwards mirrored)");
        check(Math.abs(SoldierGait.legOffset(SoldierGait.STRAFE, 0, 1)) < 1e-6 && Math.abs(SoldierGait.legOffset(SoldierGait.STRAFE, 0.5, 1) - (Math.toDegrees(Math.atan2(1, 0.5)) - 90)) < 1e-3
                && Math.abs(SoldierGait.legOffset(SoldierGait.STRAFE, 0.5, -1) - (Math.toDegrees(Math.atan2(-1, 0.5)) + 90)) < 1e-3, "animp: strafing legs turn so the step is square to them");
        check(SoldierGait.legOffset(SoldierGait.FORWARD, 0.1, 1) == (float) SoldierGait.LEG_MAX && SoldierGait.legOffset(SoldierGait.STRAFE, 1, 0.1) == (float) -SoldierGait.LEG_MAX
                && SoldierGait.legOffset(SoldierGait.STRAFE, 0, 0) == 0, "animp: leg turn within +-55; none standing");
        {   // in the turned legs' frame a diagonal slide is a pure side step (the phase then follows the whole step)
            float o = SoldierGait.legOffset(SoldierGait.STRAFE, 0.1, 0.2);
            double[] w = {0, 0};   // world step for (f 0.1, s 0.2) at pelvis yaw 20: right hand (-cos, -sin), facing (-sin, cos)
            double ya = Math.toRadians(20);
            w[0] = 0.1 * -Math.sin(ya) + 0.2 * -Math.cos(ya); w[1] = 0.1 * Math.cos(ya) + 0.2 * -Math.sin(ya);
            double[] fl = SoldierGait.local(w[0], w[1], 20 + o);
            check(Math.abs(fl[0]) < 1e-6 && Math.abs(fl[1] - Math.hypot(0.1, 0.2)) < 1e-6, "animp: turned legs see a pure side step " + fl[0] + " " + fl[1]);
        }
        {   // turnLegs: the pelvis turns, the spine's world rotation (pelvis * spine) is unchanged - lean, twist and kick kept
            float[] fr = new float[3 * 9];
            int pel = 0, spi = 1, leg = 2;
            fr[spi * 9 + 3] = 4; fr[spi * 9 + 4] = -25; fr[spi * 9 + 5] = 12;
            double[][] before = SoldierRig.mul(SoldierRig.rotZ(fr[spi * 9 + 5]), SoldierRig.mul(SoldierRig.rotY(fr[spi * 9 + 4]), SoldierRig.rotX(fr[spi * 9 + 3])));
            SoldierRig.turnLegs(fr, pel, spi, 30);
            double[][] pr = SoldierRig.rotY(fr[pel * 9 + 4]);
            double[][] after = SoldierRig.mul(pr, SoldierRig.mul(SoldierRig.rotZ(fr[spi * 9 + 5]), SoldierRig.mul(SoldierRig.rotY(fr[spi * 9 + 4]), SoldierRig.rotX(fr[spi * 9 + 3]))));
            double err = 0;
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) err = Math.max(err, Math.abs(after[i][j] - before[i][j]));
            check(fr[pel * 9 + 4] == -30 && err < 1e-5 && fr[leg * 9 + 4] == 0, "animp: legs turned, spine kept in place (err " + err + ")");
        }
        for (float sgn : new float[]{1, -1}) {   // A requested 90-degree turn must preserve world aim without entering the singularity.
            float[] fr = new float[2 * 9];
            fr[9 + 3] = 10; fr[9 + 4] = sgn * 65; fr[9 + 5] = 7;
            double[][] before = SoldierRig.mul(SoldierRig.rotZ(fr[9 + 5]), SoldierRig.mul(SoldierRig.rotY(fr[9 + 4]), SoldierRig.rotX(fr[9 + 3])));
            // the pelvis turn that brings Ry to +-90 exactly when Rz = 0: here Rz != 0, so check the whole product only
            SoldierRig.turnLegs(fr, 0, 1, sgn * 25);
            double[][] after = SoldierRig.mul(SoldierRig.rotY(fr[4]), SoldierRig.mul(SoldierRig.rotZ(fr[9 + 5]), SoldierRig.mul(SoldierRig.rotY(fr[9 + 4]), SoldierRig.rotX(fr[9 + 3]))));
            double err = 0;
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) err = Math.max(err, Math.abs(after[i][j] - before[i][j]));
            float[] g = new float[2 * 9];
            g[9 + 3] = 10; g[9 + 4] = sgn * 65;   // With zero roll, the limit is exact.
            double[][] gb = SoldierRig.mul(SoldierRig.rotY(g[9 + 4]), SoldierRig.rotX(g[9 + 3]));
            SoldierRig.turnLegs(g, 0, 1, sgn * 25);
            double[][] ga = SoldierRig.mul(SoldierRig.rotY(g[4]), SoldierRig.mul(SoldierRig.rotZ(g[9 + 5]), SoldierRig.mul(SoldierRig.rotY(g[9 + 4]), SoldierRig.rotX(g[9 + 3]))));
            double gerr = 0;
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) gerr = Math.max(gerr, Math.abs(ga[i][j] - gb[i][j]));
            check(err < 1e-5 && gerr < 1e-5 && Math.abs(g[9 + 4] - sgn * 75) < 1e-3 && Math.abs(fr[9 + 4]) <= 75, "animp: paired turn preserves aim below the gimbal lock (" + err + ", " + gerr + ", y " + g[9 + 4] + ")");
        }
        // blend: w > 1 carries on past the target (the overshoot); w == 1 is the target
        float[] fr = {0, 0, 0, 0, 0, 0, 1, 1, 1}, cur = {0, 0, 0, 10, 0, 0, 1, 1, 1}, out = new float[9];
        SoldierRig.blend(fr, cur, 1.08f, new boolean[]{true}, true, out);
        float[] out1 = new float[9];
        SoldierRig.blend(fr, cur, 1f, new boolean[]{true}, true, out1);
        check(Math.abs(out[3] - 10.8f) < 1e-4 && out1[3] == 10, "animp: blend extrapolates past 1 (overshoot), exact at 1");
        // the peek as the client tells it
        SoldierPeekView v = new SoldierPeekView();
        v.frame(SoldierPose.CROUCH, 0, 0);
        v.frame(SoldierPose.AIM, 10, 0);
        v.frame(SoldierPose.AIM, 11, 0);
        check(!v.peek, "animp: AIM without sideways motion: no peek");
        v.frame(SoldierPose.AIM, 12, 0.2);
        check(v.peek && v.side == 1 && v.count == 1 && v.raisedForIt(), "animp: AIM then a step right within 4 ticks: a peek to the right (raised for it)");
        check(v.lean(12) == 0 && v.lean(15) >= SoldierPeekView.LEAN_MAX - 1e-4 && v.lean(13.5f) > 0.5f * SoldierPeekView.LEAN_MAX, "animp: the lean grows to 12 in 3 ticks (out-quad)");
        v.frame(SoldierPose.AIM, 16, 0);
        check(Math.abs(v.lean(19) - SoldierPeekView.LEAN_AT) < 1e-4, "animp: stopped at the spot: back to 4 degrees");
        v.frame(SoldierPose.CROUCH, 25, -0.3);
        check(!v.peek && Math.abs(v.lean(25) - SoldierPeekView.LEAN_AT) < 1e-4 && v.lean(28) == 0, "animp: the way back: the lean to 0 in 3 ticks");
        v.frame(SoldierPose.AIM, 50, 0);
        v.frame(SoldierPose.AIM, 51, 0.2);
        check(v.peek && v.count == 2, "animp: a second peek to the same side counts 2");
        v.frame(SoldierPose.CROUCH, 60, 0);
        v.frame(SoldierPose.AIM, 80, 0);
        v.frame(SoldierPose.AIM, 81, -0.2);
        check(v.peek && v.side == -1 && v.count == 1, "animp: the other side starts counting again");
        SoldierPeekView g = new SoldierPeekView();
        g.frame(SoldierPose.AIM, 0, 0);
        g.frame(SoldierPose.AIM, 30, 0.2);
        check(!g.peek, "animp: one tick of sideways motion long after the aim began (a knock-back): not a peek");
        g.frame(SoldierPose.AIM, 31, 0.2);
        g.frame(SoldierPose.AIM, 32, 0.2);
        check(g.peek && !g.raisedForIt(), "animp: a sustained step while already aiming (from holding an angle): a peek, no new raise");
        // kneel turns: settled at the spot, the even-numbered peek to a side kneels; moving: the strafe step; not peeking: as before
        check(SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, true, 1) == SoldierRigPlan.STAND
                && SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, true, 2) == SoldierRigPlan.CROUCH
                && SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, true, SoldierGait.CLIP_STRAFE_R, true, 2) == SoldierRigPlan.STRAFE_R
                && SoldierRigPlan.lowerPeek(SoldierPose.AIM, SoldierPose.CROUCH, false, 0, false, 0) == SoldierRigPlan.CROUCH, "animp: stand / kneel take turns at the spot");
        check(SoldierRigPlan.model("rifle", SoldierRigPlan.HIGH_READY).equals("soldier_rifle_rigs_highready"), "animp: the high-ready clip's name matches build_soldier_rig.py");
        check(SoldierRigPlan.lower(SoldierPose.CROUCH, SoldierPose.AIM, true, SoldierGait.CLIP_STRAFE_L) == SoldierRigPlan.STRAFE_L
                && SoldierRigPlan.lower(SoldierPose.CROUCH, SoldierPose.AIM, true, SoldierGait.CLIP_FORWARD) == SoldierRigPlan.WALK_LOW, "animp: a crouched sideways step (the way back) strafes; forward still walks low");
    }
    // ---------------- SOLDIER-ANIM-P: the peek tempo (riflemen) ----------------

    /** A brain of this kind that saw a target one step ago (its lost counter small), then lost it. */
    static SoldierBrain sawJustNow(int kind, SoldierSense sn, Random rng) {
        SoldierBrain b = new SoldierBrain(kind);
        sn.target = true; sn.seen = true;
        b.step(sn, rng);
        sn.target = false; sn.seen = false;
        return b;
    }

    /** From the step that entered PEEK (t = 0): the target shows at tick k (settled at the spot); the tick of the first round, -1 if none by 40. */
    static int firstShot(SoldierBrain b, SoldierSense sn, Random rng, int k) {
        for (int t = 1; t <= 40; t++) {
            sn.target = t >= k; sn.seen = sn.target;
            sn.atPeek = true; sn.peekReady = true;
            b.step(sn, rng);
            if (b.fire) return t;
        }
        return -1;
    }

    /** A rifleman brought into its cycle's WAIT (a peek with nothing seen, back home). */
    static SoldierBrain inWait(SoldierSense sn, Random rng) {
        SoldierBrain b = sawJustNow(SoldierKind.RIFLE, sn, rng);
        b.state = SoldierBrain.COVER;
        sn.peek = SoldierDuel.SHOULDER;
        b.step(sn, rng);   // -> PEEK
        sn.atPeek = true;
        for (int t = 0; t < 30 && b.state == SoldierBrain.PEEK; t++) b.step(sn, rng);
        sn.atPeek = false; sn.atOrigin = true;
        b.step(sn, rng);   // RETURN home -> WAIT
        return b;
    }

    static void peekTempo() {
        Random rng = new Random(47);
        // integration 11-18: no hand sign while peeking or coming back (the call-out still sounds); elsewhere as before
        check(SoldierBrain.shownPose(SoldierPose.AIM, SoldierBrain.PEEK, true) == SoldierPose.AIM && SoldierBrain.shownPose(SoldierPose.CROUCH, SoldierBrain.RETURN, true) == SoldierPose.CROUCH
                && SoldierBrain.shownPose(SoldierPose.AIM, SoldierBrain.RETURN, true) == SoldierPose.AIM, "peek: no SIGNAL pose in PEEK / RETURN");
        check(SoldierBrain.shownPose(SoldierPose.AIM, SoldierBrain.ENGAGE, true) == SoldierPose.SIGNAL && SoldierBrain.shownPose(SoldierPose.AIM, SoldierBrain.ENGAGE, false) == SoldierPose.AIM
                && SoldierBrain.shownPose(SoldierPose.CROUCH, SoldierBrain.COVER, true) == SoldierPose.CROUCH, "peek: SIGNAL over AIM elsewhere as before");
        {   // full review: the peek's first round starts the peek's own burst - one round left over from an earlier fight does
            // not end the burst after one round (and its pause would outlast the peek)
            SoldierSense c = new SoldierSense();
            c.stoppedTicks = 10;
            SoldierBrain cb = sawJustNow(SoldierKind.RIFLE, c, rng);
            cb.state = SoldierBrain.COVER;
            c.peek = SoldierDuel.SHOULDER;
            cb.step(c, rng);
            cb.gun.burstLeft = 1;
            int first = firstShot(cb, c, rng, 1), rounds = first >= 0 ? 1 : 0;
            for (int t = 0; t < 8 && cb.state == SoldierBrain.PEEK; t++) { cb.step(c, rng); if (cb.fire) rounds++; }
            check(first >= 0 && rounds >= SoldierDuel.PEEK_BURST[0], "peek: a burst left over does not cut the peek's burst (" + rounds + " rounds)");
        }
        int bound2 = Math.max(SoldierDuel.MOUNT, 2 + SoldierDuel.REACT_PREAIM) + 1, bound6 = Math.max(SoldierDuel.MOUNT, 6 + SoldierDuel.REACT_PREAIM) + 1;
        // 1 three ways into a peek, the target at k: the first round by max(MOUNT, k + REACT_PREAIM) + 1
        for (int k : new int[]{2, 6}) {
            int bound = k == 2 ? bound2 : bound6;
            SoldierSense a = new SoldierSense();
            a.goal = true; a.atGoal = true; a.watchPeek = true; a.stoppedTicks = 10;
            SoldierBrain ab = new SoldierBrain(SoldierKind.RIFLE);
            ab.step(a, rng);
            a.watchPeek = false;
            check(ab.state == SoldierBrain.PEEK, "peek: a watch look from HOLD");
            int f1 = firstShot(ab, a, rng, k);
            check(f1 >= 0 && f1 <= bound, "peek: HOLD-watch -> PEEK, target at " + k + ": first round " + f1 + " <= " + bound);
            SoldierSense c = new SoldierSense();
            c.stoppedTicks = 10;
            SoldierBrain cb = sawJustNow(SoldierKind.RIFLE, c, rng);
            cb.state = SoldierBrain.COVER;
            c.peek = SoldierDuel.SHOULDER;
            cb.step(c, rng);
            check(cb.state == SoldierBrain.PEEK, "peek: COVER at the spot -> PEEK");
            int f2 = firstShot(cb, c, rng, k);
            check(f2 >= 0 && f2 <= bound, "peek: COVER -> PEEK, target at " + k + ": first round " + f2 + " <= " + bound);
            SoldierSense w = new SoldierSense();
            w.stoppedTicks = 10;
            SoldierBrain wb = inWait(w, rng);
            check(wb.state == SoldierBrain.WAIT, "peek: home -> WAIT (not ANGLE)");
            w.atOrigin = true;
            for (int t = 0; t < 45 && wb.state == SoldierBrain.WAIT; t++) wb.step(w, rng);
            check(wb.state == SoldierBrain.PEEK, "peek: WAIT -> PEEK");
            int f3 = firstShot(wb, w, rng, k);
            check(f3 >= 0 && f3 <= bound, "peek: WAIT -> PEEK, target at " + k + ": first round " + f3 + " <= " + bound);
        }
        // control: the MG (unchanged) seeing a target from a peek turns to ENGAGE and needs the full raise
        SoldierSense m = new SoldierSense();
        m.stoppedTicks = 10;
        SoldierBrain mb = sawJustNow(SoldierKind.LMG, m, rng);
        mb.state = SoldierBrain.COVER;
        m.peek = SoldierDuel.SHOULDER;
        mb.step(m, rng);
        int mRaised = mb.gun.raised;
        int fm = firstShot(mb, m, rng, 2);
        check(mb.state == SoldierBrain.ENGAGE && mRaised < SoldierKind.RAISE - SoldierDuel.MOUNT && (fm < 0 || fm >= 20), "peek: the MG unchanged (ENGAGE, no pre-raise, first round " + fm + ")");
        SoldierSense sn2 = new SoldierSense();
        SoldierBrain sb = sawJustNow(SoldierKind.SNIPER, sn2, rng);
        sb.state = SoldierBrain.COVER;
        sn2.peek = SoldierDuel.SHOULDER;
        sb.step(sn2, rng);
        check(sb.state == SoldierBrain.PEEK && sb.gun.raised < SoldierKind.RAISE - SoldierDuel.MOUNT, "peek: the marksman unchanged (no pre-raise)");
        // 2 burst then back; seen then lost then back; never seen: not back early; PEEK_MAX
        SoldierSense bs = new SoldierSense();
        bs.stoppedTicks = 10;
        SoldierBrain bb = inWait(bs, rng);
        bs.atOrigin = true;
        for (int t = 0; t < 45 && bb.state == SoldierBrain.WAIT; t++) bb.step(bs, rng);
        bs.atOrigin = false;
        int shots = 0, t2 = 0;
        for (; t2 < 30 && (bb.state == SoldierBrain.PEEK || t2 == 0); t2++) {
            bs.target = true; bs.seen = true; bs.atPeek = true; bs.peekReady = true;
            bb.step(bs, rng);
            if (bb.fire) shots++;
        }
        check(bb.state == SoldierBrain.RETURN && shots >= 2 && shots <= 3, "peek: a burst of 2-3 (" + shots + ") then back");
        SoldierSense ls = new SoldierSense();
        SoldierBrain lb = inWait(ls, rng);
        ls.atOrigin = true;
        for (int t = 0; t < 45 && lb.state == SoldierBrain.WAIT; t++) lb.step(ls, rng);
        ls.atOrigin = false; ls.atPeek = false;
        ls.target = true; ls.seen = true; ls.shotRay = () -> false;
        lb.step(ls, rng);
        ls.target = false; ls.seen = false;
        int back = -1;
        for (int t = 1; t <= 10 && back < 0; t++) { lb.step(ls, rng); if (lb.state == SoldierBrain.RETURN) back = t; }
        check(back == SoldierDuel.PEEK_LOST, "peek: seen, then 4 ticks unseen: back (" + back + ")");
        SoldierSense ns = new SoldierSense();
        SoldierBrain nb = inWait(ns, rng);
        ns.atOrigin = true;
        for (int t = 0; t < 45 && nb.state == SoldierBrain.WAIT; t++) nb.step(ns, rng);
        ns.atOrigin = false; ns.atPeek = false;
        int nback = -1;
        for (int t = 1; t <= 40 && nback < 0; t++) { nb.step(ns, rng); if (nb.state == SoldierBrain.RETURN) nback = t; }
        check(nback >= SoldierDuel.PEEK_MAX_SHOULDER - 1 && nback <= SoldierDuel.PEEK_MAX_SHOULDER + 1, "peek: never seen, not at the spot: back at PEEK_MAX only (" + nback + ")");
        // 3 hits: a new one in the peek -> back (not cover); an old one remembered does not cut the peek short
        SoldierSense hs = new SoldierSense();
        hs.stoppedTicks = 10;
        SoldierBrain hb = inWait(hs, rng);
        hs.atOrigin = true;
        for (int t = 0; t < 45 && hb.state == SoldierBrain.WAIT; t++) hb.step(hs, rng);
        hs.atOrigin = false; hs.target = true; hs.seen = true; hs.atPeek = true; hs.peekReady = true; hs.shotRay = () -> false;
        hb.step(hs, rng);
        hs.newHit = true; hs.hurt = true; hs.coverNear = true;
        hb.step(hs, rng);
        hs.newHit = false;
        hb.step(hs, rng);
        check(hb.state == SoldierBrain.RETURN, "peek: hit while peeking: back home, not a cover run (" + hb.stateName() + ")");
        SoldierSense os = new SoldierSense();
        os.stoppedTicks = 10;
        SoldierBrain ob = inWait(os, rng);
        os.atOrigin = true; os.hurt = true;
        for (int t = 0; t < 70 && ob.state == SoldierBrain.WAIT; t++) ob.step(os, rng);
        os.hurt = false;
        for (int t = 0; t < 45 && ob.state == SoldierBrain.WAIT; t++) ob.step(os, rng);
        check(ob.state == SoldierBrain.PEEK || ob.state != SoldierBrain.WAIT, "peek: a remembered hit: the wait ends by WAIT_MAX");
        // 4 empty magazine: back, reload at home, then waiting again; a friendly in the line: back
        SoldierSense es = new SoldierSense();
        es.stoppedTicks = 10;
        SoldierBrain eb = inWait(es, rng);
        es.atOrigin = true;
        for (int t = 0; t < 45 && eb.state == SoldierBrain.WAIT; t++) eb.step(es, rng);
        es.atOrigin = false;
        eb.gun.rounds = 1;
        boolean sawReturn = false, reloadOut = false, waitAfter = false;
        for (int t = 0; t < 200; t++) {
            es.target = eb.state == SoldierBrain.PEEK; es.seen = es.target; es.atPeek = true; es.peekReady = true;
            es.atOrigin = eb.state == SoldierBrain.RETURN && sawReturn;
            eb.step(es, rng);
            if (eb.state == SoldierBrain.RETURN) sawReturn = true;
            if (eb.state == SoldierBrain.RELOAD && !sawReturn) reloadOut = true;
            if (eb.state == SoldierBrain.WAIT && sawReturn && !eb.gun.reloading()) { waitAfter = true; break; }
        }
        check(sawReturn && !reloadOut && waitAfter, "peek: empty while peeking: back first, the reload at home, then waiting");
        SoldierSense fs = new SoldierSense();
        fs.stoppedTicks = 10;
        SoldierBrain fb = inWait(fs, rng);
        fs.atOrigin = true;
        for (int t = 0; t < 45 && fb.state == SoldierBrain.WAIT; t++) fb.step(fs, rng);
        fs.atOrigin = false; fs.target = true; fs.seen = true; fs.friendlyInLine = true;
        fb.step(fs, rng);
        fb.step(fs, rng);
        check(fb.state == SoldierBrain.RETURN, "peek: a friendly in the line: back, no waiting about");
        // 5 waits: home -> WAIT, 20-40 both sides, 30-40 one side; a target seen while waiting ends the cycle, weapon nearly up
        int lo = 99, hi = -1, lo1 = 99;
        for (int r = 0; r < 30; r++) {
            Random rr = new Random(500 + r);
            SoldierSense ws = new SoldierSense();
            ws.oneSide = r % 2 == 1;
            SoldierBrain wb = inWait(ws, rr);
            ws.atOrigin = true;
            int n = 0;
            while (wb.state == SoldierBrain.WAIT && n < 80) { wb.step(ws, rr); n++; }
            if (ws.oneSide) lo1 = Math.min(lo1, n); else { lo = Math.min(lo, n); hi = Math.max(hi, n); }
            hi = Math.max(hi, n);
        }
        check(lo >= 20 && hi <= 41 && lo1 >= 30, "peek: waits " + lo + ".." + hi + " (one side from " + lo1 + ")");
        SoldierSense tw = new SoldierSense();
        SoldierBrain tb = inWait(tw, rng);
        tw.target = true; tw.seen = true;
        tb.step(tw, rng);
        check(tb.state != SoldierBrain.WAIT && tb.state != SoldierBrain.PEEK && tb.gun.raised >= SoldierKind.RAISE - SoldierDuel.MOUNT, "peek: a target seen while waiting ends the cycle (" + tb.stateName() + "), weapon nearly up");
        SoldierSense hw = new SoldierSense();
        hw.stoppedTicks = 10;
        SoldierBrain hwb = inWait(hw, rng);
        hw.atOrigin = true;
        for (int t = 0; t < 45 && hwb.state == SoldierBrain.WAIT; t++) hwb.step(hw, rng);
        hw.atOrigin = false; hw.target = true; hw.seen = true; hw.atPeek = true; hw.peekReady = true; hw.shotRay = () -> false;
        hwb.step(hw, rng);
        hw.newHit = true;
        hwb.step(hw, rng);
        hw.newHit = false; hw.target = false; hw.seen = false;
        // full review: the hit is taken in after this tick's choice - the peek turns back on the next tick; step on to WAIT
        for (int t = 0; t < 20 && hwb.state != SoldierBrain.WAIT; t++) { if (hwb.state == SoldierBrain.RETURN) { hw.atPeek = false; hw.atOrigin = true; } hwb.step(hw, rng); }
        check(hwb.state == SoldierBrain.WAIT, "peek: hit this round: back home and waiting (" + hwb.stateName() + ")");
        hw.target = true; hw.seen = true;
        hwb.step(hw, rng);
        check(hwb.state != SoldierBrain.WAIT, "peek: hit this round and a target seen while waiting: out of the cycle (" + hwb.stateName() + ")");
        SoldierSense nh = new SoldierSense();
        SoldierBrain nhb = inWait(nh, rng);
        nh.newHit = true;
        nhb.step(nh, rng);
        check(nhb.state != SoldierBrain.WAIT && nhb.state != SoldierBrain.PEEK, "peek: a new hit while waiting (shooter unseen): out of the cycle (" + nhb.stateName() + ")");
        // review M5: an old hit remembered, a target seen in the peek, no new hit: it stays out and fires its burst
        SoldierSense oh = new SoldierSense();
        oh.stoppedTicks = 10;
        SoldierBrain ohb = inWait(oh, rng);
        oh.atOrigin = true;
        for (int t = 0; t < 45 && ohb.state == SoldierBrain.WAIT; t++) ohb.step(oh, rng);
        oh.atOrigin = false; oh.hurt = true;
        int ohShot = firstShot(ohb, oh, rng, 2);
        check(ohShot >= 0 && ohShot <= bound2, "peek: an old hit remembered does not cut a peek short - it fires (" + ohShot + ")");
        // review M5: a hit remembered all along: the wait ends by WAIT_MAX (60)
        SoldierSense hm = new SoldierSense();
        SoldierBrain hmb = inWait(hm, rng);
        hm.atOrigin = true; hm.hurt = true;
        int inWait = 0;
        while (hmb.state == SoldierBrain.WAIT && inWait < 100) { hmb.step(hm, rng); inWait++; }
        check(inWait >= SoldierDuel.WAIT_MAX - 1 && inWait <= SoldierDuel.WAIT_MAX + 1, "peek: a remembered hit waits on, at most WAIT_MAX (" + inWait + ")");
        // review M2: the squad falls back - out of the cycle (no peek from the wait), a peek comes home first
        SoldierSense fq = new SoldierSense();
        SoldierBrain fqb = inWait(fq, rng);
        fq.fallback = true; fq.retreating = true; fq.goal = true;
        fqb.step(fq, rng);
        check(fqb.state != SoldierBrain.WAIT && fqb.state != SoldierBrain.PEEK, "peek: falling back ends the cycle (" + fqb.stateName() + ")");
        SoldierSense fp = new SoldierSense();
        SoldierBrain fpb = inWait(fp, rng);
        fp.atOrigin = true;
        for (int t = 0; t < 45 && fpb.state == SoldierBrain.WAIT; t++) fpb.step(fp, rng);
        fp.atOrigin = false; fp.fallback = true; fp.retreating = true;
        fpb.step(fp, rng);
        check(fpb.state == SoldierBrain.RETURN, "peek: falling back while peeking: home first (" + fpb.stateName() + ")");
        // review r2 N1: home reached -> out of the cycle (the fall-back walk); never home (a mate on the cell, no path) -> out by COVER_RUN
        fp.atOrigin = true;
        fpb.step(fp, rng);
        check(fpb.state != SoldierBrain.RETURN && fpb.state != SoldierBrain.WAIT && fpb.state != SoldierBrain.PEEK, "peek: falling back, home reached: the fall-back runs (" + fpb.stateName() + ")");
        SoldierSense fn = new SoldierSense();
        SoldierBrain fnb = inWait(fn, rng);
        fn.atOrigin = true;
        for (int t = 0; t < 45 && fnb.state == SoldierBrain.WAIT; t++) fnb.step(fn, rng);
        fn.atOrigin = false; fn.fallback = true; fn.retreating = true; fn.goal = true;
        int fnT = 0;
        while (fnb.state != SoldierBrain.PEEK && fnb.state == SoldierBrain.RETURN || fnT == 0) { fnb.step(fn, rng); fnT++; if (fnT > 200) break; }
        check(fnT >= SoldierBrain.COVER_RUN - 1 && fnT <= SoldierBrain.COVER_RUN + 2 && fnb.state != SoldierBrain.RETURN, "peek: falling back, never home: out of RETURN by COVER_RUN (" + fnT + ", " + fnb.stateName() + ")");
        // review M4: both lean-out cells taken by mates - it waits (up to WAIT_MAX), not out of the cycle
        SoldierSense bl = new SoldierSense();
        SoldierBrain blb = inWait(bl, rng);
        bl.atOrigin = true; bl.peek = SoldierDuel.NONE; bl.peekBlocked = true;
        int blWait = 0;
        while (blb.state == SoldierBrain.WAIT && blWait < 100) { blb.step(bl, rng); blWait++; }
        check(blWait >= SoldierDuel.WAIT_MAX - 1 && blWait <= SoldierDuel.WAIT_MAX + 1, "peek: both lean-out cells taken: waits for the next round (" + blWait + ")");
        // review S4: three peeks seeing the target and unable to fire: the cycle ends
        SoldierSense dr = new SoldierSense();
        dr.stoppedTicks = 10;
        SoldierBrain drb = inWait(dr, rng);
        dr.shotRay = () -> false;
        boolean ended = false;
        for (int t = 0; t < 600 && !ended; t++) {
            dr.atOrigin = drb.state == SoldierBrain.RETURN || drb.state == SoldierBrain.WAIT;
            dr.target = drb.state == SoldierBrain.PEEK; dr.seen = dr.target; dr.atPeek = true; dr.peekReady = true;
            drb.step(dr, rng);
            ended = drb.state != SoldierBrain.PEEK && drb.state != SoldierBrain.RETURN && drb.state != SoldierBrain.WAIT && t > 5;
        }
        check(ended, "peek: three dry peeks (no shot ray) end the cycle (" + drb.stateName() + ")");
        String gl = code(src("campaign/soldier/SoldierMoveControl.java"));
        check(gl.contains("if (Math.hypot(mob.getX() - x, mob.getZ() - z) <= SoldierSlide.ARRIVE) { if (sliding) stopSlide(); return; }")
                && gl.contains("if (lastStep > 0) mob.hasImpulse = true;"), "peek: contract: no slide re-armed at the spot; the impulse only while it moves");
        String gg = code(src("campaign/soldier/SoldierBrainGoal.java"));
        check(gg.contains("boolean walking = sense.moving || brain.tempo && slideActive();") && gg.contains("m.sliding() && m.lastStep() > 0"), "peek: contract: 'walking' only for a slide that moved the soldier (spread unchanged at the spot)");
        // 6 the gun's burst and pause do not carry into the next peek: a real burst from a peek (the gun's own burst 3-5 leaves rounds,
        // its pause 20-40 starts), home, the shortest wait, the next peek - its first round in time and a second one after it
        boolean allOk = true;
        String why = "";
        for (int r = 0; r < 10; r++) {
            Random rr = new Random(700 + r);
            SoldierSense cs = new SoldierSense();
            cs.stoppedTicks = 10;
            SoldierBrain cb2 = inWait(cs, rr);
            cs.atOrigin = true;
            for (int n = 0; n < 45 && cb2.state == SoldierBrain.WAIT; n++) cb2.step(cs, rr);
            cs.atOrigin = false;
            int f0 = firstShot(cb2, cs, rr, 1);
            for (int n = 0; n < 20 && cb2.state == SoldierBrain.PEEK; n++) cb2.step(cs, rr);
            cs.target = false; cs.seen = false; cs.atOrigin = true;
            for (int n = 0; n < 10 && cb2.state == SoldierBrain.RETURN; n++) cb2.step(cs, rr);
            for (int n = 0; n < 45 && cb2.state == SoldierBrain.WAIT; n++) cb2.step(cs, rr);
            cs.atOrigin = false;
            int f = firstShot(cb2, cs, rr, 2);
            int more = 0;
            for (int t = 0; t < 8; t++) { cs.target = true; cs.seen = true; cb2.step(cs, rr); if (cb2.fire) more++; }
            boolean ok = f0 >= 0 && f >= 0 && f <= bound2 && more >= 1;
            if (!ok) why += " seed " + r + ": " + f0 + "/" + f + "/" + more;
            allOk &= ok;
        }
        check(allOk, "peek: after a real burst and the shortest wait: the next peek's first round in time, a 2nd round follows" + why);
        // 7 sides: the other one when both are open; next(): a wide swing only to an open run, else a shoulder peek
        check(SoldierDuel.pickSide(1, true, true) == -1 && SoldierDuel.pickSide(-1, true, true) == 1 && SoldierDuel.pickSide(1, true, false) == -1
                && SoldierDuel.pickSide(-1, false, true) == 1 && SoldierDuel.pickSide(1, false, false) == 0, "peek: pickSide alternates over two open sides");
        int same = 0, last = 1;
        for (int k = 0; k < 10; k++) { int sd = SoldierDuel.next(true, false, false, SoldierDuel.NONE, last, true, true, false, false, 0.1)[1]; if (sd == last) same++; last = sd; }
        check(same == 0, "peek: consecutive shoulder peeks with both sides open never repeat a side (" + same + ")");
        int[] wOne = SoldierDuel.next(true, true, false, SoldierDuel.NONE, -1, true, true, false, true, 0.1);
        int[] wNone = SoldierDuel.next(true, true, false, SoldierDuel.NONE, -1, true, true, false, false, 0.1);
        check(wOne[0] == SoldierDuel.WIDE && wOne[1] == 1 && wNone[0] == SoldierDuel.SHOULDER, "peek: a wide swing only to an open run; none open: a shoulder peek");
        // 8 the slide: decelerates onto the point, never past it; a straight run through a wall is not passable
        double x = 0;
        int steps = 0;
        boolean over = false;
        while (steps < 10) { double[] st = SoldierSlide.step(x, 0, 1, 0, SoldierSlide.PEEK_SPEED); x += st[0]; steps++; over |= x > 1 + 1e-9; if (st[2] > 0) break; }
        check(steps == 4 && !over && Math.abs(x - 1) < 1e-9, "peek: slide 1 block at 0.25: 4 steps, onto the point (" + steps + ", " + x + ")");
        double[] r3 = SoldierSlide.step(0, 0, 1, 0, SoldierSlide.RETURN_SPEED);
        check(Math.abs(r3[0] - SoldierSlide.RETURN_SPEED) < 1e-12 && SoldierSlide.step(0.9, 0, 1, 0, SoldierSlide.RETURN_SPEED)[0] < 0.1 + 1e-9, "peek: the last step is what is left");
        SoldierGround wallG = grid(wall2(new int[][]{{2, 0}}));
        check(SoldierSlide.passable(grid(Set.of()), 1, 0.5, 0.5, 4.5, 0.5) && !SoldierSlide.passable(wallG, 1, 0.5, 0.5, 4.5, 0.5) && !SoldierSlide.passable(grid(Set.of()), 1, 0.5, 0.5, 6.5, 0.5),
                "peek: a straight run: open passes, a wall or over 4.5 blocks does not");
        // 9 goal contracts: the next peek computed while not peeking (so while waiting); home: a look at once
        String g = code(src("campaign/soldier/SoldierBrainGoal.java"));
        check(g.contains("if (brain.tempo) { nextPeek(l, now, squad, trade, holding, watchAt); return; }") && g.contains("int[] nx = SoldierDuel.next("),
                "peek: contract: duel computes the next peek by SoldierDuel.next whenever not peeking");
        String home = g.substring(g.indexOf("if (brain.state == SoldierBrain.WAIT && lastState != SoldierBrain.WAIT) {"));
        check(home.substring(0, home.indexOf('}')).contains("nextLook = now;") && home.substring(0, home.indexOf('}')).contains("aim = null;"), "peek: contract: home - a look at once, the old target dropped");
        check(g.contains("mc.slideTo(to.x, to.z, go == SoldierBrain.GO_PEEK ? SoldierSlide.PEEK_SPEED : SoldierSlide.RETURN_SPEED);"), "peek: contract: peeks slide");
    }
}
