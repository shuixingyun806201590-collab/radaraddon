package com.yourname.radaraddon.limb;

import java.util.Arrays;

/** Pure Java simulation. Timings deliberately exclude Forge, VS and level queries. */
public final class ToolPoseTest {
    private static final LimbTentacleSolid FREE=(x,y,z)->null;
    private static final double[] HIT={0,1,0,.1};
    public static void main(String[] args) {
        LimbToolInput key=new LimbToolInput();
        key.press(10); key.release(12);
        assert !key.down(12) && key.hold(12) && key.hold(71) && !key.hold(72);
        key.press(52); key.release(55);
        assert key.hold(72) && key.hold(114) && !key.hold(115);
        key.press(140); assert key.down(145) && key.hold(146) && !key.hold(206);
        key.reset(); assert !key.down(1) && !key.hold(1);
        int[][] h=LimbKinematics.lineHinges(new int[]{1,4,9,10});
        LimbKinematics.wrist(h,true);
        assert LimbKinematics.yawLimit(h[0])==LimbKinematics.YAW_MAX;
        assert LimbKinematics.yawLimit(h[3])>90;
        for(int f=0;f<4;f++) {
            double[] rest=LimbTentacleIK.gripRest(f,new int[]{14,0,0});
            double[] d=LimbKinematics.forward(f), side=LimbKinematics.right(f);
            for(int angle=-90;angle<=90;angle+=15) {
                double c=50*Math.cos(Math.toRadians(angle)),s=50*Math.sin(Math.toRadians(angle));
                double[] goal={.5+c*d[0]+s*side[0],2,.5+c*d[2]+s*side[2]};
                var arm=new LimbToolPose();
                double[] cur=new double[8];
                var next=arm.solve(f,h,rest,cur,goal,FREE,true,false,false);
                var tip=LimbTentacleIK.forward(f,h,next,rest,null,null);
                double[][] pose=LimbKinematics.solve(f,h,next);
                var front=LimbKinematics.carry(pose,h,f,3,rest[0],rest[1],rest[2]);
                var back=LimbKinematics.carry(pose,h,f,3,rest[0]-d[0],rest[1],rest[2]-d[2]);
                for (int i=0;i<3;i++) {
                    assert Math.abs(front[i]-tip[i])<1e-8;
                    assert Math.abs(front[i]-back[i]-tip[i+3])<1e-8;
                }
                var follower=new LimbJointProfile();
                follower.reset(cur);
                double[] motion=cur;
                for(int tick=0;tick<80;tick++) motion=follower.step(next,150);
                for(int i=0;i<motion.length;i++) assert Math.abs(motion[i]-next[i])<.05;
                double dot=0, len=0;
                for(int i=0;i<3;i++) {double e=goal[i]-tip[i];dot+=e*tip[3+i];len+=e*e;}
                assert dot/Math.sqrt(len)>.999999 : f+" yaw="+angle+" dot="+dot/Math.sqrt(len)+" "+Arrays.toString(next);
                assert Arrays.equals(cur,arm.solve(f,h,rest,cur,null,FREE,false,true,false));
                assert Arrays.equals(cur,arm.solve(f,h,rest,next,null,FREE,false,true,false));
                arm.solve(f,h,rest,next,goal,(x,y,z)->HIT,true,false,false);
                assert arm.blocked();
                arm.solve(f,h,rest,next,goal,FREE,true,false,false);
                assert !arm.blocked();
            }
        }
        var quartet=new LimbToolPose[]{new LimbToolPose(),new LimbToolPose(),new LimbToolPose(),new LimbToolPose()};
        var rest0=LimbTentacleIK.gripRest(0,new int[]{14,0,0});
        for(int t=0;t<2;t++) {
            int clear=0;
            for(int j=0;j<4;j++) {
                LimbTentacleSolid scene=t==0 && j==3?(x,y,z)->z>7 && z<8?HIT:null:FREE;
                quartet[j].solve(0,h,rest0,new double[8],new double[]{0,2,45},scene,true,false,false);
                if (!quartet[j].blocked()) clear++;
            }
            assert clear==3+t : clear;
        }
        assert LimbToolPose.obstructed(new double[]{0,2,0},new double[]{5,2,0},(x,y,z)->x>2 && x<3?HIT:null);
        assert LimbToolPose.obstructed(new double[]{0,2,0},new double[]{5,.5,0},(x,y,z)->y<0?HIT:null);
        assert !LimbToolPose.aligned(Math.cos(.02),60,false);
        assert LimbToolPose.aligned(Math.cos(.008),60,true);
        LimbSweep sweep=new LimbSweep();
        sweep.begin(0,new double[12]); double[] frame=new double[12];frame[0]=2;
        sweep.begin(1,frame);sweep.alpha=.5;
        assert sweep.world(0,0,0,0,2)==1 && LimbSweep.steps(sweep.travel(0))==5;
        sweep.begin(4,new double[12]); assert sweep.previous==null;
        assert LimbSweep.steps(99)==12;
        System.out.println("52 pose/hold cases, clearance, hysteresis and carrier motion passed");
        for(int count:new int[]{1,4,8}) {
            LimbToolPose[] group=new LimbToolPose[count];
            Arrays.setAll(group,i->new LimbToolPose());
            double[] rest=LimbTentacleIK.gripRest(0,new int[]{14,0,0});
            double[][] current=new double[count][8];
            long start=0;
            for(int tick=-500;tick<2000;tick++) {
                if (tick==0) start=System.nanoTime();
                double[] goal={20*Math.sin(tick*.04),2,40};
                for(int j=0;j<count;j++) current[j]=group[j].solve(0,h,rest,current[j],goal,FREE,(tick+j)%5==0,false,false);
            }
            System.out.printf("%d arms %.3f us/tick%n",count,(System.nanoTime()-start)/2e6);
        }
    }
}
