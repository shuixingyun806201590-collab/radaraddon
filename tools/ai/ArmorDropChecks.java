package com.yourname.radaraddon.campaign;

import static com.yourname.radaraddon.campaign.ArmorDropRules.*;

public final class ArmorDropChecks {
    public static void main(String[] args) {
        for (int degrees=0; degrees<360; degrees++) {
            double x=Math.sin(Math.toRadians(degrees)), z=Math.cos(Math.toRadians(degrees));
            if (!inZone(x*35,z*35,0,0) || inZone(x*37,z*37,0,0)) throw new AssertionError(degrees);
            for (int offset : new int[]{0,6,9,10,12,18,20,23})
                if (!clear(x*offset,z*offset,120,80,320)) throw new AssertionError(degrees+" at "+offset);
            if (clear(x*25,z*25,120,80,320)) throw new AssertionError(degrees);
        }
        if (!clear(-24,0,120,80,320) || clear(Math.nextUp(24d),0,120,80,320)
                || clear(18,18,120,80,320) || clear(Double.NaN,0,120,80,320)) throw new AssertionError("offset");
        if (clear(0,0,119,80,320) || clear(0,0,310,80,320) || inZone(Double.NaN,0,0,0)) throw new AssertionError();
        if (!isTransport(17,17) || isTransport(17,18) || isTransport(0,0) || isTransport(-1,-1)
                || isTransport(0,17)) throw new AssertionError("transport identity");
        if (!blocksDrop(false,false) || blocksDrop(false,true) || blocksDrop(true,false)
                || blocksDrop(true,true)) throw new AssertionError("player protection");
        System.out.println("360 approach directions, clearance, transport identity and player protection passed");
    }
}
