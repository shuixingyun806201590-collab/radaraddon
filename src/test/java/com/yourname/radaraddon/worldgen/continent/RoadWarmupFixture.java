package com.yourname.radaraddon.worldgen.continent;

import java.util.List;

/** The constructor and the terrain cut test are package-local to generation. */
public final class RoadWarmupFixture {
    private RoadWarmupFixture() {}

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
