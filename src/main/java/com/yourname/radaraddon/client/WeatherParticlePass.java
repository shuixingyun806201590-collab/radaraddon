package com.yourname.radaraddon.client;

import java.util.WeakHashMap;
import java.util.Map;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.cloud.CloudPrefixVolume;
import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/** Native weapon particle animation, rendered once after clouds with distance-dependent cloud transport. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="radaraddon",value=net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class WeatherParticlePass {
    private static final Map<Particle,WeatherParticleStamp> TRACKED=new WeakHashMap<>();
    private static final ImmediateMeshGuard MESH=new ImmediateMeshGuard("weatherWeaponParticles",262144);
    private static Particle[] queue=new Particle[4096];
    private static double[] distances=new double[4096];
    private static int size;
    private static long frame;
    private static boolean drawing;
    private WeatherParticlePass() {}
    public static void mark(Particle p) {
        if(p instanceof SingleQuadParticle) TRACKED.put(p,new WeatherParticleStamp());
    }
    public static void beginFrame() { clearQueue();frame++; }
    public static boolean active() { return CumulusRenderer.active() && CloudPrefixVolume.supported() && FarFxDepth.particleReady()
        && !ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass(); }
    public static boolean defer(Particle p) {
        if(drawing || !RenderSystem.isOnRenderThread() || !active())return false;
        WeatherParticleStamp stamp=TRACKED.get(p);
        if(stamp==null)return false;
        ParticleRenderType type=p.getRenderType();
        if(type!=ParticleRenderType.PARTICLE_SHEET_OPAQUE && type!=ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT
            && type!=ParticleRenderType.PARTICLE_SHEET_LIT && type!=ParticleWaterSheet.BULKY_OPAQUE)return false;
        if(stamp.frame!=frame){
            if(size==queue.length){
                // Rare burst-time growth; the steady frame reuses both arrays.
                queue=java.util.Arrays.copyOf(queue,size*2);distances=java.util.Arrays.copyOf(distances,size*2);
            }
            stamp.frame=frame;queue[size++]=p;
        }
        var mc=Minecraft.getInstance();
        double range=FarParticleCull.trueRange(p,mc.gameRenderer.getMainCamera().getPosition());
        double extent=((SingleQuadParticle)p).getQuadSize(mc.getFrameTime())*1.5;
        CloudPrefixVolume.request(range+Math.abs(extent)+64);return true;
    }
    public static boolean ownsThisFrame(Particle p) {
        WeatherParticleStamp stamp=TRACKED.get(p);return stamp!=null&&stamp.frame==frame;
    }
    public static boolean tracked(Particle p) { return active() && TRACKED.containsKey(p); }
    @net.minecraftforge.eventbus.api.SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void fallback(RenderLevelStageEvent event) {
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL && !CumulusRenderer.active()
                && !ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass()) draw(event);
    }
    public static boolean drawing() { return drawing; }
    public static void draw(RenderLevelStageEvent event) {
        if(size==0)return;
        if(!MESH.tryEnter())return;
        if(!FarEffectView.begin(event)){MESH.exit();return;}
        try(WorldRenderState state=new WorldRenderState(false)){
            var mc=Minecraft.getInstance();var camera=event.getCamera().getPosition();
            for(int i=0;i<size;i++){
                Particle p=queue[i];FarParticleCull.restoreOne(p);
                var box=p.getBoundingBox();
                double x=(box.minX+box.maxX)*.5-camera.x,y=(box.minY+box.maxY)*.5-camera.y,z=(box.minZ+box.maxZ)*.5-camera.z;
                distances[i]=x*x+y*y+z*z;
            }
            // In-place heapsort: far-to-near without comparator/TimSort scratch allocation.
            for(int i=size/2-1;i>=0;i--)sift(i,size);
            for(int end=size-1;end>0;end--){swap(0,end);sift(0,end);}
            mc.getMainRenderTarget().bindWrite(false);
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
            RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_PARTICLES);
            FarFxDepth.particleShader(true);
            var buffer=MESH.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.PARTICLE);
            drawing=true;
            for(int i=0;i<size;i++)if(queue[i].isAlive())queue[i].render(buffer,event.getCamera(),event.getPartialTick());
            // Particle mixins may restore the write mask while building their vertices.
            RenderSystem.depthMask(false);
            MESH.drawIfBuilding();
        } finally {
            drawing=false;MESH.discardQuiet();MESH.exit();FarEffectView.end();clearQueue();
        }
    }
    private static void sift(int root,int end){
        while(root*2+1<end){int child=root*2+1;
            if(child+1<end&&distances[child+1]<distances[child])child++;
            if(distances[root]<=distances[child])return;
            swap(root,child);root=child;
        }
    }
    private static void swap(int a,int b){Particle p=queue[a];queue[a]=queue[b];queue[b]=p;double d=distances[a];distances[a]=distances[b];distances[b]=d;}
    private static void clearQueue(){java.util.Arrays.fill(queue,0,size,null);size=0;}
    public static void clear(){clearQueue();TRACKED.clear();drawing=false;}
}
