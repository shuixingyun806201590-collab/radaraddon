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
    private static boolean ownsView(){
        var mc=Minecraft.getInstance();
        return state!=null&&state.mode()==1&&mc.level==level&&mc.player!=null&&mc.player.getVehicle()!=null
            &&!com.yourname.radaraddon.client.CameraOwnership.observerBlocked()
            &&!com.yourname.radaraddon.client.CameraOwnership.feedCapturing()
            &&!com.yourname.radaraddon.client.observer.ObserverController.active();
    }
    private static void initAim(){
        if(aimReady)return;
        var v=com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(Minecraft.getInstance()).normalize();
        aim.set(Math.toDegrees(Math.atan2(-v.x,v.z)),Math.toDegrees(Math.asin(-CraftMix.clamp(v.y,-1,1))));aimReady=true;
    }
    /** Called at the existing mouse ownership point, before passenger pitch is clamped/transformed. */
    public static boolean mouse(double yaw,double pitch){
        var mc=Minecraft.getInstance();
        if(!ownsView()||mc.screen!=null||!mc.isWindowActive())return false;
        initAim();aim.move(yaw*.15,pitch*.15);return true;
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void camera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(!ownsView()||e.getCamera()!=mc.gameRenderer.getMainCamera())return;
        initAim();e.setYaw((float)aim.yaw());e.setPitch((float)aim.pitch());e.setRoll(0);
    }
    @SubscribeEvent public static void scroll(net.minecraftforge.client.event.InputEvent.MouseScrollingEvent e){
        var mc=Minecraft.getInstance();
        if(state==null || mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.screen!=null || !mc.isWindowActive())return;
        if(Double.isFinite(e.getScrollDelta()))wheel=CraftMix.clamp(wheel+e.getScrollDelta(),-8,8);
        e.setCanceled(true);
    }
    public static void receive(CraftStatePacket p){if(state==null || state.token()!=p.token()||state.mode()!=p.mode()){wheel=0;aimReady=false;}state=p.mode()==1 || p.mode()==2?p:null;level=Minecraft.getInstance().level;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.getInstance();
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
        if(mc.screen==null && mc.isWindowActive()){steps=(int)wheel;wheel-=steps;}else wheel=0;
        if((keys&128)!=0&&state.mode()==1){
            var ship=com.yourname.radaraddon.vs2.VsPhysics.seatedShip(mc.player);
            var forward=com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,new net.minecraft.world.phys.Vec3(0,0,1),true);
            if(forward!=null&&Math.hypot(forward.x,forward.z)>.05)aim.set(Math.toDegrees(Math.atan2(-forward.x,forward.z)),0);
        }
        CraftNetwork.CHANNEL.sendToServer(new CraftInputPacket(state.token(),keys,steps,(float)aim.yaw(),(float)aim.pitch()));
        if(mc.player.tickCount%10==0)mc.player.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT,
            "控制学 · %s  |  油门 %.0f%%",state.mode()==1?(state.speed()>0?String.format(java.util.Locale.ROOT,"鼠标辅助 · 控速 %.0f m/s",state.speed()):"鼠标辅助 · 滚轮油门 · H回平"):"键盘手动",state.throttle()*100)),true);
    }
}
