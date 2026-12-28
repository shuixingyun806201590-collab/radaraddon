package falloutprobe;

import com.yourname.radaraddon.dhground.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.material.Fluids;

import java.util.Locale;
import java.util.function.Consumer;

/** TK-017 server-thread probe in a fresh, disposable continent world. No player world or command writes. */
public final class OceanScene {
    private final ServerLevel level;
    private final Consumer<String> log;
    private final TerrainWorldSnapshot snapshot;
    private final ContinentGuide guide;
    private final NoiseBasedChunkGenerator generator;
    private final RandomState random;
    private final ContinentNativeColumns nativeColumns, original;
    private int x0, z0, step = -32, maxDelta, maxShelfDelta, legacyMatches, previous;
    private static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }

    public OceanScene(ServerLevel level, Consumer<String> log) throws Exception {
        this.level = level;
        this.log = log;
        snapshot = TerrainWorldSnapshot.capture(level.getServer(), level.getSeed());
        guide = snapshot.guide();
        require(guide != null && guide.version == 9, "new guide " + guide);
        random = level.getChunkSource().randomState();
        generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var regional = (ContinentRegionDensity) random.router().finalDensity();
        var raw = ContinentTransitionSampler.class.getDeclaredField("continentColumns");
        raw.setAccessible(true);
        original = (ContinentNativeColumns) raw.get(regional.sampler());
        nativeColumns = new ContinentNativeColumns(generator.generatorSettings().value(), random, level, false);
        log.accept("V" + guide.version + " seed=" + level.getSeed() + " sea=" + level.getSeaLevel()
                + " belt=" + snapshot.oceanWidth() + " rivers=" + guide.reaches() + " lakes=" + guide.lakes());
        choose();
    }

    private void choose() {
        // Select an east-facing uninterrupted coast only by guide distance, never by generated heights.
        double best = -1;
        double[] water = new double[6];
        for (int z = (int)guide.z0 + 1500; z < guide.z0 + guide.nz * guide.cell - 1500; z += 256) {
            int x = (int)(guide.x0 + guide.nx * guide.cell) - 128;
            while (x > guide.x0 && guide.coast(x,z) < 0) x -= 16;
            if (x <= guide.x0 || guide.coast(x - 64, z) <= 0) continue;
            while (guide.coast(x,z) > 0) x++;
            double score = -guide.coast(x+1024,z);
            for (int r=-32;r<=1024;r+=16) {
                if (guide.water(x+r,z,water) || -guide.coast(x+r,z) < r * .88 - 24) {score = -1; break;}
            }
            if (score > best) {best=score; x0=x; z0=z;}
        }
        require(best >= 900,"coast transect");
        log.accept("start x=" + x0 + " z=" + z0 + " direction=+X");
    }

    private ContinentShaping.Bed bed(int x,int z) {
        return ContinentShaping.oceanBed(guide,snapshot.sea().distance(x,z),x,z);
    }

    private void line(int r) {
        int x=x0+r, z=z0;
        int top=nativeColumns.floorHeight(x,z)-1, wet=nativeColumns.surfaceHeight(x,z)-1;
        var bed=bed(x,z);
        if (bed == null) {
            require(top==original.floorHeight(x,z)-1 && wet==original.surfaceHeight(x,z)-1,"changed shelf x="+x);
            legacyMatches++;
        } else {
            require(top<=bed.high() && top>=bed.low(),"envelope "+x+" "+top+" "+bed);
            if (bed.high()<62) require(wet==62,"waterline "+x+" "+wet);
        }
        if (r > -32) {
            int delta = Math.abs(previous-top);
            if (bed != null) maxDelta=Math.max(maxDelta,delta);
            else maxShelfDelta=Math.max(maxShelfDelta,delta);
        }
        previous=top;
        if (r%32==0 || r==150 || r==400 || r==832) {
            var col=generator.getBaseColumn(x,z,level,random);
            int floor=generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,level,random)-1;
            require(floor==top,"generator vs column x="+x+" "+floor+"/"+top);
            if (bed!=null && bed.high()==-59) for (int y=-58;y<=62;y++)
                require(col.getBlock(y).is(Blocks.WATER),"generator fluid at "+x+","+y);
            log.accept(String.format(Locale.ROOT,"r=%4d x=%d dc=%7.1f bed=%3d surface=%3d unmodified=%3d %s",
                    r,x,guide.coast(x,z),top,wet,original.floorHeight(x,z)-1,bed==null?"native":"v9"));
        }
    }

    private void hydro() {
        int river=0,lake=0,mouth=0,checked=0;
        var far=new DhGroundContinent(snapshot,true,random.router().finalDensity());
        for(int i=0;i<guide.riverPoints();i+=7) {
            int x=Math.round(guide.pointX(i)),z=Math.round(guide.pointZ(i));
            int water=ContinentSurface.riverWater(guide,x,z);
            if(water==ContinentSurface.NO_WATER)continue;
            require(bed(x,z)==null && far.channelBed(x,z)==ContinentSurface.waterBed(guide,x,z)
                    && far.riverWater(x,z)==water,"river "+x+","+z);
            if(water==62)mouth++;
            if(checked<10 && (checked==0 || i%1400==0)) {
                require(original.floorHeight(x,z)==nativeColumns.floorHeight(x,z),"river terrain");
                checked++;
            }
            river++;
        }
        for(int i=0;i<guide.lakes();i++){
            var l=guide.lake(i);
            int x=(int)l.x,z=(int)l.z;
            require(bed(x,z)==null && far.riverWater(x,z)==l.level && far.channelBed(x,z)==ContinentSurface.waterBed(guide,x,z),"lake "+i);
            require(original.floorHeight(x,z)==nativeColumns.floorHeight(x,z),"lake terrain");
            lake++;
        }
        log.accept("river points="+river+" including estuary="+mouth+" lake centers="+lake+" paired native beds="+(checked+lake));
        require(river>0 && mouth>0,"no mouth samples");
    }

    private void inland() {
        int low=0,high=0,min=400,max=-64;
        for(int i=1;i<guide.nx-1 && (low<8 || high<8);i+=8) {
            for(int k=1;k<guide.nz-1;k+=8) {
                int x=(int)(guide.x0+(i+.5)*guide.cell),z=(int)(guide.z0+(k+.5)*guide.cell);
                if(guide.coast(x,z)<384 || guide.nearWater(x,z))continue;
                double lift=guide.lift(x,z);
                if(lift>=50 && high<8)high++;
                else if(lift<4 && low<8)low++;
                else continue;
                int h=nativeColumns.floorHeight(x,z);
                require(bed(x,z)==null && original.floorHeight(x,z)==h,"inland mismatch at "+x+","+z);
                min=Math.min(min,h-1);
                max=Math.max(max,h-1);
            }
        }
        log.accept("paired inland lowland="+low+" mountain="+high+" bed range="+min+".."+max);
    }

    private void islandEdge(int east,int z) {
        for(int relative=-464;relative<=64;relative+=16) {
            int x=east+snapshot.oceanWidth()+relative;
            int floor=nativeColumns.floorHeight(x,z)-1;
            double d=snapshot.sea().distance(x,z);
            if(d<=-416)require(floor==-59,"ocean belt floor");
            if(d>=32 && d<=64)require(floor==original.floorHeight(x,z)-1,"native handoff");
            log.accept(String.format(Locale.ROOT,"outer x=%d distance=%6.1f bed=%3d surface=%3d",x,d,floor,nativeColumns.surfaceHeight(x,z)-1));
        }
    }

    private void blocks(int x,int z) {
        var chunk=level.getChunk(x>>4,z>>4,ChunkStatus.FEATURES,true);
        int water=0,basal=0,lava=0,obsidian=0,solid=0,wet=0,bad=0;
        var pos=new BlockPos.MutableBlockPos();
        for(int a=x&~15;a<(x&~15)+16;a++)for(int b=z&~15;b<(z&~15)+16;b++) {
            require(bed(a,b)!=null && bed(a,b).high()==-59,"not abyss at "+a+","+b);
            for(int y=-64;y<=62;y++) {
                var state=chunk.getBlockState(pos.set(a,y,b));
                if(state.is(Blocks.BEDROCK))basal++;
                if(state.is(Blocks.LAVA))lava++;
                if(state.is(Blocks.OBSIDIAN))obsidian++;
                if(y==-64&&!state.is(Blocks.BEDROCK))bad++;
                if(y<=-59 && !state.isAir() && state.getFluidState().isEmpty())solid++;
                if(y>=-58 && state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource()){
                    wet++;
                    if(y< -54)water++;
                } else if(y>=-58 && bad++<4)log.accept("check "+pos+" "+state);
            }
        }
        log.accept("chunk="+chunk.getPos()+" status="+chunk.getStatus()+" water[-58,-55]="+water+
                " source[-58,62]="+wet+" solid[-64,-59]="+solid+" bedrock="+basal+" lava="+lava+" obsidian="+obsidian+" anomalies="+bad);
        require(water==1024 && basal>=256 && lava==0 && obsidian==0 && solid==1536 && bad==0,"chunk blocks");
    }

    private void far(int x,int z) {
        var maker=DhGroundMaker.of(level);
        int tx=Math.floorDiv(x,128),tz=Math.floorDiv(z,128);
        int count=0;
        for(int t=tx;t<tx+2;t++) {
            var tile=maker.make(t,tz);
            for(int a=0;a<=8;a++)for(int b=0;b<=8;b++) {
                var band=bed(t*128+a*16,tz*128+b*16);
                if(band==null || band.high()!=-59) continue;
                int top=tile.corner(a,b),water=DhGroundWater.cornerTop(tile,a,b);
                require(top==-59 && water==62,"FarMesh "+top+"/"+water);
                count++;
            }
        }
        log.accept("FarMesh tiles="+tx+","+(tx+1)+" z="+tz+" deep corners="+count+" bed=-59 water=62 face="+DhGroundWater.face(62));
        require(count>=81,"insufficient deep corners");
    }

    public boolean tick() {
        try (var ignored=TerrainWorldSnapshot.bind(snapshot)) {
            if(step<=1024) {
                for(int n=0;n<24 && step<=1024;n++)line(step++);
                return false;
            }
            double[] xs=guide.polygonX(),zs=guide.polygonZ();
            int east=0;
            for(int i=1;i<xs.length;i++)if(xs[i]>xs[east])east=i;
            int outer=(int)xs[east]+900,outerZ=(int)zs[east];
            switch(step++){
                case 1025 -> {
                    log.accept("native identical="+legacyMatches+" max step native="+maxShelfDelta+" V9="+maxDelta);
                    require(maxDelta<=4 && previous==-59,"discontinuous ocean");
                    hydro();
                }
                case 1026 -> blocks(x0+1024,z0);
                case 1027 -> blocks(outer,outerZ);
                case 1028 -> far(outer,outerZ);
                case 1029 -> inland();
                case 1030 -> islandEdge((int)xs[east],outerZ);
                default -> {return true;}
            }
            return false;
        }
    }
}
