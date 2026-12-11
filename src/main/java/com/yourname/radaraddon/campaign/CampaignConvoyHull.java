package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** Bounded truck-only structural damage image, relative to the original ground core.
 * Never snapshots arbitrary ships, never forces chunk loads. TAOV remains the owner of its manager/glue/attachments.
 * 12x6x6 truck cells; absent wheels/core/body remain absent on the next TAOV representation.
 */
public final class CampaignConvoyHull {
    private CampaignConvoyHull(){}
    public static boolean movable(CompoundTag snapshot){
        if(snapshot.isEmpty())return true;
        ListTag cells=snapshot.getList("cells",10);if(cells.size()!=432)return false;
        boolean core=false;int tires=0;
        for(Tag tag:cells){String name=((CompoundTag)tag).getString("Name");core|=name.equals("radaraddon:ground_ai_core");if(name.contains("tire")||name.contains("tyre"))tires++;}
        return core&&tires>=4;
    }
    public static CompoundTag capture(ServerLevel level,Object ship,BlockPos core){
        ServerLevel yard=(ServerLevel)VsPhysics.shipLevel(level,ship);if(yard==null)return null;
        ListTag cells=new ListTag();
        for(int x=-8;x<=3;x++)for(int y=-1;y<=4;y++)for(int z=-2;z<=3;z++){
            BlockPos p=core.offset(x,y,z);if(yard.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null)return null;
            cells.add(NbtUtils.writeBlockState(yard.getBlockState(p)));
        }
        CompoundTag t=new CompoundTag();t.putInt("schema",1);t.put("cells",cells);return t;
    }
    public static boolean restore(ServerLevel level,Object ship,BlockPos core,CompoundTag snapshot){
        if(snapshot.isEmpty())return true;
        ListTag cells=snapshot.getList("cells",10);if(snapshot.getInt("schema")!=1||cells.size()!=432)return false;
        ServerLevel yard=(ServerLevel)VsPhysics.shipLevel(level,ship);if(yard==null)return false;
        for(int x=-8;x<=3;x++)for(int z=-2;z<=3;z++)if(yard.getChunkSource().getChunkNow((core.getX()+x)>>4,(core.getZ()+z)>>4)==null)return false;
        int i=0;
        for(int x=-8;x<=3;x++)for(int y=-1;y<=4;y++)for(int z=-2;z<=3;z++){
            BlockPos p=core.offset(x,y,z);
            var state=NbtUtils.readBlockState(yard.holderLookup(net.minecraft.core.registries.Registries.BLOCK),cells.getCompound(i++));
            if(yard.getBlockState(p)!=state)yard.setBlock(p,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS);
        }
        return true;
    }
}
