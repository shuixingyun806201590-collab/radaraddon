package com.yourname.radaraddon.vs2;

import java.util.List;

/** Island numbers are local to one world and one step. */
record IslandCost(int world, int island, int bodies, List<Long> ships, long nanos, long frameWork) {}
