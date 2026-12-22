package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import sun.misc.Unsafe;

/**
 * Real MC registry, blocks, heightmap predicate, NBT and production survey/journal.
 * As in NativeVillageChecks, the level has no live server, IO, physics or chunk loader.
 * Unavailable chunk reads and writes throw, even during height lookups.
 */
public final class FrontProbe {
    private static Unsafe unsafe;
    private static int checks, paths, runs, slices, writes, reloads, steep;
    private static final Map<Integer,Integer> skippedParts = new TreeMap<>();
    static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    private static <T> T allocate(Class<T> type) {
        try { return type.cast(unsafe.allocateInstance(type)); }
        catch (InstantiationException e) { throw new AssertionError(e); }
    }
    static long chunk(int x, int z) { return ChunkPos.asLong(x >> 4, z >> 4); }
    static long chunk(BlockPos p) { return chunk(p.getX(), p.getZ()); }
    static long column(int x, int z) { return ChunkPos.asLong(x, z); }

    static final class Visitor extends ServerPlayer {
        Visitor(){ super(null,null,null); }
        @Override public boolean isAlive(){return true;}
        @Override public boolean isSpectator(){return false;}
    }

    static final class ProbeLevel extends ServerLevel {
        List<ServerPlayer> visitors = List.of();
        boolean ticking;
        @Override public List<ServerPlayer> players() { return visitors; }
        @Override public boolean isPositionEntityTicking(BlockPos p){return ticking && !missing.contains(chunk(p));}
        Map<Long,BlockState> blocks;
        Set<Long> missing, protectedCells, roads, restricted, changes, touched, ships;
        ProbeChunks chunks;
        CampaignVillageData villages;
        CampaignRailData rails;
        WorldBorder border;
        boolean busy, drill;
        int count, datum, slope;
        BlockPos fail;
        private ProbeLevel() { super(null,null,null,null,null,null,null,false,0L,List.of(),false,null); }
        static ProbeLevel create() {
            var l = allocate(ProbeLevel.class);
            l.visitors = List.of();
            l.datum = 70;
            l.slope = 12;
            l.blocks = new HashMap<>();
            l.missing = new HashSet<>();
            l.protectedCells = new HashSet<>();
            l.restricted = new HashSet<>();
            l.roads = new HashSet<>();
            l.changes = new HashSet<>();
            l.touched = new HashSet<>();
            l.ships = new HashSet<>();
            l.villages = new CampaignVillageData();
            l.rails = new CampaignRailData();
            l.chunks = allocate(ProbeChunks.class);
            l.chunks.level = l;
            l.chunks.loaded = new HashMap<>();
            l.border = new WorldBorder();
            return l;
        }
        int ground(int x, int z) { return datum + Math.floorDiv(x + z, slope); }
        void require(int x, int z) {
            if (missing.contains(chunk(x,z)) || ships.contains(chunk(x,z)))
                throw new AssertionError("Unavailable chunk accessed at " + x + "," + z);
        }
        @Override public BlockState getBlockState(BlockPos p) {
            require(p.getX(), p.getZ());
            var state = blocks.get(p.asLong());
            if (state != null) return state;
            int h = ground(p.getX(), p.getZ());
            return (p.getY() == h ? Blocks.GRASS_BLOCK : p.getY() < h ? Blocks.DIRT : Blocks.AIR).defaultBlockState();
        }
        @Override public boolean setBlock(BlockPos pos, BlockState state, int flags) {
            require(pos.getX(), pos.getZ());
            check(flags == (drill?18:2) && !protectedCells.contains(pos.asLong()), "Invalid write " + pos);
            if (pos.equals(fail)) return false;
            blocks.put(pos.asLong(), state);
            count++;
            touched.add(chunk(pos));
            return true;
        }
        @Override public <T extends Entity> List<T> getEntitiesOfClass(Class<T> type, AABB box, Predicate<? super T> filter) {
            return busy ? Collections.singletonList(null) : List.of();
        }
        @Override public boolean noCollision(AABB box){return !busy;}
        @Override public long getGameTime(){return 0;}
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public int getMaxBuildHeight() { return 320; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public long getSeed() { return 123L; }
    }
    static final class ProbeChunks extends ServerChunkCache {
        ProbeLevel level;
        Map<Long,ProbeChunk> loaded;
        private ProbeChunks() { super(null,null,null,null,null,null,0,0,false,null,null,null); }
        @Override public LevelChunk getChunkNow(int x, int z) {
            long key = ChunkPos.asLong(x,z);
            if (level.missing.contains(key)) return null;
            return loaded.computeIfAbsent(key, k -> {
                var c = allocate(ProbeChunk.class);
                c.level = level;
                c.cx = x;
                c.cz = z;
                return c;
            });
        }
    }
    static final class ProbeChunk extends LevelChunk {
        ProbeLevel level;
        int cx, cz;
        private ProbeChunk() { super(null,new ChunkPos(0,0)); }
        @Override public BlockState getBlockState(BlockPos p) { return level.getBlockState(p); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
        @Override public int getHeight(Heightmap.Types kind, int x, int z) {
            x = 16 * cx + (x & 15);
            z = 16 * cz + (z & 15);
            int h = level.ground(x,z);
            for (int y = h + 14; y >= h - 8; y--)
                if (kind.isOpaque().test(level.getBlockState(new BlockPos(x,y,z)))) return y;
            throw new AssertionError("Ground missing " + x + "," + z);
        }
    }

    final CampaignSavedData d = new CampaignSavedData();
    final CampaignCityData cd = new CampaignCityData();
    final ProbeLevel l;
    final FrontEdge edge;
    final int index, side;
    FrontProbe(int index, int side, boolean alongX) {
        this(index,side,alongX,ProbeLevel.create(),false);
    }
    FrontProbe(int index, int side, boolean alongX, ProbeLevel level, boolean diagonal) {
        l = level;
        this.index = index;
        this.side = side;
        edge = diagonal ? new FrontEdge(0,4,-1024,-1024,1024,1024,-1,123L)
             : alongX ? new FrontEdge(0,4,-1024,0,1024,0,-1,123L)
                      : new FrontEdge(0,4,0,-1024,0,1024,-1,123L);
        cd.state[0] = cd.state[4] = CampaignCityData.BUILT;
        cd.radius[0] = cd.radius[4] = 120;
        int[] axis = alongX ? cd.z : cd.x;
        axis[0] = -1000;
        axis[4] = 1000;
        if (diagonal) { cd.x[0] = 1000; cd.x[4] = -1000; }
        var region = new CampaignRegion();
        region.x = new double[]{-2048,2048,2048,-2048};
        region.z = new double[]{-2048,-2048,2048,2048};
        d.regions.add(region);
    }
    static CompoundTag roundTrip(CompoundTag tag) throws IOException {
        var buf = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, buf);
        var loaded = NbtIo.readCompressed(new ByteArrayInputStream(buf.toByteArray()));
        check(loaded.equals(tag), "NBT round trip");
        return loaded;
    }
    FrontJournal survey(FrontPiece part, boolean defer) {
        return survey(new FrontStrip(edge,index,side,part.stage()),part,defer);
    }
    FrontJournal survey(FrontStrip strip, FrontPiece part, boolean defer) {
        int count = l.count;
        var s = new FrontSurvey(strip,part);
        for (int i=0; !s.step(l,d,cd,System.nanoTime()+2_000_000L); i++)
            check(i < 200, "Survey failed to yield progress");
        check(l.count == count, "Preflight wrote to the level");
        check(s.defer == defer, "Unexpected survey defer for part " + part.part());
        return s.finish();
    }
    void unsafeTerrain() {
        var part = FrontPlan.strip(edge,index,side,1).get(0);
        var b = part.blocks().get(0);
        int x = b.x(), z = b.z();
        var p = new BlockPos(x,l.ground(x,z),z);
        check(survey(part,false) != null, "Missing control");
        l.missing.add(chunk(p));
        check(survey(part,true) == null, "Missing chunk");
        l.missing.clear();
        l.ships.add(chunk(p));
        check(survey(part,true) == null, "Ship chunk");
        l.ships.clear();
        l.blocks.put(p.asLong(), Blocks.WATER.defaultBlockState());
        check(survey(part,false) == null, "Water");
        l.blocks.clear();
        l.blocks.put(p.below(2).asLong(), Blocks.CHEST.defaultBlockState());
        check(survey(part,false) == null, "Container");
        l.blocks.clear();
        l.protectedCells.add(p.asLong());
        check(survey(part,false) == null, "Protected position");
        l.protectedCells.clear();
        l.roads.add(column(x,z));
        check(survey(part,false) == null, "Road");
        l.roads.clear();
        l.restricted.add(column(x,z));
        check(survey(part,false) == null, "Protected column");
        l.restricted.clear();
        l.villages.owned.add(p.asLong());
        check(survey(part,false) == null, "Village-owned");
        l.villages.owned.clear();
        d.regions.get(0).exclusions.add(new Vec3(x,1,z));
        check(survey(part,false) == null, "Excluded district");
        d.regions.get(0).exclusions.clear();
        l.border.setSize(4);
        check(survey(part,false) == null, "Beyond world border");
        l.border.setSize(10000);
        var line = new CampaignRailData.Line();
        line.state = CampaignRailData.BUILT;
        line.nodes = new int[]{x-90,z,0,0,0,x+90,z,0,0,0};
        l.rails.lines.add(line);
        check(survey(part,false) == null, "Rail segment crossing");
        l.rails.lines.clear();
        l.blocks.put(p.offset(0,8,0).asLong(), Blocks.STONE.defaultBlockState());
        check(survey(part,false) == null, "Cliff");
        l.blocks.clear();
        l.datum = 317 - Math.floorDiv(x+z,l.slope);
        check(survey(part,false) == null, "Near build ceiling");
        l.datum = -60 - Math.floorDiv(x+z,l.slope);
        check(survey(part,false) == null, "Near build floor");
        l.datum = 70;
        check(survey(part,false) != null && l.count == 0, "Unsafe preflight changed world");
    }

    FrontJournal reload(FrontJournal j) throws IOException {
        var tag = roundTrip(j.save());
        var copy = FrontJournal.load(tag);
        check(copy != null && copy.belongs(edge) && copy.cursor == 0, "Journal identity");
        check(copy.writes.equals(j.writes.subList(j.cursor, j.writes.size())), "Pending tail changed");
        if (j.site != null) {
            check(copy.site != null && copy.site.save().equals(j.site.save()), "Site lost on resume");
            tag.remove("site");
            var legacy = FrontJournal.load(tag);
            check(legacy != null && legacy.site == null && legacy.writes.equals(copy.writes), "B save changed");
        }
        reloads++;
        return copy;
    }
    boolean place(FrontJournal j) {
        return place(j,FrontJournal.WRITE_LIMIT);
    }
    boolean place(FrontJournal j,int budget) {
        int count = l.count;
        l.changes.clear();
        l.touched.clear();
        boolean done = j.place(l,d,Long.MAX_VALUE,edge,cd,budget);
        check(l.count-count <= FrontJournal.WRITE_LIMIT, "Exceeded placement cap");
        check(l.changes.equals(l.touched), "Chunk notification mismatch");
        return done;
    }
    void corner() {
        // The edited cell is loaded. Only the diagonally adjacent chunk is missing.
        int x = 31, z = -65;
        var p = new BlockPos(x,l.ground(x,z),z);
        var j = new FrontJournal(edge.key(index,side,0),index,side,1);
        j.writes.add(new CampaignVillageWrite(p,l.getBlockState(p),Blocks.AIR.defaultBlockState(),false));
        l.missing.add(chunk(x+1,z+1));
        check(!place(j) && j.waiting && j.cursor == 0 && l.count == 0, "Corner update outside loaded area");
        l.missing.clear();
        check(place(j) && j.cursor == 1 && l.count == 1, "Corner never resumed");
    }
    void interruption(FrontJournal j) throws IOException {
        check(j.site != null, "Missing planned site");
        var p = j.writes.get(j.cursor).pos();
        int n = l.count, cursor = j.cursor;
        l.missing.add(chunk(p));
        check(!place(j) && j.waiting && j.cursor == cursor, "Lost work on chunk unload");
        l.missing.clear();
        l.busy = true;
        check(!place(j) && j.waiting && j.cursor == cursor, "Did not pause for entity");
        l.busy = false;
        check(n == l.count, "Wrote while paused");

        var copy = reload(j);
        var prior = l.blocks.put(p.asLong(), Blocks.DIAMOND_BLOCK.defaultBlockState());
        check(place(copy) && copy.site == null && n == l.count && l.getBlockState(p).is(Blocks.DIAMOND_BLOCK),
                "Edited write overwritten or site activated");
        if (prior == null) l.blocks.remove(p.asLong()); else l.blocks.put(p.asLong(),prior);
        copy = reload(j);
        l.fail = p;
        check(place(copy) && copy.site == null && n == l.count, "Failed write activated site");
        l.fail = null;
        copy = reload(j);
        l.protectedCells.add(p.asLong());
        check(place(copy) && copy.site == null && n == l.count, "Late claim ignored");
        l.protectedCells.clear();
        copy = reload(j);
        d.regions.get(0).exclusions.add(new Vec3(p.getX(),1,p.getZ()));
        check(place(copy) && copy.site == null && n == l.count, "District change ignored");
        d.regions.get(0).exclusions.clear();
    }
    void activeSite(FrontSite built) throws IOException {
        var site = FrontSite.load(roundTrip(built.save()));
        var sd = new CampaignSiegeData();
        sd.taken.add(edge.held());
        var sites = new FrontSites();
        sites.add(site);
        l.visitors = List.of(allocate(Visitor.class));
        l.ticking = true;
        CampaignIntel.at = Vec3.atCenterOf(site.top());
        FrontActions.calls = 0;
        var edges = List.of(edge);
        int expected = 1; // Both sides have their own action now.
        CampaignBudget.left = 0;
        sites.tick(l,d,cd,sd,edges,1);
        check(FrontActions.calls == 0,"budget exceeded");
        CampaignBudget.left = 10000;
        sd.fronts.age = 2;
        sites.tick(l,d,cd,sd,edges,21);
        check(FrontActions.calls == 0,"before stage");
        sd.fronts.age = 4;
        l.ticking = false;
        sites.tick(l,d,cd,sd,edges,41);
        check(FrontActions.calls == 0,"unloaded");
        l.ticking = true;
        sites.tick(l,d,cd,sd,edges,61);
        sites.tick(l,d,cd,sd,edges,62);
        check(FrontActions.calls == expected,"side or cooldown");
        sd.taken.add(edge.other());
        sites.tick(l,d,cd,sd,edges,81);
        check(FrontActions.calls == expected,"still active after victory");
        sd.taken.remove(edge.other());
        sites.blast(List.of(site.top(),site.top()));
        sites.tick(l,d,cd,sd,edges,101);
        check(site.damage()==0 && FrontActions.calls == 2*expected,"cancelled blast");
        sites.blast(List.of(site.top()));
        sites.blast(List.of(site.top()));
        var original=l.blocks.put(site.top().asLong(),Blocks.AIR.defaultBlockState());
        sites.tick(l,d,cd,sd,edges,102);
        check(site.destroyed() && sd.changed && FrontActions.calls==2*expected,"destroyed during cooldown");
        l.blocks.put(site.top().asLong(),original);
        sites.invalidate();
        sites.tick(l,d,cd,sd,edges,121);
        check(FrontActions.calls==2*expected,"ruins fired");
    }

    void lostBlocks(FrontSite site) throws IOException {
        check(site.inspect(p -> CampaignVillages.state(l,p)) && site.damage() == 0, "Invalid completed site");
        site = FrontSite.load(roundTrip(site.save()));
        check(site != null && site.damage() == 0, "Lost completed site");
        int count = l.count;
        l.missing.add(chunk(site.top()));
        check(!site.inspect(p -> CampaignVillages.state(l,p)) && site.damage() == 0, "Unload counted as damage");
        l.missing.clear();
        var air = Blocks.AIR.defaultBlockState();
        long wall = site.points[3].asLong();
        var previous = l.blocks.put(wall,air);
        check(site.inspect(l::getBlockState) && site.damage() == 8L, "Wall loss missed");
        site = FrontSite.load(roundTrip(site.save()));
        l.blocks.put(wall,previous);
        check(site.inspect(l::getBlockState) && site.damage() == 8L, "Replacement erased wall damage");
        long top = site.top().asLong();
        previous = l.blocks.put(top,air);
        check(!site.inspect(l::getBlockState) && site.destroyed(), "Missing top ignored");
        site = FrontSite.load(roundTrip(site.save()));
        l.blocks.put(top,previous);
        check(site.destroyed() && !site.inspect(l::getBlockState) && l.count == count, "Site auto-repaired");
    }
    List<FrontBlock> approach() { return FrontPlan.approach(edge,index,side); }
    void disconnected(FrontPiece p) {
        var b = approach().get(0);
        var floor = new BlockPos(b.x(),l.ground(b.x(),b.z())-2,b.z());
        check(l.getBlockState(floor).equals(CampaignCityBuild.state("minecraft:" + b.state())), "No boards");
        var original = l.blocks.put(floor.asLong(),Blocks.AIR.defaultBlockState());
        check(survey(p,false) == null, "Missing approach board allowed building");
        l.blocks.put(floor.asLong(),original);
        var above = floor.above(2);
        var old = l.blocks.put(above.asLong(),Blocks.OBSIDIAN.defaultBlockState());
        check(survey(p,false) == null, "Blocked approach allowed building");
        l.blocks.put(above.asLong(),old);
    }
    void walk(FrontPiece piece, FrontSite site) {
        List<BlockPos> path = new ArrayList<>();
        for (var b : approach()) {
            var p = new BlockPos(b.x(),l.ground(b.x(),b.z())-2,b.z());
            check(l.getBlockState(p).equals(CampaignCityBuild.state("minecraft:"+b.state())), "Damaged approach " + p);
            path.add(p);
        }
        var top = site.top();
        int base = top.getY()-piece.post().dy();
        int entrance = path.get(path.size()-1).getY();
        int dx = edge.x(0,side), dz = edge.z(0,side);
        int exit = l.ground(top.getX()+7*dx,top.getZ()+7*dz);
        for (int offset=-6; offset<=7; offset++) {
            int y = offset == 7 ? exit : FrontPlan.passageFloor(base,entrance,exit,offset);
            path.add(new BlockPos(top.getX()+dx*offset,y,top.getZ()+dz*offset));
        }
        BlockPos prev = null;
        for (var p : path) {
            var solid = l.getBlockState(p);
            check(solid.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,p), "No solid floor " + p + " " + solid);
            check(l.getBlockState(p.above()).isAir() && l.getBlockState(p.above(2)).isAir(), "Blocked path " + p);
            if (prev != null) {
                int dy = Math.abs(prev.getY()-p.getY());
                check(dy<=1 && prev.distManhattan(p)==dy+1, "Gap " + prev + " -> " + p);
                if (dy==1) check(l.getBlockState((p.getY()<prev.getY()?p:prev).above(3)).isAir(), "Step headroom " + p);
            }
            prev = p;
        }
        paths += path.size();
    }
    void run(int datum, int slope, int firstPhase) throws IOException {
        l.datum = datum;
        l.slope = slope;
        long done = 0;
        int buildings = 0;
        for (int phase=firstPhase; phase<=4; phase++) {
            var strip = new FrontStrip(edge,index,side,phase);
            FrontPiece part;
            while ((part = strip.next(done)) != null) {
                done |= 1L << part.part();
                if (part.level()) disconnected(part);
                var j = survey(part,false);
                if (part.part() == 12 || (part.part() >= 17 && part.part() <= 19)) {
                    var hs = part.blocks().stream().mapToInt(b -> l.ground(b.x(),b.z())).summaryStatistics();
                    check((j == null) == (hs.getMax()-hs.getMin()>5), "Incorrect slope decision " + part.part());
                    if (j == null) {
                        skippedParts.merge(part.part(),1,Integer::sum);
                        steep++; // A wide patch of cosmetic soil may span the slope cutoff.
                        continue;
                    }
                }
                check(j != null, "Skipped safe terrain strip=" + index + " side=" + side + " part=" + part.part());
                check(j.belongs(edge) && (j.site != null) == part.level(), "Bad journal metadata");
                int start = l.count, total = j.writes.size();
                check(!j.place(l,d,0L,edge,cd) && j.cursor == 0, "Exceeded deadline");
                boolean resumed = false;
                while (true) {
                    int cursor = j.cursor;
                    slices++;
                    if (place(j)) break;
                    check(j.cursor > cursor && !j.waiting, "Stalled write");
                    if (!resumed && part.level()) {
                        interruption(j);
                        j = reload(j);
                        resumed = true;
                    }
                }
                check(l.count-start == total, "Skipped or repeated writes");
                if (part.level()) {
                    check(resumed && j.site != null && phase >= part.stage(), "Incomplete site");
                    walk(part,j.site);
                    activeSite(j.site);
                    lostBlocks(j.site);
                    buildings++;
                }
            }
        }
        check(buildings == 1, "Expected exactly one building");
        writes += l.count;
        runs++;
    }
    void drill(int stage) throws IOException {
        l.drill=true;
        l.ticking=true;
        l.slope=100000;
        d.regions.clear();
        var field=new TrenchField(TrenchField.edge(-29,17,stage%2==0,-1,123L),stage);
        int turns=0;
        while(!field.built() && ++turns<3000){
            field.build(l,d,cd,System.nanoTime()+100_000_000L);
            if(turns==3)field=TrenchField.load(roundTrip(field.save()));
        }
        int count=field.log.writes.size();
        System.out.println("drill stage="+stage+" writes="+count+" posts="+field.sites.size()+" skipped="+field.skipped);
        check(count>1000 && field.built() && count==l.count,"drill construction");
        check((stage>=3)==!field.sites.isEmpty(),"defensive sites");
        field=TrenchField.load(roundTrip(field.save()));
        check(field.built() && field.log.writes.size()==count,"reload field");
        var area=FrontSector.at(field.edge,field.edge.lo()+96);
        check(area.strength(50)==50 && area.tanks(true,1)+area.tanks(false,1)<=3,"full section");
        BlockPos first=null;
        var garrison=new FrontParty[2];
        for(int which=0;which<2;which++){
            var troops=new com.yourname.radaraddon.campaign.soldier.FrontPlatoon();
            int sign=which==0?field.edge.home():-field.edge.home();
            var party=garrison[which]=new FrontParty(area,sign,troops,field.done);
            party.update(l,0,50);
            // At simulation distance five the trench is present, but the rear
            // has not arrived. Long waits must not create anyone closer.
            for(int k=area.from();k<area.to();k++){
                int m=area.line(k,sign)+sign*250;
                for(int j=m-24;j<=m+24;j++)
                    l.missing.add(chunk(field.edge.x(k,j),field.edge.z(k,j)));
            }
            for(int tick=0;tick<2400;tick++)party.work(l,d,cd,tick);
            check(troops.count()==0,"no front-line fallback after 120 seconds");
            for(int i=0;i<400;i++)
                check(FrontTankPad.locate(l,d,cd,party,which,which,i,10,4,7)==null,"cold rear");
            l.missing.clear();
            for(int tick=2400;tick<4400 && troops.count()<50;tick++)party.work(l,d,cd,tick);
            check(troops.count()==50,"muster "+stage+" side "+which+" got "+troops.count());
            // Obstruct the whole infantry line. A legal tank needs another
            // row inside the rear band; waiting may not move it to the front.
            for(int k=area.from();k<area.to();k++){
                int m=area.line(k,sign)+sign*250;
                l.restricted.add(column(field.edge.x(k,m),field.edge.z(k,m)));
            }
            BlockPos pad=null;
            for(int i=0;i<500 && pad==null;i++){
                var candidate=FrontTankPad.locate(l,d,cd,party,which,which,i,10,4,7);
                if(FrontTankPad.paired(candidate,first))pad=candidate;
            }
            check(area.tanks(which==0,1)>0 && pad!=null,"mandatory N-54 pad");
            int k=field.edge.major(pad.getX(),pad.getZ());
            int depth=(field.edge.minor(pad.getX(),pad.getZ())-area.line(k,sign))*sign;
            check(depth>=226 && depth<=274 && Math.abs(depth-250)>10,"wrong rear");
            l.restricted.clear();
            first=pad;
        }
        for(int which=0;which<2;which++){
            var p=garrison[which];int sign=which==0?field.edge.home():-field.edge.home();
            int start=Math.floorMod(-Math.floorMod(area.key(),1400)-(sign>0?700:0),1400);
            p.attack(l,garrison[1-which],start);
            for(int tick=0;tick<90;tick++)p.work(l,d,cd,start+tick);
            check(p.troops.assaults.size()==15,"mass advance "+which+" staged="+p.troops.assaults.size());
            for(var path:p.troops.assaults.values()){
                var last=path.get(path.size()-1);
                int k=field.edge.major(last.getX(),last.getZ());
                int m=field.edge.minor(last.getX(),last.getZ());
                int distance=(m-area.line(k,-sign))*sign;
                check(distance>=6 && distance<=12,"advance ended mid-field: "+distance);
            }
            check(p.troops.relief==50,"all 50 deploy from rear");
        }
        var edit=field.log.writes.get(0).pos();
        l.blocks.put(edit.asLong(),Blocks.DIAMOND_BLOCK.defaultBlockState());
        turns=0;
        while(!field.clear(l,System.nanoTime()+100_000_000L) && ++turns<3000){
            if(turns==2)field=TrenchField.load(roundTrip(field.save()));
        }
        check(field.log.writes.isEmpty() && l.getBlockState(edit).is(Blocks.DIAMOND_BLOCK),"safe undo");
        var natural=ProbeLevel.create();
        natural.slope=l.slope;
        for(var entry:l.blocks.entrySet()){
            var pos=BlockPos.of(entry.getKey());
            check(pos.equals(edit)||entry.getValue().equals(natural.getBlockState(pos)),"terrain restore "+pos);
        }
    }
    public static void main(String[] args) throws Exception {
        var f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        unsafe = (Unsafe)f.get(null);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Vanilla registry has no server datapack in this harness.
        BuiltInRegistries.BLOCK.bindTags(Map.of(BlockTags.DIRT,List.of(
                Blocks.GRASS_BLOCK.builtInRegistryHolder(),Blocks.DIRT.builtInRegistryHolder(),
                Blocks.COARSE_DIRT.builtInRegistryHolder())));
        var moving=ProbeLevel.create();
        moving.ticking=true;
        moving.slope=100000;
        com.yourname.radaraddon.campaign.soldier.FrontMarchCheck.walk(moving,moving.missing);
        var escort=new FrontEscort();
        check(escort.request(moving,-48,-1,1),"first rear request");
        check(escort.request(moving,-1,-48,1),"share negative quadrant");
        check(!escort.request(moving,1,1,1),"pace new stations");
        for(int i=1;i<=15;i++){
            for(int j=0;j<i;j++)check(escort.request(moving,(j-1)*48,-1,1+5*i),"keep occupied station");
            check(escort.request(moving,(i-1)*48,-1,1+5*i),"add station");
        }
        check(!escort.request(moving,1024,1024,81),"backpressure at 16 live station windows");
        check(escort.request(moving,1024,1024,121),"idle window reclaimed");
        escort.close(moving);
        check(escort.request(moving,1024,1024,126),"new attendance");
        for(int i=1;i<=4;i++)new FrontProbe(-3,1,false).drill(i);
        new FrontProbe(-3,1,false).unsafeTerrain();
        new FrontProbe(-3,1,false).corner();
        for (boolean alongX : new boolean[]{false,true})
            for (int side : new int[]{-1,1})
                for (int index=-3; index<=-1; index++) {
                    new FrontProbe(index,side,alongX).run(70,12,1);
                    // Arrive after the final threshold, on a steeper slope with negative Y.
                    new FrontProbe(index,side,alongX).run(-17,9,4);
                }
        check(steep > 0, "No over-slope patch exercised");
        FrontPassages.test();
        System.out.println("FrontProbe PASS assertions="+checks+" primaryStrips="+runs+" allWalkCells="+paths+
                " primarySlices="+slices+" primaryWrites="+writes+" allJournalReloads="+reloads+" steepSkips="+steep+" byPart="+skippedParts);
    }
}

// Only the external dependencies are simulated. The test uses actual block states.
final class CampaignVillageData {
    final Map<String,CampaignVillageSite> sites = new HashMap<>();
    final Set<Long> owned = new HashSet<>();
    static CampaignVillageData get(ServerLevel l) { return ((FrontProbe.ProbeLevel)l).villages; }
}
final class CampaignRailData {
    static final int BUILDING = 1, BUILT = 2;
    static class Line { int state; int[] nodes; }
    final List<Line> lines = new ArrayList<>();
    static CampaignRailData get(ServerLevel l) { return ((FrontProbe.ProbeLevel)l).rails; }
}
final class CampaignFarPreparation {
    static void changed(ServerLevel l,int x,int z) {
        ((FrontProbe.ProbeLevel)l).changes.add(ChunkPos.asLong(x,z));
    }
}
final class CampaignProtection {
    static boolean locked(ServerLevel l,BlockPos p) {
        return ((FrontProbe.ProbeLevel)l).protectedCells.contains(p.asLong());
    }
}
final class CampaignTerrain {
    static boolean drillProtected(ServerLevel l,int x,int z){return protectedArea(l,x,z);}
    static boolean protectedArea(ServerLevel l,int x,int z) {
        return ((FrontProbe.ProbeLevel)l).restricted.contains(FrontProbe.column(x,z));
    }
}
final class CampaignRoadQuery {
    static boolean isPlanned(ServerLevel l,int x,int z) {
        return ((FrontProbe.ProbeLevel)l).roads.contains(FrontProbe.column(x,z));
    }
    static boolean isRoad(ServerLevel l,int x,int z) { return false; }
}
final class VS2ReflectionHelper {
    static boolean isShipyardClaimChunk(ServerLevel l,int x,int z) {
        return ((FrontProbe.ProbeLevel)l).ships.contains(ChunkPos.asLong(x,z));
    }
}
final class CampaignBudget {
    static long left;
    static long remaining(){return left;}
}
final class CampaignCityFlak {static final int STEP = 5;}
final class CampaignIntel {
    static Vec3 at;
    static Vec3 playerPos(ServerPlayer player){return at;}
}
final class CampaignPacTest {static boolean active(CampaignSavedData d){return false;}}
final class CampaignSiegeData {
    boolean changed;
    final Set<Integer> taken = new HashSet<>();
    final CampaignFronts fronts = new CampaignFronts();
    void setDirty(){changed=true;}
}
final class CampaignFronts {
    int age;
    int stage(int slot){return age;}
}
final class FrontActions {
    static int calls;
    static int act(ServerLevel l,CampaignSavedData d,FrontSite site,long now){calls++;return 10;}
}
final class CampaignCityBuild {
    static boolean operational(CampaignCityData cd,int slot){return cd.state[slot]==CampaignCityData.BUILT && !undoing(slot);}
    static boolean undoing(int slot){return false;}
    static final Map<String,BlockState> cache = new HashMap<>();
    static BlockState state(String id) {
        return cache.computeIfAbsent(id,key -> {
            try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),key,false).blockState(); }
            catch (Exception e) { throw new AssertionError("Unknown block "+key,e); }
        });
    }
}
