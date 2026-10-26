package com.yourname.radaraddon.ecs2;

import java.util.List;

/**
 * On-board HUD picture. {@code alert}: 0 none, 1 tracks, 2 inbound, 3 terminal (inbound, TTI &lt; 8 s or
 * inside 1.5 x the inner zone). {@code hitSeq} grows with every confirmed hit (sound edge).
 */
public record Ecs2Hud(int mode, int alert, int pending, long hitSeq, List<EcsHudThreat> threats) {
    public static final int MAX_THREATS = 8;
}
