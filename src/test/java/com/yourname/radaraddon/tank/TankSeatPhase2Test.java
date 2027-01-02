package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.tank.client.TankAim;
import com.yourname.radaraddon.tank.client.TankScopeMotion;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static com.yourname.radaraddon.tank.TankInputPacket.*;
import static org.junit.Assert.*;

public class TankSeatPhase2Test {
    private static final WheelVec SOUTH=new WheelVec(0,0,1);
    private static String source(String file) throws IOException {
        return Files.readString(Path.of("src/main/java/com/yourname/radaraddon",file+".java"));
    }

    @Test public void compensateTwentyTicksOfYawAndPitch() {
        Vec3 target=Vec3.directionFromRotation(-7,17).normalize();
        for(float mounting:new float[]{0,90,-90,180}) {
            TankBreech breech=new TankBreech(TankGunSpec.of(120));
            for(int tick=0;tick<=20;tick++) {
                Quaterniond pose=new Quaterniond().rotateY(-Math.toRadians(45*tick/20.))
                        .rotateX(-Math.toRadians(12*tick/20.)).rotateZ(Math.toRadians(3*tick/20.));
                float ring=TankSeatSessions.ringCommand(pose,target,mounting);
                Vector3d local=pose.transformInverse(new Vector3d(target.x,target.y,target.z));
                breech.aim(new Vec3(local.x,local.y,local.z));
                assertFalse(breech.limited);
                Vector3d composed=new Quaterniond(pose).rotateY(-Math.toRadians(ring))
                        .rotateY(-Math.toRadians(mounting)).rotateX(-Math.toRadians(breech.pitch))
                        .transform(new Vector3d(0,0,1));
                double angle=Math.toDegrees(Math.acos(Math.min(1,composed.dot(target.x,target.y,target.z))));
                assertTrue("tick="+tick+" angle="+angle,angle<.5);
            }
        }
    }

    @Test public void rollingTurnAnchorsInsideTrackToMeasuredSpeed() {
        for (int dir : new int[]{1,-1}) for (int key : new int[]{LEFT,RIGHT}) {
            TankDriveSolver solver=new TankDriveSolver(72000,6,null);
            int pedal=dir>0?FORWARD:BACK;
            for (int tick=0; tick<80; tick++) step(solver,pedal,dir*2,tick);
            for (double speed : new double[]{.1,2,4}) {
                var drive=step(solver,pedal|key,dir*speed,81);
                double inside=dir*((key==RIGHT)==(dir>0)?drive.right():drive.left());
                double d=Math.max(1.8,Math.toRadians(40)*2*(1-speed*.015)*1.65);
                assertEquals(Math.max(-d*.45,speed+.6-d*1.15),inside,1e-6);
                if(speed==.1)assertTrue(inside<0);
                assertTrue(Math.max(dir*drive.left(),dir*drive.right())>speed);
                assertEquals(key==RIGHT,drive.left()>drive.right());
            }
        }
    }

    @Test public void massGearsDamageAndPivot() {
        for(double[] row:new double[][]{{29999,22,10,64,45},{30000,19.5,8,52,36},
                {65000,19.5,8,52,36},{65001,16.5,6,40,28}}) {
            TankDriveSolver solver=new TankDriveSolver(row[0],6,null);
            assertEquals(row[1],solver.forward(),0);
            assertEquals(row[2],solver.reverse(),0);
            assertEquals(row[3],solver.pivot(),0);
            assertEquals(row[4],solver.slew(),0);
            GroundDriveOverride pivot=step(solver,RIGHT,1.79,1);
            assertFalse(pivot.ai());
            assertEquals(-pivot.right(),pivot.left(),1e-6);
            assertEquals(Math.max(2.2,Math.toRadians(row[3])*2*1.75),pivot.left(),1e-6);
            var coast=step(solver,RIGHT,1.8,2);
            assertTrue(coast.left()+coast.right()>0);
            for(int i=1;i<=5;i++) {
                step(solver,UP,0,i);
                assertEquals(Math.min(3,i),solver.gear());
            }
            for(int i=1;i<=6;i++) {
                step(solver,DOWN,0,i+6);
                assertEquals(Math.max(-2,3-i),solver.gear());
            }
            assertEquals(1,step(solver,BRAKE,6,20).brake(),0);
            assertEquals(0,solver.gear());
            assertEquals(1,step(solver,BACK,5,21).brake(),0);
        }
        CompoundTag tuning=new CompoundTag();
        tuning.putDouble("Forward",17);
        tuning.putDouble("Reverse",Double.NaN);
        TankDriveSolver intact=new TankDriveSolver(72000,6,tuning);
        TankDriveSolver damaged=new TankDriveSolver(72000,2,tuning);
        assertEquals(17,intact.forward(),0);
        assertEquals(6,intact.reverse(),0);
        assertTrue(step(intact,FORWARD,0,0).left()>step(damaged,FORWARD,0,0).left());
        GroundDriveOverride car=intact.step(FORWARD|LEFT,4,4,false,true,SOUTH,WheelVec.ZERO,1);
        assertTrue(!car.ai() && car.car() && car.left()<car.right() && car.steer()<0);
    }
    private static GroundDriveOverride step(TankDriveSolver solver,int keys,double speed,int tick) {
        return solver.step(keys,speed,4,true,false,SOUTH,WheelVec.ZERO,tick);
    }

    @Test public void d2LeaveBrakeAndPriority() throws IOException {
        TankDriveSolver solver=new TankDriveSolver(41000,8,null);
        step(solver,UP,0,0);
        step(solver,UP,0,1);
        for(int tick=2;tick<=40;tick++) step(solver,0,8,tick);
        assertEquals(2,solver.gear());
        assertEquals(13,step(solver,0,13,41).left(),.001);
        GroundDriveOverride park=TankDriveSolver.park(SOUTH,41);
        assertTrue(park.parking());
        assertFalse(park.ai());
        assertEquals(1,park.brake(),0);
        assertTrue(Double.isNaN(park.left()) && Double.isNaN(park.right()));
        TurretLease lease=new TurretLease();
        assertTrue(lease.claim(TurretLease.AI,10));
        assertTrue(lease.claim(TurretLease.CREW,11));
        for(int i=12;i<160;i++) {
            assertTrue(lease.claim(TurretLease.HAND,i));
            assertFalse(lease.claim(TurretLease.CREW,i));
            assertFalse(lease.claim(TurretLease.AI,i));
        }
        lease.release(TurretLease.HAND);
        assertTrue(lease.claim(TurretLease.AI,160));
        String solverCode=source("tank/TankDriveSolver");
        assertFalse(solverCode.contains("GroundModel") || solverCode.contains("CampaignKind"));
        assertTrue(source("tank/TankSeatSession").contains("controller.setGroundDrive(TankDriveSolver.park("));
        assertTrue(source("tank/TankSeatSessions").contains("ring.halt(TurretLease.HAND)"));
        assertTrue(source("ai/ground/GroundPilots").contains("TankSeatSessions.driving(sid)"));
    }

    @Test public void tapLatchesButHoldGlidesBack() {
        TankScopeMotion sight = new TankScopeMotion();
        sight.updateHold(true, 0);
        sight.updateHold(false, 239_000_000L);
        assertTrue(sight.engaged());
        assertEquals(1, sight.blend(420_000_000L), 0);
        sight.updateHold(true, 500_000_000L);
        sight.updateHold(false, 501_000_000L);
        assertFalse(sight.engaged());
        assertEquals(0, sight.blend(1_000_000_000L), 0);
        sight.updateHold(true, 1_000_000_000L);
        double atRelease = sight.blend(1_240_000_000L);
        assertTrue(atRelease > 0 && atRelease < 1);
        sight.updateHold(false, 1_240_000_000L);
        assertFalse(sight.engaged());
        assertEquals(atRelease, sight.blend(1_240_000_000L), 0);
        assertEquals(0, sight.blend(1_660_000_000L), 0);
    }

    @Test public void isolatedControlsAndCameraTransitions() throws IOException {
        TankAim camera=new TankAim();
        camera.reset(120,5);
        assertFalse(camera.scoped());
        camera.toggleScope();
        assertTrue(camera.scoped());
        camera.togglePanorama();
        assertTrue(camera.scoped() && camera.panoramic());
        camera.togglePanorama();
        assertTrue(camera.scoped() && !camera.panoramic());
        camera.toggleScope();
        assertFalse(camera.scoped());
        String chase=source("client/vehcam/VehicleChaseCam");
        String ownership=source("client/CameraOwnership");
        assertTrue(chase.contains("!TankSeatClient.fullyScoped()"));
        assertTrue(chase.contains("TankSeatClient.transitioning()"));
        assertTrue(chase.contains("TankSeatClient.shipId()"));
        String detached=ownership.substring(ownership.indexOf("boolean detachedWorldCamera()"));
        assertTrue(detached.contains("TankSeatClient.scoped()") && detached.contains("VehicleChaseCam.active()"));
        String context=source("tank/client/TankKeyContext");
        assertTrue(context.contains("mc.screen == null") && context.contains("instanceof TankSeatEntity"));
        assertTrue(context.contains("other == this"));
        String entity=source("tank/TankSeatEntity");
        assertTrue(entity.contains("TankSeatEntity extends Entity"));
        assertFalse(entity.contains("Seat2Entity") || entity.contains("GunnerSeatOps"));
    }

    @Test public void commandLineRemainsIndependentUntilDesignated() {
        Vec3 original=Vec3.directionFromRotation(1,33).normalize();
        for(int key:new int[]{FREE,CITV}) {
            var search=new TankInputPacket(11,key,14,3,-75,-8);
            assertSame(original,TankSeatSessions.demand(original,search,true));
            var slew=new TankInputPacket(11,key|SLEW,14,3,-75,-8);
            Vec3 switched=TankSeatSessions.demand(original,slew,true);
            assertEquals(-75,TankSeatSessions.bearing(switched),.01);
            assertSame(switched,TankSeatSessions.demand(switched,search,true));
        }
        var absent=new TankInputPacket(11,CITV|SLEW,14,3,-75,-8);
        assertEquals(14,TankSeatSessions.bearing(TankSeatSessions.demand(original,absent,false)),.01);
    }

    @Test public void fourRoundsAndThreeTickSlantRange() {
        for(int caliber:new int[]{105,120,125}) {
            var probe=new Probe(caliber);
            for(int i=0;i<4;i++) {
                int slot=TankSeatSessions.ammoSlot(AMMO1<<i);
                assertEquals(i+1,slot);
                assertEquals(i<3 || caliber==125,TankSeatSessions.select(probe,slot,false));
                if(i<3 || caliber==125) assertEquals(TankAmmoKind.values()[i],probe.selection);
            }
            assertTrue(TankSeatSessions.select(probe,2,true));
            assertTrue(probe.forced);
            assertEquals(TankAmmoKind.HEATFS,probe.selection);
            assertEquals(0,TankSeatSessions.ammoSlot(AMMO1|AMMO4));
            var laser=new TankLaser();
            laser.store(1200,8,101);
            laser.update(103,TankAmmoKind.APFSDS);
            assertEquals(0,laser.range,0);
            laser.update(104,TankAmmoKind.APFSDS);
            assertTrue(laser.lead>0);
            var line=Vec3.directionFromRotation(-4,-17);
            TankSeatSessions.lay(probe,line,laser.range);
            assertEquals(1200,probe.distance,0);
            assertTrue(probe.stable);
            assertSame(line,probe.direction);
            laser.store(1200.1,0,105);
            laser.update(108,TankAmmoKind.APFSDS);
            assertEquals(-1,laser.range,0);
            TankSeatSessions.lay(probe,line,laser.range);
            assertEquals(0,probe.distance,0);
            assertEquals(2,laser.sequence);
        }
    }

    @Test public void packetsRoundTripAndRejectBadAngles() {
        assertFalse(new TankInputPacket(0,0,0,0,0,0).valid());
        assertFalse(new TankInputPacket(1,0,Float.NaN,0,0,0).valid());
        assertFalse(new TankInputPacket(1,0,0,0,0,91).valid());
        assertFalse(new TankInputPacket(1,-1,0,0,0,0).valid());
        FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertFalse(new TankInputPacket(555,0,0,0,0,0,16,0).valid());
            var request=new TankInputPacket(555,SCOPE|AMMO4|UP,-178,29,155,-2,1,2);
            TankInputPacket.encode(request,buf);
            assertEquals(request,TankInputPacket.decode(buf));
            Vec3 seat=new Vec3(7500000.5,74.8,-4532760.3);
            for(boolean optic:new boolean[]{true,false}) {
                var packet=new TankStatePacket(555,334,4294967297L,seat,seat.add(0,1,0),seat.add(.1,2,2),seat.add(4,0,0),
                        new Vec3(.6,0,.8),126,90,36,-6,-1,-2,100,80,125,4,2,19,.42f,3.4f,.81f,1200,12,3,true,false,optic,true,!optic,2,16,
                        java.util.List.of(new TankWeaponEntry("a","主",1,1),new TankWeaponEntry("b","主",1,1)),
                        java.util.List.of(new TankWeaponEntry("c","副",2,2)),1,0,"HE",seat.add(1,4,-2),6.5f,78);
                TankStatePacket.encode(packet,buf);
                assertTrue(buf.readableBytes()<200);
                var decoded=TankStatePacket.decode(buf);
                assertEquals(packet.ship(),decoded.ship());
                assertEquals(packet.primaryWeapons(),decoded.primaryWeapons());
                assertEquals(packet.secondaryWeapons(),decoded.secondaryWeapons());
                assertEquals("HE",decoded.loadedShell());
                assertEquals(packet.chasePivot(),decoded.chasePivot());
                assertEquals(6.5f,decoded.chaseRadius(),0);
                assertEquals(78,decoded.coolingPercent());
                assertEquals(1,decoded.primaryIdx());
                assertEquals(packet.seat(),decoded.seat());
                assertTrue((optic?packet.panorama():packet.optic()).distanceTo(decoded.panorama())<1e-5);
                assertEquals(4,decoded.chamber());
                assertEquals(!optic,decoded.horizontalCannon());
                assertEquals(2,decoded.racks());
                assertEquals(16,decoded.wheels());
                assertEquals(2,decoded.selected());
                assertEquals(-2,decoded.gear());
                assertEquals(.81,decoded.heat(),.003);
                assertEquals(.42,decoded.progress(),.003);
                assertTrue(decoded.damaged() && !decoded.limited() && decoded.hasSecondary());
                assertEquals(optic,decoded.hasPanorama());
                assertEquals(0,buf.readableBytes());
            }
            var closed=TankStatePacket.closed(334);
            TankStatePacket.encode(closed,buf);
            assertEquals(closed,TankStatePacket.decode(buf));
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    private static final class Probe implements ITankMainGun {
        final int caliber;
        TankAmmoKind selection;
        boolean forced,stable;
        Vec3 direction;
        double distance;

        Probe(int caliber) { this.caliber=caliber; }
        public int caliber() { return caliber; }
        public Direction facing() { return Direction.SOUTH; }
        public Vec3 pivotWorld() { return Vec3.ZERO; }
        public Vec3 muzzleWorld() { return Vec3.ZERO; }
        public Vec3 directionWorld() { return direction; }
        public void setAimCommand(Vec3 vector,double range,boolean stabilized) {
            direction=vector; distance=range; stable=stabilized;
        }
        public boolean selectAmmoType(TankAmmoKind kind) { selection=kind;return true; }
        public boolean forceAmmoType(TankAmmoKind kind) { forced=true;return selectAmmoType(kind); }
        public boolean requestFire(UUID id) { return false; }
        public TankReloadSnapshot getReloadSnapshot() { return null; }
        public Vec3 getGuidanceBeamSource() { return null; }
    }
}
