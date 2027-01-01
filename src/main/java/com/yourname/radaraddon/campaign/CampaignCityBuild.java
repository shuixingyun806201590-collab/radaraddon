package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityIdentity;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * CITY-3 (PL-009): builds a sited city, the RD-4 way. Once the road to the city is fixed (started or verified), and a player is
 * near: the city's chunks are borrowed (short leases, a few a tick), the real ground read into a snapshot, the city planned on
 * it on a worker thread, and the plan run virtually against the real blocks; columns with someone's block (a player's build, a
 * village, a protected area) are blocked and the city planned again round them (up to 3 times). Then the snapshot is saved and
 * the plan never changes: blocks are written chunk by chunk where chunks are loaded near players, a few per tick, every change
 * journaled for {@code /campaign cities undo}. A block someone placed meanwhile is left alone.
 */
final class CampaignCityBuild {
    static final int ZONES = CampaignRoadData.ZONES;
    /** CITY-31: the cities' places (CampaignCityData): every array here is by place, not by zone. */
    static final int SLOTS = CampaignCityData.SLOTS;
    /** Main-thread work per tick: a time budget (the user is wary of server stalls), with a count cap as a backstop. */
    static final long TICK_NANOS = 2_000_000L;
    static final int SNAPSHOT_PER_TICK = 4096, VERIFY_PER_TICK = 6000, MAX_ATTEMPTS = 3;
    /** A player this close to the city centre (beyond its radius) starts its preparation. */
    static final int NEAR = 160;

    private static final long[] RETRY_AFTER = new long[SLOTS];
    private static final Map<Integer, CompletableFuture<CampaignRoadJournal>> READING = new HashMap<>();
    private static final CampaignCityWork[] WORK = new CampaignCityWork[SLOTS];
    private static final UUID[] OWNERS = new UUID[SLOTS];
    private static final CampaignRoadJournal[] JOURNALS = new CampaignRoadJournal[SLOTS];
    private static final boolean[] UNDO = CampaignCityLock.UNDO;
    /** Building paused: the city was begun with another planner version (warned once). */
    private static final boolean[] STALE = new boolean[SLOTS];
    /** RD-5: built cities looked at once per server run for an empty plan. */
    private static final boolean[] EMPTY_CHECKED = new boolean[SLOTS];
    private static final Map<String, BlockState> STATES = new HashMap<>();
    private static java.util.concurrent.ExecutorService pool;

    private CampaignCityBuild() {}

    static CampaignRoadJournal journal(ServerLevel l, int zone) {
        if (JOURNALS[zone] == null) JOURNALS[zone] = new CampaignRoadJournal(100 + zone);   // own file zone-1nn.bin beside the road journals (CITY-31: by place, 100-123)
        JOURNALS[zone].load(l);
        return JOURNALS[zone];
    }

    private static CampaignCityWork work(int zone) {
        if (WORK[zone] == null) {
            WORK[zone] = new CampaignCityWork();
            OWNERS[zone] = UUID.nameUUIDFromBytes(("radaraddon-city-" + zone).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return WORK[zone];
    }

    // A checkpoint is written only after exact set coverage. On restart it frees admission
    // immediately, even before the saved plan is reconstructed by the background worker.
    static boolean background(CampaignCityData cd,int k) {
        if (UNDO[k] || cd.state[k]!=CampaignCityData.BUILDING) return false;
        CampaignCityWork w=WORK[k];
        if (w!=null && w.phase==5 && w.plan!=null) return w.finishing;
        return CityDispatch.covered(cd.doneChunks[k].size(),cd.shapeTotal[k]);
    }

    // A finished footprint is playable. Do not promote the saved construction
    // state here: curves, block connections and rail handoff must still run.
    static boolean operational(CampaignCityData cd,int slot) {
        if(!cd.vertex(slot) || UNDO[slot])return false;
        if(cd.state[slot]==CampaignCityData.BUILT)return true;
        return background(cd,slot) && cd.shapeTotal[slot]>0
                && cd.doneChunks[slot].size()==cd.shapeTotal[slot];
    }

    static boolean planning(int slot) {
        var w=WORK[slot];
        return w!=null && w.phase==3 && w.future!=null;
    }

    // Coarse percentages avoid retransmitting the full atlas on every chunk.
    private static String progress(String what,int at,int total) {
        if(total<=0)return what;
        int pct=(int)Math.min(99,100L*at/total);
        return what+" "+(pct<5 && at>0?"<5":Integer.toString(pct/5*5))+"%";
    }

    static String mapStage(CampaignCityData cd,int i,long now) {
        if(UNDO[i])return "拆除中";
        if(cd.state[i]==CampaignCityData.BUILT)return "已建成";
        if(operational(cd,i))return "主体已建成";
        if(!cd.replanAllowed(i))return "规划版本不符";
        if(RETRY_AFTER[i]>now)return "等待重试";
        var w=WORK[i];
        if(cd.state[i]==CampaignCityData.BUILDING)
            return w!=null && w.phase==5 && w.byChunk!=null
                    ?progress("施工中",cd.doneChunks[i].size(),w.byChunk.size()):"恢复施工";
        if(w==null||w.phase==0)return cd.captureAt[i]>0?"地形待续":"排队待建";
        if(w.phase==1 && w.far!=null)return progress("采集地形",w.far.chunkIndex,w.far.window.chunks());
        if(w.phase==1||w.phase==2)return "采集地形";
        if(w.phase==3)return "规划街区";
        return "施工准备";
    }

    private static int otherTails(CampaignCityData cd,int slot) {
        int live=0;
        for(int k=0;k<SLOTS;k++) if(k!=slot && background(cd,k) && WORK[k]!=null && WORK[k].phase>0) live++;
        return live;
    }

    // Select only the next unstarted site. Active builds and undo retain their round-robin slots.
    static boolean placing(CampaignCityData cd) {
        for(int k=0;k<SLOTS;k++)if(cd.state[k]==CampaignCityData.BUILDING && !UNDO[k]
                && !background(cd,k) && cd.replanAllowed(k))return true;
        return false;
    }

    // Only a single extra terrain survey, after foreground writes. Do not queue a second large plan.
    static void surveyNext(ServerLevel l, CampaignSavedData d, CampaignCityData cd) {
        int slot=nextSite(l,cd,true);
        if(slot<0)return;
        CampaignCityWork w=work(slot);
        if(w.phase==1 && (w.far==null || w.far.chunkIndex>=w.far.window.chunks()))return;
        if(w.phase<=1)prepare(l,d,cd,slot,w,true);
    }

    static int nextSite(ServerLevel level, CampaignCityData cd) {return nextSite(level,cd,false);}
    private static int nextSite(ServerLevel level, CampaignCityData cd,boolean survey) {
        for (int k=0;k<SLOTS;k++) {
            if (RETRY_AFTER[k] > level.getGameTime() || background(cd,k)) continue;
            CampaignCityWork w = WORK[k];
            if(survey && !UNDO[k]){
                if(cd.state[k]==CampaignCityData.BUILDING)continue;
                if(cd.state[k]==CampaignCityData.SITED && w!=null && w.phase==1)return k;
            }
            if (w == null || w.phase == 0) {
                if (cd.state[k] == CampaignCityData.BUILDING && !UNDO[k] && cd.replanAllowed(k)) return -1;
                continue;
            }
            if (cd.state[k] == CampaignCityData.BUILT || UNDO[k]) continue;
            return -1;
        }
        int best = -1;
        double score = Double.POSITIVE_INFINITY;
        for (ServerPlayer pl : level.players()) {
            if (!CampaignCities.cityPlayer(pl)) continue;
            var pos = CampaignIntel.playerPos(pl);
            for (int k=0;k<SLOTS;k++) {
                if (cd.state[k]!=CampaignCityData.SITED || UNDO[k] || RETRY_AFTER[k] > level.getGameTime()) continue;
                double distance = Math.hypot(pos.x-cd.x[k],pos.z-cd.z[k]);
                double rank = CityDispatch.rank(distance,cd.radius[k],CityParams.capitalRadius(cd.radius[k]),
                        FORCED[k],cd.captureAt[k]>0,NEAR);
                if (CityParams.capitalRadius(cd.radius[k]) && (distance <= cd.radius[k]+NEAR ||
                        FORCED[k] || cd.captureAt[k]>0)) rank -= 1e9;
                if (rank < score) { score = rank; best = k; }
            }
        }
        return best;
    }

    /** One step for one zone (called by CampaignCities on the server thread). Returns blocks written. */
    static int tick(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone, int budget) {
        if (UNDO[zone]) {
            CampaignRoadJournal j = journal(l, zone);
            int n = j.undo(l, budget);
            if (j.size() == 0) { UNDO[zone] = false; cd.state[zone] = CampaignCityData.UNDONE; cd.clearGuns(zone); cd.setDirty(); RadarAddonMod.LOGGER.info("Campaign city of zone {} removed", zone); }
            return n;
        }
        int st = cd.state[zone];
        if ((st == CampaignCityData.BUILT || background(cd,zone)) && cd.radius[zone] >= CityParams.TOWN_RADIUS
                && JOURNALS[zone] != null && JOURNALS[zone].size() > 500_000 && JOURNALS[zone].persisted()
                && !CampaignCityRoofFix.usesJournal(JOURNALS[zone]) && !CampaignCityWireFix.usesJournal(JOURNALS[zone])
                && !CampaignCityRepair.usesJournal(JOURNALS[zone]))
            JOURNALS[zone] = null;
        if (st == CampaignCityData.BUILT && !EMPTY_CHECKED[zone]) {   // RD-5: a city "built" from an empty plan by an older build
            EMPTY_CHECKED[zone] = true;
            if (cd.doneChunks[zone].isEmpty() && cd.fixtures[zone].isEmpty() && journal(l, zone).size() == 0) {
                RadarAddonMod.LOGGER.warn("Campaign city zone {} at {},{} was marked built with no block written (empty plan); site rejected, another one will be chosen", zone, cd.x[zone], cd.z[zone]);
                cd.reject(zone);
                return 0;
            }
        }
        if (st != CampaignCityData.SITED && st != CampaignCityData.BUILDING) return 0;
        if (RETRY_AFTER[zone] > l.getGameTime()) return 0;
        if (background(cd,zone) && (WORK[zone]==null || WORK[zone].phase==0) && otherTails(cd,zone)>0) return 0;
        CampaignCityWork w = work(zone);
        if (CampaignConstruction.enabled(l) && !CampaignConstruction.cityTurn(l, d.zoneCount()==1)) return 0;
        if (st == CampaignCityData.BUILDING) return build(l, cd, zone, w, budget);
        return prepare(l, d, cd, zone, w,false);
    }

    // ------------------------------------------------------------------ preparation

    private static int prepare(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone, CampaignCityWork w,boolean survey) {
        int r = cd.radius[zone], size = CityHeights.span(r), x0 = cd.x[zone] - size / 2, z0 = cd.z[zone] - size / 2;
        boolean close = near(l, cd.x[zone], cd.z[zone], r + NEAR);
        boolean remote = CampaignCityFarWork.allowed(l, cd.x[zone], cd.z[zone], size);
        if (w.far != null && !w.far.observed(l)) {
            // No committed city has been changed during preparation. Release an abandoned remote job instead of
            // leaving its phase permanently blocking every other city's preparation. A nearby player resumes the normal path.
            reset(l, zone, w);
            if (!close) return 0;
        }
        if (w.far != null && !w.far.hasBudget(l)) { w.far.release(l); w.releasePondDependencies(); return 0; }
        // Never park the tick thread. Keep capture cursors but reacquire and
        // recheck the same band on recovery, even after a long pause.
        if ((w.phase == 1 || w.phase == 2) && com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency()) {
            if (w.far != null) w.far.release(l);
            else if (w.requested) AmmoChunkLeases.release(l, OWNERS[zone]);
            w.requested = w.loaded = false;
            w.phase = 1;
            return 0;
        }
        switch (w.phase) {
            case 0: {
                if (!close && (!remote || !CampaignCityFarWork.hasBudget(l, cd.x[zone], cd.z[zone], size))) return 0;
                // CITY-21: a test capital's way in, as /campaign cities capital gave it, also after a restart (it lies CAPITAL_WAY_IN past
                // the rim; a capital whose stored way in is a road's end there loses nothing by keeping it)
                boolean byCommand = FORCED[zone] || CityParams.capitalRadius(cd.radius[zone])
                        && Math.abs(Math.hypot(cd.ex[zone] - cd.x[zone], cd.ez[zone] - cd.z[zone]) - (r + CampaignCities.CAPITAL_WAY_IN)) < 1.5;
                if (preparing(cd, zone, !close) || !survey && largeBuildBusy(cd, zone)) return 0;                // one remote preparation; nearby player work may take priority
                // A previous job can enter finishing in the middle of this tick.
                // The newly free slot must still go to the preferred site.
                if (CampaignConstruction.enabled(l)) {
                    int preferred = nextSite(l, cd,survey);
                    if (preferred < 0 || zone != preferred) return 0;
                }
                int[] entry = byCommand ? new int[]{cd.ex[zone], cd.ez[zone], cd.ey[zone]} : roadEnd(l, zone, cd);
                // CITY-31 (user 11-05 "开始做自动刷出了"): no road fixed to it yet - the town does not wait: its own way in, chosen when it was
                // sited (towards the player it was sited for), or for a town sited before CITY-31 worked out now towards the nearest player
                if (entry == null && cd.own[zone]) entry = new int[]{cd.ex[zone], cd.ez[zone], cd.ey[zone]};
                if (entry == null) {
                    if (w.entry == null) {
                        int x = cd.x[zone], z = cd.z[zone];
                        double prefer = towardsNearest(l, x, z);
                        com.yourname.radaraddon.campaign.city.CityTerrain t = CampaignCities.genTerrain(l);
                        w.entry = CompletableFuture.supplyAsync(() -> ownWayIn(t, x, z, r, prefer), pool());
                        return 0;
                    }
                    if (!w.entry.isDone()) return 0;
                    try { entry = w.entry.join(); }
                    catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException ex) {
                        return retry(l, zone, w, "entrance", ex);
                    }
                    w.entry = null;
                    cd.own[zone] = true;
                    cd.setDirty();
                    RadarAddonMod.LOGGER.info("Campaign city {} at {},{}: no road to it yet, its own way in at {},{}", zone, cd.x[zone], cd.z[zone], entry[0], entry[1]);
                }
                cd.ex[zone] = entry[0]; cd.ez[zone] = entry[1]; cd.ey[zone] = entry[2];
                CityHeights saved = cd.capture[zone];
                boolean resume = saved != null && saved.x0==x0 && saved.z0==z0 && saved.size==size
                        && saved.sea==l.getSeaLevel() && (!close || CampaignConstruction.enabled(l));
                w.heights = resume ? saved : new CityHeights(x0, z0, size, l.getSeaLevel());
                if (!resume) { cd.capture[zone]=null; cd.captureAt[zone]=0; }
                reserveRoads(l, w.heights, entry[0], entry[1]);
                if (!close || CampaignConstruction.enabled(l)) w.far = new CampaignCityFarWork(l, x0, z0, size, OWNERS[zone]);
                w.attempts = 0; w.snapX = 0; w.phase = 1; w.band = 0; w.requested = false; w.loaded = false;
                if (resume && w.far != null) {
                    w.far.chunkIndex=cd.captureAt[zone];
                    CampaignCities.tell(l, zone, "恢复地形读取 " + w.far.chunkIndex + "/" + w.far.window.chunks());
                    return 0;
                }
                CampaignCities.tell(l, zone, "开始准备" + (cd.own[zone] ? "（还没有路通到，自己开进城口）" : "")
                        + (w.far == null ? "：分 " + bands(x0, size) + " 片读取地形，然后规划" : "：提前逐区块读取地形，完成后规划并施工"));
                return 0;
            }
            case 1: {                                                // CITY-21: borrow the band's chunks (renewed every 20 ticks), wait until all are loaded
                if (w.far != null) {
                    boolean complete=w.far.snapshot(l,w);
                    int at=w.far.chunkIndex;
                    if (at != cd.captureAt[zone]) {
                        if (at/256!=cd.captureAt[zone]/256 || complete)
                            RadarAddonMod.LOGGER.info("Campaign city {} terrain {}/{}",zone,at,w.far.window.chunks());
                        cd.capture[zone]=w.heights;
                        cd.captureAt[zone]=at;
                        cd.setDirty();
                    }
                    if (complete && !survey) startPlan(cd, zone, w);
                    return 0;
                }
                if (borrow(l, zone, w, x0, z0, size)) w.phase = 2;
                return 0;
            }
            case 2: {                                                // the real ground of the band, a slice a tick
                borrow(l, zone, w, x0, z0, size);
                CampaignRoadGround ground = new CampaignRoadGround(l);
                BlockPos.MutableBlockPos p = w.pos;
                int done = 0, bx1 = Math.min(x0 + size - 1, band(x0, size, w.band)[1] * 16 + 15);
                int limit = CityPlanningSlice.heapPressure() >= 2 ? SNAPSHOT_PER_TICK / 8 : SNAPSHOT_PER_TICK;
                long t0 = System.nanoTime();
                while (w.snapX < size * size && x0 + w.snapX / size <= bx1 && done < limit && ((done & 63) != 0 || System.nanoTime() - t0 < TICK_NANOS)) {
                    int x = x0 + w.snapX / size, z = z0 + w.snapX % size;
                    w.snapX++; done++;
                    int floor = ground.floor(x, z), water = Integer.MIN_VALUE;
                    var fluid = l.getFluidState(p.set(x, floor, z));
                    if (CampaignCityPonds.landscapeFluid(fluid)) {
                        int y = floor;
                        while (y < l.getMaxBuildHeight() - 1 && CampaignCityPonds.landscapeFluid(l.getFluidState(p.set(x, y + 1, z)))) y++;
                        water = y; // lava remains a convertible pond; CampaignCityPonds clears its whole component before scenery
                    } else if (!fluid.isEmpty()) w.heights.blocked.add(com.yourname.radaraddon.campaign.city.CityPlan.cell(x, z));
                    w.heights.set(x, z, floor - 1, water);
                }
                if (w.snapX >= size * size) { nextBand(l, zone, w); startPlan(cd, zone, w); }   // the plan needs no chunk
                else if (x0 + w.snapX / size > bx1) { nextBand(l, zone, w); w.phase = 1; }
                return 0;
            }
            case 3: {
                if (!w.future.isDone()) return 0;
                try { w.install(w.future.get()); w.future = null; }
                catch (Exception ex) { return retry(l, zone, w, "planning", ex); }
                if (FORCED[zone] && CityParams.capitalRadius(cd.radius[zone]) && (w.plan.airport == null || w.ox.length == 0
                        || w.plan.houses.size() < CampaignCities.CAPITAL_MIN_HOUSES && CampaignCities.capitalTriesLeft())) {   // CITY-21: a test capital wants its airport (§11: and a town round it)
                    String why = why(w.plan);
                    int sx = cd.x[zone], sz = cd.z[zone];
                    RadarAddonMod.LOGGER.warn("Campaign city zone {}: the test capital at {},{} came out {} ({}); site rejected", zone, sx, sz, w.ox.length == 0 ? "empty" : w.plan.airport == null ? "without its airport" : "with " + w.plan.houses.size() + " houses", String.join("; ", w.plan.log));
                    reset(l, zone, w);
                    cd.reject(zone);
                    FORCED[zone] = false;
                    CampaignCities.capitalFailed(l, zone, sx, sz, why);
                    return 0;
                }
                // Mainland cities borrow their chunks for construction only once. Check each
                // resident chunk before its first write, keeping the live per-block veto as well.
                w.inlineCheck=d.zoneCount()==1 && w.far!=null && CampaignConstruction.enabled(l);
                if (!w.inlineCheck) {
                    if (w.far == null) verifyOrder(w, x0, size); else w.far.startVerify(w);
                }
                w.verifyAt = 0; w.blockedSome = false; w.phase = 4; w.band = 0; w.requested = false; w.loaded = false;
                return 0;
            }
            case 4: {                                                // virtual run against the real blocks, a band of chunks at a time
                if (w.inlineCheck) {
                    // No world reads here. Each claimed chunk is surveyed in build().
                } else if (w.far != null) {
                    if (!w.far.verify(l, w)) return 0;
                } else {
                while (w.band < bands(x0, size) && w.verifyAt >= w.vstart[w.band + 1]) nextBand(l, zone, w);   // bands with no block of the plan
                if (w.band < bands(x0, size)) {
                    if (!borrow(l, zone, w, x0, z0, size)) return 0;
                    CampaignRoadGround ground = new CampaignRoadGround(l);
                    int stop = w.vstart[w.band + 1], end = Math.min(stop, w.verifyAt + VERIFY_PER_TICK), k = w.verifyAt;
                    long t0 = System.nanoTime();
                    for (; k < end && ((k & 63) != 0 || System.nanoTime() - t0 < TICK_NANOS); k++) {
                        int i = w.vorder[k];
                        if(CampaignTrunkRoads.net().reserved(w.ox[i],w.oz[i],0)){
                            w.blockedSome|=w.heights.blocked.add(CityPlan.cell(w.ox[i],w.oz[i]));
                            continue;
                        }
                        if (ground.classify(w.ox[i], w.oy[i], w.oz[i]) != RoadGroundProbe.KEEP) continue;
                        w.pos.set(w.ox[i], w.oy[i], w.oz[i]);
                        if (!CampaignRoads.placedByRoads(l, w.pos, l.getBlockState(w.pos))) w.blockedSome |= w.heights.blocked.add(CityPlan.cell(w.ox[i], w.oz[i]));
                    }
                    w.verifyAt = k;
                    if (k >= stop) nextBand(l, zone, w);
                    return 0;
                }
                }
                // The verification order has one int per block. Construction
                // and final shapes only use the per-chunk index.
                w.vorder = w.vstart = null;
                if (w.blockedSome && ++w.attempts < MAX_ATTEMPTS) {
                    RadarAddonMod.LOGGER.info("Campaign city zone {}: virtual run met {} kept columns; planned again round them ({}/{})", zone, w.heights.blocked.size(), w.attempts, MAX_ATTEMPTS);
                    w.discardIndex();
                    startPlan(cd, zone, w);
                    return 0;
                }
                if (w.ox.length == 0) {   // RD-5: an empty plan is not a city (it went straight to "built" with 0 blocks)
                    RadarAddonMod.LOGGER.warn("Campaign city zone {}: the plan at {},{} is empty ({}); site rejected, another one will be chosen", zone, cd.x[zone], cd.z[zone], String.join("; ", w.plan.log));
                    String why = why(w.plan);
                    int sx = cd.x[zone], sz = cd.z[zone];
                    boolean forced = FORCED[zone];
                    reset(l, zone, w);
                    cd.reject(zone);
                    FORCED[zone] = false;
                    if (forced) CampaignCities.capitalFailed(l, zone, sx, sz, why);
                    return 0;
                }
                cd.capture[zone]=null; cd.captureAt[zone]=0;
                cd.heights[zone] = w.heights;
                cd.fixtures(zone, w.fixtures);                       // locked from the first block on (CITY-4 economy review M1)
                cd.guns(zone, CampaignCityData.GUNS_PLANNED, w.plan.guns, null);   // PL-016 S4a: its guns' muzzles for the campaign's shells
                cd.planner[zone] = CityPlanner.VERSION;              // the version it is built with (a restart re-plans with it only)
                cd.shapeCursor[zone] = cd.shapeTotal[zone] = 0;
                cd.doneChunks[zone].clear();
                if (w.plan.airport != null) d.air.record(d, AirBase.from(zone, cd.seed[zone], w.plan.airport));
                cd.state[zone] = CampaignCityData.BUILDING;
                cd.charts[zone]=w.chart;
                cd.setDirty();
                AmmoChunkLeases.release(l, OWNERS[zone]);
                if (w.far != null) w.far.release(l);
                w.phase = 5;
                RadarAddonMod.LOGGER.info("Campaign city zone {} planned for good: {} houses, {} blocks, {} kept columns left out", zone, w.plan.houses.size(), w.ox.length, w.heights.blocked.size());
                if (FORCED[zone] || w.plan.airport != null) {
                    long fill = 0, cut = 0;                      // CITY-21 §11: the banks round the field
                    for (int[] bank : w.plan.airportBanks.values()) { if (bank[1] == com.yourname.radaraddon.campaign.city.CityEarthworks.CUT) cut += bank[2] - bank[0]; else fill += Math.max(0, bank[0] - bank[2]); }
                    boolean made = w.plan.log.stream().anyMatch(s0 -> s0.contains("ground made for it")), drained = w.plan.log.stream().anyMatch(s0 -> s0.contains("ground drained"));
                    CampaignCities.tell(l, zone, "规划完成：" + w.plan.name + w.plan.styleWords() + "，" + w.plan.houses.size() + " 栋房子" + w.plan.squareWords() + w.plan.portWords() + (w.plan.airport != null ? "，机场在中心以外 " + (int) Math.hypot(w.plan.airport.x((int) com.yourname.radaraddon.campaign.city.CityAirport.AC, 60) - cd.x[zone], w.plan.airport.z((int) com.yourname.radaraddon.campaign.city.CityAirport.AC, 60) - cd.z[zone]) + " 格" : "")
                            + (made ? "，机场场地是改地形造出来的" : "") + (drained ? "，城里的浅水塘填平了" : "") + (fill + cut > 0 ? "，场地四周修坡（填 " + fill + "、挖 " + cut + " 方块）" : "")
                            + "，共 " + w.ox.length + " 个方块。开始施工：离你近的区块先盖");
                } else CampaignCities.tell(l, zone, "规划完成：" + w.plan.name + w.plan.styleWords() + "（" + CityIdentity.zh(w.plan.kind, w.plan.province, false) + "），" + w.plan.houses.size() + " 栋房子"
                        + w.plan.squareWords() + w.plan.portWords() + "，共 " + w.ox.length + " 个方块。开始施工：离人近的区块先盖");
                w.requested = false;
                return 0;
            }
            default: return 0;
        }
    }

    // Snapshot planned as well as completed roads. The gate itself must stay open for the main street.
    private static void reserveRoads(ServerLevel level, CityHeights h, int ex, int ez) {
        int pad = CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders() + 3;
        for (var graph : CampaignRoadData.get(level).graphs) if (graph != null)
            for (var edge : graph.edges) if (edge.usable())
                for (int i=0; i<edge.points(); i++) {
                    int x=edge.px[i], z=edge.pz[i];
                    if (x<h.x0-pad || x>=h.x0+h.size+pad || z<h.z0-pad || z>=h.z0+h.size+pad) continue;
                    h.reserveRoad(x,z,pad,ex,ez);
                }
        reserveRoads(CampaignTrunkRoads.net(),h,ex,ez);
    }

    /** The road graph only stores scattered waypoints and does not contain the native railway. */
    static void reserveRoads(ContinentTrunkNet net,CityHeights h,int ex,int ez) {
        if(net.lines().isEmpty()) return;
        int endX=h.x0+h.size,endZ=h.z0+h.size;
        int dx=ex-(h.x0+h.size/2),dz=ez-(h.z0+h.size/2);
        double gateWidth=CampaignCities.PARAMS.streetHalf*Math.hypot(dx,dz);
        for(int bx=h.x0&~15;bx<endX;bx+=16) for(int bz=h.z0&~15;bz<endZ;bz+=16) {
            // 12 covers the far corner of this 16x16 tile. Query only its spatial bucket.
            if(!net.reserved(bx+8,bz+8,12+2)) continue;
            for(int x=Math.max(bx,h.x0);x<Math.min(bx+16,endX);x++)
                for(int z=Math.max(bz,h.z0);z<Math.min(bz+16,endZ);z++) {
                    if(!net.reserved(x,z,2)) continue;
                    // Only the two-block verge may open at the gate. Never remove an old
                    // veto, break a rail reservation or mark the carriageway buildable.
                    int a=x-ex,b=z-ez;
                    if(gateWidth>0 && Math.abs(a)<=12 && Math.abs(b)<=12
                            && Math.abs((double)a*dz-(double)b*dx)<=gateWidth
                            && !net.reserved(x,z,0) && net.nearest(x,z,14,true)==null) continue;
                    h.blocked.add(CityPlan.cell(x,z));
                }
        }
    }

    /** Final worker-side veto before indexing, including mainland plans verified inline.
     * Check the whole lot: a rotated house may have clear occupied cells but a clipped corner. */
    static boolean clearsRoads(ContinentTrunkNet net,CityPlan plan) {
        if(net.lines().isEmpty() || !net.intersectsDisc(plan.cx,plan.cz,plan.radius+32)) return true;
        for(var house:plan.houses) {
            int[] r=house.rect;
            if(!net.intersects(r[0],r[1],r[2],r[3],0)) continue;
            for(int x=r[0];x<=r[2];x++) for(int z=r[1];z<=r[3];z++)
                if(net.reserved(x,z,0)) return false;
        }
        for(long c:plan.street.keySet())
            if(net.reserved(CityPlan.cellX(c),CityPlan.cellZ(c),0)) return false;
        return true;
    }

    private static void startPlan(CampaignCityData cd, int zone, CampaignCityWork w) {
        CityHeights h = w.heights;
        int x = cd.x[zone], z = cd.z[zone], ex = cd.ex[zone], ez = cd.ez[zone], ey = cd.ey[zone];
        long seed = cd.seed[zone];
        CityParams params = params(cd, zone);
        // A city already under construction must replay exactly its saved survey.
        var net=cd.state[zone]==CampaignCityData.SITED ? CampaignTrunkRoads.net() : ContinentTrunkNet.EMPTY;
        boolean chart=cd.state[zone]==CampaignCityData.SITED || cd.charts[zone]==null;
        w.future = CompletableFuture.supplyAsync(() -> {
            CityPlan plan=CityPlanner.plan(h, params, x, z, ex, ez, ey, seed);
            if(!clearsRoads(net,plan)) {
                // Reuse the existing empty-site retry before any write or construction checkpoint.
                plan=new CityPlan(x,z,params.radius);
                plan.log.add("transport corridor overlaps a building lot or street");
            }
            var index=new CampaignCityWork.Index(plan);
            if(chart && index.plan.size()>0) {
                try {index.chart=OperationAtlas.tile(index.plan,h);}
                catch(RuntimeException error) {
                    RadarAddonMod.LOGGER.warn("[Operations] City {} will retry charting on map request",zone,error);
                }
            }
            return index;
        }, pool());
        w.phase = 3;
    }

    /** PL-016 S4a: the town's journal if it is in memory already (else null: read from its file off the server thread). */
    static CampaignRoadJournal journalIfLoaded(int slot) {
        CampaignRoadJournal j = JOURNALS[slot];
        return j != null && j.loaded ? j : null;
    }

    /**
     * User 11-08 (CampaignCityRoofFix): a town's journal read off the server thread becomes its own (saved and undone with it), unless
     * one was loaded meanwhile: that one is kept and returned.
     */
    static CampaignRoadJournal adopt(int slot, CampaignRoadJournal read) {
        CampaignRoadJournal j = JOURNALS[slot];
        if (j != null && j.loaded) return j;
        JOURNALS[slot] = read;
        return read;
    }

    /**
     * PL-016 S3 (asked by the siege session): a built town planned again from its saved snapshot, on the planner pool; null without a
     * snapshot or when it was built by another planner version (the plan would not be the town that stands). Not kept here: the
     * caller holds it as long as it needs it (a capital's plan is large).
     */
    static CompletableFuture<CityPlan> replan(CampaignCityData cd, int slot) {
        return replan(cd,slot,java.util.function.Function.identity());
    }

    // Reduce a temporary plan to its raster on the same worker before another city can allocate.
    static <T> CompletableFuture<T> replan(CampaignCityData cd,int slot,java.util.function.Function<CityPlan,T> result){
        CityHeights h = cd.heights[slot];
        if (h == null || !CityPlanner.compatible(cd.planner[slot])) return null;   // CITY-32: v38 too, planned as it was (params)
        int x = cd.x[slot], z = cd.z[slot], ex = cd.ex[slot], ez = cd.ez[slot], ey = cd.ey[slot];
        long seed = cd.seed[slot];
        CityParams params = params(cd, slot);
        return CompletableFuture.supplyAsync(() -> result.apply(CityPlanner.plan(h, params, x, z, ex, ez, ey, seed)), pool());
    }

    /**
     * RAIL-2: a town's plan while it is in memory, else null: a building town's from the first tick after a restart once re-planned
     * from its snapshot (seconds; never when it was begun by another planner version: paused), a built town's only in the session it
     * was finished in (a built town is not planned again: {@link #replan}).
     */
    static CityPlan planOf(int slot) {
        CampaignCityWork w = WORK[slot];
        return w == null || w.phase < 5 || w.finishing ? null : w.plan;
    }

    static CityParams params(CampaignCityData cd, int zone) {
        CityParams params = CampaignCities.PARAMS.copy();
        params.citySlot = zone;
        var trunks=CampaignTrunkRoads.net();
        params.trunkStreets = !trunks.lines().isEmpty();
        params.trunkEntrance = trunks.reserved(cd.ex[zone],cd.ez[zone],2)
                && trunks.nearest(cd.ex[zone],cd.ez[zone],14,false)!=null;
        params.radius = cd.radius[zone];                    // CITY-8: the site's own radius (larger on water and hills)
        params.province = CampaignCityData.zoneOf(zone);    // CITY-11: each zone a province with its own style (CITY-31: the place's zone)
        params.capital = CityParams.capitalRadius(cd.radius[zone]);   // CITY-21: the capital (zone 0, sited with room for it) has the airport
        // CITY-32: a town planned by an older planner this one makes again exactly (v38: its narrower main street) is planned as it was
        if (cd.state[zone] >= CampaignCityData.BUILDING) CityPlanner.forVersion(params, cd.planner[zone]);
        // CITY-36: the land's climate round the site (v42: its fringe's nature, its earthworks' turf, its hedges)
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (params.version >= 54 && server != null && CampaignSavedData.get(server.overworld()).zoneCount() == 1)
            params.province = com.yourname.radaraddon.campaign.city.CityIdentity.mainlandProvince(
                    server.overworld().getSeed(), cd.x[zone], cd.z[zone]);
        if (params.version >= 42 && server != null) params.climate = CampaignCityClimate.at(server.overworld(), cd.x[zone], cd.z[zone], cd.radius[zone], cd.heights[zone]);
        return params;
    }

    /** CITY-11: each zone's town {name, kind, province} for the entry title and the status, with the site it belongs to; not saved. */
    private static final String[][] WHO = new String[SLOTS][];
    private static final long[] WHO_SITE = new long[SLOTS];
    @SuppressWarnings("unchecked")
    private static final CompletableFuture<String[]>[] WHO_FUTURE = new CompletableFuture[SLOTS];

    /**
     * The town of a zone, from its plan in memory or worked out from its saved snapshot on the planner's thread (a built town after a
     * restart); null until known (a sited town before its snapshot, or while it is worked out).
     */
    static String[] who(CampaignCityData cd, int zone) {
        long site = cd.seed[zone] ^ ((long) cd.x[zone] << 32) ^ (cd.z[zone] & 0xFFFFFFFFL);
        if (WHO_SITE[zone] != site) { WHO[zone] = null; WHO_FUTURE[zone] = null; WHO_SITE[zone] = site; }   // another site since
        CampaignCityWork w = WORK[zone];
        if (w != null && w.plan != null && !w.plan.name.isEmpty()) return WHO[zone] = new String[]{w.plan.name, w.plan.kind, w.plan.province};
        if (WHO[zone] != null) return WHO[zone];
        CityHeights h = cd.heights[zone];
        if (h == null) return null;
        if (WHO_FUTURE[zone] == null) {
            CityParams params = params(cd, zone);
            int x = cd.x[zone], z = cd.z[zone];
            long seed = cd.seed[zone];
            WHO_FUTURE[zone] = CompletableFuture.supplyAsync(() -> CityPlanner.who(h, params, x, z, seed), pool());
        } else if (WHO_FUTURE[zone].isDone()) {
            try { WHO[zone] = WHO_FUTURE[zone].get(); } catch (Exception ex) { RadarAddonMod.LOGGER.warn("Campaign city zone {}: its name could not be worked out: {}", zone, ex.toString()); WHO[zone] = new String[]{"", "", ""}; }
            WHO_FUTURE[zone] = null;
        }
        return WHO[zone];
    }

    /** The road's end at the city: the built centreline point of the city's edge nearest the centre, outside the disc; null until that
     *  edge is fixed (started, or verified by the virtual run). {x, z, paved y}. */
    static int[] roadEnd(ServerLevel l, int zone, CampaignCityData cd) {
        int area = CampaignCityData.zoneOf(zone);                  // CITY-31: the place's zone has the road graph
        RoadGraph g = CampaignRoadData.get(l).graphs[area];
        if (g == null) return null;
        int id = CampaignCities.CITY_ID + zone;
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (RoadEdge e : g.edges) {
            if (!e.usable() || (e.a != id && e.b != id) || !CampaignRoadVerify.allowed(area, e)) continue;
            for (int i = 0; i < e.px.length; i++) {
                if (!RoadKind.built(e.kind[i]) || e.kind[i] == RoadKind.APRON) continue;
                double dd = Math.hypot(e.px[i] - cd.x[zone], e.pz[i] - cd.z[zone]);
                if (dd < bd) { bd = dd; best = new int[]{e.px[i], e.pz[i], e.py[i] - 1}; }
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ building

    private static int build(ServerLevel l, CampaignCityData cd, int zone, CampaignCityWork w, int budget) {
        int size = CityHeights.span(cd.radius[zone]);
        if (w.far != null && !w.far.observed(l)) {
            w.far.release(l); w.releasePondDependencies(); w.far = null;
        }
        boolean remote = CampaignCityFarWork.allowed(l, cd.x[zone], cd.z[zone], size) && (w.far != null ? w.far.hasBudget(l) : CampaignCityFarWork.hasBudget(l, cd.x[zone], cd.z[zone], size));
        if (remote && w.far == null && (CampaignConstruction.enabled(l) || !near(l, cd.x[zone], cd.z[zone], cd.radius[zone] + NEAR))) {
            if (w.localShapes != null) { w.localShapes.release(l); w.localShapes = null; }
            w.far = new CampaignCityFarWork(l, cd.x[zone] - size / 2, cd.z[zone] - size / 2, size, OWNERS[zone]);
        }
        if (w.far != null && !remote) {
            w.far.pause(l);
            w.releasePondDependencies();
            if (!near(l, cd.x[zone], cd.z[zone], cd.radius[zone] + NEAR)) return 0;
        }
        if (w.phase != 5 || w.plan == null) {
            if (w.phase == 3 && w.future != null) {               // a building city re-plans from its saved snapshot after a restart
                if (!w.future.isDone()) return 0;
                try { w.install(w.future.get()); w.future = null; }
                catch (Exception ex) { return retry(l, zone, w, "re-plan", ex); }
                cd.fixtures(zone, w.fixtures);                       // a city begun before the fixtures key existed gets them now
                cd.guns(zone, CampaignCityData.GUNS_PLANNED, w.plan.guns, null);
                w.phase = 5;
                if (w.chart!=null && cd.charts[zone]==null) {
                    cd.charts[zone]=w.chart;
                    cd.setDirty();
                }
                if (cd.shapeTotal[zone]>0) {
                    if (cd.shapeTotal[zone]==w.byChunk.size() && cd.doneChunks[zone].containsAll(w.byChunk.keySet()))
                        w.beginShapes();
                    else { cd.shapeTotal[zone]=cd.shapeCursor[zone]=0; cd.setDirty(); }
                }
            } else {
                if (!cd.replanAllowed(zone)) {                    // begun by another planner version: do not go on building a different plan
                    if (!STALE[zone]) { STALE[zone] = true; RadarAddonMod.LOGGER.warn("Campaign city zone {} was begun with planner v{}, this build has v{}: building paused (/campaign cities undo removes it)", zone, cd.planner[zone], CityPlanner.VERSION); }
                    return 0;
                }
                w.inlineCheck=CampaignConstruction.enabled(l);
                w.heights = cd.heights[zone];
                startPlan(cd, zone, w);
                return 0;
            }
        }
        if (l.players().isEmpty()) return 0;
        if (w.finishing) {
            w.remoteWriting = w.far != null && remote;
            return finishConnections(l, cd, zone, w, remote, 0);
        }
        long now = l.getGameTime();
        if (w.orderedAt == Long.MIN_VALUE || now - w.orderedAt >= 20) {                            // nearest chunks first, re-sorted once a second
            w.order.removeIf(cd.doneChunks[zone]::contains);
            // Resolve moving VS positions once, so sorting sees a consistent snapshot.
            var players = l.players().stream().filter(CampaignCities::cityPlayer).map(CampaignIntel::playerPos).toList();
            w.order.sort(java.util.Comparator.comparingDouble(c -> {
                int x = ChunkPos.getX(c)*16+8, z = ChunkPos.getZ(c)*16+8;
                double best = Double.MAX_VALUE;
                for (var player : players) {
                    double dx = player.x-x, dz = player.z-z;
                    best = Math.min(best, dx*dx + dz*dz);
                }
                return best;
            }));
            if (w.far != null) w.far.reordered(w.order);
            w.orderedAt = now;
        }
        CampaignRoadJournal j = journalIfLoaded(zone);
        if (j == null) {
            // A restored city may have millions of journal entries. The worker only reads a
            // private snapshot, and a concurrent server-thread undo or repair wins adoption.
            var read = READING.computeIfAbsent(zone, slot -> {
                CampaignRoadJournal snapshot = new CampaignRoadJournal(100 + slot);
                var file = snapshot.file(l.getServer());
                return CompletableFuture.supplyAsync(() -> {
                    snapshot.read(file, true, new CampaignJournalPacer());
                    return snapshot;
                }, pool());
            });
            if (!read.isDone()) return 0;
            try { j = adopt(zone, read.join()); }
            catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException ex) {
                return retry(l, zone, w, "journal", ex);
            }
        }
        READING.remove(zone);
        CampaignRoadGround ground = new CampaignRoadGround(l);
        boolean[] done = {false};
        int written = 0;
        CampaignCityLock.writing = zone;                             // this city's own fixtures do not stop its builder
        long t0 = System.nanoTime();
        try {
            w.remoteWriting = w.far != null && remote;
            CampaignCityPondStep filling = w.resumePendingPond(l, j, ground, budget);
            if (filling != null) return filling.writes();
            for (int batchAt = 0; batchAt < w.order.size(); batchAt++) {
                long c = w.order.get(batchAt);
                // CITY-15: a chunk felling its trees looks round more than it writes; the time cap keeps the tick short
                if (written >= budget || (w.remoteWriting ? !CampaignConstruction.cityWork(l)
                        : System.nanoTime() - t0 > TICK_NANOS)) break;
                if (cd.doneChunks[zone].contains(c)) continue;
                int chosen = w.far != null && remote ? w.far.claimWrite(l, w.order, batchAt, cd.doneChunks[zone]) : batchAt;
                if (chosen < 0) break;
                c = w.order.get(chosen);
                if (w.far != null && remote && !CampaignConstruction.cityWork(l)) break;
                if (l.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) == null) {
                    if (w.far != null && remote) break;
                    continue;
                }
                w.remoteWriting = w.far != null && remote;
                if(w.inlineCheck && !w.checkChunk(l,ground,c)){
                    if(w.far!=null && remote) w.far.incomplete(w.order,chosen);
                    break;
                }
                int changed = w.write(l, j, ground, c, budget - written, w::state, done, cd.doneChunks[zone]);
                written += changed;
                if (done[0]) {
                    cd.doneChunks[zone].add(c); cd.setDirty();
                    if (w.far == null || !remote) w.reshape(l, c, cd.doneChunks[zone]);
                    w.releasePondDependencies();
                }
                if (w.far != null && remote) {
                    if (!done[0]) { w.far.incomplete(w.order, chosen); break; }
                    w.far.wrote(l, w.order, batchAt, chosen);
                    if (chosen != batchAt) batchAt--; // keep the first cold request in flight
                    if (!CampaignConstruction.moreCityWork()) break;
                }
            }
        } finally {
            CampaignCityLock.writing = -1;
        }
        if (!w.byChunk.isEmpty() && cd.doneChunks[zone].size() >= w.byChunk.size() && cd.doneChunks[zone].containsAll(w.byChunk.keySet())) {
            w.beginShapes();
            cd.shapeTotal[zone]=w.byChunk.size();
            cd.setDirty();
            if(w.far!=null)w.far.release(l);
            // At most two resident coordinate sets. Additional towns wait on disk, never at admission.
            if(otherTails(cd,zone)>=2){reset(l,zone,w);WORK[zone]=null;}
            return written;
        }
        return finishConnections(l, cd, zone, w, remote, written);
    }

    private static int finishConnections(ServerLevel l, CampaignCityData cd, int zone, CampaignCityWork w, boolean remote, int written) {
        // CITY-28: the freight line's curves into their end blocks once both are built (the city stays building until they are in)
        int curvesLeft = w.plan.railCurves.isEmpty() ? 0
                : w.far != null && remote && cd.doneChunks[zone].size() >= w.byChunk.size()
                    ? w.far.curves(l, w, cd.doneChunks[zone], !farPairBusy(zone)) : w.curves(l, cd.doneChunks[zone]);
        if (w.remoteWriting && !CampaignConstruction.cityWork(l)) return written;
        if (!w.finishing || curvesLeft != 0) return written;
        return finishShapes(l, cd, zone, w, remote, written);
    }

    private static int finishShapes(ServerLevel l, CampaignCityData cd, int zone, CampaignCityWork w, boolean remote, int written) {
        boolean shaped;
        {
            CampaignCityFarWork finishing = w.far;
            if (finishing == null) {
                if (w.localShapes == null) w.localShapes = CampaignCityFarWork.loadedShapes(UUID.nameUUIDFromBytes(
                        ("radaraddon-city-local-shapes-" + zone).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                finishing = w.localShapes;
            }
            boolean remoteShapes = w.far != null && remote;
            int total = w.byChunk.size();
            if (cd.shapeTotal[zone] != total || cd.shapeCursor[zone] >= total) {
                cd.shapeCursor[zone] = 0;
                cd.shapeTotal[zone] = total;
            }
            finishing.resumeShapes(cd.shapeCursor[zone], total);
            shaped = finishing.shapes(l, w, !remoteShapes || !farPairBusy(zone), remoteShapes);
            if (finishing.completedShapes() > cd.shapeCursor[zone]) {
                cd.shapeCursor[zone] = finishing.completedShapes();
                cd.setDirty();
            }
        }
        if (shaped) {
            if (w.far != null) w.far.release(l);
            if (w.localShapes != null) { w.localShapes.release(l); w.localShapes = null; }
            w.releasePondDependencies();
            cd.state[zone] = CampaignCityData.BUILT;
            if (cd.radius[zone] >= CityParams.TOWN_RADIUS)
                CampaignRailLines.completed(l, cd, zone, w.plan.station);
            // Older, smaller towns also carry three coordinates and a chunk
            // index per block. Keep just the name once every shape is final.
            if (!w.plan.name.isEmpty()) who(cd, zone);
            WORK[zone] = null;
            cd.setDirty();
            RadarAddonMod.LOGGER.info("Campaign city of zone {} complete ({} blocks journaled)", zone, journalIfLoaded(zone)==null ? "on disk" : journalIfLoaded(zone).size());
            CampaignCities.tell(l, zone, w.plan.name + " 建成了");
        }
        return written;
    }

    /** Block state from a plan string ("minecraft:oak_stairs[facing=north,half=bottom]"); a Create / CBC block the pack lacks or whose
     *  state the mod rejects takes its vanilla stand-in (CityBlocks.fallback, CITY-4); stone bricks if neither can be read. */
    static BlockState state(String id) {
        return STATES.computeIfAbsent(id, s -> {
            BlockState got = parse(s);
            String alt = got == null ? com.yourname.radaraddon.campaign.city.CityBlocks.alternative(s) : null;   // CITY-17: Create's track for Steam 'n' Rails'
            if (got == null && alt != null) got = parse(alt);
            if (got == null) got = parse(com.yourname.radaraddon.campaign.city.CityBlocks.fallback(s));
            if (got == null) { RadarAddonMod.LOGGER.warn("Campaign city: unknown block {}, stone bricks instead", s); got = Blocks.STONE_BRICKS.defaultBlockState(); }
            return got;
        });
    }

    private static BlockState parse(String s) {
        try { return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState(); }
        catch (Exception bad) { return null; }
    }

    // ------------------------------------------------------------------ helpers, commands

    /**
     * CITY-21 (user 11-04 "一直在借区块没反应", the capital at "借区块" for good): the city's square is borrowed BAND chunk columns at
     * a time (all its rows), for the snapshot and again for the virtual run. AmmoChunkLeases keeps at most MAX_ACTIVE (512) tickets in
     * a world, and the whole square at once - a capital's 34 x 34 chunks, a grown town's 26 x 26 - never was all loaded: preparation
     * gave up after 5 minutes and began again, for ever. 8 columns of 34 rows is 272 tickets.
     */
    static final int BAND = 8;

    /** How many bands the square of side {@code size} from {@code x0} has. */
    static int bands(int x0, int size) {
        return (((x0 + size - 1) >> 4) - (x0 >> 4)) / BAND + 1;
    }

    /** A band's first and last chunk column. */
    static int[] band(int x0, int size, int b) {
        int c0 = (x0 >> 4) + b * BAND;
        return new int[]{c0, Math.min((x0 + size - 1) >> 4, c0 + BAND - 1)};
    }

    /** Borrows the work's band (renewed every 20 ticks); true once all its chunks are loaded. After 5 minutes the work starts over. */
    private static boolean borrow(ServerLevel l, int zone, CampaignCityWork w, int x0, int z0, int size) {
        int[] cb = band(x0, size, w.band);
        int cz0 = z0 >> 4, cz1 = (z0 + size - 1) >> 4;
        if (!w.requested || l.getGameTime() % 20 == 0) {
            for (int cx = cb[0]; cx <= cb[1]; cx++)
                for (int cz = cz0; cz <= cz1; cz++) AmmoChunkLeases.request(l, OWNERS[zone], new ChunkPos(cx, cz), LeasePurpose.PREPARATION, 1);
            if (!w.requested) { w.requested = true; w.since = l.getGameTime(); }
        }
        if (w.loaded) return true;
        boolean ready = true;
        for (int cx = cb[0]; cx <= cb[1] && ready; cx++)
            for (int cz = cz0; cz <= cz1 && ready; cz++)
                if (l.getChunkSource().getChunkNow(cx, cz) == null) ready = false;
        if (ready) return w.loaded = true;
        if (l.getGameTime() - w.since > 6000) {
            RadarAddonMod.LOGGER.info("Campaign city zone {}: chunks of band {}/{} did not load in 5 minutes; tries again later", zone, w.band + 1, bands(x0, size));
            reset(l, zone, w);
        }
        return false;
    }

    /** The band is done: its chunks given back, the next band's turn. */
    private static void nextBand(ServerLevel l, int zone, CampaignCityWork w) {
        AmmoChunkLeases.release(l, OWNERS[zone]);
        w.band++;
        w.requested = false;
        w.loaded = false;
    }

    /** The plan's blocks by band (from its blocks by chunk) for the virtual run: w.vorder, and w.vstart[b] where band b begins. */
    private static void verifyOrder(CampaignCityWork w, int x0, int size) {
        int nb = bands(x0, size), c0 = x0 >> 4;
        int[] start = new int[nb + 1];
        for (Map.Entry<Long, int[]> e : w.byChunk.entrySet()) start[Math.max(0, Math.min(nb - 1, Math.floorDiv(ChunkPos.getX(e.getKey()) - c0, BAND))) + 1] += e.getValue().length - 1;
        for (int b = 0; b < nb; b++) start[b + 1] += start[b];
        int[] at = start.clone(), order = new int[start[nb]];
        for (Map.Entry<Long, int[]> e : w.byChunk.entrySet()) {
            int b = Math.max(0, Math.min(nb - 1, Math.floorDiv(ChunkPos.getX(e.getKey()) - c0, BAND)));
            int[] list = e.getValue();
            for (int q = 1; q < list.length; q++) order[at[b]++] = list[q];
        }
        w.vorder = order;
        w.vstart = start;
    }

    private static int retry(ServerLevel l, int zone, CampaignCityWork w, String stage, Exception cause) {
        RadarAddonMod.LOGGER.warn("Campaign city {} {} failed, retry in 200 ticks", zone, stage, cause);
        reset(l, zone, w);
        WORK[zone] = null; // discard partial arrays and the failed future, never the saved snapshot
        RETRY_AFTER[zone] = l.getGameTime() + 200;
        return 0;
    }

    private static void reset(ServerLevel l, int zone, CampaignCityWork w) {
        RETRY_AFTER[zone] = 0;
        var pending = READING.remove(zone);
        if (pending != null) pending.cancel(false);
        AmmoChunkLeases.release(l, OWNERS[zone]);
        if (w.far != null) {
            w.far.release(l); w.far = null;
            if (w.future != null) w.future.cancel(true);
            if (w.entry != null) { w.entry.cancel(true); w.entry = null; }
        }
        if (w.localShapes != null) { w.localShapes.release(l); w.localShapes = null; }
        w.clearPondWork(); // explicit undo/drop/forced paths retire the persistent intent before reaching this reset
        w.discardIndex();
        w.finishing = false; w.phase = 0; w.future = null; w.heights = null; w.requested = false; w.band = 0; w.loaded = false;
    }

    /** CITY-31: the city's preparation has begun (this server run): its place is not given up to another. */
    static boolean begun(int slot) {
        CampaignCityWork w = WORK[slot];
        return w != null && w.phase > 0;
    }

    /** CITY-31: another city is in its preparation (borrowing chunks, reading the ground, planning, its virtual run). */
    private static boolean largeBuildBusy(CampaignCityData cd, int slot) {
        if (cd.radius[slot] < CityParams.TOWN_RADIUS) return false;
        for (int i=0; i<SLOTS; i++) if (i!=slot && cd.radius[i]>=CityParams.TOWN_RADIUS && cd.state[i]!=CampaignCityData.BUILT
                && WORK[i]!=null && WORK[i].phase>0) {
            if (!background(cd,i)) return true;
        }
        return false;
    }

    private static boolean preparing(CampaignCityData cd,int self, boolean remote) {
        for (int k = 0; k < SLOTS; k++) {
            CampaignCityWork w = WORK[k];
            if (k != self && !background(cd,k) && w != null && w.phase >= 1 && w.phase <= 4 && (remote || w.far == null)) return true;
        }
        return false;
    }

    private static boolean farPairBusy(int self) {
        for (int k = 0; k < SLOTS; k++) {
            CampaignCityWork other = WORK[k];
            if (k != self && other != null && other.far != null && other.far.holdsCurvePair()) return true;
        }
        return false;
    }

    /** CITY-31: the angle (atan2(dz, dx)) from x, z to the nearest player; 0 with none. */
    static double towardsNearest(ServerLevel l, int x, int z) {
        double best = Double.MAX_VALUE, a = 0;
        for (ServerPlayer pl : l.players()) {
            if (!CampaignCities.cityPlayer(pl)) continue;
            var q = CampaignIntel.playerPos(pl);
            double d = Math.hypot(q.x - x, q.z - z);
            if (d < best) { best = d; a = Math.atan2(q.z - z, q.x - x); }
        }
        return a;
    }

    /** CITY-31: a town's own way in {x, z, ground y} towards {@code prefer} or the gentlest dry way (CitySiting.townEntry), TOWN_WAY_IN past its rim. */
    static int[] ownWayIn(com.yourname.radaraddon.campaign.city.CityTerrain t, int x, int z, int r, double prefer) {
        int[] w = com.yourname.radaraddon.campaign.city.CitySiting.townWayIn(com.yourname.radaraddon.campaign.city.CitySiting.townEntry(t, x, z, r, prefer), r);
        return new int[]{x + w[0], z + w[1], t.ground(x + w[0], z + w[1])};
    }

    private static boolean near(ServerLevel l, int x, int z, double r) {
        return nearest(l, x, z) <= r;
    }

    private static double nearest(ServerLevel l, int x, int z) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer pl : l.players()) { if (!CampaignCities.cityPlayer(pl)) continue; var q = CampaignIntel.playerPos(pl); best = Math.min(best, Math.hypot(q.x - x, q.z - z)); }
        return best;
    }

    /** The town planner's thread (plans, names, and the capital test command's search, one after another). */
    static synchronized java.util.concurrent.ExecutorService pool() {
        if (pool == null) pool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(() -> CityPlan.runWorker(r, new CityPlanningSlice()), "radaraddon-campaign-city");
            t.setDaemon(true);
            return t;
        });
        return pool;
    }

    static String status(ServerLevel l) {
        return status(l, null);
    }

    /** The zones' state; with the asker's position, how far each site is and whether that is near enough to start (CITY-21). */
    static String status(ServerLevel l, net.minecraft.world.phys.Vec3 at) {
        CampaignCityData cd = CampaignCityData.get(l);
        StringBuilder sb = new StringBuilder();
        CampaignSavedData data=CampaignSavedData.get(l);
        if(data.zoneCount()==1){
            int total=0,complete=0;
            for(int i=0;i<SLOTS;i+=CampaignCityData.ZONES) if(cd.vertex(i)){
                total++;if(cd.state[i]==CampaignCityData.BUILT || background(cd,i))complete++;
            }
            sb.append("大陆城镇  已选址 ").append(total).append('/').append(CampaignCities.perZone(data))
              .append("  主体已建成 ").append(complete).append("  ")
              .append(!CampaignCities.enabled(data)||!CampaignConstruction.enabled(l)?"暂停":
                  CampaignConstruction.citySpare(l)?"加速施工":
                  CampaignConstruction.hasBudget(l) || l.getServer().getAverageTickTime() <= 32 ? "限速施工":"等待服务器空闲").append('\n');
        }
        sb.append(CampaignCities.rate()).append("，服务器平均 ")
          .append(Math.round(l.getServer().getAverageTickTime() * 10) / 10.0).append(" ms/刻").append('\n');
        sb.append(VillageContinuation.status(l)).append('\n');
        String[] phases = {"等候准备", "借区块", "读地面", "规划中", "虚拟施工", "施工"};
        for (int z = 0; z < SLOTS; z++) {
            if (cd.state[z] == CampaignCityData.NONE && !UNDO[z]) continue;   // CITY-31: the places in use only
            sb.append("城").append(z).append("（区").append(CampaignCityData.zoneOf(z)).append("）").append(' ').append(background(cd,z)?"主体已建成（后台收尾）":CampaignCityData.STATES[Math.min(cd.state[z], CampaignCityData.STATES.length - 1)]);
            if (cd.sited(z)) sb.append(" @").append(cd.x[z]).append(',').append(cd.z[z]).append(" 半径").append(cd.radius[z]);
            // CITY-39: the planner it is (to be) built with - a town begun under an older one keeps that one's plan (the user's 11-14 capital: v38/39)
            if (cd.state[z] == CampaignCityData.BUILDING || cd.state[z] == CampaignCityData.BUILT) sb.append(" 规划v").append(cd.planner[z]);
            String[] who = cd.state[z] == CampaignCityData.BUILDING || cd.state[z] == CampaignCityData.BUILT ? who(cd, z) : null;
            if (who != null && !who[0].isEmpty()) sb.append(' ').append(who[0]).append('（').append(CityIdentity.zh(who[1], who[2], CityParams.capitalRadius(cd.radius[z]))).append('）');
            CampaignCityWork w = WORK[z];
            boolean live = cd.state[z] == CampaignCityData.SITED || cd.state[z] == CampaignCityData.BUILDING;
            if (background(cd,z) && (w==null || !w.finishing)) sb.append(" 校正待续 ").append(cd.shapeCursor[z]).append('/').append(cd.shapeTotal[z]);
            if (live && RETRY_AFTER[z] > l.getGameTime()) sb.append(" 重试等待 ").append(RETRY_AFTER[z] - l.getGameTime()).append(" 刻");
            if (live && READING.containsKey(z)) sb.append(" 读取施工记录");
            if (live && w != null && w.far != null && w.far.bypassed > 0) sb.append(" 就绪优先 ").append(w.far.bypassed).append(" 次");
            if (w != null && live) sb.append(' ').append(background(cd,z)?"":phases[Math.min(w.phase, phases.length - 1)]).append(w.plan != null ? " 房" + (w.finishing ? w.finalHouses : w.plan.houses.size()) + " 块" + (w.finishing ? w.finalBlocks : w.plan.size()) : "");
            if (at != null && cd.sited(z)) {
                int dist = (int) Math.hypot(at.x - cd.x[z], at.z - cd.z[z]), need = cd.radius[z] + NEAR;
                sb.append(" 离你 ").append(dist).append(" 格");
                if (cd.state[z] == CampaignCityData.SITED && dist > need) {
                    if (CampaignCityFarWork.allowed(l, cd.x[z], cd.z[z], CityHeights.span(cd.radius[z]))) sb.append("（后台施工，无需靠近）");
                    else sb.append("（走到 ").append(need).append(" 格内可开始准备）");
                }
            }
            if (cd.state[z] == CampaignCityData.SITED && (w == null || w.phase == 0) && cd.captureAt[z] > 0)
                sb.append(" 地形待续 ").append(cd.captureAt[z]);
            if (w != null && (w.phase == 1 || w.phase == 2 || w.phase == 4) && cd.state[z] == CampaignCityData.SITED) {   // CITY-21: which band of the square
                int size = CityHeights.span(cd.radius[z]);
                if (w.far != null) {
                    if(w.phase==1)sb.append(" 地形 ").append(w.far.chunkIndex).append('/').append(w.far.window.chunks());
                    if(w.phase==4 && !w.inlineCheck)sb.append(" 校验 ").append(w.verifyAt).append('/').append(w.ox.length);
                }
                else sb.append(" 第").append(Math.min(w.band + 1, bands(cd.x[z] - size / 2, size))).append('/').append(bands(cd.x[z] - size / 2, size)).append("片");
            }
            if (cd.state[z] >= CampaignCityData.BUILDING && w != null && w.byChunk != null) sb.append(" 区块 ").append(cd.doneChunks[z].size()).append('/').append(w.byChunk.size());
            else if (cd.state[z] == CampaignCityData.BUILT && cd.radius[z] < CityParams.TOWN_RADIUS && cd.shapeTotal[z] > 0)
                sb.append(" 区块 ").append(cd.doneChunks[z].size()).append('/').append(cd.shapeTotal[z]);
            if (w != null && cd.state[z] == CampaignCityData.BUILDING && w.plan != null) {
                if (w.inlineCheck && !w.finishing) sb.append(" 随建随验");
                if (w.finishing && w.curvesDone.size() == w.plan.railCurves.size()) sb.append(" 连接校正 ").append(cd.shapeCursor[z]).append('/').append(w.byChunk.size());
                else if (cd.doneChunks[z].size() >= w.byChunk.size())
                    sb.append(" 铁路连接 ").append(w.curvesDone.size()).append('/').append(w.plan.railCurves.size());
            }
            sb.append(CampaignCityGuns.words(cd, z));                // PL-016 S4a: its air defence
            sb.append(CampaignCityRepair.status(z));                  // CITY-33: damage still to mend
            if (UNDO[z]) sb.append(" 拆除中");
            if (!cd.replanAllowed(z)) sb.append(" 规划器版本不符（建城 v").append(cd.planner[z]).append("，当前 v").append(CityPlanner.VERSION).append("）：暂停续建，可 undo");
            sb.append('\n');
        }
        if (sb.length() == 0) sb.append("还没有城镇（玩家走进控制区后自动选址）\n");
        if (CampaignCities.capitalHeld()) sb.append("首都试了几处都没建成，本次开服不再自动找首都（可用 /campaign cities capital）\n");
        String job = CampaignCities.searching();                    // CITY-21: the test command's search
        if (job != null) sb.append(job).append('\n');
        return sb.toString();
    }

    static String undo(ServerLevel l, int zone) {
        CampaignCityData cd = CampaignCityData.get(l);
        if (zone < 0 || zone >= SLOTS || !cd.sited(zone)) return "城 " + zone + " 没有城镇（/campaign cities status 看编号）";
        if (!CampaignCityPondIntents.cancel(l, zone)) return "城 " + zone + " 的填土记录未能安全取消，尚未开始 undo；请检查服务端保存错误后重试";
        UNDO[zone] = true;
        cd.fixtures[zone].clear();                                  // undo frees them (the undo itself puts the ground back)
        cd.clearGuns(zone);                                         // PL-016 S4a: its guns fall silent
        CampaignCityGuns.dropped(zone);
        cd.setDirty();
        if (WORK[zone] != null) reset(l, zone, WORK[zone]);
        return "城 " + zone + " 拆除中：恢复 " + journal(l, zone).size() + " 格（玩家后来改过的不动）";
    }

    /** CITY-21: why a plan failed, for the player who asked for it, from its log. */
    static String why(CityPlan plan) {
        String log = String.join("; ", plan.log);
        if (log.contains("no main street")) return "主街铺不出去（中心或进城方向上是水或太陡）";
        if (plan.airport == null) return "机场放不下（连改地形也放不下）";
        if (plan.size() > 0 && plan.houses.size() < CampaignCities.CAPITAL_MIN_HOUSES) return "城太小（只有 " + plan.houses.size() + " 栋房子，地太陡或水太多）";
        return "规划结果为空";
    }

    /** CITY-21 test command: zones whose way in the command gave (the player's facing), not a built road; not saved. */
    private static final boolean[] FORCED = new boolean[SLOTS];

    /** CITY-21 test command: the zone was sited anew by /campaign cities capital - its work in hand dropped, its way in as given. */
    static boolean forced(ServerLevel l, int zone) {
        return forced(l, zone, java.util.List.of());
    }

    /** Retire every affected intent before changing any site's in-memory work or the caller's saved city coordinates. */
    static boolean forced(ServerLevel l, int zone, java.util.List<Integer> abandoned) {
        if (!CampaignCityPondIntents.replace(l, zone)) return false;
        for (int old : abandoned) if (!CampaignCityPondIntents.cancel(l, old)) return false;
        for (int old : abandoned) dropWork(l, old);
        if (WORK[zone] != null) reset(l, zone, WORK[zone]);
        WORK[zone] = null;
        RETRY_AFTER[zone] = 0;
        FORCED[zone] = true;
        STALE[zone] = false;
        EMPTY_CHECKED[zone] = false;
        return true;
    }

    /** CITY-21 §10: a zone's preparation dropped (its capital's site given up for the test command's in another zone). */
    static boolean drop(ServerLevel l, int zone) {
        if (!CampaignCityPondIntents.cancel(l, zone)) return false;
        dropWork(l, zone);
        return true;
    }

    private static void dropWork(ServerLevel l, int zone) {
        if (WORK[zone] != null) reset(l, zone, WORK[zone]);
        WORK[zone] = null;
        RETRY_AFTER[zone] = 0;
        FORCED[zone] = false;
        STALE[zone] = false;
        EMPTY_CHECKED[zone] = false;
    }

    static boolean undoing(int zone) {
        return UNDO[zone];
    }

    static void save(ServerLevel l) {
        for (CampaignRoadJournal j : JOURNALS) if (j != null) j.save(l.getServer());
    }

    static void clear() {
        for (CampaignCityWork w : WORK) if (w != null) {
            if (w.far != null) w.far.release(null);
            if (w.localShapes != null) { w.localShapes.release(null); w.localShapes = null; }
            w.releasePondDependencies();
            if (w.future != null) w.future.cancel(true);
            if (w.entry != null) w.entry.cancel(true);
        }
        for (int z = 0; z < SLOTS; z++) { WORK[z] = null; JOURNALS[z] = null; UNDO[z] = false; STALE[z] = false; EMPTY_CHECKED[z] = false; WHO[z] = null; WHO_FUTURE[z] = null; WHO_SITE[z] = 0; FORCED[z] = false; }
        java.util.Arrays.fill(RETRY_AFTER, 0);
        READING.values().forEach(f -> f.cancel(false));
        READING.clear();
        STATES.clear();
        CampaignCityAnnounce.clear();
        CampaignCityRoofFix.clear();
        CampaignCityWireFix.clear();
        CampaignCityRepair.clear();
        CampaignCityClimate.clear();
    }
}

