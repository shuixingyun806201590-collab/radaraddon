package com.yourname.radaraddon.limb;

import java.lang.management.ManagementFactory;
import java.util.Locale;

/** javac -d out -sourcepath src/main/java tools/ai/limb/LimbJointMotionTest.java
 *  java -cp out com.yourname.radaraddon.limb.LimbJointMotionTest
 * Uses the production FK, box distance and integration code. No Minecraft client or level. */
public final class LimbJointMotionTest implements LimbCapsuleField {
    private static final double UNIT = Math.sqrt(.5);
    private static int checks;
    private final LimbCapsuleBox box = new LimbCapsuleBox();
    private final LimbJointMotion motion;
    private final int[][] h;
    private final double[] measured, hit = new double[5];
    private double[] obstacle;
    private double[][] peers;
    private long tick;

    private LimbJointMotionTest(int[][] hinges, int tip) {
        h = hinges;
        motion = new LimbJointMotion(h.length);
        measured = new double[2*h.length];
        motion.pose.geometry(3,h,LimbTentacleIK.gripRest(3,new int[]{tip,0,0}));
        for (int j=0;j<h.length;j++) motion.radius[j] = UNIT*h[j][3];
    }

    private LimbJointMotionTest(int length) {
        this(new int[][]{{1,0,0,1}},length+1);
    }

    @Override
    public void nearest(double[] a, double[] b, double radius, double margin, double[] out) {
        out[0] = margin;
        if (obstacle == null) return;
        box.test(a[0],a[1],a[2],b[0],b[1],b[2],radius,obstacle[0],obstacle[1],obstacle[2],
                obstacle[3],obstacle[4],obstacle[5],a==motion.pose.point[0],out);
    }

    private double gap() {
        motion.pose.solve(measured);
        double gap=100;
        for (int j=0;j<h.length;j++) {
            nearest(motion.pose.point[j],motion.pose.point[j+1],motion.radius[j],100,hit);
            gap = Math.min(gap,hit[0]);
        }
        return gap;
    }

    private void step(int mode, double speed) {
        double[] out = motion.step(tick++,h,measured,mode,speed,1,1,this,peers);
        System.arraycopy(out,0,measured,0,out.length);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static void freeMotion() {
        int[] acceleration = {760,3200,2200,10600,6800};
        for (int mode=0;mode<5;mode++) {
            LimbJointMotionTest arm = new LimbJointMotionTest(8);
            double cap = mode==LimbJointMotion.STRIKE ? 540 : mode==LimbJointMotion.REBOUND ? 140 : 150;
            double speed = 0, peak = 0;
            arm.motion.desired[0] = 65;
            for (int i=0;i<100;i++) {
                if (i==4) arm.motion.desired[0] = -60;
                double old = arm.measured[0];
                arm.step(mode,mode==LimbJointMotion.REBOUND ? 540 : cap);
                double v = arm.motion.velocity(0);
                peak = Math.max(peak,Math.abs(v));
                check(Math.abs(v)<=cap+1e-7 && Math.abs(arm.measured[0]-old)<=.05*cap+1e-7,"speed cap");
                check(Math.abs(v-speed)<=acceleration[mode]*.05+1e-6,"acceleration at reversal");
                check(arm.measured[0]>=-60.0001 && arm.measured[0]<=65.0001,"critically damped");
                speed = v;
            }
            check(Math.abs(arm.measured[0]+60)<.001 && Math.abs(speed)<.001,"settled");
            check(peak>0 && (mode!=LimbJointMotion.STRIKE || peak>530),"strike speed exercised");
            arm.motion.desired[0] = 70;
            arm.step(mode,cap);
            arm.tick += 4;
            arm.measured[0] = arm.motion.desired[0] = 13;
            arm.step(mode,cap);
            check(Math.abs(arm.measured[0]-13)<1e-9,"resume from measured pose");
        }
    }

    private static void thinWall() {
        LimbJointMotionTest free = new LimbJointMotionTest(24), guarded = new LimbJointMotionTest(24);
        double[] wall = {18,.5,-3,21,.51,3};
        guarded.obstacle = wall;
        free.measured[0] = guarded.measured[0] = -38;
        free.motion.desired[0] = guarded.motion.desired[0] = 55;
        boolean crossed = false, blocked = false;
        double lastPitch = -38;
        for (int tick=0;tick<40;tick++) {
            free.obstacle = wall;
            double beforeGap = free.gap(), before = free.measured[0];
            free.obstacle = null;
            free.step(LimbJointMotion.STRIKE,540);
            free.obstacle = wall;
            if (beforeGap>0 && before<0 && free.measured[0]>0 && free.gap()>0) crossed = true;
            guarded.step(LimbJointMotion.STRIKE,540);
            blocked |= guarded.motion.blocked();
            check(guarded.gap()>=-1e-5 && guarded.measured[0]<0,"thin pane tunneling");
            if (tick>7) check(Math.abs(guarded.measured[0]-lastPitch)<.1,"contact chatter");
            lastPitch = guarded.measured[0];
        }
        check(crossed && blocked,"two free endpoints with an obstructed swept arc");
        guarded.obstacle = null;
        for (int i=0;i<20;i++) guarded.step(LimbJointMotion.STRIKE,540);
        check(guarded.measured[0]>54,"release immediately after wall removal");
    }

    private static void slide() {
        for (int width : new int[]{1,2,3,5}) {
            int offset = -(width-1)/2;
            LimbJointMotionTest arm = new LimbJointMotionTest(new int[][]{{1,offset,offset,width}},16);
            if (width==3) arm.motion.radius[0] = Math.hypot(3.5,1.5); // glued lateral cell
            double ceiling = arm.motion.pose.point[0][1]+arm.motion.radius[0]+.75;
            arm.obstacle = new double[]{5,ceiling,-15,26,ceiling+.125,15};
            arm.measured[1] = -16;
            arm.motion.desired[0] = 55;
            arm.motion.desired[1] = 16;
            boolean touched = false;
            for (int i=0;i<30;i++) {
                arm.step(LimbJointMotion.TRACK,150);
                check(arm.gap()>=-1.e-5,"wide segment penetration");
                if (i<10 && arm.gap()<.03) touched = true;
            }
            check(touched && arm.measured[1]>15 && arm.measured[0]<10,"slide keeps tangent motion");
        }
    }

    private static void buried() {
        LimbJointMotionTest arm = new LimbJointMotionTest(8);
        arm.obstacle = new double[]{6,.85,-3,12,1.4,3};
        double before = arm.gap();
        check(before<-.3,"start embedded");
        arm.motion.desired[0] = -30;
        for (int i=0;i<12;i++) {
            arm.step(LimbJointMotion.TRACK,150);
            double now = arm.gap();
            check(now>=Math.min(0,before)-1e-5,"deeper embedding");
            before = now;
        }
        check(before>1 && arm.measured[0]<-29,"escape");
    }

    private static void mixed() {
        int[][] chain = {{1,0,0,1}, {5,-1,-1,3}, {11,-2,-2,5}, {19,-1,-1,2}};
        LimbJointMotionTest arm = new LimbJointMotionTest(chain,23);
        arm.obstacle = new double[]{2,4.9,-20,26,4.94,20};
        arm.motion.desired[0] = 28;
        arm.motion.desired[1] = 14;
        arm.motion.desired[2] = -9;
        arm.motion.desired[4] = 4;
        arm.motion.desired[6] = 10;
        boolean touched = false;
        for (int i=0;i<40;i++) {
            arm.step(LimbJointMotion.STRIKE,540);
            double gap = arm.gap();
            touched |= gap<.03;
            check(gap>=-1e-5,"mixed-size wrist clips through ceiling");
        }
        check(touched && arm.measured[1]>8,"mixed-size chain slides");
    }

    private static void limits() {
        int[][] chain = {{1,0,0,1,LimbKinematics.WIDE_DOWN}, {4,0,0,1,LimbKinematics.WIDE_UP}, {7,0,0,1}};
        LimbJointMotionTest arm = new LimbJointMotionTest(chain,10);
        for (int tick=0;tick<72;tick++) {
            double sign = tick<36 ? 1 : -1;
            for (int j=0;j<chain.length;j++) {
                arm.motion.desired[2*j] = 999*sign;
                arm.motion.desired[2*j+1] = 999*sign;
            }
            arm.step(LimbJointMotion.STRIKE,540);
            for (int j=0;j<chain.length;j++) {
                double p = arm.measured[2*j], y = arm.measured[2*j+1];
                check(p>=LimbKinematics.pitchMin(chain[j]) && p<=LimbKinematics.pitchMax(chain[j]),"pitch limits");
                check(Math.abs(y)<=LimbKinematics.YAW_MAX,"yaw limits");
            }
        }
        check(arm.measured[0]<-129 && arm.measured[2]<.01 && arm.measured[4]<-89,"terminal joint ranges");
    }

    private static void neighbors() {
        LimbJointMotionTest arm = new LimbJointMotionTest(8);
        arm.peers = new double[][]{{6,.5,1.96,UNIT,11,.5,1.96}};
        arm.step(LimbJointMotion.IDLE,150);
        check(arm.motion.crowded() && arm.measured[1]<-.0001 && arm.measured[1]>-1,"soft separation before contact");
        arm = new LimbJointMotionTest(8);
        arm.peers = new double[][]{{6,.5,-3,UNIT,6,.5,4}};
        arm.step(LimbJointMotion.IDLE,150);
        check(arm.motion.crowded() && Math.abs(arm.measured[0])>.0001,"exact same-height crossing");
    }

    private static void mounted() {
        for (int yaw : new int[]{-135,-45,0,45,135}) for (int face=0;face<4;face++) {
            int[][] h = LimbKinematics.mounted(new int[][]{{1,0,0,1},{4,-1,0,2},{9,0,-1,3,0,370},{16,-2,-2,5,0,525}},yaw);
            double[] v = {20,-15, 40,11, -36,8, 43,-19};
            double[] grip = LimbTentacleIK.gripRest(face,new int[]{25,1,2});
            double[] axis = LimbKinematics.forward(face);
            for (int i=0;i<3;i++) grip[i]+=axis[i]*.525;
            LimbCapsulePose pose = new LimbCapsulePose(h.length);
            pose.geometry(face,h,grip);
            pose.solve(v);
            double[][] old = new double[h.length+1][];
            for (int i=0;i<3;i++) grip[i]-=axis[i]*LimbTentacleIK.GRIP_AHEAD;
            old[h.length] = LimbTentacleIK.forward(face,h,v,grip,old,null);
            for (int j=0;j<old.length;j++) for (int k=0;k<3;k++) {
                check(Math.abs(pose.point[j][k]-old[j][k])<1e-7,"pose mismatch with production FK");
            }
        }
    }

    private static double run(LimbJointMotionTest[] arms,int n) {
        double checksum = 0;
        for (int i=0;i<n;i++) for (int a=0;a<arms.length;a++) {
            var arm = arms[a];
            double phase = .13*i + a;
            arm.motion.desired[0] = Math.sin(phase)*18;
            arm.motion.desired[1] = Math.cos(phase)*12;
            arm.motion.desired[6] = Math.sin(phase*.7)*13;
            arm.step(LimbJointMotion.TRACK,150);
            checksum += arm.measured[0]+arm.measured[6];
        }
        return checksum;
    }

    private static void allocation() {
        var arms = new LimbJointMotionTest[6];
        for (int a=0;a<6;a++) {
            var arm = new LimbJointMotionTest(LimbKinematics.lineHinges(new int[]{1,4,7,10,13,16}),19);
            arm.obstacle = new double[]{0,-3,-20,22,-2.85,20};
            arm.peers = new double[][]{{8,0,3,UNIT,11,0,3},{11,0,3,UNIT,14,0,3}};
            arms[a] = arm;
        }
        var meter = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        meter.setThreadAllocatedMemoryEnabled(true);
        run(arms,1800);
        int ticks = 2000;
        long start = System.nanoTime(), baseline = meter.getThreadAllocatedBytes(id);
        double sum = run(arms,ticks);
        long bytes = meter.getThreadAllocatedBytes(id)-baseline;
        double ms = (System.nanoTime()-start)/(ticks*1e6);
        System.out.printf(Locale.ROOT,"6 x 6 motion + box + peers: %.4f ms/tick, %.3f B/tick, sum %.4f%n",ms,(double)bytes/ticks,sum);
        check(Double.isFinite(sum) && bytes<ticks,"steady state allocations");
    }

    private static void contact() {
        for (int width:new int[]{1,2,3,5}) {
            var arm=new LimbJointMotionTest(9);
            var solver=arm.motion;
            solver.pose.solve(arm.measured);
            double end=solver.pose.point[1][0];
            solver.radius[0]=UNIT*width;
            arm.obstacle=new double[]{end+.5,-12,-12,end+1.5,12,12};
            double gap=solver.nearest(arm,0);
            check(gap<-.1,"wide cap actually limits reach");
            solver.contactTip=true;
            gap=solver.nearest(arm,0);
            check(Math.abs(gap)<1.e-7,"hand can touch support without penetrating");
            arm.obstacle[0]-=.1;
            gap=solver.nearest(arm,0);
            check(Math.abs(gap+.1)<1.e-7,"hand still cannot pass through wall");
        }
        var brace=LimbTentacleAnchor.brace(10,5,0, 0,64,0, 0,1,0,.3,0);
        double[] f=brace.force(0,64.1,0,0,0,0,100,10);
        check(f[1]>1000 && f[1]<=2500 && f[0]==0 && f[2]==0,"load without burying the hand");
        check(brace.force(0,64.5,0,0,0,0,100,10)[1]==0,"separating hand cannot pull on ground");
        var side=LimbTentacleAnchor.brace(10,5,0,0,64,0,1,0,0,2,0);
        check(side.force(.1,64,0,0,0,0,100,10)[0]==2500,"side brace follows surface normal and cap");
    }

    private static void recovery() {
        var retry=new LimbProbeRetry();
        double[] tip={5,0,0}, root={0,0,0};
        int count=0;
        for (int i=0;i<80;i++) {
            double[] goal={8,0,0};
            boolean moving=retry.guide(goal,tip,root,true,0);
            if (i<3) check(!moving,"no flinch on brief contact");
            if (!moving) continue;
            int step=count++%12;
            if (step<4) check(goal[0]<tip[0] && goal[1]>0,"retreat then lift");
            else check(goal[1]>0 && goal[2]*(count<=12 ? 1 : -1)>0,"alternate arcs");
        }
        check(count==24 && !retry.active(),"two bounded retries");
        boolean moving=false;
        for (int i=0;i<4;i++) moving=retry.guide(new double[]{2,0,6},tip,root,true,0);
        check(moving,"different goal rearms retry");
        retry.reset();
        check(!retry.active() && !retry.guide(tip,tip,root,false,0),"release cancels retry");
    }

    public static void main(String[] args) {
        contact();
        recovery();
        mounted();
        freeMotion();
        thinWall();
        slide();
        buried();
        mixed();
        limits();
        allocation();
        neighbors();
        System.out.println(checks+" joint motion checks passed");
    }
}
