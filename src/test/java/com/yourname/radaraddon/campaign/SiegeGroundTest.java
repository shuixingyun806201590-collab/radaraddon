package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import java.util.ArrayList;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeGroundTest {
    private static final int X = -890, Z = 150, R = 96;
    private static final int INVALID = Integer.MIN_VALUE;
    private final CampaignCityData cities = new CampaignCityData();
    private final CityPlan plan = new CityPlan(X, Z, R);

    public SiegeGroundTest() {
        cities.x[0] = X;
        cities.z[0] = Z;
        cities.radius[0] = R;
        cities.ey[0] = 66;
    }

    @Test public void chartWaterVetoesStreetEvenAcrossRasterBoundaries() {
        var heights = cities.heights[0] = new CityHeights(X - 8, Z - 8, 17, 63);
        heights.set(X, Z, 67, INVALID);
        heights.set(X + 2, Z, 68, INVALID);
        heights.set(X, Z - 1, 69, INVALID);
        plan.street.put(CityPlan.cell(X, Z), 69);
        var tiles = new byte[144 * 144];
        tiles[72 * 144 + 72] = 1;
        chart(tiles);
        var ground = new SiegeGround(null, cities, 0, plan);
        assertEquals(INVALID, ground.height(X, Z));
        assertEquals(INVALID, ground.height(X + 1, Z + 1));
        assertEquals(68, ground.height(X + 2, Z));
        assertEquals(69, ground.height(X, Z - 1));
    }

    @Test public void outlinesAndPortPixelsAreNotProofOfDryGround() {
        byte[] tiles = new byte[144 * 144];
        tiles[72 * 144 + 71] = 6;
        tiles[72 * 144 + 73] = 5;
        tiles[72 * 144 + 74] = 7;
        chart(tiles);
        var ground = new SiegeGround(null, cities, 0, null);
        assertEquals(66, ground.height(X, Z));
        assertEquals(INVALID, ground.height(X - 1, Z));
        assertEquals(INVALID, ground.height(X + 2, Z));
        assertEquals(-1, ground.priority(X + 4, Z));
        assertEquals(INVALID, ground.height(X + R, Z));
        assertEquals(INVALID, ground.height(X - R - 48, Z));
        assertEquals(INVALID, ground.height(X, Z + R + 48));
    }

    @Test public void surveyBoundsShallowWaterAndHarbourWorks() {
        var heights = cities.heights[0] = new CityHeights(X, Z, 8, 63);
        for (int dx = 0; dx < 8; dx++) heights.set(X + dx, Z, 66, Integer.MIN_VALUE);
        heights.set(X, Z, 62, 63);
        plan.street.put(CityPlan.cell(X, Z), 66);
        plan.haven.add(CityPlan.cell(X + 1, Z));
        plan.bridge.add(CityPlan.cell(X + 2, Z));
        plan.dock.add(CityPlan.cell(X + 3, Z));
        plan.portWater.add(CityPlan.cell(X + 4, Z));
        heights.blocked.add(CityPlan.cell(X + 5, Z));
        plan.quay.add(CityPlan.cell(X + 6, Z));
        var ground = new SiegeGround(null, cities, 0, plan);
        for (int dx = 0; dx < 6; dx++) assertEquals(INVALID, ground.height(X + dx, Z));
        assertEquals(2, ground.priority(X + 6, Z));
        assertEquals(66, ground.height(X + 6, Z));
        assertEquals(66, ground.height(X + 7, Z));
        assertEquals(INVALID, ground.height(X + 8, Z));
    }

    @Test public void usePavedLevelAndKeepBuildingsOutOfCentres() {
        plan.street.put(CityPlan.cell(X, Z), 71);
        plan.streetKind.put(CityPlan.cell(X, Z), 2);
        plan.street.put(CityPlan.cell(X, Z + 1), 70);
        plan.lots.add(CityPlan.cell(X, Z + 2));
        plan.monument.add(CityPlan.cell(X, Z + 3));
        var ground = new SiegeGround(null, cities, 0, plan);
        assertEquals(71, ground.height(X, Z));
        assertEquals(4, ground.priority(X, Z));
        assertEquals(3, ground.priority(X, Z + 1));
        assertEquals(-1, ground.priority(X, Z + 2));
        assertEquals(-1, ground.priority(X, Z + 3));
        assertEquals(INVALID, ground.height(X, Z + 4));
    }

    @Test public void coastalChartAndSurveyKeepBothBasesOffTheDetachedIsland() {
        int r = cities.radius[0] = 200;
        var town = new CityPlan(X, Z, r);
        var survey = cities.heights[0] = new CityHeights(X - r, Z - r, 2 * r + 1, 63);
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            boolean main = dx < 70 - dz / 5 && dz < 85;
            boolean island = dx > 120 && Math.abs(dz) < 65;
            survey.set(X + dx, Z + dz, main || island ? 66 : 48, main || island ? INVALID : 63);
            if (main && (Math.abs(dx) < 4 || Math.abs(dz) < 4))
                town.street.put(CityPlan.cell(X + dx, Z + dz), 66);
        }
        cities.charts[0] = OperationAtlas.tile(town, survey);
        var ground = new SiegeGround(null, cities, 0, town);
        var layout = SiegeSeeds.layout(ground, X, Z, r, 0);
        assertNotNull(layout);
        assertTrue(layout.zones.size() >= 3);
        var all = new ArrayList<>(layout.zones);
        all.add(layout.friendly);
        all.add(layout.enemy);
        for (var point : all) {
            assertFalse(survey.wet(point.x, point.z));
            assertTrue(point.x - X < 70 - (point.z - Z) / 5);
            assertTrue(layout.connected(ground, point.x, point.z));
            assertEquals(66, point.level);
        }
    }

    private void chart(byte[] tiles) {
        var chart = cities.charts[0] = new CompoundTag();
        chart.putInt("extent", R + 48);
        chart.putByteArray("tile", tiles);
    }
}
