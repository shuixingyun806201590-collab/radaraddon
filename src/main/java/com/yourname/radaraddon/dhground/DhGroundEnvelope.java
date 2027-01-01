package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.worldgen.continent.WonderMesh;
import static com.yourname.radaraddon.dhground.DhGroundTile.N;
import static com.yourname.radaraddon.dhground.DhGroundTile.NONE;

/**
 * A second, analytic pass over the immutable centre/corner lattice. No DensityFunction, level,
 * random generator or cross-tile lookup. The same one-cell halo gives neighbouring tiles identical
 * edge flags. The native tier-0 micro-samples, when available, always win over interpolation.
 */
abstract class DhGroundEnvelope {
    abstract boolean feature(WonderMesh mesh, int x, int z, int radius);
    abstract int surface(WonderMesh mesh, int x, int z, int estimate);

    static DhGroundFine refine(DhGroundTile t, DhGroundFine nativeFine, DhGroundEnvelope field, WonderMesh mesh) {
        int cell = t.cell(), half = cell / 2, quarter = cell / 4;
        int x0 = t.tx * t.size(), z0 = t.tz * t.size();
        boolean[] flags = nativeFine == null ? null : nativeFine.split;
        for (int i = -1; i <= N; i++) for (int j = -1; j <= N; j++) {
            if (nativeFine != null && nativeFine.split(i, j)) continue;
            int a = t.corner(i,j), b = t.corner(i+1,j), d = t.corner(i,j+1), e = t.corner(i+1,j+1);
            int m = t.height(i,j);
            int min = Math.min(m, Math.min(Math.min(a,b), Math.min(d,e)));
            if (min == NONE) continue;
            int max = Math.max(m, max4(a,b,d,e));
            int x = x0 + i * cell + half, z = z0 + j * cell + half;
            // Skip broad flat ground and open water. Submerged steep seabeds need no added geometry.
            boolean steep = max > t.sea && max - min > 12;
            if (!steep && !field.feature(mesh,x, z, half)) continue;
            if (flags == null) flags = new boolean[DhGroundFine.F * DhGroundFine.F];
            flags[(i+1)*DhGroundFine.F+j+1] = true;
        }
        if (flags == null) return null;
        DhGroundFine out = nativeFine == null ? new DhGroundFine(flags, DhGroundFine.filled(N*(N+1)),
                DhGroundFine.filled(N*(N+1)), DhGroundFine.filled(4*N*N)) : nativeFine;
        for (int i = 0; i <= N; i++) for (int j = 0; j <= N; j++) {
            int x = x0 + i*cell, z = z0 + j*cell;
            if (i < N && out.hasEdgeX(i,j)) {
                int n = DhGroundFine.edgeXAt(i,j);
                if (out.edgeX[n] == NONE) {
                    int guess = shoulder(t.corner(i,j),t.corner(i+1,j),t.height(i,j-1),t.height(i,j),t.sea,cell);
                    if (guess != NONE) out.edgeX[n] = (short) field.surface(mesh,x+half,z,guess);
                }
            }
            if (j < N && out.hasEdgeZ(i,j)) {
                int n = DhGroundFine.edgeZAt(i,j);
                if (out.edgeZ[n] == NONE) {
                    int guess = shoulder(t.corner(i,j),t.corner(i,j+1),t.height(i-1,j),t.height(i,j),t.sea,cell);
                    if (guess != NONE) out.edgeZ[n] = (short) field.surface(mesh,x,z+half,guess);
                }
            }
        }
        for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
            if (!out.split(i,j)) continue;
            int x = x0 + i*cell, z = z0 + j*cell;
            for (int k = 0; k < 4; k++) {
                int u = k&1, v = k>>1;
                int px = x + u*half + quarter, pz = z + v*half + quarter;
                int n = DhGroundFine.subAt(i,j,k);
                if (out.sub[n] != NONE) continue;
                int a = t.corner(i+u,j+v), b = t.height(i,j);
                int left = out.edgeX[DhGroundFine.edgeXAt(i,j+v)], right = out.edgeZ[DhGroundFine.edgeZAt(i+u,j)];
                int guess = shoulder(a,b,left,right,t.sea,half);
                if (guess == NONE) continue;
                int center = field.surface(mesh,px,pz,guess);
                int cap = max4(a,b,left,right);
                if (field.feature(mesh,px,pz,quarter)) {
                    int r = quarter/2;
                    int x0h = field.surface(mesh,px-r,pz,center), x1h = field.surface(mesh,px+r,pz,center);
                    int z0h = field.surface(mesh,px,pz-r,center), z1h = field.surface(mesh,px,pz+r,center);
                    center = crest(center,cap,r,x0h,x1h,z0h,z1h);
                }
                out.sub[n] = (short)center;
            }
        }
        return out;
    }

    // The two ends and the centres on either side form a diamond. With only the
    // ends in the midpoint estimate an isolated summit turned into a four-sided
    // cone. Widen its shoulder without lowering a measured summit or altering a
    // planar flank. Shared edges see the same halo in both neighbouring tiles.
    static int shoulder(int a,int b,int c,int d,int sea,int cell) {
        if (a == NONE || b == NONE) return a == NONE ? b : a;
        int mean = Math.floorDiv(a+b,2);
        if (Math.min(Math.min(a,b),Math.min(c,d)) <= sea || Math.abs(a+b-c-d) <= 2) return mean;
        int end = Math.max(a,b), side = Math.max(c,d);
        int support = end >= side ? Math.max(Math.min(a,b),side) : Math.max(Math.min(c,d),end);
        int above = Math.max(end,side) - support - Math.max(5,cell/8);
        return above <= 0 ? mean : mean + (end >= side ? above/3 : above*2/5);
    }

    // A lone side probe must not be copied to a different column at full height.
    // Keep exact centre samples and the maximum along ridges supported by two probes.
    static int crest(int center,int cap,int radius,int a,int b,int c,int d) {
        int x = Math.max(a,b), z = Math.max(c,d);
        int peak = Math.max(x,z);
        if (peak <= cap || peak <= center) return center;
        int second = Math.max(Math.min(x,z),Math.max(Math.min(a,b),Math.min(c,d)));
        int support = Math.max(second,center);
        return Math.min(peak,support + Math.max(3,radius*2));
    }

    static int max4(int a, int b, int c, int d) { return Math.max(Math.max(a,b), Math.max(c,d)); }
}
