package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.RackSeekerProjection;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.testflight.craft.FlightLaw;
import com.yourname.radaraddon.testflight.craft.PropellerEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Cockpit and third-person mouse target ring and actual nose marker, projected from this frame's rendered VS pose. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CraftFlightHud {
    private static final Matrix4f view=new Matrix4f();
    private static final Matrix4f projection=new Matrix4f();
    private static Vec3 eye;
    private static final Vector4f projected=new Vector4f();
    private static double nx,ny;
    private static boolean behind,valid;
    private static long sampled;
    // The radar overlay lays out the rails before RenderGuiEvent.Post, once per GUI frame.
    private static int railY, railWidth;
    private static boolean strainDrawn;
    @SubscribeEvent public static void beginFrame(RenderGuiEvent.Pre e){railWidth=0;strainDrawn=false;}
    public static void helmet(int y,int width){railY=y;railWidth=width;}
    private static final int[] BIG=ring(10),SMALL=ring(4);
    private static boolean active(){var mc=Minecraft.getInstance();return CraftClient.ownsView()&&mc.screen==null&&!mc.options.hideGui;}
    @SubscribeEvent public static void sample(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
            ||com.yourname.radaraddon.client.CameraOwnership.feedCapturing()
            ||com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass())return;
        var mc=Minecraft.getInstance();
        if(e.getCamera()!=mc.gameRenderer.getMainCamera())return;
        // Manual seats still need the confirmed background target after closing the short-T lens.
        valid=false;eye=null;
        if(mc.screen!=null || mc.options.hideGui || !CraftClient.canPhoto())return;
        // Forge AFTER_LEVEL has a projection-building PoseStack. Use the actual world view at particles instead.
        view.set(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose());
        projection.set(e.getProjectionMatrix());
        eye=e.getCamera().getPosition();sampled=System.nanoTime();
        var ship=VsPhysics.seatedShip(mc.player);
        Vec3 nose=VsPhysics.directionToWorld(ship,CraftClient.nose(),true);if(nose==null)return;
        projected.set((float)nose.x,(float)nose.y,(float)nose.z,0);view.transform(projected);projection.transform(projected);
        behind=projected.w<=0;
        double depth=Math.max(.001,Math.abs(projected.w));nx=projected.x/depth;ny=-projected.y/depth;
        if(behind&&Math.hypot(nx,ny)<.001)ny=2;
        valid=Double.isFinite(nx)&&Double.isFinite(ny);
    }
    /** Main pass only. The view contains the final roll and projection contains this frame's zoom. */
    public static boolean projectPoint(Vec3 point,RackSeekerProjection result){
        result.clear();
        if(eye==null || point==null || System.nanoTime()-sampled>250000000L)return false;
        Vec3 direction=point.subtract(eye);
        return result.project(view,projection,eye,eye,direction,direction.length()) && result.onScreen();
    }
    /** Use w = 0 for the flight command and nose. Neither has a slant range or camera parallax. */
    public static boolean projectDirection(Vec3 direction,RackSeekerProjection result){
        result.clear();
        if(eye==null || direction==null || System.nanoTime()-sampled>250000000L)return false;
        return result.project(view,projection,eye,eye,direction,0) && result.onScreen();
    }
    @SubscribeEvent public static void crosshair(RenderGuiOverlayEvent.Pre e){
        if(active()&&e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id()))e.setCanceled(true);
    }
    static int strainColor(float strain){
        if(!Float.isFinite(strain) || Math.abs(strain)<=.15f)return 0;
        float t=Math.min(1,(Math.abs(strain)-.15f)/.85f);
        int alpha=Math.round((strain>0?199:115)*t*t*(3-2*t));
        return alpha==0?0:(alpha<<24) | (strain>0?0:0x760507);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST) public static void draw(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(CraftClient.state!=null && !strainDrawn && !com.yourname.radaraddon.client.CameraOwnership.feedCapturing()){
            int color=strainColor(CraftClient.strain(mc,e.getPartialTick()));
            if(color!=0 && mc.screen==null && !mc.options.hideGui){
                var hud=e.getGuiGraphics();
                hud.fill(0,0,hud.guiWidth(),hud.guiHeight(),color);
                strainDrawn=true;
            }
        }
        if(CraftClient.coldSeat()){
            if(mc.player!=null && mc.player.getVehicle()!=null && mc.screen==null && !mc.options.hideGui){
                var hud=e.getGuiGraphics();
                String key=CraftKeys.ENGINE.getTranslatedKeyMessage().getString();
                hud.drawCenteredString(mc.font,"["+key+"] 启动发动机",hud.guiWidth()/2,hud.guiHeight()-62,0xffbed0c8);
            }
            return;
        }
        boolean photo=FlightPhotoView.hmdOpacity()<1f;
        if(CraftClient.state!=null && mc.screen==null && mc.player!=null && !mc.options.hideGui
                && mc.player.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity){
            var hud=e.getGuiGraphics();
            int y=hud.guiHeight()-62;
            String text="长按 "+CraftKeys.EJECT.getTranslatedKeyMessage().getString()+" 弹射";
            int start=(hud.guiWidth()-mc.font.width(text))/2;
            int x=start+mc.font.width(text);
            if(CraftClient.ejectTicks>0 || !photo && (com.yourname.radaraddon.client.HeadTrackRenderer.altCursor
                    || com.yourname.radaraddon.client.HeadTrackRenderer.activeRadarPos==null)){
            hud.fill(start-4,y-3,x+4,y+11,0x99031920);
            hud.drawString(mc.font,text,start,y,CraftClient.ejectTicks>0?0xffff9966:0xffbed0c8);
            if(CraftClient.ejectTicks>0)hud.fill(start,y+11,start+(x-start)*CraftClient.ejectTicks/CraftClient.EJECT_HOLD,y+13,0xffff9966);
            }
        }
        if(photo)return; // The optical HUD owns the centre while detached. Keep an active ejection warning.
        telemetry(e.getGuiGraphics());
        if(!active())return;
        GuiGraphics g=e.getGuiGraphics();int cx=g.guiWidth()/2,cy=g.guiHeight()/2;
        g.drawManaged(() -> drawReticles(g,cx,cy));
    }
    private static void drawReticles(GuiGraphics g,int cx,int cy){
        paint(g,cx,cy+1,BIG,0x99001219);
        paint(g,cx,cy,BIG,0xFFF1FFFF);
        if(!valid||System.nanoTime()-sampled>250000000L)return;
        double dx=nx*cx,dy=ny*cy;
        double edge=Math.max(Math.abs(dx)/Math.max(1,cx-14),Math.abs(dy)/Math.max(1,cy-14));
        boolean clipped=behind||edge>1;
        if(clipped){double scale=Math.max(.001,edge);dx/=scale;dy/=scale;}
        int x=cx+(int)Math.round(dx),y=cy+(int)Math.round(dy);
        int colour=!clipped&&Math.hypot(dx,dy)<6?0xFFAAE8B0:0xEEDDE8EE;
        if(!clipped)paint(g,x,y,SMALL,colour);
        else for(int i=-4;i<=4;i++){int h=4-Math.abs(i);g.fill(x+i,y-h,x+i+1,y-h+1,colour);g.fill(x+i,y+h,x+i+1,y+h+1,colour);}
    }
    public static boolean rotary(){return CraftClient.flightControlActive() && CraftClient.layout.getBoolean("rotary");}
    static String engineLabel(){
        var info=CraftClient.layout;
        int phase=info.getInt("enginePhase");
        boolean on=info.getBoolean("engineOn");
        int duration=PropellerEngine.DURATION;
        String mode=on?(phase>=duration?"运转":"启动 "+((duration-phase+19)/20)+"s")
            :(phase<=0?"已停机":"停转 "+((phase+19)/20)+"s");
        return "["+CraftKeys.ENGINE.getTranslatedKeyMessage().getString()+"] "+mode;
    }
    private static void telemetry(GuiGraphics g){
        var state=CraftClient.state;
        var mc=Minecraft.getInstance();
        if(state==null || mc.player==null || mc.screen!=null || mc.options.hideGui || CraftClient.observing())return;
        var ship=VsPhysics.seatedShip(mc.player);
        if(ship==null)return;
        var vel=VsPhysics.linearVelocity(ship);
        var pos=VsPhysics.worldPos(ship);
        var axis=CraftClient.nose();
        var forward=VsPhysics.directionToWorld(ship,axis,true);
        var up=VsPhysics.directionToWorld(ship,new Vec3(0,1,0),true);
        var side=VsPhysics.directionToWorld(ship,new Vec3(axis.z,0,-axis.x),true);
        if(pos==null || up==null || side==null || forward==null)return;
        var font=mc.font;
        int w=g.guiWidth(),cy=g.guiHeight()/2,tone=0xff9bffce,ink=0xffddf6ed,warn=0xffffcd76;
        int bank=(int)Math.round(Math.toDegrees(Math.atan2(side.y,up.y)));
        int count=CraftClient.layout.getInt("engines");
        int cap=com.yourname.radaraddon.eventplatform.air.client.AirClient.limit();
        if(cap>0 && !rotary())
            g.drawString(font,"LIM "+cap+" m/s",9,railWidth>0 ? railY-13 : cy-46,
                    vel.length()>=cap ? warn : tone);
        var readings=CraftClient.flightReadings();
        if(rotary()){
            RotorHud.draw(g,font,state,vel,pos,forward,railWidth,railY);
        } else if(railWidth>0){
            int y=railY, right=w-9-railWidth;
            g.fill(9,y-2,9+railWidth,y+44,0x72031920);
            g.fill(right,y-2,right+railWidth,y+(readings==null?33:55),0x72031920);
            g.drawString(font,state.automatic()?"SET "+Math.round(state.speed()):"MAN THR",13,y,ink);
            g.drawString(font,"THR "+Math.round(state.throttle()*100)+"%",13,y+11,tone);
            g.drawString(font,(state.mode()==1?"A ":"M ")+state.live()+"/"+count,13,y+22,state.live()<count?warn:tone);
            g.drawString(font,"SPD "+Math.round(vel.length()),13,y+33,ink);
            g.fill(9,y+44,9+(int)(state.throttle()*railWidth),y+45,tone);
            g.drawString(font,"ALT "+Math.round(pos.y),right+4,y,ink);
            g.drawString(font,"V/S "+Math.round(vel.y),right+4,y+11,tone);
            g.drawString(font,"BNK "+bank+"°",right+4,y+22,tone);
            if(state.live()<count || CraftClient.layout.getBoolean("uncertain"))
                g.drawString(font,state.live()<count?"动力异常":"自动推断 · Home",9,y+48,warn);
        } else {
            g.drawString(font,"SPD "+Math.round(vel.length())+" m/s",9,cy-34,ink);
            g.drawString(font,state.automatic()?"SET "+Math.round(state.speed()):"MAN THR",9,cy-22,tone);
            g.drawString(font,"THR "+Math.round(state.throttle()*100)+"%",9,cy-10,tone);
            g.fill(9,cy+2,65,cy+4,0x90213737);
            g.fill(9,cy+2,9+(int)(state.throttle()*56),cy+4,tone);
            g.drawString(font,"ALT "+Math.round(pos.y),w-74,cy-34,ink);
            g.drawString(font,"V/S "+Math.round(vel.y),w-74,cy-22,tone);
            g.drawString(font,"BANK "+bank+"°",w-74,cy-10,tone);
            g.drawString(font,(state.mode()==1?"ASSIST":"MANUAL")+"  "+state.live()+"/"+count,9,cy+11,state.live()<count?warn:tone);
            if(state.live()<count || CraftClient.layout.getBoolean("uncertain"))
                g.drawString(font,state.live()<count?"动力异常":"自动推断 · Home",9,cy+23,warn);
        }
        if(!rotary())
            g.drawString(font,engineLabel(),9,railWidth>0?railY+60:cy+35,CraftClient.layout.getBoolean("engineOn")?tone:warn);
        if(readings!=null){
            int x=railWidth>0?w-5-railWidth:w-74, y=railWidth>0?railY+33:cy+2;
            float load=readings.getFloat("gLoad"), density=readings.getFloat("airDensity");
            g.drawString(font,"G "+Math.round(load*10)/10f,x,y,load>6.5f || load< -3?warn:tone);
            if(Float.isFinite(density) && density>0)
                g.drawString(font,"AIR "+Math.round(Math.min(density,1)*100)+"%",x,y+11,ink);
            if(readings.getBoolean("highSpeedLock"))g.drawString(font,"高速锁舵",x,y+23,warn);
        }
        Vec3 point=FlightPanel.waypoint;
        if(point!=null){
            double x=point.x-pos.x,z=point.z-pos.z;
            double yaw=Math.atan2(forward.x,forward.z)-Math.atan2(x,z);
            double delta=Math.atan2(Math.sin(yaw),Math.cos(yaw));
            int u=w/2+(int)(FlightLaw.clamp(delta/Math.toRadians(45),-1,1)*(w/2-52));
            String arrow=delta<-.78?"◀ ":delta>.78?"▶ ":"◇ ";
            g.drawCenteredString(font,arrow+"NAV "+Math.round(Math.hypot(x,z))+"m",u,railWidth>0?60:28,warn);
        }
    }
    private static void paint(GuiGraphics g,int x,int y,int[] points,int colour){for(int i=0;i<points.length;i+=2)g.fill(x+points[i],y+points[i+1],x+points[i]+1,y+points[i+1]+1,colour);}
    private static int[] ring(int radius){
        java.util.LinkedHashSet<Long> points=new java.util.LinkedHashSet<>();
        for(int i=0;i<radius*12;i++){double a=i*Math.PI*2/(radius*12);int x=(int)Math.round(radius*Math.cos(a)),y=(int)Math.round(radius*Math.sin(a));points.add(((long)x<<32)|(y&0xffffffffL));}
        int[] result=new int[points.size()*2];int i=0;for(long p:points){result[i++]=(int)(p>>32);result[i++]=(int)p;}return result;
    }
}
