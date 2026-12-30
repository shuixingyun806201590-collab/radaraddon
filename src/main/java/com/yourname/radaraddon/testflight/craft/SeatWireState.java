package com.yourname.radaraddon.testflight.craft;

/** The pilot supplies button levels. Only the server can latch an output on a rising edge. */
final class SeatWireState {
    private SeatWireLayout layout=SeatWireLayout.EMPTY;
    private int pressed,signals;

    SeatWireLayout layout() { return layout; }
    int signals() { return signals; }
    int latched() { return signals & layout.toggleMask(); }

    void restore(SeatWireLayout layout,int saved) {
        this.layout=layout;
        pressed=0;
        signals=saved & layout.toggleMask() & layout.bound();
    }

    int configure(SeatWireLayout next) {
        int before=signals;
        restore(next,latched());
        return before ^ signals;
    }

    int input(int mask) {
        int before=signals;
        int down=mask & layout.bound();
        int toggles=layout.toggleMask();
        signals=(latched() ^ (down & ~pressed & toggles)) | (down & ~toggles);
        pressed=down;
        return before ^ signals;
    }
}
