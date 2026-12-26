package com.yourname.radaraddon.campaign;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public final class RoofCheck {
    private static ServerLevel level;
    private static CampaignCityData cities;
    private static void tick(long now) { CampaignCityRoofFix.tick(level,cities,now); }
    private static void reset() {
        CampaignCityRoofFix.clear();
        level = new ServerLevel();
        cities = new CampaignCityData();
        CampaignCityBuild.mem = null;
        CampaignCityBuild.tasks.clear();
        CampaignFileWriter.reads = 0;
        Block.visits = 0;
    }

    private static List<Long> footprint() {
        for (int i=0;i<93;i++) cities.doneChunks[0].add(ChunkPos.asLong(-100-i,i+17));
        return new ArrayList<>(cities.doneChunks[0]); // actual HashSet order
    }

    private static void coverage() {
        reset();
        var keys = footprint();
        level.loaded = false;
        tick(1); assert level.probes==32;
        tick(2); assert level.probes==64;
        tick(3); assert level.probes==93;
        tick(4); tick(6003);
        assert level.probes==93 && CampaignCityBuild.tasks.isEmpty() && CampaignFileWriter.reads==0;
        level.allowed = keys.get(79);
        tick(6004); tick(6005);
        assert level.probes==157 && CampaignCityBuild.tasks.isEmpty();
        tick(6006);
        assert level.probes==173 && CampaignCityBuild.tasks.size()==1;
        tick(6007);
        assert CampaignCityBuild.mem==null && CampaignFileWriter.reads==0;
        CampaignCityBuild.tasks.remove().run();
        tick(6008);
        assert CampaignFileWriter.reads==1 && CampaignCityBuild.mem.loaded;
        assert CampaignCityRoofFix.usesJournal(CampaignCityBuild.mem);
        tick(6009);
        assert !CampaignCityRoofFix.usesJournal(CampaignCityBuild.mem);
        System.out.println("PASS unloaded 93 chunks, probes 32/32/29, retry hit 80, one queued read");
    }

    private static CampaignRoadJournal rows(int count) {
        reset();
        var j = CampaignCityBuild.mem = new CampaignRoadJournal(100);
        for (int i=0;i<count;i++) j.note(new BlockPos(i,0,0),
                Blocks.DIRT.defaultBlockState(),Blocks.GRAVEL.defaultBlockState());
        tick(1); // legacy town, no coverage
        assert CampaignCityRoofFix.usesJournal(j) && CampaignCityBuild.tasks.isEmpty();
        return j;
    }

    private static void slices() {
        var j = rows(8207);
        tick(2);
        assert Block.visits==4096 && CampaignCityRoofFix.usesJournal(j);
        var cursor = j.placed.long2IntEntrySet().fastIterator();
        j.save(level.getServer()); // freezes shared pages
        j.placed.put(0L,Block.getId(Blocks.OAK_LOG.defaultBlockState()));
        assert cursor.valid() && cursor.next().getIntValue()==Block.getId(Blocks.OAK_LOG.defaultBlockState());
        assert j.prior.get(0L)==Block.getId(Blocks.DIRT.defaultBlockState());
        tick(3);
        assert Block.visits==8192 && CampaignCityRoofFix.usesJournal(j);
        tick(4);
        assert Block.visits==8207 && !CampaignCityRoofFix.usesJournal(j);
        var saved = new CampaignRoadJournal(100);
        saved.load(level);
        assert saved.placed.get(0L)==Block.getId(Blocks.GRAVEL.defaultBlockState());
        tick(5); tick(6005);
        assert !CampaignCityRoofFix.usesJournal(j); // clean until clear
        CampaignCityRoofFix.clear(); tick(1);
        assert CampaignCityRoofFix.usesJournal(j);
        CampaignCityRoofFix.clear();
        assert !CampaignCityRoofFix.usesJournal(j);
        System.out.println("PASS entries 4096/4096/15, replace after snapshot, clean reset");
    }

    private static void movingRows() {
        var j = rows(4100);
        tick(2);
        var cursor = j.placed.long2IntEntrySet().fastIterator();
        var origin = new BlockPos(0,0,0);
        level.world.put(origin,Blocks.GRAVEL.defaultBlockState());
        assert j.restore(level,0L);
        j.note(origin,Blocks.DIRT.defaultBlockState(),Blocks.OAK_LOG.defaultBlockState());
        assert !cursor.valid() && j.size()==4100;
        Block.visits = 0;
        tick(3);
        assert Block.visits==0 && !CampaignCityRoofFix.usesJournal(j);
        tick(4); tick(6004); tick(6005); tick(6006);
        assert Block.visits==4100 && !CampaignCityRoofFix.usesJournal(j);
        assert j.placed.get(0L)==Block.getId(Blocks.OAK_LOG.defaultBlockState());
        System.out.println("PASS same-size delete/reinsert invalidates, retry visits all 4100");
    }

    private static void clearAndChange() {
        reset();
        footprint(); level.loaded=false; tick(1);
        cities.doneChunks[0].clear();
        cities.doneChunks[0].add(12L);
        tick(2);
        assert level.probes==32 && CampaignCityBuild.tasks.isEmpty();
        CampaignCityRoofFix.clear();
        footprint(); tick(1);
        assert level.probes==64;
        CampaignCityRoofFix.clear();
        cities.doneChunks[0].clear(); tick(1);
        assert CampaignCityBuild.tasks.size()==1;
        CampaignCityRoofFix.clear();
        CampaignCityBuild.tasks.remove().run();
        assert CampaignFileWriter.reads==0 && CampaignCityBuild.mem==null;
        tick(1);
        assert CampaignCityBuild.tasks.size()==1;
        System.out.println("PASS footprint mutation, clear during scan and pending read");
    }

    private static void realStair() {
        var j = rows(0);
        CampaignCityRoofFix.clear();
        var p = new BlockPos(-2,80,-3);
        var above = new BlockPos(-2,81,-2);
        var stair = new StairBlock().defaultBlockState();
        for (var cell : List.of(p,above)) {
            level.world.put(cell,stair);
            j.note(cell,Blocks.AIR.defaultBlockState(),stair);
        }
        j.dirty=false;
        tick(1); tick(2);
        assert level.writes==1 && j.dirty;
        assert level.world.get(p).getValue(StairBlock.FACING)==Direction.SOUTH;
        assert Block.stateById(j.placed.get(p.asLong())).equals(level.world.get(p));
        assert !CampaignCityRoofFix.usesJournal(j);
        System.out.println("PASS production roof rule updates one stair and its journal");
    }

    public static void main(String[] args) {
        if (!RoofCheck.class.desiredAssertionStatus()) throw new IllegalStateException("requires -ea");
        MinecraftServer.root=Path.of(args[0]);
        coverage(); slices(); movingRows(); clearAndChange(); realStair();
    }
}

final class CampaignCityData {
    static final int SLOTS=1, BUILT=2;
    final int[] state={BUILT};
    @SuppressWarnings("unchecked") final Set<Long>[] doneChunks=new Set[]{new HashSet<Long>()};
}
final class CampaignCityBuild {
    static final Queue<Runnable> tasks=new ArrayDeque<>();
    static CampaignRoadJournal mem;
    static boolean undoing(int slot) { return false; }
    static CampaignRoadJournal journalIfLoaded(int slot) { return mem; }
    static CampaignRoadJournal adopt(int slot, CampaignRoadJournal j) { return mem=j; }
    static Executor pool() { return tasks::add; }
}
final class CampaignCityWork { static final int FLAGS=2; }
final class CampaignFarPreparation {
    static void changed(ServerLevel l,int x,int z) {}
    static boolean setBlock(ServerLevel l,BlockPos p,BlockState s,int flags) { return l.setBlock(p,s,flags); }
}
final class CampaignJournalPacer implements java.util.function.IntConsumer { public void accept(int n) {} }
final class CampaignFileWriter {
    static int reads;
    static boolean flush(Path p) { reads++; return true; }
    static boolean busy() { return false; }
    interface Write { void run(OutputStream stream) throws IOException; }
    static void delete(Path p,Consumer<Throwable> fail) { throw new AssertionError(); }
    static void write(Path p,Write w,Consumer<Throwable> fail) {
        try {
            Files.createDirectories(p.getParent());
            try (var out=Files.newOutputStream(p)) { w.run(out); }
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
}
