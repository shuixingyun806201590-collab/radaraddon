package com.yourname.radaraddon.client.worldmap;

/**
 * 世界图格子：L0 = 256 格 = 16 chunk，1 像素 1 方块。
 * LOD n 覆盖边长 {@code 256 << n}，贴图仍是 256²。无洞穴层。
 */
public final class WorldMapCoords {

    public static final int TILE = 256;
    public static final int CHUNKS = 16;
    public static final int MAX_LOD = 7;
    public static final int PIXELS = TILE * TILE;

    private WorldMapCoords() {}

    public static int span(int lod) {
        return TILE << lod;
    }

    public static int tile(int block, int lod) {
        return Math.floorDiv(block, span(lod));
    }

    public static int pixel(int block, int lod) {
        int s = span(lod);
        return Math.floorMod(block, s) >> lod;
    }

    public static long key(int lod, int rx, int rz) {
        return ((long) (lod & 0xFF) << 56) ^ ((long) rx << 28) ^ (rz & 0xFFFFFFFL);
    }
}
