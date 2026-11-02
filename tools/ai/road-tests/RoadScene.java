import com.yourname.radaraddon.campaign.road.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Synthetic terrain for the RD-1 checks: a seeded fBm height field with optional river, canyon, sea, forest, village and player
 * base. Implements both planner terrain (RoadTerrain) and builder ground (RoadGroundProbe). Coordinates 0..size-1.
 */
public final class RoadScene implements RoadTerrain, RoadGroundProbe {
    public final String name;
    public final int size;
    public final int[] floor, water;      // first free y ignoring water; water surface y (== floor when dry)
    public final Map<Long, Integer> trees = new HashMap<>();   // column -> trunk height
    public final Set<Long> keep = new HashSet<>();
    public final Set<Long> grass = new HashSet<>();
    public boolean sandy;                                      // RD-3: the top 6 blocks of ground are sand (fall when unsupported)            // RD-3: a one-block plant on the ground (tall grass), not a tree            // player columns (house walls etc.), full height floor..floor+6
    public final RoadArea area = RoadArea.open();

    /** Fixed footprints (node pads, CITY-2 city discs) as the game's terrain reports them. */
    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }

    public final List<RoadVertex> vertices = new ArrayList<>();
    public final long seed;

    public RoadScene(String name, int size, long seed) {
        this.name = name;
        this.size = size;
        this.seed = seed;
        floor = new int[size * size];
        water = new int[size * size];
    }

    static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    int idx(int x, int z) {
        x = Math.max(0, Math.min(size - 1, x));
        z = Math.max(0, Math.min(size - 1, z));
        return x * size + z;
    }

    // ---- RoadTerrain ----
    @Override public int floor(int x, int z) { return floor[idx(x, z)]; }
    @Override public int surface(int x, int z) { return Math.max(floor[idx(x, z)], water[idx(x, z)]); }
    @Override public boolean blocked(int x, int z) { return x < 0 || z < 0 || x >= size || z >= size || area.blocked(x, z); }

    // ---- RoadGroundProbe ----
    @Override public int classify(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= size || z >= size) return KEEP;
        int f = floor(x, z), s = surface(x, z);
        if (keep.contains(key(x, z)) && y >= f - 1 && y < f + 6) return KEEP;
        if (y < f) return NATURAL;
        if (y < s) return FLUID;
        Integer t = trees.get(key(x, z));
        if (t != null && y < f + t) return PLANT;
        if (y == f && grass.contains(key(x, z))) return PLANT;
        return AIR;
    }
    @Override public boolean falls(int x, int y, int z) {
        if (!sandy || x < 0 || z < 0 || x >= size || z >= size || keep.contains(key(x, z))) return false;
        int f = floor(x, z);
        return y < f && y >= f - 6;
    }
    @Override public boolean tree(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= size || z >= size || keep.contains(key(x, z))) return false;
        int f = floor(x, z);
        Integer t = trees.get(key(x, z));
        return t != null && y >= Math.max(f, surface(x, z)) && y < f + t;
    }
    @Override public int minY() { return 0; }
    @Override public int maxY() { return 319; }

    // ---- generators ----
    static double hash(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xffffff) / (double) 0x1000000;
    }

    static double value(long seed, double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = hash(seed, x0, z0), b = hash(seed, x0 + 1, z0), c = hash(seed, x0, z0 + 1), d = hash(seed, x0 + 1, z0 + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    static double fbm(long seed, double x, double z, double period, int octaves) {
        double sum = 0, amp = 1, norm = 0;
        for (int o = 0; o < octaves; o++) { sum += amp * value(seed + o * 7919, x / period, z / period); norm += amp; amp *= 0.5; period *= 0.5; }
        return sum / norm;
    }

    public RoadScene terrain(int base, double amplitude, double period, int octaves) {
        for (int x = 0; x < size; x++)
            for (int z = 0; z < size; z++) {
                int h = base + (int) Math.round((fbm(seed, x, z, period, octaves) - 0.5) * 2 * amplitude);
                floor[x * size + z] = h;
                water[x * size + z] = h;
            }
        return this;
    }

    /** Sea level: everything under it becomes water. */
    public RoadScene sea(int level) {
        for (int i = 0; i < floor.length; i++) if (floor[i] < level) water[i] = level;
        return this;
    }

    /** Meandering river across the whole scene along z (x = f(z)). */
    public RoadScene river(double centreX, double wander, int halfWidth, int depth) {
        for (int z = 0; z < size; z++) {
            double cx = centreX + Math.sin(z / 180.0) * wander + Math.sin(z / 47.0) * wander * 0.2;
            for (int x = (int) (cx - halfWidth - 3); x <= cx + halfWidth + 3; x++) {
                if (x < 0 || x >= size) continue;
                double d = Math.abs(x - cx);
                int i = x * size + z;
                int level = floor[i];
                if (d <= halfWidth) { floor[i] = level - depth; water[i] = level - 1; }
                else if (d <= halfWidth + 3) { int bank = level - (int) Math.round((halfWidth + 3 - d) / 3.0 * 2); floor[i] = bank; water[i] = bank; }
            }
        }
        return this;
    }

    /** Dry canyon across the scene along z. */
    public RoadScene canyon(double centreX, int halfWidth, int depth) {
        for (int z = 0; z < size; z++) {
            double cx = centreX + Math.sin(z / 260.0) * 60;
            for (int x = (int) (cx - halfWidth - 2); x <= cx + halfWidth + 2; x++) {
                if (x < 0 || x >= size) continue;
                int i = x * size + z;
                double d = Math.abs(x - cx);
                if (d <= halfWidth) { floor[i] -= depth; water[i] = floor[i]; }
            }
        }
        return this;
    }

    public RoadScene forest(double density, int trunk) {
        for (int x = 0; x < size; x++)
            for (int z = 0; z < size; z++)
                if (water[x * size + z] == floor[x * size + z] && hash(seed ^ 77, x, z) < density) trees.put(key(x, z), trunk + (int) (hash(seed ^ 78, x, z) * 3));
                else if (water[x * size + z] == floor[x * size + z] && hash(seed ^ 79, x, z) < 0.3) grass.add(key(x, z));
        return this;
    }

    /** A block of houses: rectangle of KEEP columns with lanes between. */
    public RoadScene village(int x0, int z0, int w, int h) {
        for (int x = x0; x < x0 + w; x++)
            for (int z = z0; z < z0 + h; z++) {
                int cx = (x - x0) % 12, cz = (z - z0) % 12;
                if (cx < 7 && cz < 7) keep.add(key(x, z));
            }
        return this;
    }

    public RoadScene vertex(int id, int x, int z, int kind) {
        vertices.add(new RoadVertex(id, x, z, kind));
        return this;
    }

    public int[] bounds() {
        return new int[]{0, 0, size, size};
    }
}
