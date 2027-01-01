package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadCenterline;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadMask;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.RoadSeams;
import com.yourname.radaraddon.campaign.road.RoadSection;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * Lays one zone's planned edges section by section (RoadSection.SECTION centerline blocks each) under a per-tick block budget,
 * only after every chunk the section touches is ready (bounded shared non-ticking preparation). A section
 * whose footprint meets a block that must be kept is marked blocked and skipped, so the road stops short of a player's yard
 * instead of cutting through it. Every block written goes through the zone's journal (prior + placed). setBlock flags:
 * UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE | UPDATE_SUPPRESS_DROPS (no neighbour updates, no shape cascade, nothing dropped);
 * rails use UPDATE_CLIENTS alone so walls connect. Lighting is left to the light engine, bounded by the budget.
 */
final class CampaignRoadBuilder {
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS, RAIL_FLAGS = Block.UPDATE_CLIENTS;
    final int zone;
    private final RoadParams params;
    final RoadsideSettlements settlements = new RoadsideSettlements();
    /** Pending (edgeId, section) pairs, interleaved as two ints. */
    private final IntArrayList pending = new IntArrayList();
    private final Map<Integer, RoadLine> lines = new HashMap<>();
    private int cursor, priorityCursor;
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap queued=new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    private static long pair(int edge,int section){return ((long)edge<<32)|(section&0xffffffffL);}
    private void enqueue(int edge,int section){
        queued.put(pair(edge,section),pending.size());
        pending.add(edge);pending.add(section);
    }
    private int urgent(ServerLevel level,RoadGraph graph,java.util.function.Predicate<RoadEdge> allowed){
        for(var c:CampaignConvoyData.get(level).convoys){
            if(c.zone!=zone||c.alive()==0)continue;
            RoadEdge e=graph.edge(c.edge);
            if(e==null||!e.usable()||!allowed.test(e))continue;
            RoadLine road=line(e);
            if(!CampaignConvoyRules.matches(road,c))continue;
            int first=CampaignConvoyRules.firstSection(c),last=CampaignConvoyRules.lastSection(c);
            for(int section=first;section>=0 && section<=last;section++){
                long key=pair(c.edge,section);
                if(isDone(e,section)||deferred(key,level.getGameTime()))continue;
                int at=queued.getOrDefault(key,-1);
                if(at>=0)return at;
            }
        }
        return -1;
    }
    // Local construction still runs RoadSection.ops against the entire resident footprint
    // before the first write. Background construction retains whole-edge verification.
    private int localAt=-1, nearCursor;
    private int canopyEdge,canopySection,canopySample;
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet canopyChecked=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    // Old farm channels have one distinctive state. Match a documented road cut immediately
    // underneath, never a road step or a channel still embedded in the field.
    private static boolean strandedChannel(CampaignRoadJournal journal,BlockPos pos,BlockState s) {
        return s.is(net.minecraft.world.level.block.Blocks.STONE_BRICK_SLAB) && CampaignRoadGround.wetSlab(s)
                && s.getValue(net.minecraft.world.level.block.SlabBlock.TYPE)==net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                && !journal.placed.containsKey(pos.asLong())
                && journal.placed.containsKey(BlockPos.asLong(pos.getX(),pos.getY()-1,pos.getZ()));
    }

    // Older worlds already marked these roads complete. Scan one nearby cross-section
    // at a time, loaded chunks only. Never replay the road or repair damage to its deck.
    int clearOldBranches(ServerLevel level,RoadGraph graph,CampaignRoadJournal journal,int limit){
        if(graph.edges.isEmpty() || limit<=0 || params.mut(RoadParams.MUT_NO_TREE))return 0;
        java.util.List<net.minecraft.world.phys.Vec3> eyes=null;
        for(int tries=0;tries<64;tries++){
            if(canopyEdge>=graph.edges.size())canopyEdge=0;
            RoadEdge e=graph.edges.get(canopyEdge);
            RoadLine path=lines.get(e.id);
            if(e.id>=com.yourname.radaraddon.campaign.road.TrunkRoadGraph.NATIVE || !e.usable() || path==null || canopySection>=path.sections(RoadSection.SECTION)){
                canopyEdge++;canopySection=canopySample=0;continue;
            }
            int start=canopySection*RoadSection.SECTION;
            long key=pair(e.id,canopySection);
            if(!isDone(e,canopySection)||canopyChecked.contains(key)){canopySection++;canopySample=0;continue;}
            boolean near=false;
            if(eyes==null)eyes=level.players().stream().map(player->CampaignIntel.playerPos(player)).toList();
            for(var eye:eyes){
                double dx=path.x[start]-eye.x,dz=path.z[start]-eye.z;
                if(dx*dx+dz*dz<192*192){near=true;break;}
            }
            if(!near || canopySample==0 && !loaded(level,path,canopySection)){canopySection++;canopySample=0;continue;}
            int i=start+canopySample;
            if(++canopySample>=RoadSection.SECTION || i+1>=path.n){canopyChecked.add(key);canopySample=0;canopySection++;}
            if(!RoadKind.built(path.kind[i]))return 0;
            int width=params.halfWidth+params.shoulders()+params.treeReach;
            BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
            int cleared=0;
            // Rounded diagonal samples skip alternating columns. Check one adjacent column for slabs only.
            int extra=path.dx[i]!=0 && path.dz[i]!=0?1:0;
            for(int side=-width;side<=width;side++)for(int dx=0;dx<=extra;dx++){
                int x=(int)Math.round(path.x[i]-path.dz[i]*side)+dx,z=(int)Math.round(path.z[i]+path.dx[i]*side);
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null){canopyChecked.remove(key);continue;}
                for(int y=path.y[i];y<path.y[i]+10;y++){
                    pos.set(x,y,z);
                    BlockState s=chunk.getBlockState(pos);
                    boolean slab=strandedChannel(journal,pos,s);
                    if(!slab && (dx!=0 || !CampaignRoadGround.clearingLog(s)))continue;
                    if(CampaignRoadGround.inBuiltTown(level,pos) || !CampaignConstruction.valid(level,x>>4,z>>4)
                            || CampaignProtection.locked(level,pos) || CampaignVillages.owns(level,pos)
                            || s.getDestroySpeed(level,pos)<0 || CampaignRoads.placedByRoads(level,pos,s))continue;
                    BlockState air=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                    journal.note(pos,s,air);
                    if(CampaignFarPreparation.roadBlock(level,pos,air,slab?FLAGS:Block.UPDATE_ALL)){
                        cleared++;clearedTotal++;
                        if(cleared>=limit){
                            canopySection=start/RoadSection.SECTION;
                            canopySample=i-start;
                            canopyChecked.remove(key);
                            return cleared;
                        }
                    }
                }
            }
            return cleared;
        }
        return 0;
    }
    private long reservedUntil;
    private boolean localWriting;
    private final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap deferred=new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    private boolean deferred(long key,long now){
        long until=deferred.get(key);
        if(until>now)return true;
        if(until!=0)deferred.remove(key);
        return key==retryKey && now<retryAt;
    }
    private boolean localEligible(CampaignSavedData data,RoadEdge e){
        return e!=null && e.usable() && CampaignRoads.retained(zone,e.id) && e.state!=RoadEdge.FERRY && e.blockedSections==0
                && CampaignRoadVerify.settled(data,e.a) && CampaignRoadVerify.settled(data,e.b);
    }
    boolean writingSection() { return curOps != null; }

    boolean selectLocal(ServerLevel level,CampaignSavedData data,RoadGraph graph){
        localAt=-1;
        if(curOps!=null){
            if(!localWriting && CampaignConvoys.priorityEdge(level,zone)==curEdge)localWriting=true;
            return localWriting;
        }
        if(pending.isEmpty())return false;
        if(prepareLevel==level && reservedUntil>=level.getGameTime()){
            RoadEdge next=graph.edge(prepareEdge);
            int at=queued.getOrDefault(pair(prepareEdge,prepareSection),-1);
            if(at>=0 && localEligible(data,next) && !deferred(pair(prepareEdge,prepareSection),level.getGameTime())){
                localAt=at;return true;
            }
        }
        if(CampaignConstruction.hasFocus(level)){
            localAt=urgent(level,graph,e->localEligible(data,e));
            if(localAt>=0){
                if(prepareEdge!=pending.getInt(localAt)||prepareSection!=pending.getInt(localAt+1))releasePrepared();
                reservedUntil=level.getGameTime()+40;
                return true;
            }
        }
        // Bounded sweep of the pending array. Never load chunks for a nearby-player shortcut.
        double best=320.0*320.0;
        for(var player:level.players()){
            if(player.isSpectator())continue;
            var pos=CampaignIntel.playerPos(player);
            for(int i=0;i<Math.min(256,pending.size()/2);i++){
                if(nearCursor>=pending.size())nearCursor=0;
                int at=nearCursor;nearCursor+=2;
                int id=pending.getInt(at),section=pending.getInt(at+1);
                RoadLine path=lines.get(id);
                int sample=section*RoadSection.SECTION;
                if(path==null||sample>=path.n)continue;
                double dx=path.x[sample]-pos.x,dz=path.z[sample]-pos.z,dist=dx*dx+dz*dz;
                if(dist>=best || deferred(pair(id,section),level.getGameTime()))continue;
                RoadEdge e=graph.edge(id);
                if(!localEligible(data,e)||isDone(e,section)||!loaded(level,path,section))continue;
                best=dist;localAt=at;
            }
        }
        return localAt>=0;
    }
    private final java.util.UUID prepareOwner = java.util.UUID.randomUUID();
    private ServerLevel prepareLevel;
    private int prepareEdge = -1, prepareSection = -1;
    private long prepareSince, retryKey = Long.MIN_VALUE, retryAt;
    void releasePrepared() {
        if (prepareLevel != null) CampaignConstruction.release(prepareLevel, prepareOwner);
        prepareLevel = null; prepareEdge = prepareSection = -1;reservedUntil=0;
    }
    /** Section under construction: its ops (x,y,z,kind,lateral ×5) and how far we got. */
    private int curEdge = -1, curSection = -1, curIndex;
    private int[] curOps;
    private int curCount;
    /** Built columns (sections finished) for GV queries; rebuilt from done bits on load. */
    final RoadMask built = new RoadMask(), bridges = new RoadMask();
    /** RD-3: every column a built bridge covers, rails and truss panels included (ship chart looks under them; CampaignRoads.bridgeColumn). */
    final RoadMask chart = new RoadMask();
    /** GV-16: pavement height per built centerline sample (the ground AI finds the road in a tunnel, where the heightmap shows the hill). */
    final com.yourname.radaraddon.campaign.road.RoadDeck deck = new com.yourname.radaraddon.campaign.road.RoadDeck();
    long placedTotal, clearedTotal;
    int blockedTotal;

    CampaignRoadBuilder(int zone, RoadParams params) {
        this.zone = zone;
        this.params = params.copy();
        this.params.v9Bridges = CampaignTrunkRoads.active();
    }

    /** Re-reads the graph: queue of unfinished sections, built mask from the done bits. */
    /**
     * RD-3 round 9 crater repair: builds the section again (ops are idempotent: only what is missing is written). A repair that
     * meets a kept block is dropped quietly - it never marks the section blocked or registers an obstacle.
     */
    void repair(int edgeId, int section) {
        long k = ((long) edgeId << 32) | (section & 0xffffffffL);
        seams.remove(k);   // a crater repair lays the whole section
        if (maintenance.add(k)) { enqueue(edgeId,section); }
    }

    /**
     * RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): lays a done section again in its seam band only ({@link RoadSeams#ops}:
     * columns on or beside another road's hard width), after the road it meets was built or for an existing world's one-time pass.
     * Like a crater repair it is maintenance: a kept block drops it quietly. Returns whether it was queued.
     */
    boolean seam(int edgeId, int section) {
        if (CampaignTrunkRoads.active()) return false;
        long k = ((long) edgeId << 32) | (section & 0xffffffffL);
        if (!maintenance.add(k)) return false;
        seams.add(k);
        enqueue(edgeId,section);
        return true;
    }

    /** RD-9: an existing world's one-time pass: every done section near a junction lays its seam band again. Returns how many. */
    int sweepSeams(RoadGraph g) {
        if (g == null || params.mut(RoadParams.MUT_NO_SEAM_REPAIR)) return 0;
        int n = 0;
        for (long q : RoadSeams.junctions(g, params, id -> line(g.edge(id)))) if (seam((int) (q >>> 32), (int) q)) n++;
        return n;
    }

    /** Seam passes still queued (RD-9; the one-time pass of a zone is recorded once none is left). */
    int seamsPending() {
        return seams.size();
    }

    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet maintenance = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(), seams = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    void reset(RoadGraph g) {
        releasePrepared();
        maintenance.clear();
        seams.clear();
        pending.clear();queued.clear();deferred.clear();canopyChecked.clear();canopyEdge=canopySection=canopySample=0;localAt=-1;localWriting=false;nearCursor=0;
        lines.clear();
        stopWhy.clear();
        built.clear();
        bridges.clear();
        chart.clear();
        deck.clear();
        cursor = 0;
        curEdge = -1;
        curOps = null;
        if (g == null) return;
        for (RoadEdge e : g.edges) {
            if (!e.usable()) continue;
            RoadLine line = line(e);
            int sections = line.sections(RoadSection.SECTION);
            if (e.done.length < (sections + 63) / 64) e.done = java.util.Arrays.copyOf(e.done, (sections + 63) / 64);
            for (int s = 0; s < sections; s++) {
                if (isDone(e, s)) mark(line, s);
                else { enqueue(e.id,s); }
            }
            if (e.state == RoadEdge.PLANNED && pending.size() > 0) e.state = RoadEdge.BUILDING;
        }
    }

    /** Optional far scenery may reuse a line, but must not trigger a whole-edge build on the server thread. */
    RoadLine cachedLine(RoadEdge e) { return lines.get(e.id); }

    RoadLine line(RoadEdge e) {
        return lines.computeIfAbsent(e.id, k -> RoadCenterline.build(e, params));
    }

    static boolean isDone(RoadEdge e, int s) {
        return s >> 6 < e.done.length && (e.done[s >> 6] & (1L << (s & 63))) != 0;
    }

    static void setDone(RoadEdge e, int s) {
        if (s >> 6 >= e.done.length) e.done = java.util.Arrays.copyOf(e.done, (s >> 6) + 1);
        e.done[s >> 6] |= 1L << (s & 63);
    }

    private void mark(RoadLine line, int s) {
        int from = s * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION);
        for (int i = from; i < to; i++) {
            if (!RoadKind.built(line.kind[i])) continue;
            built.disc(line.x[i], line.z[i], params.halfWidth + 0.5);
            deck.add(line.x[i], line.z[i], line.y[i]);
            if (RoadKind.elevated(line.kind[i])) {
                int half = params.v9Bridges ? line.bridgeHalfWidth(i) : params.halfWidth + 3;
                bridges.disc(line.x[i], line.z[i], half - .5);
                chart.disc(line.x[i], line.z[i], half + .5);
            }
        }
    }

    /** RD-3 diagnostics (/campaign roads nearest): the last section of an edge stopped by a kept block, and why. */
    final Map<Integer, String> stopWhy = new HashMap<>();

    /** Sections of one edge still waiting to be built (their chunks not all loaded yet, or not reached). */
    int pendingFor(int edgeId) {
        int c = 0;
        for (int k = 0; k + 1 < pending.size(); k += 2) if (pending.getInt(k) == edgeId) c++;
        return c + (curOps != null && curEdge == edgeId ? 1 : 0);
    }

    int pendingSections() {
        return pending.size() / 2;
    }

    boolean idle() {
        return pending.isEmpty() && curOps == null;
    }

    /**
     * One tick of construction with {@code budget} blocks. Looks at up to 64 pending sections for one whose chunks are all loaded;
     * returns blocks written. {@code dirty} is set when edge progress changed (SavedData.setDirty by the caller).
     */
    int tick(ServerLevel l, RoadGraph g, CampaignRoadJournal journal, CampaignRoadGround ground, int budget, boolean[] dirty) {
        return tick(l, g, journal, ground, budget, dirty, e -> true);
    }

    /** RD-4: {@code allowed} gates new sections to edges that passed their virtual run (or were started before). */
    int tick(ServerLevel l, RoadGraph g, CampaignRoadJournal journal, CampaignRoadGround ground, int budget, boolean[] dirty, java.util.function.Predicate<RoadEdge> allowed) {
        boolean local=curOps!=null?localWriting:localAt>=0;
        if (local ? !CampaignConstruction.localTurn(l) : !CampaignConstruction.turn(l, 1)) return 0;
        int written = 0;
        int looked = 0, scanned = 0;
        // RD-3: a rebuild walks sections that are mostly built already (nothing to write): reads count too, 1/16 of a write each
        while (written < budget && scanned < budget * 16 && (curOps != null || !pending.isEmpty()) && looked < 64) {
            if (curOps == null) {
                looked++;
                int focusAt=local ? localAt : looked==1 && CampaignConstruction.hasFocus(l)?urgent(l,g,allowed):-1;
                if(local && (looked!=1 || focusAt<0 || focusAt>=pending.size()))return written;
                if(focusAt>=0)cursor=focusAt;
                else if (prepareLevel == null && looked == 1 && CampaignConstruction.hasFocus(l)) {
                    double best = Double.POSITIVE_INFINITY;
                    for (int n=0; n<Math.min(128,pending.size()/2); n++) {
                        if (priorityCursor >= pending.size()) priorityCursor=0;
                        int at=priorityCursor; priorityCursor+=2;
                        RoadEdge candidate=g.edge(pending.getInt(at));
                        if(candidate==null || !candidate.usable() || !allowed.test(candidate)) continue;
                        RoadLine path=line(candidate); int sample=pending.getInt(at+1)*RoadSection.SECTION;
                        if(sample>=path.n) continue;
                        double score=CampaignConstruction.priority(l,path.x[sample],path.z[sample]);
                        if(score<best) {best=score;cursor=at;}
                    }
                }
                if (cursor >= pending.size()) cursor = 0;
                int edgeId = pending.getInt(cursor), section = pending.getInt(cursor + 1);
                RoadEdge e = g.edge(edgeId);
                if (deferred(pair(edgeId,section),l.getGameTime())) {cursor+=2;continue;}
                if (e == null || !e.usable()) { releasePrepared(); removeAt(cursor); continue; }
                boolean repairing = maintenance.contains(((long) edgeId << 32) | (section & 0xffffffffL));
                if (!local && !repairing && !allowed.test(e)) { cursor += 2; continue; }   // not verified yet: wait
                RoadLine line = line(e);
                if (!prepared(l, line, edgeId, section)) break;
                IntArrayList ops=new IntArrayList(2048);
                // round 10: dressing sees every planned road of the zone, not only its own
                RoadGroundProbe probe = RoadGroundProbe.forEdge(ground, g, e.id, params);
                com.yourname.radaraddon.campaign.road.RoadOps sink = (x,y,z,kind,lateral)->{
                    ops.add(x);ops.add(y);ops.add(z);ops.add(kind);ops.add(lateral);
                };
                long key = ((long) edgeId << 32) | (section & 0xffffffffL);
                // RD-9: a seam pass lays only the band where this road meets another
                boolean ok = seams.contains(key) ? RoadSeams.ops(line, section, params, probe, e.id * 977L + zone, sink)
                        : RoadSection.ops(line, section, params, probe, e.id * 977L + zone, sink);
                if(local && !ok){
                    // Never record a rejected road as completed. Leave it queued for a fresh check.
                    deferred.put(key,l.getGameTime()+200);
                    releasePrepared();
                    stopWhy.put(e.id,"#"+section+" "+ground.lastKeep());
                    if(ground.lastKeep().startsWith("kept"))CampaignRoads.obstacle(l,zone,ground.lastKeepX(),ground.lastKeepZ());
                    RadarAddonMod.LOGGER.info("Local road zone {} e{} #{} deferred: {}",zone,e.id,section,ground.lastKeep());
                    return written;
                }
                removeAt(cursor);
                if (!ok) { releasePrepared(); seams.remove(key); }
                if (!ok && maintenance.remove(key)) continue;
                if (!ok) {
                    e.blockedSections++;
                    blockedTotal++;
                    setDone(e, section);
                    dirty[0] = true;
                    stopWhy.put(e.id, "#" + section + " (" + line.x[section * RoadSection.SECTION] + "," + line.z[section * RoadSection.SECTION] + ") " + ground.lastKeep());
                    if (ground.lastKeep().startsWith("kept")) CampaignRoads.obstacle(l, zone, ground.lastKeepX(), ground.lastKeepZ());
                    if (e.blockedSections <= 3) RadarAddonMod.LOGGER.info("Campaign road {} zone {} section {} stopped: a kept block in its footprint near {},{} ({})", e.id, zone, section, line.x[section * RoadSection.SECTION], line.z[section * RoadSection.SECTION], ground.lastKeep());
                    continue;
                }
                localWriting=local;
                if(local && !com.yourname.radaraddon.campaign.road.RoadVerifier.started(e))
                    RadarAddonMod.LOGGER.info("Local road zone {} e{} starts at #{} ({} operations)",zone,e.id,section,ops.size()/5);
                curEdge = edgeId;
                curSection = section;
                curIndex = 0;
                curCount = ops.size()/5;
                curOps = ops.elements();
            }
            RoadEdge e = g.edge(curEdge);
            RoadLine line = e == null ? null : line(e);
            if (e == null) { releasePrepared(); curOps = null; continue; }
            if (!prepared(l, line, curEdge, curSection)) return written; // retain partial progress while waiting
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int sea = l.getSeaLevel();
            while (curIndex < curCount && written < budget && scanned < budget * 16 && CampaignConstruction.work(l)) {
                int o = curIndex * 5;
                int x = curOps[o], y = curOps[o + 1], z = curOps[o + 2], kind = curOps[o + 3];
                curIndex++;
                scanned++;
                pos.set(x, y, z);
                if (CampaignTrunkRoads.net().reserved(x,z,0)) continue;
                // The section may span many ticks: a village/fortification journal can acquire this position after preflight.
                if (CampaignVillages.owns(l, pos)) {
                    CampaignRoads.obstacle(l, zone, x, z);
                    e.blockedSections++; blockedTotal++; setDone(e, curSection); dirty[0] = true;
                    curOps = null; releasePrepared();
                    break;
                }
                if (CampaignProtection.locked(l, pos)) continue;
                BlockState cur = l.getBlockState(pos);
                if (CampaignRailBlocks.track(cur)) continue;
                BlockState want = kind == RoadKind.OP_CLEAR ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                        : CampaignRoadStyle.block(CampaignRoadStyle.style(l, x, y, z), kind, x, y, z, curOps[o + 4], sea);
                if (cur == want || (kind == RoadKind.OP_CLEAR && cur.isAir())) { journal.keep(pos); continue; }
                if (kind == RoadKind.OP_CLEAR && !cur.getFluidState().isEmpty()
                        && !(cur.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)
                        && !CampaignRoadGround.wetSlab(cur)) continue; // preserve other waterlogged fixtures
                if (kind == RoadKind.OP_CLEAR && CampaignRoadGround.wetSlab(cur)
                        && (cur.hasBlockEntity() || cur.getDestroySpeed(l,pos)<0)) continue;
                journal.note(pos, cur, want);
                // RD-3: a felled trunk tells its leaves, which then decay as in vanilla instead of floating.
                // Round 7 (screenshot: leaf clumps hanging beside the road): cleared leaves tell theirs too, or the canopy left outside the
                // corridor never re-counts its distance to a log and never decays.
                if (CampaignFarPreparation.roadBlock(l, pos, want, kind == RoadKind.OP_RAIL || kind == RoadKind.OP_POST || kind == RoadKind.OP_LANTERN || kind == RoadKind.OP_LIGHT ? RAIL_FLAGS
                        : kind == RoadKind.OP_CLEAR && (cur.is(net.minecraft.tags.BlockTags.LOGS) || cur.is(net.minecraft.tags.BlockTags.LEAVES) || CampaignRoadGround.treeName(cur)) ? Block.UPDATE_ALL : FLAGS)) {
                    written++;
                    if (kind == RoadKind.OP_CLEAR) clearedTotal++; else placedTotal++;
                    if (kind >= RoadKind.OP_SIGN && kind < RoadKind.OP_SIGN + 4) sign(l, pos, g, e, line, x, z);
                }
            }
            if (curOps == null) continue;
            if (curIndex >= curCount) {
                long key = ((long) curEdge << 32) | (curSection & 0xffffffffL);
                boolean first = !maintenance.remove(key) && !isDone(e, curSection);
                seams.remove(key);
                wakeLeaves(l, line, curSection);
                setDone(e, curSection);
                // RD-9: built for the first time, the section asks the done sections of the roads round it to lay their seam again (they
                // were built before this one: no slab across to it, maybe a junction column at their own height that this road holds)
                if (first && !CampaignTrunkRoads.active() && !params.mut(RoadParams.MUT_NO_SEAM_REPAIR))
                    for (long q : RoadSeams.partners(g, params, curEdge, curSection, id -> line(g.edge(id)))) seam((int) (q >>> 32), (int) q);
                mark(line, curSection);
                if(localWriting && CampaignConvoys.priorityEdge(l,zone)==e.id && (curSection%4)==0)
                    RadarAddonMod.LOGGER.info("Local road zone {} e{} finished #{} at tick {}",zone,e.id,curSection,l.getGameTime());
                releasePrepared();
                dirty[0] = true;
                curOps = null;
                if (allDone(e, line)) { e.state = e.state == RoadEdge.FERRY ? RoadEdge.FERRY : RoadEdge.BUILT; RadarAddonMod.LOGGER.info("Campaign road {} zone {} complete ({} blocked sections)", e.id, zone, e.blockedSections); }
            }
            break; // never generate a second section operation list in this tick
        }
        return written;
    }

    /**
     * RD-3 round 7: natural leaves standing above the leafless ground height beside a finished section get a tick, so they re-count
     * their distance to a log and decay in vanilla when the trunk is gone (canopies orphaned by earlier builds or by a rebuild's
     * teardown included). Reads two heightmaps per column; only loaded chunks.
     */
    private void wakeLeaves(ServerLevel l, RoadLine line, int section) {
        int from = section * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION);
        int r = params.halfWidth + params.shoulders() + params.treeReach + 5;
        it.unimi.dsi.fastutil.longs.LongOpenHashSet seen = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int i = from; i < to; i++) {
            if (!RoadKind.built(line.kind[i])) continue;
            double nx = -line.dz[i], nz = line.dx[i];
            for (int lat = -r; lat <= r; lat++) {
                int x = (int) Math.round(line.x[i] + nx * lat), z = (int) Math.round(line.z[i] + nz * lat);
                for (int d = 0; d < 2; d++) {
                    int cx = x + d, cz = z;   // one extra column: rounded cross-sections skip some on a diagonal
                    if (!seen.add(BlockPos.asLong(cx, 0, cz))) continue;
                    net.minecraft.world.level.chunk.LevelChunk c = l.getChunkSource().getChunkNow(cx >> 4, cz >> 4);
                    if (c == null) continue;
                    int top = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, cx & 15, cz & 15);
                    int low = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx & 15, cz & 15);
                    for (int y = Math.max(low, top - 40); y <= top; y++) {
                        BlockState s = c.getBlockState(q.set(cx, y, cz));
                        if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))
                            l.scheduleTick(q.immutable(), s.getBlock(), 1);
                    }
                }
            }
        }
    }

    private static boolean allDone(RoadEdge e, RoadLine line) {
        for (int s = 0; s < line.sections(RoadSection.SECTION); s++) if (!isDone(e, s)) return false;
        return true;
    }

    private void removeAt(int at) {
        int tail=pending.size()-2;
        queued.remove(pair(pending.getInt(at),pending.getInt(at+1)));
        if(at!=tail){
            int edge=pending.getInt(tail),section=pending.getInt(tail+1);
            pending.set(at,edge);pending.set(at+1,section);
            queued.put(pair(edge,section),at);
        }
        pending.removeInt(tail+1);pending.removeInt(tail);
    }

    /**
     * RD-3 round 9: a road sign names the far end of the edge and the distance to it ("→ / 雷达站 #3 / 约 1.2 km"), waxed so nobody
     * edits it by accident.
     */
    private void sign(ServerLevel l, BlockPos pos, RoadGraph g, RoadEdge e, RoadLine line, int x, int z) {
        if (!(l.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity be) || line.first < 0) return;
        double da = Math.hypot(x - line.x[line.first], z - line.z[line.first]), db = Math.hypot(x - line.x[line.last], z - line.z[line.last]);
        boolean nearA = da <= db;
        int far = nearA ? e.b : e.a, left = line.last - line.first;
        String dist = left >= 1000 ? String.format("约 %.1f km", left / 1000.0) : "约 " + Math.max(10, left / 10 * 10) + " m";
        net.minecraft.world.level.block.entity.SignText t = new net.minecraft.world.level.block.entity.SignText()
                .setMessage(0, net.minecraft.network.chat.Component.literal("→"))
                .setMessage(1, net.minecraft.network.chat.Component.literal(CampaignRoads.label(l, zone, far)))
                .setMessage(2, net.minecraft.network.chat.Component.literal(dist));
        be.setText(t, true);
        be.setWaxed(true);
        be.setChanged();
        l.sendBlockUpdated(pos, l.getBlockState(pos), l.getBlockState(pos), Block.UPDATE_CLIENTS);
    }

    /** Every chunk the section's footprint (half width + 2, piers below) can touch is loaded now. */
    private boolean prepared(ServerLevel l, RoadLine line, int edge, int section) {
        long key=((long)edge<<32)|(section&0xffffffffL);
        if (key==retryKey && l.getGameTime()<retryAt) return false;
        if (prepareLevel != null && (prepareLevel != l || prepareEdge != edge || prepareSection != section)) releasePrepared();
        if (loaded(l, line, section)) return true;
        int from = section * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION), r = reach();
        if (from >= to) return true;
        int minX=Integer.MAX_VALUE,minZ=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,maxZ=Integer.MIN_VALUE;
        for(int i=from;i<to;i++) { minX=Math.min(minX,line.x[i]-r);maxX=Math.max(maxX,line.x[i]+r);
            minZ=Math.min(minZ,line.z[i]-r);maxZ=Math.max(maxZ,line.z[i]+r); }
        if (prepareLevel==null) prepareSince=l.getGameTime();
        prepareLevel=l; prepareEdge=edge; prepareSection=section;
        boolean ready=CampaignConstruction.prepareRoad(l, prepareOwner, minX, minZ, maxX, maxZ);
        if(ready) prepareSince=l.getGameTime();
        else if(l.getGameTime()-prepareSince>1200) {
            retryKey=key;retryAt=l.getGameTime()+200;releasePrepared();
            RadarAddonMod.LOGGER.warn("Road preparation deferred: zone {} edge {} section {}",zone,edge,section);
        }
        return ready;
    }

    private boolean loaded(ServerLevel l, RoadLine line, int section) {
        int from = section * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION);
        if (from >= to) return true;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE, r = reach();
        for (int i = from; i < to; i++) { minX = Math.min(minX, line.x[i] - r); maxX = Math.max(maxX, line.x[i] + r); minZ = Math.min(minZ, line.z[i] - r); maxZ = Math.max(maxZ, line.z[i] + r); }
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) if (l.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    /** RD-3 rebuild: recomputes the chunks a pending (or the current) section of this zone can still touch (once a tick, before teardown). */
    void refreshBusy(RoadGraph g) {
        busyChunks.clear();
        for (int k = 0; k + 1 < pending.size(); k += 2) chunks(g, pending.getInt(k), pending.getInt(k + 1));
        if (curOps != null) chunks(g, curEdge, curSection);
    }

    /** Stale blocks in such a chunk wait for the builder. */
    boolean busy(long chunk) {
        return busyChunks.contains(chunk);
    }

    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet busyChunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    private void chunks(RoadGraph g, int edgeId, int section) {
        RoadEdge e = g == null ? null : g.edge(edgeId);
        if (e == null || !e.usable()) return;
        RoadLine line = line(e);
        int from = section * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION), r = reach();
        for (int i = from; i < to; i += 4) for (int dx = -r; dx <= r + 3; dx += 4) for (int dz = -r; dz <= r + 3; dz += 4) busyChunks.add(net.minecraft.world.level.ChunkPos.asLong((line.x[i] + dx) >> 4, (line.z[i] + dz) >> 4));
    }

    /** Footprint half-width a section can touch (RD-3: verge, flat shelf + batter, felled trees, portal headwall; + 1 for missed-column fill). */
    private int reach() {
        return params.halfWidth + 4 + Math.max(params.verge + Math.max(params.cutWiden + params.batterCols(), params.treeReach), params.treeReach + 1);
    }

    String status() {
        return "pending=" + pendingSections() + (prepareLevel!=null?" loading e"+prepareEdge+"#"+prepareSection:"") + (curOps != null ? " building e" + curEdge + "#" + curSection + " " + curIndex + "/" + curCount : "") + " placed=" + placedTotal + " cleared=" + clearedTotal + " blocked=" + blockedTotal + " builtColumns=" + built.count();
    }
}
