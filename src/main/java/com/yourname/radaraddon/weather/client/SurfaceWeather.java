package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.WorldLighting;
import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import java.nio.FloatBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;

/** Rolling top-face cache. At most 256 loaded-only columns/tick. No block writes, water ticks or save data. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SurfaceWeather {
    public static final int SIZE=64;
    // x/z tags disambiguate recycled slots while the camera moves. Height and material
    // are sampled once per stripe and shared by the light pass, the water grid and the directional horizon.
    private static final FloatBuffer GRID=BufferUtils.createFloatBuffer(SIZE*SIZE*4);
    private static int revision,waterCells;
    public static boolean water(){return waterCells>0;}
    private static int anchorX,anchorZ;
    private static boolean mapped;
    public static int revision(){return revision;}
    public static FloatBuffer grid(){return GRID;}
    public static boolean local(ClientLevel level){return live && world==level;}
    public static boolean mapped(ClientLevel level){return local(level) && mapped;}
    public static float wetness(){return (float)wet;}
    public static float waves(){return (float)longWave;}
    public static float rain(){return (float)LOCAL.rain;}
    public static float mist(){return (float)LOCAL.lowMist;}
    private static void invalidate(){
        if(!mapped)return;
        mapped=false;waterCells=0;
        for(int k=1;k<GRID.capacity();k+=4)GRID.put(k,0);
        revision++;
    }
    private static final WeatherSample LOCAL=new WeatherSample(),PAST=new WeatherSample();
    private static final RainSurface HIT=new RainSurface();
    private static final BlockPos.MutableBlockPos POS=new BlockPos.MutableBlockPos();
    private static final StormCell CELL=new StormCell();
    private static ClientLevel world;
    private static double wet,swell,beads,frost,speed,longWave;
    private static int stripe;
    private static boolean live;
    private SurfaceWeather(){}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){reset(null);}
    private static void reset(ClientLevel l){
        live=false;world=l;beads=frost=wet=swell=0;
        invalidate();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();var l=mc.level;
        if(l!=world)reset(l);
        if(l==null || mc.isPaused() || mc.player==null)return;
        boolean lighting=WorldLighting.enabled(l);
        live=RegionalWeatherAccess.enabled(l)&&WeatherConfig.surfaces()&&(lighting||RegionalPrecipitationRenderer.active());
        if(!live){beads=frost=0;invalidate();return;}
        var p=mc.gameRenderer.getMainCamera().getPosition();
        long t=l.getGameTime();
        RegionalWeatherAccess.sample(l,0,p.x,p.z,LOCAL);
        if(lighting){
            wet=Atmosphere.memory(t,p.x,p.z,LOCAL,false,PAST);
            swell=Atmosphere.memory(t,p.x,p.z,LOCAL,true,PAST);
            CELL.locate(t,0,p.x,p.z);
            longWave=Atmosphere.sat(swell+CELL.local(p.x,p.z)*.6);
        }
        int cx=(int)Math.floor(p.x),cz=(int)Math.floor(p.z);
        Object seat=mc.player.isPassenger()?VsPhysics.mountedShip(mc.player):null;
        speed=seat==null?0:VsPhysics.linearVelocity(seat).length();
        var here=RegionalWeatherAccess.loaded(l,cx,cz);
        boolean exposed=here!=null && here.getHeight(Heightmap.Types.MOTION_BLOCKING,cx&15,cz&15)<p.y
                &&here.getNoiseBiome(cx>>2,((int)Math.floor(p.y))>>2,cz>>2).value()
                .getPrecipitationAt(POS.set(p.x,p.y,p.z))==Biome.Precipitation.RAIN;
        beads=seat==null?0:Math.max(0,Math.min(1,beads*.94+(exposed?.12*Atmosphere.rain(LOCAL,p.y):0)));
        double icing=Atmosphere.cloud(LOCAL,p.y)*Atmosphere.sat(-Atmosphere.temperature(LOCAL,l.getDayTime(),p.y,l.getSeaLevel())/6);
        frost=seat==null?0:Atmosphere.sat(frost+(icing>.1?.003*icing:-.0015));
        if(!lighting || p.y>l.getMaxBuildHeight()+36 || p.y<l.getMinBuildHeight()){
            invalidate();return;
        }
        if(Math.abs(cx-anchorX)>=SIZE/2 || Math.abs(cz-anchorZ)>=SIZE/2)invalidate();
        anchorX=cx;anchorZ=cz;
        // The economy tier keeps the old 128-column tick budget.
        int mask=com.yourname.radaraddon.dhground.DhGroundConfig.lightingQuality()==0?31:15;
        stripe=(stripe+1)&mask;
        for(int z=cz-32;z<cz+32;z++)if((z&mask)==stripe)
            for(int x=cx-32;x<cx+32;x++)sample(l,p,x,z);
        mapped=true;
        revision++;
    }
    private static void sample(ClientLevel l,Vec3 p,int x,int z){
        int i=((x&63)+((z&63)<<6))*4;
        if(GRID.get(i+1)==3)waterCells--;
        GRID.put(i+1,0);
        var c=RegionalWeatherAccess.loaded(l,x,z);if(c==null)return;
        int h=c.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15)+1;
        if(h<=l.getMinBuildHeight())return;
        // Keep the opaque roof even for dry columns or high trees.
        GRID.put(i,h);GRID.put(i+1,-1);GRID.put(i+2,x&1023);GRID.put(i+3,z&1023);
        if((wet<.02 && Math.abs(h-l.getSeaLevel())>2) || Math.abs(h-p.y)>19 || !HIT.read(l,c,x,z,x+.5,z+.5,h))return;
        var state=c.getBlockState(POS.set(x,h-1,z));
        boolean water=HIT.kind==RainImpactPool.WATER;
        if(water){
            if(!state.getFluidState().isSource() || !state.is(net.minecraft.world.level.block.Blocks.WATER)
                    || Math.abs(h-l.getSeaLevel())>2)return;
            GRID.put(i+1,3);waterCells++;
        }else{
            if(wet<.02 || c.getNoiseBiome(x>>2,h>>2,z>>2).value().getPrecipitationAt(POS)!=Biome.Precipitation.RAIN)return;
            if(state.is(BlockTags.LEAVES) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS)){
                if(RegionalPrecipitationRenderer.active() && l.random.nextInt(36)==0 && l.random.nextFloat()<wet){
                    int sx=x+(l.random.nextBoolean()?1:-1);
                    if((sx>>4)==(x>>4) && c.getHeight(Heightmap.Types.MOTION_BLOCKING,sx&15,z&15)<h-2)
                        l.addParticle(ParticleTypes.FALLING_WATER,x+.5+(sx-x)*.57,h-.32,z+.5,0,0,0);
                }
                return;
            }
            if(state.hasBlockEntity() || !state.canOcclude() || Math.abs(HIT.height-h)>.04)return;
            GRID.put(i+1,state.is(BlockTags.DIRT)?2:1);
        }
        GRID.put(i,(float)(HIT.height-.012));

    }
    @SubscribeEvent public static void cockpit(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(!live||world==null||(beads<.04 && frost<.04)||mc.screen!=null||mc.options.hideGui||!mc.options.getCameraType().isFirstPerson()
                ||!RegionalPrecipitationRenderer.active())return;
        int w=e.getWindow().getGuiScaledWidth(),h=e.getWindow().getGuiScaledHeight();
        var g=e.getGuiGraphics();
        double t=(Math.floorMod(world.getGameTime(),1200)+e.getPartialTick())/1200.;
        if(frost>.04){
            int edge=Math.max(1,(int)(Math.min(w,h)*.065*frost));
            for(int j=0;j<edge;j++){
                int color=((int)(frost*103*(edge-j)/edge)<<24)|0xb7dbea;
                g.fill(j,j,w-j,j+1,color);g.fill(j,h-j-1,w-j,h-j,color);
                g.fill(j,j+1,j+1,h-j-1,color);g.fill(w-j-1,j+1,w-j,h-j-1,color);
            }
        }
        for(int i=0;i<46*beads;i++){
            double a=i*2.39996;
            double age=t*(8+i%8)+.387*i;age-=Math.floor(age);
            double radial=.16+.32*((i*37)%47)/47.+age*.16*Math.min(1,speed*.013);
            int px=(int)(w*(.5+Math.cos(a)*radial)),py=(int)(h*(.5+Math.sin(a)*radial)+age*10);
            int alpha=(int)(Math.sin(age*Math.PI)*83*beads);
            g.fill(px,py,px+2,py+2,(alpha<<24)|0x304152);
            g.fill(px,py,px+1,py+1,(alpha<<24)|0xe3f6ff);
        }
    }
}
