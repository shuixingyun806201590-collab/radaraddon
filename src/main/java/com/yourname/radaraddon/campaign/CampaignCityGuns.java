package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityFlakRetrofit;
import com.yourname.radaraddon.campaign.city.CityGuns;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * PL-016 S4a (user 11-06 "城镇防空圈", the guns never assembled: the campaign makes the shells at their muzzles): the campaign towns'
 * air-defence guns - a town's 8 (2 heavy, 3 light pairs), the capital's 20 (6 heavy, 7 light pairs) - for the runtime that fires
 * them (S4b): {@link #all}, {@link #of}. A town planned since S4a has them in its plan (CampaignCityData key {@code guns}, written when
 * its plan is made, each gun built with its chunk). A town built before S4a, once, here:
 * <ul>
 * <li>its guns found in what its builder wrote (its journal: the barrels standing up, CityGuns.fromBarrels) - the capital built
 * before had 26, of which the 6 heavy and the 7 light pairs spread farthest fire, the rest ornaments;</li>
 * <li>a town with none (a capital from before CITY-25 too) gets 8 afterwards on the natural ground round it (CityFlakRetrofit: its plan is not made again), when a
 * player is near: sited on the generator's heights away from roads, railway, other towns and nodes, run virtually against the real
 * blocks (someone's block: sited again round it, up to {@link #TRIES}), then built chunk by chunk near the players into the town's own
 * journal (undone with the town), its CBC blocks locked with the town's fixtures. The sites are saved once run: a restart builds the
 * same positions on.</li>
 * </ul>
 * One older town at a time. Server thread only (the journal and the siting off it).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignCityGuns {
    private CampaignCityGuns() {}

    static final int EVERY = 100, NEAR = 600, BUILD_NEAR = 256, BATCH = 96, TRIES = 3, VERIFY_PER_TICK = 4000;
    static final long TICK_NANOS = 2_000_000L, GIVE_UP = 6000;
    /** What the siting keeps clear of: other towns' discs (and its own) by this much, campaign nodes, roads, railway, its way in. */
    static final int TOWN_MARGIN = 6, OWN_MARGIN = 3, NODE_CLEAR = 64, ROAD_MARGIN = 2, RAIL_CLEAR = 8, STATION_OUT = 60, WAY_IN = 16;

    // ------------------------------------------------------------------ the runtime's view

    /** Every gun that fires of every town that stands or is being built (not being undone). */
    public static List<CityGun> all(ServerLevel l) {
        CampaignCityData cd = CampaignCityData.get(l);
        List<CityGun> out = new ArrayList<>();
        for (int k = 0; k < CampaignCityData.SLOTS; k++) add(cd, k, out);
        return out;
    }

    /** The guns that fire of one town's place (0..23). */
    public static List<CityGun> of(ServerLevel l, int town) {
        List<CityGun> out = new ArrayList<>();
        if (town >= 0 && town < CampaignCityData.SLOTS) add(CampaignCityData.get(l), town, out);
        return out;
    }

    private static void add(CampaignCityData cd, int k, List<CityGun> out) {
        if (cd.state[k] != CampaignCityData.BUILDING && cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k)) return;
        int how = cd.gunState[k];
        if (how == CampaignCityData.GUNS_UNKNOWN) return;
        int[] g = cd.guns[k];
        boolean capital = CityParams.capitalRadius(cd.radius[k]);
        for (int b = 0; b + CampaignCityData.GUN_INTS <= g.length; b += CampaignCityData.GUN_INTS) {
            if (g[b + 6] == 0) continue;                                                 // an ornament
            boolean built = switch (how) {
                case CampaignCityData.GUNS_FOUND, CampaignCityData.GUNS_RETRO_BUILT -> true;
                case CampaignCityData.GUNS_PLANNED -> cd.state[k] == CampaignCityData.BUILT || cd.doneChunks[k].contains(ChunkPos.asLong(g[b] >> 4, g[b + 2] >> 4));
                default -> false;                                                         // being put round the town
            };
            out.add(new CityGun(k, capital, g[b + 4], g[b + 5], g[b + 3], g[b], g[b + 1], g[b + 2], built));
        }
    }

    /** For /campaign cities status: the town's air defence. */
    static String words(CampaignCityData cd, int k) {
        if (cd.state[k] != CampaignCityData.BUILDING && cd.state[k] != CampaignCityData.BUILT) return "";
        int[] g = cd.guns[k];
        int all = g.length / CampaignCityData.GUN_INTS, on = 0;
        for (int b = 6; b < g.length; b += CampaignCityData.GUN_INTS) if (g[b] == 1) on++;
        return switch (cd.gunState[k]) {
            case CampaignCityData.GUNS_PLANNED -> " 防空" + on + "门";
            case CampaignCityData.GUNS_FOUND -> " 防空" + on + "门" + (on < all ? "（另 " + (all - on) + " 门是装饰）" : "");
            case CampaignCityData.GUNS_RETRO -> " 防空" + on + "门城外补建中" + (JOB != null && JOB.town == k && JOB.work != null ? " 区块 " + JOB.done.size() + "/" + JOB.work.byChunk.size() : "");
            case CampaignCityData.GUNS_RETRO_BUILT -> " 防空" + on + "门（城外补建）";
            default -> cd.state[k] == CampaignCityData.BUILT ? (NEEDS.contains(k) ? " 防空待补建（有人走近时）" : " 防空待查") : "";
        };
    }

    // ------------------------------------------------------------------ towns built before S4a

    private static final class Job {
        final int town;
        int phase;                    // FIND, SITE, VERIFY, REBUILD, BUILD
        CompletableFuture<Object[]> future;
        List<int[]> sites;
        CityPlan plan;
        CampaignCityWork work;
        List<Long> chunks = new ArrayList<>();
        int batch, at, in, tries;
        boolean requested, loaded, blockedSome, cancelled;
        long since, lastNear;
        final Set<Long> keep = new HashSet<>(), done = new HashSet<>();
        final UUID owner;

        Job(int town, int phase) {
            this.town = town;
            this.phase = phase;
            owner = UUID.nameUUIDFromBytes(("radaraddon-city-guns-" + town).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    static final int FIND = 0, SITE = 1, VERIFY = 2, REBUILD = 3, BUILD = 4;
    private static Job JOB;
    /** Older towns found with no guns: they get theirs put round them when a player comes near (not saved: looked at again). */
    private static final Set<Integer> NEEDS = new HashSet<>();

    /** The town is being undone: its work dropped. */
    static void dropped(int town) {
        NEEDS.remove(town);
        if (JOB != null && JOB.town == town) JOB.cancelled = true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!CampaignCities.enabled(d)) return;
        CampaignCityData cd = CampaignCityData.get(l);
        if (JOB != null) {
            Job j = JOB;
            if (j.cancelled || cd.state[j.town] != CampaignCityData.BUILT || CampaignCityBuild.undoing(j.town)) { stop(l, "the town is no longer standing"); return; }
            step(l, d, cd, j);
            return;
        }
        if (l.getGameTime() % EVERY != 0) return;
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k)) continue;
            if (cd.gunState[k] == CampaignCityData.GUNS_RETRO && near(l, cd, k, NEAR)) { JOB = new Job(k, REBUILD); return; }   // sited before a restart
        }
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k) || cd.gunState[k] != CampaignCityData.GUNS_UNKNOWN) continue;
            if (!NEEDS.contains(k)) { JOB = new Job(k, FIND); return; }
            if (near(l, cd, k, NEAR)) { JOB = new Job(k, SITE); return; }
        }
    }

    private static void stop(ServerLevel l, String why) {
        if (JOB == null) return;
        AmmoChunkLeases.release(l, JOB.owner);
        if (JOB.future != null) JOB.future.cancel(true);
        RadarAddonMod.LOGGER.info("Campaign city {} guns: work stopped ({})", JOB.town, why);
        JOB = null;
    }

    private static void step(ServerLevel l, CampaignSavedData d, CampaignCityData cd, Job j) {
        int k = j.town;
        switch (j.phase) {
            case FIND -> find(l, cd, j);
            case SITE, REBUILD -> {
                if (j.future == null) {
                    if (!near(l, cd, k, NEAR)) { stop(l, "nobody near"); return; }
                    CityTerrain t = CampaignRailLines.exactTerrain(l);
                    int cx = cd.x[k], cz = cd.z[k], r = cd.radius[k];
                    if (j.phase == REBUILD) {
                        List<int[]> saved = sites(cd.gunSites[k]);
                        j.future = CompletableFuture.supplyAsync(() -> new Object[]{saved, CityFlakRetrofit.build(t, cx, cz, r, saved)}, CampaignCityBuild.pool());
                    } else {
                        CityFlakRetrofit.Keep keep = keep(l, d, cd, k, j.keep);
                        j.future = CompletableFuture.supplyAsync(() -> {
                            List<int[]> s = CityFlakRetrofit.sites(t, cx, cz, r, keep);
                            return new Object[]{s, CityFlakRetrofit.build(t, cx, cz, r, s)};
                        }, CampaignCityBuild.pool());
                    }
                    return;
                }
                if (!j.future.isDone()) return;
                Object[] got;
                try { got = j.future.get(); } catch (Exception ex) { stop(l, "siting failed: " + ex); return; }
                j.future = null;
                @SuppressWarnings("unchecked") List<int[]> s = (List<int[]>) got[0];
                j.sites = s;
                j.plan = (CityPlan) got[1];
                if (j.sites.isEmpty()) { NEEDS.remove(k); cd.guns(k, CampaignCityData.GUNS_FOUND, List.of(), null); stop(l, "no room round the town"); return; }
                j.work = new CampaignCityWork();
                j.work.unpack(j.plan);
                j.chunks = new ArrayList<>(j.work.byChunk.keySet());
                j.chunks.sort(Long::compare);
                if (j.phase == REBUILD) { startBuild(cd, j); return; }
                j.batch = 0; j.at = 0; j.in = 0; j.requested = false; j.loaded = false; j.blockedSome = false;
                j.phase = VERIFY;
            }
            case VERIFY -> verify(l, d, cd, j);
            case BUILD -> build(l, d, cd, j);
            default -> {}
        }
    }

    /** Its guns from what its builder wrote: the journal in memory, else read from its file off the server thread. */
    private static void find(ServerLevel l, CampaignCityData cd, Job j) {
        int k = j.town;
        if (j.future == null) {
            int[][] ids = barrelIds();
            CampaignRoadJournal mem = CampaignCityBuild.journalIfLoaded(k);
            if (mem != null) { found(l, cd, k, barrels(mem, ids)); return; }
            j.future = CompletableFuture.supplyAsync(() -> {
                CampaignRoadJournal file = new CampaignRoadJournal(100 + k);   // the city's own file zone-1nn.bin (CampaignCityBuild.journal), read, never saved
                file.read(file.file(l.getServer()), false, new CampaignJournalPacer());
                return new Object[]{barrels(file, ids)};
            }, CampaignCityBuild.pool());
            return;
        }
        if (!j.future.isDone()) return;
        List<int[]> b;
        try { @SuppressWarnings("unchecked") List<int[]> got = (List<int[]>) j.future.get()[0]; b = got; } catch (Exception ex) { stop(l, "its journal could not be read: " + ex); return; }
        j.future = null;
        found(l, cd, k, b);
    }

    private static void found(ServerLevel l, CampaignCityData cd, int k, List<int[]> barrels) {
        List<int[]> guns = CityGuns.fromBarrels(barrels);
        boolean capital = CityParams.capitalRadius(cd.radius[k]);
        if (!guns.isEmpty()) {
            boolean[] on = capital ? CityGuns.enabled(guns, CityGuns.CAPITAL_LIGHT_SITES) : null;
            cd.guns(k, CampaignCityData.GUNS_FOUND, guns, on);
            int fire = 0;
            for (int i = 0; i < guns.size(); i++) if (on == null || on[i]) fire++;
            RadarAddonMod.LOGGER.info("Campaign city {} guns: {} found in what it was built with, {} fire", k, guns.size(), fire);
        } else {
            NEEDS.add(k);
            RadarAddonMod.LOGGER.info("Campaign city {} guns: built before S4a with none{}; its 8 go round it when a player comes near", k, capital ? " (a capital from before CITY-25)" : "");
        }
        JOB = null;
    }

    /** The block state ids of a heavy gun's barrel and a light gun's flanged section standing up ({heavy}, {light}); none without CBC. */
    static int[][] barrelIds() {
        List<Integer> heavy = new ArrayList<>(), light = new ArrayList<>();
        for (String key : new String[]{"createbigcannons:steel_cannon_barrel", "createbigcannons:steel_autocannon_barrel"}) {
            Block b = BuiltInRegistries.BLOCK.get(new ResourceLocation(key));
            if (b == null || b == Blocks.AIR) continue;
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                String id = idOf(s);
                if (CityGuns.heavyBarrel(id)) heavy.add(Block.getId(s));
                else if (CityGuns.lightMuzzle(id)) light.add(Block.getId(s));
            }
        }
        return new int[][]{heavy.stream().mapToInt(Integer::intValue).toArray(), light.stream().mapToInt(Integer::intValue).toArray()};
    }

    /** A block state as a plan writes it: "namespace:path[name=value,...]". */
    static String idOf(BlockState s) {
        StringBuilder sb = new StringBuilder(String.valueOf(BuiltInRegistries.BLOCK.getKey(s.getBlock())));
        if (!s.getValues().isEmpty()) {
            sb.append('[');
            boolean first = true;
            for (Map.Entry<Property<?>, Comparable<?>> e : s.getValues().entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(e.getKey().getName()).append('=').append(name(e.getKey(), e.getValue()));
            }
            sb.append(']');
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String name(Property<T> p, Comparable<?> v) {
        return p.getName((T) v);
    }

    /** The barrels {x, y, z, kind} a journal holds (the state written: placed). */
    static List<int[]> barrels(CampaignRoadJournal j, int[][] ids) {
        it.unimi.dsi.fastutil.ints.IntOpenHashSet heavy = new it.unimi.dsi.fastutil.ints.IntOpenHashSet(ids[0]), light = new it.unimi.dsi.fastutil.ints.IntOpenHashSet(ids[1]);
        List<int[]> out = new ArrayList<>();
        if (heavy.isEmpty() && light.isEmpty()) return out;
        for (var e : j.placed.long2IntEntrySet()) {
            int id = e.getIntValue(), kind = heavy.contains(id) ? CityGuns.HEAVY : light.contains(id) ? CityGuns.LIGHT : -1;
            if (kind < 0) continue;
            BlockPos p = BlockPos.of(e.getLongKey());
            out.add(new int[]{p.getX(), p.getY(), p.getZ(), kind});
        }
        return out;
    }

    static List<int[]> sites(int[] flat) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 6 <= flat.length; i += 6) out.add(java.util.Arrays.copyOfRange(flat, i, i + 6));
        return out;
    }

    /**
     * What the positions round town k keep clear of, read on the server thread (the siting runs off it): the town's disc and
     * OWN_MARGIN, other towns' and TOWN_MARGIN, campaign nodes, the roads' paving and shoulders, the railway (its lines' routes,
     * its stations' ways out), the town's own way in; and the columns the virtual run found someone's block in.
     */
    private static CityFlakRetrofit.Keep keep(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int k, Set<Long> extra) {
        List<int[]> discs = new ArrayList<>();
        for (int q = 0; q < CampaignCityData.SLOTS; q++) if (cd.vertex(q)) discs.add(new int[]{cd.x[q], cd.z[q], cd.radius[q] + (q == k ? OWN_MARGIN : TOWN_MARGIN)});
        List<double[]> points = new ArrayList<>();                    // {x, z, clear}
        for (CampaignNode n : d.nodes.values()) if (!n.disabled && Double.isFinite(n.pos.lengthSqr())) points.add(new double[]{n.pos.x, n.pos.z, NODE_CLEAR});
        points.add(new double[]{cd.ex[k], cd.ez[k], WAY_IN});
        Set<Long> cells = new HashSet<>(extra);
        int hard = CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders() + ROAD_MARGIN;
        for (RoadGraph rg : CampaignRoadData.get(l).graphs) {
            if (rg == null) continue;
            for (RoadEdge e : rg.edges) {
                if (!e.usable()) continue;
                for (int i = 0; i < e.px.length; i++) {
                    if (!RoadKind.built(e.kind[i])) continue;
                    for (int dx = -hard; dx <= hard; dx++) for (int dz = -hard; dz <= hard; dz++) if (dx * dx + dz * dz <= hard * hard) cells.add(CityPlan.cell(e.px[i] + dx, e.pz[i] + dz));
                }
            }
        }
        List<int[]> segs = new ArrayList<>();                         // railway: {x0, z0, x1, z1}
        CampaignRailData rd = CampaignRailData.get(l);
        for (CampaignRailData.Line ln : rd.lines) {
            if (ln.state == CampaignRailData.UNDONE || ln.state == CampaignRailData.FAILED) continue;
            for (int i = 0; i + 9 < ln.nodes.length; i += 5) segs.add(new int[]{ln.nodes[i], ln.nodes[i + 1], ln.nodes[i + 5], ln.nodes[i + 6]});
        }
        for (CampaignRailData.Station s : rd.stations.values()) {
            int dx = com.yourname.radaraddon.campaign.rail.RailGeom.DX[s.h], dz = com.yourname.radaraddon.campaign.rail.RailGeom.DZ[s.h];
            segs.add(new int[]{s.x, s.z, s.x + dx * STATION_OUT, s.z + dz * STATION_OUT});
        }
        return (x, z) -> {
            if (cells.contains(CityPlan.cell(x, z))) return true;
            for (int[] q : discs) if (Math.hypot(x - q[0], z - q[1]) < q[2]) return true;
            for (double[] q : points) if (Math.hypot(x - q[0], z - q[1]) < q[2]) return true;
            for (int[] sg : segs) if (segment(x, z, sg) < RAIL_CLEAR) return true;
            return false;
        };
    }

    private static double segment(int x, int z, int[] s) {
        double dx = s[2] - s[0], dz = s[3] - s[1], l2 = dx * dx + dz * dz;
        double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((x - s[0]) * dx + (z - s[1]) * dz) / l2));
        return Math.hypot(x - (s[0] + t * dx), z - (s[1] + t * dz));
    }

    /**
     * The positions run virtually: a batch of their chunks borrowed at a time, every block of them looked at; someone's block (a
     * player's build, a village, protection; not the roads', not one already as planned) keeps its column out and the town is sited
     * again round it (up to TRIES). Clear: the sites saved, the guns known, the CBC blocks locked with the town's fixtures, built.
     */
    private static void verify(ServerLevel l, CampaignSavedData d, CampaignCityData cd, Job j) {
        int k = j.town;
        if (j.batch * BATCH < j.chunks.size()) {
            List<Long> batch = j.chunks.subList(j.batch * BATCH, Math.min(j.chunks.size(), (j.batch + 1) * BATCH));
            if (!j.requested || l.getGameTime() % 20 == 0) {
                for (long c : batch) AmmoChunkLeases.request(l, j.owner, new ChunkPos(ChunkPos.getX(c), ChunkPos.getZ(c)), LeasePurpose.PREPARATION, 1);
                if (!j.requested) { j.requested = true; j.since = l.getGameTime(); }
            }
            if (!j.loaded) {
                for (long c : batch) if (l.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) == null) {
                    if (l.getGameTime() - j.since > GIVE_UP) stop(l, "its chunks did not load");
                    return;
                }
                j.loaded = true;
                j.at = 0; j.in = 0;
            }
            CampaignCityWork cw = j.work;
            CampaignRoadGround ground = new CampaignRoadGround(l);
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            long t0 = System.nanoTime();
            int looked = 0;
            for (; j.at < batch.size(); j.at++, j.in = 0) {
                int[] list = cw.byChunk.get(batch.get(j.at));
                for (; list != null && j.in < list.length - 1; j.in++) {
                    if (looked++ >= VERIFY_PER_TICK || (looked & 63) == 0 && System.nanoTime() - t0 > TICK_NANOS) return;
                    int i = list[1 + j.in], x = cw.ox[i], y = cw.oy[i], z = cw.oz[i];
                    if(CampaignTrunkRoads.net().reserved(x,z,2)){
                        j.blockedSome|=j.keep.add(CityPlan.cell(x,z));
                        continue;
                    }
                    if (ground.classify(x, y, z) != RoadGroundProbe.KEEP) continue;
                    pos.set(x, y, z);
                    BlockState cur = l.getBlockState(pos);
                    if (cur == CampaignCityBuild.state(cw.plan.palette.get(cw.oid[i]))) continue;
                    if (!CampaignRoads.placedByRoads(l, pos, cur)) j.blockedSome |= j.keep.add(CityPlan.cell(x, z));
                }
            }
            AmmoChunkLeases.release(l, j.owner);
            j.batch++; j.at = 0; j.in = 0; j.requested = false; j.loaded = false;
            return;
        }
        if (j.blockedSome) {
            if (++j.tries >= TRIES) { stop(l, "someone's blocks round the town every time (" + j.keep.size() + " columns)"); NEEDS.remove(k); return; }
            RadarAddonMod.LOGGER.info("Campaign city {} guns: {} columns round it are someone's; sited again ({}/{})", k, j.keep.size(), j.tries, TRIES);
            j.phase = SITE;
            j.plan = null; j.work = null;
            return;
        }
        int[] flat = new int[j.sites.size() * 6];
        for (int i = 0; i < j.sites.size(); i++) System.arraycopy(j.sites.get(i), 0, flat, i * 6, 6);
        cd.gunSites[k] = flat;
        cd.guns(k, CampaignCityData.GUNS_RETRO, j.plan.guns, null);
        NEEDS.remove(k);
        RadarAddonMod.LOGGER.info("Campaign city {} guns: {} positions, {} guns put round it; built near the players", k, j.sites.size(), j.plan.guns.size());
        startBuild(cd, j);
    }

    private static void startBuild(CampaignCityData cd, Job j) {
        long[] mine = j.work.fixtures;                                  // locked with the town's own (CITY-4 M1; the railway excepted)
        it.unimi.dsi.fastutil.longs.LongOpenHashSet all = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(cd.fixtures[j.town]);
        for (long f : mine) all.add(f);
        if (all.size() != cd.fixtures[j.town].size()) cd.fixtures(j.town, all.toLongArray());
        j.done.clear();
        j.phase = BUILD;
    }

    /** Chunk by chunk, nearest a player first, only loaded ones within BUILD_NEAR of one; into the town's own journal. */
    private static void build(ServerLevel l, CampaignSavedData d, CampaignCityData cd, Job j) {
        int k = j.town;
        if (l.players().isEmpty()) return;
        CampaignCityWork cw = j.work;
        long now = l.getGameTime();
        if (near(l, cd, k, NEAR)) j.lastNear = now;
        else if (now - j.lastNear > GIVE_UP) { stop(l, "nobody near (it goes on when someone comes back)"); return; }
        if (now - cw.orderedAt >= 20) {
            cw.order.sort(java.util.Comparator.comparingDouble(c -> nearest(l, ChunkPos.getX(c) * 16 + 8, ChunkPos.getZ(c) * 16 + 8)));
            cw.orderedAt = now;
        }
        int budget = (int) Math.max(16, d.config.get("city_blocks_tick") / 2), written = 0;
        CampaignRoadJournal journal = CampaignCityBuild.journal(l, k);
        CampaignRoadGround ground = new CampaignRoadGround(l);
        boolean[] done = {false};
        long t0 = System.nanoTime();
        CampaignCityLock.writing = k;                                    // the town's own fixtures do not stop its builder
        try {
            for (long c : cw.order) {
                if (written >= budget || System.nanoTime() - t0 > TICK_NANOS) break;
                if (j.done.contains(c) || l.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) == null) continue;
                if (nearest(l, ChunkPos.getX(c) * 16 + 8, ChunkPos.getZ(c) * 16 + 8) > BUILD_NEAR) break;
                written += cw.write(l, journal, ground, c, budget - written, id -> CampaignCityBuild.state(cw.plan.palette.get(id)), done, j.done);
                if (done[0]) { j.done.add(c); cw.reshape(l, c, j.done); }
            }
        } finally {
            CampaignCityLock.writing = -1;
        }
        if (j.done.size() >= cw.byChunk.size()) {
            cd.guns(k, CampaignCityData.GUNS_RETRO_BUILT, j.plan.guns, null);
            RadarAddonMod.LOGGER.info("Campaign city {} guns: the positions round it built ({} guns)", k, j.plan.guns.size());
            JOB = null;
        }
    }

    private static double nearest(ServerLevel l, int x, int z) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer pl : l.players()) { var q = CampaignIntel.playerPos(pl); best = Math.min(best, Math.hypot(q.x - x, q.z - z)); }
        return best;
    }

    private static boolean near(ServerLevel l, CampaignCityData cd, int k, int extra) {
        return nearest(l, cd.x[k], cd.z[k]) <= cd.radius[k] + extra;
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        if (JOB != null && JOB.future != null) JOB.future.cancel(true);
        JOB = null;
        NEEDS.clear();
    }
}
