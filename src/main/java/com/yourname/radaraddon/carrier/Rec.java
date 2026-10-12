package com.yourname.radaraddon.carrier;

import java.util.ArrayList;
import java.util.List;

final class Rec {
    final int sessionId;
    final int planeId;
    final double targetX, targetY, targetZ;
    final boolean auto;
    final List<String> stateLog = new ArrayList<>();
    final List<Frame> frames = new ArrayList<>();
    int tick;
    int deckIdle;
    String lastState = "";

    Rec(int sessionId, int planeId, double tx, double ty, double tz, boolean auto) {
        this.sessionId = sessionId;
        this.planeId = planeId;
        this.targetX = tx;
        this.targetY = ty;
        this.targetZ = tz;
        this.auto = auto;
    }
}
