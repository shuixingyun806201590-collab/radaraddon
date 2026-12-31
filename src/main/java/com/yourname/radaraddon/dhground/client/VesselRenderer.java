package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vessel.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.*;
import java.util.BitSet;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class VesselRenderer {
    private static final Long2ObjectLinkedOpenHashMap<VesselView> fleet=new Long2ObjectLinkedOpenHashMap<>();
    private static final LongOpenHashSet hidden=new LongOpenHashSet();
    private static final IntOpenHashSet moving=new IntOpenHashSet();
    private static final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(6),r->{var t=new Thread(r,"vessel-mesh");t.setDaemon(true);t.setPriority(3);return t;});
    private static final DhGroundGlState gl=new DhGroundGlState();
    private static final Matrix4f view=new Matrix4f(), local=new Matrix4f();
    private static final Matrix4f clip=new Matrix4f();
    private static final FrustumIntersection frustum=new FrustumIntersection();
    private static final Vector3f light=new Vector3f(),up=new Vector3f();
    private static ClientLevel world;
    private static final int MEMORY=96<<20;
    static int used,jobs;
    private static int subscribed=-1,uploads;
    private static boolean extended,prepared;
    private VesselRenderer() {}

    public static boolean replacing() { return !hidden.isEmpty(); }
    public static boolean replaces(long ship) { return hidden.contains(ship); }
    public static boolean replacesPart(int entity) { return moving.contains(entity); }
    public static boolean replacesBlock(BlockEntity be) {
        if (hidden.isEmpty() || world==null || be.getLevel()!=world) return false;
        var ship=VsPhysics.clientShipAt(world,be.getBlockPos());
        return ship!=null && replaces(ship.getId());
    }
    private static int effectiveStart() {
        float far=Minecraft.getInstance().gameRenderer.getDepthFar();
        return Math.max(64,Math.min(DhGroundConfig.vsLodSwitchDist(),(int)Math.floor(far-48f)));
    }
    public static boolean suppressShell(long id) {
        if (extended || DhGroundConfig.vsLodQuality()==0 || fleet.containsKey(id)) return true;
        if (world==null || !VsPhysics.isLiveLevel(world)) return true;
        var ship=VsPhysics.clientShip(world,id);
        if (ship==null) return false;
        var at=ship.getRenderTransform().getPositionInWorld();
        var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return eye.distanceToSqr(at.x(),at.y(),at.z())<Math.pow(Math.max(64,effectiveStart()-48),2);
    }
    private static void release(long id) {
        VesselView v=fleet.remove(id);
        hidden.remove(id);
        if (v==null) return;
        for (var p:v.parts.values()) {
            moving.remove(p.data.part());
            p.close();
        }
    }
    static void reset() {
        if (!RenderSystem.isOnRenderThread()) { RenderSystem.recordRenderCall(VesselRenderer::reset); return; }
        while (!fleet.isEmpty()) release(fleet.firstLongKey());
        hidden.clear();
        moving.clear();
        subscribed=-1;
        extended=false; prepared=false;
        world=null;
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if (e.getLevel()==world) reset(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { reset(); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (world!=mc.level) { reset(); world=mc.level; }
        if (world==null || mc.getConnection()==null) return;
        int radius=DhGroundConfig.vsLodQuality()==0 ? 0 : DhGroundConfig.vsLodMaxDist();
        if (subscribed!=radius) {
            if (radius==0) { reset(); world=mc.level; }
            extended=VesselChannel.present(mc.getConnection().getConnection());
            if (extended) VesselChannel.CHANNEL.sendToServer(new VesselSubscription(radius));
            else if (radius>0) RadarAddonNetwork.INSTANCE.sendToServer(new RequestShipLodOccupancyPacket());
            subscribed=radius;
        }
        if (fleet.isEmpty() || world.getGameTime()%10!=0 || !VsPhysics.isLiveLevel(world)) return;
        long now=net.minecraft.Util.getMillis();
        LongOpenHashSet local=null;
        for (long id:fleet.keySet().toLongArray()) {
            VesselView v=fleet.get(id);
            if (!VesselRange.expired(now,v.lastLeaseMs,false)) continue;
            if (local==null) {
                local=new LongOpenHashSet();
                for (var ship:VsPhysics.allShips(world)) local.add(VsPhysics.shipId(ship));
            }
            if (VesselRange.expired(now,v.lastLeaseMs,local.contains(id))) release(id);
        }
    }
    public static void receive(VesselLease lease) {
        if (!extended || world==null) return;
        long now=net.minecraft.Util.getMillis();
        for (long id:fleet.keySet().toLongArray()) {
            if (!VesselRange.renewed(id,lease.ships())) release(id);
        }
        for (long id:lease.ships()) {
            var v=fleet.get(id);
            if (v!=null) v.lastLeaseMs=now;
        }
    }
    public static void receive(VesselPosePacket packet) {
        var v=fleet.get(packet.ship());
        if (v==null || !extended) return;
        var p=v.parts.get(packet.part());
        if (p==null) return;
        if(packet.part()==0)v.lights=packet.lights();
        p.pose.accept(packet.pose(),System.nanoTime());
        if (!p.posed && p.current<0 && p.ready==null) {
            // Snapshot + first pose arrive together. Start the worker without waiting for a draw.
            var root=v.parts.get(0);
            var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double distance=root.pose.position.distance(eye.x,eye.y,eye.z);
            request(p,VesselRange.step(distance,DhGroundConfig.vsLodQuality(),effectiveStart()));
        }
        p.posed=true;
        v.lastLeaseMs=net.minecraft.Util.getMillis();
    }
    public static void receive(VesselSnapshot packet) {
        if (extended) accept(packet,1);
    }
    private static void accept(VesselSnapshot packet,int unit) {
        if (world==null || world!=Minecraft.getInstance().level || subscribed<=0) return;
        long id=packet.ship();
        int part=packet.part();
        if (packet.cells()==null && part==0) { release(id); return; }
        var v=fleet.get(id);
        if (v==null) {
            if (part!=0) return;
            if (fleet.size()>=64) release(fleet.firstLongKey());
            fleet.put(id,v=new VesselView());
        }
        v.lastLeaseMs=net.minecraft.Util.getMillis();
        var old=v.parts.get(part);
        if (old!=null && packet.cells()!=null && packet.yardSig()==old.data.yardSig()
                && packet.revision()==old.data.revision() && old.unit==unit
                && packet.x()==old.data.x() && packet.y()==old.data.y() && packet.z()==old.data.z()) return;
        if (old==null && v.parts.size()>=17) return;
        var next=packet.cells()==null ? null : new VesselModel(packet,unit,old);
        if (old!=null) {
            old.close();
            v.parts.remove(part);
            moving.remove(part);
            if (part==0) hidden.remove(id);
        }
        if (next!=null) v.parts.put(part,next);
    }
    public static void legacy(ShipLodOccupancyPacket p) {
        if (extended || subscribed<=0 || p.step<1 || p.step>64 || p.nx<=0 || p.ny<=0 || p.nz<=0
                || p.nx>1024 || p.ny>1024 || p.nz>1024 || (long)p.nx*p.ny*p.nz>24000
                || p.solidCount<=0 || p.solidCount!=p.rgb.length || p.solidCount>24000
                || p.solidBytes.length>3000 || p.detailBytes.length>3000) return;
        BitSet solid=BitSet.valueOf(p.solidBytes), detail=BitSet.valueOf(p.detailBytes);
        if (solid.length()>p.nx*p.ny*p.nz || solid.cardinality()!=p.solidCount) return;
        var c=new VesselCells(new int[p.solidCount],p.rgb.clone(),new byte[p.solidCount]);
        int i=0;
        for (int k=solid.nextSetBit(0);k>=0;k=solid.nextSetBit(k+1)) {
            c.positions()[i]=VesselCells.key(k/p.nz/p.ny,k/p.nz%p.ny,k%p.nz);
            if (detail.get(k)) c.materials()[i]|=VesselCells.DETAIL;
            i++;
        }
        accept(new VesselSnapshot(p.shipId,0,p.minX,p.minY,p.minZ,p.yardSig,c.revision(),1,1,1,c),p.step);
    }

    private static void request(VesselModel p,int step) {
        if (p.ready!=null && uploads>0) {
            var ready=p.ready;
            if (used+ready.bytes()>MEMORY) {
                for (var v:fleet.values()) for (var other:v.parts.values())
                    for (int i=0;i<3;i++) if (i!=other.current) other.release(i);
            }
            int currentBytes=p.current<0 ? 0 : p.sizes[p.current];
            if (used+ready.bytes()-currentBytes>MEMORY) {
                p.dropPending();
                if (ready.step()<4) p.rejected|=ready.step();
                else p.waitForBytes=ready.bytes()-currentBytes;
                return;
            }
            int slot=Integer.numberOfTrailingZeros(ready.step());
            var gpu=new VertexBuffer(VertexBuffer.Usage.STATIC);
            gpu.bind();
            try { gpu.upload(ready.vertices()); }
            finally { VertexBuffer.unbind(); }
            if (p.stale || used+ready.bytes()>MEMORY) p.release(p.current);
            p.stale=false;
            p.buffers[slot]=gpu;
            p.sizes[slot]=ready.bytes();
            used+=ready.bytes();
            p.current=slot;
            p.ready=null;
            jobs--;
            uploads--;
        }
        while ((p.rejected&step)!=0 && step<4) step*=2;
        int slot=Integer.numberOfTrailingZeros(step);
        if (!p.stale && p.buffers[slot]!=null) { p.current=slot; return; }
        if (p.waitForBytes>0 && used+p.waitForBytes>MEMORY) return;
        p.waitForBytes=0;
        if (p.baking || p.ready!=null || jobs>=6 || (p.rejected&step)!=0) return;
        jobs++;
        p.baking=true;
        int desired=step;
        worker.execute(()->{
            VesselBake built=null;
            try {
                if (!p.closed) built=VesselBake.build(p.data.cells(),desired,p.data.part()==0?0:512,p.unit,p.lights);
            } catch (RuntimeException failure) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Vessel mesh failed for {}",p.data.ship(),failure);
            }
            VesselBake result=built;
            Minecraft.getInstance().execute(()->{
                p.baking=false;
                if (result!=null) p.lights=result.lights();
                if (result==null || result.vertices()==null || p.closed) {
                    if (result!=null && result.vertices()!=null) result.vertices().release();
                    jobs--;
                    p.rejected|=desired;
                } else p.ready=result;
            });
        });
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY) {
            prepared=false;
            hidden.clear();
            moving.clear();
            if (fleet.isEmpty() || world==null || world!=Minecraft.getInstance().level || e.getProjectionMatrix().m23()>=0
                    || VesselShader.program==null || ParticleWaterDepth.skipFrame()
                    || ShaderPipelineCompat.shadowPass() || !VsPhysics.isLiveLevel(world)) return;
            uploads=2;
            long now=System.nanoTime();
            var carrier=VsPhysics.clientCarrier(Minecraft.getInstance().player);
            long own=carrier==null ? 0 : carrier.getId();
            int start=effectiveStart(),quality=DhGroundConfig.vsLodQuality();
            if (quality==0) return;
            for (var v:fleet.values()) prepare(e,v,now,own,start,quality);
            prepared=!hidden.isEmpty();
            if (prepared) FarFxDepth.request();
        } else if (e.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && prepared && !fleet.isEmpty()
                && !ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass() && VesselShader.program!=null) draw(e);
    }

    private static void prepare(RenderLevelStageEvent e,VesselView v,long now,long own,int start,int quality) {
        v.visible=false;
        var root=v.parts.get(0);
        if (root==null) return;
        var data=root.data;
        var ship=VsPhysics.clientShip(world,data.ship());
        var eye=e.getCamera().getPosition();
        var transform=ship==null ? null : ship.getRenderTransform();
        boolean live=transform!=null && transform.getShipToWorld().isFinite();
        if (live) {
            transform.getShipToWorld().transformPosition(data.x(),data.y(),data.z(),v.target);
            v.orientation.set(transform.getShipToWorldRotation());
            v.scale.set(transform.getShipToWorldScaling());
            root.center.set(transform.getPositionInShip()).sub(data.x(),data.y(),data.z());
        } else if (root.posed) {
            root.pose.sample(now);
            v.target.set(root.pose.position);
            v.orientation.set(root.pose.rotation);
            v.scale.set(data.sx(),data.sy(),data.sz());
        } else {
            for (var p:v.parts.values()) request(p,4);
            return;
        }
        v.locate(live,now);
        if (live) v.velocity.set(ship.getVelocity());
        else v.velocity.zero();
        v.speed=live ? (float)v.velocity.length() : (float)root.pose.speed;
        double dist=v.relative(eye.x,eye.y,eye.z,root.center);
        if (live) {
            // The short pose correction must not delay the real render-distance handoff.
            var at=transform.getPositionInWorld();
            dist=Math.sqrt(eye.distanceToSqr(at.x(),at.y(),at.z()));
        }
        int step=VesselRange.step(dist,quality,start);
        // Warm even while the real ship draws, or when off screen. A lease removal frees every LOD.
        for (var p:v.parts.values()) request(p,step);
        if (root.current<0) return;
        boolean realReady=live && dist<start && root.yardReady(world);
        v.active=data.ship()!=own && !(live && dist<8)
                && VesselRange.proxy(v.active,dist,realReady,start,DhGroundConfig.vsLodMaxDist());
        if (!v.active) return;
        // Claim both layers in AFTER_SKY. A cross-fade while the real backend still draws doubles the hull.
        hidden.add(data.ship());
        for (var p:v.parts.values()) {
            if (p==root || p.current<0 || !p.posed) continue;
            p.pose.sample(now);
            p.local.translation(p.data.x()-data.x(),p.data.y()-data.y(),p.data.z()-data.z())
                    .translate(p.pose.position).rotate(p.pose.rotation);
            moving.add(p.data.part());
        }
        v.visible=true;
        v.selectLights();
    }

    private static void draw(RenderLevelStageEvent e) {
        var shader=VesselShader.program;
        var proj=e.getProjectionMatrix();
        if (proj.m23()>=0 || world==null || world!=Minecraft.getInstance().level) return;
        var target=Minecraft.getInstance().getMainRenderTarget();
        view.set(RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose());
        float partial=e.getPartialTick(), rain=world.getRainLevel(partial), day=world.getSkyDarken(partial);
        float angle=world.getSunAngle(partial);
        view.transformDirection(light.set(-(float)Math.sin(angle),(float)Math.cos(angle),0)).normalize();
        view.transformDirection(up.set(0,1,0)).normalize();
        var old=RenderSystem.getShader();
        gl.save();
        try {
            int mesh=FarFxDepth.texture(),dh=FarFxDepth.dhTexture();
            shader.setSampler("MeshDepth",mesh);
            shader.setSampler("DhDepth",dh);
            shader.safeGetUniform("MeshPlanes").set(mesh==0?0:FarFxDepth.nearPlane(),FarFxDepth.farPlane());
            shader.safeGetUniform("DhPlanes").set(dh==0?0:FarFxDepth.dhNear(),FarFxDepth.dhFar());
            shader.safeGetUniform("FxViewport").set((float)target.viewWidth,(float)target.viewHeight);
            float[] fog=RenderSystem.getShaderFogColor();
            shader.safeGetUniform("Haze").set(fog[0],fog[1],fog[2]);
            shader.safeGetUniform("SunEye").set(light.x,light.y,light.z);
            shader.safeGetUniform("UpEye").set(up.x,up.y,up.z);
            var camera=e.getCamera().getBlockPosition();
            boolean foggy=world.effects().isFoggyAt(camera.getX(),camera.getZ());
            shader.safeGetUniform("Conditions").set(day,rain,((world.getGameTime()%24000)+partial)*.05f,(float)DhGroundConfig.vsLodMaxDist());
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            for (var v:fleet.values()) {
                if (!v.visible) continue;
                float distance=(float)v.frame.getTranslation(v.point).length();
                float haze=Math.min(.62f,1-(float)Math.exp(-distance*(.00018+.00025*rain)));
                for (var p:v.parts.values()) {
                    if (p.current<0 || p.data.part()!=0 && !p.posed) continue;
                    p.model.set(v.frame).mul(local.set(p.local));
                    view.mul(p.model,p.model);
                    // vessel_lod.vsh clamps clip.z at the scene far plane. Cull the other five
                    // planes here and leave the actual depth projection and terrain tests intact.
                    frustum.set(clip.set(proj).m22(-1f).mul(p.model),false);
                    if (!p.inView(frustum)) continue;
                    shader.safeGetUniform("Motion").set(foggy?2f:1f,v.speed,(float)v.signal,haze);
                    var gpu=p.buffers[p.current];
                    gpu.bind();
                    gpu.drawWithShader(p.model,proj,shader);
                }
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShader(()->old);
            RenderSystem.depthMask(gl.depthMask);
            if(gl.cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            if(gl.blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if(gl.depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            gl.restore();
            gl.syncCaches();
        }
    }
}
