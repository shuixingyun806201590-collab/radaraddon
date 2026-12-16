import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.*;
import com.mojang.serialization.Lifecycle;
import java.nio.file.*;
import java.util.*;

/** Verify real generator columns under buildings, bridges and ponds before and after CARVERS.
 * Arguments: path to continent pack and one or more serialized V3 guides. */
public final class NativeHavens {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for(Block b:BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();
        var pack=NativeDensityReview.load(Path.of(args[0]),3);
        var mutable=new MappedRegistry<Biome>(Registries.BIOME,Lifecycle.stable());
        mutable.register(Biomes.PLAINS,pack.provider().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS).value(),Lifecycle.stable());
        var biomes=mutable.freeze();
        var finish=Class.forName("com.yourname.radaraddon.worldgen.continent.WonderSurface")
                .getDeclaredMethod("finish",ChunkAccess.class,TerrainWorldSnapshot.class);
        finish.setAccessible(true);
        for(int i=1;i<args.length;i++){
            var guide=NativeDensityReview.read(Path.of(args[i]));
            long seed=guide.seed;
            ZoneTerrain.set(NativeDensityReview.table(seed));
            ContinentTerrain.set(guide);
            var owner=new Object();
            TerrainWorldSnapshot.begin(owner,seed);
            TerrainWorldSnapshot.publish(owner,seed,ZoneTerrain.table(),guide);
            var snap=TerrainWorldSnapshot.capture(owner,seed);
            try(var scope=TerrainWorldSnapshot.bind(snap)){
                var gen=NativeDensityReview.generator(pack,seed);
                var probes=HavenChecks.probes(guide);
                int wet=0,residuals=0;
                for(var p:probes){
                    int x=p.x(),z=p.z();
                    ProtoChunk ch=new ProtoChunk(new ChunkPos(x>>4,z>>4),UpgradeData.EMPTY,
                            NativeDensityReview.HEIGHT,biomes,null);
                    ch.setStatus(ChunkStatus.SURFACE);
                    BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
                    var column=gen.column(x,z);
                    for(int y=56;y<=309;y++)ch.setBlockState(pos.set(x,y,z),column.getBlock(y),false);
                    pos.set(x,p.y(),z);
                    if(!ch.getBlockState(pos).isAir())residuals++;
                    var expected=net.minecraft.commands.arguments.blocks.BlockStateParser
                            .parseForBlock(BuiltInRegistries.BLOCK.asLookup(),p.block(),false).blockState();
                    if(expected.is(Blocks.WATER))wet++;
                    for(int pass=0;pass<2;pass++){
                        finish.invoke(null,ch,snap);
                        check(ch.getBlockState(pos)==expected,"placement "+p+" got "+ch.getBlockState(pos));
                        if(expected.is(Blocks.WATER)){
                            for(int dy=1;dy<=4;dy++)
                                check(ch.getBlockState(pos.above(dy)).isAir(),"blocked headroom "+p+" +"+dy);
                        }
                    }
                    ch.setStatus(ChunkStatus.FEATURES);
                    ch.setBlockState(pos,Blocks.AIR.defaultBlockState(),false);
                    finish.invoke(null,ch,snap);
                    check(ch.getBlockState(pos).isAir(),"rewrite after features "+p);
                }
                check(wet>0&&probes.size()>wet,"no sample");
                System.out.println("HAVEN seed="+seed+" placements="+probes.size()+" water="+wet+" nonemptyBeforeCarvers="+residuals);
            }finally{TerrainWorldSnapshot.end(owner);}
        }
    }
}
