package com.yourname.radaraddon.client.worldmap;

/** Bounded CPU raster for physical map displays; invalidated by terrain publication as well as camera changes. */
public final class WorldMapRaster {
    public static final int UNKNOWN_COLOR = 0xFF101D27;
    private static final int MAX_SIDE = 384;
    private static final int MAX_TILES = 96;
    private int[] colors = new int[0];
    private int width, height, rasterWidth, rasterHeight;
    private double centerX, centerZ, scale;
    private long revision = Long.MIN_VALUE;
    private boolean valid;

    public void prepare(WorldMapView view, int w, int h) {
        WorldMapEngine engine = WorldMapEngine.INSTANCE;
        long nextRevision = engine.revision();
        if (valid && w == width && h == height && view.camX == centerX && view.camZ == centerZ
                && view.pxPerBlock == scale && nextRevision == revision) return;
        width = w;
        height = h;
        centerX = view.camX;
        centerZ = view.camZ;
        scale = view.pxPerBlock;
        revision = nextRevision;
        rasterWidth = Math.max(1, Math.min(MAX_SIDE, w));
        rasterHeight = Math.max(1, Math.min(MAX_SIDE, h));
        if (colors.length != rasterWidth * rasterHeight) colors = new int[rasterWidth * rasterHeight];
        valid = true;
        if (w <= 0 || h <= 0 || !view.valid()) {
            java.util.Arrays.fill(colors, UNKNOWN_COLOR);
            return;
        }
        int lod = view.chooseLod(w, h);
        // Resolve each visible tile once; per-pixel lookups use arrays rather than boxed map keys.
        WorldMapTile[][] layers = new WorldMapTile[WorldMapCoords.MAX_LOD + 1][];
        int[] startX = new int[layers.length], startZ = new int[layers.length], columns = new int[layers.length];
        int probes = 0;
        for (int layer = WorldMapCoords.MAX_LOD; layer >= lod && probes < MAX_TILES; layer--) {
            int tx0 = WorldMapCoords.tile(floor(centerX - w * .5 / scale), layer);
            int tz0 = WorldMapCoords.tile(floor(centerZ - h * .5 / scale), layer);
            int tx1 = WorldMapCoords.tile(floor(centerX + w * .5 / scale), layer);
            int tz1 = WorldMapCoords.tile(floor(centerZ + h * .5 / scale), layer);
            int cols = Math.min(MAX_TILES, Math.max(1, tx1 - tx0 + 1));
            int rows = Math.min(MAX_TILES, Math.max(1, tz1 - tz0 + 1));
            int count = Math.min(MAX_TILES - probes, cols * rows);
            startX[layer] = tx0;
            startZ[layer] = tz0;
            columns[layer] = cols;
            layers[layer] = new WorldMapTile[count];
            for (int i = 0; i < count; i++) {
                layers[layer][i] = engine.peekResident(layer, tx0 + i % cols, tz0 + i / cols);
                probes++;
            }
        }
        for (int py = 0; py < rasterHeight; py++) {
            int wz = floor(centerZ + ((py + .5) * h / rasterHeight - h * .5) / scale);
            for (int px = 0; px < rasterWidth; px++) {
                int wx = floor(centerX + ((px + .5) * w / rasterWidth - w * .5) / scale);
                colors[py * rasterWidth + px] = sample(layers, startX, startZ, columns, lod, wx, wz);
            }
        }
    }

    public int pixel(int x, int y) {
        if (!valid || width <= 0 || height <= 0 || x < 0 || y < 0 || x >= width || y >= height) return UNKNOWN_COLOR;
        int px = Math.min(rasterWidth - 1, (int) ((long) x * rasterWidth / width));
        int py = Math.min(rasterHeight - 1, (int) ((long) y * rasterHeight / height));
        return colors[py * rasterWidth + px];
    }

    private static int sample(WorldMapTile[][] layers, int[] startX, int[] startZ, int[] columns,
                              int preferred, int wx, int wz) {
        for (int lod = preferred; lod <= WorldMapCoords.MAX_LOD; lod++) {
            if (layers[lod] == null) continue;
            int tx = WorldMapCoords.tile(wx, lod) - startX[lod];
            int tz = WorldMapCoords.tile(wz, lod) - startZ[lod];
            if (tx < 0 || tx >= columns[lod] || tz < 0) continue;
            long index = (long) tz * columns[lod] + tx;
            if (index >= layers[lod].length) continue;
            WorldMapTile tile = layers[lod][(int) index];
            if (tile == null || !tile.hasContent()) continue;
            int lx = WorldMapCoords.pixel(wx, lod), lz = WorldMapCoords.pixel(wz, lod);
            int color = tile.displayColor(lz * WorldMapCoords.TILE + lx);
            if ((color >>> 24) != 0) return color;
        }
        return UNKNOWN_COLOR;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
