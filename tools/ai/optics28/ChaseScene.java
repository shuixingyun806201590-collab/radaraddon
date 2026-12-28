package com.yourname.radaraddon.opticsprobe;

import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.MunitionDisplay;
import com.yourname.radaraddon.client.WeaponCamProxy;
import com.yourname.radaraddon.client.WeaponChaseRig;
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.eo.net.EoFlightPacket;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.munition.runtime.net.MunitionBatchPacket;
import com.yourname.radaraddon.munition.runtime.net.MunitionRemoval;
import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import com.yourname.radaraddon.network.MissileChaseStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** TK-017 only: real B renderer with local, controlled packet inputs. No real launch or world entity. */
public final class ChaseScene {
    private static final Class<?> CAM = MissileChaseCamController.class;
    private static final UUID ID = UUID.randomUUID();
    private static UUID session;
    private static Vec3 center;
    private static MunitionSnapshot row;
    private static boolean oldGui, running, done;
    private static float oldZoom, oldSmooth;
    private static long start;

    private static Field field(Class<?> cls, String key) throws ReflectiveOperationException {
        Field f = cls.getDeclaredField(key);
        f.setAccessible(true);
        return f;
    }
    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("OPTICS_CHASE " + what);
    }
    private static void pose() throws ReflectiveOperationException {
        MissileChaseCamController.onServerState(MissileChaseStatePacket.alive(-1,center.x,center.y,center.z,0,20));
        field(CAM,"hdgPoseNs").setLong(null, System.nanoTime()-800_000_000L);
    }
    private static void snapshot(Minecraft mc, boolean remove) {
        MunitionDisplay.accept(new MunitionBatchPacket(session,mc.level.dimension().location(),Math.max(start+(remove?1:0),mc.level.getGameTime()),
                remove?List.of():List.of(row),remove?List.of(new MunitionRemoval(ID,2)):List.of()));
    }
    private static void begin(Minecraft mc) throws Exception {
        check(!MissileChaseCamController.isActive(),"overlapping camera session");
        oldGui=mc.options.hideGui;
        oldZoom=field(CAM,"eoZoom").getFloat(null);
        oldSmooth=field(CAM,"eoSmoothZoom").getFloat(null);
        mc.options.hideGui=false;
        center=mc.player.position().add(8,18,7);
        start=mc.level.getGameTime();
        session=(UUID)field(MunitionDisplay.class,"session").get(null);
        if(session==null)session=UUID.randomUUID();
        double feet=center.y-.45*MunitionTypes.CATALOG.requireKind(0).create(mc.level).getBbHeight();
        row=new MunitionSnapshot(ID,1,0,-1,true,center.x,feet,center.z,0,0,0,
                (float)Math.sin(Math.toRadians(10)),0,0,(float)Math.cos(Math.toRadians(10)),List.of(),false);
        snapshot(mc,false);
        // Start the real camera session without sending a server START for a nonexistent server entity.
        var begin=CAM.getDeclaredMethod("beginSession",boolean.class);
        begin.setAccessible(true);
        begin.invoke(null,false);
        MissileChaseCamController.active=true;
        running=true;
        field(CAM,"heartbeatTicks").setInt(null,-100_000);
        field(CAM,"targetId").set(null,ID);
        field(CAM,"targetEntityId").setInt(null,-1);
        field(CAM,"statusLabel").set(null,"航空炸弹");
        field(CAM,"hasPrevServer").setBoolean(null,false);
        field(CAM,"hasServerPose").setBoolean(null,false);
        field(CAM,"eoSmoothZoom").setFloat(null,.2f);
        field(CAM,"eoZoom").setFloat(null,.2f);
        EoClientSession.flight(new EoFlightPacket(ID,1));
        var rig=(WeaponChaseRig)field(CAM,"RIG").get(null);
        rig.zoom(6);
        MissileChaseCamController.orbitMouse(50,0);
        pose();
    }
    private static void verify(boolean detached) throws Exception {
        check(MissileChaseCamController.isFollowView(),"not following");
        check(EoClientSession.flightMode(ID)==1 && !MissileChaseCamController.isThermalSeeker()
                && !LaserPodFlirEffects.isFlirActive(),"thermal leaked");
        check(field(CAM,"eoSmoothZoom").getFloat(null)==1f,"zoom leaked");
        check(MunitionDisplay.drawsDetached(ID)==detached,"wrong snapshot owner");
        Entity proxy=(Entity)field(WeaponCamProxy.class,"proxy").get(null);
        if(!detached)check(proxy!=null && ID.equals(proxy.getUUID())
                && proxy.getClass()==MunitionTypes.CATALOG.requireKind(0).entityClass(),"lost catalog model");
        check(((Map<?,?>)field(WeaponCamProxy.class,"SEEN").get(null)).containsKey(ID),"no fallback type");
        System.out.println("OPTICS_CHASE PASS detached="+detached+" FLIR=false zoom=1 age>=800ms FOV="+MissileChaseCamController.getLastFovDeg());
    }
    private static void finish(Minecraft mc) throws Exception {
        if(!running)return;
        running=false;
        done=true;
        if(MunitionDisplay.tracked(ID))snapshot(mc,true);
        MissileChaseCamController.exit();
        field(CAM,"eoZoom").setFloat(null,oldZoom);
        field(CAM,"eoSmoothZoom").setFloat(null,oldSmooth);
        ((Map<?,?>)field(EoClientSession.class,"FLIGHTS").get(null)).remove(ID);
        ((Map<?,?>)field(WeaponCamProxy.class,"SEEN").get(null)).remove(ID);
        mc.options.hideGui=oldGui;
    }
    public static void tick(Minecraft mc,int frame) {
        if(done||mc.level==null||mc.player==null)return;
        try {
            if(!running)begin(mc);
            if(frame<40) {
                MissileChaseCamController.orbitMouse(0,0);
                if(frame>0 && frame%5==0)pose();
            }
            if(frame>0 && frame<14 && frame%4==0)snapshot(mc,false);
            if(frame==10) {
                verify(true);
                OpticsProbe.shot(mc,"chase-snapshot");
            }
            if(frame==14)snapshot(mc,true);
            if(frame==31) {
                verify(false);
                OpticsProbe.shot(mc,"chase");
            }
            if(frame==40)MissileChaseCamController.onServerState(MissileChaseStatePacket.dead());
            if(frame==42) {
                check(field(WeaponCamProxy.class,"proxy").get(null)==null,"linger still shows model");
                System.out.println("OPTICS_CHASE PASS terminal clears proxy");
            }
            if(frame>=52)finish(mc);
        } catch(Exception e) {
            try {finish(mc);} catch(Exception suppressed){e.addSuppressed(suppressed);}
            throw new IllegalStateException("OPTICS_CHASE frame="+frame,e);
        }
    }
}
