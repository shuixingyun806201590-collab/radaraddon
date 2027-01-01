package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import static com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.HashMap;
import java.util.Map;

/** Surface replacement after carvers. Relief itself belongs to final density, so the
 * road, city, DH and server sampling paths all see the same terrain before decoration.
 * No chunk reads beyond the current chunk and no late writes over completed features. */
final class WonderSurface {
    // Each sample resets its column. Retain only numeric scratch, never a chunk, site or guide.
    private static final ThreadLocal<Window> WINDOW=ThreadLocal.withInitial(Window::new);
    private static final class Window {
        final WonderColumn[] columns=new WonderColumn[18*18];
        final double[] water=new double[6];
        Window(){for(int i=0;i<columns.length;i++)columns[i]=new WonderColumn();}
    }

    private static final class Palette {
        static final BlockState[] STATES=load();
        static final Map<String,BlockState> DECOR=decor();
        private static Map<String,BlockState> decor(){
            var result=new HashMap<String,BlockState>();
            for(String key:WonderDecor.BLOCKS)result.computeIfAbsent(key,Palette::parse);
            for(int kind=1;kind<=4;kind++){
                for(String key:WonderBlueprint.get(kind).palette())result.computeIfAbsent(key,Palette::parse);
            }
            return Map.copyOf(result);
        }
        private static BlockState parse(String key){
            try{
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),key,false).blockState();
            }catch(CommandSyntaxException e){
                throw new IllegalArgumentException("Invalid wonder decoration "+key,e);
            }
        }
        static BlockState[] load(){
            var rocks=WonderColumn.Rock.values();
            var states=new BlockState[rocks.length];
            for(var rock:rocks)states[rock.ordinal()]=parse(rock.key);
            return states;
        }
    }

    static BlockState state(WonderColumn.Rock rock){return Palette.STATES[rock.ordinal()];}

    static boolean finish(ChunkAccess chunk,TerrainWorldSnapshot snapshot){
        var g=snapshot.guide();
        if(g==null||g.version<3||!g.hasWater()||chunk.getStatus().isOrAfter(ChunkStatus.FEATURES))return false;
        int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
        var site=WonderLayout.forGuide(g).at(x0+8,z0+8,13);
        if(site==null)return false;
        // The one-column apron comes from the analytic shape, never a neighbouring chunk.
        Window window=WINDOW.get();
        WonderColumn[] columns=window.columns;
        double[] water=window.water;
        for(int dz=-1;dz<=16;dz++)for(int dx=-1;dx<=16;dx++){
            int x=x0+dx,z=z0+dz;
            var col=columns[19+dx+18*dz];
            col.sample(site,x,z,WonderLayout.bank(g.water(x,z,water),water));
        }
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        Garden garden=new Garden(chunk);
        boolean exposed=g.v9() && WonderApproach.bare(site.index()/8)
                && !chunk.isUpgrading() && !ContinentForest.hasStructure(chunk);
        for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
            int k=19+dx+18*dz;
            var col=columns[k];
            int x=x0+dx,z=z0+dz;
            if(!ContinentGenerationSurface.protectedColumn(snapshot,x,z))continue;
            // The density union only raises ground. Colour the native caps between
            // spurs too, without filling hollows or painting over a reserved cut.
            if(exposed && col.limit==WonderColumn.CEILING && col.waterTop==0){
                double edge=WonderApproach.edge(site,x,z);
                if(edge<0){
                    int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,dx,dz);
                    if(y>col.top && y>chunk.getMinBuildHeight() && y<chunk.getMaxBuildHeight()){
                        Rock cap=WonderApproach.nativeCap(g,site,x,y,z,edge,water);
                        if(cap!=Rock.AIR){
                            BlockState old=chunk.getBlockState(pos.set(x,y,z));
                            if(old!=state(cap) && !old.hasBlockEntity() && ContinentNaturalSurface.ground(old)
                                    && ContinentNaturalSurface.ground(chunk.getBlockState(pos.set(x,y-1,z))))
                                garden.write(pos.set(x,y,z),state(cap));
                        }
                    }
                }
            }
            if(col.top<64)continue;
            col.exposure(columns[k-1].top,columns[k+1].top,columns[k-18].top,columns[k+18].top);
            int floor=Math.max(64,chunk.getMinBuildHeight());
            for(int y=Math.min(col.top,chunk.getMaxBuildHeight()-1);y>=floor;y--){
                if(!col.solid(y))continue;
                if(y<col.top-3 && (y+4<col.opening || y>col.lintel+3) && col.family!=5 && col.family!=7
                        && columns[k-1].solid(y)&&columns[k+1].solid(y)
                        && columns[k-18].solid(y)&&columns[k+18].solid(y))continue;
                pos.set(x,y,z);
                BlockState old=chunk.getBlockState(pos);
                if(old.hasBlockEntity()||!old.getFluidState().isEmpty()||
                        !(ContinentNaturalSurface.ground(old)||old.is(net.minecraft.world.level.block.Blocks.PACKED_ICE)
                        ||old.is(net.minecraft.world.level.block.Blocks.ICE)))continue;
                var block=Palette.STATES[col.material(y).ordinal()];
                if(block!=old)garden.write(pos,block);
            }
            // Aquifer pressure can put stone or perched water back into a negative
            // density cut. Reconcile only the intervals the dry-site test reserved.
            if(col.waterTop>0 || col.limit<WonderColumn.CEILING){
                int lo=col.waterTop>0?col.bed()+1:col.limit+1;
                int hi=col.waterTop>0 && col.opening<col.lintel?col.lintel-1:WonderColumn.CEILING;
                if(lo>hi)continue;
                int surface=chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG,dx,dz);
                hi=Math.min(Math.min(hi,chunk.getMaxBuildHeight()-1),Math.max(surface,col.waterTop));
                for(int y=lo;y<=hi;y++){
                    pos.set(x,y,z);
                    var old=chunk.getBlockState(pos);
                    var want=(y<=col.waterTop?Blocks.WATER:Blocks.AIR).defaultBlockState();
                    if(old!=want && !old.hasBlockEntity() && ContinentGenerationSurface.replaceableTerrain(old))
                        garden.write(pos,want);
                }
            }
            if(!g.water(x,z,water))garden.grow(site,x,z,columns,k);
        }
        var haven=site.haven();
        new WonderDecor(site,g,x0,z0,16,16,(x,y,z,name)->{
            if(y<chunk.getMinBuildHeight()||y>=chunk.getMaxBuildHeight()||
                    !ContinentGenerationSurface.protectedColumn(snapshot,x,z))return;
            int i=19+(x-x0)+18*(z-z0);
            var col=columns[i];
            pos.set(x,y,z);
            var old=chunk.getBlockState(pos);
            if(old.hasBlockEntity())return;
            // Foundation courses may replace the new terrace. The wheel is the
            // sole water contact and only on our own tailrace, never on guide water.
            boolean own=haven!=null && col.apron && y<=col.top && y>col.top-14 &&
                    old==Palette.STATES[col.material(y).ordinal()];
            boolean wheel=haven!=null && haven.kind==3 && Math.abs(haven.u(x,z))<=6
                    && haven.v(x,z)>=30 && haven.v(x,z)<=32 && col.waterTop>=y && old.is(Blocks.WATER);
            if(old.isAir()||own||wheel){
                BlockState block=Palette.DECOR.get(name);
                if(block!=old)garden.write(pos,block);
            }
        }).draw();
        return garden.changed;
    }
    // Generation and the operator retrofit share the exact same air-only layout.
    static class Garden implements WonderBloom.Sink {
        final ChunkAccess chunk;
        final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        private boolean changed,wall,herbs;
        private int leafAnchor;
        Garden(ChunkAccess chunk){this.chunk=chunk;}
        boolean reserved(BlockPos p){return false;}
        boolean write(BlockPos p,BlockState block){
            chunk.setBlockState(p,block,false);
            changed=true;
            return true;
        }
        private static boolean support(BlockState s){
            return ContinentNaturalSurface.ground(s)||s.is(Blocks.DARK_OAK_WOOD)
                    ||s.is(Blocks.SPRUCE_WOOD)||s.is(Blocks.BIRCH_WOOD);
        }
        private boolean side(int x,int y,int z,Direction dir){
            int a=x+dir.getStepX(),b=z+dir.getStepZ();
            return (a>>4)==(x>>4) && (b>>4)==(z>>4) && support(chunk.getBlockState(pos.set(a,y,b)));
        }
        @Override public boolean put(int x,int y,int z,Rock rock){
            if(!chunk.getBlockState(pos.set(x,y,z)).isAir())return false;
            if(wall){
                Direction dir=switch(rock){
                    case WEST->Direction.WEST;
                    case EAST->Direction.EAST;
                    case NORTH->Direction.NORTH;
                    case SOUTH->Direction.SOUTH;
                    default->null;
                };
                if(dir!=null){
                    if(!side(x,y,z,dir))return false;
                }else if(!side(x,y,z,Direction.WEST)&&!side(x,y,z,Direction.EAST)
                        &&!side(x,y,z,Direction.NORTH)&&!side(x,y,z,Direction.SOUTH))return false;
            }
            if(!herbs && (rock==Rock.BLOOM||rock==Rock.STAR||rock==Rock.AZALEA||rock==Rock.FERN))
                rock=Rock.CARPET;
            // Vanilla leaves are not a sturdy underside for hanging plants.
            if(y==leafAnchor && (rock==Rock.SPORE||rock==Rock.ROOTS||rock==Rock.VINE
                    ||rock==Rock.FRUIT||rock==Rock.BERRIES))rock=Rock.MOSS;
            pos.set(x,y,z);
            if(reserved(pos))return false;
            boolean stem=rock==Rock.VINE||rock==Rock.FRUIT;
            boolean end=stem && (!chunk.getBlockState(pos.set(x,y-1,z)).isAir() || reserved(pos));
            return write(pos.set(x,y,z),state(end?Rock.BERRIES:rock)) && !end;
        }
        void grow(WonderSite site,int x,int z,WonderColumn[] columns,int k){
            var col=columns[k];
            int roof=col.lintel,ground=Math.max(col.opening-1,col.waterTop);
            if(!WonderBloom.suitable(col)||roof>=chunk.getMaxBuildHeight()||ground<chunk.getMinBuildHeight())return;
            // Stop at foliage, builds and water. Never climb atop an earlier planting.
            while(ground+5<roof){
                var next=chunk.getBlockState(pos.set(x,ground+1,z));
                if(!ContinentNaturalSurface.ground(next)||next.is(Blocks.MOSS_BLOCK))break;
                ground++;
            }
            if(ground+5>=roof || reserved(pos.set(x,ground,z)) || reserved(pos.set(x,roof,z)))return;
            BlockState bottom=chunk.getBlockState(pos.set(x,ground,z));
            BlockState cap=chunk.getBlockState(pos.set(x,roof,z));
            boolean dry=col.waterTop<=0 && ContinentNaturalSurface.ground(bottom);
            boolean hung=support(cap)||cap.getBlock() instanceof LeavesBlock;
            if(!dry && !hung)return;
            leafAnchor=cap.getBlock() instanceof LeavesBlock?roof-1:Integer.MIN_VALUE;
            herbs=bottom.is(BlockTags.DIRT);
            var foot=chunk.getBlockState(pos.set(x,ground+1,z));
            boolean planted=foot.is(Blocks.SHROOMLIGHT)||foot.is(Blocks.PEARLESCENT_FROGLIGHT);
            boolean bank=site.exposedStream() && ground>=74 && ground<=79;
            wall=false;
            WonderBloom.draw(site,x,z,ground,roof,dry,hung,bank,planted,this);
            wall=true;
            WonderBloom.wall(site,x,z,col.waterTop>0?ground+7:ground,roof,columns[k-1],columns[k+1],columns[k-18],columns[k+18],this);
        }
    }
    private WonderSurface(){}
}
