package com.yourname.radaraddon.campaign.rail;

import java.util.ArrayList;
import java.util.List;

/**
 * RAIL-1: a planned railway line: the track Create gets (straight blocks, the {@code turn=true} ends of each Bezier, the Bezier
 * curves themselves) and the earthworks under and around it (ops by kind, in placement order: lowest first within a column). Pure
 * data, no Minecraft types: the game lays it through CampaignRailBuilder, the checks replay it over the terrain.
 */
public final class RailBuild {
    /** Op kinds. */
    public static final int CLEAR = 0, FILL = 1, FILL_DEEP = 2, BALLAST = 3, SHOULDER = 4, TOPSOIL = 5, DECK = 6, PARAPET = 7, PIER = 8,
            LINING = 9, CROSSING = 10;
    public static final String[] OP_NAMES = {"clear", "fill", "fill-deep", "ballast", "shoulder", "topsoil", "deck", "parapet", "pier", "lining", "crossing"};

    /** x, y, z, kind. */
    public final List<int[]> ops = new ArrayList<>();
    /** Track blocks: x, y, z, heading (its shape, RailGeom.shape), turn (1: the end of a Bezier, its block entity carries the curve). */
    public final List<int[]> track = new ArrayList<>();
    /**
     * Curves, primary end first: ax, ay, az, bx, by, bz (the two end blocks), s1x, s1y, s1z, s2x, s2y, s2z (curve starts, y at the
     * track level), a1x, a1z, a2x, a2z (unit axes into the curve), kind (0 bend, 1 slope).
     */
    public final List<double[]> curves = new ArrayList<>();
    /** The line's centre every ~half block: x, y (track level, fractional on a slope), z, flags (1 viaduct, 2 tunnel, 4 level crossing). */
    public final List<double[]> line = new ArrayList<>();
    /** The route's nodes: x, z, heading, track level, move kind that ended there (0 straight, 1 bend, -1 start). */
    public final List<int[]> nodes = new ArrayList<>();
    public int bends, ramps, viaduct, tunnel, crossings, expanded;
    public double length, worstGrade;
    public boolean reached;
    public final List<String> log = new ArrayList<>();

    /** The track block state string (offline: the checks and the previews). */
    public static String trackState(String block, int heading, boolean turn) {
        return block + "[shape=" + RailGeom.shape(heading) + ",turn=" + turn + ",waterlogged=false]";
    }
}
