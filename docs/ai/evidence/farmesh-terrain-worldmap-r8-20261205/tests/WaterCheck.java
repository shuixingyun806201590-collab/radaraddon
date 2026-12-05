package com.yourname.radaraddon.client.worldmap;

import java.util.Arrays;
import java.util.Random;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.chunk.LevelChunk;

public final class WaterCheck {
    public static void main(String[] args) {
        Level level=new Level();
        LevelChunk chunk=new LevelChunk();
        WorldMapTile reference=new WorldMapTile(), proposed=new WorldMapTile();
        Random random=new Random(93714221L);
        long refReads=0,candidateReads=0,refColors=0,candidateColors=0;
        int deep=0, cases=180000;
        for(int i=0;i<cases;i++){
            level.seed=random.nextInt(); level.min=random.nextInt(200)-128;
            chunk.surface=level.min+random.nextInt(80); chunk.floor=1+random.nextInt(36);
            chunk.cap=random.nextInt(22); chunk.state=random.nextInt(5)<3?0:1+random.nextInt(2);
            chunk.extraSolid=i%4==0;chunk.alwaysMaybe=i%11==0;
            chunk.mixAir=random.nextInt(6); chunk.clampHeight=random.nextInt(2);
            chunk.floorColor=(i%6==0?0:random.nextInt(0x1000000));
            int start=random.nextInt(256);
            chunk.reads=level.colorCalls=chunk.paletteChecks=0;level.colorTrace=17;
            if(BaselineSampler.sampleRange(level,chunk,reference,start,1,Long.MAX_VALUE)!=start+1)throw new AssertionError();
            int oldReads=chunk.reads, oldColors=level.colorCalls;long oldTrace=level.colorTrace;
            chunk.reads=level.colorCalls=chunk.paletteChecks=0;level.colorTrace=17;
            if(WorldMapSampler.sampleRange(level,chunk,proposed,start,1,Long.MAX_VALUE)!=start+1)throw new AssertionError();
            int p=reference.lastIndex;
            if(proposed.lastIndex!=p || reference.argb[p]!=proposed.argb[p] || reference.height[p]!=proposed.height[p]
                    || chunk.reads>oldReads || level.colorCalls!=oldColors || level.colorTrace!=oldTrace)throw new AssertionError("case="+i);
            if(chunk.reads<oldReads)deep++;
            refReads+=oldReads; candidateReads+=chunk.reads;refColors+=oldColors;candidateColors+=level.colorCalls;
        }
        System.out.printf("varyingColumns=%d valueMismatches=0 colorCallSequenceMismatches=0 reducedReadColumns=%d reads=%d/%d appearance=%d/%d%n",
                cases,deep,refReads,candidateReads,refColors,candidateColors);
        chunk.extraSolid=chunk.alwaysMaybe=false;chunk.cap=chunk.state=chunk.clampHeight=0;chunk.mixAir=4;chunk.surface=63;level.min=-64;chunk.floorColor=0xa45132;
        for(int depth:new int[]{1,2,3,4,8,11,12,24,100}){
            chunk.floor=depth; chunk.reads=level.colorCalls=chunk.paletteChecks=0;level.colorTrace=17;
            BaselineSampler.sampleChunk(level,chunk,reference); int oldReads=chunk.reads,oldColors=level.colorCalls;long oldTrace=level.colorTrace;
            chunk.reads=level.colorCalls=chunk.paletteChecks=0;level.colorTrace=17;
            WorldMapSampler.sampleChunk(level,chunk,proposed);
            if(!Arrays.equals(reference.argb,proposed.argb)||!Arrays.equals(reference.height,proposed.height)
                    ||oldColors!=level.colorCalls||oldTrace!=level.colorTrace||reference.filled!=proposed.filled || proposed.filled!=17)throw new AssertionError("wholeChunk depth="+depth);
            System.out.printf("chunk floor=%d blockReads=%d/%d appearance=%d/%d paletteChecks=%d fullTileEqual=true%n",
                    depth,oldReads,chunk.reads,oldColors,level.colorCalls,chunk.paletteChecks);
        }
        chunk.floor=100;chunk.reads=chunk.paletteChecks=level.colorCalls=0;
        BaselineSampler.sampleRange(level,chunk,reference,0,64,Long.MAX_VALUE);
        int oldBatchReads=chunk.reads;
        chunk.reads=0;
        WorldMapSampler.sampleRange(level,chunk,proposed,0,64,Long.MAX_VALUE);
        if(chunk.reads!=320 || oldBatchReads!=1664 || chunk.paletteChecks!=2)throw new AssertionError("typical batch");
        System.out.printf("normal64ColumnBatch reads=%d/%d paletteChecks=%d%n",oldBatchReads,chunk.reads,chunk.paletteChecks);
        // An edit between two client ticks introduces a shallow floor into the formerly uniform water section.
        chunk.floor=7;chunk.reads=chunk.paletteChecks=level.colorCalls=0;level.colorTrace=17;
        BaselineSampler.sampleRange(level,chunk,reference,64,64,Long.MAX_VALUE);
        long editsTrace=level.colorTrace;
        level.colorCalls=0;level.colorTrace=17;
        WorldMapSampler.sampleRange(level,chunk,proposed,64,64,Long.MAX_VALUE);
        if(level.colorCalls!=64||level.colorTrace!=editsTrace||chunk.paletteChecks!=1
                ||!Arrays.equals(reference.argb,proposed.argb)||!Arrays.equals(reference.height,proposed.height))
            throw new AssertionError("newly introduced floor");
        System.out.println("newFloorBetweenBatches=pass");
        // A data pack tags the empty fluid as water. Solid floors still require their original colour call.
        FluidState.tagEmptyAsWater=true;
        chunk.floor=11;level.colorCalls=0;level.colorTrace=17;
        BaselineSampler.sampleRange(level,chunk,reference,128,64,Long.MAX_VALUE);
        long oddTag=level.colorTrace;
        level.colorCalls=0;level.colorTrace=17;
        WorldMapSampler.sampleRange(level,chunk,proposed,128,64,Long.MAX_VALUE);
        if(oddTag!=level.colorTrace||level.colorCalls!=64||!Arrays.equals(reference.argb,proposed.argb))
            throw new AssertionError("empty fluid water-tag contamination");
        FluidState.tagEmptyAsWater=false;
        System.out.println("emptyFluidTaggedWater=pass");
        int prior=proposed.count;
        if(WorldMapSampler.sampleRange(level,chunk,proposed,137,64,0)!=137 || proposed.count!=prior)throw new AssertionError("deadline");
        if(WorldMapSampler.sampleRange(level,chunk,proposed,250,64,Long.MAX_VALUE)!=256 || proposed.count-prior!=6)
            throw new AssertionError("tail range");
        System.out.println("expiredDeadlineAndRangeResume=pass");
    }
}
