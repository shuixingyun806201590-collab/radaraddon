package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.soldier.SoldierSide;

/** The S50's own infantry feed and attack rules, independent of the IFV vehicle target lease. */
public final class StalkerTailTest {
    private static int checks;
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static StalkerSense soldier(int id) {
        var s=new StalkerSense();
        s.s50=s.infantry=s.visible=true;
        s.targetId=id;
        s.reach=54.45;
        s.range=22;
        return s;
    }

    private static void squad() {
        int count=0;
        for (int slot=0;slot<5;slot++) {
            if (!StalkerSensorRules.infantry(true,false,SoldierSide.FRIENDLY,false)) continue;
            count++;
            var s=soldier(300+slot);
            var brain=new StalkerBrain();
            s.range=17+slot;
            boolean warned=false;
            for (s.now=1;s.now<=22;s.now++) {
                brain.tick(s);
                check(brain.look,"visible formation should be watched");
                if (brain.charge) warned=true;
                if (brain.grab) break;
            }
            check(warned && brain.grab,"S50 can take a visible soldier from a squad");
        }
        check(count==5,"all five regular friendly soldiers entered hostile S50 search");
        check(!StalkerSensorRules.infantry(false,false,SoldierSide.FRIENDLY,false),"ordinary test rig unchanged");
        check(StalkerSensorRules.infantry(false,false,SoldierSide.FRIENDLY,true),"front platoon retained");
        for (boolean friendly:new boolean[]{false,true}) {
            int ally=friendly ? SoldierSide.FRIENDLY : SoldierSide.ENEMY;
            check(!StalkerSensorRules.infantry(true,friendly,ally,false),"allied troops");
            check(!StalkerSensorRules.infantry(true,friendly,SoldierSide.NONE,false),"neutral bodies");
            check(StalkerSensorRules.infantry(true,friendly,1-ally,false),"opposing troops");
        }
    }

    private static void safeguards() {
        for (int veto=0;veto<8;veto++) {
            var s=soldier(41);
            var brain=new StalkerBrain();
            switch(veto) {
                case 0 -> s.s50=false;
                case 1 -> s.covered=true;
                case 2 -> s.frontFire=true;
                case 3 -> s.supporting=true;
                case 4 -> s.lostLegs=1;
                case 5 -> s.tailLost=true;
                case 6 -> s.range=53;
                case 7 -> s.visible=false;
            }
            for (s.now=1;s.now<=80;s.now++) {
                brain.tick(s);
                check(!brain.grab && !brain.charge,"veto "+veto);
                if (veto==2) check(brain.look,"keep watching while avoiding fire");
            }
        }
        var s=soldier(15);
        var brain=new StalkerBrain();
        for (;s.now<20;s.now++) {
            brain.tick(s);
            if (brain.charge) break;
        }
        check(brain.charge,"armed");
        s.supporting=true;
        for (int i=0;i<10;i++) {
            s.now++;
            brain.tick(s);
            check(!brain.grab,"supporting the hull cancels the pending attack");
        }
        check(StalkerSensorRules.timedOut(false,true,43,0,200),"short rig timeout");
        check(!StalkerSensorRules.timedOut(true,true,104,10,200),"long movement with a path retry");
        check(StalkerSensorRules.timedOut(true,true,201,0,200),"hand timeout");
        check(StalkerSensorRules.timedOut(true,false,141,0,200),"hold timeout");
    }

    private static void patrol() {
        check(!StalkerBrain.lifted(false,0,0) && !StalkerBrain.lifted(false,Double.NaN,21),"socket starts locked");
        check(!StalkerBrain.lifted(false,8,20) && !StalkerBrain.lifted(false,10,0) && StalkerBrain.lifted(false,9,13),"lift before turning");
        check(StalkerBrain.lifted(true,0,0),"do not re-latch a lowered grabbing arm");
        // Blueprint-local socket (-18,1,0) looks EAST. The two large joints occupy slices 1..3 and 9..11.
        int[][] h=new int[15][];
        h[0]=new int[]{1,-1,-1,3,0};
        h[1]=new int[]{9,-1,-1,3,0};
        for (int i=2;i<15;i++) h[i]=new int[]{18+2*(i-2),0,0,1,0};
        var rest=LimbTentacleIK.gripRest(3,new int[]{44,0,0});
        var solver=new LimbTentacleIK2();
        var motion=new LimbJointMotion(15);
        motion.pose.geometry(3,h,rest);
        for (int i=0;i<15;i++) motion.radius[i]=Math.sqrt(.5)*h[i][3];
        double[] actual=new double[30], comfort=new double[30], goal=new double[3];
        for (int i=0;i<15;i++) comfort[i*2]=i<5 ? 15 : i>=10 ? -17 : 0;
        LimbCapsuleField clear=(a,b,r,margin,out)->out[0]=margin;
        double high=0, port=0, starboard=0;
        for (int t=0;t<180;t++) {
            StalkerBrain.watch(goal,42.45,t*.05*.17*Math.PI*2,4,7);
            solver.motion(3,h,rest,motion.desired,goal,null,null,null,comfort,null,false,false,false,true);
            double[] next=motion.step(t,h,actual,LimbJointMotion.TRACK,85,1,1,clear,null);
            for (int j=0;j<next.length;j++) {
                check(Math.abs(next[j]-actual[j])<=85*.05+1e-7,"joint speed");
                actual[j]=next[j];
            }
            var tip=LimbTentacleIK.forward(3,h,actual,rest,null,null);
            high=Math.max(high,tip[1]-.5);
            port=Math.min(port,tip[2]-.5);
            starboard=Math.max(starboard,tip[2]-.5);
        }
        check(high>19 && port< -2 && starboard>2,"free-space joint motion lifts and scans both sides");
        // Move from the back deck to a target in front of the hull through small measured-tip
        // waypoints. There is no terrain in this test. The separate socket fixture checks the slot.
        double[] dest={-19.5,-9.5,4.5};
        int age=0;
        for (;age<=200;age++) {
            var grip=LimbTentacleIK.forward(3,h,actual,rest,null,null);
            double d=Math.hypot(Math.hypot(grip[0]-dest[0],grip[2]-dest[2]),grip[1]-dest[1]);
            if (d<.76) break;
            check(!StalkerSensorRules.timedOut(true,true,age,0,200),"long tail remains assigned");
            for (int i=0;i<3;i++) goal[i]=grip[i]+(dest[i]-grip[i])*Math.min(1,.82/d);
            solver.motion(3,h,rest,motion.desired,goal,null,null,null,comfort,null,false,false,false,true);
            double speed=150*Math.max(.25,Math.min(1,d/5));
            double[] next=motion.step(180+age,h,actual,LimbJointMotion.TRACK,speed,1,1,clear,null);
            System.arraycopy(next,0,actual,0,next.length);
        }
        check(age>42 && age<=200,"long sweep must have enough time to reach the front soldier");
        System.out.println("S50 open-air pursuit reached a forward target in "+age+" ticks");
    }

    public static void main(String[] args) {
        squad();
        safeguards();
        patrol();
        System.out.println(checks+" S50 tail and group-target checks passed");
    }
}
