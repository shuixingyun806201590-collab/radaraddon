package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.rail.RailGeom;

import java.util.List;

/** The constructor and the terrain cut test are package-local to generation. */
public final class RoadWarmupFixture {
    private RoadWarmupFixture() {}

    public static ContinentTrunkNet grade(int heading,int rise) {
        int steps=(int)Math.floor(31/RailGeom.stepLength(heading));
        int x=RailGeom.DX[heading]*steps;
        int z=RailGeom.DZ[heading]*steps;
        return new ContinentTrunkNet(List.of(new TrunkSegment(-2,0,x-2,z,71,71+rise,0,true,null,TrunkSegment.RAIL)));
    }

    public static ContinentTrunkNet crest() {
        return new ContinentTrunkNet(List.of(
                new TrunkSegment(0,0,14,0,71,73,0,true,null,TrunkSegment.RAIL),
                new TrunkSegment(14,0,31,0,73,73,14,true,null,TrunkSegment.RAIL)));
    }

    public static ContinentTrunkNet ramp() {
        return new ContinentTrunkNet(List.of(new TrunkSegment(-2,0,18,0,71,72,0,true,null,TrunkSegment.RAIL)));
    }

    public static ContinentTrunkNet network() {
        var span = new TrunkBridgeSpan(72,-56,104,-56,75,12,TrunkBridgeSpan.H1);
        var underHill = new TrunkSegment(-1656,8,-40,8,69,69,0,false,null,TrunkSegment.NATIONAL);
        if (!ContinentTrunkNet.covered(underHill,-1496,8,110)) throw new AssertionError("Missing tunnel");
        return new ContinentTrunkNet(List.of(
                new TrunkSegment(8,8,1656,8,73,77,0,false,null,TrunkSegment.RURAL),
                new TrunkSegment(40,40,72,40,72,72,0,false,null,TrunkSegment.HIGHWAY),
                new TrunkSegment(72,-56,104,-56,75,75,0,false,span,TrunkSegment.HIGHWAY),
                new TrunkSegment(-56,-88,-56,-24,74,74,0,true,null,TrunkSegment.RAIL),
                underHill));
    }
}
