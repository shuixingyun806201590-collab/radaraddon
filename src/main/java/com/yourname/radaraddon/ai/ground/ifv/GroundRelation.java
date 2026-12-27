package com.yourname.radaraddon.ai.ground.ifv;

/** The only positive permission to engage is HOSTILE. */
public enum GroundRelation {
    FRIENDLY, HOSTILE, NEUTRAL;

    static GroundRelation sides(int own, int other) {
        return sides(own, other, false);
    }

    static GroundRelation sides(int own, int other, boolean allied) {
        if (allied) return FRIENDLY;
        if ((own != 1 && own != -1) || (other != 1 && other != -1)) return NEUTRAL;
        return own == other ? FRIENDLY : HOSTILE;
    }
}
