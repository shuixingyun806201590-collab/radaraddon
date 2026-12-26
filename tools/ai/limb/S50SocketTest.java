package com.yourname.radaraddon.limb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Scanner;

/** Feed the exact deployed hull with test_s50_blueprint.py, or run the three-wall fixture alone. */
public final class S50SocketTest implements LimbCapsuleField {
    private final ArrayList<int[]> blocks=new ArrayList<>();
    private final LimbCapsuleBox box=new LimbCapsuleBox();
    private final S50TailSocket socket=new S50TailSocket();
    private final LimbJointMotion motion=new LimbJointMotion(15);
    private final int[][] h=new int[15][];
    private final double[] rest=LimbTentacleIK.gripRest(3,new int[]{44,0,0});
    private final double[] sample=new double[5];
    private double[] values=new double[30];
    private boolean ceiling;

    private S50SocketTest(boolean fitted) {
        h[0]=new int[]{1,-1,-1,3,0};
        h[1]=new int[]{9,-1,-1,3,0};
        for (int i=2;i<15;i++) h[i]=new int[]{14+2*i,0,0,1,0};
        motion.pose.geometry(3,h,rest);
        motion.socket=fitted;
        Arrays.fill(motion.radius,Math.sqrt(.5));
        motion.radius[0]=motion.radius[1]=Math.sqrt(4.5);
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void hull(boolean fromBlueprint) {
        if (fromBlueprint) {
            var in=new Scanner(System.in);
            int count=in.nextInt();
            check(count==756,"hull");
            for (int i=0;i<count;i++) {
                int x=in.nextInt(),y=in.nextInt(),z=in.nextInt();
                if (x!=0 || y!=0 || z!=0) blocks.add(new int[]{x,y,z});
            }
            for (int j=0;j<2;j++) {
                int n=in.nextInt();
                check(n==9*(8+j),"full member");
                for (int i=0;i<n;i++)
                    check(S50TailSocket.member(j,in.nextInt(),in.nextInt(),in.nextInt()),"member bounds");
            }
        } else {
            for (int x=1;x<=8;x++) {
                for (int z=-2;z<=2;z++) blocks.add(new int[]{x,-2,z});
                for (int y=-1;y<=2;y++) {
                    blocks.add(new int[]{x,y,-2});
                    blocks.add(new int[]{x,y,2});
                }
            }
        }
        check(S50TailSocket.matches(3,h),"socket match");
        check(!S50TailSocket.matches(0,h) && !S50TailSocket.matches(3,LimbKinematics.mounted(h,5)),"foreign mount");
        check(!S50TailSocket.slot(4,0,0) && !S50TailSocket.slot(13,-2,0),"obstruction in or beyond slot");
        check(!S50TailSocket.member(0,4,2,0) && !S50TailSocket.member(1,8,1,0),"oversize member");
    }

    @Override public void nearest(double[] a,double[] b,double radius,double margin,double[] hit) {
        Arrays.fill(hit,0);
        hit[0]=margin;
        boolean root=a==motion.pose.point[0];
        int j=!motion.socket ? -1 : root ? 0 : a==motion.pose.point[1] ? 1 : -1;
        if (j>=0) socket.prepare(motion.pose,j);
        double pad=1+radius+margin;
        double lowX=Math.min(a[0],b[0])-pad,highX=Math.max(a[0],b[0])+pad;
        double lowY=Math.min(a[1],b[1])-pad,highY=Math.max(a[1],b[1])+pad;
        double lowZ=Math.min(a[2],b[2])-pad,highZ=Math.max(a[2],b[2])+pad;
        if (lowX<=9 && lowY<=2) for (int[] p:blocks) {
            int x=p[0],y=p[1],z=p[2];
            if (x<lowX || y<lowY || z<lowZ || x>highX || y>highY || z>highZ) continue;
            if (j>=0 && S50TailSocket.slot(x,y,z)) socket.test(x,y,z,x+1,y+1,z+1,hit);
            else box.test(a[0],a[1],a[2],b[0],b[1],b[2],radius,x,y,z,x+1,y+1,z+1,root,hit);
        }
        if (ceiling) box.test(a[0],a[1],a[2],b[0],b[1],b[2],radius,6,3.4,-2,8,3.6,3,root,hit);
    }

    private void idle(double[] target,double wave) {
        for (int j=0;j<15;j++) {
            double amp=.33+.67*j/14.;
            target[2*j]=(j<5 ? 15 : j>=10 ? -17 : 0)+4*amp*Math.sin(wave-.35*j);
            target[2*j+1]=7*amp*Math.sin(.7*wave-.35*j+1.3);
        }
    }

    private void step(int tick,int profile) {
        values=motion.step(tick,h,values,profile,profile==LimbJointMotion.IDLE?150:85,1,1,this,null).clone();
        motion.pose.solve(values);
    }

    private void fit() {
        for (int sign:new int[]{-1,1}) {
            values[1]=sign*6;
            motion.pose.solve(values);
            nearest(motion.pose.point[0],motion.pose.point[1],motion.radius[0],.28,sample);
            check(sample[0]<-.1 && sample[3]*sign<0,"side wall "+Arrays.toString(sample));
        }
        values[1]=0;
        values[0]=-4;
        motion.pose.solve(values);
        nearest(motion.pose.point[0],motion.pose.point[1],motion.radius[0],.28,sample);
        check(sample[0]<-.1 && sample[2]>.9,"floor "+Arrays.toString(sample));
        values[0]=0;
    }

    private void resync() {
        // Measured just before a full-arm stall on the transition from tracking to glide.
        values[0]=2.57962989;
        values[1]=1.39622232e-6;
        values[2]=21.75414026;
        values[3]=-16.99255850;
        System.arraycopy(values,0,motion.desired,0,values.length);
        motion.desired[0]=3.43;
        motion.desired[1]=-.62;
        motion.desired[2]=21.92;
        motion.desired[3]=-15.90;
        motion.desired[18]=30;
        for (int i=0;i<24;i++) step(i,LimbJointMotion.TRACK);
        check(Math.abs(values[1])<1e-9 && values[18]>25,"residual socket yaw stalled free links "+values[1]+" "+values[18]);
    }

    private void lift() {
        double[] goal=new double[3];
        var slide=new LimbSlide();
        slide.configure(new byte[]{0,0,1,1,1,1,1,1,1,1,1,1,1,1});
        var dive=new S50Claw();
        double[] target={-19.5,-8.5,4.5};
        int caught=-1;
        int raised=-1;
        double low=100,high=-100,front=100;
        for (int i=0;i<300;i++) {
            double wave=i*.05*.17*2*Math.PI;
            if (raised<0) {
                S50TailSocket.watch(h,rest,values,motion.desired,null,null,null,null);
            } else if (i<200) {
                StalkerBrain.watch(goal,42.45,wave,4,7);
                S50TailSocket.watch(h,rest,values,motion.desired,goal,null,null,null);
            } else {
                slide.apply(slide.targets(6,6));
                var extended=slide.geometry(h);
                var reach=rest.clone();
                reach[0]+=slide.extension();
                motion.pose.geometry(3,extended,reach);
                var grip=LimbTentacleIK.forward(3,extended,values,reach,null,null);
                if (S50Claw.captures(grip[0]-target[0],grip[1]-target[1],grip[2]-target[2],.6,1.8)) {
                    caught=i;
                    break;
                }
                check(dive.advance(grip[0],grip[1],grip[2],target[0],target[1],target[2],S50Claw.apex(.5,target[1],54.45)),
                        "blocked above hull "+i+" "+Arrays.toString(grip));
                goal[0]=dive.x;goal[1]=dive.y;goal[2]=dive.z;
                S50TailSocket.track(extended,reach,values,motion.desired,goal,
                        dive.descending()?new double[]{0,-1,0}:null,null,null,null);
                values=motion.step(i,extended,values,LimbJointMotion.TRACK,dive.diving()?270:150,1,1,this,null).clone();
                motion.pose.solve(values);
            }
            if (i<200) step(i,raised<0?LimbJointMotion.IDLE:LimbJointMotion.TRACK);
            if (raised<0) {
                check(values[0]<11.5,"housing clearance");
                if (StalkerBrain.lifted(false,values[0],values[2])) raised=i;
            }
            double[] tip=motion.pose.point[15];
            if (i>50 && i<200) {
                check(tip[0]<0 && tip[1]>8,"watch lost curvature "+Arrays.toString(tip));
                low=Math.min(low,tip[2]); high=Math.max(high,tip[2]);
            }
            if (i>=200) front=Math.min(front,tip[0]);
            for (int j=0;j<2;j++) {
                nearest(motion.pose.point[j],motion.pose.point[j+1],motion.radius[j],.28,sample);
                check(sample[0]>-1.e-5,"penetration tick "+i+" joint "+j+" "+Arrays.toString(sample));
            }
        }
        System.out.println("lift="+raised+" watch z="+low+".."+high+" forward x="+front+" caught after "+(caught-200));
        check(raised>0 && raised<16,"did not clear mount");
        check(high-low>5,"no watch movement");
        check(front<0 && caught>200 && dive.diving(),"cannot reach the front soldier");
    }

    public static void main(String[] args) {
        var fit=new S50SocketTest(true);
        fit.hull(args.length>0);
        fit.fit();
        var old=new S50SocketTest(false);
        old.blocks.addAll(fit.blocks);
        var roof=new S50SocketTest(true);
        roof.blocks.addAll(fit.blocks);
        roof.ceiling=true;
        for (int i=0;i<24;i++) {
            old.idle(old.motion.desired,i*.05*.17*2*Math.PI);
            old.step(i,LimbJointMotion.IDLE);
            S50TailSocket.watch(roof.h,roof.rest,roof.values,roof.motion.desired,null,null,null,null);
            roof.step(i,LimbJointMotion.IDLE);
            check(roof.values[0]<9,"external ceiling bypass");
            roof.nearest(roof.motion.pose.point[0],roof.motion.pose.point[1],roof.motion.radius[0],.28,roof.sample);
            check(roof.sample[0]>-1.e-5,"external contact");
        }
        check(old.values[0]<1 && old.motion.blocked(),"old enclosing circle did not reproduce the jam");
        var synced=new S50SocketTest(true);
        synced.blocks.addAll(fit.blocks);
        synced.resync();
        fit.lift();
        System.out.println("S50 socket: "+fit.blocks.size()+" hull obstacles, lift, yaw, forward IK and ceiling passed");
    }
}
