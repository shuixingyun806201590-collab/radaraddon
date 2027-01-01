package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityBlocks;
import com.yourname.radaraddon.campaign.city.CityStation;
import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailGeom;
import com.yourname.radaraddon.campaign.rail.TrunkRailPlanner;
import com.yourname.radaraddon.worldgen.continent.RoadWarmupFixture;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

public class CampaignTrunkRailsTest {
    @BeforeClass public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for(var block:new net.minecraft.world.level.block.Block[]{Blocks.AIR,Blocks.CHEST,Blocks.STONE,
                Blocks.GRAVEL,Blocks.POLISHED_DEEPSLATE,Blocks.POLISHED_ANDESITE,Blocks.WATER})
            block.defaultBlockState().initCache();
    }

    @Test public void frozenBallastIsIndexedAtTrackHeightAndCompletedColumnsAreNeverReplayed() {
        var plan=TrunkRailPlanner.plan(RoadWarmupFixture.network());
        assertTrue(plan.log.toString(),plan.reached);
        assertEquals(65,plan.track.size());
        var index=new TrunkRailIndex(plan);
        assertEquals(5,index.chunks.size());
        var part=index.chunks.get(ChunkPos.asLong(-4,-4));
        assertEquals(16,part.tracks.size());
        for(int[] t:part.tracks){
            assertEquals(-56,t[0]);
            assertEquals(75,t[1]);
            assertEquals(-4,t[2]>>4);
            assertEquals(0,t[4]);
            assertEquals(2,t[5]);
        }
        part.resume(6);
        part.resume(2);
        assertEquals(6,part.cursor);
        part.resume(-1);
        assertEquals(part.tracks.size(),part.cursor);
        part.placed=true;
        assertTrue(part.finished());
        assertEquals(0,part.partners.length);
    }

    private static void slope(RailBuild plan,int x,int z,int end) {
        plan.track.add(new int[]{x,72,z,0,1,1});
        plan.track.add(new int[]{end,73,z,0,1,1});
        plan.curves.add(new double[]{x,72,z,end,73,z, x+1,72,z+.5, end,73,z+.5, 1,0,-1,0,1});
    }

    @Test public void intermediateGradeClearsTheRoundingStepWithoutUnderminingEitherEnd() {
        var plan=new RailBuild();
        slope(plan,-2,0,18);
        var idx=new TrunkRailIndex(plan,RoadWarmupFixture.ramp());
        var middle=idx.chunks.get(ChunkPos.asLong(0,0));
        assertTrue(middle.tracks.isEmpty());
        for(int x=8;x<16;x++) for(int z=-1;z<=1;z++)
            assertTrue(idx.chunks.get(ChunkPos.asLong(0,z>>4)).cuts.contains(new BlockPos(x,72,z)));
        assertFalse(middle.cuts.contains(new BlockPos(7,71,0)));
        var end=idx.chunks.get(ChunkPos.asLong(1,0));
        assertFalse(end.cuts.contains(new BlockPos(18,72,0)));
        end.resume(-1);
        assertEquals(1,end.cursor); // previous completed rail marker
        assertTrue(end.columns()>end.cursor);
        end.resume(end.columns());
        assertEquals(end.columns(),end.cursor);
    }

    @Test public void curveWaitsForMiddleChunksAndTheirLightUpdates() {
        var plan=new RailBuild();
        slope(plan,-2,0,18);
        var index=new TrunkRailIndex(plan,RoadWarmupFixture.ramp());
        var link=index.chunks.get(ChunkPos.asLong(-1,0)).curves.get(0);
        boolean middle=false;
        for(int i=0;i<6;i++) {
            long key=link.pendingBed(index,50);
            if(key==Long.MIN_VALUE) break;
            middle|=key==ChunkPos.asLong(0,0);
            var part=index.chunks.get(key);
            assertTrue(part.cleared<part.cuts.size());
            part.cleared=part.cuts.size();
            part.litAt=52;
        }
        assertTrue(middle);
        assertEquals(Long.MIN_VALUE,link.pendingBed(index,50));
        assertEquals(52,link.retry);
        assertFalse(link.done);
    }

    @Test public void everyHalfBlockOfBothGradeDirectionsClearsTheRecessedBed() {
        int slabs=0,deep=0,samples=0;
        var grades=new java.util.ArrayList<ContinentTrunkNet>();
        for(int h=0;h<8;h++) for(int dy:new int[]{-4,-2,-1,1,2,4})
            grades.add(RoadWarmupFixture.grade(h,dy));
        grades.add(RoadWarmupFixture.crest());
        for(var net:grades) {
            var plan=TrunkRailPlanner.plan(net);
            assertTrue(plan.log.toString(),plan.reached);
            assertEquals(1,plan.ramps);
            var index=new TrunkRailIndex(plan,net);
            for(var c:plan.curves) {
                var path=RailGeom.sample(c[6],c[7],c[8],c[9],c[10],c[11],c[12],c[13],c[14],c[15],.5);
                for(var p:path) {
                    int x=(int)Math.floor(p[0]),z=(int)Math.floor(p[2]);
                    var line=net.nearest(x,z,6,true);
                    var pos=new BlockPos(x,line.height(x,z),z);
                    var part=index.chunks.get(ChunkPos.asLong(x>>4,z>>4));
                    double top=pos.getY()+1;
                    if(part!=null && part.cuts.contains(pos)) {
                        top--;
                        if(part.deep.contains(pos)) { top--; deep++; }
                        if(part.slabs.contains(pos)) { top+=.5; slabs++; }
                    }
                    assertTrue(pos+" bed="+top+" rail="+p[1],top<=p[1]+1e-6);
                    samples++;
                }
            }
        }
        assertTrue(samples>2500);
        assertTrue(slabs>0);
        assertTrue(deep>0);
    }

    @Test public void onlyAnUnoccupiedGravelLayerOnTheOriginalBrickBaseCanRecede() {
        var air=Blocks.AIR.defaultBlockState();
        var gravel=Blocks.GRAVEL.defaultBlockState();
        var bricks=Blocks.STONE_BRICKS.defaultBlockState();
        assertTrue(CampaignTrunkRails.raisedBallast(gravel,bricks,air));
        assertFalse(CampaignTrunkRails.raisedBallast(gravel,Blocks.STONE.defaultBlockState(),air));
        assertFalse(CampaignTrunkRails.raisedBallast(gravel,bricks,Blocks.CHEST.defaultBlockState()));
        assertFalse(CampaignTrunkRails.raisedBallast(Blocks.POLISHED_DEEPSLATE.defaultBlockState(),bricks,air));
    }

    @Test public void onlyCardinalGirderProbesNeedThePerpendicularNeighbour() {
        // Both corner probes on a crossing, including the two sides of zero.
        assertEquals(ChunkPos.asLong(-1,-2),CampaignTrunkRails.girderNeighbour(-1,-16,1));
        assertEquals(ChunkPos.asLong(0,-1),CampaignTrunkRails.girderNeighbour(-1,-16,2));
        assertEquals(ChunkPos.asLong(0,1),CampaignTrunkRails.girderNeighbour(0,15,1));
        assertEquals(ChunkPos.asLong(-1,0),CampaignTrunkRails.girderNeighbour(0,15,2));
        assertEquals(Long.MIN_VALUE,CampaignTrunkRails.girderNeighbour(0,7,1));
        assertEquals(Long.MIN_VALUE,CampaignTrunkRails.girderNeighbour(7,0,2));
        assertEquals(Long.MIN_VALUE,CampaignTrunkRails.girderNeighbour(0,0,4));
        assertEquals(Long.MIN_VALUE,CampaignTrunkRails.girderNeighbour(15,15,8));
    }

    @Test public void peerCompletionClearsThePendingSideLeaseWithoutReplayingEitherChunk() {
        var plan=new RailBuild();
        slope(plan,-6,-1,5);
        var index=new TrunkRailIndex(plan);
        var a=index.chunks.get(ChunkPos.asLong(-1,-1));
        var b=index.chunks.get(ChunkPos.asLong(0,-1));
        a.placed=b.placed=true;
        long neighbour=ChunkPos.asLong(-1,0);
        a.await(neighbour,a.curves.get(0));
        assertEquals(neighbour,a.support());
        assertFalse(a.ready());
        b.curves.get(0).done=true;
        assertEquals(Long.MIN_VALUE,a.support());
        assertTrue(a.ready());
        assertTrue(a.finished());
        assertTrue(b.finished());
    }

    @Test public void allCurvesAcrossOnePairShareTheSameProgressFromEitherSide() {
        var plan=new RailBuild();
        slope(plan,-12,-1,-2); // both ends are in the first chunk
        slope(plan,-6,-5,5);
        slope(plan,-6,-9,5);
        slope(plan,-2,-13,17);
        var idx=new TrunkRailIndex(plan);
        long left=ChunkPos.asLong(-1,-1),right=ChunkPos.asLong(0,-1),far=ChunkPos.asLong(1,-1);
        var a=idx.chunks.get(left);
        var b=idx.chunks.get(right);
        assertArrayEquals(new long[]{right,far},a.partners);
        assertArrayEquals(new long[]{left},b.partners);
        a.placed=b.placed=true;
        assertFalse(a.ready());
        a.curves.get(0).done=true;
        assertTrue(a.ready());
        assertFalse(a.linked(right));
        b.curves.get(0).done=true;
        assertFalse(a.linked(right));
        a.curves.get(2).done=true;
        assertTrue(a.linked(right));
        assertTrue(b.linked(left));
        assertFalse(a.finished());
        assertFalse(a.linked(far));
        // Only the far pair needs another lease. No chunk references are retained.
        idx.chunks.get(far).curves.get(0).done=true;
        assertTrue(a.finished());
        assertTrue(b.finished());
    }

    @Test public void bothMissingTrackModsLeaveTheExistingBlockAlone() {
        String props="[shape=cr_o,turn=true,waterlogged=false]";
        assertEquals("create:track"+props,CityBlocks.alternative(CityStation.TRACK_BLOCK+props));
        assertEquals("minecraft:air",CityBlocks.fallback(CityStation.TRACK_BLOCK+props));
        var missing=CampaignTrunkRails.track(3,true);
        assertTrue(missing.isAir());
        for(var block:new net.minecraft.world.level.block.Block[]{Blocks.AIR,Blocks.WATER,Blocks.STONE,Blocks.CHEST}){
            var old=block.defaultBlockState();
            assertSame(old,CampaignTrunkRails.replacement(old,missing));
            assertFalse(CampaignTrunkRails.ballast(old));
        }
        for(var block:new net.minecraft.world.level.block.Block[]{Blocks.GRAVEL,Blocks.POLISHED_DEEPSLATE,Blocks.POLISHED_ANDESITE})
            assertTrue(CampaignTrunkRails.ballast(block.defaultBlockState()));
    }

    @Test public void endpointConnectionsAreRelativeBidirectionalAndIdempotent() throws ReflectiveOperationException {
        // Exercise the existing station writer without registering fake track blocks.
        var connect=CampaignRailBlocks.class.getDeclaredMethod("connect",CompoundTag.class,BlockPos.class,
                BlockPos.class,double[].class,double[].class,double[].class,double[].class,boolean.class,String.class);
        connect.setAccessible(true);
        var a=new BlockPos(-6,72,-9);
        var b=new BlockPos(5,73,-9);
        var ta=new CompoundTag();
        var tb=new CompoundTag();
        double[] sa={-5,72,-8.5},sb={5,73,-8.5},ax={1,0,0},bx={-1,0,0};
        for(int i=0;i<2;i++){
            assertEquals(i==0,connect.invoke(null,ta,a,b,sa,sb,ax,bx,true,"railways:spruce"));
            assertEquals(i==0,connect.invoke(null,tb,b,a,sb,sa,bx,ax,false,"railways:spruce"));
        }
        for(var tag:new CompoundTag[]{ta,tb}){
            boolean primary=tag==ta;
            var links=tag.getList("Connections",Tag.TAG_COMPOUND);
            assertEquals(1,links.size());
            var link=links.getCompound(0);
            assertEquals(primary,link.getBoolean("Primary"));
            assertEquals("railways:spruce",link.getString("Material"));
            var ends=link.getList("Positions",Tag.TAG_COMPOUND);
            assertEquals(BlockPos.ZERO,NbtUtils.readBlockPos(ends.getCompound(0)));
            assertEquals(primary ? b.subtract(a) : a.subtract(b),NbtUtils.readBlockPos(ends.getCompound(1)));
            var axes=link.getList("Axes",Tag.TAG_COMPOUND);
            assertEquals(primary ? 1 : -1,axes.getCompound(0).getList("V",Tag.TAG_DOUBLE).getDouble(0),0);
        }
    }
}
