package com.yourname.radaraddon.vehicle.ladder;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/**
 * One Level's boarding ladders in place of Forge's global part table (BL-4, LadderPartIndex): the tracked ladders (a handful;
 * an array swapped on change, so a query never iterates a list being edited) and their parts by id. Top-level (it is a field
 * on Level).
 */
public final class LadderPartStore {
    static final BoardingLadderEntity[] NONE = new BoardingLadderEntity[0];

    volatile BoardingLadderEntity[] ladders = NONE;
    final Int2ObjectOpenHashMap<BoardingLadderPart> byId = new Int2ObjectOpenHashMap<>();
}
