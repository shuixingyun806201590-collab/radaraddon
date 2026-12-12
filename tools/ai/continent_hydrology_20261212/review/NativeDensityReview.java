import com.google.gson.*;
import com.mojang.serialization.*;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Native 1.20.1 oracle: actual production classes, codec graph and complete block columns. No noise replacements. */
public final class NativeDensityReview {
    static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);
    static int checks;
    record Loaded(NoiseGeneratorSettings settings, HolderLookup.Provider provider) {}
    record Generator(NoiseBasedChunkGenerator generator, RandomState state, BiomeSource biomes) {
        int top(int x, int z) { return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, state) - 1; }
        NoiseColumn column(int x, int z) { return generator.getBaseColumn(x,z,HEIGHT,state); }
    }
    static void check(boolean yes, String why) { checks++; if (!yes) throw new AssertionError(why); }
    static JsonElement json(Path p) throws Exception { try(var r=Files.newBufferedReader(p)){return JsonParser.parseReader(r);} }
    @SuppressWarnings("unchecked")
    static Loaded load(Path pack,int version) throws Exception {
        var codecId=new ResourceLocation("radaraddon","continent_field");
        if(!BuiltInRegistries.DENSITY_FUNCTION_TYPE.containsKey(codecId)) {
            var frozen=MappedRegistry.class.getDeclaredField("frozen");frozen.setAccessible(true);
            boolean was=frozen.getBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE);
            try {frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE,false);
                Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE,codecId,ContinentField.CODEC.codec());
                BuiltInRegistries.DENSITY_FUNCTION_TYPE.freeze();
            } finally {frozen.setBoolean(BuiltInRegistries.DENSITY_FUNCTION_TYPE,was);}
        }
        var vanilla=VanillaRegistries.createLookup();
        var registry=new MappedRegistry<DensityFunction>(Registries.DENSITY_FUNCTION,Lifecycle.stable());
        TreeMap<ResourceLocation,JsonElement> files=new TreeMap<>();
        Path directory=pack.resolve("data/radaraddon/worldgen/density_function");
        try(var paths=Files.walk(directory)) {for(Path p:paths.filter(x->x.toString().endsWith(".json")).toList()) {
            String relative=directory.relativize(p).toString().replace('\\','/');
            var id=new ResourceLocation("radaraddon",relative.substring(0,relative.length()-5));
            files.put(id,json(p));registry.createRegistrationLookup().getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION,id));
        }}
        HolderLookup.Provider provider=new HolderLookup.Provider(){
            public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(ResourceKey<? extends Registry<? extends T>> key){
                if(key.equals(Registries.DENSITY_FUNCTION))return Optional.of((HolderLookup.RegistryLookup<T>)registry.asLookup());
                return vanilla.lookup(key);
            }
        };
        var ops=RegistryOps.create(JsonOps.INSTANCE,provider);
        for(var entry:files.entrySet())registry.register(ResourceKey.create(Registries.DENSITY_FUNCTION,entry.getKey()),
            DensityFunction.DIRECT_CODEC.parse(ops,entry.getValue()).getOrThrow(false,System.err::println),Lifecycle.stable());
        registry.freeze();
        NoiseGeneratorSettings settings=NoiseGeneratorSettings.DIRECT_CODEC.parse(ops,
            json(pack.resolve("data/radaraddon/worldgen/noise_settings/continent_v"+version+"/overworld.json")))
            .getOrThrow(false,System.err::println);
        return new Loaded(settings,provider);
    }
    static Generator generator(Loaded loaded,long seed) {
        var bs=MultiNoiseBiomeSource.createFromPreset(loaded.provider.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
            .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        return new Generator(new NoiseBasedChunkGenerator(bs,Holder.direct(loaded.settings)),
            RandomState.create(loaded.settings,loaded.provider.lookupOrThrow(Registries.NOISE),seed),bs);
    }
    static DensityFunction[] parts(NoiseRouter r){return new DensityFunction[]{r.barrierNoise(),r.fluidLevelFloodednessNoise(),
        r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),
        r.initialDensityWithoutJaggedness(),r.finalDensity(),r.veinToggle(),r.veinRidged(),r.veinGap()};}
    static ZoneDistanceTable table(long seed){var p=CampaignSingleZone.shape(seed);return ZoneDistanceTable.build(p.xs(),p.zs(),
        (x,z)->CampaignSingleZone.signedDistance(p.xs(),p.zs(),x,z));}
    static ContinentGuide build(long seed,Generator gen){var p=CampaignSingleZone.shape(seed);return ContinentGuideBuilder.buildAll(seed,p.xs(),p.zs(),gen::top);}
    static ContinentGuide read(Path p)throws Exception{try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))){
        var guide=ContinentGuide.read(in);check(guide!=null,"guide version unsupported");return guide;}}
    static void save(ContinentGuide guide,Path p)throws Exception{try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(p)))){guide.write(out);}}
    static List<int[]> samplePoints(ContinentGuide guide,int count){
        List<int[]> out=new ArrayList<>();Random r=new Random(0x6bce51L);
        for(int i=0;i<count;i++)out.add(new int[]{(int)(guide.x0+r.nextDouble()*guide.nx*guide.cell),(int)(guide.z0+r.nextDouble()*guide.nz*guide.cell)});
        for(int i=0;i<guide.riverPoints();i+=Math.max(1,guide.riverPoints()/64))out.add(new int[]{Math.round(guide.pointX(i)),Math.round(guide.pointZ(i))});
        double[] xs=guide.polygonX(),zs=guide.polygonZ();
        for(int i=0;i<xs.length;i++)for(int d:new int[]{-256,0,256})out.add(new int[]{(int)xs[i]+d,(int)zs[i]});
        return out;
    }
    static void dump(Generator gen,ContinentGuide guide,Path p)throws Exception{
        List<int[]> points=samplePoints(guide,256);
        try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(p)))){
            out.writeInt(points.size());
            for(int[] point:points){int x=point[0],z=point[1];out.writeInt(x);out.writeInt(z);
                for(int y:new int[]{-64,-32,0,32,63,96,160,248,280,319})for(DensityFunction d:parts(gen.state.router()))
                    out.writeLong(Double.doubleToLongBits(d.compute(new DensityFunction.SinglePointContext(x,y,z))));
                NoiseColumn column=gen.column(x,z);
                for(int y=-64;y<320;y++)out.writeInt(Block.BLOCK_STATE_REGISTRY.getId(column.getBlock(y)));
            }
        }
        System.out.println("NATIVE_DUMP columns="+points.size()+" router_parts=15 y_samples=10 complete_column_blocks=384 file="+p.getFileName());
    }
    static void cavities(Generator gen,ContinentGuide guide,Path output)throws Exception{
        List<int[]> points=samplePoints(guide,4096);
        // Concentrate additional samples on the true guide mountain region, rather than only sea/plains.
        Random r=new Random(0x31eaL);int mountainPoints=0;
        for(int i=0;i<200000&&mountainPoints<2048;i++){
            int x=(int)(guide.x0+r.nextDouble()*guide.nx*guide.cell),z=(int)(guide.z0+r.nextDouble()*guide.nz*guide.cell);
            if(guide.coast(x,z)>600&&guide.erosion(x,z)<-.25){points.add(new int[]{x,z});mountainPoints++;}
        }
        int tested=0,land=0,hollowColumns=0,hollowBlocks=0,maxHeight=-64,minHeight=320;
        JsonArray examples=new JsonArray();
        for(int[] point:points){int x=point[0],z=point[1];
            if(!ContinentRegion.full(x,z)||guide.coast(x,z)<100)continue;
            NoiseColumn col=gen.column(x,z);tested++;
            int top=-65;for(int y=319;y>=-64;y--)if(Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(col.getBlock(y))){top=y;break;}
            maxHeight=Math.max(maxHeight,top);minHeight=Math.min(minHeight,top);
            if(top<63)continue;land++;
            boolean cavity=false;int highest=-999;
            // Above sea level the graph is deliberately cave-free; all blocks beneath its top must be solid.
            for(int y=top-1;y>=32;y--)if(!Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(col.getBlock(y))){cavity=true;hollowBlocks++;highest=Math.max(highest,y);}
            if(cavity){hollowColumns++;if(examples.size()<12){JsonObject e=new JsonObject();e.addProperty("x",x);e.addProperty("z",z);e.addProperty("top",top);e.addProperty("airY",highest);examples.add(e);}}
        }
        JsonObject report=new JsonObject();report.addProperty("test","native_v3_columns");report.addProperty("seed",guide.seed);
        report.addProperty("sampledColumns",tested);report.addProperty("landColumns",land);report.addProperty("targetedMountainPoints",mountainPoints);
        report.addProperty("hollowColumnsY32Up",hollowColumns);report.addProperty("hollowBlocksY32Up",hollowBlocks);
        report.addProperty("minGround",minHeight);report.addProperty("maxGround",maxHeight);report.add("examples",examples);
        Files.writeString(output,new GsonBuilder().setPrettyPrinting().create().toJson(report)+"\n");
        System.out.println(report);check(hollowColumns==0,"v3 contains aboveground cavities; see "+output);
    }
    static void outside(Loaded continent,long seed,ContinentGuide guide)throws Exception{
        var vanilla=VanillaRegistries.createLookup();Object owner=new Object();var shape=CampaignSingleZone.shape(seed);
        TerrainWorldSnapshot.begin(owner,seed);TerrainWorldSnapshot.publish(owner,seed,ZoneTerrain.table(),guide,shape.xs(),shape.zs(),1L);
        TerrainWorldSnapshot snapshot=TerrainWorldSnapshot.capture(owner,seed);
        try(var scope=TerrainWorldSnapshot.bind(snapshot)){
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.LARGE_BIOMES)){
                NoiseGeneratorSettings original=vanilla.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
                Generator reference=generator(new Loaded(original,vanilla),seed);
                var sampler=new ContinentTransitionSampler(original,continent.settings,reference.biomes,
                    vanilla.lookupOrThrow(Registries.NOISE),seed,snapshot);
                NoiseGeneratorSettings combined=ContinentWorldOverlay.combine(original,continent.settings,sampler);
                Generator regional=generator(new Loaded(combined,continent.provider),seed);
                check(combined.surfaceRule()==original.surfaceRule(),"original surface rules replaced");
                check(combined.defaultBlock()==original.defaultBlock(),"original default block replaced");
                check(combined.defaultFluid()==original.defaultFluid(),"original default fluid replaced");
                check(combined.noiseSettings()==original.noiseSettings(),"original vertical/cell settings replaced");
                check(combined.spawnTarget()==original.spawnTarget(),"original spawn target replaced");
                check(combined.seaLevel()==original.seaLevel(),"original sea level changed");
                check(combined.isAquifersEnabled()==original.isAquifersEnabled(),"aquifer flag changed");
                Random rng=new Random(7319);int columns=0;
                while(columns<48){int x=(int)(guide.x0-4000+rng.nextDouble()*(guide.nx*guide.cell+8000)),
                    z=(int)(guide.z0-4000+rng.nextDouble()*(guide.nz*guide.cell+8000));
                    if(ZoneTerrain.table().distance(x,z)<ContinentRegion.OUTER+64)continue;
                    DensityFunction[] a=parts(reference.state.router()),b=parts(regional.state.router());
                    for(int y:new int[]{-64,0,63,96,160,248,319})for(int k=0;k<a.length;k++){
                        var ctx=new DensityFunction.SinglePointContext(x,y,z);
                        check(Double.doubleToLongBits(a[k].compute(ctx))==Double.doubleToLongBits(b[k].compute(ctx)),"outside router changed "+key+" part "+k);
                    }
                    var ca=reference.column(x,z);var cb=regional.column(x,z);
                    for(int y=-64;y<320;y++)check(ca.getBlock(y).equals(cb.getBlock(y)),"outside block changed "+key+" "+x+","+y+","+z);
                    columns++;
                }
                System.out.println("OUTSIDE_PASS preset="+key.location()+" complete_columns="+columns+" original_non_router_identity=true");
            }
        }finally{TerrainWorldSnapshot.end(owner);}
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        String mode=args[0];Path pack=Path.of(args[1]);long seed=Long.parseLong(args[2]);Path work=Path.of(args[3]);Files.createDirectories(work);
        ZoneTerrain.set(table(seed));
        int version=mode.equals("v3")?3:2;Loaded loaded=load(pack,version);Generator generator=generator(loaded,seed);
        Path fixture=work.resolve("guide-v2-"+seed+".bin");ContinentGuide guide;
        if(mode.equals("baseline")){guide=build(seed,generator);save(guide,fixture);}
        else if(mode.equals("legacy"))guide=read(fixture);
        else {guide=build(seed,generator);save(guide,work.resolve("guide-v3-"+seed+".bin"));}
        ContinentTerrain.set(guide);
        if(mode.equals("v3")){cavities(generator,guide,work.resolve("v3-columns-"+seed+".json"));outside(loaded,seed,guide);}
        else dump(generator,guide,work.resolve(mode+"-"+seed+".bin"));
        System.out.println("REVIEW_PASS mode="+mode+" seed="+seed+" checks="+checks+" native_runtime=true forge_bootstrap=false");
    }
}
