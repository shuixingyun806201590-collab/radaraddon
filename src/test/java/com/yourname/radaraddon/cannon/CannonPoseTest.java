package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.tank.TankSelection;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.Test;
import static org.junit.Assert.*;

public class CannonPoseTest {
    @Test public void allFramesRotateAfterLocalShift() {
        assertEquals(10,AircraftCannonProfile.values().length);
        for (var gun:AircraftCannonProfile.values()) for (var facing:Direction.values()) {
            var model=new Vector3f(0,0,-1).rotate(CannonPose.fromNorth(facing));
            Vec3 axis=Vec3.atLowerCornerOf(facing.getNormal());
            assertEquals(0,axis.distanceTo(new Vec3(model.x,model.y,model.z)),1e-6);
            Vec3 right=facing.getAxis().isVertical()?new Vec3(1,0,0):Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
            for(float pitch:new float[]{-.4f,0,.4f}) {
                Vec3 base=new Vec3(28000000.5,76,-19000000.5);
                Vec3 shift=new Vec3(-4.5,.25,4.5);
                Vec3 delta=axis.scale(gun.halfLength/16);
                if(gun==AircraftCannonProfile.BELLY_30) delta=delta.add(0,-2.8/16,0);
                Vec3 tip=delta.add(shift).add(.5,.5,.5);
                CannonPose pose=CannonPose.mounted(base,tip,axis,right,(v,pt)->v.xRot(pitch).yRot(.87f));
                assertEquals(0,pose.tip().distanceTo(base.add(0,.5,0).add(shift.add(delta).xRot(pitch).yRot(.87f))),1e-6);
                assertEquals(0,pose.forward().distanceTo(axis.xRot(pitch).yRot(.87f).normalize()),1e-6);
                assertEquals(0,pose.forward().dot(pose.right()),1e-4);
            }
        }
    }

    @Test public void rotaryFlashesStayCenteredAcrossAllBores() {
        Vec3 center=new Vec3(400,71,-640);
        Vec3 axis=new Vec3(0,.6,-.8), right=new Vec3(1,0,0);
        for (var gun:AircraftCannonProfile.values()) for(int i=0;i<CannonBores.count(gun);i++){
            Vec3 tip=center.add(CannonBores.offset(gun,i,right,right.cross(axis)));
            var packet=new CannonFxPacket(gun,false,ShipAnchorPoint.world(tip.x,tip.y,tip.z),axis,right,Vec3.ZERO,0,1,i);
            assertEquals(0,packet.flashCenter(tip).distanceTo(gun==AircraftCannonProfile.TWIN?tip:center),1e-6);
        }
    }

    @Test public void secondaryTapOrHoldAcrossAllProfiles(){
        assertFalse(TankSelection.anySelected(1,0));
        assertFalse(TankSelection.anySelected(0,5));
        assertFalse(TankSelection.anySelected(4,2));
        assertTrue(TankSelection.anySelected(4,3));
        for(var gun:AircraftCannonProfile.values()){
            var cycle=new CannonCycle(gun);
            for(int i=0;i<gun.spinUp;i++) assertEquals(0,cycle.advance(true,100));
            int n=cycle.advance(true,100);
            assertEquals(gun.volley,n);
            cycle.fired(n);
            assertEquals(0,cycle.advance(false,100));
            assertEquals(0,cycle.spin());
        }
    }
}
