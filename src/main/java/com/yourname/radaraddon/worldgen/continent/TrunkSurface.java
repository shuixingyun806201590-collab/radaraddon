package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignRoadStyle;
import com.yourname.radaraddon.campaign.road.RoadKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/** The caller supplies the centre protochunk, never a level capable of loading neighbours. */
public final class TrunkSurface {
    private TrunkSurface() {}

    /** The same quart, absolute position and radial section drive native paving, repairs and FarMesh. */
    public static Block rural(Holder<Biome> biome,TrunkSegment s,int x,int z,boolean tunnel) {
        return CampaignRoadStyle.rural(CampaignRoadStyle.style(biome),x,s.height(x,z),z,s.ruralSide(x,z),tunnel).getBlock();
    }

    public static Block surface(ChunkAccess chunk,TrunkSegment s,int x,int z,int side,int along,boolean tunnel) {
        if(s.rural()) return rural(chunk.getNoiseBiome(x>>2,s.height(x,z)>>2,z>>2),s,x,z,tunnel);
        if(s.rail()) return side==s.half() ? Blocks.POLISHED_ANDESITE : Blocks.GRAVEL;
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
            boolean rural=road!=null && road.rural() && !ContinentTrunkNet.paved(rail,x,z);
            if(rural && road.distance2(x,z)<7.5*7.5
                    && chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x&15,z&15)<road.height(x,z)+11)
                changed|=clearVerge(chunk,p,x,road.height(x,z),z);
            int ground=chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x&15,z&15);
            if(ground<chunk.getMinBuildHeight()) continue;
            int bank=(int)Math.round(ContinentTrunkNet.earthwork(road,rail,x,z,ground));
            // Keep a shallow saddle intact until adjacent CARVERS columns are available.
            if(rural && road.distance2(x,z)<7.5*7.5 && ground-road.height(x,z)>=11) bank=ground;
            if(ground!=bank) {
                Block top=chunk.getBlockState(p.set(x,ground,z)).getBlock();
                if(rural && !ContinentTrunkNet.paved(road,x,z)) {
                    int style=CampaignRoadStyle.style(chunk.getNoiseBiome(x>>2,bank>>2,z>>2));
                    top=CampaignRoadStyle.block(style,RoadKind.OP_TOPSOIL,x,bank,z).getBlock();
                } else if(top!=Blocks.SAND && top!=Blocks.GRAVEL && top!=Blocks.GRASS_BLOCK) top=Blocks.GRASS_BLOCK;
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

    /** Only the unfinished centre chunk. Clear natural crowns before measuring the earthwork. */
    private static boolean clearVerge(ChunkAccess chunk,BlockPos.MutableBlockPos p,int x,int y,int z) {
        int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,x&15,z&15);
        if(top<y || top>y+30) return false;
        boolean changed=false;
        for(int h=top;h>=y;h--) {
            var state=chunk.getBlockState(p.set(x,h,z));
            if(state.isAir()) continue;
            if(!(state.getBlock() instanceof LeavesBlock || state.getBlock() instanceof BushBlock
                    || state.is(BlockTags.LOGS) || state.is(Blocks.VINE) || state.is(Blocks.SNOW))) break;
            put(chunk,p,x,h,z,Blocks.AIR);
            changed=true;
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
        // Support the ballast before the server installs the centre track.
        if(s.rail()) put(chunk,p,x,y-1,z,Blocks.STONE_BRICKS);
        boolean tunnel=ContinentTrunkNet.covered(s,x,z,ground);
        if(s.rural() && ground-y>=11) {
            TrunkTunnel.column(chunk,p,s,x,z,along,false);
            return true;
        }
        put(chunk,p,x,y,z,surface(chunk,s,x,z,side,along,tunnel));
        // Keep the original ridge when a full 1:2 cut would exceed the surveyed shoulder.
        int ceiling=y+(s.rail()?8:6);
        if(!tunnel) ceiling=Math.max(ceiling,ground);
        for(int h=y+1;h<=ceiling;h++) {
            if(!chunk.getBlockState(p.set(x,h,z)).isAir()) put(chunk,p,x,h,z,Blocks.AIR);
        }
        return true;
    }

    private static void put(ChunkAccess c,BlockPos.MutableBlockPos p,int x,int y,int z,Block block) {
        c.setBlockState(p.set(x,y,z),block.defaultBlockState(),false);
    }
}
