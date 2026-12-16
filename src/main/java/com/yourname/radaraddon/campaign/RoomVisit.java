package com.yourname.radaraddon.campaign;

import java.util.UUID;

/** Temporary window duty. The ordinary assigned post survives the trip. */
final class RoomVisit {
    final UUID focus;
    final RoomWindow window;
    final boolean edge;
    private long verified,started=-1,firstAction=-1,lastAction=-1;
    private int animation;
    boolean returning,stepping;
    private final long assigned;
    private long stepAt=-1;
    boolean current(long now){return verified==now && !returning;}
    void step(long now){stepping=true;stepAt=now;}
    boolean stalled(long now,boolean stuck){
        return !active() && (stepping?now-stepAt>40:now-assigned>600 || stuck && now-assigned>60);
    }
    long resting=-1,backAt=-1;
    int[] retreat;
    RoomVisit(UUID id,RoomWindow window,boolean edge,long now){
        this.focus=id;this.window=window;this.edge=edge;verified=assigned=now;
    }
    boolean active(){return started>=0 && !returning;}
    void arrived(long now,int frame){
        if(started<0){started=now;animation=frame;}
    }
    void update(long now,boolean visible,int frame){
        if(returning)return;
        if(visible)verified=now;
        if(started>=0 && animation!=frame){
            animation=frame;
            lastAction=now;
            if(firstAction<0)firstAction=now;
        }
        if(now-verified>=15 || started>=0 && now-started>=100 ||
                firstAction>=0 && (now-lastAction>=8 || now-firstAction>=30))returning=true;
    }
}
