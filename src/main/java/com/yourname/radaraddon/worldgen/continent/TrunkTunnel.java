package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.road.RoadSection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;

/** One CARVERS pass. Survey stations in the detached terrain field, never through a neighbouring chunk. */
final class TrunkTunnel {
    // Bounded to this one chunk pass. A station's centre and shoulders serve every lateral column.
    private final ContinentGuideBuilder.Ground terrain;
    private final TrunkSegment[] lines=new TrunkSegment[64];
    private final int[] stations=new int[64];
    private final boolean[] deep=new boolean[64];

    TrunkTunnel(ContinentGuideBuilder.Ground terrain) { this.terrain=terrain; }

    private boolean buried(TrunkSegment s,double ux,double uz,int station) {
        int slot=station&63;
        if(lines[slot]!=s || stations[slot]!=station) {
            deep[slot]=survey(s,ux,uz,station);
            lines[slot]=s;
            stations[slot]=station;
        }
        return deep[slot];
    }

    private boolean survey(TrunkSegment s,double ux,double uz,int station) {
        double x=s.x0()+ux*station,z=s.z0()+uz*station;
        int cx=(int)Math.round(x), cz=(int)Math.round(z);
        if(!ContinentTrunkNet.covered(s,cx,cz,terrain.top(cx,cz))) return false;
        // The centre and both spring lines must fit. Keep the same grade across a whole section.
        int reach=s.half()+1, min=s.height(cx,cz)+s.coverLimit();
        return terrain.top((int)Math.round(x-uz*reach),(int)Math.round(z+ux*reach))>min
                && terrain.top((int)Math.round(x+uz*reach),(int)Math.round(z-ux*reach))>min;
    }

    // Snap each fixture to one actual cell even when a diagonal skips or duplicates a rounded station.
    static boolean lamp(TrunkSegment s,int x,int z,int along) {
        int k=along+5-Math.floorMod(s.station()+along-1,12);
        double dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),len=Math.hypot(dx,dz);
        return k>=0 && k<=Math.round(len) && x==s.x0()+Math.round(k*dx/len)
                && z==s.z0()+Math.round(k*dz/len);
    }

    boolean column(ChunkAccess chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z,int along,int natural) {
        if((x>>4)!=chunk.getPos().x || (z>>4)!=chunk.getPos().z || s.span()!=null) return false;
        int side=s.ruralSide(x,z),half=s.half(),y=s.height(x,z);
        if(side>s.footprint()) return false;
        // A portal wing can reach into the graded bank just outside a fully buried spring line.
        if(!ContinentTrunkNet.covered(s,x,z,natural) && (side<=half+1 || terrain==null || natural<y)) return false;
        boolean portal=false,collar=false;
        if(terrain!=null) {
            double dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),len=Math.hypot(dx,dz),ux=dx/len,uz=dz/len;
            if(!buried(s,ux,uz,along)) return false;
            portal=!buried(s,ux,uz,along-1) || !buried(s,ux,uz,along+1);
            collar=portal || !buried(s,ux,uz,along-2) || !buried(s,ux,uz,along+2);
        }
        if(side>half+1 && !portal) return false;
        int phase=Math.floorMod(s.station()+along,12);
        boolean rib=phase==0;
        int crown=RoadSection.bore(0,half,s.rail()), cornice=crown+3;
        int open=RoadSection.bore(Math.min(side,half),half,s.rail());
        if(side<=half) {
            put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
            put(chunk,p,x,y,z,side==half?Blocks.POLISHED_ANDESITE:TrunkSurface.surface(chunk,s,x,z,side,along,true));
            for(int h=1;h<=open;h++) put(chunk,p,x,y+h,z,Blocks.AIR);
        } else {
            for(int h=y-1;h>=chunk.getMinBuildHeight();h--) {
                if(chunk.getBlockState(p.set(x,h,z)).isSolid()) break;
                put(chunk,p,x,h,z,Blocks.STONE_BRICKS);
            }
            put(chunk,p,x,y,z,Blocks.POLISHED_ANDESITE);
        }
        // At the minimum railway cover, one crown course leaves four intact blocks overhead.
        int top=portal?cornice:Math.min(open+2,natural-y-4);
        for(int h=side<=half?open+1:1;h<=top;h++) {
            Block block=Blocks.SMOOTH_STONE;
            if(h<=3) block=Blocks.POLISHED_DEEPSLATE;
            // A lamp sixteen blocks above the lane cannot light the pavement on its own.
            else if(side==half+1 && h==4 && phase==6) block=Blocks.SEA_LANTERN;
            else if(portal && h==cornice) block=Blocks.STONE_BRICK_SLAB;
            else if(portal && side==0 && h==crown+2) block=Blocks.CHISELED_STONE_BRICKS;
            else if(collar && (side==half+1 || h==open+1)) block=Blocks.STONE_BRICKS;
            else if(rib && (side>half || h==open+1)) block=Blocks.DEEPSLATE_BRICKS;
            else if(h==4 || portal && side==half+3) block=Blocks.POLISHED_ANDESITE;
            else if(side<=1 && (phase==6 || side==0 && Math.abs(phase-6)==1)) block=Blocks.LIGHT_GRAY_CONCRETE;
            put(chunk,p,x,y+h,z,block);
        }
        if(side<=1 && lamp(s,x,z,along)) put(chunk,p,x,y+open+1,z,Blocks.SEA_LANTERN);
        return true;
    }

    private static void put(ChunkAccess chunk,BlockPos.MutableBlockPos p,int x,int y,int z,Block block) {
        chunk.setBlockState(p.set(x,y,z),block.defaultBlockState(),false);
    }
}
