package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPressure;
import com.yourname.radaraddon.campaign.front.FrontRoster;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/** Offline regression against the production campaign grid and siege NBT. No client, world or chunk. */
public final class LogisticFrontChecks {
    private static int checks;
    private static void check(boolean pass, String name) {
        checks++;
        if (!pass) throw new AssertionError(name);
    }

    private static void coverage() {
        int previous = 100;
        for (int d = 0; d <= 3000; d++) {
            int score = LogisticSector.coverage(d, 100);
            check(score >= 0 && score <= previous, "monotone " + d);
            check((score >= 70) == (d <= 600) && (score >= 35) == (d <= 1500), "band " + d);
            check(LogisticSector.coverage(d, 50) <= score, "stock " + d);
            previous = score;
        }
        check(LogisticSector.coverage(0, 0) == 0, "empty stock");
        check(LogisticSector.coverage(Math.nextUp(600d), 100) < 70
                && LogisticSector.coverage(Math.nextUp(1500d), 100) < 35, "fractional boundaries");
        check(LogisticSector.coverage(Double.POSITIVE_INFINITY, 100) == 0, "no depot");
        check(LogisticSector.coverage(Double.NaN, 100) == 0, "bad position");
        var sector = new LogisticSector();
        check(sector.morale(0) == 0 && sector.direction(100) == 0, "old world");
        check(!sector.assign(Integer.MAX_VALUE, 0) && !sector.assign(-1, 0) && sector.assign(8, 0), "debit bounds");
        check(sector.direction(34) == -1 && sector.direction(35) == 0 && sector.direction(69) == 0
                && sector.direction(70) == 1, "movement thresholds");
        sector.defeated(0);
        check(sector.reserve == 5 && sector.disruption(0) == 70, "loss and pressure");
        sector.supply = 34;
        check(!sector.muster(1199) && sector.muster(1200) && sector.reserve == 4 && !sector.muster(1200), "single attrition");
        sector.supply = 35;
        check(sector.muster(2400) && sector.reserve == 5, "holding rate");
        sector.supply = 70;
        check(sector.muster(3600) && sector.reserve == 7 && sector.muster(4800) && sector.reserve == 8, "cap on recovery");
        check(sector.disruption(12000) == 35 && sector.disruption(24000) == 0, "campaign-clock expiry");
    }

    private static void pressure() {
        var p = new FrontPressure(123);
        p.update(9000);
        double ally = p.multiplier(true), foe = p.multiplier(false);
        var r = new FrontRoster();
        p.morale(80);
        r.morale(p.morale());
        r.lost(0, 100);
        check(p.multiplier(true) < ally && p.multiplier(false) > foe && r.ready(340, 30), "well supplied");
        p.morale(-80);
        r = new FrontRoster();
        r.morale(p.morale());
        r.lost(0, 100);
        check(p.multiplier(true) > ally && p.multiplier(false) < foe && !r.ready(500, 30) && r.ready(820, 30), "shortages");
        p.morale(0);
        check(p.kills() == 0 && p.multiplier(true) == ally && p.multiplier(false) == foe, "no artificial kills");
    }

    private static void projection() {
        var fronts = new CampaignFronts();
        var ledger = fronts.logistics;
        var cd = new CampaignCityData();
        cd.state[0] = CampaignCityData.BUILT;
        cd.x[0] = cd.z[0] = 16;
        var region = new CampaignRegion();
        region.x = new double[]{0, 3200, 3200, 0};
        region.z = new double[]{0, 0, 32, 32};
        var grid = new ProvinceGrid(region, null, new int[]{0, 16, 16, 8}, 1);
        grid.cities(1L);
        var sources = List.of(new FrontDepot(16,16,100));
        ledger.assign(0, 12, 1);
        ledger.sample(cd, sources, 1);
        for (int step = 0; step < 30; step++) ledger.move(fronts, 1 + 400L * step, grid, 0, Map.of());
        check(grid.held[0] == 19 && grid.blue.get(18) && !grid.blue.get(19), "stop at first yellow cell");
        for (int cell = 19; cell <= 53; cell++) grid.set(cell, true);
        for (int step = 0; step < 15; step++) ledger.move(fronts, 12001 + 400L * step, grid, 0, Map.of());
        check(grid.held[0] == 47 && grid.blue.get(46) && !grid.blue.get(47), "reverse stops at 35 percent");
        ledger.sample(cd, List.of(new FrontDepot(20,16,10),new FrontDepot(100,16,100)), 19000);
        check(ledger.snapshot(cd,19000).get(0).supply() < 35, "nearest stock controls");
        ledger.sample(cd, List.of(new FrontDepot(16,16,60),new FrontDepot(16,16,95)), 19020);
        check(ledger.snapshot(cd,19020).get(0).supply() == 95, "deterministic equal-distance tie");
    }

    private static void campaign() {
        var data = new CampaignSiegeData();
        var cd = new CampaignCityData();
        cd.state[0] = cd.state[4] = CampaignCityData.BUILT;
        cd.x[0] = cd.z[0] = cd.z[4] = 16;
        cd.x[4] = 784;
        var region = new CampaignRegion();
        region.x = new double[]{0, 800, 800, 0};
        region.z = new double[]{0, 0, 32, 32};
        var grid = new ProvinceGrid(region, null, new int[]{0, 16, 16, 8, 4, 784, 16, 8}, 1);
        grid.cities(1L);
        check(grid.held[0] == 1 && grid.urban.get(0), "city seed");
        var f = data.fronts.logistics;
        var edge = new FrontEdge(0, 4, 384, 0, 384, 32, 1, 6L);
        check(!data.save(new CompoundTag()).contains("frontLogistics"), "empty save");
        var full = List.of(new FrontDepot(16, 16, 100), new FrontDepot(Double.NaN, 16, 60));
        f.sample(cd, full, 20);
        check(f.morale(edge) == 0 && !f.move(data.fronts, 20, grid, 0, Map.of()), "unassigned");
        check(!f.assign(-1, 5, 20) && !f.assign(64, 5, 20) && f.assign(0, 5, 20), "district validation");
        check(f.morale(edge) > 0 && f.snapshot(cd, 20).get(0).supply() == 100, "high pressure");
        check(!f.move(data.fronts, 20, grid, 0, Map.of(1, -2)), "physical opposition");
        check(f.move(data.fronts, 40, grid, 0, Map.of()) && grid.held[0] == 2 && grid.blue.get(1), "advance");
        check(!f.move(data.fronts, 41, grid, 0, Map.of()), "pulse cooldown");
        f.sample(cd, List.of(new FrontDepot(16, 16, 55)), 420);
        check(f.morale(edge) == 0 && !f.move(data.fronts, 420, grid, 0, Map.of()), "medium stalemate");
        f.sample(cd, List.of(), 440);
        check(f.morale(edge) < 0 && f.move(data.fronts, 440, grid, 0, Map.of()) && grid.held[0] == 1, "destroyed FOB");
        check(!f.move(data.fronts, 800, grid, 0, Map.of()) && grid.held[0] == 1, "no automated city capture");
        f.sample(cd, full, 820);
        data.raid.target = 0;
        data.raid.remaining = 0;
        data.raid.end(data, true, 820);
        check(f.snapshot(cd, 820).get(0).suppressedSeconds() == 0, "successful defence");
        data.raid.target = 0;
        data.raid.remaining = 600;
        data.raid.end(data, false, 840);
        f.sample(cd, full, 840);
        var target = f.snapshot(cd, 840).get(0);
        check(target.supply() < 35 && target.suppressedSeconds() == 1200 && target.reserve() == 3, "defeat");
        check(f.snapshot(cd, 840).get(1).supply() < LogisticSector.coverage(768, 100), "nearby supply reduced");
        var loaded = CampaignSiegeData.load(data.save(new CompoundTag()));
        var resume = loaded.fronts.logistics;
        check(resume.snapshot(cd, 840).equals(f.snapshot(cd, 840)), "round trip");
        check(!resume.relieve(cd, 2000, 16, 860) && resume.relieve(cd, 16, 16, 860), "delivery radius");
        resume.sample(cd, full, 860);
        check(resume.snapshot(cd, 860).get(0).supply() >= 35, "airlift restores hold");
        resume.sample(cd, full, 12840);
        check(resume.snapshot(cd, 12840).get(0).supply() == 100, "debuff expired");
        loaded.forget(0);
        check(resume.snapshot(cd, 12840).get(0).reserve() == 0, "resite clears formation");

        var frontier = new CampaignFronts();
        var border = frontier.logistics;
        for (int k = 0; k <= 12; k++) grid.set(k, true);
        check(grid.district[12] == 0 && grid.district[13] == 4, "district boundary");
        border.assign(4, 8, 20);
        border.defeated(4, 40);
        border.sample(cd, List.of(new FrontDepot(400,16,100)), 40);
        check(!border.move(frontier, 40, grid, 0, Map.of()) && grid.blue.get(12),
                "raid in adjacent town cannot dislodge a supplied friendly foothold");
        border.sample(cd, List.of(new FrontDepot(400,16,100)), 24040);
        check(border.move(frontier, 24040, grid, 0, Map.of()) && grid.blue.get(13), "recover into assigned district");
    }

    public static void main(String[] args) {
        coverage();
        pressure();
        projection();
        campaign();
        System.out.println("LogisticFrontChecks PASS " + checks);
    }
}
