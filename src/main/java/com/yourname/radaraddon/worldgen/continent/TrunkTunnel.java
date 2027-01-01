package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;

import static com.yourname.radaraddon.campaign.road.RoadKind.*;

/** Rural bores. The second pass reads only the existing feature neighbourhood.
 * Cover samples start above the highest portal block, so writing a portal cannot create the next one. */
final class TrunkTunnel {
    private TrunkTunnel() {}

    static boolean finish(WorldGenRegion region,ContinentTrunkNet net,int bx,int bz) {
        if(!net.nearby(bx+8,bz+8)) return false;
        if(net.roadPriority(bx>>4,bz>>4)<0) return false;
        for(int z=bz;z<bz+16;z++) for(int x=bx;x<bx+16;x++) {
            var road=net.nearest(x,z,8,false);
            if(road==null || !road.rural()) continue;
            ChunkAccess[] parts=new ChunkAccess[9];
            for(int j=-1;j<=1;j++) for(int i=-1;i<=1;i++) {
                var chunk=region.getChunk((bx>>4)+i,(bz>>4)+j,ChunkStatus.CARVERS,false);
                if(chunk==null) return false;
                parts[(j+1)*3+i+1]=TerraceSurface.readable(chunk);
            }
            return finish(parts,net,bx,bz);
        }
        return false;
    }

    static boolean finish(ChunkAccess[] parts,ContinentTrunkNet net,int bx,int bz) {
        ChunkAccess chunk=parts[4];
        if(chunk.getStatus().isOrAfter(ChunkStatus.FEATURES) || chunk.isUpgrading()) return false;
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        boolean changed=false;
        for(int z=bz;z<bz+16;z++) for(int x=bx;x<bx+16;x++) {
            var s=net.nearest(x,z,8,false);
            if(s==null || !s.rural() || s.ruralSide(x,z)>7 || net.rail(x,z)) continue;
            double len=Math.hypot(s.x1()-s.x0(),s.z1()-s.z0());
            int along=(int)Math.round(len*s.projection(x,z));
            double ux=(s.x1()-s.x0())/len, uz=(s.z1()-s.z0())/len;
            int y=s.height(x,z),side=s.ruralSide(x,z);
            if(!bore(parts,p,s,ux,uz,along,bx,bz)) {
                // Open the short, shallow cuts left undecided at CARVERS. Never shave a deep flank.
                if(side<=s.half() && cover(chunk,p,x,y,z)==1) {
                    for(int h=1;h<=12;h++) chunk.setBlockState(p.set(x,y+h,z),Blocks.AIR.defaultBlockState(),false);
                    chunk.setBlockState(p.set(x,y,z),TrunkSurface.surface(chunk,s,x,z,side,along,false).defaultBlockState(),false);
                    changed=true;
                }
                continue;
            }
            if(side<=s.half() && (chunk.getBlockState(p.set(x,y,z)).isAir()
                    || chunk.getBlockEntityNbt(p)!=null)) continue;
            boolean portal=!bore(parts,p,s,ux,uz,along-1,bx,bz)
                    || !bore(parts,p,s,ux,uz,along+1,bx,bz);
            if(side>s.half()+1 && !portal) continue;
            column(chunk,p,s,x,z,along,portal);
            changed=true;
        }
        return changed;
    }

    private static int cover(ChunkAccess chunk, BlockPos.MutableBlockPos p,int x,int y,int z) {
        if(!chunk.getBlockState(p.set(x,y+11,z)).isSolid()) return 0;
        return chunk.getBlockState(p.set(x,y+13,z)).isSolid()?2:1;
    }

    private static int sample(ChunkAccess[] parts,BlockPos.MutableBlockPos p,TrunkSegment s,
                              double ux,double uz,int step,int bx,int bz) {
        int x=s.x0()+(int)Math.round(step*ux),z=s.z0()+(int)Math.round(step*uz);
        int i=((x-bx)>>4)+1,j=((z-bz)>>4)+1;
        if(i<0 || j<0 || i>2 || j>2) return 0;
        ChunkAccess chunk=parts[j*3+i];
        return chunk==null?0:cover(chunk,p,x,s.height(x,z),z);
    }

    private static boolean bore(ChunkAccess[] parts,BlockPos.MutableBlockPos p,TrunkSegment s,
                                double ux,double uz,int step,int bx,int bz) {
        int cover=sample(parts,p,s,ux,uz,step,bx,bz);
        if(cover==2) return true;
        // Extend under a thin roof. A completely open notch needs a deep cut on BOTH sides.
        boolean before=false,after=false;
        for(int d=1;d<=12;d++) {
            before |= sample(parts,p,s,ux,uz,step-d,bx,bz)==2;
            after |= sample(parts,p,s,ux,uz,step+d,bx,bz)==2;
            if(cover==1 && (before || after)) return true;
            if(before && after) return true;
        }
        return false;
    }

    // Rasterise a single lamp centre per station. Rounded longitudinal coordinates alone
    // can miss a station or select two cells on a diagonal.
    static boolean lamp(TrunkSegment s,int x,int z,int along) {
        int k=along+5-Math.floorMod(s.station()+along+5,12);
        double dx=s.x1()-s.x0(), dz=s.z1()-s.z0(), len=Math.hypot(dx,dz);
        return k>=0 && k<=Math.round(len) && x==s.x0()+Math.round(k*dx/len)
                && z==s.z0()+Math.round(k*dz/len);
    }

    static void column(ChunkAccess chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z,int along,boolean portal) {
        int side=s.ruralSide(x,z),half=s.half(),y=s.height(x,z);
        int style=CampaignRoadStyle.style(chunk.getNoiseBiome(x>>2,y>>2,z>>2));
        int open=side<=half-2?7:side==half-1?6:5;
        if(side<=half) {
            chunk.setBlockState(p.set(x,y-1,z),CampaignRoadStyle.block(style,OP_LINING,x,y-1,z),false);
            chunk.setBlockState(p.set(x,y,z),CampaignRoadStyle.rural(style,x,y,z,side,true),false);
            for(int h=1;h<=open;h++) chunk.setBlockState(p.set(x,y+h,z),Blocks.AIR.defaultBlockState(),false);
        }
        if(side>half) {
            for(int h=-1;h>=-8 && y+h>=chunk.getMinBuildHeight();h--) {
                if(chunk.getBlockState(p.set(x,y+h,z)).isSolid()) break;
                chunk.setBlockState(p,CampaignRoadStyle.block(style,OP_LINING,x,y+h,z),false);
            }
        }
        int top=portal?10:8;
        for(int h=side<=half?open+1:0;h<=top;h++) {
            int op=OP_LINING;
            if(portal) op=(side<=half && h==open+1 || side==half+1 && h<=6)?OP_PORTAL_TRIM:OP_PORTAL;
            chunk.setBlockState(p.set(x,y+h,z),CampaignRoadStyle.block(style,op,x,y+h,z),false);
        }
        if((side<=1 && lamp(s,x,z,along)) || (portal && side==half-2))
            chunk.setBlockState(p.set(x,y+open,z),CampaignRoadStyle.block(style,OP_LIGHT,x,y+open,z),false);
    }
}
