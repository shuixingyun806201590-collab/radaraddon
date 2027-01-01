package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundWater;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.IntFunction;
import java.util.function.LongFunction;

/** Worker-only plan rasterisation. Reads immutable FarMesh tiles, never a level, chunk or saved data. */
final class DhGroundProxyGeometry implements DhGroundPlan.Sink {
    static final int PAGE = 8192, PAGES = 4, LIGHTS = 4096;
    private static final int RADIUS = 14848, GROUND = 7680;
    private static final int UNKNOWN = Integer.MIN_VALUE;
    private final int[] faces, lamps;
    private final LongFunction<DhGroundTile> lookup;
    final int cx, cz;
    final boolean structures, lights;
    private final boolean polish, roads, buildings;
    // 32m bins cover a fixed 16km square, including the fade/bake margin. No allocation per obstacle.
    private final BitSet occupied;
    private final int[] crowns;
    private int trees;
    // Keep long bridges from consuming the entire city budget. Cache misses too, per build only.
    private static final int STRIP_LIMIT = 10240, SAMPLE_LIMIT = 98304;
    private final DhGroundTile[] recent = new DhGroundTile[DhGroundTile.TIERS];
    private final long[] keys = new long[DhGroundTile.TIERS];
    private int size, lit, attempts, samples, strips, seen;
    private double water;
    boolean missing;

    DhGroundProxyGeometry(int x, int z, boolean structures, boolean lights, LongFunction<DhGroundTile> lookup) {
        this(x,z,structures,lights,lookup,false,structures,false);
    }

    DhGroundProxyGeometry(int x, int z, boolean buildings, boolean lights, LongFunction<DhGroundTile> lookup,
                          boolean polish, boolean roads, boolean woods) {
        cx = x;
        cz = z;
        this.polish = polish;
        this.buildings = buildings;
        this.roads = roads;
        this.structures = buildings || roads;
        occupied = woods && structures ? new BitSet(512 * 512) : null;
        crowns = woods ? new int[PAGE * 4] : null;
        faces = this.structures ? new int[PAGE * PAGES * 4] : null;
        lamps = lights ? new int[LIGHTS * 4] : null;
        this.lights = lights;
        this.lookup = lookup;
    }

    DhGroundProxyGeometry build(DhGroundPlan plan) {
        plan.emit(cx - RADIUS, cz - RADIUS, cx + RADIUS, cz + RADIUS, this);
        return this;
    }

    @Override public boolean buildings() { return buildings; }
    @Override public boolean roads() { return roads; }
    @Override public boolean lights() { return lights; }

    @Override public boolean full() {
        return attempts >= 32768 || ((!structures || size >= faces.length) && (!lights || lit >= lamps.length));
    }

    private int bin(int pos, int centre) {
        // Snap the grid to the world so shifting the bake centre never moves a treeline.
        return Math.max(0, Math.min(511, (pos >> 5) - (centre >> 5) + 256));
    }

    void reserve(int x0, int z0, int x1, int z1, int margin) {
        if (occupied == null) return;
        int a = bin(Math.min(x0,x1)-margin,cx), b = bin(Math.max(x0,x1)+margin,cx) + 1;
        int end = bin(Math.max(z0,z1)+margin,cz);
        for (int z = bin(Math.min(z0,z1)-margin,cz); z <= end; z++) occupied.set(z*512+a, z*512+b);
    }

    boolean reserved(int x, int z) {
        return occupied != null && occupied.get(bin(z,cz)*512 + bin(x,cx));
    }

    void forest(IntFunction<DhGroundLook> looks) {
        if (crowns != null) missing |= DhGroundForest.emit(cx, cz, lookup, looks, this::reserved, this::crown);
    }

    private boolean crown(int x, int z, double y, int rx, int rz, int height, int rgb, int style) {
        if (trees >= crowns.length) return false;
        crowns[trees++] = point(x-rx,z-rz);
        crowns[trees++] = point(x+rx,z+rz);
        crowns[trees++] = heights(y,y+height);
        crowns[trees++] = (rgb & 0xffffff) | ((style & 3) << 24);
        return trees < crowns.length;
    }

    // Page splitting happens in the worker too. No large Java array slicing on the GL thread.
    DhGroundObjectQuads.Data[] finish() {
        var result = new DhGroundObjectQuads.Data[PAGES + (crowns != null ? 2 : 1)];
        for (int i = 0; i * PAGE * 4 < size; i++) {
            int start = i * PAGE * 4;
            result[i] = data(faces, start, Math.min(size, start + PAGE * 4));
        }
        if (lit != 0) result[PAGES] = data(lamps, 0, lit);
        if (trees != 0) result[PAGES + 1] = data(crowns, 0, trees);
        return result;
    }

    private static DhGroundObjectQuads.Data data(int[] words, int from, int to) {
        return new DhGroundObjectQuads.Data(Arrays.copyOfRange(words, from, to), -8192, 8191, true, false);
    }

    private double height(int x, int z) {
        water = Double.NaN;
        if (++samples > SAMPLE_LIMIT) return Double.NaN;
        for (int tier = 0; tier < DhGroundTile.TIERS; tier++) {
            int span = DhGroundTile.size(tier);
            long key = DhGroundTile.key(tier, Math.floorDiv(x, span), Math.floorDiv(z, span));
            if ((seen & (1 << tier)) == 0 || keys[tier] != key) {
                seen |= 1 << tier;
                keys[tier] = key;
                recent[tier] = lookup.apply(key);
            }
            DhGroundTile tile = recent[tier];
            if (tile == null) continue;
            double y = DhGroundMeshMath.surface(tile, x, z, false);
            if (!Double.isFinite(y)) continue;
            if (polish) y = DhGroundColours.height(tile, Math.floorMod(x, span) / (double)tile.cell(),
                    Math.floorMod(z, span) / (double)tile.cell()) + 1;
            int i = Math.floorMod(x, span) / tile.cell(), j = Math.floorMod(z, span) / tile.cell();
            double top = DhGroundWater.face(DhGroundWater.middleTop(tile, i, j));
            if (top > y) water = top;
            return y;
        }
        missing = true;
        return Double.NaN;
    }

    private boolean in(int x, int z, int range) {
        long dx = (long)x - cx, dz = (long)z - cz;
        return Math.abs(dx) <= range && Math.abs(dz) <= range && dx*dx + dz*dz <= (long)range * range;
    }

    boolean bridgeRoom() { return faces != null && size + DhGroundBridgeProxy.MAX_QUADS * 4 <= PAGE * 4; }

    void bridge(int x0, int z0, double y0, int x1, int z1, double y1, int rgb, int kind) {
        face(point(x0,z0),point(x1,z1),heights(y0,y1),rgb,kind);
    }

    private int point(int x, int z) { return ((x - cx) & 65535) | (z - cz) << 16; }
    private static int heights(double a, double b) {
        return ((int)Math.round(a * 4) & 65535) | (int)Math.round(b * 4) << 16;
    }
    private void face(int a, int b, int y, int rgb, int kind) {
        faces[size++] = a;
        faces[size++] = b;
        faces[size++] = y;
        faces[size++] = (rgb & 0xffffff) | kind << 24;
    }
    private void volume(int x0, int z0, int x1, int z1, double low, double high, int wall, int roof) {
        int a = point(x0,z0), b = point(x1,z0), c = point(x1,z1), d = point(x0,z1);
        int y = heights(low, high);
        face(a, c, y, roof, 0);
        face(a, b, y, wall, 1);
        face(b, c, y, wall, 1);
        face(c, d, y, wall, 1);
        face(d, a, y, wall, 1);
    }

    @Override public void box(int x0, int z0, int x1, int z1, int baseY, int h, int wall, int roof) {
        if (++attempts > 32768 || !buildings || size + 20 > faces.length || x1 <= x0 || z1 <= z0 || h < 1) return;
        int x = x0 + (x1 - x0) / 2, z = z0 + (z1 - z0) / 2;
        if (!in(x,z,GROUND) || !in(x0,z0,16000) || !in(x1,z1,16000)) return;
        double ground = height(x,z);
        if (!Double.isFinite(ground) || (baseY == UNKNOWN && Double.isFinite(water))) return;
        double base = baseY == UNKNOWN ? ground : Math.max(ground - 3, Math.min(ground + 5, baseY));
        reserve(x0,z0,x1,z1,24);
        volume(x0,z0,x1,z1, Math.min(ground,base) - 3, base + Math.min(h,160), wall, roof);
    }

    @Override public void strip(int x0, int z0, int x1, int z1, int baseY, int width, int rgb, boolean bridge) {
        if (++attempts > 32768 || !structures || size + 4 > faces.length || width < 1 || (x0 == x1 && z0 == z1)) return;
        if (!in(x0,z0,16000) || !in(x1,z1,16000) || strips >= STRIP_LIMIT || samples >= SAMPLE_LIMIT / 2) return;
        double length = Math.hypot(x1-x0,z1-z0);
        if (polish && !in((x0+x1)>>1,(z0+z1)>>1,GROUND + (int)(length * 0.5) + 1)) return;
        int steps = Math.max(1, Math.min(128, (int)Math.ceil(length / (width >= 20 ? 64 : 32))));
        int ax = x0, az = z0;
        double a = surface(ax, az, baseY, bridge, width);
        for (int i = 1; i <= steps && size + 4 <= faces.length && strips < STRIP_LIMIT; i++) {
            int bx = x0 + Math.round((x1-x0)*(float)i/steps), bz = z0 + Math.round((z1-z0)*(float)i/steps);
            double b = surface(bx, bz, baseY, bridge, width);
            int mx = (ax+bx) >> 1, mz = (az+bz) >> 1;
            if (in(mx,mz,GROUND) && Double.isFinite(a) && Double.isFinite(b) && (ax != bx || az != bz)) {
                double bed = height(mx,mz);
                boolean span = bridge || (width == 9 && baseY == UNKNOWN && Double.isFinite(water));
                if (polish) {
                    reserve(ax,az,bx,bz,24 + width/2);
                    // Endpoint heights must agree between consecutive centreline segments. For wet spans use a
                    // common water datum, and only split a draped strip when the chord would cut through a crest.
                    double middle = Double.isFinite(water) && (span || width < 10) ? water + 5 : bed + 0.75;
                    if (bridge && baseY != UNKNOWN) middle = Math.max(middle,baseY);
                    if (width < 10 && Double.isFinite(middle) && Math.abs(middle - (a+b)*0.5) > 0.8
                            && size + 8 <= faces.length && strips + 2 <= STRIP_LIMIT
                            && (mx != ax || mz != az) && (mx != bx || mz != bz)) {
                        deck(ax,az,mx,mz,a,middle,rgb,width);
                        deck(mx,mz,bx,bz,middle,b,rgb,width);
                    } else deck(ax,az,bx,bz,a,b,rgb,width);
                } else deck(ax,az,bx,bz,a,b,rgb,width);
                if (span && strips + 5 <= STRIP_LIMIT && size + 20 <= faces.length && (i % 2 == 1) && Double.isFinite(bed) && bed + 2 < (a+b)*0.5) {
                    strips += 5;
                    volume(mx-2,mz-2,mx+2,mz+2,bed-1,(a+b)*0.5-0.25,0x77766f,0x797976);
                }
            }
            ax=bx; az=bz; a=b;
        }
    }

    private void deck(int ax, int az, int bx, int bz, double a, double b, int rgb, int width) {
        face(point(ax,az), point(bx,bz), heights(a,b), rgb, 1 + Math.min(200,width));
        strips++;
    }

    private double surface(int x, int z, int base, boolean bridge, int width) {
        double ground = height(x,z);
        if (!Double.isFinite(ground)) return Double.NaN;
        if (polish && width < 10 && Double.isFinite(water)) {
            return base == UNKNOWN || !bridge ? water + 5 : Math.max(water + 5, base);
        }
        if (bridge || (width == 9 && base == UNKNOWN && Double.isFinite(water))) {
            double floor = Double.isFinite(water) ? water + 5 : ground + 0.75;
            return base == UNKNOWN ? floor : Math.max(floor, base);
        }
        return ground + 0.75 + (base == UNKNOWN ? 0.0 : Math.min(2.0,Math.max(0,base-ground)));
    }

    @Override public void light(int x, int z, int y, int rgb, boolean horizon) {
        if (++attempts > 32768 || !lights || lit >= lamps.length || !in(x,z,horizon ? RADIUS : GROUND)) return;
        double ground = height(x,z);
        if (!Double.isFinite(ground)) return;
        double h = y < -1000000 ? ground + Math.min(192, y - UNKNOWN) : Math.min(ground + 192, y);
        h = Math.max(ground + 1.75, h);
        int p = point(x,z);
        lamps[lit++] = p;
        lamps[lit++] = p;
        lamps[lit++] = heights(h,h);
        lamps[lit++] = (rgb & 0xffffff) | (horizon ? 1 << 24 : 0);
    }
}
