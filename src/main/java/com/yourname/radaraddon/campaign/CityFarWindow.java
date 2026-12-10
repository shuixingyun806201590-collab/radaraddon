package com.yourname.radaraddon.campaign;

/** A city snapshot's exact rectangle, visited one chunk at a time (including negative and unaligned bounds). */
final class CityFarWindow {
    final int x0, z0, size, minCx, minCz, columns, rows;

    CityFarWindow(int x0, int z0, int size) {
        if (!valid(x0, z0, size)) throw new IllegalArgumentException("City far snapshot bounds");
        this.x0 = x0; this.z0 = z0; this.size = size;
        minCx = Math.floorDiv(x0, 16); minCz = Math.floorDiv(z0, 16);
        columns = Math.floorDiv(x0 + size - 1, 16) - minCx + 1;
        rows = Math.floorDiv(z0 + size - 1, 16) - minCz + 1;
    }

    static boolean valid(long x0, long z0, int size) {
        return size >= 1 && size <= 4096 && Math.abs(x0) <= 30_000_000L && Math.abs(z0) <= 30_000_000L
                && x0 + size <= 30_000_001L && z0 + size <= 30_000_001L;
    }

    int chunks() { return columns * rows; }
    int chunkX(int index) { check(index); return minCx + index / rows; }
    int chunkZ(int index) { check(index); return minCz + index % rows; }
    long key(int index) { return (chunkX(index) & 0xffffffffL) | ((long) chunkZ(index) << 32); }
    int lowX(int index) { return Math.max(x0, chunkX(index) * 16); }
    int lowZ(int index) { return Math.max(z0, chunkZ(index) * 16); }
    int width(int index) { return Math.min(x0 + size, chunkX(index) * 16 + 16) - lowX(index); }
    int depth(int index) { return Math.min(z0 + size, chunkZ(index) * 16 + 16) - lowZ(index); }
    int cells(int index) { return width(index) * depth(index); }
    int blockX(int index, int cell) { checkCell(index, cell); return lowX(index) + cell / depth(index); }
    int blockZ(int index, int cell) { checkCell(index, cell); return lowZ(index) + cell % depth(index); }
    private void check(int index) { if (index < 0 || index >= chunks()) throw new IndexOutOfBoundsException("City far chunk"); }
    private void checkCell(int index, int cell) { if (cell < 0 || cell >= cells(index)) throw new IndexOutOfBoundsException("City far column"); }
}
