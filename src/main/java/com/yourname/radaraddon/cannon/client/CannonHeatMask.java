package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;

/** Model coordinates are north-facing (muzzle at negative Z), 16 texture pixels per block. */
final class CannonHeatMask {
    private CannonHeatMask() {}

    static int part(AircraftCannonProfile gun) {
        return switch (gun) {
            case BELLY_30 -> 3;
            case ROTARY_20, HEAVY, SINGLE_40, SINGLE_57, SINGLE_75 -> 1;
            default -> 0;
        };
    }

    static boolean sameTube(AircraftCannonProfile gun,float minX,float maxX) {
        return gun!=AircraftCannonProfile.TWIN || minX>=.5f || maxX<=.5f;
    }

    static boolean accepts(AircraftCannonProfile gun,float x,float y) {
        float dx=x*16-8, dy=y*16-(gun==AircraftCannonProfile.BELLY_30 ? 5.2f : 8);
        if (gun==AircraftCannonProfile.TWIN) dx=Math.abs(dx)-1.7f;
        float r=dx*dx+dy*dy;
        // Annuli leave the central spindle and clamp bridges cold. No material or face-order dependency.
        return switch (gun) {
            case HMG_127 -> r<=1.2f*1.2f;
            case SINGLE_20, TWIN -> r<=1.23f*1.23f;
            case SINGLE_30 -> r<=1.73f*1.73f;
            case ROTARY_20 -> r>=.8f*.8f && r<=1.93f*1.93f;
            case HEAVY -> r>=1.45f*1.45f && r<=3.504f*3.504f;
            case SINGLE_40 -> r<=1.61f*1.61f;
            case SINGLE_57 -> r<=1.81f*1.81f;
            case SINGLE_75 -> r<=2.48f*2.48f;
            case BELLY_30 -> r<=1.39f*1.39f;
        };
    }

    static float weight(AircraftCannonProfile gun,float x,float y,float z) {
        if (!accepts(gun,x,y)) return 0;
        float root=switch (gun) {
            case HMG_127 -> 18;
            case SINGLE_20 -> 20;
            case SINGLE_30 -> 21;
            case TWIN -> 19;
            case ROTARY_20, SINGLE_40 -> 22;
            case HEAVY -> 26;
            case SINGLE_57 -> 32;
            case SINGLE_75 -> 38;
            case BELLY_30 -> 0;
        };
        float u=Math.min(1,Math.max(0,(root-z*16)/(root-8+(float)gun.halfLength)));
        return u*u*(3-2*u);
    }

    static float intensity(float h) {
        if (!(h>.30f)) return 0;
        if (h<.65f) return .27f*((h-.30f)/.35f);
        if (h<.90f) return .27f+.35f*((h-.65f)/.25f);
        return .62f+.30f*Math.min(1,(h-.90f)/.10f);
    }

    static int colour(float h) {
        if (h<=.30f) return 0x6B1208;
        if (h<=.65f) return interpolate(0x6B1208,0xC8280A,(h-.30f)/.35f);
        if (h<=.90f) return interpolate(0xC8280A,0xF25514,(h-.65f)/.25f);
        return interpolate(0xF25514,0xFF9A2E,Math.min(1,(h-.90f)/.10f));
    }

    private static int interpolate(int a,int b,float t) {
        int rgb=0;
        for(int i=0;i<=16;i+=8) {
            int v=(a>>i)&255;
            rgb|=(v+Math.round((((b>>i)&255)-v)*t))<<i;
        }
        return rgb;
    }
}
