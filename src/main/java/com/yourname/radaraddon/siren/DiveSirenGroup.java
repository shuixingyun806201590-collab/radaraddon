package com.yourname.radaraddon.siren;

/** Reset after each world tick. Average the outlet positions, never sum waveforms. */
final class DiveSirenGroup {
    int count;
    double x, y, z;
    float spool;
    private float volume;

    void add(double px, double py, double pz, float speed, float scale) {
        if (!(speed > .01f)) return;
        x += px;
        y += py;
        z += pz;
        count++;
        if (speed > spool || (speed == spool && scale > volume)) {
            spool = speed;
            volume = scale;
        }
    }

    float gain() {
        return count == 0 ? 0 : (float)(volume / Math.sqrt(count));
    }

    void clear() {
        count = 0;
        x = y = z = 0;
        spool = volume = 0;
    }
}
