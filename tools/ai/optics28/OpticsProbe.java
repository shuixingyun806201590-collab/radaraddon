package com.yourname.radaraddon.opticsprobe;

import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.eo.*;
import com.yourname.radaraddon.client.hmd.*;
import com.yourname.radaraddon.bombsight.net.NordenCcipPacket;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** TK-017 isolated renderer fixture only. All geometry is drawn by production renderers. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class OpticsProbe {
    private static int age=-65, frame, sight, shots;
    private static boolean done, ready;
    private static final AtomicInteger writes=new AtomicInteger();
    private static final ArrayDeque<String> names=new ArrayDeque<>();
    private static final UUID id=UUID.randomUUID();
    static void shot(Minecraft mc, String name) { names.add(name); }

    private static void set(Class<?> type,String key,Object value) throws Exception {
        var field=type.getDeclaredField(key);
        field.setAccessible(true);
        field.set(null,value);
    }

    private static boolean inGame(Minecraft mc) {
        return mc.level!=null && mc.player!=null && mc.screen==null && mc.getOverlay()==null && !mc.isPaused();
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void client(TickEvent.ClientTickEvent e) {
        Minecraft mc=Minecraft.getInstance();
        if(done || e.phase!=TickEvent.Phase.END || !inGame(mc))return;
        if(age>=-50)WorldCheck.start=true;
        var ack=LaserLockClient.current();
        if(WorldCheck.locks==0 && ack!=null && ack.code()==2311 && ack.locks()==2 && ack.active()) {
            WorldCheck.locks=ack.locks();
            System.out.println("OPTICS_S2C PASS code=2311 locks=2");
        }
        ++age;
        if(age>=-48 && age<=140)FxScene.tick(mc,age);
        if(age<0)return;
        if(frame>65 && sight<12) {
            mc.options.hideGui=false;
            mc.player.setYRot(0); mc.player.yRotO=0;
            mc.player.setXRot(8); mc.player.xRotO=8;
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void hand(net.minecraftforge.client.event.RenderHandEvent e) {
        if (!done && ready) e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void overlays(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre e) {
        if (!done && ready) e.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov event) {
        if(ready && sight<12 && event.usedConfiguredFov())event.setFOV(EoCameraMath.POD_FOV[4]);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void gui(RenderGuiEvent.Post e) throws Exception {
        Minecraft mc=Minecraft.getInstance();
        if(done || !ready || sight>=12 || !inGame(mc))return;
        boolean rocket=sight>=8, bomb=sight>=4&&!rocket;
        var g=e.getGuiGraphics();
        var cam=mc.gameRenderer.getMainCamera();
        Vec3 pos=cam.getPosition();
        Vec3 point=pos.add(Vec3.directionFromRotation(cam.getXRot()+.65f,cam.getYRot()-.68f).scale(170));
        long now=mc.level.getGameTime();
        var rack=new LaserPodRackEntry(new BlockPos(12,66,10),true,rocket?14:1,(byte)(rocket?31:bomb?26:47));
        Class<?> c=LaserPodClientController.class;
        set(c,"lastFovDeg",EoCameraMath.POD_FOV[4]);
        set(c,"targetFovMul",(float)EoCameraMath.fovMulOfLevel(4));
        set(c,"aimRange",170d);
        set(c,"lookYaw",cam.getYRot()); set(c,"lookPitch",cam.getXRot());
        LaserPodClientController.onRackSync(0,List.of(rack));
        var state=new EoStatePacket(BlockPos.ZERO,id,0,now,"SEARCHING",!bomb&&!rocket,"RDY","",point,null,0,0,2311,0,id,List.of());
        state.laserEnabled=state.laser;
        state.fireReady=true;
        set(EoClientSession.class,"state",state);
        LaserLockClient.receive(new LaserLockPacket(mc.level.dimension().location(),now,2311,state.laser,
            state.laser?WorldCheck.locks:0,state.laser?point:null,""));
        if (bomb || rocket) {
            HeadTrackRenderer.activeRadarPos=BlockPos.ZERO;
            set(CcipHud.class,"lastWatchMs",System.currentTimeMillis());
            set(CcipHud.class,"watchRadar",BlockPos.ZERO);
            set(CcipHud.class,"watchRack",rack.rackPos());
            Vec3 v=Vec3.directionFromRotation(cam.getXRot()-.69f,cam.getYRot()-.68f);
            CcipHud.onPacket(new NordenCcipPacket(BlockPos.ZERO,rack.rackPos(),
                    NordenCcipPacket.HAS_SOLUTION | (bomb?NordenCcipPacket.ESTIMATED_GROUND:0),
                    point.x,point.y,point.z,76f,1,
                    (float)v.x,(float)v.y,(float)v.z));
        }
        EoTgpHud.draw(g,g.guiWidth(),g.guiHeight());
        set(EoClientSession.class,"state",null);
        HeadTrackRenderer.activeRadarPos=null;
        LaserPodClientController.onRackSync(0,List.of());
        if (sight==3 || sight==7 || sight==11)shot(mc,rocket?"rkt":bomb?"ccip":"laser");
        ++sight;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) throws Exception {
        Minecraft mc=Minecraft.getInstance();
        if(done || e.phase!=TickEvent.Phase.END || !inGame(mc))return;
        if(age<=138)FxScene.rendered(age);
        if(age>150 && frame==0 && OpticsProbe.class.getResource("/optics-repeat.txt")!=null)frame=66;
        if(age>150 && frame<=65) {
            try {ChaseScene.tick(mc,frame++);}catch(Exception ex){ex.printStackTrace();frame=66;}
        } else if(frame>65) ready=true;
        while(!names.isEmpty()) {
            String name=names.remove()+".png";
            writes.incrementAndGet(); ++shots;
            Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),text->{
                System.out.println("OPTICS_PROBE screenshot "+name+" "+text.getString());writes.decrementAndGet();
            });
        }
        if((sight>=12 || age>1100) && writes.get()==0) {
            Path root=mc.gameDirectory.toPath();
            Path tmp=Files.writeString(root.resolve("optics28.tmp"),"shots="+shots);
            Files.move(tmp,root.resolve("optics28.done"),StandardCopyOption.ATOMIC_MOVE);
            done=true;
        }
    }
}
