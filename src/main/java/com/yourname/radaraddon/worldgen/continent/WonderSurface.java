package com.yourname.radaraddon.worldgen.continent;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;

/** Surface replacement after carvers. Relief itself belongs to final density, so the
 * road, city, DH and server sampling paths all see the same terrain before decoration.
 * No chunk reads beyond the current chunk and no late writes over completed features. */
final class WonderSurface {
    private static final class Palette {
        static final BlockState[] STATES=load();
        static BlockState[] load(){
            var rocks=WonderColumn.Rock.values();
            var states=new BlockState[rocks.length];
            for(var rock:rocks)try{
                states[rock.ordinal()]=BlockStateParser.parseForBlock(
                        BuiltInRegistries.BLOCK.asLookup(),rock.key,false).blockState();
            }catch(CommandSyntaxException e){
                throw new IllegalArgumentException("Unknown relief material "+rock.key,e);
            }
            return states;
        }
    }

    static void finish(ChunkAccess chunk,TerrainWorldSnapshot snapshot){
        var g=snapshot.guide();
        if(g==null||g.version<3||!g.hasWater()||chunk.getStatus().isOrAfter(ChunkStatus.FEATURES))return;
        int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
        var site=WonderLayout.forGuide(g).at(x0+8,z0+8,9);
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
        for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
            int k=19+dx+18*dz;
            var col=columns[k];
            int x=x0+dx,z=z0+dz;
            if(col.top<64||!ContinentGenerationSurface.protectedColumn(snapshot,x,z))continue;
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
        }
    }
    private WonderSurface(){}
}
