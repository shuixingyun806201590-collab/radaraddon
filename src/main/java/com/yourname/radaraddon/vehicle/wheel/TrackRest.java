package com.yourname.radaraddon.vehicle.wheel;

/** Compare against the last actual solve. Tiny motion must accumulate instead of being lost per tick. */
final class TrackRest {
    private final double[] frame=new double[9];
    private long shape, tick;
    private int calm;
    private Object owner, network;

    boolean skip(Object chain, Object sync, long time, double[] pose, long geometry, boolean settled) {
        boolean same=owner==chain && network==sync && geometry==shape && time>=tick && time-tick<=8;
        for (int i=0; same && i<9; i++) same=Math.abs(frame[i]-pose[i])<(i<3 ? .0008 : .00006);
        if (!settled || !same) calm=0;
        if (calm>=10 && time-tick<6) return true;
        if (settled && calm<10) calm++;
        owner=chain;
        network=sync;
        tick=time;
        shape=geometry;
        System.arraycopy(pose,0,frame,0,9);
        return false;
    }
}
