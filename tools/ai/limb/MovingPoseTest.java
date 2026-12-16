package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.cannon.lance.*;
import java.util.Arrays;

/** Exercise the actual servo and state machine over a moving ground reticle. */
public final class MovingPoseTest {
    static double[] hit={0,1,0,.2};
    static void moving(int f,int length,int distance,LimbJointFollower servo,int start) {
        int[][] h=LimbKinematics.lineHinges(new int[]{1,4,9,10});
        double[] rest=LimbTentacleIK.gripRest(f,new int[]{10+length,0,0});
        double[] axis=LimbKinematics.forward(f),side=LimbKinematics.right(f);
        double[] cur=new double[8];
        servo.reset(cur);
        LimbToolPose arm=new LimbToolPose();
        LanceCore core=new LanceCore();
        LimbBeamCycle gate=new LimbBeamCycle();
        int longest=0,count=0,oldLongest=0,oldCount=0;
        double peak=0;
        for(int t=0;t<240;t++) {
            int run=Math.max(0,t-start);
            double floor=-5+.3*Math.sin(.18*run);
            double yaw=Math.toRadians(12*Math.sin(.052*run)+1.2*Math.sin(run*.23));
            double a=distance*Math.cos(yaw), b=distance*Math.sin(yaw);
            double[] goal={.5+axis[0]*a+side[0]*b,floor,.5+axis[2]*a+side[2]*b};
            double[] wanted=arm.solve(f,h,rest,cur,goal,(x,y,z)->y<floor?hit:null,t%5==0,false,false);
            var previous=cur;
            cur=servo.step(wanted,280);
            if(!arm.blocked()){
                LimbToolPose.follow(f,h,rest,goal,previous,cur,280);
                for(int j=cur.length-2;j<cur.length;j++){
                    assert Math.abs(previous[j]-cur[j])<=14.0001;
                    servo.pin(j,cur[j]);
                }
            }
            // Mirror LimbBaseBlockEntity.coreTargets: the physical servo pins the
            // inertial follower at the hard stops even during rapid reversals.
            for(int i=0;i<cur.length;i++) {
                double limit=i%2==0?90:20;
                assert Math.abs(wanted[i])<=limit;
                if (Math.abs(cur[i])>limit) {
                    cur[i]=Math.copySign(limit,cur[i]);
                    servo.pin(i,cur[i]);
                }
            }
            for(int j=0;j<4;j++) {
                assert Math.abs(cur[2*j+1])<=20.000001;
                assert Math.abs(cur[2*j])<=90.000001;
            }
            assert !LimbToolPose.foldedAt(f,h,cur,rest);
            var tip=LimbTentacleIK.forward(f,h,cur,rest,null,null);
            double dot=0,range=0;
            for(int i=0;i<3;i++) {double d=goal[i]-tip[i]; dot+=d*tip[3+i]; range+=d*d;}
            range=Math.sqrt(range); dot/=range;
            double degrees=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,dot))));
            if(t>40) peak=Math.max(peak,degrees);
            if (t>30) assert tip[1]>floor : "submerged "+Arrays.toString(tip);
            boolean clear=!arm.blocked() && LimbToolPose.aligned(dot,range,core.phase()!=LancePhase.IDLE);
            var step=gate.tick(core,true,clear,1,x->true);
            if(step.beamOn){
                assert range*Math.sqrt(Math.max(0,1-dot*dot))<=.501;
                count++;
            }else count=0;
            longest=Math.max(count,longest);
            double groundRange=tip[4]<0?(floor-tip[1])/tip[4]:Double.POSITIVE_INFINITY;
            oldCount=degrees<=Math.min(1.6,Math.toDegrees(Math.atan2(.35,range))) && groundRange+.4>=range ? oldCount+1 : 0;
            oldLongest=Math.max(oldLongest,oldCount);
        }
        if (f==0 && start==0) System.out.printf("%s length=%d ground=%d old stable ticks=%d peak=%.2f continuous=%d%n",
                servo.getClass().getSimpleName(),length,distance,oldLongest,peak,longest);
        assert longest>=100 : "f="+f+" distance="+distance+" consecutive="+longest;
    }
    public static void main(String[] args) {
        for(int f=0;f<4;f++) for(int len:new int[]{4,5}) for(int d:new int[]{8,10,12,14,24,50}) {
            for(int start:new int[]{0,100}) {
                moving(f,len,d,new LimbJointProfile(),start);
                moving(f,len,d,new LimbJointSmooth(),start);
            }
        }
        var core=new LanceCore(); var gate=new LimbBeamCycle();
        for(int t=0;t<69;t++) gate.tick(core,true,true,1,x->true);
        for(int t=0;t<8;t++) assert !gate.tick(core,true,false,1,x->false).beamOn;
        assert core.chargeTicks()==69;
        assert gate.tick(core,true,true,1,x->true).beamOn;
        assert !gate.tick(core,true,false,1,x->false).beamOn;
        assert gate.tick(core,true,true,1,x->true).beamOn;
        assert !gate.tick(core,false,true,1,x->true).beamOn && core.phase()==LancePhase.COOLING;
        core=new LanceCore(); gate=new LimbBeamCycle();
        gate.tick(core,true,true,1,x->true);
        for(int i=0;i<=LimbBeamCycle.MAX_PAUSE;i++) gate.tick(core,true,false,1,x->true);
        assert core.phase()==LancePhase.IDLE && core.chargeTicks()==0;
        assert LimbToolPose.folded(new double[][]{{0,0,0},{0,0,6}},new double[]{0,0,1});
        System.out.println("192 moving trials, blocked pose, resume, release and self-overlap passed");
    }
}
