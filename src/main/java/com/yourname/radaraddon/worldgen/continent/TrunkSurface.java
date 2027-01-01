package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/** The caller supplies the centre protochunk, never a level capable of loading neighbours. */
public final class TrunkSurface {
    private TrunkSurface() {}

    /** Absolute lateral distance and rounded station along this segment. Reused by loaded-road repairs. */
    public static Block surface(TrunkSegment s,int side,int along) {
        if(s.rail()) return side==s.half() ? Blocks.POLISHED_ANDESITE : Blocks.GRAVEL;
        if(s.half()<=3) return Blocks.POLISHED_DEEPSLATE;
        if(side==s.half()) return Blocks.POLISHED_ANDESITE;
        if(side==0 && (s.station()+along)%12<5) return Blocks.WHITE_CONCRETE;
        return Blocks.DEEPSLATE_TILES;
    }

    static boolean place(ChunkAccess chunk,ContinentGuide guide) {
        int bx=chunk.getPos().getMinBlockX(),bz=chunk.getPos().getMinBlockZ();
        ContinentTrunkNet net=guide.trunks();
        if(!net.nearby(bx+8,bz+8)) return false;
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        boolean changed=false;
        for(int z=bz;z<bz+16;z++) for(int x=bx;x<bx+16;x++) {
            TrunkSegment road=net.nearest(x,z,32,false),rail=net.nearest(x,z,32,true);
            if(road==null && rail==null) continue;
            road=bridgeEnd(net,road,x,z);
            rail=bridgeEnd(net,rail,x,z);
            int ground=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x&15,z&15);
            if(ground<chunk.getMinBuildHeight()) continue;
            int bank=(int)Math.round(ContinentTrunkNet.earthwork(road,rail,x,z,ground));
            if(ground!=bank) {
                Block top=chunk.getBlockState(p.set(x,ground,z)).getBlock();
                if(top!=Blocks.SAND && top!=Blocks.GRAVEL && top!=Blocks.GRASS_BLOCK) top=Blocks.GRASS_BLOCK;
                for(int y=ground+1;y<bank;y++) put(chunk,p,x,y,z,y+3<bank?Blocks.STONE:Blocks.DIRT);
                for(int y=ground;y>bank;y--) put(chunk,p,x,y,z,Blocks.AIR);
                put(chunk,p,x,bank,z,top);
                changed=true;
            }
            changed|=pave(chunk,p,road,x,z,bank,ground,false);
            boolean over=ContinentTrunkNet.flyover(road,rail,x,z);
            if(over && rail.span()!=null) over=ContinentTrunkNet.paved(road,x,z);
            changed|=pave(chunk,p,rail,x,z,bank,ground,over);
        }
        return changed;
    }

    /** On the inside of a bend a narrower approach can win by a fraction of a block
     * without paving the column. Restore only the adjoining bridge's end footprint. */
    static TrunkSegment bridgeEnd(ContinentTrunkNet net,TrunkSegment s,int x,int z) {
        if(s==null || s.span()!=null) return s;
        int ax=s.x0()-x,az=s.z0()-z,bx=s.x1()-x,bz=s.z1()-z;
        int radius=s.rail()?7:11;
        boolean start=Math.abs(ax)<=radius && Math.abs(az)<=radius;
        boolean finish=Math.abs(bx)<=radius && Math.abs(bz)<=radius;
        if(!start && !finish || ContinentTrunkNet.paved(s,x,z)) return s;
        if(start && finish && bx*bx+bz*bz<ax*ax+az*az) start=false;
        int u=start?s.x0():s.x1(),v=start?s.z0():s.z1();
        TrunkSegment b=net.nearest(u,v,0,s.rail());
        if(b==null || b.span()==null || b.height(u,v)!=(start?s.y0():s.y1())) return s;
        if(!(b.x0()==u && b.z0()==v || b.x1()==u && b.z1()==v)) return s;
        double width=b.span().kind()==TrunkBridgeSpan.H2?TrunkBridgeSpan.STAY_SIDE+1:b.half();
        if(b.distance2(x,z)>=(width+.5)*(width+.5)) return s;
        double dx=b.x1()-b.x0(),dz=b.z1()-b.z0();
        long a=Math.round(((x-b.x0())*dx+(z-b.z0())*dz)/Math.hypot(dx,dz));
        return a>=0 && a<=b.span().length() ? b : s;
    }

    private static boolean pave(ChunkAccess chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z,int ground,int natural,boolean elevated) {
        if(s==null || s.distance2(x,z)>=(s.extent()+.5)*(s.extent()+.5)) return false;
        double dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),length=Math.hypot(dx,dz);
        int across=(int)Math.round(((z-s.z0())*dx-(x-s.x0())*dz)/length);
        int along=(int)Math.round(length*s.projection(x,z));
        if(s.span()!=null) {
            int laneTop=ground-s.y0()>12 ? s.y0()+(s.rail()?8:6) : ground;
            ContinentBridgeKit.place(chunk,s.span(),x,z,along,across,laneTop,elevated);
            return true;
        }
        int y=s.height(x,z),side=Math.abs(across);
        if(side>s.half()) return false;
        if(elevated || y>natural+8) {
            int station=Math.floorMod(s.station()+along,28);
            if(!elevated && (station<=1 || station==27)) {
                for(int h=Math.max(chunk.getMinBuildHeight(),ground-3);h<y-2;h++) {
                    if(side<=1 || h>=y-4 && side<s.half()) put(chunk,p,x,h,z,Blocks.LIGHT_GRAY_CONCRETE);
                }
            }
            put(chunk,p,x,y-2,z,Blocks.POLISHED_ANDESITE);
            put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
        } else {
            // Shallow wet ground needs a continuous bed instead of a short suspended deck.
            for(int h=ground+1;h<y;h++) put(chunk,p,x,h,z,Blocks.STONE);
        }
        // Full blocks under ballast keep gravel and a future centre track supported.
        if(s.rail()) put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
        put(chunk,p,x,y,z,surface(s,side,along));
        // Keep the original ridge when a full 1:2 cut would exceed the surveyed shoulder.
        int ceiling=y+(s.rail()?8:6);
        if(!ContinentTrunkNet.covered(s,x,z,ground)) ceiling=Math.max(ceiling,ground);
        for(int h=y+1;h<=ceiling;h++) {
            if(!chunk.getBlockState(p.set(x,h,z)).isAir()) put(chunk,p,x,h,z,Blocks.AIR);
        }
        return true;
    }

    private static void put(ChunkAccess c,BlockPos.MutableBlockPos p,int x,int y,int z,Block block) {
        c.setBlockState(p.set(x,y,z),block.defaultBlockState(),false);
    }
}
