package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/** The caller supplies the centre protochunk, never a level capable of loading neighbours. */
final class TrunkSurface {
    private TrunkSurface() {}

    static boolean place(ChunkAccess chunk,ContinentGuide guide) {
        int bx=chunk.getPos().getMinBlockX(),bz=chunk.getPos().getMinBlockZ();
        ContinentTrunkNet net=guide.trunks();
        if(!net.nearby(bx+8,bz+8)) return false;
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
        boolean changed=false;
        for(int z=bz;z<bz+16;z++) for(int x=bx;x<bx+16;x++) {
            TrunkSegment road=net.nearest(x,z,32,false),rail=net.nearest(x,z,32,true);
            if(road==null && rail==null) continue;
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
            changed|=pave(chunk,p,road,x,z,bank,false);
            changed|=pave(chunk,p,rail,x,z,bank,ContinentTrunkNet.flyover(road,rail,x,z));
        }
        return changed;
    }

    private static boolean pave(ChunkAccess chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z,int ground,boolean elevated) {
        if(s==null || s.distance2(x,z)>=(s.extent()+.5)*(s.extent()+.5)) return false;
        double dx=s.x1()-s.x0(),dz=s.z1()-s.z0(),length=Math.hypot(dx,dz);
        int across=(int)Math.round(((z-s.z0())*dx-(x-s.x0())*dz)/length);
        int along=(int)Math.round(length*s.projection(x,z));
        if(s.span()!=null && !elevated) {
            int laneTop=ground-s.y0()>12 ? s.y0()+(s.rail()?8:6) : ground;
            ContinentBridgeKit.place(chunk,s.span(),x,z,along,across,laneTop);
            if(s.span().kind()==TrunkBridgeSpan.H2 && Math.abs(across)<=2) {
                // Inverse projection can skip one (station,side) on an oblique grid.
                // Forward projection assigns exactly one column to each warning light.
                int tower=s.span().nearestPier(along);
                if(Math.abs(tower-along)<=1) {
                    boolean inverse=along==tower && Math.abs(across)==1;
                    boolean lamp=false;
                    for(int side=-1;side<=1;side+=2)
                        lamp|=s.x0()+Math.round((dx*tower-dz*side)/length)==x &&
                                s.z0()+Math.round((dz*tower+dx*side)/length)==z;
                    if(lamp!=inverse) {
                        int top=s.span().topY();
                        if(lamp && chunk.getBlockState(p.set(x,top-2,z)).isAir())
                            chunk.setBlockState(p,ContinentBridgeKit.state(BridgeMaterial.GUARD),false);
                        chunk.setBlockState(p.set(x,top-1,z),ContinentBridgeKit.state(
                                lamp?BridgeMaterial.GLASS:BridgeMaterial.GUARD),false);
                        chunk.setBlockState(p.set(x,top,z),lamp?ContinentBridgeKit.state(BridgeMaterial.RED)
                                :Blocks.AIR.defaultBlockState(),false);
                    }
                }
            }
            return true;
        }
        int y=s.height(x,z),side=Math.abs(across);
        if(side>s.half()) return false;
        if(elevated || y>ground+1) {
            int station=Math.floorMod(s.station()+along,28);
            if(!elevated && (station<=1 || station==27)) {
                for(int h=Math.max(chunk.getMinBuildHeight(),ground-3);h<y-2;h++) {
                    if(side<=1 || h>=y-4 && side<s.half()) put(chunk,p,x,h,z,Blocks.LIGHT_GRAY_CONCRETE);
                }
            }
            put(chunk,p,x,y-2,z,Blocks.POLISHED_ANDESITE);
            put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
        }
        Block surface;
        if(s.rail()) {
            // Full blocks under ballast keep gravel and a future centre track supported.
            put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
            surface=side==3 ? Blocks.POLISHED_ANDESITE : Blocks.GRAVEL;
        } else {
            surface=side==5 ? Blocks.POLISHED_ANDESITE :
                    side==0 && (s.station()+along)%12<5 ? Blocks.WHITE_CONCRETE : Blocks.DEEPSLATE_TILES;
        }
        put(chunk,p,x,y,z,surface);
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
