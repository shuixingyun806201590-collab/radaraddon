package com.yourname.radaraddon.client.observer;

/** Keep the last verified frame during streaming gaps. A fresh solve must still clear terrain and hull. */
final class ObserverFrameRecovery {
    private boolean detached, unavailable;
    private long retryAfter;

    boolean begin(long now){
        if(now<retryAfter)return false;
        unavailable=false;
        return true;
    }
    void missingTerrain(){unavailable=true;}
    void missingShip(){detached=true;}
    boolean reacquire(){return detached;}
    boolean missing(){return unavailable;}
    void hold(long now){
        detached|=unavailable;
        retryAfter=now+100_000_000L;
    }
    void accepted(){detached=false;unavailable=false;retryAfter=0;}
}
