package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.testflight.craft.FlightEffect;
import com.yourname.radaraddon.testflight.craft.EscapeSeat;
import com.yourname.radaraddon.testflight.craft.EscapeMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import java.util.*;

/** Render one batch for all seats and wrecks. No vanilla particles, chunk lookups or entity tracking required. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class EscapeEffects {
    private static final int WHITE=0,BLACK=1,FLAME=2,FLASH=3,FIREBALL=4;
    private static final String[] NAMES={"newtrailsmokewhite","newtrailsmokeblack","rocketmissiletrail_3","explosionblast","explosionlarge"};
    private static final int[] COUNTS={30,30,8,5,123};
    private static final ResourceLocation[][] FRAMES=new ResourceLocation[NAMES.length][];
    static {
        for(int i=0;i<NAMES.length;i++){
            FRAMES[i]=new ResourceLocation[COUNTS[i]];
            for(int n=0;n<COUNTS[i];n++)FRAMES[i][n]=new ResourceLocation("radaraddon",NAMES[i]+"_"+(n+1));
        }
    }
    private static final ImmediateMeshGuard MESH=new ImmediateMeshGuard("escapeSeat",196608);
    private static final ArrayDeque<EscapeBillow> CLOUD=new ArrayDeque<>();
    private static final ArrayList<EscapeBillow> VISIBLE=new ArrayList<>();
    private static final Matrix4f IDENTITY=new Matrix4f();
    private static final Random RANDOM=new Random();
    private static ClientLevel world;
    private static long clock;
    private static EscapeSeat pilotSeat;
    private static int lastBurn;
    private static void pilotEffects(Minecraft mc){
        if(mc.player==null || !(mc.player.getVehicle() instanceof EscapeSeat seat)
                || seat.level()!=world || seat.launchOrigin()==null){
            pilotSeat=null;
            return;
        }
        var dim=world.dimension().location();
        if(pilotSeat!=seat){
            pilotSeat=seat;
            lastBurn=0;
            if(seat.rideTickIndex()<=EscapeMotion.BURN)
                receive(new FlightEffect(FlightEffect.LAUNCH,dim,seat.launchOrigin(),seat.launchOrigin()));
        }
        int tick=seat.rideTickIndex();
        if(tick>lastBurn && tick<=EscapeMotion.BURN){
            receive(new FlightEffect(FlightEffect.BOOST,dim,seat.getPosition(0),seat.position()));
            lastBurn=tick;
        }
    }
    private static void world(ClientLevel level){
        if(world!=level){CrashAudio.clear();world=level;pilotSeat=null;clock=0;CLOUD.clear();VISIBLE.clear();}
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event){
        if(event.getLevel()==world)world(null);
    }
    @SubscribeEvent public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event){
        world(null);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        world(mc.level);
        if(world==null || mc.isPaused())return;
        clock++;
        CrashAudio.tick(clock);
        pilotEffects(mc);
        CLOUD.removeIf(p->clock-p.birth>p.life);
    }
    private static void add(int style,Vec3 pos,Vec3 drift,int delay,int life,double size){
        if(CLOUD.size()>=1536)CLOUD.removeFirst();
        CLOUD.addLast(new EscapeBillow(style,clock+delay,life,pos,drift,size,
            style==FIREBALL?0:RANDOM.nextDouble()*Math.PI*2));
    }
    private static Vec3 jitter(double width){
        return new Vec3(RANDOM.nextGaussian(),RANDOM.nextGaussian(),RANDOM.nextGaussian()).scale(width);
    }
    public static void receive(FlightEffect effect){
        var mc=Minecraft.getInstance();
        world(mc.level);
        if(world==null || !world.dimension().location().equals(effect.dimension()))return;
        var to=effect.to();
        var from=effect.from();
        if(!Double.isFinite(from.lengthSqr()+to.lengthSqr()))return;
        switch(effect.kind()){
            case FlightEffect.CRITICAL -> CrashAudio.critical();
            case FlightEffect.LAUNCH -> {
                add(FLASH,to,Vec3.ZERO,0,5,2.1);
                for(int i=0;i<13;i++)add(WHITE,to.add(jitter(.22)),jitter(.09).add(0,.05,0),0,34+i,1.6);
                CrashAudio.launch(to,pilotSeat!=null && to.equals(pilotSeat.launchOrigin()));
            }
            case FlightEffect.BOOST -> {
                add(FLAME,to.add(0,-.55,0),new Vec3(0,-.2,0),0,5,.82);
                for(int i=0;i<3;i++)add(WHITE,from.lerp(to,i/3d).add(jitter(.12)),jitter(.027),0,44+i*4,1.15);
            }
            case FlightEffect.SEPARATE -> {
                for(int i=0;i<6;i++)add(WHITE,to.add(jitter(.3)),jitter(.04),0,16,.62);
            }
            case FlightEffect.LIGHT_SMOKE -> {
                int steps=Math.max(1,Math.min(16,(int)Math.ceil(from.distanceTo(to)/2.4)));
                for(int i=0;i<steps;i++){
                    var at=from.lerp(to,(i+.5)/steps);
                    add(WHITE,at.add(jitter(.12)),jitter(.012).add(0,.042,0),0,
                        30+RANDOM.nextInt(10),1.05+RANDOM.nextDouble()*.28);
                }
                if(RANDOM.nextInt(3)==0)add(FLAME,to.add(jitter(.22)),jitter(.13).add(0,-.05,0),0,4,.19);
            }
            case FlightEffect.SMOKE -> {
                // A damaged aircraft still in flight sends a longer segment than a falling wreck.
                int steps=Math.max(1,Math.min(18,(int)Math.ceil(from.distanceTo(to)/1.8)));
                for(int i=0;i<steps;i++){
                    var at=from.lerp(to,(i+.5)/steps);
                    add(BLACK,at.add(jitter(.22)),jitter(.018).add(0,.075,0),0,
                        56+RANDOM.nextInt(20),2.7+RANDOM.nextDouble()*.55);
                }
            }
            case FlightEffect.FALL -> {
                CrashAudio.fall(from,to,clock);
                int steps=Math.max(1,Math.min(9,(int)Math.ceil(from.distanceTo(to)/1.7)));
                for(int i=0;i<steps;i++){
                    var at=from.lerp(to,(i+.5)/steps);
                    add(BLACK,at.add(jitter(.52)),jitter(.028).add(.015,.085,0),0,80+RANDOM.nextInt(32),3+RANDOM.nextDouble());
                }
                add(FLAME,to.add(jitter(.6)),jitter(.04),0,10,2.3);
            }
            case FlightEffect.IMPACT -> {
                CrashAudio.impact(to);
                add(FLASH,to.add(0,2,0),Vec3.ZERO,0,7,15);
                add(FIREBALL,to.add(0,3,0),new Vec3(0,.15,0),0,53,13);
                for(int i=0;i<9;i++){
                    double a=i*2.4;
                    var out=new Vec3(Math.cos(a),.28,Math.sin(a));
                    add(FIREBALL,to.add(out.scale(2.8)),out.scale(.21),i,36,5.5);
                    add(BLACK,to.add(out.scale(4)),out.scale(.12).add(0,.16,0),7+i,128,7);
                }
                for(int i=0;i<24;i++)add(BLACK,to.add(jitter(1.5)).add(0,3,0),
                    jitter(.047).add(.06,.26,0),10+i*2,152,6.8);
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event){
        if(CLOUD.isEmpty() || world!=Minecraft.getInstance().level || ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass())return;
        if(!FarEffectView.weaponStage(event))return;
        boolean late=event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        var mc=Minecraft.getInstance();
        if(!(mc.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas))return;
        if(!MESH.tryEnter())return;
        if(late && !FarEffectView.beginWeapon(event)){MESH.exit();return;}
        int old0=RenderSystem.getShaderTexture(0),old1=RenderSystem.getShaderTexture(1);
        var oldShader=RenderSystem.getShader();
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),write=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int func=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        try{
            var camera=event.getCamera();
            Vec3 eye=camera.getPosition();
            double now=clock+event.getPartialTick();
            VISIBLE.clear();
            for(var p:CLOUD){
                if(now<p.birth || now>=p.birth+p.life)continue;
                p.distance=p.origin.distanceTo(eye);
                if(p.distance<=FlightEffect.RANGE && p.distance>.35)VISIBLE.add(p);
            }
            if(VISIBLE.isEmpty())return;
            VISIBLE.sort(Comparator.comparingDouble((EscapeBillow p)->p.distance).reversed());
            var right=new Vector3f(1,0,0).rotate(camera.rotation());
            var up=new Vector3f(0,1,0).rotate(camera.rotation());
            if(late)FarFxDepth.shader(true,0);
            else RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);RenderSystem.disableCull();
            var mat=late?IDENTITY:event.getPoseStack().last().pose();
            var buffer=MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
            double cap=late?Double.POSITIVE_INFINITY:mc.gameRenderer.getDepthFar()*.85;
            for(var p:VISIBLE){
                double age=now-p.birth,t=age/p.life;
                var frames=FRAMES[p.style];
                var sprite=atlas.getSprite(frames[Math.min(frames.length-1,(int)(t*frames.length))]);
                boolean smoke=p.style<=BLACK;
                var delta=p.origin.add(p.drift.scale(age)).subtract(eye);
                double pull=Math.min(1,cap/Math.max(.01,delta.length()));
                double size=p.size*(smoke?.35+1.05*Math.sqrt(t):.65+.6*Math.sqrt(t));
                size=Math.max(size,p.distance*(p.style>=FLASH?.0045:smoke?.0022:.0015))*pull;
                double angle=p.rotation+(smoke?t*.92:0);
                float cos=(float)(Math.cos(angle)*size),sin=(float)(Math.sin(angle)*size);
                float opacity=(float)Math.min(1,Math.min((1-t)*3,p.distance/2));
                if(smoke)opacity*=.83f;
                for(int i=0;i<4;i++){
                    int a=(i==0||i==3)?-1:1,b=i<2?-1:1;
                    float x=a*cos-b*sin,y=b*cos+a*sin;
                    buffer.vertex(mat,(float)(delta.x*pull)+right.x*x+up.x*y,
                        (float)(delta.y*pull)+right.y*x+up.y*y,(float)(delta.z*pull)+right.z*x+up.z*y)
                        .uv(a<0?sprite.getU0():sprite.getU1(),b<0?sprite.getV1():sprite.getV0())
                        .color(1f,1f,1f,opacity).endVertex();
                }
            }
            MESH.drawIfBuilding();
        }finally{
            MESH.discardQuiet();MESH.exit();
            RenderSystem.setShaderTexture(0,old0);RenderSystem.setShaderTexture(1,old1);
            RenderSystem.setShader(()->oldShader);RenderSystem.depthMask(write);RenderSystem.depthFunc(func);
            if(!depth)RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();
            if(!blend)RenderSystem.disableBlend();
            if(late)FarEffectView.endWeapon();
        }
    }
}
