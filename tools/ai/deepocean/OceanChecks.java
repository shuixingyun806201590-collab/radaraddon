package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.util.Arrays;
import com.yourname.radaraddon.campaign.city.CityBays;
import com.yourname.radaraddon.campaign.city.CityTerrain;

/** Pure guide regression. Run against compiled production classes, never a saved world. */
public final class OceanChecks {
    private static int checks;
    private static void check(boolean pass, String reason) {
        if (!pass) throw new AssertionError(reason);
        checks++;
    }

    private static ContinentGuide guide(int version, int coast) throws IOException {
        float[] dc = new float[32 * 32], grid = new float[dc.length];
        Arrays.fill(dc, coast);
        var g = new ContinentGuide(version, 42, new double[]{0,1,0}, new double[]{0,0,1},
                -512, -512, 32, 32, 32, dc, grid, grid, grid, grid, grid,
                new float[]{0,1}, new float[]{0,0}, new float[]{114,114}, new float[]{63,63},
                new int[]{0,2}, version == 2 ? new ContinentLake[0] :
                new ContinentLake[]{new ContinentLake(300,300,80,80,0,100,15,24,2,1,false)});
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        g.write(new DataOutputStream(bytes));
        var r = ContinentGuide.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(r != null && r.version == version, "guide roundtrip v" + version);
        return r;
    }

    // A sheltered inlet connecting to open sea. Include the shelf break in the detector's search.
    private static CityBays.Harbour port(boolean deep) {
        return CityBays.find(new CityTerrain() {
            public int ground(int x, int z) {
                if (x <= 96 && !(x*x+z*z < 63*63 || (x>0 && Math.abs(z)<26))) return 66;
                return deep && x>384 ? ContinentShaping.bedProfile(x).limit(42) : 42;
            }
            public int water(int x,int z) {return ground(x,z)<62 ? 62 : Integer.MIN_VALUE;}
            public int seaLevel() {return 63;}
        },0,0,512,24);
    }

    public static void main(String[] args) throws IOException {
        check(ContinentGuide.VERSION == 9 && !ContinentGuide.readable(10), "unexpected version");
        for (int version = 2; version <= 8; version++) {
            var g = guide(version, -2000);
            for (int d = -2048; d <= 2048; d++) {
                check(ContinentShaping.oceanBed(g, d, -300, -300) == null, "legacy ocean");
            }
        }
        var g = guide(9, -2000);
        check(ContinentShaping.oceanBed(g, -2048, 0, 0) == null, "river");
        check(ContinentShaping.oceanBed(g, -2048, 300, 300) == null, "lake");
        for (int dc : new int[]{-384,-352,-200,-150,0,200,2000}) {
            check(ContinentShaping.oceanBed(guide(9, dc), -2048, -300, -300) == null, "shelf or inland");
        }
        int last = 76;
        for (int run = 385; run < 4000; run++) {
            var bed = ContinentShaping.bedProfile(run);
            check(bed.high() <= last && bed.high() >= last - 1, "slope");
            check(bed.high() >= -59 && bed.low() <= bed.high(), "cap");
            if (run >= 832) check(bed.limit(60) == -59 && bed.limit(-64) == -59, "abyss");
            if (run <= 832) check(bed.equals(ContinentShaping.oceanBed(g,416-run,-300,-300)), "outer release");
            for (int y = -64; y <= 63; y++) {
                if (y <= bed.low()) check(bed.density(-1,y) > 0, "solid");
                else if (y > bed.high()) check(bed.density(1,y) < 0, "open");
                else check(bed.density(.5,y) == .5, "shelf density");
            }
            last = bed.high();
        }
        for (int d = 32; d <= 2048; d++) check(ContinentShaping.oceanBed(g,d,-300,-300) == null, "islands");
        var oldPort=port(false);
        var newPort=port(true);
        check(oldPort.kind==CityBays.BAY && oldPort.kind==newPort.kind && oldPort.mouthX==newPort.mouthX
                && oldPort.mouthZ==newPort.mouthZ && oldPort.water.equals(newPort.water)
                && oldPort.channel.equals(newPort.channel),"harbour");
        System.out.println("CityBays harbour cells="+newPort.water.size()+" mouth="+newPort.mouthX+","+newPort.mouthZ);
        System.out.println("OceanChecks PASS " + checks + " V2..9, legacy, shores, bounds, water, islands");
    }
}
