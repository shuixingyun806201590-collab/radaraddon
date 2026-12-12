package com.yourname.radaraddon.testflight.craft.client;
import com.yourname.radaraddon.testflight.craft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CraftClient {
    private static CraftStatePacket state;
    private static Object level;
    private static double wheel;
    private static final CraftAim aim=new CraftAim();
    private static boolean aimReady;
    private static boolean cameraBroken;
    private static java.lang.reflect.Method cameraRotation;
    public static boolean ownsView(){
        var mc=Minecraft.getInstance();
        return !cameraBroken&&state!=null&&state.mode()==1&&mc.level==level&&mc.player!=null&&mc.player.getVehicle()!=null
            &&!com.yourname.radaraddon.client.CameraOwnership.observerBlocked()
            &&!com.yourname.radaraddon.client.CameraOwnership.feedCapturing()
            &&!com.yourname.radaraddon.client.observer.ObserverController.active();
    }
    private static void initAim(){
        if(aimReady)return;
        var v=com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(Minecraft.getInstance()).normalize();
        aim.set(Math.toDegrees(Math.atan2(-v.x,v.z)),Math.toDegrees(Math.asin(-CraftMix.clamp(v.y,-1,1))));aimReady=true;
    }
    /** The same world direction sent to flight control and shown by the central white ring. */
    public static net.minecraft.world.phys.Vec3 aimDirection(){
        if(!ownsView())return null;
        initAim();
        return net.minecraft.world.phys.Vec3.directionFromRotation((float)aim.pitch(),(float)aim.yaw());
    }
    /** Called at the existing mouse ownership point, before passenger pitch is clamped/transformed. */
    public static boolean mouse(double yaw,double pitch){
        var mc=Minecraft.getInstance();
        if(!ownsView()||mc.screen!=null||!mc.isWindowActive())return false;
        if(com.yourname.radaraddon.client.HeadTrackRenderer.captureCraftHudMouse(yaw*.15,pitch*.15))return true;
        initAim();aim.move(yaw*.15,pitch*.15);return true;
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void camera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(!ownsView()||e.getCamera()!=mc.gameRenderer.getMainCamera())return;
        initAim();
        try {
            var ship=com.yourname.radaraddon.vs2.VsPhysics.seatedShip(mc.player);
            net.minecraft.world.phys.Vec3 at;
            if(mc.options.getCameraType().isFirstPerson()){
                at=mc.player.getEyePosition((float)e.getPartialTick());
                if(com.yourname.radaraddon.vs2.VsPhysics.isShipyardBlock(mc.level,mc.player.blockPosition()))
                    at=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,at,true);
            }else{
                var bounds=com.yourname.radaraddon.vs2.VsPhysics.localBounds(ship);if(bounds==null)return;
                var pivot=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,bounds.getCenter(),true);if(pivot==null)return;
                double distance=CraftMix.clamp(Math.max(bounds.getXsize(),bounds.getZsize())*.9,12,64);
                var look=net.minecraft.world.phys.Vec3.directionFromRotation((float)aim.pitch(),(float)aim.yaw());
                var up=net.minecraft.world.phys.Vec3.directionFromRotation((float)aim.pitch()-90,(float)aim.yaw());
                at=pivot.subtract(look.scale(distance)).add(up.scale(distance*.16)).add(0,6,0);
                // Same loaded client-side ray as the crew orbit camera, excluding our own aircraft.
                var hit=org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                    new net.minecraft.world.level.ClipContext(pivot,at,net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player),true,com.yourname.radaraddon.vs2.VsPhysics.shipId(ship));
                if(hit!=null&&hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS){
                    var ray=at.subtract(pivot);double length=ray.length();
                    if(length>1e-5)at=pivot.add(ray.scale(Math.max(0,pivot.distanceTo(hit.getLocation())-.3)/length));
                }
            }
            if(at==null)return;
            at=FlightPhotoView.position(mc,ship,at,(float)aim.pitch(),(float)aim.yaw());
            com.yourname.radaraddon.client.CameraPositions.set(e.getCamera(),at);
            // Viewport angles alone change the render matrix, not Camera's look/up vectors used by HUDs and weapons.
            if(cameraRotation==null)cameraRotation=net.minecraftforge.fml.util.ObfuscationReflectionHelper.findMethod(
                net.minecraft.client.Camera.class,"m_90572_",float.class,float.class);
            cameraRotation.invoke(e.getCamera(),(float)aim.yaw(),(float)aim.pitch());
            e.setYaw((float)aim.yaw());e.setPitch((float)aim.pitch());e.setRoll(0);
        }catch(ReflectiveOperationException|RuntimeException ex){
            cameraBroken=true;
            state=null; // Stop heartbeat: the server safely releases the lease if view ownership fails.
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[CraftFly] camera disabled after failure",ex);
        }
    }
    @SubscribeEvent public static void scroll(net.minecraftforge.client.event.InputEvent.MouseScrollingEvent e){
        var mc=Minecraft.getInstance();
        if(state==null || mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.screen!=null || !mc.isWindowActive())return;
        if(com.yourname.radaraddon.client.HeadTrackRenderer.altInteractionWanted())return;
        if(FlightPhotoView.scroll(e.getScrollDelta())){wheel=0;e.setCanceled(true);return;}
        if(Double.isFinite(e.getScrollDelta()))wheel=CraftMix.clamp(wheel+e.getScrollDelta(),-8,8);
        e.setCanceled(true);
    }
    public static void receive(CraftStatePacket p){if(state==null || state.token()!=p.token()||state.mode()!=p.mode()){com.yourname.radaraddon.client.eo.RackSeekerTile.stopFlightFollow();wheel=0;aimReady=false;cameraBroken=false;FlightPhotoView.reset();}state=p.mode()==1 || p.mode()==2?p:null;level=Minecraft.getInstance().level;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
        if(!ownsView()||mc.screen!=null||!mc.isWindowActive()){
            FlightPhotoView.reset();
            com.yourname.radaraddon.client.eo.RackSeekerTile.stopFlightFollow();
        }
        boolean levelKey=false;while(CraftKeys.LEVEL.consumeClick())levelKey=true;
        boolean toggle=false;while(CraftKeys.MODE.consumeClick())toggle=true;
        if(state==null){wheel=0;aimReady=false;return;}
        if(mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.getConnection()==null){state=null;wheel=0;aimReady=false;return;}
        initAim();
        int keys=0;
        if(mc.screen==null && mc.isWindowActive()){
            if(CraftKeys.UP.isDown())keys|=1;if(CraftKeys.DOWN.isDown())keys|=2;
            if(CraftKeys.PITCH_UP.isDown())keys|=4;if(CraftKeys.PITCH_DOWN.isDown())keys|=8;
            if(CraftKeys.LEFT.isDown())keys|=16;if(CraftKeys.RIGHT.isDown())keys|=32;if(toggle)keys|=64;if(levelKey)keys|=128;
        }
        int steps=0;
        if(mc.screen==null && mc.isWindowActive()&&!com.yourname.radaraddon.client.HeadTrackRenderer.altInteractionWanted()){steps=(int)wheel;wheel-=steps;}else wheel=0;
        if((keys&128)!=0&&state.mode()==1){
            var ship=com.yourname.radaraddon.vs2.VsPhysics.seatedShip(mc.player);
            var forward=com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,new net.minecraft.world.phys.Vec3(0,0,1),true);
            if(forward!=null&&Math.hypot(forward.x,forward.z)>.05)aim.set(Math.toDegrees(Math.atan2(-forward.x,forward.z)),0);
        }
        CraftNetwork.CHANNEL.sendToServer(new CraftInputPacket(state.token(),keys,steps,(float)aim.yaw(),(float)aim.pitch()));
        if(mc.player.tickCount%10==0)mc.player.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT,
            "控制学 · %s  |  油门 %.0f%%",state.mode()==1?(FlightPhotoView.selected()?"翼侧观察 · 滚轮变焦 · PgUp/PgDn 油门":state.speed()>0?String.format(java.util.Locale.ROOT,"鼠标辅助 · 控速 %.0f m/s",state.speed()):"鼠标辅助 · 滚轮油门 · H回平"):"键盘手动",state.throttle()*100)),true);
    }
}
