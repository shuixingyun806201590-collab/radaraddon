package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;

public final class AirCorridorCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        boolean entered = false;
        for (int i = 0; i <= 2000; i++) {
            double speed = i / 10.0;
            entered = AirCorridor.active(entered, speed*speed, 50, 100, 24, true, false);
            check(entered == (i>=500));
            check(!AirCorridor.active(true, speed*speed, 50, 100, 24, true, true));
            check(!AirCorridor.active(true, speed*speed, 50, 100, 24, false, false));
            check(AirCorridor.active(false, speed*speed, 0, 100, 24, true, false) == (i>=1000));
        }
        for(int i=2000; i>=0; i--) {
            double speed = i / 10.0;
            entered = AirCorridor.active(entered, speed*speed, 50, 100, 24, true, false);
            check(entered == (i>=400));
        }
        check(!AirCorridor.active(true,Double.NaN,50,100,24,true,false));
        check(DsAirPilotClaim.tryOnce(7,30));
        check(!DsAirPilotClaim.tryOnce(7,30));
        check(DsAirPilotClaim.driven(7,30));
        check(!DsAirPilotClaim.driven(7,31));
        DsAirPilotClaim.retire(7);
        check(DsAirPilotClaim.tryOnce(7,30));
        System.out.println("AirCorridorCheck PASS");
    }
}
