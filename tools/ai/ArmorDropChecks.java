package com.yourname.radaraddon.campaign;

import static com.yourname.radaraddon.campaign.ArmorDropRules.*;

public final class ArmorDropChecks {
    public static void main(String[] args) {
        for (int degrees=0; degrees<360; degrees++) {
            double x=Math.sin(Math.toRadians(degrees)), z=Math.cos(Math.toRadians(degrees));
            if (!inZone(x*35,z*35,0,0) || inZone(x*37,z*37,0,0)) throw new AssertionError(degrees);
            if (!clear(x*8,z*8,120,80,320) || clear(x*10,z*10,120,80,320)) throw new AssertionError(degrees);
        }
        if (clear(0,0,119,80,320) || clear(0,0,310,80,320) || inZone(Double.NaN,0,0,0)) throw new AssertionError();
        System.out.println("360 approach directions and altitude limits passed");
    }
}
