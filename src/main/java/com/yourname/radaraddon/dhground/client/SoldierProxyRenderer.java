package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.client.SoldierProxyMesh;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.network.SoldierSnapshot;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.campaign.soldier.client.SoldierInstances;
import com.yourname.radaraddon.campaign.soldier.client.SoldierStride;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class SoldierProxyRenderer {
    private SoldierProxyRenderer(){}
    private static final Int2ObjectOpenHashMap<SoldierProxy> group=new Int2ObjectOpenHashMap<>();
    // Only currently tracked client soldiers, for the short overlap between waking and the next snapshot.
    private static final Int2ObjectOpenHashMap<SoldierMob> awake=new Int2ObjectOpenHashMap<>();
    private static final BufferBuilder buffer=new BufferBuilder(32768);
    private static final Matrix4f pose=new Matrix4f();
    private static final ResourceLocation SOLID=new ResourceLocation("minecraft","textures/block/white_wool.png");
    private static final SoldierInstances[] fallback=new SoldierInstances[9];
    private static final Vector3f muzzle=new Vector3f();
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
            proxy.update(packet,packet.samples()[i],Byte.toUnsignedInt(packet.kinds()[i]),last+(double)mc.getFrameTime(),generation);
        }
        group.values().removeIf(proxy->proxy.generation!=generation);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event){
        if(event.getLevel() instanceof ClientLevel && event.getEntity() instanceof SoldierMob s)
            awake.put(SoldierSnapshot.virtualId(s.getUUID()),s);
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event){
        if(event.getLevel() instanceof ClientLevel && event.getEntity() instanceof SoldierMob s)
            awake.remove(SoldierSnapshot.virtualId(s.getUUID()),s);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ClientLevel)awake.values().removeIf(s->s.level()==event.getLevel());
        if(event.getLevel()==world){
            world=null;group.clear();
            RenderSystem.recordRenderCall(()->{
                for(int i=0;i<fallback.length;i++)if(fallback[i]!=null){fallback[i].close();fallback[i]=null;}
            });
        }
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
        SoldierProxyView.cull(frustum,projection,view);
        // The per-instance pose already includes the event camera. Bind an identity global model view.
        try(var state=new WorldRenderState()){
            RenderSystem.setProjectionMatrix(projection,RenderSystem.getVertexSorting());
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            FarFxDepth.soldierShader();
            try{
                SoldierProxyMesh.begin();
                drawVisible(view,eye,now,heat);
                SoldierProxyMesh.prepareNext();
                SoldierInstances.flush(FarFxDepth.soldier);
            }finally{
                SoldierInstances.clear();
                VertexBuffer.unbind();
                if(buffer.building())buffer.end().release();
                mc.gameRenderer.lightTexture().turnOffLightLayer();
            }
        }
    }

    private static void drawVisible(Matrix4f view,Vec3 eye,double now,boolean heat){
        for(var proxy:group.values()){
            var live=proxy.id<0?awake.get(proxy.id):world.getEntity(proxy.id);
            if(live!=null && live.level()==world && !live.isRemoved() && live.shouldRenderAtSqrDistance(live.distanceToSqr(eye)))continue;
            double f=proxy.fraction(now);
            double wx=Mth.lerp(f,proxy.x0,proxy.x),wy=Mth.lerp(f,proxy.y0,proxy.y),wz=Mth.lerp(f,proxy.z0,proxy.z);
            float x=(float)(wx-eye.x),y=(float)(wy-eye.y),z=(float)(wz-eye.z);
            float distance=x*x+y*y+z*z;
            if(distance>SoldierSnapshot.OPTICAL_RANGE*SoldierSnapshot.OPTICAL_RANGE || !frustum.testSphere(x,y+.8f,z,1.9f))continue;
            int stance=(proxy.flags>>5)&3;
            int side=proxy.flags&1;
            int light=heat?0:SoldierProxyLight.sample(world,BlockPos.containing(wx,wy+SoldierProxyLight.eye(stance),wz));
            float yaw=proxy.yaw0+(float)f*proxy.turn;
            pose.set(view).translate(x,y,z).rotateY((180-yaw)*Mth.DEG_TO_RAD);
            proxy.slice=proxy.frame(stance,f,now);
            var mesh=proxy.slice<0?null:SoldierProxyMesh.get(proxy.kind,proxy.slice);
            if(mesh==null && proxy.slice>=SoldierStride.WALK){
                proxy.slice=stance;
                mesh=SoldierProxyMesh.get(proxy.kind,stance);
            }
            boolean ready=mesh!=null && mesh.draw(pose,(proxy.flags>>1)&15,side,light,heat);
            if(!ready){
                proxy.slice=-1;
                int base=stance==3?0:stance;
                int key=base*2+side;
                if(fallback[key]==null){
                    buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    silhouette(base,side,0,false);
                    fallback[key]=new SoldierInstances(buffer.end());
                }
                fallback[key].append(pose,light,heat?3:2,SOLID);
            }
            if(proxy.flashing(now)){
                proxy.flashPending=false;
                if(fallback[6]==null){
                    buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    box(0,0,0,.15f,.14f,.23f,0xffed9c,0,true);
                    fallback[6]=new SoldierInstances(buffer.end());
                }
                if(ready)mesh.muzzle(muzzle);
                else muzzle.set(.17f,stance==2?.24f:stance==1?1.02f:1.38f,stance==2?-1.35f:-.97f);
                fallback[6].append(pose.translate(muzzle),0,heat?3:2,SOLID);
            }
        }
    }

    private static void silhouette(int stance,int side,int light,boolean heat){
        boolean flat=stance==2;
        float head=flat?.48f:stance==1?1.48f:1.84f, hip=flat?.1f:stance==1?.55f:.86f;
        int cloth=heat?0xffffff:side==0?0x877957:0x596d48;
        int dark=heat?0xffffff:0x484c43;
        box(0,head-.16f,flat?-.65f:-.04f,.34f,.32f,.34f,cloth,light,heat);
        box(0,head-.04f,flat?-.61f:0,.39f,.14f,.39f,dark,light,heat);
        box(0,flat?.21f:(hip+head-.32f)/2,flat?-.15f:0,.48f,flat?.34f:head-.32f-hip,
                flat?.69f:.35f,cloth,light,heat);
        for(int i=-1;i<=1;i+=2){
            box(i*.135f,flat?.135f:hip/2,flat?.60f:-i*.065f,.2f,flat?.23f:hip,
                    flat?.82f:.24f,cloth,light,heat);
            box(i*.26f,head-.41f,flat?-.61f:-.18f,.16f,flat?.16f:.32f,.48f,cloth,light,heat);
        }
        muzzle.set(.17f,flat?.24f:head-.46f,flat?-1.35f:-.97f);
        box(muzzle.x,muzzle.y,muzzle.z+.42f,.1f,.12f,.85f,dark,light,heat);
    }

    private static final int[] corners={0,1,5,4, 2,6,7,3, 0,2,3,1, 4,5,7,6, 0,4,6,2, 1,3,7,5};
    private static final float[] shade={.65f,1,.82f,.95f,.76f,.88f};
    private static void box(float x,float y,float z,float w,float h,float d,int rgb,int light,boolean emissive){
        for(int face=0;face<6;face++){
            float k=emissive?1:shade[face];
            int r=(int)((rgb>>16)*k),g=(int)(((rgb>>8)&255)*k),b=(int)((rgb&255)*k);
            for(int j=0;j<4;j++){
                int bits=corners[face*4+j];
                buffer.vertex(x+((bits&1)-.5f)*w,y+(((bits>>1)&1)-.5f)*h,z+((bits>>2)-.5f)*d)
                        .color(r,g,b,255).uv(0,0).overlayCoords(emissive?1:0).uv2(light).normal(0,1,0).endVertex();
            }
        }
    }
}

final class SoldierProxyView {
    static void cull(FrustumIntersection frustum,Matrix4f projection,Matrix4f view){
        frustum.set(new Matrix4f(projection).m22(-1f).mul(view),false);
    }
}

final class SoldierProxy {
    final int id;
    int generation,flags,kind,slice=-1;
    double x0,y0,z0,x,y,z,stamp=Double.NaN,flash,raised,phase,step;
    boolean flashPending;
    double walkingUntil;
    boolean flashing(double now){return now<flash || flashPending && now-flash<12;}
    int frame(int stance,double fraction,double now){
        return SoldierStride.frame(stance,now<raised,flashing(now),phase+step*fraction,now<walkingUntil);
    }
    float yaw0,turn;
    SoldierProxy(int id){this.id=id;}
    // The remote ledger walks once a second. Repeated packets between steps must not restart its stride.
    private int interval(){return id<0?20:SoldierSnapshot.INTERVAL;}
    double fraction(double now){return Mth.clamp((now-stamp)/interval(),0,1);}
    void update(SoldierSnapshot p,long sample,int type,double now,int next){
        flags=(int)(sample>>>56);
        generation=next;kind=type;
        if((flags&128)!=0){flash=now+1.6;raised=now+7;flashPending=true;}
        double targetX=p.x()+SoldierSnapshot.offset(sample,0);
        double targetY=p.y()+SoldierSnapshot.offset(sample,1);
        double targetZ=p.z()+SoldierSnapshot.offset(sample,2);
        float yaw=SoldierSnapshot.yaw(sample);
        if(id<0 && !Double.isNaN(stamp) && x==targetX && y==targetY && z==targetZ
                && Math.abs(Mth.wrapDegrees(yaw-yaw0-turn))<.01f)return;
        double f=fraction(now);
        x0=Mth.lerp(f,x0,x); y0=Mth.lerp(f,y0,y); z0=Mth.lerp(f,z0,z);
        yaw0=Mth.wrapDegrees(yaw0+(float)f*turn);
        x=targetX;y=targetY;z=targetZ;
        if(Double.isNaN(stamp) || Mth.lengthSquared(x-x0,y-y0,z-z0)>16*16){
            x0=x;y0=y;z0=z;yaw0=yaw;
            phase=SoldierStride.phase(id);
        }else phase=(phase+step*f)%1;
        double travelled=Math.hypot(x-x0,z-z0);
        step=travelled>.045?travelled/SoldierStride.cycleLength((flags>>5)&3):0;
        walkingUntil=step>0?now+Math.max(15,interval()):0;
        turn=Mth.wrapDegrees(yaw-yaw0);
        stamp=now;
    }
}
