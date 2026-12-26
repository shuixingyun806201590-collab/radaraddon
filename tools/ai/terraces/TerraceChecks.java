package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;

import java.io.*;
import java.util.Arrays;
import java.util.Random;

import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.*;

public final class TerraceChecks {
    private static final int MIDDLE = (STRIDE + 1) * 15;

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void contours() {
        TerraceProfile grid = new TerraceProfile();
        Arrays.fill(grid.heights, 72);
        grid.measure();
        require(grid.layers(MIDDLE) == 8, "flat");
        for (int x = 0; x < STRIDE; x++) {
            for (int z = 0; z < STRIDE; z++)
                grid.heights[z * STRIDE + x] = x < 10 ? 71 : 72;
        }
        grid.measure();
        for (int n = 1; n <= 8; n++)
            require(grid.layers(15 * STRIDE + 9 + n) == n, "one-eighth ramp " + n);
        grid.heights[MIDDLE + 1] = 70;
        grid.measure();
        require(grid.layers(MIDDLE) == 8, "keep cliff");
        Arrays.fill(grid.heights, 72);
        grid.heights[MIDDLE + 3 + STRIDE] = 71;
        grid.measure();
        require(grid.layers(MIDDLE) == 3, "off-axis contour");
        // Re-evaluate each point with two different 16x16 origins.
        int[] expected = new int[256];
        for (int pass = 0; pass < 2; pass++) {
            int dx = pass * 7, dz = pass * 5;
            for (int z = 0; z < STRIDE; z++) for (int x = 0; x < STRIDE; x++)
                grid.heights[z * STRIDE + x] = 73 + (int) Math.floor(
                        .16 * (x + dx) - .08 * (z + dz) + .7 * Math.sin((x + dx) * .44));
            grid.measure();
            for (int z = 5; z < 16; z++) for (int x = 7; x < 16; x++) {
                int n = grid.layers((z + RADIUS - dz) * STRIDE + x + RADIUS - dx);
                if (pass == 0) expected[z * 16 + x] = n;
                else require(expected[z * 16 + x] == n, "chunk seam");
            }
        }
        long start = 0, sum = 0;
        for (int run = -4000; run < 20000; run++) {
            if (run == 0) start = System.nanoTime();
            grid.heights[MIDDLE] = 74 + (run & 1);
            grid.measure();
            for (int z = RADIUS; z < 16 + RADIUS; z++) for (int x = RADIUS; x < 16 + RADIUS; x++)
                sum += grid.layers(z * STRIDE + x);
        }
        System.out.printf("Height kernel only, 20000 chunks: %.2f us/chunk (checksum %d)%n",
                (System.nanoTime() - start) / 2e7, sum);
    }

    private static void shoreline() {
        TerraceShore shore = new TerraceShore();
        shore.reset();
        shore.source(MIDDLE);
        for (int n = 1; n <= 8; n++) shore.bank(MIDDLE + n);
        shore.bank(MIDDLE - STRIDE - 1);
        shore.source(STRIDE - 1);
        shore.bank(STRIDE);
        shore.connect();
        for (int n = 1; n <= 7; n++) require(shore.wet(MIDDLE + n), "side entry " + n);
        require(!shore.wet(MIDDLE + 8), "bounded source reach");
        require(!shore.wet(MIDDLE - STRIDE - 1), "no diagonal seepage");
        require(!shore.wet(STRIDE), "no row wrap");
        shore.reset();
        shore.source(MIDDLE);
        shore.bank(MIDDLE + 1);
        shore.bank(MIDDLE + STRIDE + 1);
        shore.bank(MIDDLE + 3);
        shore.connect();
        require(shore.wet(MIDDLE + STRIDE + 1), "around corner");
        require(!shore.wet(MIDDLE + 3), "preserve barrier and erase stale flags");
    }

    private static ContinentGuide guide(int version, double[] xs, double[] zs) throws IOException {
        float[] zero = new float[4], none = new float[0];
        ContinentGuide g = new ContinentGuide(version, 42, xs, zs, -16, -16, 2, 2, 16,
                new float[]{1000, 1000, 1000, 1000}, new float[]{.36f,.36f,.36f,.36f},
                zero, zero, zero, zero, none, none, none, none, new int[]{0}, new ContinentLake[0]);
        var buf = new ByteArrayOutputStream();
        g.write(new DataOutputStream(buf));
        var copy = ContinentGuide.read(new DataInputStream(new ByteArrayInputStream(buf.toByteArray())));
        require(copy != null && copy.version == version, "guide roundtrip " + version);
        return copy;
    }

    private static void meadows() {
        TerraceProfile g = new TerraceProfile(FIELD);
        int s = g.stride;
        for (int z = 0; z < s; z++)
            for (int x = 0; x < s; x++) g.heights[z*s+x] = x < FIELD ? 70 : 71;
        g.measure();
        int p = FIELD*(s+1), last = 0, repeated = 0;
        for (int i = 0; i < 16; i++) {
            int h = g.meadow(p+i, 75);
            require(h >= last && h <= last+1, "monotone meadow");
            if (h == last) repeated++;
            last = h;
        }
        require(last == 8 && repeated == 8, "long shoulder");
        g.heights[p-1] = 66;
        g.measure();
        require(g.meadow(p, 75) == 8, "retain cliff");
        for (int run=0;run<64;run++) {
            int[] values = new int[256];
            for (int pass=0;pass<=1;pass++) {
                int dx = pass*7, dz = pass*5;
                for (int z=0;z<s;z++) for (int x=0;x<s;x++)
                    g.heights[z*s+x] = (int)Math.floor(68 + .056*(x+dx) - .021*(z+dz)
                            + .93*Math.sin((x+dx+run)*.074+(z+dz)*.137));
                g.measure();
                for (int z=5;z<16;z++) for (int x=7;x<16;x++) {
                    int v = g.meadow((z+FIELD-dz)*s+x+FIELD-dx,TerraceProfile.shoulder(x+run,z));
                    require(v>0 && v<=8, "layer bounds");
                    if(pass==0) values[z*16+x]=v;
                    else require(values[z*16+x]==v, "meadow seam");
                }
            }
        }
        long start=0,sum=0;
        for(int run=-2000;run<10000;run++){
            if(run==0)start=System.nanoTime();
            g.heights[p+10]=72+(run&1);
            g.measure();
            for(int z=0;z<16;z++)for(int x=0;x<16;x++)
                sum+=g.meadowAt(p+z*s+x, x+run, z);
        }
        System.out.printf("Meadow kernel only, 10000 chunks: %.2f us/chunk (%d)%n",(System.nanoTime()-start)/1e7,sum);
    }

    private static void sea() throws IOException {
        var polygon = CampaignSingleZone.shape(42);
        double[] xs = polygon.xs(), zs = polygon.zs();
        var table = ZoneDistanceTable.build(xs, zs, (x,z) -> CampaignSingleZone.signedDistance(xs,zs,x,z));
        double previous = 0;
        for (int version = 2; version <= ContinentGuide.VERSION; version++) {
            var g = guide(version, xs, zs);
            Object owner = new Object();
            TerrainWorldSnapshot.begin(owner, 42);
            TerrainWorldSnapshot.publish(owner, 42, table, g);
            var s = TerrainWorldSnapshot.capture(owner, 42);
            require(s.table() == table, "unchanged zone table");
            require(s.oceanWidth() == (version >= 5 ? 2000 : 0), "versioned ring");
            double a = ContinentShaping.offset((71 - 128) / 128., -900, -8, -8, g, new double[6]);
            if (version == 4) previous = a;
            if (version < 5) require(s.sea() == table, "legacy boundary");
            else {
                require(Math.abs(previous - a - (version == 5 ? 2. : version <= 7 ? 2.56 : 1.80) / 128.) < 1e-8, "reduce lowland amplitude");
                var random = new Random(95);
                int inside = 0, outer = 0, band = 0;
                double maxError = 0;
                for (int i = 0; i < 100000; i++) {
                    double x = random.nextDouble() * 52000 - 46000;
                    double z = random.nextDouble() * 41000 - 5000;
                    double d = CampaignSingleZone.signedDistance(xs,zs,x,z);
                    double sea = s.sea().distance(x,z);
                    if (d < 2060) { require(sea <= 64, "inner boundary"); inside++; }
                    if (d > 2244) { require(sea >= 240, "outer boundary"); outer++; }
                    if (Math.abs(d - 2000) < 256) {
                        maxError = Math.max(maxError, Math.abs(sea - d + 2000));
                        band++;
                    }
                }
                require(inside > 1000 && outer > 1000 && band > 200 && maxError < 4, "coast accuracy");
                System.out.printf("Ring points %d, max distance error %.2f m, extra %.2f MiB%n",
                        band, maxError, s.sea().bytes()/1048576.);
            }
            TerrainWorldSnapshot.end(owner);
        }
    }

    public static void main(String[] args) throws IOException {
        contours();
        meadows();
        shoreline();
        sea();
        System.out.println("TerraceChecks PASS");
    }
}
