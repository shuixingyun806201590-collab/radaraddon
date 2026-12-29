package com.yourname.radaraddon.client.hmd;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import com.yourname.radaraddon.client.ControlCraftCameraCompat;
import com.yourname.radaraddon.client.display.SensorFeedCache.AirborneFeed;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class Probe {
    static final Minecraft mc = Minecraft.MC;
    static final BlockPos seat = VS2ReflectionHelper.SEAT;
    static final BlockPos rack = new BlockPos(16000003,21,32000000);
    static final GuiGraphics graphics = new GuiGraphics();
    static final Font font = new Font();
    static final Vec3 target = new Vec3(260,220,9000);
    static final Vec3 seeker = new Vec3(.13,.07,1).normalize();
    static int frames, largeMismatch, irMismatch, radarMismatch;
    static int holdLargeMismatch, holdSmallMismatch, holdFrames, holdLifeMismatch, renderedWhileHidden;
    static int wrongInput, packetRateErrors, invalidPoseVisible, recoveredMismatch, staticMismatch, badSession;
    static double maxLargeError,maxSmallError;
    static Set<Integer> expiry = new TreeSet<>();
    static int edgeMismatches;
    static AirborneFeed feed;
    static AirbornePylonSnap pylon;

    static void init(boolean ir) {
        AamWarmupClient.reset();
        feed = new AirborneFeed();
        feed.targetPos=target; feed.targetVel=Vec3.ZERO;
        feed.primaryLockedId=ir?0:77;
        pylon=new AirbornePylonSnap(ir,rack);
        HudRadarScope.pylon=pylon; VS2ReflectionHelper.present=true; VS2ReflectionHelper.clientLoaded=true;
        AamWarmupClient.toggle(seat,pylon);
        RadarAddonNetwork.last=null;
        RadarAddonNetwork.sends=0;
    }
    static Vec3 body(double t,int speed) {
        return new Vec3(260+speed*t*.15,200+speed*t*.02,800+speed*t);
    }
    static void scene(double t, int speed, int packetTicks, boolean third, boolean turn) {
        int tick=(int)Math.floor((t*20)+1e-8);
        mc.level.tick=100+tick;
        Vec3 body=body(t,speed);
        // A local mount forward of the camera. Both camera modes have parallax.
        VS2ReflectionHelper.origin=body.add(1.5,1.0,5.0);
        ControlCraftCameraCompat.eye=body.add(third?3:0,third?6:1.7,third?-12:0);
        double x=turn?.26*Math.sin(1.8*t):.14;
        double y=turn?.12*Math.cos(2.1*t):.02;
        VS2ReflectionHelper.nose=new Vec3(x,y,1).normalize();
        feed.radarPos=body((tick/packetTicks)*packetTicks/20.0,speed).add(1.5,1,5);
    }
    static void draw(BlockPos origin, boolean visible) {
        HmdSymbology.rings.clear();
        HmdSymbology.labels.clear();
        AamWarmupClient.tickAndDraw(graphics,font,mc,origin,feed,1,visible);
        if (!visible && !HmdSymbology.rings.isEmpty()) renderedWhileHidden++;
    }
    static int[] projected(Vec3 world) {
        Vec3 displacement=world.subtract(ControlCraftCameraCompat.eye);
        double scale=360/Math.tan(Math.toRadians(35))/displacement.z;
        return new int[] {(int)Math.round(640+displacement.x*scale),(int)Math.round(360-displacement.y*scale)};
    }
    static double err(int index,Vec3 world) {
        if (index>=HmdSymbology.rings.size()) return 9999;
        int[] got=HmdSymbology.rings.get(index), want=projected(world);
        return Math.hypot(got[0]-want[0],got[1]-want[1]);
    }
    static Vec3 mountPin(Vec3 direction) {
        return VS2ReflectionHelper.origin.add(direction.scale(80));
    }
    static void acceptAxis() {
        SetHudCuesPacket p=RadarAddonNetwork.last;
        AamWarmupClient.acceptSeeker(rack,p.seq(),p.session(),(float)seeker.x,(float)seeker.y,(float)seeker.z,false,0,0);
    }
    static void flight(int fps, int speed, int packetTicks, boolean third, boolean turn, boolean ir) {
        init(ir);
        for (int i=0;i<fps*2;i++) {
            scene((double)i/fps,speed,packetTicks,third,turn);
            if (ir) {
                draw(seat,false);
                acceptAxis();
            }
            draw(seat,true);
            frames++;
            double large=err(0,mountPin(VS2ReflectionHelper.nose));
            double small=err(1,ir?mountPin(seeker):target);
            maxLargeError=Math.max(maxLargeError,large); maxSmallError=Math.max(maxSmallError,small);
            if (large>1) largeMismatch++;
            if (small>1 && ir) irMismatch++;
            if (small>1 && !ir) radarMismatch++;
        }
        if (RadarAddonNetwork.sends!=(ir?40:0)) packetRateErrors++;
    }
    static void gap(int fps, boolean ir, boolean hide) {
        init(ir);
        scene(0,550,20,true,true);
        draw(seat,true);
        if (ir) acceptAxis();
        HudRadarScope.pylon=null;
        int firstExpired=-1, lastDataTick=(int)mc.level.tick;
        for (int i=1;i<fps*3;i++) {
            scene((double)i/fps,550,20,true,true);
            draw(seat,!hide);
            int age=(int)mc.level.tick-lastDataTick;
            if (!AamWarmupClient.isWarm() && firstExpired<0) firstExpired=age;
            if (age<39 && !AamWarmupClient.isWarm()) holdLifeMismatch++;
            if (age>42 && AamWarmupClient.isWarm()) holdLifeMismatch++;
            if (!hide && age>=1 && age<10) {
                holdFrames++;
                if (err(0,mountPin(VS2ReflectionHelper.nose))>1) holdLargeMismatch++;
                if (err(1,ir?mountPin(seeker):target)>1) holdSmallMismatch++;
            }
        }
        expiry.add(firstExpired);
        if (RadarAddonNetwork.sends!=(ir?1:0)) packetRateErrors++;
    }
    static void recover(boolean ir) {
        init(ir);
        scene(0,550,20,true,true); draw(seat,true);
        HudRadarScope.pylon=null;
        for(int i=1;i<10;i++){scene(i*.05,550,20,true,true); draw(seat,true);}
        HudRadarScope.pylon=pylon;
        scene(.5,550,20,true,true); draw(seat,true);
        if(ir) {acceptAxis(); draw(seat,true);}
        if(!AamWarmupClient.isWarm() || err(0,mountPin(VS2ReflectionHelper.nose))>1
                ||err(1,ir?mountPin(seeker):target)>1) recoveredMismatch++;
    }
    static void invalidPose() {
        init(true); scene(0,0,20,true,false); draw(seat,true); acceptAxis();
        VS2ReflectionHelper.present=false; draw(seat,true);
        if (!HmdSymbology.rings.isEmpty()) invalidPoseVisible++;
        VS2ReflectionHelper.present=true;
        scene(.075,750,20,true,true);draw(seat,true);
        if(err(0,mountPin(VS2ReflectionHelper.nose))>1 || err(1,mountPin(seeker))>1) recoveredMismatch++;

        AamWarmupClient.reset();
        BlockPos stationary=new BlockPos(16,72,86);
        AamWarmupClient.toggle(stationary,pylon);
        feed.radarPos=Vec3.atCenterOf(stationary); ControlCraftCameraCompat.eye=new Vec3(12,74,81);
        mc.level.tick=300; draw(stationary,true);
        if(err(0,Vec3.atCenterOf(stationary).add(0,0,80))>1) staticMismatch++;
    }
    static void edgeCases() {
        // A missing first pylon sample can precede the first render after X.
        init(true);
        HudRadarScope.pylon=null; scene(.1,400,20,true,true); draw(seat,true);
        if(!AamWarmupClient.isWarm() || err(0,mountPin(VS2ReflectionHelper.nose))>1) edgeMismatches++;

        // A fresh axis is independent from the nose, even with the nose out of frame.
        init(true); scene(.1,400,20,false,false); draw(seat,true); acceptAxis();
        VS2ReflectionHelper.nose=new Vec3(0,0,-1); draw(seat,true);
        if(HmdSymbology.rings.size()!=1 || err(0,mountPin(seeker))>1) edgeMismatches++;

        // If only the direction is outside the field of view, leave the bore ring visible.
        scene(.15,400,20,false,false); draw(seat,false);
        SetHudCuesPacket p=RadarAddonNetwork.last;
        AamWarmupClient.acceptSeeker(rack,p.seq(),p.session(),0,0,-1,false,0,0);
        draw(seat,true);
        if(HmdSymbology.rings.size()!=1 || err(0,mountPin(VS2ReflectionHelper.nose))>1) edgeMismatches++;

        // A stale axis while pylon data is missing collapses back to the moving nose.
        scene(.20,400,20,false,false); draw(seat,false); acceptAxis();
        HudRadarScope.pylon=null;
        scene(.80,400,20,false,true); draw(seat,true);
        if(HmdSymbology.rings.size()!=2 || err(1,mountPin(VS2ReflectionHelper.nose))>1) edgeMismatches++;
        // A seat change with missing pylon data must not carry rings into the next seat.
        draw(new BlockPos(7,8,9),true);
        if(AamWarmupClient.isWarm() || !HmdSymbology.rings.isEmpty()) edgeMismatches++;

        // A world-referenced radar symbol remains valid while the ownship pose is absent.
        init(false);scene(.1,400,20,false,false);draw(seat,true);
        VS2ReflectionHelper.present=false;draw(seat,true);
        if(HmdSymbology.rings.size()!=1 || err(0,target)>1) edgeMismatches++;
    }
    static void staleOwner() {
        init(true);
        scene(0,400,20,true,true); draw(seat,true); acceptAxis();
        // A valid metadata transform persists after the rendered client ship disappears.
        VS2ReflectionHelper.clientLoaded=false;
        scene(.05,400,20,true,true); draw(seat,true);
        if(!HmdSymbology.rings.isEmpty() || !AamWarmupClient.isWarm()) edgeMismatches++;
        VS2ReflectionHelper.clientLoaded=true;
        scene(.075,400,20,true,true); draw(seat,true);
        if(err(0,mountPin(VS2ReflectionHelper.nose))>1 || err(1,mountPin(seeker))>1) edgeMismatches++;
    }
    static void snapshotAndExpiry() {
        init(true);
        scene(0,550,20,true,false); draw(seat,true); acceptAxis();
        // A separate antenna can report its own world position in both normal and held frames.
        scene(.05,550,20,true,false);
        feed.radarPos=new Vec3(-8000,212,7400);
        draw(seat,true); acceptAxis(); draw(seat,true);
        if(err(0,mountPin(VS2ReflectionHelper.nose))>1 || err(1,mountPin(seeker))>1) edgeMismatches++;
        SetHudCuesPacket ack=RadarAddonNetwork.last;
        AamWarmupClient.acceptServer(0,IrCaptureRules.CAPTURED,rack,ack.seq(),ack.session(),"ok");
        HudRadarScope.pylon=null;
        for(int age=1;age<=11;age++){
            scene((age+1)*.05,550,20,true,true);
            feed.radarPos=new Vec3(-8000,212,7400);
            draw(seat,true);
            if(!AamWarmupClient.isWarm() || AamWarmupClient.isLocked()!=(age<=8)) edgeMismatches++;
            Vec3 direction=age<=10 ? seeker : VS2ReflectionHelper.nose;
            if(err(0,mountPin(VS2ReflectionHelper.nose))>1 || err(1,mountPin(direction))>1) edgeMismatches++;
        }
    }
    static void input() {
        init(true); scene(0,350,14,false,true);
        for(int i=0;i<30;i++) draw(seat,i%2==0);
        if(RadarAddonNetwork.sends!=1) packetRateErrors++;
        SetHudCuesPacket p=RadarAddonNetwork.last;
        AamWarmupClient.acceptServer(0,IrCaptureRules.CAPTURED,rack,p.seq(),p.session(),"ok");
        if(!AamWarmupClient.isLocked() || AamWarmupClient.spaceAction()!=2) wrongInput++;
        // Only the rising edge after release is accepted.
        GLFW.key=1;if(AamWarmupClient.pollSpaceEdge(mc)) wrongInput++;
        GLFW.key=0;if(AamWarmupClient.pollSpaceEdge(mc)) wrongInput++;
        GLFW.key=1;if(!AamWarmupClient.pollSpaceEdge(mc)) wrongInput++;
        if(AamWarmupClient.pollSpaceEdge(mc)) wrongInput++;
        GLFW.key=0;
        AamWarmupClient.toggle(seat,pylon);AamWarmupClient.toggle(seat,pylon);
        AamWarmupClient.acceptServer(0,IrCaptureRules.CAPTURED,rack,p.seq(),p.session(),"late");
        if(AamWarmupClient.isLocked()) badSession++;
    }
    static int statusCases, statusMismatches;
    static void status(boolean condition,String caseName) {
        statusCases++;
        if(!condition) {statusMismatches++; System.out.println("status mismatch: "+caseName);}
    }
    static void serverFeedback() {
        init(true); scene(0,400,20,false,false); draw(seat,true);
        SetHudCuesPacket p1=RadarAddonNetwork.last;
        status(HmdSymbology.labels.equals(List.of("等待回执","NO ACK")), "before first reply");
        AamWarmupClient.acceptServer(0,IrCaptureRules.WARMUP,rack,p1.seq(),p1.session(),"WAIT");
        draw(seat,true);
        status(HmdSymbology.labels.equals(List.of("捕获中","WAIT")),"server warmup with no radar cue or axis");
        feed.primaryLockedId=77;
        scene(.45,400,20,false,false); draw(seat,true);
        status(HmdSymbology.labels.equals(List.of("等待回执","NO ACK")),"old warmup with radar cue");
        SetHudCuesPacket p2=RadarAddonNetwork.last;
        AamWarmupClient.acceptServer(0,IrCaptureRules.DENIED,rack,p2.seq(),p2.session(),"DENY seat-far");
        HudRadarScope.pylon=null; draw(seat,true);
        status(HmdSymbology.labels.equals(List.of("挂架观测被拒绝","DENY seat-far")),"reason retained while pylon data is missing");

        init(true); scene(0,400,20,false,false); draw(seat,true);
        p1=RadarAddonNetwork.last;
        // The HUD is hidden for twelve game ticks; the reply arrives just before the next draw.
        scene(.6,400,20,false,false);
        AamWarmupClient.acceptServer(0,IrCaptureRules.WARMUP,rack,p1.seq(),p1.session(),"WAIT");
        acceptAxis(); draw(seat,true);
        status(err(1,mountPin(seeker))<=1,"new direction after no draw");
        status(HmdSymbology.labels.equals(List.of("捕获中","WAIT")),"reply tick independent of last draw");
        p2=RadarAddonNetwork.last;
        AamWarmupClient.acceptSeeker(rack,p2.seq(),p2.session(),.25f,0,1,false,0,0);
        Vec3 wanted=new Vec3(.25,0,1).normalize();
        AamWarmupClient.acceptSeeker(rack,p1.seq(),p1.session(),0,0,-1,false,0,0);
        draw(seat,true); status(err(1,mountPin(wanted))<=1,"late axis cannot hide a newer ring");
        AamWarmupClient.acceptSeeker(rack,p2.seq()+1,p2.session(),0,0,-1,false,0,0);
        draw(seat,true); status(err(1,mountPin(wanted))<=1,"unissued direction dropped");
        AamWarmupClient.acceptSeeker(rack,p2.seq(),p2.session(),0,0,-1,false,0,0);
        draw(seat,true); status(err(1,mountPin(wanted))<=1,"duplicate does not replace display axis");
        scene(1.15,400,20,false,false);
        AamWarmupClient.acceptSeeker(rack,p2.seq(),p2.session(),.25f,0,1,false,0,0);
        draw(seat,true); status(err(1,mountPin(VS2ReflectionHelper.nose))<=1,"duplicate cannot extend freshness");
        SetHudCuesPacket p3=RadarAddonNetwork.last;
        AamWarmupClient.acceptServer(0,IrCaptureRules.CAPTURED,rack,p3.seq(),p3.session(),"ok");
        draw(seat,true);status(HmdSymbology.labels.equals(List.of("LOCK","SPC FIRE")),"actual accepted gate owns LOCK");
        init(true); scene(0,400,20,false,false); draw(seat,true); p1=RadarAddonNetwork.last;
        scene(.6,400,20,false,false);
        AamWarmupClient.acceptServer(0,IrCaptureRules.CAPTURED,rack,p1.seq(),p1.session(),"ok");
        draw(seat,true);
        status(!AamWarmupClient.isLocked() && HmdSymbology.labels.equals(List.of("捕获回执","ok")),
                "late acknowledgement shown without claiming action gate is open");
        SetHudCuesPacket fresh=RadarAddonNetwork.last;
        scene(1.1,400,20,false,false);
        AamWarmupClient.acceptServer(0,IrCaptureRules.WARMUP,rack,fresh.seq(),fresh.session()+1,"other session");
        draw(seat,true);status(HmdSymbology.labels.equals(List.of("等待回执","ACK REJ")),"rejected reply uses receipt tick");
    }
    static int poseChecks, poseFailures;

    static void radarLockPhase(int start, int duration, int speed, boolean listed, boolean inside,
                               boolean loaded, boolean remote, boolean expectLock, String phase) {
        VS2ReflectionHelper.clientLoaded = loaded;
        feed.primaryLockedId = listed ? 77 : 0;
        for (int tick = start; tick < start + duration; tick++) {
            mc.level.tick = 300 + tick;
            // Both aircraft translate together. The radar sample is seven ticks old.
            Vec3 own = new Vec3(400 + speed * tick / 20.0, 240, 600);
            Vec3 radar = remote ? new Vec3(-8000, 180, 7400) : own.add(-speed * .35, 0, 0);
            Vec3 offset = inside ? new Vec3(0, 0, 120) : new Vec3(180, 0, 120);
            VS2ReflectionHelper.origin = own;
            VS2ReflectionHelper.nose = new Vec3(0, 0, 1);
            ControlCraftCameraCompat.eye = own;
            AirborneHmdHud.liveTarget = own.add(offset);
            feed.radarPos = radar;
            feed.targetPos = own.add(-speed * .35, 0, 0).add(offset);
            draw(seat, tick % 2 == 0);
        }
        poseChecks++;
        if (AamWarmupClient.isLocked() != expectLock || AamWarmupClient.fireShipId() != (expectLock ? 77 : 0)) {
            poseFailures++;
            System.out.println("radar pose mismatch: " + phase + ", speed=" + speed + ", remote=" + remote);
        }
    }

    static void radarReacquisition() {
        for (int speed : new int[]{0, 200, 550, 1000}) {
            for (boolean remote : List.of(false, true)) {
                init(false);
                radarLockPhase(0, 3, speed, true, true, true, remote, true, "initial lock");
                radarLockPhase(3, 32, speed, false, true, true, remote, false, "radar track lost");
                radarLockPhase(35, 4, speed, true, false, true, remote, false, "outside ring");
                radarLockPhase(39, 4, speed, true, true, true, remote, true, "same ID inside ring again");
                radarLockPhase(43, 32, speed, true, true, false, remote, false, "seat transform unavailable");
                radarLockPhase(75, 3, speed, true, true, true, remote, true, "seat transform restored");
            }
        }
        // Outside VS client sync there is no live ship. Keep the server-supplied track usable
        // and do not substitute the location of a remote receiving antenna for the ownship.
        init(false);
        AirborneHmdHud.liveTarget = null;
        VS2ReflectionHelper.origin = new Vec3(600, 200, 800);
        VS2ReflectionHelper.nose = new Vec3(0, 0, 1);
        feed.radarPos = new Vec3(-8000, 200, 7500);
        feed.targetPos = VS2ReflectionHelper.origin.add(0, 0, 2000);
        for (int tick = 0; tick < 4; tick++) {
            mc.level.tick = 500 + tick;
            draw(seat, false);
        }
        poseChecks++;
        if (!AamWarmupClient.isLocked() || AamWarmupClient.fireShipId() != 77) {
            poseFailures++;
            System.out.println("radar pose mismatch: packet-only track");
        }
    }

    static void packetOnlyFlight() {
        // A server-only contact at 2 km with a 20-tick radar cadence. Status updates are
        // deliberately more recent than the target list and carry no new position.
        for (int speed : new int[]{200, 550, 1000}) {
            init(false);
            AirborneHmdHud.liveTarget = null;
            VS2ReflectionHelper.nose = new Vec3(0, 0, 1);
            feed.targetVel = new Vec3(speed, 0, 0);
            for (int tick = 0; tick <= 20; tick++) {
                mc.level.tick = 600 + tick;
                AirborneHmdHud.nowMillis = 10000 + tick * 50L;
                feed.observationUpdatedAtMs = 10000L;
                feed.updatedAtMs = AirborneHmdHud.nowMillis;
                VS2ReflectionHelper.origin = new Vec3(speed * tick / 20.0, 200, 600);
                ControlCraftCameraCompat.eye = VS2ReflectionHelper.origin;
                feed.targetPos = new Vec3(0, 200, 2600);
                feed.radarPos = new Vec3(-8000, 210, 7400);
                draw(seat, true);
                if (tick < 2) continue;
                double age = Math.min(.35, tick / 20.0);
                Vec3 expectedPin = feed.targetPos.add(feed.targetVel.scale(age));
                poseChecks++;
                if (!AamWarmupClient.isLocked() || err(1, expectedPin) > 1) poseFailures++;
            }
        }
    }

    static int closeChecks, closeFailures;
    static void checkClose(boolean pass, String name) {
        closeChecks++;
        if (!pass) { closeFailures++; System.out.println("close mismatch: " + name); }
    }

    static void closeContactsAndRack() {
        for (double distance : new double[]{0, .5, 1, 2.9, 7.99, 8, 15.9, 40}) {
            init(false);
            VS2ReflectionHelper.origin = new Vec3(12, 80, 20);
            VS2ReflectionHelper.nose = new Vec3(0, 0, 1);
            feed.radarPos = VS2ReflectionHelper.origin;
            AirborneHmdHud.liveTarget = VS2ReflectionHelper.origin.add(0, 0, distance);
            for (int i = 0; i < 3; i++) { mc.level.tick = 800 + i; draw(seat, false); }
            checkClose(AamWarmupClient.isLocked() == (distance > 0), "radar distance " + distance);
        }
        AirborneHmdHud.liveTarget = null;
        init(true);
        mc.level.rackChunk = true;
        com.yourname.radaraddon.bread.procedures.RackVsLaunch.direction = new net.minecraft.core.Direction(1,0,0);
        Vec3 rackAxis = new Vec3(.2, .05, 1).normalize();
        com.yourname.radaraddon.vs2.VsPhysics.rackAxis = rackAxis;
        for (int i = 0; i < 6; i++) {
            scene(i * .05, 550, 20, true, true);
            if (i == 3) HudRadarScope.pylon = null;
            draw(seat, true);
            Vec3 pin = VS2ReflectionHelper.origin.add(6.1, -.5, 0).add(rackAxis.scale(80));
            checkClose(err(0, pin) <= 1, "interpolated mounted rack at tick " + i);
        }
        mc.level.rackChunk = false;
    }

    public static void main(String[] args) {
        boolean baseline=args[0].equals("baseline");
        if (args[0].equals("candidate")) {
            init(true);
            scene(0, 0, 20, false, false);
            draw(seat, true);
            // 55 degree acquisition is capped at 66% screen height, 2.2 degrees maps to 20 px at 70 FOV.
            if (HmdSymbology.rings.size() != 2 || HmdSymbology.rings.get(0)[2] != 475
                    || HmdSymbology.rings.get(1)[2] != 20) throw new AssertionError("Type 3 search/gate radii");
        }
        for(int fps:new int[]{30,60,144})
            for(int speed:new int[]{0,200,550,1000})
                for(int period:new int[]{14,20})
                    for(boolean third:List.of(false,true))
                        for(boolean turn:List.of(false,true))
                            for(boolean ir:List.of(false,true))
                                flight(fps,speed,period,third,turn,ir);
        for(int fps:new int[]{30,60,144})
            for(boolean ir:List.of(false,true))
                for(boolean hide:List.of(false,true)) gap(fps,ir,hide);
        recover(true); recover(false); invalidPose(); edgeCases(); staleOwner(); snapshotAndExpiry(); input();
        serverFeedback();
        closeContactsAndRack();
        System.out.printf("nearAndRack=%d/%d%n", closeChecks-closeFailures, closeChecks);
        if (args[0].equals("close-baseline") ? closeFailures==0 : args[0].equals("candidate") && closeFailures!=0)
            throw new AssertionError("unexpected close radar or mounted rack geometry");
        radarReacquisition();
        packetOnlyFlight();
        System.out.printf("radarPoseChecks=%d radarPoseFailures=%d%n",poseChecks,poseFailures);
        if (args[0].equals("radar-pose-baseline") ? poseFailures == 0 : args[0].equals("candidate") && poseFailures != 0)
            throw new AssertionError("unexpected radar pose result");
        System.out.printf("statusCases=%d statusMismatches=%d%n",statusCases,statusMismatches);
        System.out.printf("case=%s frames=%d largeErrorFrames=%d irErrorFrames=%d radarErrorFrames=%d maxLargePx=%.2f maxSmallPx=%.2f%n",
                args[0],frames,largeMismatch,irMismatch,radarMismatch,maxLargeError,maxSmallError);
        System.out.printf("holdFrames=%d holdLargeMismatch=%d holdSmallMismatch=%d holdLifeMismatch=%d firstExpiredTicks=%s invalidPoseVisible=%d recoveredMismatch=%d staticMismatch=%d%n",
                holdFrames,holdLargeMismatch,holdSmallMismatch,holdLifeMismatch,expiry,invalidPoseVisible,recoveredMismatch,staticMismatch);
        System.out.printf("edgeCaseMismatches=%d%n",edgeMismatches);
        System.out.printf("packetRateErrors=%d inputErrors=%d oldSessionErrors=%d hiddenDraws=%d%n",packetRateErrors,wrongInput,badSession,renderedWhileHidden);
        if (radarMismatch+packetRateErrors+wrongInput+badSession+renderedWhileHidden+staticMismatch != 0) throw new AssertionError("regression in existing behavior");
        if(args[0].equals("status-baseline") ? statusMismatches==0 : !baseline && statusMismatches!=0)
            throw new AssertionError("unexpected status negative control/result");
        if (baseline) {
            if (largeMismatch==0 || irMismatch==0 || holdLifeMismatch==0 || expiry.size()<2) throw new AssertionError("expected to reproduce baseline defect");
        } else if(largeMismatch+irMismatch+holdSmallMismatch+holdLargeMismatch+holdLifeMismatch+invalidPoseVisible+recoveredMismatch+edgeMismatches!=0 || expiry.size()!=1) {
            throw new AssertionError("HUD fixture regressions");
        }
    }
}
