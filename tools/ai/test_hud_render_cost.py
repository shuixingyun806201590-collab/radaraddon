#!/usr/bin/env python3
"""Execute production HUD Java against counted GUI/entity stubs.

The three HUD classes are compiled whole and unmodified. The controllers' exact
overlay filters, pod lookup and phase methods are compiled from the checked-out
sources; camera/tick/network services are outside this isolated probe. The event
driver follows Forge 1.20.1 ForgeGui.render: global Pre, per-overlay Pre/render/Post,
then one global Post. A canceled overlay gets no Post; a canceled global Pre stops
the complete GUI pass. Debug overlay callbacks still occur when debug text is off.

This measures Java call counts and draw-command equality, not GPU time or in-game
FPS. With --baseline, compile the supplied original sources independently and
compare each visible draw pass, including coordinates, colours, text and vertices.

Example:
  python tools/ai/test_hud_render_cost.py --baseline ../radaraddon-r2-baseline \
      --output ../hud-render-cost-r2.json
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CLIENT = Path("src/main/java/com/yourname/radaraddon/client")
HUDS = ("CarrierTacticalHud", "PeriscopeHudRenderer", "NavalLandingPodCabinHud")
CONTROLLERS = ("CarrierTacticalController", "PeriscopeClientController", "NavalLandingPodCabinClient")


def methods(source: str, signature: str) -> list[str]:
    """Take complete real Java methods; do not replace their implementation."""
    found = []
    for match in re.finditer(re.escape(signature), source):
        start = match.start()
        opening = source.index("{", match.end())
        depth = 1
        end = opening + 1
        while depth:
            if source[end] == "{":
                depth += 1
            elif source[end] == "}":
                depth -= 1
            end += 1
        found.append(source[start:end])
    if not found:
        raise AssertionError(f"Missing production method: {signature}")
    return found


STUBS = {
    "org.jetbrains.annotations.Nullable": """
        public @interface Nullable {}
    """,
    "net.minecraftforge.api.distmarker.Dist": """
        public enum Dist { CLIENT, DEDICATED_SERVER }
    """,
    "net.minecraftforge.api.distmarker.OnlyIn": """
        public @interface OnlyIn { Dist value(); }
    """,
    "net.minecraftforge.eventbus.api.EventPriority": """
        public enum EventPriority { HIGH, NORMAL }
    """,
    "net.minecraftforge.eventbus.api.SubscribeEvent": """
        @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
        public @interface SubscribeEvent { EventPriority priority() default EventPriority.NORMAL; }
    """,
    "net.minecraftforge.fml.common.Mod": """
        public @interface Mod {
            @interface EventBusSubscriber {
                String modid(); Bus bus(); net.minecraftforge.api.distmarker.Dist value();
                enum Bus { FORGE }
            }
        }
    """,
    "net.minecraft.resources.ResourceLocation": """
        public record ResourceLocation(String value) {
            public String toString() { return value; }
        }
    """,
    "net.minecraftforge.client.gui.overlay.NamedGuiOverlay": """
        public record NamedGuiOverlay(net.minecraft.resources.ResourceLocation id) {}
    """,
    "net.minecraftforge.client.gui.overlay.VanillaGuiOverlay": """
        public enum VanillaGuiOverlay {
            VIGNETTE, SPYGLASS, HELMET, FROSTBITE, PORTAL, HOTBAR, CROSSHAIR,
            BOSS_EVENT_PROGRESS, PLAYER_HEALTH, ARMOR_LEVEL, FOOD_LEVEL, AIR_LEVEL,
            MOUNT_HEALTH, JUMP_BAR, EXPERIENCE_BAR, ITEM_NAME, SLEEP_FADE, POTION_ICONS,
            DEBUG_TEXT, FPS_GRAPH, RECORD_OVERLAY, TITLE_TEXT, SUBTITLES, SCOREBOARD,
            CHAT_PANEL, PLAYER_LIST;
            private final NamedGuiOverlay overlay = new NamedGuiOverlay(
                new net.minecraft.resources.ResourceLocation("minecraft:" + name().toLowerCase(java.util.Locale.ROOT)));
            public NamedGuiOverlay type() { return overlay; }
        }
    """,
    "net.minecraftforge.client.event.RenderGuiOverlayEvent": """
        public class RenderGuiOverlayEvent {
            private final net.minecraftforge.client.gui.overlay.NamedGuiOverlay overlay;
            private final net.minecraft.client.gui.GuiGraphics graphics;
            private boolean canceled;
            public RenderGuiOverlayEvent(net.minecraftforge.client.gui.overlay.NamedGuiOverlay o,
                                         net.minecraft.client.gui.GuiGraphics g) { overlay=o; graphics=g; }
            public net.minecraftforge.client.gui.overlay.NamedGuiOverlay getOverlay() { return overlay; }
            public net.minecraft.client.gui.GuiGraphics getGuiGraphics() { return graphics; }
            public void setCanceled(boolean value) { canceled=value; }
            public boolean isCanceled() { return canceled; }
            public static class Pre extends RenderGuiOverlayEvent {
                public Pre(net.minecraftforge.client.gui.overlay.NamedGuiOverlay o,net.minecraft.client.gui.GuiGraphics g){super(o,g);}
            }
            public static class Post extends RenderGuiOverlayEvent {
                public Post(net.minecraftforge.client.gui.overlay.NamedGuiOverlay o,net.minecraft.client.gui.GuiGraphics g){super(o,g);}
            }
        }
    """,
    "net.minecraftforge.client.event.RenderGuiEvent": """
        public class RenderGuiEvent {
            private final net.minecraft.client.gui.GuiGraphics graphics;
            public RenderGuiEvent(net.minecraft.client.gui.GuiGraphics g) { graphics=g; }
            public net.minecraft.client.gui.GuiGraphics getGuiGraphics() { return graphics; }
            public static class Post extends RenderGuiEvent {
                public Post(net.minecraft.client.gui.GuiGraphics g){super(g);}
            }
        }
    """,
    "net.minecraft.client.CameraType": """
        public enum CameraType { FIRST_PERSON, THIRD_PERSON_BACK, THIRD_PERSON_FRONT }
    """,
    "net.minecraft.client.OptionInstance": """
        public class OptionInstance<T> { private final T value;
            public OptionInstance(T value){this.value=value;} public T get(){return value;}}
    """,
    "net.minecraft.client.Options": """
        public class Options {
            public boolean hideGui; public CameraType camera=CameraType.FIRST_PERSON;
            public CameraType getCameraType(){return camera;}
            public OptionInstance<Integer> fov(){return new OptionInstance<>(70);}
        }
    """,
    "net.minecraft.world.entity.Entity": """
        public class Entity {}
    """,
    "net.minecraft.client.player.LocalPlayer": """
        public class LocalPlayer extends net.minecraft.world.entity.Entity {
            public net.minecraft.world.entity.Entity vehicle;
            public net.minecraft.world.entity.Entity getVehicle(){probe.Trace.queries++;return vehicle;}
        }
    """,
    "net.minecraft.client.multiplayer.ClientLevel": """
        public class ClientLevel { public long time=8; public long getGameTime(){return time;} }
    """,
    "com.mojang.blaze3d.platform.Window": """
        public class Window {
            public int width=960,height=540;
            public int getGuiScaledWidth(){return width;} public int getGuiScaledHeight(){return height;}
            public int getWidth(){return width;} public int getHeight(){return height;}
            public double getGuiScale(){return 1.0;}
        }
    """,
    "net.minecraft.client.Camera": """
        public class Camera {
            public net.minecraft.world.phys.Vec3 getPosition(){return net.minecraft.world.phys.Vec3.ZERO;}
            public org.joml.Quaternionf rotation(){return new org.joml.Quaternionf();}
        }
    """,
    "net.minecraft.client.renderer.GameRenderer": """
        public class GameRenderer {
            public net.minecraft.client.Camera getMainCamera(){return new net.minecraft.client.Camera();}
            public static Object getPositionColorShader(){return null;}
        }
    """,
    "net.minecraft.client.Minecraft": """
        public class Minecraft {
            private static final Minecraft INSTANCE=new Minecraft();
            public net.minecraft.client.player.LocalPlayer player;
            public net.minecraft.client.multiplayer.ClientLevel level;
            public Options options=new Options(); public Object screen;
            public net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();
            public net.minecraft.client.renderer.GameRenderer gameRenderer=new net.minecraft.client.renderer.GameRenderer();
            public final com.mojang.blaze3d.platform.Window window=new com.mojang.blaze3d.platform.Window();
            public static Minecraft getInstance(){return INSTANCE;}
            public com.mojang.blaze3d.platform.Window getWindow(){return window;}
            public float getFrameTime(){return 0.5f;}
        }
    """,
    "net.minecraft.core.BlockPos": """
        public record BlockPos(int x,int y,int z) { public static final BlockPos ZERO=new BlockPos(0,0,0); }
    """,
    "net.minecraft.world.phys.Vec3": """
        public class Vec3 { public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
            public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }
    """,
    "net.minecraft.util.Mth": """
        public class Mth { public static float clamp(float a,float b,float c){return Math.max(b,Math.min(c,a));} }
    """,
    "org.joml.Matrix4f": """
        public class Matrix4f {
            public Matrix4f perspective(float a,float b,float c,float d){return this;}
            public Matrix4f rotation(Quaternionf q){return this;}
        }
    """,
    "org.joml.Quaternionf": """
        public class Quaternionf { public Quaternionf conjugate(Quaternionf q){return q;} }
    """,
    "org.joml.Vector4f": """
        public class Vector4f { public float x,y,z,w;
            public Vector4f(float x,float y,float z,float w){this.x=x;this.y=y;this.z=z;this.w=w;}
            public Vector4f mul(Matrix4f m){return this;} }
    """,
    "com.mojang.blaze3d.vertex.PoseStack": """
        public class PoseStack { public Pose last(){return new Pose();}
            public static class Pose { public org.joml.Matrix4f pose(){return new org.joml.Matrix4f();} } }
    """,
    "net.minecraft.client.gui.Font": """
        public class Font { public int width(String s){return s.length()*6;} }
    """,
    "net.minecraft.client.gui.GuiGraphics": """
        public class GuiGraphics {
            public void fill(int x0,int y0,int x1,int y1,int c){probe.Trace.add("fill",x0,y0,x1,y1,c);}
            public void renderOutline(int x,int y,int w,int h,int c){probe.Trace.add("outline",x,y,w,h,c);}
            public int drawString(Font f,String s,int x,int y,int c,boolean shadow){probe.Trace.add("text",s,x,y,c,shadow);return f.width(s);}
            public int drawString(Font f,String s,int x,int y,int c){return drawString(f,s,x,y,c,true);}
            public void drawCenteredString(Font f,String s,int x,int y,int c){probe.Trace.add("center",s,x,y,c);}
            public com.mojang.blaze3d.vertex.PoseStack pose(){return new com.mojang.blaze3d.vertex.PoseStack();}
            public void flush(){probe.Trace.add("flush");}
        }
    """,
    "com.mojang.blaze3d.vertex.VertexFormat": """
        public class VertexFormat { public enum Mode { QUADS, TRIANGLE_FAN, TRIANGLE_STRIP } }
    """,
    "com.mojang.blaze3d.vertex.DefaultVertexFormat": """
        public class DefaultVertexFormat { public static final Object POSITION_COLOR=new Object(); }
    """,
    "com.mojang.blaze3d.vertex.VertexConsumer": """
        public interface VertexConsumer {}
    """,
    "com.mojang.blaze3d.vertex.BufferBuilder": """
        public class BufferBuilder implements VertexConsumer {
            private double x,y,z;private float r,g,b,a;
            public BufferBuilder vertex(double x,double y,double z){this.x=x;this.y=y;this.z=z;return this;}
            public BufferBuilder color(float r,float g,float b,float a){this.r=r;this.g=g;this.b=b;this.a=a;return this;}
            public void endVertex(){probe.Trace.vertices++;probe.Trace.add("vertex",x,y,z,r,g,b,a);}
        }
    """,
    "com.mojang.blaze3d.systems.RenderSystem": """
        public class RenderSystem {
            public static void enableBlend(){probe.Trace.add("enableBlend");}
            public static void disableBlend(){probe.Trace.add("disableBlend");}
            public static void defaultBlendFunc(){probe.Trace.add("defaultBlendFunc");}
            public static void setShader(java.util.function.Supplier<?> s){probe.Trace.add("setShader");}
        }
    """,
    "com.yourname.radaraddon.RadarAddonMod": """
        public class RadarAddonMod { public static final String MOD_ID="radaraddon"; }
    """,
    "com.yourname.radaraddon.client.ImmediateMeshGuard": """
        public class ImmediateMeshGuard {
            public ImmediateMeshGuard(String s,int n){}
            public com.mojang.blaze3d.vertex.BufferBuilder begin(com.mojang.blaze3d.vertex.VertexFormat.Mode mode,Object format){
                probe.Trace.meshes++;probe.Trace.add("meshBegin",mode.name());return new com.mojang.blaze3d.vertex.BufferBuilder();}
            public void drawIfBuilding(){probe.Trace.add("meshDraw");}
        }
    """,
    "com.yourname.radaraddon.client.GuiShaderSafeMesh": """
        public class GuiShaderSafeMesh {
            public static com.mojang.blaze3d.vertex.VertexConsumer quads(net.minecraft.client.gui.GuiGraphics g){
                probe.Trace.add("guiMeshBegin");return new com.mojang.blaze3d.vertex.BufferBuilder();}
            public static void quad(com.mojang.blaze3d.vertex.VertexConsumer v,org.joml.Matrix4f m,
                float x0,float y0,float x1,float y1,float x2,float y2,float x3,float y3,float r,float g,float b,float a){
                probe.Trace.vertices+=4;probe.Trace.add("quad",x0,y0,x1,y1,x2,y2,x3,y3,r,g,b,a);}
            public static void restoreAfterGuiMesh(){probe.Trace.add("guiMeshRestore");}
        }
    """,
    "com.yourname.radaraddon.carrier.CarrierGhostPlane": """
        public class CarrierGhostPlane {
            public int id,squadronId,state;
            public double x,y,z,orbitCx,orbitCz,xferExitX,xferExitZ,xferEntryX,xferEntryZ;
            public float orbitRadius;
            public boolean transfer;
            public boolean hasOrbit(){return orbitRadius>0;} public boolean hasXfer(){return transfer;}
        }
    """,
    "com.yourname.radaraddon.carrier.CarrierPlaneState": """
        public enum CarrierPlaneState { DECK,LAUNCH,CRUISE,ATTACK,RETURN,APPROACH,RECOVER;
            public static CarrierPlaneState byId(int i){return values()[Math.floorMod(i,values().length)];} }
    """,
    "com.yourname.radaraddon.carrier.CarrierSquadron": """
        public class CarrierSquadron {
            public static final int MAX=4,ST_READY=0,ST_ATTACK=2,ST_AIR=1,ST_RECALL=3,ST_COOL=4;
            public int id,status,size=4,liveCount=4,ammoLoaded=8,ammoMax=8,bombKind;
            public boolean isGun(){return bombKind==3;} public boolean isTorpedo(){return bombKind==2;}
            public boolean isAphe(){return bombKind==1;} public boolean isTimedFuze(){return false;}
        }
    """,
    "com.yourname.radaraddon.carrier.CarrierConfig": """
        public class CarrierConfig { public static boolean BOMB_STOCK_INFINITE;
            public static int ammoPerPlane(int k){return k==3?100:2;}
            public static String bombKindLabel(int k){return "kind"+k;} }
    """,
    "com.yourname.radaraddon.client.CarrierClientGhosts": """
        public class CarrierClientGhosts {
            public static final java.util.List<com.yourname.radaraddon.carrier.CarrierGhostPlane> planes=new java.util.ArrayList<>();
            public static java.util.List<com.yourname.radaraddon.carrier.CarrierGhostPlane> sample(float pt){probe.Trace.samples++;return planes;}
        }
    """,
    "com.yourname.radaraddon.network.EnterCarrierTacticalPacket": """
        public class EnterCarrierTacticalPacket { public int bombStock,waveSize=2,strikeSrc;public double x,y,z; }
    """,
    "com.yourname.radaraddon.network.CarrierTacticalStatusPacket": """
        public class CarrierTacticalStatusPacket {
            public int bombStock,waveSize,strikeSrc,deck,air,attack,landing,ready,cooling,slotMask,
                visibleSquads,assembleTarget,assemblePending,fleetTotal; public boolean radarLock;
            public java.util.List<com.yourname.radaraddon.carrier.CarrierSquadron> squadrons=java.util.List.of();
        }
    """,
    "com.yourname.radaraddon.network.CarrierSquadronCommandPacket": """
        public class CarrierSquadronCommandPacket {
            public enum Action { MERGE,LAUNCH,RECALL,ABORT,DISBAND,SET_BOMB,SET_FUZE,SET_SIZE,SET_ASSEMBLE,START_ASSEMBLE }
            public CarrierSquadronCommandPacket(net.minecraft.core.BlockPos p,Action a,int... v){}
        }
    """,
    "com.yourname.radaraddon.network.RadarAddonNetwork": """
        public class RadarAddonNetwork { public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();
            public void sendToServer(Object o){} }
    """,
    "com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile": """
        public class NavalLandingPodProjectile extends net.minecraft.world.entity.Entity {
            public boolean cradled,landed;public int pen=150,ticks=400,seats=3;
            public boolean isCradled(){return cradled;}public boolean isLanded(){return landed;}
            public int getPen(){return pen;}public int landLeftTicks(){return ticks;}
            public java.util.List<Integer> getPassengers(){return java.util.Collections.nCopies(seats,1);}
        }
    """,
    "com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodOps": """
        public class NavalLandingPodOps { public static final int MAX_SEATS=6; }
    """,
}


TRACE = r"""
package probe;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
public class Trace {
    public static int queries,samples,projections,vertices,meshes;
    public static final List<String> commands=new ArrayList<>();
    public static void add(String op,Object... args){commands.add(op+Arrays.deepToString(args));}
    public static String digest(){
        try {
            MessageDigest m=MessageDigest.getInstance("SHA-256");
            for(String s:commands){m.update(s.getBytes(StandardCharsets.UTF_8));m.update((byte)10);}
            return HexFormat.of().formatHex(m.digest());
        }catch(Exception e){throw new RuntimeException(e);}
    }
    public static void clear(){queries=samples=projections=vertices=meshes=0;commands.clear();}
}
"""


DRIVER = r"""
package probe;
import java.lang.reflect.*;
import java.util.*;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.carrier.*;
import com.yourname.radaraddon.munitions.big_cannon.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public class HudCostProbe {
    static final Minecraft mc=Minecraft.getInstance();
    static final Class<?>[] HUDS={CarrierTacticalHud.class,PeriscopeHudRenderer.class,NavalLandingPodCabinHud.class};
    static final String[] KEYS={"carrier","periscope","pod"};
    static final Map<String,Stat> stats=new LinkedHashMap<>();
    static int preQueries,preCalls,crosshairCanceled,vanillaCrosshair,guiPasses;
    static boolean allCanceled,globalCanceled,debugEnabled;
    static class Stat {
        int invocations,drawPasses,queries,samples,projections,vertices,meshes,commands;
        final List<String> digests=new ArrayList<>();
        String json(){return "{\"invocations\":"+invocations+",\"draw_passes\":"+drawPasses+
            ",\"entity_queries\":"+queries+",\"ghost_samples\":"+samples+",\"projections\":"+projections+
            ",\"vertices\":"+vertices+",\"mesh_begins\":"+meshes+",\"commands\":"+commands+
            ",\"pass_digests\":["+String.join(",",digests)+"]}";}
    }
    static void reset(){
        CarrierTacticalController.active=false;CarrierTacticalController.carrierPos=null;
        CarrierTacticalHud.onExit();CarrierTacticalHud.squadrons.clear();CarrierTacticalHud.visibleSquads=1;
        CarrierClientGhosts.planes.clear();
        PeriscopeClientController.isActive=false;PeriscopeClientController.transition=false;
        PeriscopeClientController.entering=false;PeriscopeClientController.progress=.75f;
        mc.player=new LocalPlayer();mc.level=new ClientLevel();mc.options=new Options();mc.screen=null;
        mc.window.width=960;mc.window.height=540;
        allCanceled=globalCanceled=debugEnabled=false;
        stats.clear();for(String k:KEYS)stats.put(k,new Stat());
        preQueries=preCalls=crosshairCanceled=vanillaCrosshair=guiPasses=0;
        Trace.clear();
    }
    static void dispatch(Object event)throws Exception{
        for(int k=0;k<HUDS.length;k++)for(Method m:HUDS[k].getDeclaredMethods()){
            if(!m.isAnnotationPresent(SubscribeEvent.class)||m.getParameterCount()!=1||!m.getParameterTypes()[0].isInstance(event))continue;
            Trace.clear();Stat s=stats.get(KEYS[k]);s.invocations++;
            m.invoke(null,event);
            s.queries+=Trace.queries;s.samples+=Trace.samples;s.projections+=Trace.projections;
            s.vertices+=Trace.vertices;s.meshes+=Trace.meshes;s.commands+=Trace.commands.size();
            if(!Trace.commands.isEmpty()){s.drawPasses++;s.digests.add("\""+Trace.digest()+"\"");}
        }
    }
    static void frame()throws Exception{
        if(globalCanceled)return;
        guiPasses++;
        GuiGraphics g=new GuiGraphics();
        List<NamedGuiOverlay> entries=new ArrayList<>();
        for(VanillaGuiOverlay v:VanillaGuiOverlay.values())entries.add(v.type());
        for(int i=0;i<7;i++)entries.add(new NamedGuiOverlay(new net.minecraft.resources.ResourceLocation("other:overlay_"+i)));
        for(NamedGuiOverlay overlay:entries){
            RenderGuiOverlayEvent.Pre pre=new RenderGuiOverlayEvent.Pre(overlay,g);
            // Production control methods. Priority-HIGH pod filter runs first.
            Trace.clear();NavalLandingPodCabinClient.hideCrosshair(pre);
            preQueries+=Trace.queries;preCalls++;
            if(!pre.isCanceled())CarrierTacticalController.onRenderGui(pre);
            if(!pre.isCanceled())PeriscopeClientController.onRenderGui(pre);
            if(allCanceled)pre.setCanceled(true);
            if(overlay==VanillaGuiOverlay.CROSSHAIR.type()&&pre.isCanceled())crosshairCanceled++;
            if(pre.isCanceled())continue;
            if(overlay==VanillaGuiOverlay.CROSSHAIR.type()&&mc.options!=null&&!mc.options.hideGui)vanillaCrosshair++;
            // Debug flags affect the overlay's own content, not Post dispatch.
            if(debugEnabled&&(overlay==VanillaGuiOverlay.DEBUG_TEXT.type()||overlay==VanillaGuiOverlay.FPS_GRAPH.type())){
                g.fill(0,0,1,1,0xff000000);
            }
            dispatch(new RenderGuiOverlayEvent.Post(overlay,g));
        }
        dispatch(new RenderGuiEvent.Post(g));
    }
    static NavalLandingPodProjectile pod(boolean landed,boolean cradled){
        NavalLandingPodProjectile p=new NavalLandingPodProjectile();p.landed=landed;p.cradled=cradled;mc.player.vehicle=p;return p;
    }
    static void carrier(boolean populated){
        CarrierTacticalController.active=true;CarrierTacticalController.carrierPos=net.minecraft.core.BlockPos.ZERO;
        if(!populated)return;
        CarrierTacticalHud.visibleSquads=4;
        for(int i=1;i<=4;i++){
            CarrierSquadron sq=new CarrierSquadron();sq.id=i;sq.bombKind=i-1;sq.status=CarrierSquadron.ST_AIR;
            CarrierTacticalHud.squadrons.add(sq);
        }
        for(int i=0;i<6;i++){
            CarrierGhostPlane p=new CarrierGhostPlane();p.id=i+1;p.squadronId=i%2+1;p.state=CarrierPlaneState.CRUISE.ordinal();
            p.x=50+i*10;p.y=80;p.z=110+i*6;p.orbitCx=60;p.orbitCz=100;p.orbitRadius=24;
            p.transfer=i%2==0;p.xferExitX=40;p.xferExitZ=80;p.xferEntryX=95;p.xferEntryZ=125;
            CarrierClientGhosts.planes.add(p);
        }
    }
    static void output(String name){
        List<String> rows=new ArrayList<>();for(var e:stats.entrySet())rows.add("\""+e.getKey()+"\":"+e.getValue().json());
        System.out.println("{\"scenario\":\""+name+"\",\"gui_passes\":"+guiPasses+
            ",\"overlay_entries_per_pass\":33,\"pod_pre_queries\":"+preQueries+",\"pod_pre_calls\":"+preCalls+
            ",\"crosshair_canceled\":"+crosshairCanceled+",\"vanilla_crosshair\":"+vanillaCrosshair+
            ",\"hud\":{"+String.join(",",rows)+"}}");
    }
    public static void main(String[] args)throws Exception{
        String[] scenarios={"idle","idle_hidden","idle_third","no_player","no_options",
            "carrier_active","carrier_populated","carrier_debug_on","carrier_screen","carrier_hidden",
            "carrier_third","carrier_all_overlay_canceled","carrier_gui_canceled","carrier_lifecycle",
            "periscope_active","periscope_debug_on","periscope_hidden","periscope_third",
            "periscope_enter_start","periscope_enter_middle","periscope_enter_late","periscope_exit_middle",
            "periscope_exit_end","periscope_all_overlay_canceled","periscope_gui_canceled","periscope_lifecycle",
            "pod_flying","pod_cradled","pod_landed","pod_ttl_warning","pod_hidden","pod_third_back",
            "pod_third_front","pod_all_overlay_canceled","pod_gui_canceled","pod_wrong_vehicle",
            "pod_lifecycle","pod_small_window"};
        for(String name:scenarios){
            reset();
            switch(name){
                case "idle_hidden" -> mc.options.hideGui=true;
                case "idle_third" -> mc.options.camera=CameraType.THIRD_PERSON_BACK;
                case "no_player" -> {mc.player=null;mc.level=null;}
                case "no_options" -> mc.options=null;
                case "carrier_active" -> carrier(false);
                case "carrier_populated" -> carrier(true);
                case "carrier_debug_on" -> {carrier(true);debugEnabled=true;}
                case "carrier_screen" -> {carrier(true);mc.screen=new Object();}
                case "carrier_hidden" -> {carrier(true);mc.options.hideGui=true;}
                case "carrier_third" -> {carrier(true);mc.options.camera=CameraType.THIRD_PERSON_BACK;}
                case "carrier_all_overlay_canceled" -> {carrier(true);allCanceled=true;}
                case "carrier_gui_canceled" -> {carrier(true);globalCanceled=true;}
                case "carrier_lifecycle" -> {
                    carrier(true);frame();CarrierTacticalController.active=false;CarrierTacticalHud.onExit();
                    mc.player=null;mc.level=null;frame();mc.player=new LocalPlayer();mc.level=new ClientLevel();
                    carrier(false);
                }
                case "periscope_active" -> PeriscopeClientController.isActive=true;
                case "periscope_debug_on" -> {PeriscopeClientController.isActive=true;debugEnabled=true;}
                case "periscope_hidden" -> {PeriscopeClientController.isActive=true;mc.options.hideGui=true;}
                case "periscope_third" -> {PeriscopeClientController.isActive=true;mc.options.camera=CameraType.THIRD_PERSON_BACK;}
                case "periscope_enter_start","periscope_enter_middle","periscope_enter_late" -> {
                    PeriscopeClientController.transition=true;PeriscopeClientController.entering=true;
                    PeriscopeClientController.progress=name.endsWith("start")?0f:name.endsWith("middle")?.5f:.9f;
                }
                case "periscope_exit_middle","periscope_exit_end" -> {
                    PeriscopeClientController.transition=true;PeriscopeClientController.progress=name.endsWith("end")?1f:.5f;
                }
                case "periscope_all_overlay_canceled" -> {PeriscopeClientController.isActive=true;allCanceled=true;}
                case "periscope_gui_canceled" -> {PeriscopeClientController.isActive=true;globalCanceled=true;}
                case "periscope_lifecycle" -> {
                    PeriscopeClientController.isActive=true;frame();PeriscopeClientController.isActive=false;
                    mc.player=null;mc.level=null;frame();mc.player=new LocalPlayer();mc.level=new ClientLevel();
                    PeriscopeClientController.transition=true;PeriscopeClientController.entering=true;
                }
                case "pod_flying" -> pod(false,false);
                case "pod_cradled" -> pod(false,true);
                case "pod_landed" -> pod(true,false);
                case "pod_ttl_warning" -> {pod(true,false).ticks=101;NavalLandingPodCabinClient.warn=true;}
                case "pod_hidden" -> {pod(false,false);mc.options.hideGui=true;}
                case "pod_third_back" -> {pod(false,false);mc.options.camera=CameraType.THIRD_PERSON_BACK;}
                case "pod_third_front" -> {pod(false,false);mc.options.camera=CameraType.THIRD_PERSON_FRONT;}
                case "pod_all_overlay_canceled" -> {pod(false,false);allCanceled=true;}
                case "pod_gui_canceled" -> {pod(false,false);globalCanceled=true;}
                case "pod_wrong_vehicle" -> mc.player.vehicle=new Entity();
                case "pod_lifecycle" -> {
                    pod(false,false);frame();mc.player.vehicle=null;frame();
                    mc.level=new ClientLevel();pod(true,false);frame();
                    mc.options.camera=CameraType.THIRD_PERSON_FRONT;frame();
                    mc.player=null;mc.level=null;frame();
                    mc.player=new LocalPlayer();mc.level=new ClientLevel();mc.options.camera=CameraType.FIRST_PERSON;
                    pod(false,true);
                }
                case "pod_small_window" -> {pod(true,false);mc.window.width=320;mc.window.height=180;}
                default -> {}
            }
            frame();output(name);NavalLandingPodCabinClient.warn=false;
        }
        // The old no-argument API remains valid; same null/flying/cradled/landed phase values.
        reset();List<Integer> values=new ArrayList<>();
        values.add(NavalLandingPodCabinClient.phase());pod(false,false);values.add(NavalLandingPodCabinClient.phase());
        pod(false,true);values.add(NavalLandingPodCabinClient.phase());pod(true,false);values.add(NavalLandingPodCabinClient.phase());
        System.out.println("{\"scenario\":\"phase_api\",\"values\":"+values+"}");
    }
}
"""


def controller_stubs(root: Path) -> dict[str, str]:
    carrier = (root / CLIENT / "CarrierTacticalController.java").read_text(encoding="utf-8")
    peri = (root / CLIENT / "PeriscopeClientController.java").read_text(encoding="utf-8")
    pod = (root / CLIENT / "NavalLandingPodCabinClient.java").read_text(encoding="utf-8")
    prefix = "com.yourname.radaraddon.client."
    imports = """
        import net.minecraft.client.Minecraft;
        import net.minecraft.world.entity.Entity;
        import net.minecraftforge.client.event.RenderGuiOverlayEvent;
        import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
        import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
        import org.jetbrains.annotations.Nullable;
    """
    return {
        prefix + "CarrierTacticalController": imports + """
            public class CarrierTacticalController {
                public static boolean active;public static double deckY=70;
                public static net.minecraft.core.BlockPos carrierPos;
                public static int[] projectWorldToGui(double x,double y,double z){probe.Trace.projections++;return new int[]{(int)x+300,(int)z+100};}
                public static void exit(){active=false;}public static void fireStrikeAtCrosshair(){}
        """ + methods(carrier, "public static void onRenderGui(")[0] + "}",
        prefix + "PeriscopeClientController": imports + """
            public class PeriscopeClientController {
                public static boolean isActive,transition,entering;public static float progress;
                public static boolean isTransitioning(){return transition;}public static boolean isEntering(){return entering;}
                public static float getTransitionProgress(){return progress;}public static float getZoomDisplay(){return 3.5f;}
                public static float getLookYaw(){return 154.5f;}public static float getReticleScale(){return 1.3f;}
                public static float getMastFraction(){return .6f;}public static float getMastHeight(){return 8.5f;}
                public static String getRangeLabel(){return "1250m";}public static String getStadiaLabel(){return "1210m";}
                public static String getMarkPreviewLabel(){return "MARK";}public static double getRangeMeters(){return 1250;}
        """ + methods(peri, "public static void onRenderGui(")[0] + "}",
        prefix + "NavalLandingPodCabinClient": imports + """
            public class NavalLandingPodCabinClient {
                public static final int PHASE_TUBE=0,PHASE_FLY=1,PHASE_LAND=2;public static boolean warn;
                public static float headingDeg(){return 180;}public static float altitude(){return 120.5f;}
                public static float vsMps(){return -5.5f;}public static float speedMps(){return 45.5f;}
                public static float gLoad(){return 1.5f;}public static boolean impactWarn(){return warn;}
        """ + "\n".join(methods(pod, signature)[index]
                       for signature, index in (("public static NavalLandingPodProjectile pod(", 0),
                                                ("public static boolean inside(", 0),
                                                ("public static void hideCrosshair(", 0)))
        + "\n" + "\n".join(methods(pod, "public static int phase(")) + "}",
    }


def run_java(root: Path) -> list[dict]:
    with tempfile.TemporaryDirectory(prefix="hud-cost-") as tmp:
        temp = Path(tmp)
        sources = temp / "src"
        classes = temp / "classes"
        for fqn, body in {**STUBS, **controller_stubs(root)}.items():
            package, _ = fqn.rsplit(".", 1)
            path = sources / (fqn.replace(".", "/") + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(f"package {package};\n{body}\n", encoding="utf-8")
        for name in HUDS:
            dst = sources / "com/yourname/radaraddon/client" / (name + ".java")
            dst.write_bytes((root / CLIENT / (name + ".java")).read_bytes())
        (sources / "probe").mkdir()
        (sources / "probe/Trace.java").write_text(TRACE, encoding="utf-8")
        (sources / "probe/HudCostProbe.java").write_text(DRIVER, encoding="utf-8")
        args = temp / "javac.args"
        args.write_text("\n".join(str(p) for p in sorted(sources.rglob("*.java"))), encoding="utf-8")
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main",
                        "-source", "17", "-target", "17", "-encoding", "UTF-8", "-d", str(classes), "@" + str(args)], check=True)
        proc = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes), "probe.HudCostProbe"],
                              text=True, capture_output=True, check=True)
        return [json.loads(line) for line in proc.stdout.splitlines() if line.startswith("{")]


def verify(rows: list[dict], baseline: list[dict] | None) -> list[dict]:
    checks = []

    def check(ok: bool, name: str) -> None:
        checks.append({"name": name, "passed": bool(ok)})

    current = {r["scenario"]: r for r in rows}
    check(current["phase_api"]["values"] == [1, 1, 2, 2], "old phase API preserves null/flying/cradled/landed semantics")
    for name, row in current.items():
        if name == "phase_api":
            continue
        h = row["hud"]
        expected_pre = row["gui_passes"] - (1 if name in {"carrier_lifecycle", "periscope_lifecycle", "pod_lifecycle"} else 0)
        if name == "no_player":
            expected_pre = 0
        check(row["pod_pre_queries"] == expected_pre, f"{name}: pod Pre queries only on crosshair while player exists")
        check(h["carrier"]["draw_passes"] <= row["gui_passes"], f"{name}: carrier at most once per GUI pass")
        check(h["periscope"]["draw_passes"] <= row["gui_passes"], f"{name}: periscope at most once per GUI pass")
        check(h["pod"]["entity_queries"] <= row["gui_passes"], f"{name}: HUD resolves at most one pod per GUI pass")
        if name in {"idle_hidden", "idle_third", "no_player", "no_options", "pod_hidden", "pod_third_back", "pod_third_front", "pod_all_overlay_canceled", "pod_gui_canceled"}:
            check(h["pod"]["entity_queries"] == 0 and h["pod"]["draw_passes"] == 0,
                  f"{name}: invisible pod HUD performs no lookup or drawing")
    for kind in ("carrier", "periscope"):
        for suffix in ("active", "debug_on", "hidden", "third", "all_overlay_canceled"):
            check(current[f"{kind}_{suffix}"]["hud"][kind]["draw_passes"] == 1,
                  f"{kind}_{suffix}: one independent full-GUI Post drawing")
        check(current[f"{kind}_gui_canceled"]["hud"][kind]["draw_passes"] == 0,
              f"{kind}: global GUI cancellation still suppresses drawing")
        check(current[f"{kind}_lifecycle"]["hud"][kind]["draw_passes"] == 2,
              f"{kind}: exit/cleared world/re-entry do not retain a frame cache")
    check(current["carrier_screen"]["hud"]["carrier"]["draw_passes"] == 0, "carrier screen guard remains effective")
    for name in ("periscope_enter_start", "periscope_enter_middle", "periscope_enter_late", "periscope_exit_middle", "periscope_exit_end"):
        check(current[name]["hud"]["periscope"]["draw_passes"] == 1, f"{name}: transition is rendered once")
    for name in ("pod_flying", "pod_cradled", "pod_landed", "pod_ttl_warning", "pod_small_window"):
        h = current[name]["hud"]["pod"]
        check(h["entity_queries"] == 1 and h["draw_passes"] == 1, f"{name}: use resolved pod for phase and instruments")
        check(current[name]["crosshair_canceled"] == 1 and current[name]["vanilla_crosshair"] == 0,
              f"{name}: seated vanilla crosshair remains canceled")
    life = current["pod_lifecycle"]
    check(life["hud"]["pod"]["draw_passes"] == 3 and life["hud"]["pod"]["entity_queries"] == 4,
          "pod lifecycle: new entity/world, camera change, dismount and re-entry invalidate naturally")
    check(len(set(life["hud"]["pod"]["pass_digests"])) == 3, "pod lifecycle actually exercises flying, landed and cradled outputs")
    if baseline is not None:
        original = {r["scenario"]: r for r in baseline}
        for name, row in current.items():
            old = original[name]
            if name == "phase_api":
                check(row["values"] == old["values"], "A/B phase API equality")
                continue
            check(row["crosshair_canceled"] == old["crosshair_canceled"] and row["vanilla_crosshair"] == old["vanilla_crosshair"],
                  f"{name}: A/B vanilla crosshair cancellation unchanged")
            for kind in ("carrier", "periscope", "pod"):
                a = row["hud"][kind]
                b = old["hud"][kind]
                if name == f"{kind}_all_overlay_canceled" and kind in {"carrier", "periscope"}:
                    check(a["draw_passes"] == 1 and b["draw_passes"] == 0,
                          f"{name}: external overlay cancellation no longer removes the entire HUD")
                    continue
                old_digests = b["pass_digests"]
                if kind in {"carrier", "periscope"}:
                    check(len(old_digests) == len(a["pass_digests"]) * 2,
                          f"{name}: {kind} original two allowed overlays become one GUI pass")
                    check(old_digests[::2] == old_digests[1::2], f"{name}: {kind} old duplicate draws are equal")
                    old_digests = old_digests[::2]
                check(a["pass_digests"] == old_digests, f"{name}: {kind} draw commands/layout/colours match one original pass")
        for name in ("carrier_active", "carrier_populated"):
            a=current[name]["hud"]["carrier"];b=original[name]["hud"]["carrier"]
            check(a["ghost_samples"] * 2 == b["ghost_samples"], f"{name}: real ghost sampling calls halved")
        a=current["periscope_active"]["hud"]["periscope"];b=original["periscope_active"]["hud"]["periscope"]
        check(a["vertices"] > 0 and a["vertices"] * 2 == b["vertices"], "periscope: real production vertex submissions halved")
        check(current["pod_flying"]["hud"]["pod"]["entity_queries"] < original["pod_flying"]["hud"]["pod"]["entity_queries"],
              "pod: actual getVehicle calls reduced in visible HUD")
    return checks


def hashes(root: Path) -> dict[str, str]:
    return {str(CLIENT / f"{name}.java"): hashlib.sha256((root / CLIENT / f"{name}.java").read_bytes()).hexdigest()
            for name in HUDS + CONTROLLERS}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=ROOT)
    parser.add_argument("--baseline", type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    initial = hashes(args.repo)
    current = run_java(args.repo)
    baseline = run_java(args.baseline) if args.baseline else None
    checks = verify(current, baseline)
    checks.append({"name": "production sources unchanged during probe", "passed": initial == hashes(args.repo)})
    failures = [c["name"] for c in checks if not c["passed"]]
    report = {
        "passed": not failures,
        "scope": "Complete production HUD Java plus extracted production controller filters/lookup/phase; stubbed rendering services, no Minecraft/GPU timing claim",
        "dispatch_reference": "https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/src/main/java/net/minecraftforge/client/gui/overlay/ForgeGui.java",
        "overlay_reference": "https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/src/main/java/net/minecraftforge/client/gui/overlay/VanillaGuiOverlay.java",
        "baseline_visual_limit": "Removing duplicate alpha-blended HUD passes can change accumulated opacity; equality checks cover each original pass, not the twice-composited framebuffer.",
        "source_sha256": initial,
        "baseline_sha256": hashes(args.baseline) if args.baseline else None,
        "checks": checks,
        "current": current,
        "baseline": baseline,
    }
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for failure in failures:
        print("FAIL " + failure)
    print(f"{'PASS' if not failures else 'FAIL'} HUD render cost: {len(checks)-len(failures)}/{len(checks)} checks, {len(current)-1} scenarios")
    for name in ("carrier_populated", "periscope_active", "pod_flying", "idle"):
        row=next(r for r in current if r["scenario"]==name)
        summary={"scenario":name,"pod_pre_queries":row["pod_pre_queries"],
                 "hud":{k:{f:v for f,v in stats.items() if f!="pass_digests"} for k,stats in row["hud"].items()}}
        print(json.dumps(summary, ensure_ascii=False))
    return bool(failures)


if __name__ == "__main__":
    raise SystemExit(main())
