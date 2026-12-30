package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.network.SoldierSnapshot;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SoldierProxyRenderer {
    private SoldierProxyRenderer(){}
    private static final Int2ObjectOpenHashMap<SoldierProxy> group=new Int2ObjectOpenHashMap<>();
    private static final BufferBuilder buffer=new BufferBuilder(32768);
    private static final Matrix4f pose=new Matrix4f();
    private static final FrustumIntersection frustum=new FrustumIntersection();
    private static ClientLevel world;
    private static int generation;
    private static long last;

    public static void receive(SoldierSnapshot packet){
        var mc=Minecraft.getInstance();
        var l=mc.level;
        if(l==null || !packet.world().equals(l.dimension().location()))return;
        if(l!=world || l.getGameTime()-last>15)group.clear();
        world=l;
        last=l.getGameTime();
        generation++;
        for(int i=0;i<packet.ids().length;i++){
            int id=packet.ids()[i];
            var proxy=group.get(id);
            if(proxy==null){proxy=new SoldierProxy(id);group.put(id,proxy);}
            proxy.update(packet,packet.samples()[i],last+(double)mc.getFrameTime(),generation);
        }
        group.values().removeIf(proxy->proxy.generation!=generation);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel()==world){world=null;group.clear();}
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(group.isEmpty() || world!=Minecraft.getInstance().level || ShaderPipelineCompat.shadowPass())return;
        if(world.getGameTime()-last>15){group.clear();return;}
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY)FarFxDepth.request();
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_ENTITIES)
            draw(e.getPoseStack().last().pose(),e.getProjectionMatrix(),e.getCamera().getPosition(),e.getPartialTick(),false);
    }

    public static void draw(Matrix4f view,Matrix4f projection,Vec3 eye,float partial,boolean heat){
        var mc=Minecraft.getInstance();
        if(group.isEmpty() || world!=mc.level || mc.player==null || FarFxDepth.soldier==null)return;
        double now=world.getGameTime()+(double)partial;
        if(now-last>16)return;
        // Keep the camera side planes, extending only the far plane past the terrain view distance.
        frustum.set(new Matrix4f(projection).m22(-1f).mul(RenderSystem.getModelViewMatrix()).mul(view),false);
        float light=mc.player.hasEffect(MobEffects.NIGHT_VISION)?1f:1f-world.getSkyDarken()*.05f;
        boolean begun=false;
        for(var proxy:group.values()){
            if(world.getEntity(proxy.id)!=null)continue;
            double f=proxy.fraction(now);
            float x=(float)(Mth.lerp(f,proxy.x0,proxy.x)-eye.x);
            float y=(float)(Mth.lerp(f,proxy.y0,proxy.y)-eye.y);
            float z=(float)(Mth.lerp(f,proxy.z0,proxy.z)-eye.z);
            if(x*x+y*y+z*z>640*640 || !frustum.testSphere(x,y+.8f,z,1.9f))continue;
            if(!begun){buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);begun=true;}
            float a=(float)Math.toRadians(proxy.yaw0+f*proxy.turn);
            pose.set(view).translate(x,y,z).rotateY(-a);
            int cloth=(proxy.flags&1)==0?0x877957:0x596d48;
            int poseId=(proxy.flags>>5)&3;
            boolean flat=poseId==2, low=poseId==1;
            float scale=light*(.88f+.016f*((proxy.flags>>1)&15));
            float head=flat?.43f:low?1.48f:1.84f, hip=flat?.1f:low?.55f:.86f;
            box(pose,0,head-.16f,flat?.65f:.04f,.34f,.32f,.34f,cloth,scale,heat);
            box(pose,0,flat?.21f:(hip+head-.32f)/2,flat?.15f:0,.54f,flat?.34f:head-.32f-hip,
                    flat?.69f:.35f,cloth,.93f*scale,heat);
            for(int i=-1;i<=1;i+=2)
                box(pose,i*.135f,flat?.135f:hip/2,flat?-.60f:i*.065f,.2f,flat?.23f:hip,
                        flat?.82f:.24f,cloth,.71f*scale,heat);
            if(now<proxy.flash)box(pose,-.19f,head-.26f,flat?1.35f:.92f,.15f,.14f,.23f,0xffed9c,1,false);
        }
        if(!begun)return;
        try(var state=new WorldRenderState(false)){
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            FarFxDepth.soldierShader();
            BufferUploader.drawWithShader(buffer.end());
        }
    }

    private static final int[] corners={0,1,5,4, 2,6,7,3, 0,2,3,1, 4,5,7,6, 0,4,6,2, 1,3,7,5};
    private static final float[] shade={.65f,1,.82f,.95f,.76f,.88f};
    private static void box(Matrix4f mat,float x,float y,float z,float w,float h,float d,int rgb,float light,boolean heat){
        for(int face=0;face<6;face++){
            float k=light*shade[face];
            int r=heat?223:(int)((rgb>>16)*k),g=heat?223:(int)(((rgb>>8)&255)*k),b=heat?223:(int)((rgb&255)*k);
            for(int j=0;j<4;j++){
                int bits=corners[face*4+j];
                buffer.vertex(mat,x+((bits&1)-.5f)*w,y+(((bits>>1)&1)-.5f)*h,z+((bits>>2)-.5f)*d)
                        .color(r,g,b,255).endVertex();
            }
        }
    }
}

final class SoldierProxy {
    final int id;
    int generation,flags;
    double x0,y0,z0,x,y,z,stamp=Double.NaN,flash;
    float yaw0,turn;
    SoldierProxy(int id){this.id=id;}
    double fraction(double now){return Mth.clamp((now-stamp)/SoldierSnapshot.INTERVAL,0,1);}
    void update(SoldierSnapshot p,long sample,double now,int next){
        double f=fraction(now);
        x0=Mth.lerp(f,x0,x); y0=Mth.lerp(f,y0,y); z0=Mth.lerp(f,z0,z);
        yaw0=Mth.wrapDegrees(yaw0+(float)f*turn);
        x=p.x()+SoldierSnapshot.offset(sample,0);
        y=p.y()+SoldierSnapshot.offset(sample,1);
        z=p.z()+SoldierSnapshot.offset(sample,2);
        float yaw=SoldierSnapshot.yaw(sample);
        if(Double.isNaN(stamp) || Mth.lengthSquared(x-x0,y-y0,z-z0)>16*16){
            x0=x;y0=y;z0=z;yaw0=yaw;
        }
        turn=Mth.wrapDegrees(yaw-yaw0);
        stamp=now;generation=next;
        flags=(int)(sample>>>56);
        if((flags&128)!=0)flash=now+1.6;
    }
}
