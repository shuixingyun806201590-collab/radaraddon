package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Offline campaign fixtures with compressed vanilla NBT. No ServerLevel or save directory.
 * Progress is injected as saved active ticks, independently of game and wall clocks. */
public final class LedgerCheck {
    private static final int A = 0, B = CampaignCityData.ZONES, C = 2 * B;
    private static final long H = 72_000L;
    private static int checks, roundTrips;

    private static void check(boolean ok, String reason) {
        ++checks;
        if (!ok) throw new AssertionError(reason);
    }

    private static CompoundTag compressed(CompoundTag t) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(t, bytes);
        CompoundTag copy = NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(t.equals(copy), "NBT mismatch");
        roundTrips++;
        return copy;
    }

    private static CampaignSavedData world() throws IOException {
        CampaignSavedData d = new CampaignSavedData();
        d.clock = 1000 * H;
        d.enabled = true;
        CampaignRegion region = new CampaignRegion();
        region.id = 0;
        region.x = new double[]{-2048,-1700,-900,900,1700,2048,2048,1700,900,-900,-1700,-2048};
        region.z = new double[]{-700,-920,-1024,-1024,-920,-700,700,920,1024,1024,920,700};
        d.regions.add(region);
        return CampaignSavedData.load(compressed(d.save(new CompoundTag())));
    }

    private static void put(CampaignCityData cd, int slot, int x, int state) {
        cd.state[slot] = state;
        cd.x[slot] = x;
        cd.z[slot] = 0;
        cd.radius[slot] = 120;
        cd.seed[slot] = Long.MAX_VALUE - slot;
    }

    private static CampaignCityData towns() throws IOException {
        CampaignCityData cd = new CampaignCityData();
        put(cd, A, -1000, CampaignCityData.BUILT);
        put(cd, B, 1000, CampaignCityData.BUILT);
        return CampaignCityData.load(compressed(cd.save(new CompoundTag())));
    }

    private static CompoundTag oldFile() {
        CompoundTag t = new CompoundTag(), a = new CompoundTag(), b = new CompoundTag();
        t.putInt("schema", 1);
        t.putInt("main0", A);
        a.putBoolean("taken", true);
        a.putIntArray("seeds", new int[]{14, -321, 873, 0, Integer.MAX_VALUE});
        b.putIntArray("seeds", new int[]{19, 1, -73});
        b.putIntArray("siege", new int[]{13, 8, 0, 0, -15, 7, Integer.MIN_VALUE});
        t.put("s" + A, a);
        t.put("s" + B, b);
        return t;
    }

    private static CampaignSiegeData reload(CampaignSiegeData sd, long time) throws IOException {
        CompoundTag t = sd.save(new CompoundTag());
        check(t.contains("fronts"), "ledger missing");
        t.getCompound("fronts").putLong("active", time);
        return CampaignSiegeData.load(compressed(t));
    }

    private static CompoundTag ledger(CampaignSiegeData sd) {
        return sd.save(new CompoundTag()).getCompound("fronts");
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(CampaignSiegeData sd, String name) throws Exception {
        Field field = CampaignFronts.class.getDeclaredField(name);
        field.setAccessible(true);
        return (T) field.get(sd.fronts);
    }

    private static List<FrontEdge> edges(CampaignSiegeData sd, CampaignCityData cd, CampaignSavedData d) throws Exception {
        sd.fronts.refresh(null, cd, d, sd);
        return List.copyOf(field(sd, "edges"));
    }

    private static CompoundTag legacyPart(CompoundTag t){
        var legacy=t.copy();
        for(var key:new String[]{"response74","helicopterSlot","territory92"})legacy.remove(key);
        legacy.putInt("schema",1);
        return legacy;
    }

    private static void dates(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(compressed(oldFile()));
        var upgraded=sd.save(new CompoundTag());
        check(upgraded.getInt("schema")==CampaignSiegeData.SCHEMA,"current schema");
        check(java.util.Arrays.equals(upgraded.getLongArray("helicopterSlot"),new long[CampaignCityData.SLOTS]),"old air timers");
        check(java.util.BitSet.valueOf(upgraded.getCompound("territory92").getLongArray("inherit")).equals(
              java.util.BitSet.valueOf(new long[]{1L<<A})),"exact legacy control");
        check(CampaignSiegeData.load(compressed(upgraded)).save(new CompoundTag()).equals(upgraded),"stable migration");
        check(legacyPart(upgraded).equals(oldFile()),"pre-upgrade round trip");
        check(edges(sd, cd, d).size() == 1 && sd.isDirty(), "legacy capture migration");
        check(sd.fronts.stage(A) == 1 && ledger(sd).getLongArray("since")[A] == 0, "backdated old town");
        sd = reload(sd, 314159);
        sd.fronts.capture(A);
        int stage = 1;
        for (long hours : new long[]{10, 36, 168}) {
            long tick = 314159 + H * hours;
            sd = reload(sd, tick - 1);
            check(sd.fronts.stage(A) == stage, "premature upgrade at " + hours);
            check(FrontAge.remaining(tick - 1, 314159) == 1, "countdown");
            sd = reload(sd, tick);
            d.clock += 100 * H;
            edges(sd, cd, d);
            check(sd.fronts.stage(A) == ++stage && sd.fronts.stage(B) == 0, "wrong boundary at " + hours);
            check(ledger(sd).getLongArray("since")[A] == 314159, "changed capture clock on refresh");
        }
        CompoundTag still = sd.save(new CompoundTag());
        still.remove("fronts");
        check(legacyPart(still).equals(oldFile()), "legacy ownership, seeds, siege or main slot changed");
        sd.forget(A);
        check(sd.main[0] == -1 && !sd.taken.contains(A) && !sd.seeds.containsKey(A), "demolition did not forget A");
        check(sd.fronts.stage(A) == 0 && ledger(sd).getLongArray("since")[A] == -1, "old capture still active");
        check(edges(sd, cd, d).isEmpty(), "enemy vs enemy");
        check(sd.save(new CompoundTag()).getCompound("s" + B).equals(oldFile().getCompound("s" + B)), "lost unrelated siege");
    }

    private static void adjacency(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = new CampaignSiegeData();
        check(edges(sd, cd, d).isEmpty(), "no player ownership");
        sd.taken.add(A);
        FrontEdge ab = edges(sd, cd, d).get(0);
        check(ab.held() == A && ab.other() == B && ab.ax() == 0 && ab.bx() == 0, "wrong midpoint");
        check(ab.home() == -1 && !ab.alongX() && ab.az()<ab.bz(), "side orientation");
        // On the symmetric flat fixture the best site is the central six strips.
        check(ab.lo()==-96 && ab.hi()==96, "flat frontier should select one central 192-block section");
        check(ab.equals(edges(reload(sd,0),cd,d).get(0)), "selected site moved after reload");
        put(cd, C, 0, CampaignCityData.SITED);
        check(edges(sd, cd, d).isEmpty(), "sited town clips the district but cannot build");
        cd.state[C] = CampaignCityData.BUILDING;
        check(edges(sd, cd, d).isEmpty(), "city under construction");
        cd.shapeTotal[C]=2;
        cd.doneChunks[C].add(1L);
        check(edges(sd,cd,d).isEmpty(),"partial checkpoint admitted");
        cd.doneChunks[C].add(2L);
        check(edges(sd,cd,d).size()==1,"body complete, connections pending");
        CampaignCityLock.UNDO[C]=true;
        try {check(edges(sd,cd,d).isEmpty(),"demolition front");}
        finally {CampaignCityLock.UNDO[C]=false;}
        check(edges(sd,cd,d).size()==1,"front not restored");
        cd.state[C] = CampaignCityData.BUILT;
        List<FrontEdge> ac = edges(sd, cd, d);
        check(ac.size() == 1 && ac.get(0).other() == C && ac.get(0).ax() == -500, "third town did not clip");
        sd = reload(sd, 10 * H);
        sd.taken.add(B);
        sd.fronts.capture(B);
        List<FrontEdge> both = edges(sd, cd, d);
        check(both.size() == 2 && both.stream().allMatch(e -> e.other() == C), "two opposing districts");
        check(sd.fronts.stage(A) == 2 && sd.fronts.stage(B) == 1, "capture clocks not independent");
        sd.taken.add(C);
        check(edges(sd, cd, d).isEmpty(), "friendly vs friendly");
        sd.forget(C);
        cd.state[C] = CampaignCityData.UNDONE;
        sd.forget(A);
        List<FrontEdge> ba = edges(sd, cd, d);
        check(ba.size() == 1 && ba.get(0).held() == B && ba.get(0).home() == 1, "ownership reversal");
        check(ba.get(0).key(0, 1, 0) != ab.key(0, 1, 0), "same strip key after side swap");
    }

    private static void progression(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(oldFile());
        FrontEdge edge = edges(sd, cd, d).get(0);
        int[] hours = {0, 10, 36, 168};
        for (int phase = 1; phase <= 4; phase++) {
            sd = reload(sd, H * hours[phase - 1]);
            edges(sd, cd, d);
            Map<Long,Long> masks = field(sd, "done");
            for (int index = -3; index <= -2; index++) for (int side : new int[]{-1, 1}) {
                FrontStrip task = new FrontStrip(edge, index, side, phase);
                long mask = masks.getOrDefault(task.id, 0L);
                check((mask & FrontStrip.seal(phase)) == 0, "premature seal");
                if (phase > 1) check((mask & FrontStrip.seal(phase - 1)) != 0, "lost earlier seal");
                int pieces = 0, buildings = 0;
                for (FrontPiece p; (p = task.next(mask)) != null; ) {
                    check(p.stage() == phase, "a completed or future piece was scheduled");
                    check(++pieces <= 20 && p.part() >= 0 && p.part() <= 19, "invalid piece or stalled strip");
                    check((mask & (1L << p.part())) == 0, "duplicate piece");
                    if (p.level()) buildings++;
                    mask |= 1L << p.part();
                }
                check(phase > 2 || pieces > 0, "no earthworks");
                check(buildings == (phase == (index == -3 ? 3 : 4) ? 1 : 0), "wrong building phase");
                masks.put(task.id, mask | FrontStrip.seal(phase));
            }
            check(masks.size() == 4, "side or strip key collision");
        }
        sd = reload(sd, H * 300);
        Map<Long,Long> masks = field(sd, "done");
        for (int index = -3; index <= -2; index++) for (int side : new int[]{-1, 1}) {
            FrontStrip task = new FrontStrip(edge, index, side, 4);
            check(task.next(masks.get(task.id)) == null, "completed work replayed after restart");
        }
    }

    /** Exercise actual queue keys and masks independently of the aggregate preview.
     * Parts above 31 must survive the same NBT long array as old primary strips. */
    private static void bands(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(oldFile());
        FrontEdge edge = edges(sd, cd, d).get(0);
        int[] hours = {0, 10, 36, 168};
        java.util.Set<Long> ids = new java.util.HashSet<>();
        long seen = 0;
        for (int phase = 1; phase <= 4; phase++) {
            sd = reload(sd, H * hours[phase-1]);
            edges(sd, cd, d);
            Map<Long,Long> masks = field(sd, "done");
            for (int index = -2; index < 2; index++) for (int side : new int[]{-1,1}) {
                var union = new java.util.HashSet<FrontPiece>();
                for (int band = 0; band < FrontPlan.BANDS; band++) {
                    FrontStrip task = new FrontStrip(edge, index, side, phase, band);
                    if (phase == 1) check(ids.add(task.id), "two lanes share progress");
                    if (!FrontPlan.enabled(band,phase)) {
                        check(task.next(0) == null && !masks.containsKey(task.id), "scheduled early");
                        continue;
                    }
                    long mask = masks.getOrDefault(task.id,0L);
                    int seal = FrontStrip.seal(band,phase);
                    if (band > 0 && phase > FrontPlan.firstStage(band)) {
                        check((mask&seal)!=0 && task.next(mask)==null, "completed lane queued twice");
                        continue;
                    }
                    check((mask&seal)==0, "lane skipped before it was built");
                    FrontPiece piece;
                    while ((piece = task.next(mask)) != null) {
                        long bit = 1L << piece.part();
                        check((mask&bit)==0 && piece.stage()==phase, "resumed completed lane");
                        check(FrontPlan.bandFor(piece.part())==band && union.add(piece), "part / lane mismatch");
                        seen |= bit;
                        mask |= bit;
                        var j = new FrontJournal(task.id,index,side,piece.part());
                        FrontBlock b = piece.blocks().get(0);
                        j.writes.add(new CampaignVillageWrite(new BlockPos(b.x(),70,b.z()),
                                Blocks.DIRT.defaultBlockState(),Blocks.AIR.defaultBlockState(),false));
                        var loaded = FrontJournal.load(j.save());
                        check(loaded!=null && loaded.belongs(edge),"lost band after reload");
                        var bad = j.save();
                        bad.putLong("id",edge.key(index,side,(band+1)%FrontPlan.BANDS));
                        check(!FrontJournal.load(bad).belongs(edge), "resumed in another band");
                    }
                    masks.put(task.id,mask|seal);
                }
                final int current = phase;
                var needs = FrontPlan.strip(edge,index,side,phase).stream().filter(p -> p.stage()==current).toList();
                check(needs.size()==union.size() && union.containsAll(needs),"server and preview disagree");
            }
        }
        check((seen&(1L<<32))!=0 && (seen>>>48)!=0, "upper mask bits not exercised");
        sd = reload(sd, H*200);
        Map<Long,Long> masks = field(sd,"done");
        check(ids.equals(masks.keySet()), "lost progress keys");
        for (int index=-2; index<2; index++) for(int side:new int[]{-1,1}) for(int band=0; band<FrontPlan.BANDS; band++){
            var task = new FrontStrip(edge,index,side,4,band);
            check(task.next(masks.get(task.id))==null, "lane replayed after restart");
        }
    }

    private static void jobs(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(oldFile());
        FrontEdge edge = edges(sd, cd, d).get(0);
        FrontStrip strip = new FrontStrip(edge, -3, -1, 1);
        FrontPiece first = strip.next(0);
        long done = 1L << first.part();
        FrontPiece second = strip.next(done);
        check(first.part() != second.part(), "first part replayed");
        Map<Long,Long> masks = field(sd, "done");
        masks.put(strip.id, done);
        masks.put(edge.key(-3, 1, 0), FrontStrip.seal(1) | done);
        FrontJournal job = new FrontJournal(strip.id, -3, -1, second.part());
        for (FrontBlock block : second.blocks().subList(0, 3)) {
            var state = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), "minecraft:" + block.state(), false);
            job.writes.add(new CampaignVillageWrite(new BlockPos(block.x(), 73 + block.dy(), block.z()),
                    Blocks.DIRT.defaultBlockState(), state.blockState(), false));
        }
        job.cursor = 1;
        Map<Long,FrontJournal> pending = field(sd, "pending");
        pending.put(job.id, job);
        sd = reload(sd, 2 * H);
        edges(sd, cd, d);
        Map<Long,Long> resumed = field(sd, "done");
        check(masks.equals(resumed), "lost per-side completion mask");
        FrontStrip again = new FrontStrip(edge, -3, -1, 1);
        check(again.next(resumed.get(strip.id)).part() == second.part(), "wrong resumed piece");
        pending = field(sd, "pending");
        FrontJournal tail = pending.get(job.id);
        check(tail != null && tail.cursor == 0 && tail.belongs(edge), "missing tail");
        check(tail.writes.equals(job.writes.subList(1, 3)), "expected state or position changed, or applied prefix replayed");
        CompoundTag malformed = tail.save();
        malformed.putInt("side", 0);
        check(FrontJournal.load(malformed) == null, "invalid side retained");
        malformed = tail.save();
        malformed.getList("tail", Tag.TAG_COMPOUND).getCompound(0).remove("before");
        check(FrontJournal.load(malformed) == null, "missing precondition accepted");
        for (var bad : List.of(Blocks.CHEST, Blocks.WATER)) {
            malformed = tail.save();
            malformed.getList("tail", Tag.TAG_COMPOUND).getCompound(0)
                    .put("after", NbtUtils.writeBlockState(bad.defaultBlockState()));
            check(FrontJournal.load(malformed) == null, "unsafe block retained");
        }
        put(cd, C, 0, CampaignCityData.BUILT);
        edges(sd, cd, d);
        check(pending.isEmpty(), "obsolete order survived district change");
        check(resumed.equals(masks), "historic masks lost");
        cd.state[C] = CampaignCityData.UNDONE;
        edges(sd, cd, d);
        check(pending.isEmpty(), "abandoned order replayed");
        pending.put(job.id, tail);
        sd.taken.add(B);
        check(edges(sd, cd, d).isEmpty() && pending.isEmpty(), "victory kept an old order");
    }

    private static CompoundTag firstWrite(CompoundTag t) {
        return t.getList("tail", Tag.TAG_COMPOUND).getCompound(0);
    }

    private static void journalGuards(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(oldFile());
        FrontEdge edge = edges(sd, cd, d).get(0);
        BlockPos pos = new BlockPos(-54, -17, -96);
        FrontJournal job = new FrontJournal(edge.key(-3, -1, 0), -3, -1, 19);
        job.writes.add(new CampaignVillageWrite(pos, Blocks.DIRT.defaultBlockState(), Blocks.AIR.defaultBlockState(), false));
        CompoundTag good = compressed(job.save());
        FrontJournal loaded = FrontJournal.load(good);
        check(loaded != null && loaded.belongs(edge) && loaded.writes.equals(job.writes), "negative Y and part 19");
        check(loaded.stillInside(d, cd, edge, pos) && loaded.stillInside(d, cd, edge, pos.offset(0, 0, 31)), "strip endpoints");
        check(!loaded.stillInside(d, cd, edge, pos.offset(0, 0, -1))
                && !loaded.stillInside(d, cd, edge, pos.offset(0, 0, 32)), "strip overrun");
        check(!loaded.stillInside(d, cd, edge, pos.offset(54, 0, 0))
                && !loaded.stillInside(d, cd, edge, pos.offset(108, 0, 0)), "wrong flank or tied district");
        // A newly sited town can claim a corner without changing the shared strip's key.
        put(cd, C, -1004, CampaignCityData.SITED);
        cd.z[C] = -60;
        FrontEdge clipped = edges(sd, cd, d).get(0);
        check(loaded.belongs(clipped) && loaded.stillInside(d, cd, clipped, pos.offset(0, 0, 31)), "changed key at a junction");
        check(!loaded.stillInside(d, cd, clipped, pos), "stale journal crossed a new district");

        for (String key : List.of("id", "strip", "side", "part")) {
            CompoundTag bad = good.copy();
            bad.putByte(key, (byte) good.getInt(key));
            check(FrontJournal.load(bad) == null, "coerced metadata " + key);
        }
        CompoundTag bad = good.copy();
        bad.putInt("part", 20);
        check(FrontJournal.load(bad) == null, "invalid part 20");
        bad = good.copy();
        firstWrite(bad).putInt("p", 1);
        check(FrontJournal.load(bad) == null, "coerced coordinates");
        firstWrite(bad).putLong("p", pos.offset(0, 0, 32).asLong());
        check(FrontJournal.load(bad) == null, "write outside both axes");
        firstWrite(bad).putLong("p", new BlockPos(-90, -17, -64).asLong());
        FrontJournal wrongAxis = FrontJournal.load(bad);
        check(wrongAxis != null && !wrongAxis.belongs(edge), "accepted wrong strip axis");
        bad.getList("tail", Tag.TAG_COMPOUND).add(firstWrite(good).copy());
        check(FrontJournal.load(bad) == null, "mixed axes in one tail");

        CompoundTag full = good.copy();
        ListTag tail = full.getList("tail", Tag.TAG_COMPOUND);
        for (int i = 1; i <= 2048; i++) {
            CompoundTag write = firstWrite(good).copy();
            write.putLong("p", pos.offset(i / 32 % 16, i / 512, i % 32).asLong());
            tail.add(write);
            if (tail.size() == 2048) check(FrontJournal.load(full) != null, "rejected 2048 writes");
        }
        check(FrontJournal.load(full) == null, "accepted 2049 writes");

        for (String key : List.of("before", "after")) {
            bad = good.copy();
            firstWrite(bad).putString(key, "minecraft:air");
            check(FrontJournal.load(bad) == null, "coerced state " + key);
            for (String name : List.of("front61:missing_block", "invalid name")) {
                bad = good.copy();
                firstWrite(bad).getCompound(key).putString("Name", name);
                check(FrontJournal.load(bad) == null, "silently replaced unknown " + key + " with air");
            }
            bad = good.copy();
            CompoundTag properties = new CompoundTag();
            properties.putString("bogus", "true");
            firstWrite(bad).getCompound(key).put("Properties", properties);
            check(FrontJournal.load(bad) == null, "silently discarded properties of " + key);
            for (var unsafe : List.of(Blocks.CHEST, Blocks.WATER)) {
                firstWrite(bad).put(key, NbtUtils.writeBlockState(unsafe.defaultBlockState()));
                check(FrontJournal.load(bad) == null, "unsafe " + key);
            }
        }
    }

    private static void sites(CampaignSavedData d, CampaignCityData cd) throws Exception {
        CampaignSiegeData sd = CampaignSiegeData.load(oldFile());
        FrontEdge edge = edges(sd, cd, d).get(0);
        sd = reload(sd, 168 * H);
        Map<Long,Long> masks = field(sd,"done");
        int n = 0;
        int start=Math.floorDiv(edge.lo(),32), end=Math.floorDiv(edge.hi(),32);
        for(int side:new int[]{-1,1}) {
            check(FrontPlan.strip(edge,start-1,side,4).isEmpty() && FrontPlan.strip(edge,end,side,4).isEmpty(),
                    "shelter outside the selected site");
        }
        for (int index = start; index < end; index++) for (int side : new int[]{-1, 1}) {
            FrontStrip strip = new FrontStrip(edge,index,side,4);
            FrontPiece piece = FrontPlan.strip(edge,index,side,4).stream().filter(p -> p.post()!=null).findFirst().orElseThrow();
            FrontJournal job = new FrontJournal(strip.id,index,side,16);
            for (var b : piece.blocks()) {
                if (b.state().equals("air")) continue;
                var state = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(),"minecraft:" + b.state(),false).blockState();
                job.writes.add(new CampaignVillageWrite(new BlockPos(b.x(),70+b.dy(),b.z()),Blocks.AIR.defaultBlockState(),state,false));
            }
            job.site = FrontSite.plan(strip,piece,70,job.writes);
            check(job.site != null,"post missing");
            job.cursor = job.writes.size()-1;
            var resume = FrontJournal.load(compressed(job.save()));
            check(resume != null && resume.site != null && resume.site.save().equals(job.site.save()), "post lost on resume");
            FrontSite site = resume.site;
            boolean enemy = side != edge.home();
            check(site.hostile(edge,4)==enemy && !site.hostile(edge,2), "wrong owner or age");
            check(site.hostile(edge,3)==(enemy && site.role==FrontRole.LIGHT),"stone active too early");
            FrontEdge redrawn = new FrontEdge(edge.held(),edge.other(),edge.ax(),edge.az(),edge.bx(),edge.bz(),edge.home(),edge.seed()+1);
            check(!site.hostile(redrawn,4), "old map active");
            masks.put(site.id, 1L<<16);
            sd.fronts.sites.add(site);
            sd.fronts.sites.add(site);
            n++;
            var world = new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            for (var w:job.writes) world.put(w.pos(),w.placed());
            sd.fronts.sites.blast(List.of(site.top(),site.top(),site.top().above(100)));
            sd.fronts.sites.blast(List.of(site.top()));
            check(sd.fronts.sites.inspect(site,world::get,sd) && site.damage()==0,"pre-event or duplicate counted as damage");
            for(int i=2;i<2+site.points.length/3;i++)world.put(site.points[i],Blocks.AIR.defaultBlockState());
            check(!sd.fronts.sites.inspect(site,world::get,sd) && site.destroyed() && !site.hostile(edge,4), "ruins still active");
            CompoundTag bad = site.save();
            bad.putLong("lost", -1L);
            check(FrontSite.load(bad)==null, "bad damage mask accepted");
            bad = site.save();
            bad.getList("palette",Tag.TAG_STRING).set(0,StringTag.valueOf("minecraft:chest"));
            check(FrontSite.load(bad)==null,"unexpected block entity");
            bad = site.save();
            long[] pos = bad.getLongArray("pos").clone();
            pos[3] = site.top().offset(16,0,0).asLong();
            bad.putLongArray("pos",pos);
            check(FrontSite.load(bad)==null,"unrelated sample");
        }
        sd = reload(sd,168 * H);
        ListTag list = ledger(sd).getList("sites",Tag.TAG_COMPOUND);
        check(n==12 && list.size()==n, "lost site or duplicate");
        for(Tag t:list) check(FrontSite.load((CompoundTag)t).destroyed(),"ruins reactivated");
        CompoundTag file = sd.save(new CompoundTag());
        file.getCompound("fronts").remove("strips");
        check(!ledger(CampaignSiegeData.load(file)).contains("sites"),"unknown strip activated");
    }

    private static void neighbourUpdates() {
        BlockPos pos = new BlockPos(1, 73, 1);
        var air = Blocks.AIR.defaultBlockState();
        var soil = Blocks.DIRT.defaultBlockState();
        for (var plant : List.of(Blocks.TALL_GRASS, Blocks.LARGE_FERN)) {
            var upper = plant.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
            var lower = upper.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
            var clear = new CampaignVillageWrite(pos, upper, air, false);
            check(FrontJournal.cleared(clear, air), "redundant upper-half clearance");
            check(!FrontJournal.cleared(clear, soil), "ignored replacement above lower half");
            check(!FrontJournal.cleared(new CampaignVillageWrite(pos, lower, air, false), air), "ignored missing lower half");
            check(!FrontJournal.cleared(new CampaignVillageWrite(pos, upper, soil, false), air), "ignored changed target");
        }
        check(!FrontJournal.cleared(new CampaignVillageWrite(pos, soil, air, false), air), "ignored excavation");
        check(FrontJournal.cleared(new CampaignVillageWrite(pos, Blocks.SNOW.defaultBlockState(), air, false), air),
                "redundant snow clearance");
        for (var block : List.of(Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM)) {
            var bare = block.defaultBlockState();
            var covered = bare.setValue(SnowyDirtBlock.SNOWY, true);
            check(FrontJournal.matches(covered, bare) && FrontJournal.matches(covered, covered), "snow update");
            check(!FrontJournal.matches(bare, covered) && !FrontJournal.matches(covered, soil), "unexpected soil change");
        }
    }

    private static void attrition(CampaignSavedData d,CampaignCityData cd)throws Exception {
        var sd=CampaignSiegeData.load(oldFile());
        edges(sd,cd,d);
        sd=reload(sd,2*H);
        var e=edges(sd,cd,d).get(0);
        long base=sd.fronts.interval(B,false,6000);
        check(base>900 && base<1500,"uncontested trench factor");
        check(sd.fronts.interval(C,false,6000)==6000,"unrelated city");
        var t=sd.save(new CompoundTag());
        var f=t.getCompound("fronts");
        CompoundTag record=new CompoundTag();record.putLong("line",e.seed());
        long[] kills=new long[24];java.util.Arrays.fill(kills,2*H-1);
        record.putLongArray("kills",kills);
        ListTag hits=new ListTag();hits.add(record);f.put("pressure",hits);
        CompoundTag reserve=new CompoundTag();reserve.putLong("section",123);
        reserve.putLong("loss",1L<<49);reserve.putLong("next",2*H+200);
        ListTag rosters=new ListTag();rosters.add(reserve);f.put("rosters",rosters);
        sd=CampaignSiegeData.load(compressed(t));edges(sd,cd,d);
        check(sd.fronts.interval(B,false,6000)>base && sd.fronts.interval(B,true,6000)<4000,"two-sided effect");
        check(sd.fronts.interval(B,false,900)>300,"joint wave effect");
        check(ledger(sd).getList("rosters",Tag.TAG_COMPOUND).getCompound(0).getLong("loss")==1L<<49,"upper roster bit");
        sd=reload(sd,3*H);edges(sd,cd,d);
        check(sd.fronts.interval(B,false,6000)<1500,"kill expiry");
    }

    private static void armored() throws Exception {
        var file=new CompoundTag();var f=new CompoundTag();
        f.putLong("active",1700);file.put("fronts",f);
        var row=new FrontTanks();
        row.plan.destroyed(0,1200);row.plan.destroyed(2,1699);
        var t=row.save(-23);
        var v=new FrontTank(java.util.UUID.randomUUID(),false,java.util.UUID.randomUUID(),"team");
        v.id=43;v.fielded=true;
        t.getList("hulls",Tag.TAG_COMPOUND).add(v.save(1));
        var rows=new ListTag();rows.add(t);f.put("armor",rows);
        var sd=CampaignSiegeData.load(compressed(file));
        for(int i=0;i<3;i++){
            sd=reload(sd,1750+i);
            var saved=ledger(sd).getList("armor",Tag.TAG_COMPOUND);
            check(saved.size()==1 && saved.getCompound(0).equals(t),"front armor changed on re-entry");
            var restored=FrontTanks.load(saved.getCompound(0),1750+i);
            check(!restored.plan.ready(0,7199) && restored.plan.ready(0,7200)
                    && restored.plan.ready(1,1700) && !restored.plan.ready(2,7698)
                    && restored.plan.ready(2,7699),"front armor clocks coupled or reset");
        }
        var idle=new FrontTanks();idle.plan.destroyed(1,200);
        check(idle.maintain(null,6199) && !idle.maintain(null,6200),"unobserved seat expiry");
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // The standalone Forge harness has no registry-freeze event to cache fluid shapes.
        for(var block:net.minecraft.core.registries.BuiltInRegistries.BLOCK)
            for(var state:block.getStateDefinition().getPossibleStates())state.initCache();
        CampaignSavedData world = world();
        armored();
        attrition(world,towns());
        dates(world, towns());
        adjacency(world, towns());
        progression(world, towns());
        bands(world, towns());
        jobs(world, towns());
        journalGuards(world, towns());
        neighbourUpdates();
        sites(world,towns());
        System.out.println("LedgerCheck passed " + checks + " checks, " + roundTrips + " compressed NBT round trips");
    }
}
