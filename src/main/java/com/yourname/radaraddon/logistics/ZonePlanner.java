package com.yourname.radaraddon.logistics;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** Bounded search in the core's coordinate space. Never generate a missing chunk. */
final class ZonePlanner {
    private ZonePlanner(){}
    static int mask(SupplyPost p){
        return (p.field||p.barracks!=null?15:0)|(p.airport!=null?16:0);
    }
    static BlockPos center(SupplyPost p,int slot){
        return p.field?p.core:slot==4?p.airport:p.barracks;
    }
    static SupplyZone find(BlockPos core,Direction facing,int slot,Predicate<SupplyZone> usable){
        int x=X[slot],z=Z[slot];
        for(int ring=0;ring<3;ring++){
            for(int side=0;side<4;side++,facing=facing.getClockWise()){
                BlockPos mid=core.relative(facing,3+Math.max(x,z)/2+ring*17);
                BlockPos a=mid.offset(-x/2,-1,-z/2);
                SupplyZone zone=SupplyZone.of(a,a.offset(x-1,Y[slot]-1,z-1));
                if(usable.test(zone))return zone;
            }
        }
        return null;
    }
    static boolean clear(SupplyBook book,SupplyPost p,int slot,SupplyZone z){
        for(var other:book.posts.values()){
            if(other.ship!=p.ship)continue;
            if(other.airport!=null&&z.has(other.airport)||other.barracks!=null&&z.has(other.barracks)
                    ||other.core!=null&&z.overlaps(SupplyZone.of(other.core,other.core.offset(1,1,1))))return false;
            for(int i=0;i<5;i++)if((p!=other||slot!=i)&&other.zone[i]!=null&&other.zone[i].overlaps(z))return false;
        }
        return true;
    }
    static boolean sameSpace(ServerLevel level,SupplyPost post,SupplyZone zone){
        var a=zone.min();var b=zone.max();
        if(level.isOutsideBuildHeight(a)||level.isOutsideBuildHeight(b))return false;
        if(!post.sea()&&(!level.getWorldBorder().isWithinBounds(a)||!level.getWorldBorder().isWithinBounds(b)))return false;
        // A VS claim is per chunk. Check each touched chunk, including the opposite diagonal.
        for(int x=a.getX()>>4;x<=b.getX()>>4;x++)for(int z=a.getZ()>>4;z<=b.getZ()>>4;z++){
            var pos=new BlockPos(Math.max(x<<4,a.getX()),a.getY(),Math.max(z<<4,a.getZ()));
            if(!level.hasChunkAt(pos)||(post.sea()?VsPhysics.shipId(VsPhysics.shipAt(level,pos))!=post.ship
                    :VsPhysics.isShipyardBlock(level,pos)))return false;
        }
        return true;
    }
    private static boolean flat(ServerLevel level,SupplyZone z){
        for(var pos:BlockPos.betweenClosed(z.min(),z.max())){
            var state=level.getBlockState(pos);
            if(pos.getY()==z.min().getY()){
                if(!state.isFaceSturdy(level,pos,Direction.UP))return false;
            }else if(!state.isAir()&&(!state.canBeReplaced()||!state.getFluidState().isEmpty()))return false;
        }
        return true;
    }
    static int fit(ServerLevel l,SupplyBook book,SupplyPost p){
        int missing=0;
        for(int i=0;i<5;i++){
            int bit=1<<i;
            if((mask(p)&bit)==0||p.zone[i]!=null&&(p.automatic&bit)==0)continue;
            var core=center(p,i);
            if(!l.hasChunkAt(core)){missing++;continue;}
            var state=l.getBlockState(core);
            if(!(state.getBlock() instanceof SupplyBlock)){missing++;continue;}
            final int slot=i;
            var zone=find(core,state.getValue(HorizontalDirectionalBlock.FACING),i,
                    z->sameSpace(l,p,z)&&clear(book,p,slot,z)&&flat(l,z));
            if(zone==null){missing++;continue;}
            if(i==1&&p.field&&!zone.equals(p.zone[i]))p.containers.clear();
            p.zone[i]=zone;p.automatic|=bit;
        }
        p.nextScan=0;
        book.setDirty();
        return missing;
    }
}
