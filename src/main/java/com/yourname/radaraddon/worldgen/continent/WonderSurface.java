package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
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

    static void finish(ChunkAccess chunk,TerrainWorldSnapshot snapshot){
        var g=snapshot.guide();
        if(g==null||g.version<3||!g.hasWater()||chunk.getStatus().isOrAfter(ChunkStatus.FEATURES))return;
        int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
        var site=WonderLayout.forGuide(g).at(x0+8,z0+8,13);
        if(site==null)return;
        // The one-column apron comes from the analytic shape, never a neighbouring chunk.
        WonderColumn[] columns=new WonderColumn[18*18];
        double[] water=new double[6];
        for(int dz=-1;dz<=16;dz++)for(int dx=-1;dx<=16;dx++){
            int x=x0+dx,z=z0+dz;
            var col=columns[19+dx+18*dz]=new WonderColumn();
            col.sample(site,x,z,WonderLayout.bank(g.water(x,z,water),water));
        }
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        WonderBloom.Sink bloom=(x,y,z,rock)->{
            var state=Palette.STATES[rock.ordinal()];
            var old=chunk.getBlockState(pos.set(x,y,z));
            if(old!=state && !old.hasBlockEntity() && old.getFluidState().isEmpty() &&
                    (old.isAir() || ContinentNaturalSurface.ground(old) || old.is(Blocks.DARK_OAK_WOOD)
                    || old.is(Blocks.SPRUCE_WOOD) || old.is(Blocks.BIRCH_WOOD)
                    || old.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock))
                chunk.setBlockState(pos,state,false);
        };
        for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
            int k=19+dx+18*dz;
            var col=columns[k];
            int x=x0+dx,z=z0+dz;
            if(col.top<64||!ContinentGenerationSurface.protectedColumn(snapshot,x,z))continue;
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
                if(block!=old)chunk.setBlockState(pos,block,false);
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
                        chunk.setBlockState(pos,want,false);
                }
            }
            if(WonderBloom.suitable(col) && col.lintel<chunk.getMaxBuildHeight()
                    && col.opening>chunk.getMinBuildHeight() && !g.water(x,z,water)){
                int roof=col.lintel,soil=col.opening-1;
                // Density unions may leave a real hillside higher than the analytic sill.
                // Find actual support and skip flooded or interrupted floors.
                while(soil+5<roof && !chunk.getBlockState(pos.set(x,soil+1,z)).isAir())soil++;
                var bottom=chunk.getBlockState(pos.set(x,soil,z));
                var cap=chunk.getBlockState(pos.set(x,roof,z));
                boolean dry=col.waterTop<=0 && ContinentNaturalSurface.ground(bottom);
                boolean hung=ContinentNaturalSurface.ground(cap) || cap.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                        || cap.is(Blocks.DARK_OAK_WOOD) || cap.is(Blocks.BIRCH_WOOD) || cap.is(Blocks.SPRUCE_WOOD);
                if(soil+5<roof && chunk.getBlockState(pos.set(x,roof-1,z)).isAir())
                    WonderBloom.draw(site,x,z,soil,roof,dry,hung,bloom);
            }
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
                if(block!=old)chunk.setBlockState(pos,block,false);
            }
        }).draw();
    }
    private WonderSurface(){}
}
