package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;

public final class DhNativeRoutingChecks {
    private static int checks;
    private static void require(boolean v,String why) { checks++; if(!v)throw new AssertionError(why); }
    private static void tick(int n) {
        for(int i=0;i<n;i++) DhGroundClient.onClientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
    }
    private static Field field(String name) throws Exception { Field f=DhGroundClient.class.getDeclaredField(name);f.setAccessible(true);return f; }
    private static void set(String name,Object value) throws Exception { field(name).set(null,value); }
    private static Method method(String name,Class<?>...types) throws Exception {Method m=DhGroundClient.class.getDeclaredMethod(name,types);m.setAccessible(true);return m;}

    public static void main(String[] args) throws Exception {
        Minecraft mc=Minecraft.getInstance();
        // Deliberately make the downstream mesh report on: the actual client entry must still own its mode gate.
        DhGroundMesh.FORCE_ON=true;
        tick(81);
        require(DhGroundMesh.ticks==0 && DhGroundMesh.falls==0 && DhGroundObjectClient.ticks==0 && DhGroundDraw.levels==0,
                "native executed legacy terrain/object/fallback work");
        require(DhGroundMesh.forgot==0,"native repeatedly cleared caches it never owned");
        require(DhGroundNetwork.CHANNEL.sent.size()==3,"native should only advertise at ticks 1/41/81");
        for(Object p:DhGroundNetwork.CHANNEL.sent)require(p instanceof DhPoiDemandPacket && ((DhPoiDemandPacket)p).enabled(),"native sent a legacy packet");
        if(args.length!=0)return;
        DhGroundMesh.FORCE_ON=false;

        DhGroundConfig.setTerrainMode("legacy");
        tick(1);
        require(DhGroundMesh.ticks==1 && DhGroundObjectClient.ticks==1,"explicit legacy did not run");
        Object last=DhGroundNetwork.CHANNEL.sent.get(DhGroundNetwork.CHANNEL.sent.size()-1);
        require(last instanceof DhPoiDemandPacket && !((DhPoiDemandPacket)last).enabled(),"legacy must stop native POI demand");
        DhGroundConfig.setTerrainMode("native");
        tick(1);
        require(DhGroundMesh.forgot==1 && DhGroundObjectClient.stopped==1,"legacy -> native needs one cleanup/unsubscribe");
        tick(100);
        require(DhGroundMesh.forgot==1 && DhGroundObjectClient.stopped==1,"native tick repeatedly rebuilt cleanup state");

        DhGroundConfig.setTerrainMode("off");
        tick(1);
        int sent=DhGroundNetwork.CHANNEL.sent.size();
        tick(120);
        require(DhGroundNetwork.CHANNEL.sent.size()==sent && DhGroundMesh.ticks==1,"off kept requesting or drawing");
        ModList.DH=false;
        DhGroundConfig.setTerrainMode("native");
        tick(80);
        require(DhGroundNetwork.CHANNEL.sent.size()==sent && DhGroundDraw.levels==0,"no-DH mode used an automatic fallback");
        require(DhPoiClient.status().contains("未安装 DH"),"missing-DH status must explain the stop");
        ModList.DH=true;
        tick(1);
        DhGroundClientHooks.truth(new DhGroundTruthPacket());
        require(DhGroundTruthClient.received==0,"native consumed old truth data");
        DhGroundClient.tiles(new DhGroundTilesPacket());
        require(DhGroundMesh.accepted==0,"native consumed old terrain tiles");
        mc.level=null;
        tick(1);
        sent=DhGroundNetwork.CHANNEL.sent.size();
        require(!((DhPoiDemandPacket)DhGroundNetwork.CHANNEL.sent.get(sent-1)).enabled(),"world exit did not disable");
        tick(80);
        require(DhGroundNetwork.CHANNEL.sent.size()==sent && DhGroundMesh.forgot==1,"world exit must be quiet after cleanup");

        // Real regroup callback, with the external DH call paused across the actual native-mode transition.
        mc.level=new net.minecraft.client.multiplayer.ClientLevel();
        DhGroundConfig.setTerrainMode("legacy");
        DhGroundConfig.setMesh(false);
        Object originalWorld=new Object();
        set("level",mc.level);set("dhLevel",originalWorld);set("legacyActive",true);set("tick",1);
        @SuppressWarnings("unchecked") Map<Long,DhGroundCell> cells=(Map<Long,DhGroundCell>)field("CELLS").get(null);
        DhGroundCell cell=new DhGroundCell();cell.dirty=true;cell.boxes.put(0L,java.util.List.of(new Object()));cells.put(0L,cell);
        method("regroup",long.class).invoke(null,System.nanoTime());
        require(DhGroundDraw.started.await(5,TimeUnit.SECONDS),"DH worker did not reach delayed group creation");
        DhGroundConfig.setTerrainMode("native");
        tick(1);
        DhGroundDraw.resume.countDown();
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(mc.queued.isEmpty() && System.nanoTime()<until)Thread.sleep(2);
        require(!mc.queued.isEmpty(),"late worker completion never reached main-thread ownership check");
        mc.drain();
        require(DhGroundDraw.removed.await(5,TimeUnit.SECONDS),"late DH group leaked after switching native");
        require(DhGroundDraw.removedWorld==originalWorld && DhGroundDraw.removedId==42,"late group removed through the wrong world handle");
        require(DhGroundDraw.removeThread!=Thread.currentThread(),"DH removal blocked the client thread");
        require(((java.util.Queue<?>)field("DONE").get(null)).isEmpty(),"native retained a stale drawing completion");
        int clears=DhGroundMesh.forgot;
        tick(100);
        require(DhGroundMesh.forgot==clears,"delayed completion caused repeated cache resets");
        bridgeGates(mc);
        System.out.println("Actual DhGroundClient native/legacy/off routing and delayed-group cleanup: "+checks+" assertions; Minecraft/render/DH calls are explicit fixture boundaries");
    }

    private static void bridgeGates(Minecraft mc) {
        CountingBuffers buffers=new CountingBuffers();
        Handler handler=new Handler();
        Parameters parameters=new Parameters(mc.level);
        for(String mode:new String[]{"native","off"}) {
            DhGroundConfig.setTerrainMode(mode);
            require(DhGroundDhFootprint.capture(0,buffers)==null,"non-legacy mode kept an uploaded footprint");
            require(com.seibel.distanthorizons.core.pos.DhSectionPos.calls==0 && buffers.reads==0,
                    "non-legacy upload entered DH reflection or vertex iteration");
            DhGroundDhCoverage.beginFrame();
            DhGroundDhCoverage.capture(handler,parameters);
            require(handler.calls==0,"non-legacy pass scanned DH section ownership");
            require(DhGroundDhCoverage.hasFrame() && DhGroundDhCoverage.nearPlane()>0 && DhGroundDhCoverage.farPlane()==100000f,
                    "non-legacy gate lost current-camera depth planes needed by clouds");
            require(!DhGroundDhCoverage.ready() && DhGroundDhCoverage.count()==0,"depth-only observation was presented as an ownership atlas");
        }
        DhGroundConfig.setTerrainMode("legacy");
        Object footprint=DhGroundDhFootprint.capture(0,buffers);
        require(footprint instanceof DhGroundDhFootprint && ((DhGroundDhFootprint)footprint).error==null,
                "legacy no longer builds valid ownership footprints");
        require(com.seibel.distanthorizons.core.pos.DhSectionPos.calls==3 && buffers.reads>0,"legacy bypassed its explicit footprint path");
        DhGroundDhCoverage.beginFrame();
        DhGroundDhCoverage.capture(handler,parameters);
        require(handler.calls==1 && DhGroundDhCoverage.ready(),"legacy did not inspect its DH section list");
        DhGroundConfig.setTerrainMode("native");
    }

    public static final class CountingBuffers extends java.util.AbstractList<java.nio.ByteBuffer> {
        int reads;
        @Override public int size(){return 1;}
        @Override public java.nio.ByteBuffer get(int index){reads++;return java.nio.ByteBuffer.allocate(0);}
    }
    public static final class Handler {
        int calls;
        public java.util.List<Object> getColumnRenderBuffers(){calls++;return new java.util.ArrayList<>();}
    }
    public static final class Wrapper {
        private final Object world;
        public Wrapper(Object world){this.world=world;}
        public Object getWrappedMcObject(){return world;}
    }
    public static final class Projection {
        public float m22=-1.0002f,m23=-20.002f,m32=-1f,m33,m20,m21;
    }
    public static final class Parameters {
        public final Wrapper clientLevelWrapper;
        public final net.minecraft.world.phys.Vec3 exactCameraPosition=net.minecraft.world.phys.Vec3.ZERO;
        public final Projection dhProjectionMatrix=new Projection();
        public final float farClipPlane=100000;
        Parameters(Object world){clientLevelWrapper=new Wrapper(world);}
    }
}
