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

/** Actual native 1.20.1 NoiseBasedChunkGenerator and the same CARVERS surface pass on a ProtoChunk.
 * Arguments: path to continent pack and one or more serialized V3 guides. */
public final class NativeWonderCheck {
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
            int checked=0,exact=0;
            var seen=new HashSet<Integer>();
            try(var scope=TerrainWorldSnapshot.bind(snap)){
                var gen=NativeDensityReview.generator(pack,seed);
                if(seed==42){
                    var column=gen.column(-15321,10229);
                    System.out.println("42 at -15321,10229: y65="+column.getBlock(65)+" y66="+column.getBlock(66));
                    check(!column.getBlock(65).isAir()||column.getBlock(66).isAir(),"unsupported tree at bank");
                }
                for(int[] peak:WonderChecks.peaks(guide)){
                    int x=peak[0],z=peak[1],want=peak[2],id=peak[3];
                    int got=gen.top(x,z);
                    check(got>=want,"native terrain missing "+id+" "+x+" "+z+" "+got+" expected "+want);
                    if(got==want)exact++;
                    checked++;
                    if(!seen.add(id/8))continue;
                    ProtoChunk ch=new ProtoChunk(new ChunkPos(x>>4,z>>4),UpgradeData.EMPTY,
                            NativeDensityReview.HEIGHT,biomes,null);
                    ch.setStatus(ChunkStatus.SURFACE);
                    BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
                    var column=gen.column(x,z);
                    for(int y=60;y<=got;y++)ch.setBlockState(pos.set(x,y,z),column.getBlock(y),false);
                    finish.invoke(null,ch,snap);
                    var state=ch.getBlockState(pos.set(x,want,z));
                    check(!state.isAir()&&state.getFluidState().isEmpty(),"bad surface "+id);
                    finish.invoke(null,ch,snap);
                    check(ch.getBlockState(pos)==state,"paint twice "+id);
                }
                System.out.println("NATIVE seed="+seed+" sites="+checked+" exact="+exact+" palette families="+seen.size());
            }finally{TerrainWorldSnapshot.end(owner);}
        }
    }
}
