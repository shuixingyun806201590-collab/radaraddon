package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrackStabilityTest {
    @Test public void commonThrustLimitKeepsSteeringAndContactSigns() {
        for (int sign : new int[]{1,-1}) {
            double[] force={sign*100,sign*60,Double.NaN};
            WheelVehicleSolver.capGiant(force,new double[]{100,100,0},sign*160,80);
            assertEquals(sign*40,force[0]-force[1],1e-9);
            assertEquals(sign*80,force[0]+force[1],1e-9);
            assertTrue(Double.isNaN(force[2]));
            force=new double[]{sign*100,sign*5,-sign*10};
            WheelVehicleSolver.capGiant(force,new double[]{100,50,50},sign*95,30);
            assertArrayEquals(new double[]{sign*40,0,-sign*10},force,1e-9);
        }
    }

    @Test public void crushThresholdsAndDamageCaps() {
        assertEquals(0,TrackCrushService.damage(false,1.19),0);
        assertEquals(0,TrackCrushService.damage(true,.49),0);
        assertEquals(6,TrackCrushService.damage(false,1.2),0);
        assertEquals(14,TrackCrushService.damage(true,.5),0);
        assertEquals(28,TrackCrushService.damage(true,4),0);
        assertEquals(18,TrackCrushService.damage(false,30),0);
        assertEquals(45,TrackCrushService.damage(true,30),0);
    }

    private static final double MASS=50_000;
    private static final WheelVec FORWARD=new WheelVec(0,0,-1);
    private WheelBodyState body(double angle,double vy,double rate) {
        return new WheelBodyState(WheelVec.ZERO,WheelVec.ZERO,WheelFrame.fromQuaternion(0,0,Math.sin(angle*.5),Math.cos(angle*.5)),
                new WheelVec(0,vy,0),new WheelVec(0,0,rate),MASS);
    }

    private WheelSpec[] wheels(WheelKind kind,long deck) {
        WheelSpec[] s=new WheelSpec[8];
        Arrays.fill(s,new WheelSpec(0,WheelVec.ZERO,FORWARD,kind,null,WheelCommand.FREE,100,deck));
        return s;
    }

    @Test public void handlesInversionAndBothRollDirectionsAfterDelay() {
        for(double start:new double[]{Math.PI,Math.PI/2,-Math.PI/2}) {
            var ctrl=new TrackStability();
            var specs=wheels(WheelKind.TRACK_HEAVY,0);
            double angle=start, rate=0, dt=WheelTuning.PHYS_DT;
            for(int k=0;k<480;k++) {
                var response=ctrl.step(body(angle,0,rate),specs,WheelStepResult.empty(8),dt,100);
                assertEquals(0,response.force().length(),0);
                if(k<60)assertEquals(0,response.torque().length(),0);
                double acceleration=response.torque().z/(3*MASS);
                assertTrue(Math.abs(acceleration)<=10.00001);
                rate=(rate+acceleration*dt)*.985;
                angle+=rate*dt;
            }
            assertTrue("failed to right "+angle,Math.cos(angle)>.92);
        }
    }

    @Test public void dropsAndNonTrackedVehiclesNeverGetRightingTorque() {
        for(var specs:List.of(wheels(WheelKind.MAIN_GEAR,0),wheels(WheelKind.TRACK_LIGHT,8),wheels(WheelKind.TRACK_HEAVY,0))) {
            var ctrl=new TrackStability();
            var clean=WheelStepResult.empty(8);
            double vy=specs[0].kind()==WheelKind.TRACK_HEAVY ? -6 : 0;
            for(int k=0;k<200;k++)assertSame(clean,ctrl.step(body(Math.PI,vy,0),specs,clean,.02,100));
        }
    }

    @Test public void capsUpwardKickWithoutChangingDriveOrYaw() {
        var ctrl=new TrackStability();
        var specs=wheels(WheelKind.TRACK_HEAVY,0);
        var raw=new WheelStepResult(new WheelVec(100,MASS*90,-200),new WheelVec(20,500,30),
                null,null,null,null,8,0,0,0);
        var out=ctrl.step(body(0,1,0),specs,raw,.02,100);
        assertEquals(100,out.force().x,0);
        assertEquals(-200,out.force().z,0);
        assertEquals(500,out.torque().y,0);
        assertTrue(out.force().y<MASS*2.65*WheelTuning.G);
        assertTrue(out.torque().x<20 && out.torque().z<30);
        assertTrue(ctrl.step(body(0,-5,0),specs,raw,.02,100).force().y>out.force().y);
    }

    @Test public void steelOnlyBreaksWhenExplicitlyThinAndUnprotected() {
        var bars=new TrackCrushBlock(true,false,false,false,false,true,5,1,false,false,false,true);
        assertTrue(TrackCrush.decide(MASS,12,new TrackCrushBlock[]{bars}).crush());
        assertFalse(TrackCrush.eligible(TrackCrushBlock.of(5,1)));
        assertFalse(TrackCrush.eligible(new TrackCrushBlock(true,false,false,false,false,true,5,1,false,true,false,true)));
        assertFalse(TrackCrush.eligible(new TrackCrushBlock(true,true,false,false,false,true,5,1,false,false,false,true)));
        assertFalse(TrackCrush.eligible(new TrackCrushBlock(true,false,false,false,true,true,5,1,false,false,false,true)));
        assertFalse(TrackCrush.eligible(new TrackCrushBlock(true,false,false,false,false,true,50,1,false,false,false,true)));
    }

    @Test public void protectedBackingBehindBreakableFaceIsSafe() {
        TrackCrushWorld wall=new TrackCrushWorld() {
            public boolean loaded(int x,int y,int z){return true;}
            public boolean solid(int x,int y,int z){return y==0 && (z==0 || z==1);}
            public double top(int x,int y,int z){return solid(x,y,z)?1:0;}
            public TrackCrushBlock block(int x,int y,int z,int n) {
                return new TrackCrushBlock(true,false,false,false,false,solid(x,y,z),2,n,false,z==1);
            }
        };
        var hit=new TrackCrushCandidate(0,0,0,new WheelVec(.5,.5,0),FORWARD,new WheelVec(0,0,15),15,MASS,1);
        var plan=TrackCrushPlan.plan(wall,TrackCrushQueue.forShip(9),1,List.of(hit),1,1,null,null);
        assertTrue(plan.held);
        assertTrue(plan.breaks.isEmpty());
        TrackCrushQueue.forget(9);
    }

    @Test public void stationaryChainsWakeOnMotionDamageSyncAndPeriodicTerrainProbe() {
        Object chain=new Object(), sync=new Object();
        double[] pose=new double[9];
        var rest=new TrackRest();
        int skipped=0;
        for(int i=0;i<70;i++)if(rest.skip(chain,sync,i,pose,1,true))skipped++;
        assertEquals(50,skipped);
        pose[0]+=.001;
        assertFalse(rest.skip(chain,sync,70,pose,1,true));
        for(int i=71;i<87;i++)rest.skip(chain,sync,i,pose,1,true);
        assertFalse(rest.skip(chain,sync,87,pose,2,true));
        for(int i=88;i<104;i++)rest.skip(chain,sync,i,pose,2,true);
        assertFalse(rest.skip(chain,new Object(),104,pose,2,true));
    }
}
