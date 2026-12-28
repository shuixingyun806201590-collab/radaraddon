package com.yourname.radaraddon.farshell;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Incremental snapshot of existing shipyard sections. Never pass chunks or a level to the mesher. */
final class ShellScan {
    final Map<BlockPos,BlockState> cells=new HashMap<>();
    private final long[] chunks;
    private final int top,bottom;
    private int index,y;
    ShellScan(Object ship,AABB b,ServerLevel yard){
        bottom=y=Math.max((int)Math.floor(b.minY),yard.getMinBuildHeight());
        top=Math.min((int)Math.floor(b.maxY),yard.getMaxBuildHeight()-1);
        chunks=VsPhysics.activeChunks(ship);
    }
    int step(ServerLevel yard){
        int budget=64;
        while(index<chunks.length&&budget>0){
            long key=chunks[index];
            int cx=ChunkPos.getX(key),cz=ChunkPos.getZ(key);
            var chunk=yard.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)return -1;
            while(y<=top&&budget-->0){
                var section=chunk.getSection(yard.getSectionIndex(y));
                if(section.hasOnlyAir()){y=(y|15)+1;continue;}
                for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                    BlockState state=section.getBlockState(x,y&15,z);
                    if(state.isAir())continue;
                    cells.put(new BlockPos((cx<<4)+x,y,(cz<<4)+z),state);
                    if(cells.size()>ShellMesh.MAX_CELLS)return -1;
                }
                y++;
            }
            if(y>top){index++;y=bottom;}
        }
        return index>=chunks.length?1:0;
    }
}
