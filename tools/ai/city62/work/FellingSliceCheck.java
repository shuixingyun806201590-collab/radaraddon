package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

/** Run with the existing CityFellingCheck classpath and felling stubs. No server or world files. */
public final class FellingSliceCheck implements CampaignCityFellWorld {
    private static int assertions;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("assertion "+assertions);
        assertions++;
    }
    private final CampaignCityWork w = new CampaignCityWork();
    private final CampaignRoadJournal journal = new CampaignRoadJournal();
    private final CampaignCityFelling task;
    private final Set<Long> removed = new HashSet<>();
    private int reads, naturalChecks, steps, maxReads;
    private boolean tower, loaded = true;
    FellingSliceCheck(boolean tower) {
        this.tower=tower;
        w.ox=new int[]{0};w.oy=new int[]{64};w.oz=new int[]{0};
        w.byChunk.put(0L,new int[]{0,0});
        task=new CampaignCityFelling(w,0);
    }
    public boolean loaded(int x,int z) {return loaded;}
    public int top(int x,int z) {return tower ? 319 : 97;}
    public BlockState get(int x,int y,int z) {
        check(loaded);
        reads++;
        if (!removed.contains(BlockPos.asLong(x,y,z))) {
            if (tower && x==0 && z==0 && y>=64 && y<=319) return Blocks.BAMBOO.defaultBlockState();
            if (!tower && y>=66 && y<=97) return Blocks.OAK_LEAVES.defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }
    public boolean natural(int x,int y,int z) {
        // An unsupported canopy cell becomes protected between collection and the live write.
        return x!=1 || z!=1 || y!=80 || ++naturalChecks==1;
    }
    public void clear(int x,int y,int z) {
        check(loaded && removed.add(BlockPos.asLong(x,y,z)));
    }
    private int turn(int budget) {
        reads=0;
        int prior=removed.size();
        int n=task.step(this,w,journal,0,budget,Set.of());
        check(n<=Math.min(128,budget) && n==removed.size()-prior && removed.size()==journal.placed.size());
        check(reads<=4096);
        maxReads=Math.max(maxReads,reads);
        check(++steps<20000);
        return n;
    }
    private void run() {
        check(turn(0)==0);
        if (tower) {
            check(turn(1)==1);
            loaded=false;check(turn(1)==0);loaded=true;
            check(turn(2)==2);
        }
        while (!task.done()) turn(tower ? 3 : 512);
        if(tower) check(removed.size()==256);
        else {
            check(naturalChecks==2);
            check(!removed.contains(BlockPos.asLong(1,80,1)));
            check(removed.size()==28*28*32-1);
        }
        System.out.printf("%s steps=%d removed=%d maxReads=%d%n",tower?"tower":"canopy",steps,removed.size(),maxReads);
    }
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        new FellingSliceCheck(true).run();
        new FellingSliceCheck(false).run();
        System.out.println("Felling slice PASS checks="+assertions);
    }
}
