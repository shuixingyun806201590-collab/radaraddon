package com.yourname.radaraddon.vs2;

import jdk.jfr.*;

/** Only allocated during a recording; separates terrain assembly from submission and scheduling stalls. */
@Name("radaraddon.VsAheadTick")
@Label("VS terrain-ahead slow tick")
@Category({"RadarAddon", "Flight"})
@Threshold("20 ms")
@StackTrace(false)
public final class VsAheadTickSample extends Event {
    private static final EventType TYPE=EventType.getEventType(VsAheadTickSample.class);
    public String dimension;
    public long gameTick;
    public int pendingBefore, pendingAfter, fastShips, urgentMissing;
    public long workerSections, inlineSections;
    public double giveMs, askMs, sweepMs;
    public boolean failed;
    public static VsAheadTickSample start(String dimension,long tick,int pending) {
        if(!TYPE.isEnabled()) return null;
        var sample=new VsAheadTickSample();
        sample.dimension=dimension;sample.gameTick=tick;sample.pendingBefore=pending;
        sample.begin();return sample;
    }
    public static boolean enabled() { return TYPE.isEnabled(); }
}
