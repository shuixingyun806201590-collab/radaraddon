package com.yourname.radaraddon.hullwalk;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared hull walking (PA-1; crew boarding) (card 3.1, review K5): snapshot of a hull's blocks in ship-local cells, filled by the MC side from loaded shipyard blocks
 * only. Pure (no Minecraft types), top-level.
 * <p>
 * Codes: {@code '#'} full solid block (iron doors / iron trapdoors / other mods' doors are recorded as '#'), {@code 'D'} wooden
 * door half, {@code 'T'} wooden trapdoor, {@code 'L'} ladder, {@code 'S'} crew / troop seat (half-height collision: never walked
 * through, only a route's goal), {@code 'H'} any other partial collision (slab, stairs, ...: neither walked through nor stood
 * on), {@code '.'} non-colliding block (carpet-less decoration, torch, ...); a missing cell is air.
 */
public final class ShipCells {
    public static final char AIR = ' ', SOLID = '#', DOOR = 'D', TRAPDOOR = 'T', LADDER = 'L', SEAT = 'S', HALF = 'H', OPEN = '.';

    private final Map<Long, Character> cells = new HashMap<>();
    private int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
    private int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    /** 21 bits per axis, offset 2^20: ship-local cells are small. */
    public static long key(int x, int y, int z) {
        return ((long) (x + (1 << 20)) << 42) | ((long) (y + (1 << 20)) << 21) | (long) (z + (1 << 20));
    }

    public void put(int x, int y, int z, char c) {
        if (c == AIR) {
            cells.remove(key(x, y, z));
            return;
        }
        cells.put(key(x, y, z), c);
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }

    public char at(int x, int y, int z) {
        Character c = cells.get(key(x, y, z));
        return c == null ? AIR : c;
    }

    public int size() {
        return cells.size();
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    public int minX() { return minX; }
    public int minY() { return minY; }
    public int minZ() { return minZ; }
    public int maxX() { return maxX; }
    public int maxY() { return maxY; }
    public int maxZ() { return maxZ; }

    /** The body cannot be in this cell: full or partial collision, or a seat. */
    public boolean blocks(int x, int y, int z) {
        char c = at(x, y, z);
        return c == SOLID || c == HALF || c == SEAT;
    }

    public boolean passable(int x, int y, int z) {
        return !blocks(x, y, z);
    }

    /** Something to stand on: only a full solid block (K5: slabs / stairs are not walked). */
    public boolean floor(int x, int y, int z) {
        return at(x, y, z) == SOLID;
    }

    /** A ladder, or a wooden trapdoor right above a ladder (a hatch: climbable once open, as in vanilla). */
    public boolean climbable(int x, int y, int z) {
        char c = at(x, y, z);
        return c == LADDER || c == TRAPDOOR && at(x, y - 1, z) == LADDER;
    }

    /** Feet cell and head cell free, and a floor below (or on a ladder / hatch). */
    public boolean standable(int x, int y, int z) {
        return passable(x, y, z) && passable(x, y + 1, z) && (floor(x, y - 1, z) || climbable(x, y, z));
    }

    /** Something solid above the head within the hull (a roof, a deck or a lintel). */
    public boolean roofed(int x, int y, int z) {
        for (int yy = y + 2; yy <= maxY; yy++) {
            char c = at(x, yy, z);
            if (c == SOLID || c == HALF) return true;
        }
        return false;
    }

    /** A cabin cell: standable and under a roof (the roof top and the ground around the hull are not cabin). */
    public boolean inside(int x, int y, int z) {
        return standable(x, y, z) && roofed(x, y, z);
    }

    /** Open to the outside: two cells free, no floor under it, nothing solid above it up to the hull top. */
    public boolean outsideOpening(int x, int y, int z) {
        if (blocks(x, y, z) || blocks(x, y + 1, z) || floor(x, y - 1, z)) return false;
        for (int yy = y + 2; yy <= maxY; yy++) {
            char c = at(x, yy, z);
            if (c == SOLID || c == HALF) return false;
        }
        return true;
    }

    /** The door / trapdoor cells a body standing in (x,y,z) occupies (feet and head), which must be open to pass. */
    public boolean needsOpening(int x, int y, int z) {
        char a = at(x, y, z), b = at(x, y + 1, z);
        return a == DOOR || a == TRAPDOOR || b == DOOR || b == TRAPDOOR;
    }
}
