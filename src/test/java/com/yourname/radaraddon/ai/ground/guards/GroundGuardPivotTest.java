package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class GroundGuardPivotTest {
    private static GroundState hull(double angle,double speed) {
        return new GroundState(0,0,0,Math.toRadians(angle),speed,0,0,0,0,0,0);
    }

    @Test public void turnsEitherWayAndStopsAtAnAngle() {
        for (int sign:new int[]{-1,1}) {
            GroundGuardPivot pivot=new GroundGuardPivot();
            GroundDriver driver=new GroundDriver(GroundModel.placeholder());
            double yaw=0,rate=0;
            for(int t=0;t<180;t++){
                var h=new GroundState(0,0,0,yaw,0,0,rate,0,0,0,0);
                var intent=pivot.hold(t,h,Math.toRadians(sign*90),()->true);
                var output=driver.step(h,intent,0,.05);
                assertEquals(0,output.attempts());
                assertEquals(0,output.left()+output.right(),1e-9);
                if(t==0)assertTrue(output.left()*sign>0);
                rate=(output.left()-output.right())/driver.model().effTrack;
                yaw+=rate*.05;
                if(t>150)assertSame(GroundDriveIntent.STOP,intent);
            }
            assertEquals(sign*60,Math.toDegrees(yaw),4.5);
        }
    }

    @Test public void frontalLockIgnoresSmallAimJitterAcrossNorth() {
        var pivot=new GroundGuardPivot();
        for(int t=0;t<80;t++)assertSame(GroundDriveIntent.STOP,
                pivot.hold(t,hull(179,0),Math.toRadians(t%2==0 ? -179 : 178),()->true));
    }

    @Test public void noTranslationOrEscapeAtWallOrAfterStall() {
        var p=new GroundGuardPivot();
        assertSame(GroundDriveIntent.STOP,p.hold(1,hull(0,0),1,()->false));
        assertSame(GroundDriveIntent.STOP,p.hold(2,hull(0,0),1,()->true));
        p.clear();
        assertSame(GroundDriveIntent.STOP,p.hold(3,hull(0,2),1,()->true));
        for(int t=4;t<30;t++)assertEquals(t<19,p.hold(t,hull(0,0),1,()->true).hasHeading());
    }
}
