package com.yourname.radaraddon.farshell.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.ShellPass;
import com.yourname.radaraddon.farshell.*;
import com.yourname.radaraddon.campaign.client.GroundScene;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.FrustumIntersection;

@Mod.EventBusSubscriber(value=Dist.CLIENT,modid="radaraddon")
public final class ShellClient {
    private static final Map<Long,ShellTemplate> models=new HashMap<>();
    private static final Map<Integer,ShellInstance> active=new LinkedHashMap<>();
    static final IntOpenHashSet queued=new IntOpenHashSet();
    private static final Queue<ShellGpu> retired=new ArrayDeque<>();
    private static final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16),r->{Thread t=new Thread(r,"radar-shell-cells");t.setDaemon(true);return t;});
    private static ClientLevel world;
    private static final Matrix4f transform=new Matrix4f();
    private ShellClient(){}
    public static void drawn(Entity e){if(!active.isEmpty()&&e.level()==world)queued.add(e.getId());}
    private static void release(ShellGpu g){if(g!=null){if(RenderSystem.isOnRenderThread())g.close();else retired.add(g);}}
    private static void dispose(){while(!retired.isEmpty())retired.remove().close();}
    private static void remove(int token){
        ShellInstance old=active.remove(token);
        if(old==null)return;
        if(old.contact!=null)FarTargets.drop(world,old.id);
        release(old.own);
        if(--old.model.users==0){release(old.model.gpu);models.remove(old.model.hash,old.model);}
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){
        if(event.getLevel()==world)clear();
    }
    private static void clear(){
        GroundScene.clear();
        for(var m:models.values())release(m.gpu);
        for(var s:active.values())release(s.own);
        models.clear();active.clear();queued.clear();worker.getQueue().clear();world=null;
        if(RenderSystem.isOnRenderThread()){dispose();ShellTrails.close();}
        else RenderSystem.recordRenderCall(()->{dispose();ShellTrails.close();});
    }
    public static void ground(GroundImage image){
        ClientLevel level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().location().equals(image.dimension()))return;
        if(world!=level){clear();world=level;}
        GroundScene.accept(image,level.getGameTime());
    }
    public static void accept(ShellPacket p){
        ClientLevel level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().location().equals(p.dimension))return;
        if(world!=level){clear();world=level;}
        switch(p.op){
            case ShellPacket.MESH,ShellPacket.CELLS -> {
                if(models.size()<FarTargets.LIMIT+4)models.putIfAbsent(p.hash,new ShellTemplate(p));
            }
            case ShellPacket.SPAWN -> {
                var m=models.get(p.hash);
                if(m==null||active.size()>=FarTargets.LIMIT&&!active.containsKey(p.token))return;
                var s=new ShellInstance(p,m);
                remove(p.token);
                active.put(p.token,s);
            }
            case ShellPacket.DAMAGE -> {
                var s=active.get(p.token);
                if(s!=null&&s.model.shape!=null){
                    s.lost.or(p.lost);s.pending=null;s.dirty=true;s.revision++;
                }
            }
            case ShellPacket.POSE -> {
                for(var pose:p.poses){
                    var s=active.get(pose.token());
                    if(s!=null)s.pose(level,pose);
                }
            }
            case ShellPacket.REMOVE -> remove(p.token);
        }
    }
    private static void bake(ShellInstance s,boolean own){
        var m=s.model;
        if(worker.getQueue().remainingCapacity()==0||m.shape==null)return;
        if(own?s.building:m.building)return;
        if(own)s.building=true;else m.building=true;
        var lost=own?(BitSet)s.lost.clone():new BitSet();
        int rev=s.revision;
        worker.execute(()->{
            var a=m.shape;
            ShellMesh mesh;
            try{mesh=ShellMesh.bake(a.sx,a.sy,a.sz,a.xyz,a.colors,lost);}
            catch(IllegalArgumentException tooLarge){
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Shell {} exceeded face limit",m.hash,tooLarge);
                mesh=new ShellMesh(a.sx,a.sy,a.sz,new int[0]);
            }
            var result=mesh;
            Minecraft.getInstance().execute(()->{
                if(own){
                    s.building=false;
                    if(active.get(s.token)!=s||rev!=s.revision)return;
                    s.pending=result;
                }else if(models.get(m.hash)==m){m.mesh=result;m.building=false;}
            });
        });
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void stage(RenderLevelStageEvent e){
        // Shader packs may skip vanilla sky. In that case begin before block entities instead.
        boolean sky=e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY;
        if(sky || (e.getStage()==RenderLevelStageEvent.Stage.AFTER_ENTITIES && GroundScene.active() && !GroundScene.inPass())){
            if(sky)queued.clear();
            var level=Minecraft.getInstance().level;
            if(level!=null)GroundScene.begin(e.getProjectionMatrix(),level.getGameTime(),GroundScene.active()&&ShellPass.available());
            if(!active.isEmpty()||GroundScene.active())FarFxDepth.request();
        }
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        dispose();
        try{
            if((!active.isEmpty()||GroundScene.active())&&Minecraft.getInstance().level==world)ShellPass.draw(e);
        }finally{GroundScene.end();}
    }
    public static void draw(RenderLevelStageEvent e,ShaderInstance shader,Matrix4f view,Matrix4f projection){
        var mc=Minecraft.getInstance();
        var eye=e.getCamera().getPosition();
        double time=world.getGameTime()+e.getPartialTick();
        var frustum=new FrustumIntersection(new Matrix4f(projection).mul(view));
        shader.safeGetUniform("Light").set(.31f+.69f*world.getSkyDarken(e.getPartialTick()));
        int uploads=2;
        ShellTrails.begin();
        GroundScene.draw(eye,time,shader,view,projection,frustum);
        for(var s:active.values()){
            if(s.latest==null)continue;
            if("vs".equals(s.kind) && com.yourname.radaraddon.dhground.client.VesselRenderer.suppressShell(s.id))continue;
            if("create".equals(s.kind) && com.yourname.radaraddon.dhground.client.VesselRenderer.replacesPart(s.entity))continue;
            var m=s.model;
            if(s.dirty){
                if(s.pending!=null&&uploads>0){
                    release(s.own);
                    s.own=s.pending.count()==0?null:new ShellGpu(s.pending);
                    s.empty=s.own==null;s.pending=null;s.dirty=false;uploads--;
                }else if(s.pending==null)bake(s,true);
            }
            if(m.gpu==null&&m.mesh==null)bake(s,false);
            if(m.gpu==null&&m.mesh!=null&&m.mesh.count()>0&&uploads>0){
                m.gpu=new ShellGpu(m.mesh);m.mesh=null;uploads--;
            }
            var gpu=s.own==null?m.gpu:s.own;
            if(s.empty||gpu==null)continue;
            Vec3 p=s.position(time);
            float x=(float)(p.x-eye.x),y=(float)(p.y-eye.y),z=(float)(p.z-eye.z);
            double dist=x*x+y*y+z*z;
            if(dist>2500*2500||!frustum.testSphere(x,y,z,.5f*(gpu.sx+gpu.sy+gpu.sz)))continue;
            if(m.shape==null&&(s.latest.flags()&2)!=0)ShellTrails.smoke(x,y+gpu.sy*.3f,z,time+s.token);
            boolean nativeBody=s.ready(mc,dist);
            ShellTrails.rotor(s,x,y,z,time,dist,nativeBody);
            if(nativeBody)continue;
            if(s.visual==GroundImage.TANK && s.lost.isEmpty()){
                s.lod=GroundScene.tank(x,y,z,gpu.sy*.5f,s.orientation(time),s.faction,s.lod,
                        Math.sqrt(dist),time,shader,view,projection);
                continue;
            }
            transform.set(view).translate(x,y,z).rotate(s.orientation(time));
            gpu.draw(shader,transform,projection);
            if(m.shape!=null)ShellTrails.add(s,gpu,x,y,z,time);
        }
        ShellTrails.finish(shader,view,projection);
    }
}
