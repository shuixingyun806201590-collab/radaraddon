package com.yourname.radaraddon.campaign.road;

/** Receives construction ops of a section in placement order (lowest y first within a column, fills before pavement). */
public interface RoadOps {
    void op(int x, int y, int z, int kind, int lateral);
}
