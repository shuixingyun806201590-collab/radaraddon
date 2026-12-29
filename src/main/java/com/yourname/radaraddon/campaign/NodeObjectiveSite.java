package com.yourname.radaraddon.campaign;

import java.util.UUID;

final class NodeObjectiveSite {
    transient NodeSiteWork work;
    int x,z,y,attempt,cursor;
    boolean selected,built,lost,blocked;
    transient long conflictSince=-1;
    long effectUntil;
    transient UUID attacker;
    transient long creditUntil;
    boolean contains(int dx, int dz) {
        return selected && Math.abs(dx-x)<=27 && Math.abs(dz-z)<=21;
    }
    void reject() {
        if (cursor!=0 || built) throw new IllegalStateException("Partially placed objective");
        selected=false;
        attempt++;
    }
}
