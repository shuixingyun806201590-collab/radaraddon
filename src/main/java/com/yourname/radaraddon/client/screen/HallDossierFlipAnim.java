package com.yourname.radaraddon.client.screen;

/** One open action per board. The screen keeps this clock through UI resizes. */
final class HallDossierFlipAnim {
    static final int LIFT=120, FLAT=480, INK=580, END=650;
    private long started, day, seen=Long.MIN_VALUE;
    private boolean open;

    boolean start(long now,long board,boolean pending,boolean carried) {
        if (!pending || carried || board==seen || open) return false;
        day=board;
        started=now;
        open=true;
        return true;
    }

    boolean active() { return open; }

    int elapsed(long now) {
        return open ? (int)Math.min(END,Math.max(0,now-started)) : END;
    }

    long finish() {
        open=false;
        return seen=day;
    }

    static float eased(int at,int from,int to) {
        float t=Math.max(0,Math.min(1,(at-from)/(float)(to-from)));
        return t*t*(3-2*t);
    }

    static float fold(int at) {
        return (float)Math.cos(Math.PI*eased(at,LIFT,FLAT));
    }
}
