package f15bench;

import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.testflight.craft.CraftAim;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;

/** Exercises production handlers inside the running client, with explicitly synthetic input. */
public final class HudInputCheck {
    public static Boolean forcedAlt;
    static boolean inputDone,cameraDone;
    static Field field(Class<?> type,String name) throws Exception {var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    static void check(boolean pass,String label) {
        CraftFlightProbe.log("HUD_SYNTHETIC "+label+" passed="+pass);
        if(!pass)CraftFlightProbe.error=true;
    }
    public static void tick() throws Exception {
        if(!"true".equalsIgnoreCase(System.getenv("F15_HUD")) || inputDone || CraftFlightProbe.flight<600)return;
        inputDone=true;
        check(CraftClient.ownsView(),"craft-owns-view");
        var aim=(CraftAim)field(CraftClient.class,"aim").get(null);
        double yaw=aim.yaw(),pitch=aim.pitch();
        var wheel=field(CraftClient.class,"wheel");double previousWheel=wheel.getDouble(null);
        var saved=new LinkedHashMap<Field,Object>();
        for(String name:new String[]{"activeRadarPos","activeFcrPos","altCursor","altMx","altMy","altHoldYaw","altHoldPitch"}) {
            var f=field(HeadTrackRenderer.class,name);saved.put(f,f.get(null));
        }
        try {
            HeadTrackRenderer.activeRadarPos=null;HeadTrackRenderer.activeFcrPos=new BlockPos(0,0,0);
            HeadTrackRenderer.altCursor=false;forcedAlt=false;wheel.setDouble(null,0);
            var plain=new InputEvent.MouseScrollingEvent(1,false,false,false,0,0);
            HeadTrackRenderer.onScroll(plain);
            check(!plain.isCanceled(),"no-alt-hud-does-not-steal-wheel");
            CraftClient.scroll(plain);
            check(plain.isCanceled()&&wheel.getDouble(null)==1,"no-alt-wheel-reaches-throttle");
            wheel.setDouble(null,0);
            HeadTrackRenderer.activeFcrPos=null;HeadTrackRenderer.activeRadarPos=new BlockPos(0,0,0);
            forcedAlt=true;
            // Release avoids issuing a HUD selection packet while still exercising same-poll Alt state refresh.
            HeadTrackRenderer.onMouseButton(new InputEvent.MouseButton.Pre(0,0,0));
            check(HeadTrackRenderer.altCursor,"same-poll-alt-button-activates-cursor");
            double x=field(HeadTrackRenderer.class,"altMx").getDouble(null),y=field(HeadTrackRenderer.class,"altMy").getDouble(null);
            check(CraftClient.mouse(8,4),"alt-mouse-consumed");
            check(field(HeadTrackRenderer.class,"altMx").getDouble(null)>x&&field(HeadTrackRenderer.class,"altMy").getDouble(null)>y,"alt-cursor-moves");
            check(aim.yaw()==yaw&&aim.pitch()==pitch,"alt-keeps-flight-target");
            CraftClient.scroll(new InputEvent.MouseScrollingEvent(1,false,false,false,0,0));
            check(wheel.getDouble(null)==0,"alt-wheel-does-not-change-throttle");
            forcedAlt=false;
            check(CraftClient.mouse(8,4)&&aim.yaw()!=yaw,"release-alt-restores-aim-input");
        } finally {
            forcedAlt=null;aim.set(yaw,pitch);wheel.setDouble(null,previousWheel);
            for(var entry:saved.entrySet())entry.getKey().set(null,entry.getValue());
        }
        for(int id=3;id<=8;id++) {
            var p=com.yourname.radaraddon.radar.AirborneRadarProfile.fromId(id);
            CraftFlightProbe.log("RADAR_RUNTIME id="+id+" horizontal="+2*p.maxAzHalf+" vertical="+2*p.maxElHalf
                    +" dwell="+p.dwellTicks+" samples="+p.captureSamples+" minimumTicks="+p.captureMinTicks);
        }
    }
    public static void frame() throws Exception {
        if(!"true".equalsIgnoreCase(System.getenv("F15_HUD"))||cameraDone||CraftFlightProbe.flight<610)return;
        var mc=Minecraft.m_91087_();if(!CraftClient.ownsView()||mc.f_91074_==null)return;
        var ship=VsPhysics.seatedShip(mc.f_91074_);var bounds=VsPhysics.localBounds(ship);if(bounds==null)return;
        var pivot=VsPhysics.pointToWorld(ship,new Vec3((bounds.f_82288_+bounds.f_82291_)/2,(bounds.f_82289_+bounds.f_82292_)/2,(bounds.f_82290_+bounds.f_82293_)/2),true);
        var aim=(CraftAim)field(CraftClient.class,"aim").get(null);
        double distance=Math.max(12,Math.min(64,Math.max(bounds.f_82291_-bounds.f_82288_,bounds.f_82293_-bounds.f_82290_)*.9));
        var look=Vec3.m_82498_((float)aim.pitch(),(float)aim.yaw());var up=Vec3.m_82498_((float)aim.pitch()-90,(float)aim.yaw());
        var beforeLift=pivot.m_82546_(look.m_82490_(distance)).m_82549_(up.m_82490_(distance*.16));
        var actual=mc.f_91063_.m_109153_().m_90583_();
        double lift=actual.f_82480_-beforeLift.f_82480_,dx=actual.f_82479_-beforeLift.f_82479_,dz=actual.f_82481_-beforeLift.f_82481_;
        if(Math.abs(lift-6)<.2&&Math.hypot(dx,dz)<.2){cameraDone=true;check(true,"third-person-six-block-lift");CraftFlightProbe.log("CAMERA_RUNTIME lift="+lift+" horizontalError="+Math.hypot(dx,dz));}
        else if(CraftFlightProbe.flight>650){cameraDone=true;check(false,"third-person-six-block-lift");CraftFlightProbe.log("CAMERA_RUNTIME lift="+lift+" horizontalError="+Math.hypot(dx,dz)+" check-clip-or-frame-order");}
    }
}
