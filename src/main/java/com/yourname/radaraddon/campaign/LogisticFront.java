package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** Save-local bridge between FOB inventory, the existing front rosters and the operation map.
 * All inputs are server snapshots. This path never asks the world for terrain or a chunk. */
public final class LogisticFront {
    private final LogisticSector[] towns = new LogisticSector[CampaignCityData.SLOTS];
    private final int[] cursors = new int[CampaignCityData.ZONES];
    private final long[] lastMarch = new long[CampaignCityData.ZONES];
    private final List<FrontDepot> sources = new ArrayList<>();
    private long sampled = -1;

    LogisticFront() {
        for (int i = 0; i < towns.length; i++) towns[i] = new LogisticSector();
    }

    private static boolean enabled(CampaignSavedData d) {
        return d.initialized && !d.paused && CampaignCitySiege.enabled(d) && !CampaignPacTest.active(d);
    }

    /** Call once per campaign second, including when the last valid FOB has just been destroyed. */
    public static void refresh(ServerLevel level, Collection<FrontDepot> depots) {
        if (!CampaignRuntime.enabled(level)) return;
        var d = CampaignSavedData.get(level);
        if (!enabled(d)) return;
        var sd = CampaignSiegeData.get(level);
        if (sd.fronts.logistics.sample(CampaignCityData.get(level), depots, d.clock)) sd.setDirty();
    }

    boolean sample(CampaignCityData cd, Collection<FrontDepot> depots, long clock) {
        if (sampled == clock) return false;
        sampled = clock;
        boolean dirty = false;
        sources.clear();
        for (var depot : depots) {
            if (depot == null || !Double.isFinite(depot.x()) || !Double.isFinite(depot.z())) continue;
            // Multiple defeats overlap by strongest local disruption, not by multiplying the debuff.
            int penalty = 0;
            for (int i = 0; i < towns.length; i++) {
                var sector = towns[i];
                if (sector.disruptedUntil <= clock || !cd.vertex(i)) continue;
                double distance = Math.hypot(cd.x[i] - depot.x(), cd.z[i] - depot.z());
                if (distance < 1500) penalty = Math.max(penalty,
                        (int) (sector.disruption(clock) * (1 - distance / 1500) * .5));
            }
            sources.add(penalty == 0 ? depot : new FrontDepot(depot.x(), depot.z(),
                    depot.health() * (100 - penalty) / 100));
        }
        for (int i = 0; i < towns.length; i++) {
            if (!cd.vertex(i)) continue;
            var sector = towns[i];
            int supply = local(cd.x[i], cd.z[i], sector);
            if (supply != sector.supply) {
                sector.supply = supply;
                dirty = true;
            }
            if (sector.muster(clock)) dirty = true;
        }
        return dirty;
    }

    /** Only the server's validated production ledger calls this, debiting the unit on success. */
    public static boolean assign(ServerLevel level, int town, int strength) {
        if (!CampaignRuntime.enabled(level) || !CampaignCityData.get(level).vertex(town)) return false;
        var d = CampaignSavedData.get(level);
        if (!enabled(d)) return false;
        var sd = CampaignSiegeData.get(level);
        if (!sd.taken.contains(town) || !sd.fronts.logistics.assign(town, strength, d.clock)) return false;
        sd.setDirty();
        return true;
    }

    boolean assign(int town, int strength, long clock) {
        return town >= 0 && town < towns.length && towns[town].assign(strength, clock);
    }

    /** Only a completed cargo transfer, never scheduling a flight, shortens the penalty. */
    public static void airlift(ServerLevel level, double x, double z) {
        if (!CampaignRuntime.enabled(level) || !Double.isFinite(x) || !Double.isFinite(z)) return;
        var d = CampaignSavedData.get(level);
        if (!enabled(d)) return;
        var sd = CampaignSiegeData.get(level);
        if (sd.fronts.logistics.relieve(CampaignCityData.get(level), x, z, d.clock)) sd.setDirty();
    }

    boolean relieve(CampaignCityData cd, double x, double z, long clock) {
        boolean changed = false;
        for (int i = 0; i < towns.length; i++) {
            var sector = towns[i];
            if (sector.disruptedUntil > clock && cd.vertex(i) && Math.hypot(cd.x[i] - x, cd.z[i] - z) <= 1500) {
                sector.relieve(clock);
                changed = true;
            }
        }
        return changed;
    }

    public static List<FrontRegion> regions(ServerLevel level) {
        if (!CampaignRuntime.enabled(level)) return List.of();
        return CampaignSiegeData.get(level).fronts.logistics.snapshot(CampaignCityData.get(level), CampaignSavedData.get(level).clock);
    }

    List<FrontRegion> snapshot(CampaignCityData cd, long clock) {
        var result = new ArrayList<FrontRegion>();
        for (int i = 0; i < towns.length; i++) if (cd.vertex(i)) {
            var sector = towns[i];
            long remaining = Math.max(0L, sector.disruptedUntil - clock);
            result.add(new FrontRegion(i, cd.x[i], cd.z[i], sector.supply, sector.reserve, sector.advance,
                    (int) ((Math.min(LogisticSector.RAID_TICKS, remaining) + 19) / 20)));
        }
        return List.copyOf(result);
    }

    private int local(double x, double z, LogisticSector sector) {
        double nearest = Double.POSITIVE_INFINITY;
        int stock = 0;
        for (var source : sources) {
            double dx = source.x() - x, dz = source.z() - z, squared = dx * dx + dz * dz;
            if (squared < nearest || squared == nearest && source.health() > stock) {
                nearest = squared;
                stock = source.health();
            }
        }
        return Math.max(0, LogisticSector.coverage(Math.sqrt(nearest), stock) - sector.disruption(sampled));
    }

    int morale(FrontEdge edge) {
        if (sampled < 0 || edge.held() < 0 || edge.held() >= towns.length
                || edge.other() < 0 || edge.other() >= towns.length) return 0;
        var home = towns[edge.held()];
        var away = towns[edge.other()];
        if (home.strength == 0 && away.strength == 0) return 0;
        double x = (edge.ax() + edge.bx()) * .5, z = (edge.az() + edge.bz()) * .5;
        return Math.max(-100, Math.min(100, home.morale(local(x, z, home)) + away.morale(local(x, z, away))));
    }

    /** Advance by one adjacent land cell per formation pulse. Only inspect existing territory data.
     * Never flip a city or a cell with an actual ground order or a contested physical trench. */
    boolean march(CampaignFronts fronts, CampaignSavedData d, ProvinceGrid grid, int zone, Map<Integer, Integer> occupied) {
        if (zone < 0 || zone >= lastMarch.length || sampled < 0 || d.clock < sampled || d.clock - sampled >= 40 || !enabled(d)
                || lastMarch[zone] == d.clock) return false;
        lastMarch[zone] = d.clock;
        return move(fronts, d.clock, grid, zone, occupied);
    }

    boolean move(CampaignFronts fronts, long clock, ProvinceGrid grid, int zone, Map<Integer, Integer> occupied) {
        int waiting = 0;
        for (int i = zone; i < towns.length; i += CampaignCityData.ZONES)
            if (towns[i].strength > 0 && clock >= towns[i].nextMarch) waiting++;
        if (waiting == 0) return false;
        boolean changed = false;
        int probes = 0, checked = 0;
        int k = grid.blue.nextSetBit(cursors[zone]);
        while (k >= 0 && checked++ < 4096 && probes < 64 && waiting > 0) {
            int x = k % grid.w;
            for (int side = 0; side < 4; side++) {
                int n = switch (side) {
                    case 0 -> x > 0 ? k - 1 : -1;
                    case 1 -> x + 1 < grid.w ? k + 1 : -1;
                    case 2 -> k - grid.w;
                    default -> k + grid.w;
                };
                if (n < 0 || !grid.land.get(n) || grid.blue.get(n)) continue;
                int ourTown = grid.district[k], theirTown = grid.district[n];
                var sector = towns[ourTown];
                if (sector.strength == 0) sector = towns[theirTown];
                if (sector.strength == 0 || clock < sector.nextMarch) continue;
                probes++;
                // A formation in a lost district may push back into it from a neighbouring foothold.
                // Its raid penalty must never force a withdrawal in that neighbouring district.
                int direction = sector.direction(local(grid.worldX(k), grid.worldZ(k), towns[ourTown]));
                if (direction == 0 || direction < 0 && sector != towns[ourTown]) continue;
                int cell = direction > 0 ? n : k;
                if (grid.urban.get(cell) || occupied.containsKey(cell)) continue;
                int px = grid.worldX(cell), pz = grid.worldZ(cell);
                if (direction > 0 && local(px, pz, towns[theirTown]) < 70) continue;
                if (fronts.contested(px, pz) || !grid.set(cell, direction > 0)) continue;
                sector.moved(direction, clock);
                waiting--;
                changed = true;
                break;
            }
            k = grid.blue.nextSetBit(k + 1);
        }
        cursors[zone] = k < 0 ? 0 : k;
        return changed;
    }

    void defeated(int town, long clock) {
        if (town >= 0 && town < towns.length) towns[town].defeated(clock);
    }

    void forget(int town) {
        if (town >= 0 && town < towns.length) towns[town] = new LogisticSector();
    }

    void save(CompoundTag root) {
        var rows = new ListTag();
        for (int i = 0; i < towns.length; i++) {
            var sector = towns[i];
            if (sector.strength == 0 && sector.supply == 0 && sector.disruptedUntil <= Math.max(0L, sampled)) continue;
            var row = new CompoundTag();
            row.putInt("town", i);
            row.putInt("supply", sector.supply);
            row.putInt("strength", sector.strength);
            row.putInt("reserve", sector.reserve);
            row.putInt("advance", sector.advance);
            row.putLong("disruptedUntil", sector.disruptedUntil);
            row.putLong("nextMarch", sector.nextMarch);
            row.putLong("nextMuster", sector.nextMuster);
            rows.add(row);
        }
        if (!rows.isEmpty()) root.put("frontLogistics", rows);
    }

    void load(CompoundTag root) {
        for (Tag raw : root.getList("frontLogistics", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) raw;
            int town = row.getInt("town");
            if (town < 0 || town >= towns.length || !row.contains("town")) continue;
            var sector = towns[town];
            sector.supply = Math.max(0, Math.min(100, row.getInt("supply")));
            sector.strength = Math.max(0, Math.min(LogisticSector.MAX_STRENGTH, row.getInt("strength")));
            sector.reserve = Math.max(0, Math.min(sector.strength, row.getInt("reserve")));
            sector.advance = row.getInt("advance");
            sector.disruptedUntil = Math.max(0, row.getLong("disruptedUntil"));
            sector.nextMarch = Math.max(0, row.getLong("nextMarch"));
            sector.nextMuster = Math.max(0, row.getLong("nextMuster"));
        }
    }
}
