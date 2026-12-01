package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Loaded ship cells without block entities. Section palettes skip unrelated hull blocks without acquiring chunks. */
public final class CrewShipBlocks {
    private CrewShipBlocks() {}
    public static void forEach(ServerLevel level,Object ship,Predicate<BlockState> filter,BiConsumer<BlockPos,BlockState> visit) {
        if(!VsPhysics.isLiveLevel(level) || ship==null) return;
        var b=VsPhysics.localBounds(ship);if(b==null || !Double.isFinite(b.minX) || !Double.isFinite(b.maxX)
            || !Double.isFinite(b.minY) || !Double.isFinite(b.maxY) || !Double.isFinite(b.minZ) || !Double.isFinite(b.maxZ)) return;
        int x0=(int)Math.floor(b.minX),x1=(int)Math.floor(b.maxX),z0=(int)Math.floor(b.minZ),z1=(int)Math.floor(b.maxZ);
        int y0=Math.max(level.getMinBuildHeight(),(int)Math.floor(b.minY)),y1=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(b.maxY));
        Predicate<BlockState> wanted=state->!state.hasBlockEntity() && filter.test(state);
        for(int cx=x0>>4;cx<=x1>>4;cx++) for(int cz=z0>>4;cz<=z1>>4;cz++) {
            LevelChunk chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null) continue;
            for(int index=0;index<chunk.getSectionsCount();index++) {
                int baseY=level.getSectionYFromSectionIndex(index)<<4;
                if(baseY>y1 || baseY+15<y0) continue;
                var section=chunk.getSection(index);
                if(section.hasOnlyAir() || !section.maybeHas(wanted)) continue;
                for(int y=Math.max(y0,baseY);y<=Math.min(y1,baseY+15);y++)
                    for(int x=Math.max(x0,cx<<4);x<=Math.min(x1,(cx<<4)+15);x++)
                        for(int z=Math.max(z0,cz<<4);z<=Math.min(z1,(cz<<4)+15);z++) {
                            var state=section.getBlockState(x&15,y&15,z&15);if(!wanted.test(state)) continue;
                            var pos=new BlockPos(x,y,z);var at=VsPhysics.shipAt(level,pos);
                            if(at!=null && VsPhysics.shipId(at)==VsPhysics.shipId(ship)) visit.accept(pos,state);
                        }
            }
        }
    }
}
