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
                if (out.edgeX[n] == NONE)
                    out.edgeX[n] = (short) field.surface(mesh,x+half,z,DhGroundFine.guessEdgeX(t,i,j));
            }
            if (j < N && out.hasEdgeZ(i,j)) {
                int n = DhGroundFine.edgeZAt(i,j);
                if (out.edgeZ[n] == NONE)
                    out.edgeZ[n] = (short) field.surface(mesh,x,z+half,DhGroundFine.guessEdgeZ(t,i,j));
            }
        }
        for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) {
            if (!out.split(i,j)) continue;
            int x = x0 + i*cell, z = z0 + j*cell;
            for (int k = 0; k < 4; k++) {
                int u = k&1, v = k>>1;
                int px = x + u*half + quarter, pz = z + v*half + quarter;
                int n = DhGroundFine.subAt(i,j,k);
                int guess = DhGroundFine.guessSub(t,i,j,k);
                int center = out.sub[n] == NONE ? field.surface(mesh,px,pz,guess) : out.sub[n];
                // Analytic quarter-cell extrema between lattice sites. A monotone flank must not
                // grow a staircase, so only raise an unsupported crest above all four neighbours.
                int cap = max4(t.corner(i+u,j+v), t.height(i,j),
                        out.edgeX[DhGroundFine.edgeXAt(i,j+v)], out.edgeZ[DhGroundFine.edgeZAt(i+u,j)]);
                if (field.feature(mesh,px,pz,quarter)) {
                    int r = quarter/2;
                    int peak = max4(field.surface(mesh,px-r,pz,center), field.surface(mesh,px+r,pz,center),
                            field.surface(mesh,px,pz-r,center), field.surface(mesh,px,pz+r,center));
                    if (peak > cap) center = Math.max(center, peak);
                }
                out.sub[n] = (short)center;
            }
        }
        return out;
    }

    static int max4(int a, int b, int c, int d) { return Math.max(Math.max(a,b), Math.max(c,d)); }
}
