package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import static com.yourname.radaraddon.campaign.FrontProbe.*;

/** Exercise six consecutive strips on BOTH sides in a shared level. No route via
 * uncut grass, nearby craters, diagonal corners or a different line is allowed. */
final class FrontPassages {
    private static final int FIRST = -6, END = FIRST + 6;
    private static final int[] AGE = {1,2,3,2,3,2};
    private static final int[] LOW = {0,25,29,33,41,49};
    private static final int[] HIGH = {19,28,32,40,48,51};
    private static int batches, writes, links, centers, sites, skips, finalLinks, finalCenters;
    private final ProbeLevel level;
    private final FrontProbe[] strips = new FrontProbe[END-FIRST];
    private final Map<Long,Long> masks = new HashMap<>();
    private final Set<Integer> resumed = new HashSet<>();
    private final List<Set<Long>> columns = new ArrayList<>();
    private final List<Runnable> entrances = new ArrayList<>();

    private FrontPassages(ProbeLevel level, boolean alongX, int side, boolean diagonal) {
        this.level = level;
        for (int i=FIRST; i<END; i++) strips[i-FIRST] = new FrontProbe(i,side,alongX,level,diagonal);
        for (int i=0; i<AGE.length; i++) columns.add(new HashSet<>());
    }

    private void build(int stage) throws IOException {
        for (int band=0; band<AGE.length; band++) for (FrontProbe p : strips) {
            var strip = new FrontStrip(p.edge,p.index,p.side,stage,band);
            check(strip.id == p.edge.key(p.index,p.side,band), "Band key");
            long done = masks.getOrDefault(strip.id,0L);
            FrontPiece part;
            while ((part=strip.next(done)) != null) {
                int n = part.part();
                check(stage>=AGE[band] && part.stage()<=stage, "Early band " + band);
                check(LOW[band]<=n && n<=HIGH[band] && (done & 1L<<n)==0L, "Repeated/foreign part " + n);
                done |= 1L<<n;
                var j = p.survey(strip,part,false);
                if (band==5) {
                    var hs = part.blocks().stream().mapToInt(b -> level.ground(b.x(),b.z())).summaryStatistics();
                    check((j==null)==(hs.getMax()-hs.getMin()>5), "Unexpected ground patch decision " + n);
                    if (j==null) { skips++; continue; }
                }
                check(j != null, "Rejected band="+band+" phase="+stage+" strip="+p.index+" side="+p.side+" part="+n);
                check(j.id==strip.id && j.part==n && j.belongs(p.edge), "Mismatched journal " + n);
                int count = level.count;
                int size = j.writes.size();
                while (true) {
                    int cursor = j.cursor;
                    batches++;
                    // Exercise restart mid-piece even when the normal slice fits the entire journal.
                    if (p.place(j,band>0 && !resumed.contains(band)?1:FrontJournal.WRITE_LIMIT)) break;
                    check(j.cursor>cursor && !j.waiting, "Stalled band " + band);
                    if (band>0 && resumed.add(band)) {
                        j = p.reload(j);
                        check(j.id==strip.id && j.part==n && j.site==null,"Lost band on reload " + band);
                    }
                }
                check(level.count-count==size, "Aborted terrain writes " + n);
                writes += size;
                check((j.site!=null)==part.level(),"Incorrect site " + n);
                if (part.level()) {
                    var piece = part;
                    var built = j.site;
                    check(built.inspect(level::getBlockState),"Missing site " + n);
                    entrances.add(() -> {
                        p.walk(piece,built);
                        check(built.inspect(level::getBlockState) && built.damage()==0,"Site changed after later work");
                    });
                    sites++;
                }
                // Track footprint only. Heights and clearance must come from the finished world.
                if (n<12 || (n>=25 && n<=48)) for (var b : part.blocks())
                    columns.get(band).add(column(b.x(),b.z()));
            }
            masks.put(strip.id,done==0?0:done | FrontStrip.seal(band,stage));
        }
    }

    private Map<Long,BlockPos> floors(int band) {
        Map<Long,BlockPos> result = new HashMap<>();
        for (long key : columns.get(band)) {
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            int h = level.ground(x,z);
            var p = new BlockPos(x,h,z);
            if (!level.getBlockState(p).isAir()) continue;
            do { p = p.below(); } while (p.getY()>h-4 && level.getBlockState(p).isAir());
            var state = level.getBlockState(p);
            if (!state.getFluidState().isEmpty() || !level.getBlockState(p.above()).isAir()
                    || !level.getBlockState(p.above(2)).isAir()) continue;
            // Mud has a slightly recessed collision surface. It is a usable floor.
            var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE,p);
            if (!shape.isEmpty() && shape.max(Direction.Axis.Y)>=0.875) result.put(key,p);
        }
        return result;
    }

    private Set<Long> reachable(Map<Long,BlockPos> floor, long start) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        check(floor.containsKey(start), "Start is blocked: " + new ChunkPos(start));
        seen.add(start);
        q.add(start);
        while (!q.isEmpty()) {
            var p = floor.get(q.removeFirst());
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                long key = column(p.getX()+dir.getStepX(),p.getZ()+dir.getStepZ());
                var next = floor.get(key);
                if (next==null || seen.contains(key)) continue;
                int step = next.getY()-p.getY();
                if (Math.abs(step)>1) continue;
                if (step!=0 && !level.getBlockState((step>0?p:next).above(3)).isAir()) continue;
                seen.add(key);
                q.add(key);
            }
        }
        return seen;
    }

    private long center(int lane, int k) {
        var p = strips[0];
        int m = FrontPlan.center(p.edge,k,p.side,lane);
        check((m-p.edge.at(k))*p.side>0,"Wrong side for lane " + lane);
        return column(p.edge.x(k,m),p.edge.z(k,m));
    }

    private void walk(int stage) {
        int lanes = Math.min(stage,3);
        List<Map<Long,BlockPos>> rows = new ArrayList<>();
        for (int lane=0; lane<lanes; lane++) {
            var floor = floors(lane);
            rows.add(floor);
            var seen = reachable(floor,center(lane,32*FIRST));
            for (int k=32*FIRST; k<32*END; k++) {
                long key = center(lane,k);
                check(seen.contains(key), "Unreachable lane="+lane+" side="+strips[0].side+" k="+k+" p="+floor.get(key));
                centers++;
                if (stage==4) finalCenters++;
            }
        }
        for (int i=1; i<lanes; i++) {
            var passage = floors(i+2);
            check(!passage.isEmpty(),"Missing connection to lane " + i);
            // A second, intact link in the adjacent strip cannot mask a break here.
            for (var p : strips) {
                var segment = new HashMap<Long,BlockPos>();
                for (var entry : passage.entrySet()) {
                    var pos = entry.getValue();
                    if (Math.floorDiv(p.edge.major(pos.getX(),pos.getZ()),32)==p.index)
                        segment.put(entry.getKey(),pos);
                }
                boolean planned = masks.getOrDefault(p.edge.key(p.index,p.side,i+2),0L)!=0L;
                check(planned == !segment.isEmpty(),"Lost an entire connecting passage");
                if (!planned) continue;
                var route = new HashMap<>(rows.get(i-1));
                route.putAll(segment);
                route.putAll(rows.get(i));
                var seen = reachable(route,center(i-1,32*p.index));
                check(seen.contains(center(i,32*p.index)) && seen.containsAll(segment.keySet()),
                        "Disconnected passage side="+p.side+" lane="+i+" strip="+p.index);
                links++;
                if (stage==4) finalLinks++;
            }
        }
    }

    static void test() throws IOException {
        for (int orientation=0; orientation<3; orientation++) {
            boolean alongX = orientation>0, diagonal = orientation==2;
            var l = ProbeLevel.create();
            l.ticking=true;
            l.datum = alongX ? -17 : 70;
            l.slope = alongX ? 27 : 32;
            var west = new FrontPassages(l,alongX,-1,diagonal);
            var east = new FrontPassages(l,alongX,1,diagonal);
            // While loading a distant row, the boundary and both nearer rows
            // need not be loaded. A read outside the row throws in ProbeLevel.
            var probe = east.strips[0];
            var strip = new FrontStrip(probe.edge,probe.index,probe.side,3,2);
            var far = strip.next(0L);
            check(far!=null,"Missing outer row");
            for (int k=FIRST*32; k<END*32; k++) for (int lane=-1; lane<2; lane++) {
                int m = lane<0 ? probe.edge.at(k) : FrontPlan.center(probe.edge,k,probe.side,lane);
                l.missing.add(chunk(probe.edge.x(k,m),probe.edge.z(k,m)));
            }
            var job = probe.survey(strip,far,false);
            check(job!=null && job.belongs(probe.edge),"Outer row stalled waiting for boundary");
            l.missing.clear();
            int before = sites;
            for (int stage=orientation==1?4:1; stage<=4; stage++) {
                west.build(stage);
                east.build(stage);
                if (stage>=2) {
                    west.walk(stage);
                    east.walk(stage);
                }
            }
            check(sites-before == 2*(END-FIRST), "Missing or duplicated shelters");
            BlockPos firstPad=null;
            for (var pair : List.of(west,east)) {
                check(pair.resumed.containsAll(List.of(1,2,3,4)), "Missing interrupted row or connection journal");
                pair.entrances.forEach(Runnable::run);
                var p=pair.strips[0];
                var sector=new FrontSector(p.edge,FIRST*32,END*32);
                for(int n:new int[]{15,50}){
                    var troops=new com.yourname.radaraddon.campaign.soldier.FrontPlatoon();
                    var party=new FrontParty(sector,p.side,troops,pair.masks);
                    if(n==15){
                        int which=p.side==p.edge.home()?0:1;
                        BlockPos pad=null;
                        for(int i=0;i<384 && pad==null;i++){
                            var candidate=FrontTankPad.locate(l,p.d,p.cd,party,which,which,i,10,4,7,250);
                            if(FrontTankPad.paired(candidate,firstPad))pad=candidate;
                        }
                        check(pad!=null,"No N-54 pad on completed front "+orientation+" "+which);
                        if(firstPad!=null)check(firstPad.distSqr(pad)>=500*500,"N-54 range");
                        firstPad=pad;
                        check(pad.equals(FrontTankPad.check(l,p.d,p.cd,sector,p.side,pad,10,4,7)),"N-54 pad recheck");
                        long key=column(pad.getX()+3,pad.getZ());
                        l.restricted.add(key);
                        check(FrontTankPad.check(l,p.d,p.cd,sector,p.side,pad,10,4,7)==null,"Protected pad");
                        l.restricted.clear();
                        l.missing.add(chunk(pad));
                        check(FrontTankPad.check(l,p.d,p.cd,sector,p.side,pad,10,4,7)==null,"Unloaded pad");
                        l.missing.clear();
                        System.out.println("N54 pad orientation="+orientation+" side="+which+" "+pad);
                    }
                    party.update(l,0,n);
                    check(party.limit==n,"Full section density");
                    l.busy=true;
                    for(int i=0;i<50;i++)party.work(l,p.d,p.cd,i);
                    check(troops.count()==0,"Occupied space");
                    l.busy=false;
                    for(int i=0;i<500;i++)party.work(l,p.d,p.cd,i);
                    check(troops.count()==party.limit,"Missing posts "+troops.count()+"/"+party.limit);
                    troops.posts.remove(0);troops.roster.lost(0,500);
                    party.work(l,p.d,p.cd,1699);
                    check(troops.at(0)==null,"Early replacement");
                    for(int i=1700;i<1750;i++)party.work(l,p.d,p.cd,i);
                    check(troops.at(0)!=null && troops.relief==party.limit+1,"Replacement needs route from rear");
                }
            }
        }
        System.out.println("FrontPassages PASS sites="+sites+" finalCenters="+finalCenters+" finalLinks="+finalLinks+
                " centerChecks="+centers+" linkChecks="+links+
                " batches="+batches+" writes="+writes+" cosmeticSkips="+skips);
    }
}
