package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.crane.rig.CraneRigFollow;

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
        s.combatRange=12;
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
                case 2 -> {s.combatRange=20; s.frontFire=true;}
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
        var slide=new LimbSlide();
        slide.configure(new byte[]{0,0,1,1,1,1,1,1,1,1,1,1,1,1});
        var motion=new LimbJointMotion(15);
        motion.pose.geometry(3,h,rest);
        motion.socket=true;
        for (int i=0;i<15;i++) motion.radius[i]=Math.sqrt(.5)*h[i][3];
        double[] actual=new double[30],goal=new double[3];
        LimbCapsuleField clear=(a,b,r,margin,out)->out[0]=margin;
        double high=0, port=0, starboard=0;
        for (int t=0;t<180;t++) {
            StalkerBrain.watch(goal,42.45,t*.05*.17*Math.PI*2,4,7);
            S50TailSocket.watch(h,rest,actual,motion.desired,goal,null,null,null);
            double[] next=motion.step(t,h,actual,LimbJointMotion.TRACK,85,1,1,clear,null);
            for (int j=0;j<next.length;j++) {
                check(Math.abs(next[j]-actual[j])<=85*.05+1e-7,"joint speed");
                actual[j]=next[j];
            }
            var tip=LimbTentacleIK.forward(3,h,actual,rest,null,null);
            if (t>55) {
                check(tip[0]<0 && tip[1]>8,"watch must arch forward above the deck");
                double bend=0;
                for(int i=0;i<15;i++) bend+=actual[2*i];
                check(bend>180,"curled wrist");
            }
            high=Math.max(high,tip[1]-.5);
            port=Math.min(port,tip[2]-.5);
            starboard=Math.max(starboard,tip[2]-.5);
        }
        check(high>14 && port< -2 && starboard>2,"free-space joint motion lifts and scans both sides");
        // The ordinary IK and spring start from the actual scanning pose.
        var dive=new S50Claw();
        double[] dest={-19.5,-9.5,4.5},down={0,-1,0};
        int age=0,commit=-1;
        for (;age<=200;age++) {
            slide.apply(slide.targets(6,6));
            int[][] extended=slide.geometry(h);
            double[] reach=rest.clone();
            reach[0]+=slide.extension();
            motion.pose.geometry(3,extended,reach);
            var grip=LimbTentacleIK.forward(3,extended,actual,reach,null,null);
            if (S50Claw.captures(grip[0]-dest[0],grip[1]-dest[1],grip[2]-dest[2],.6,1.8)) break;
            check(!StalkerSensorRules.timedOut(true,true,age,0,200),"long tail remains assigned");
            check(dive.advance(grip[0],grip[1],grip[2],dest[0],dest[1],dest[2],S50Claw.apex(.5,dest[1],42.45)),
                    "progress on dive tick "+age+" tip "+java.util.Arrays.toString(grip));
            if (commit<0 && dive.diving()) {
                commit=age;
                check(Math.hypot(grip[0]-dest[0],grip[2]-dest[2])<=1.75 && grip[1]>dest[1]+3.9,"commit over prey");
            }
            goal[0]=dive.x;goal[1]=dive.y;goal[2]=dive.z;
            S50TailSocket.track(extended,reach,actual,motion.desired,goal,dive.descending()?down:null,null,null,null);
            double[] next=motion.step(180+age,extended,actual,LimbJointMotion.TRACK,dive.diving()?270:150,1,1,clear,null);
            System.arraycopy(next,0,actual,0,next.length);
        }
        check(commit>0 && age<=200,"front soldier did not get grabbed");
        System.out.println("S50 forward target reached in "+age+" ticks, dive committed at "+commit);
    }

    private static void catchAndRecover() {
        check(S50Claw.captures(1.74,0,0,.6,1.8),"close radius");
        check(!S50Claw.captures(1.76,0,0,.6,1.8),"distant miss");
        check(S50Claw.captures(.65,2.89,0,.6,1.8),"two blocks above head");
        check(!S50Claw.captures(1,2.89,0,.6,1.8),"not over the head");
        check(!S50Claw.captures(0,-2,0,.6,1.8),"no catch from below");
        check(S50Claw.leadTicks(.24)==6 && S50Claw.leadTicks(1)==2.4,"six tick lead with bounded offset");
        var belly=new S50Claw();
        check(belly.survey(2,10),"survey");
        belly.entrance(4,0);
        check(belly.advance(4,12,0,0,0,0,12) && belly.descending() && belly.x==4,"outside drop");
        check(belly.advance(4,.9,0,0,0,0,12) && !belly.descending() && belly.x==0,"inside reach");
        var blocked=new S50Claw();
        for (int t=0;t<18;t++) check(blocked.advance(5,11,0,0,0,0,10),"premature retreat");
        check(!blocked.advance(5,11,0,0,0,0,10),"stuck recovery");
    }

    private static void partWatch() {
        check(!CraneRigFollow.unclaimed(19,false) && CraneRigFollow.unclaimed(20,false),"regular grace");
        check(!CraneRigFollow.unclaimed(99,true) && CraneRigFollow.unclaimed(100,true),"VMod remap grace");
        int drift=0;
        for (int i=1;i<10;i++) {
            drift=CraneRigFollow.drift(drift,67*67,54);
            check(drift==i,"consecutive ticks");
        }
        check(CraneRigFollow.drift(drift,66*66,54)==0,"reach plus twelve inclusive");
        check(CraneRigFollow.drift(drift,1e16,-1)==0,"unloaded host");
        check(CraneRigFollow.drift(drift,67*67,54)==10,"discard after ten consecutive ticks");
        check(!CraneRigFollow.rapid(1,.2,.1,.2,false),"ordinary interpolation");
        check(CraneRigFollow.rapid(1,0,.55,0,false),"jump");
        check(CraneRigFollow.rapid(1,0,0,1.8,false),"speed");
        check(CraneRigFollow.rapid(1,.1,0,0,true),"chunk crossing");
        check(CraneRigFollow.rapid(4,0,0,0,false),"stale frame");
    }

    public static void main(String[] args) {
        partWatch();
        squad();
        safeguards();
        catchAndRecover();
        patrol();
        System.out.println(checks+" S50 tail and group-target checks passed");
    }
}
