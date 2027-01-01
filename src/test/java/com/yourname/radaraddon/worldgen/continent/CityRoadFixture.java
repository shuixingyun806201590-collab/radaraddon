package com.yourname.radaraddon.worldgen.continent;

import java.util.List;

/** Use the package-local, frozen road index from campaign tests. */
public final class CityRoadFixture {
    private CityRoadFixture() {}
    public static ContinentTrunkNet network(TrunkSegment... lines) {
        return new ContinentTrunkNet(List.of(lines));
    }
}
