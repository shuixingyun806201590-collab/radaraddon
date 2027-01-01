import com.yourname.radaraddon.campaign.soldier.*;
import java.util.Random;

public class UrbanChecks {
    static int checks;
    static void expect(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
        checks++;
    }
    public static void main(String[] args) {
        double diag = Math.sqrt(.5);
        expect(SoldierYield.blocksDrive(6,0,6,diag,diag,20),"person in diagonal corridor");
        expect(!SoldierYield.blocksDrive(7,0,0,diag,diag,20),"outside diagonal corridor");
        expect(!SoldierYield.blocksDrive(-1,0,0,1,0,20),"person behind");
        expect(!SoldierYield.blocksDrive(10,0,0,1,0,4),"beyond stop");
        expect(!SoldierYield.blocksDrive(2,4,0,1,0,20),"separate floor");
        expect(SoldierYield.blocksDrive(2,0,2.6,1,0,20),"lane edge");
        double take = FriendRules.objectiveCost(180,false,false,false,false,false);
        expect(take < FriendRules.objectiveCost(0,true,false,false,false,true),"single squad advances");
        expect(take > FriendRules.objectiveCost(200,true,true,false,false,false),"contested post");
        expect(FriendRules.objectiveCost(150,true,false,true,false,false)
                < FriendRules.objectiveCost(5,false,false,true,false,true),"second squad holds");
        expect(take < FriendRules.objectiveCost(1,false,false,false,true,true),"split squads");
        expect(take > FriendRules.objectiveCost(195,false,false,false,false,true),"stable assignment");
        expect(Double.isInfinite(FriendRules.objectiveCost(257,false,false,false,false,true)),"local area only");
        SiegeStrength wave = new SiegeStrength();
        for (int i=0;i<15;i++) {
            expect(wave.due(i,i)==Math.min(5,15-i),"initial cohort");
            wave.joined();
        }
        expect(wave.due(1199,10)==0,"no early refill");
        expect(wave.due(1200,10)==5,"replace five missing");
        for (int i=0;i<5;i++) wave.joined();
        expect(wave.due(1201,12)==0,"new losses wait for next wave");
        expect(wave.due(2400,15)==0,"complete cohort has no refill");
        expect(SiegeStrength.enemyLimit(0,16)==15 && SiegeStrength.enemyLimit(1,15)==15,"opening");
        expect(SiegeStrength.enemyLimit(2,14)==30 && SiegeStrength.enemyLimit(8,8)==120,"growth to parity");
        expect(SiegeStrength.enemyLimit(13,3)==45 && SiegeStrength.enemyLimit(15,1)==15,"last defender");
        expect(SiegeStrength.enemyLimit(4,1)==15 && SiegeStrength.INTERVAL==1200,"one remaining sector");
        expect(SiegeStrength.enemyLimit(16,0)==0,"no opponents");
        expect(3*SiegeStrength.POST+FriendRules.PER_OWNER==60,"three posts plus direct force");
        expect(SoldierRoster.spawnOrder(0,new boolean[4][4],new int[]{-1,-1,-1,-1},
                new boolean[]{true,false,false,true},new double[4],new double[4]).equals(java.util.List.of(3)),"blocked and destination excluded");
        SoldierClaims c = new SoldierClaims();
        c.claim(.5,64,.5,1,1);
        expect(!c.free(.5,65,.5,2,3), "same stair landing conflicts");
        expect(c.free(.5,67,.5,2,3), "independent upper floor");
        c.refresh(1,.5,67,.5,150);
        expect(c.free(.5,64,.5,2,202), "wrong level never renews");
        SoldierRelay r = new SoldierRelay();
        expect(!r.mayStart(1,false,false,50), "no movement before ready");
        r.report(0,51,true);
        expect(r.mayStart(1,false,false,51), "cover ready");
        r.moving(1,false,51);
        expect(r.supporting(0,51), "cover role");
        for (int i=52;i<104;i++) {
            r.moving(1,false,i);
            r.report(0,i,true);
            expect(!r.mayStart(0,false,false,i),"clock cannot swap while moving");
        }
        r.finish(1,true);
        expect(!r.mayStart(0,false,false,104),"arrival without readiness");
        for (int i=105;i<115;i++) r.report(1,i,true);
        expect(r.handoffs()==1 && r.mayStart(0,true,false,114), "MG follows a confirmed handoff");
        r.report(1,114,false);
        expect(!r.mayStart(0,true,false,114),"reload blocks next move");
        r.report(1,115,true);
        r.moving(0,false,115);
        r.remove(0);
        expect(!r.supporting(1,116) && r.failures()==1 && r.handoffs()==1, "loss releases wait without credit");
        SoldierRelay fallback = new SoldierRelay();
        fallback.report(1,1,true);
        expect(!fallback.mayStart(0,true,false,1) && fallback.mayStart(0,true,true,1),"MG may withdraw first");
        fallback.moving(0,true,1);
        fallback.finish(0,false);
        expect(!fallback.supporting(1,2) && fallback.handoffs()==0,"failed path does not report arrival");
        SoldierBrain b = new SoldierBrain(SoldierKind.RIFLE);
        SoldierSense s = new SoldierSense();
        Random rng = new Random(11);
        s.target = s.seen = s.coverNear = s.sprint = s.proactive = true;
        s.targetDist = 24;
        b.step(s,rng);
        expect(b.state==SoldierBrain.ENGAGE && !b.fire,"face the visible threat before seeking cover");
        for(int i=1;i<18 && b.state==SoldierBrain.ENGAGE;i++)b.step(s,rng);
        expect(b.gun.fired==2 && b.go==SoldierBrain.GO_COVER && b.pose==SoldierPose.RUSH && !b.fire,"short reply before cover");
        s.target = s.seen = s.proactive = false;
        s.committedCover = s.floorMove = true;
        for(int i=0;i<90;i++) expect(b.step(s,rng).state==SoldierBrain.COVER,"retain upstairs path");
        s.arrived = s.posted = true;
        expect(b.step(s,rng).state==SoldierBrain.ANGLE && !b.fire,"post on actual floor");
        s = new SoldierSense();
        s.target = s.relayMove = true;
        s.mayMove = false;
        for(int i=0;i<48;i++) b.step(s,rng);
        s.tacticPoint = s.mayMove = true;
        expect(b.step(s,rng).state==SoldierBrain.ADVANCE,"accepted bound");
        s.target = s.mayMove = false;
        expect(b.step(s,rng).state==SoldierBrain.ADVANCE,"temporary occlusion");
        s.arrived = true;
        expect(b.step(s,rng).state!=SoldierBrain.ADVANCE,"stop on arrival");
        SoldierDistrict d = new SoldierDistrict();
        expect(d.scan(0,64,0,1) && !d.scan(1,64,0,1), "scan once per squad tick");
        d.arrived(1,0,0,2);
        for(int tick=3;tick<=152;tick++) d.arrived(1,0,0,tick);
        expect(d.hold(1,152) && !d.hold(2,152),"sentry remains behind");
        expect(d.progress(2,9,0,16,0,152)>d.progress(2,-9,0,16,0,152),"prefer progress between buildings");
        expect(!d.hold(1,193),"missing sentry expires");
        long a = SoldierDistrict.key(1,1), bld = SoldierDistrict.key(10,1);
        d = new SoldierDistrict();
        for(int i=1;i<=155;i++) d.arrived(1,1,1,a,i);
        expect(d.priority(a,2,6,1,20,1,155)<-10,"do not loop back into same house");
        expect(d.priority(bld,2,10,1,20,1,155)>0,"advance one house");
        d.arrived(2,10,1,bld,156);
        expect(d.priority(a,1,1,1,20,1,157)<-10,"released sentry avoids old lot");
        d.contest(a,158);
        expect(d.priority(a,1,1,1,20,1,159)>0,"fresh enemy report reopens old lot");
        expect(!d.contested(a,239),"old sighting expires");
        SoldierRelay reduced = new SoldierRelay();
        reduced.report(0,1,true);
        reduced.report(2,1,false);
        expect(reduced.mayStart(2,false,false,2),"two survivors of same team split roles");
        reduced.moving(2,false,2);
        expect(reduced.supporting(0,2),"survivor covers substitute");
        reduced.resetOrder();
        reduced.remove(0);
        expect(reduced.unsupported(3),"single survivor released from wait");
        SoldierSense alone = new SoldierSense();
        alone.target=alone.retreating=alone.breakContact=alone.goal=alone.fallback=true;
        expect(new SoldierBrain(SoldierKind.LMG).step(alone,rng).go == SoldierBrain.GO_GOAL,"lone retreat despite contact");
        System.out.println("Urban checks passed: "+checks);
    }
}
