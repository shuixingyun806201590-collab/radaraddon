package com.yourname.radaraddon.campaign;

/** Local coordinates. The road is in front of the negative Z edge. */
record RoadTargetCell(int x, int y, int z, String block, boolean vital) {}
