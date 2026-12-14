import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.nav.*;

/** Closed-loop low-speed manoeuvres and wall clearance with the existing nav simulator. */
public final class SpacingChecks {
    private static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }

    private final SynthTerrain t = new SynthTerrain(-96,-96,192,288,1);
    private final GroundNavBudget b = new GroundNavBudget();
    private final GroundNavPilot p;
    private final SimTank car;
    private final GroundSpacing spacing = new GroundSpacing();

    SpacingChecks(GroundModel model, int wall, int rear) {
        t.fill(-40,-50,40,135,GroundCell.ROAD);
        if (wall != 0) t.fill(wall,-40,wall+1,112,GroundCell.SOLID);
        if (rear != 0) t.fill(-24,rear,24,rear+1,GroundCell.SOLID);
        t.computeHardDist();
        GroundNavRules r = new GroundNavRules(model);
        p = new GroundNavPilot(0,model,new GroundNavMap(t,r),new GroundReservations(4));
        car = new SimTank(model,r,t,0.5,0.5,0);
        for (int k=0;k<40;k++) {
            b.beginTick();
            p.map.ensureDerivedAround(0.5,0.5,1,b);
        }
    }

    void approach(boolean blocked, boolean friend, boolean crossing) {
        GroundContact front = new GroundContact(10,GroundContact.OTHER,.5,car.z+p.rules.halfLength+1.8,0,-1.5,.4);
        GroundContact rear = new GroundContact(1,GroundContact.FRIEND,.5,car.z-p.rules.halfLength-2.5,0,0,2);
        rear.halfLength = rear.halfWidth = 2;
        GroundContact[] traffic = {front,rear};
        boolean reversed=false, settled=false;
        p.goTo(.5,80.5);
        for (int tick=0;tick<120;tick++) {
            if (crossing && tick==3) front.x=18;
            if (tick<15) front.z += front.vz/20.0;
            else front.vz=0;
            b.beginTick();
            var move=spacing.step(p,car.state,traffic,friend?2:1,b,tick);
            if (move==null) continue;
            check(move.speed<=0 && move.mode!=GroundDriveIntent.PIVOT,"unexpected forward or pivot");
            reversed |= move.speed<0;
            car.tick(move);
            if ("spacing-done".equals(move.why)) { settled=true; break; }
        }
        check(car.collisions==0 && car.unknownEntries==0,"collision or unknown");
        if (blocked || friend || crossing) check(!reversed,"unsafe reverse");
        else check(reversed && settled && car.z < -3 && car.z > -10,"no bounded reverse " + car.z);
        check(p.goalZ==80.5,"lost route");
    }

    void behindWall() {
        GroundContact[] traffic={new GroundContact(10,GroundContact.OTHER,.5,7.5,0,0,.4)};
        for(int k=0;k<12;k++) {
            b.beginTick();
            check(spacing.step(p,car.state,traffic,1,b,k)==null,"responded through wall");
        }
    }

    void shortPoint() {
        GroundDriveIntent in=new GroundDriveIntent();
        b.beginTick();
        p.local.decide(car.state,.5,-6.5,0,0,4,null,p.map,new GroundContact[0],0,null,0,0,b,in);
        check(in.speed < 0 && "short-reverse".equals(in.why),"point behind: "+in.why);
    }

    void street(int wall) {
        p.goTo(.5,100.5);
        GroundContact[] none = new GroundContact[0];
        double sum=0;
        int samples=0;
        for(int k=0;k<1500 && car.z<85;k++) {
            b.beginTick();
            car.tick(p.tick(car.state,none,0,b));
            if (car.z>=25 && car.z<=70) { sum+=wall-car.x; samples++; }
        }
        check(car.z>=85 && car.collisions==0 && samples>0,"street stalled");
        System.out.printf("mean wall distance %.2f, start %.2f%n",sum/samples,wall-.5);
        check(sum/samples>wall-.5+.45,"still hugging wall");
    }

    public static void main(String[] args) {
        for (GroundModel m : new GroundModel[]{GroundModel.T72,GroundModel.IFV8,GroundModel.IFV_W,GroundModel.TRUCK}) {
            SpacingChecks sim=new SpacingChecks(m,0,0);
            sim.shortPoint();
            sim.approach(false,false,false);
        }
        new SpacingChecks(GroundModel.T72,0,-6).approach(true,false,false);
        new SpacingChecks(GroundModel.T72,0,0).approach(false,true,false);
        new SpacingChecks(GroundModel.T72,0,0).approach(false,false,true);
        new SpacingChecks(GroundModel.T72,0,6).behindWall();
        new SpacingChecks(GroundModel.T72,5,0).street(5);
        System.out.println("PASS reverse, rear obstacles, transient crossing and street");
    }
}
