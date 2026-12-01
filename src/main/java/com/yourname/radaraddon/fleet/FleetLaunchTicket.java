package com.yourname.radaraddon.fleet;

/** Receipt for one particular native launch. A lid starting to open is not a fired round. Server thread only. */
public final class FleetLaunchTicket {
    public static final int PENDING=0, FIRED=1, REJECTED=2;
    private int state=PENDING;
    public int state() { return state; }
    void finish(boolean fired) { if(state==PENDING) state=fired?FIRED:REJECTED; }
    public static FleetLaunchTicket rejected() { var t=new FleetLaunchTicket();t.finish(false);return t; }
}
