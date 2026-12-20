package com.yourname.radaraddon.weather.client;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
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
import org.joml.Matrix4f;

/** Rolling top-face cache. 128 loaded-only columns/tick. No block writes, water ticks or save data. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SurfaceWeather {
    private static final int N=32;
    private static final int[] X=new int[N*N],Z=new int[N*N],KIND=new int[N*N];
    private static final float[] Y=new float[N*N],POOL=new float[N*N];
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(196608));
    private static final WeatherSample LOCAL=new WeatherSample(),PAST=new WeatherSample();
    private static final RainSurface HIT=new RainSurface();
    private static final BlockPos.MutableBlockPos POS=new BlockPos.MutableBlockPos();
    private static final StormCell CELL=new StormCell();
    private static ClientLevel world;
    private static double wet,swell,beads,frost,windX,windZ,speed,longWave,slant;
    private static int stripe;
    private static boolean live;
    private SurfaceWeather(){}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){reset(null);}
    private static void reset(ClientLevel l){
        live=false;world=l;beads=frost=wet=swell=0;
        java.util.Arrays.fill(KIND,0);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();var l=mc.level;
        if(l!=world)reset(l);
        if(l==null || mc.isPaused() || mc.player==null)return;
        live=RegionalWeatherAccess.enabled(l)&&WeatherConfig.surfaces()&&RegionalPrecipitationRenderer.active();
        if(!live){beads=frost=0;return;}
        var p=mc.gameRenderer.getMainCamera().getPosition();
        long t=l.getGameTime();
        RegionalWeatherAccess.sample(l,0,p.x,p.z,LOCAL);
        wet=Atmosphere.memory(t,p.x,p.z,LOCAL,false,PAST);
        swell=Atmosphere.memory(t,p.x,p.z,LOCAL,true,PAST);
        windX=Atmosphere.windX(t,p.x,p.z,p.y,LOCAL);windZ=Atmosphere.windZ(t,p.x,p.z,p.y,LOCAL);
        slant=Math.tanh(-windZ/(1+Math.abs(windX)))*.36;
        CELL.locate(t,0,p.x,p.z);
        longWave=Atmosphere.sat(swell+CELL.local(p.x,p.z)*.6);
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
        if(p.y>l.getMaxBuildHeight()+20 || (wet<.02 && Math.abs(p.y-l.getSeaLevel())>20))return;
        stripe=(stripe+1)&7;
        for(int z=cz-16;z<cz+16;z++)if((z&7)==stripe)
            for(int x=cx-16;x<cx+16;x++)sample(l,p,x,z);
    }
    private static void sample(ClientLevel l,Vec3 p,int x,int z){
        int i=(x&31)+((z&31)<<5);
        KIND[i]=0;
        var c=RegionalWeatherAccess.loaded(l,x,z);if(c==null)return;
        int h=c.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15)+1;
        if(Math.abs(h-p.y)>19 || !HIT.read(l,c,x,z,x+.5,z+.5,h))return;
        var state=c.getBlockState(POS.set(x,h-1,z));
        boolean water=HIT.kind==RainImpactPool.WATER;
        if(water){
            if(!state.getFluidState().isSource() || !state.is(net.minecraft.world.level.block.Blocks.WATER)
                    || Math.abs(h-l.getSeaLevel())>2)return;
            var biome=c.getNoiseBiome(x>>2,h>>2,z>>2);
            if(!biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN))return;
            KIND[i]=3;
        }else{
            if(wet<.02 || c.getNoiseBiome(x>>2,h>>2,z>>2).value().getPrecipitationAt(POS)!=Biome.Precipitation.RAIN)return;
            if(state.is(BlockTags.LEAVES) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS)){
                if(l.random.nextInt(36)==0 && l.random.nextFloat()<wet){
                    int sx=x+(l.random.nextBoolean()?1:-1);
                    if((sx>>4)==(x>>4) && c.getHeight(Heightmap.Types.MOTION_BLOCKING,sx&15,z&15)<h-2)
                        l.addParticle(ParticleTypes.FALLING_WATER,x+.5+(sx-x)*.57,h-.32,z+.5,0,0,0);
                }
                return;
            }
            if(state.hasBlockEntity() || !state.canOcclude() || Math.abs(HIT.height-h)>.04)return;
            KIND[i]=state.is(BlockTags.DIRT)?2:1;
            double patch=.46+.21*Math.sin(.67*x+.39*z)+.23*Math.cos(.43*z-.24*x);
            POOL[i]=(float)(patch+.18*((PrecipitationLayout.hash(x,z)>>>8)&255)/255.);
        }
        X[i]=x;Z[i]=z;Y[i]=(float)HIT.height;
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !live || world==null
                || !RegionalPrecipitationRenderer.active() || e.getCamera().getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE)return;
        Vec3 eye=e.getCamera().getPosition();
        double time=(Math.floorMod(world.getGameTime(),1200)+e.getPartialTick())*Math.PI/600;
        float day=.28f+.72f*world.getSkyDarken(e.getPartialTick());
        Matrix4f mat=e.getPoseStack().last().pose();
        VertexConsumer out=BUFFERS.getBuffer(WeatherLayer.FILM);
        for(int i=0;i<N*N;i++){
            if(KIND[i]==0)continue;
            double x=X[i]+.5-eye.x,z=Z[i]+.5-eye.z,y=Y[i]-eye.y;
            double fade=Atmosphere.sat((240-x*x-z*z)/100);
            if(fade<=0 || y>0 || y< -19)continue;
            if(KIND[i]==3){
                double wave=Math.sin(X[i]*.61+Z[i]*.33+time*14)+.51*Math.sin(X[i]*.25-Z[i]*.83+time*21);
                double crest=Atmosphere.sat((wave-1.22+longWave*.72)*1.8);
                if(crest<=0)continue;
                double amp=crest*longWave;
                patch(out,mat,x,y+.12*amp,z,.19,.5,0xc9eafa,(int)(145*fade*amp*day),slant);
                patch(out,mat,x-.09,y+.018,z,.36,.47,0x8abace,(int)(68*fade*amp*day),slant);
            }else if(wet>.02){
                boolean dirt=KIND[i]==2;
                patch(out,mat,x,y,z,.5,.5,dirt?0x291a0e:0x07172a,(int)(fade*wet*(dirt?96:64)),0);
                double pool=Atmosphere.sat((POOL[i]+wet-1.18)*2.4);
                if(pool<=0)continue;
                double gleam=.28+.72*(1-Math.min(1,Math.abs(y)/Math.max(1,Math.hypot(x,z))));
                double jitter=.025*Math.sin(time*32+X[i]+Z[i]);
                // Unequal strips share their edges and follow a shallow bowl.
                int tint=dirt?0x8a8170:0x99b8ce;
                int alpha=(int)(130*gleam*fade*day*pool);
                patch(out,mat,x,y+.004,z,.46*pool,.17*pool,tint,alpha,.03*pool);
                patch(out,mat,x-.04*pool,y+.004,z-.25*pool,.32*pool,.085*pool,tint,alpha,-.065*pool);
                patch(out,mat,x+.06*pool,y+.004,z+.245*pool,.34*pool,.08*pool,tint,alpha,-.067*pool);
                patch(out,mat,x+.04,y+.008,z+jitter,.31*pool,.018,0xd8f3ff,(int)(99*fade*day*pool),0);
            }
        }
        BUFFERS.endBatch();
    }
    private static void patch(VertexConsumer v,Matrix4f m,double x,double y,double z,double w,double h,int rgb,int a,double skew){
        if(a<2)return;
        int argb=(a<<24)|rgb;
        v.vertex(m,(float)(x-w-skew),(float)y,(float)(z-h)).color(argb).endVertex();
        v.vertex(m,(float)(x-w+skew),(float)y,(float)(z+h)).color(argb).endVertex();
        v.vertex(m,(float)(x+w+skew),(float)y,(float)(z+h)).color(argb).endVertex();
        v.vertex(m,(float)(x+w-skew),(float)y,(float)(z-h)).color(argb).endVertex();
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
