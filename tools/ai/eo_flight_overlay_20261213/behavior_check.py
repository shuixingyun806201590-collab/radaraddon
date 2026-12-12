"""Behavior checks of production EO/flight classes against a recording client environment.

This compiles the real classes, not excerpts. Minecraft, Forge transport/GL, and VS
are isolated fixtures; results are not a Forge build or an in-game acceptance.
Use --negative --baseline-ref <ref> to execute the same short-T contract on old code.
"""
from pathlib import Path
import argparse, json, os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'
S = {}

def stub(name, body):
    package, cls = name.rsplit('/', 1)
    S[name + '.java'] = 'package ' + package.replace('/', '.') + ';\n' + body

stub('net/minecraft/world/phys/Vec3', '''public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 b){return add(b.x,b.y,b.z);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);}public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
 public double lengthSqr(){return x*x+y*y+z*z;}public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);}
 public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}public Vec3 cross(Vec3 b){return new Vec3(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x);}
 public double distanceTo(Vec3 b){return subtract(b).length();}public double distanceToSqr(Vec3 b){return subtract(b).lengthSqr();}
 public Vec3 lerp(Vec3 b,double k){return add(b.subtract(this).scale(k));}
 public static Vec3 directionFromRotation(float p,float y){double pr=Math.toRadians(p),yr=Math.toRadians(y);return new Vec3(-Math.sin(yr)*Math.cos(pr),-Math.sin(pr),Math.cos(yr)*Math.cos(pr));}
 public String toString(){return x+","+y+","+z;}
}''')
stub('net/minecraft/core/BlockPos', '''public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable(){return this;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}''')
stub('net/minecraft/core/Direction', '''public enum Direction {SOUTH(0,0,1,Axis.Z),NORTH(0,0,-1,Axis.Z),WEST(-1,0,0,Axis.X),EAST(1,0,0,Axis.X),UP(0,1,0,Axis.Y),DOWN(0,-1,0,Axis.Y);public enum Axis{X,Y,Z}int x,y,z;Axis a;Direction(int x,int y,int z,Axis a){this.x=x;this.y=y;this.z=z;this.a=a;}public int getStepX(){return x;}public int getStepY(){return y;}public int getStepZ(){return z;}public Axis getAxis(){return a;}}''')
stub('net/minecraft/world/level/block/state/BlockState','public class BlockState {public net.minecraft.core.Direction face=net.minecraft.core.Direction.SOUTH;}')
stub('net/minecraft/client/multiplayer/ClientLevel','public class ClientLevel {public final net.minecraft.world.level.block.state.BlockState block=new net.minecraft.world.level.block.state.BlockState();public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return block;}}')
stub('net/minecraft/network/chat/Component','public record Component(String text){public static Component literal(String text){return new Component(text);}}')
stub('net/minecraft/world/entity/Entity','public class Entity {}')
stub('net/minecraft/client/player/LocalPlayer','''public class LocalPlayer {public Object vehicle=new net.minecraft.world.entity.Entity();public boolean alive=true;public int tickCount=1;public final java.util.List<String> messages=new java.util.ArrayList<>();public Object getVehicle(){return vehicle;}public boolean isAlive(){return alive;}public boolean isPassenger(){return vehicle!=null;}public net.minecraft.world.phys.Vec3 getEyePosition(float t){return new net.minecraft.world.phys.Vec3(0,5,0);}public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.ZERO;}public void displayClientMessage(net.minecraft.network.chat.Component c,boolean b){messages.add(c.text());}}''')
stub('com/mojang/blaze3d/platform/Window','public class Window {public int width=960,height=540;public int getGuiScaledWidth(){return width;}public int getGuiScaledHeight(){return height;}public long getWindow(){return 1;}}')
stub('net/minecraft/client/CameraType','public enum CameraType {FIRST_PERSON,THIRD_PERSON_BACK;public boolean isFirstPerson(){return this==FIRST_PERSON;}}')
stub('net/minecraft/client/Options','public class Options {public boolean hideGui;public CameraType type=CameraType.THIRD_PERSON_BACK;public CameraType getCameraType(){return type;}}')
stub('net/minecraft/client/Camera','public class Camera {public net.minecraft.world.phys.Vec3 at=net.minecraft.world.phys.Vec3.ZERO;public float yaw,pitch;public void m_90572_(float y,float p){yaw=y;pitch=p;}public void m_90584_(double x,double y,double z){at=new net.minecraft.world.phys.Vec3(x,y,z);}public net.minecraft.world.phys.Vec3 getPosition(){return at;}}')
stub('net/minecraft/client/renderer/GameRenderer','public class GameRenderer {public final net.minecraft.client.Camera camera=new net.minecraft.client.Camera();public net.minecraft.client.Camera getMainCamera(){return camera;}}')
stub('net/minecraft/client/gui/Font','public class Font {public int lineHeight=9;public int width(String s){return s==null?0:s.length()*6;}public String plainSubstrByWidth(String s,int w){return s.substring(0,Math.min(s.length(),Math.max(0,w/6)));}}')
stub('net/minecraft/client/gui/GuiGraphics','''public class GuiGraphics {public final java.util.List<int[]> scissors=new java.util.ArrayList<>();public int guiWidth(){return net.minecraft.client.Minecraft.MC.window.width;}public int guiHeight(){return net.minecraft.client.Minecraft.MC.window.height;}public void enableScissor(int x,int y,int r,int b){scissors.add(new int[]{x,y,r,b});}public void disableScissor(){}public void fill(int a,int b,int c,int d,int color){}public void blit(Object... a){}public void drawManaged(Runnable r){r.run();}}''')
stub('net/minecraft/client/Minecraft','''public class Minecraft {public static final Minecraft MC=new Minecraft();public net.minecraft.client.multiplayer.ClientLevel level;public net.minecraft.client.player.LocalPlayer player;public Object screen,connection=new Object();public boolean windowActive=true;public final Options options=new Options();public final net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();public final com.mojang.blaze3d.platform.Window window=new com.mojang.blaze3d.platform.Window();public final net.minecraft.client.renderer.GameRenderer gameRenderer=new net.minecraft.client.renderer.GameRenderer();public static Minecraft getInstance(){return MC;}public boolean isWindowActive(){return windowActive;}public Object getConnection(){return connection;}public com.mojang.blaze3d.platform.Window getWindow(){return window;}}''')
stub('com/mojang/blaze3d/platform/InputConstants','''public class InputConstants {public enum Type{KEYSYM,MOUSE}public record Key(Type type,int value){public Type getType(){return type;}public int getValue(){return value;}}public static final Key UNKNOWN=new Key(Type.KEYSYM,-1);public static boolean isKeyDown(long w,int v){return org.lwjgl.glfw.GLFW.DOWN.contains(v);}}''')
stub('org/lwjgl/glfw/GLFW','''public class GLFW {public static final java.util.Set<Integer> DOWN=new java.util.HashSet<>();public static final int GLFW_PRESS=1,GLFW_RELEASE=0,GLFW_KEY_F=70,GLFW_KEY_G=71,GLFW_KEY_L=76,GLFW_KEY_N=78,GLFW_KEY_V=86,GLFW_KEY_LEFT_BRACKET=91,GLFW_KEY_RIGHT_BRACKET=93,GLFW_KEY_P=80,GLFW_KEY_X=88,GLFW_KEY_M=77,GLFW_KEY_I=73,GLFW_KEY_PERIOD=46;public static int glfwGetMouseButton(long w,int k){return DOWN.contains(k)?GLFW_PRESS:GLFW_RELEASE;}}''')
stub('net/minecraft/client/KeyMapping','''public class KeyMapping {public int clicks;private com.mojang.blaze3d.platform.InputConstants.Key key;public KeyMapping(String n,com.mojang.blaze3d.platform.InputConstants.Type t,int code,String c){key=new com.mojang.blaze3d.platform.InputConstants.Key(t,code);}public com.mojang.blaze3d.platform.InputConstants.Key getKey(){return key;}public void setKey(com.mojang.blaze3d.platform.InputConstants.Key k){key=k;}public boolean consumeClick(){if(clicks<=0)return false;clicks--;return true;}public boolean isDown(){return org.lwjgl.glfw.GLFW.DOWN.contains(key.getValue());}}''')
stub('net/minecraftforge/api/distmarker/Dist','public enum Dist {CLIENT,DEDICATED_SERVER}')
stub('net/minecraftforge/eventbus/api/EventPriority','public enum EventPriority {HIGHEST,HIGH,NORMAL,LOW,LOWEST}')
stub('net/minecraftforge/eventbus/api/SubscribeEvent','public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}')
stub('net/minecraftforge/fml/common/Mod','public @interface Mod {public @interface EventBusSubscriber {String modid();Bus bus() default Bus.FORGE;net.minecraftforge.api.distmarker.Dist[] value() default {};public enum Bus {FORGE,MOD}}}')
stub('net/minecraftforge/event/TickEvent','public class TickEvent {public enum Phase {START,END}public static class ClientTickEvent {public final Phase phase;public ClientTickEvent(Phase p){phase=p;}}}')
stub('net/minecraftforge/client/event/RegisterKeyMappingsEvent','public class RegisterKeyMappingsEvent {public void register(net.minecraft.client.KeyMapping k){}}')
stub('net/minecraftforge/client/event/InputEvent','''public class InputEvent {public static class Key {int key,action;public Key(int k,int a){key=k;action=a;}public int getKey(){return key;}public int getAction(){return action;}}public static class MouseScrollingEvent {public double delta;public boolean canceled;public MouseScrollingEvent(double d){delta=d;}public double getScrollDelta(){return delta;}public void setCanceled(boolean b){canceled=b;}}}''')
stub('net/minecraftforge/client/event/RenderGuiEvent','public class RenderGuiEvent {private final net.minecraft.client.gui.GuiGraphics g;public RenderGuiEvent(net.minecraft.client.gui.GuiGraphics g){this.g=g;}public net.minecraft.client.gui.GuiGraphics getGuiGraphics(){return g;}public static class Pre extends RenderGuiEvent {public Pre(net.minecraft.client.gui.GuiGraphics g){super(g);}}public static class Post extends RenderGuiEvent {public Post(net.minecraft.client.gui.GuiGraphics g){super(g);}}}')
stub('net/minecraftforge/client/event/RenderLevelStageEvent','public class RenderLevelStageEvent {public enum Stage {AFTER_PARTICLES,AFTER_LEVEL}private Stage stage;public RenderLevelStageEvent(Stage s){stage=s;}public Stage getStage(){return stage;}}')
stub('net/minecraftforge/client/event/ViewportEvent','''public class ViewportEvent {public static class ComputeCameraAngles {public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.MC.gameRenderer.camera;}public double getPartialTick(){return .5;}public void setYaw(float v){}public void setPitch(float v){}public void setRoll(float v){}}public static class ComputeFov {public boolean usedConfiguredFov(){return true;}public net.minecraft.client.Camera getCamera(){return net.minecraft.client.Minecraft.MC.gameRenderer.camera;}public double getFOV(){return 70;}public void setFOV(double v){}}}''')
stub('net/minecraftforge/fml/util/ObfuscationReflectionHelper','public class ObfuscationReflectionHelper {public static java.lang.reflect.Method findMethod(Class<?> c,String n,Class<?>...a){try{return c.getDeclaredMethod(n,a);}catch(Exception e){throw new IllegalArgumentException(e);}}}')
stub('net/minecraft/world/phys/AABB','public class AABB {public net.minecraft.world.phys.Vec3 getCenter(){return new Vec3(0,0,0);}public double getXsize(){return 10;}public double getZsize(){return 10;}}')
stub('net/minecraft/world/phys/HitResult','public class HitResult {public enum Type{MISS,BLOCK,ENTITY}public Type getType(){return Type.MISS;}public Vec3 getLocation(){return Vec3.ZERO;}}')
stub('net/minecraft/world/level/ClipContext','public class ClipContext {public enum Block {VISUAL}public enum Fluid{NONE}public ClipContext(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,Block c,Fluid d,Object p){}}')
stub('org/valkyrienskies/mod/common/world/RaycastUtilsKt','public class RaycastUtilsKt {public static net.minecraft.world.phys.HitResult clipIncludeShips(Object l,Object c,boolean b,long id){return new net.minecraft.world.phys.HitResult();}}')
stub(P+'RadarAddonMod','public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Log LOGGER=new Log();public static class Log {public void error(String s,Throwable t){}public void warn(String s,Throwable t){}}}')
stub(P+'LaserPodRackScan','public class LaserPodRackScan {public static boolean isOpticalSeekerKind(byte k){return k==1;}public static boolean isLaserSeekerKind(byte k){return k==2;}public static byte kindOf(Object s){return 1;}public static String zhName(byte k,int n){return "TEST";}}')
stub(P+'bread/procedures/RackVsLaunch','public class RackVsLaunch {public static net.minecraft.core.Direction facing(net.minecraft.world.level.block.state.BlockState s){return s.face;}}')
stub(P+'network/AirbornePylonSnap','public record AirbornePylonSnap(net.minecraft.core.BlockPos pos,String label,byte kind,byte count,byte tubeMax,boolean loaded){public String hudTag(){return label;}}')
stub(P+'network/LaserPodRackEntry','public record LaserPodRackEntry(byte kind,int count){}')
stub(P+'client/HeadTrackRenderer','public class HeadTrackRenderer {public static net.minecraft.core.BlockPos activeRadarPos,activeFcrPos;public static boolean alt,cursor;public static boolean altInteractionWanted(){return alt;}public static boolean captureCraftHudMouse(double y,double p){return cursor;}}')
stub(P+'client/KeyBindings','public class KeyBindings {public static final net.minecraft.client.KeyMapping HUD_EO=key(84),HUD_CUE_LOCK=key(70),HUD_RADAR_MODE=key(71),HEADTRACK_LOCK=key(66),WORLD_MAP=key(74),HUD_FIRE=key(88);public static net.minecraft.client.KeyMapping key(int n){return new net.minecraft.client.KeyMapping("key",com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,n,"test");}}')
stub(P+'client/hmd/HudRadarScope','public class HudRadarScope {public static com.yourname.radaraddon.network.AirbornePylonSnap selected;public static com.yourname.radaraddon.network.AirbornePylonSnap selectedPylon(net.minecraft.core.BlockPos p){return selected;}}')
stub(P+'client/LaserPodClientController','''public class LaserPodClientController {public static boolean active,rackView;public static net.minecraft.core.BlockPos selected;public static boolean isActive(){return active;}public static boolean isRackView(){return rackView;}public static net.minecraft.core.BlockPos selectedSeekerRack(){return selected;}public static java.util.List<com.yourname.radaraddon.network.LaserPodRackEntry> getRackSlots(){return java.util.List.of();}public static int getSelectedRack(){return -1;}}''')
stub(P+'client/MissileChaseCamController','public class MissileChaseCamController {public static boolean active;public static boolean isActive(){return active;}public static boolean isMitlSteer(){return false;}public static void orbitMouse(double y,double p){}}')
stub(P+'client/MitlFlightRoster','public class MitlFlightRoster {public static Object selectedSlot(){return null;}}')
stub(P+'client/display/MissileChaseFeedCapture','''public class MissileChaseFeedCapture {public static boolean capturing,focused;public static int requests,clears;public static net.minecraft.world.phys.Vec3 eye,look;public static void requestPose(net.minecraft.world.phys.Vec3 e,net.minecraft.world.phys.Vec3 l,float f){requestPose(e,l,f,false);}public static void requestPose(net.minecraft.world.phys.Vec3 e,net.minecraft.world.phys.Vec3 l,float f,boolean focus){eye=e;look=l;focused=focus;requests++;}public static void clearPose(){eye=look=null;clears++;}public static boolean poseFrame(){return eye!=null;}public static Object textureLocation(){return null;}public static boolean isCapturing(){return capturing;}}''')
stub(P+'client/CameraOwnership','public class CameraOwnership {public static boolean blocked;public static boolean observerBlocked(){return blocked||LaserPodClientController.active||MissileChaseCamController.active;}public static boolean feedCapturing(){return com.yourname.radaraddon.client.display.MissileChaseFeedCapture.capturing;}}')
stub(P+'client/ControlCraftCameraCompat','public class ControlCraftCameraCompat {public static net.minecraft.world.phys.Vec3 initial=new net.minecraft.world.phys.Vec3(0,0,1);public static net.minecraft.world.phys.Vec3 lookVec(Object mc){return initial;}}')
stub(P+'client/CameraPositions','public class CameraPositions {public static void set(net.minecraft.client.Camera c,net.minecraft.world.phys.Vec3 p){c.at=p;}}')
stub(P+'client/ShaderPipelineCompat','public class ShaderPipelineCompat {public static boolean shadowPass(){return false;}}')
for n in ('client/RadioWheelOverlay','crew/client/CrewWheel','client/LimbTentacleOverlay','client/console/ConsoleStickCapture'):
    stub(P+n,'public class '+n.rsplit('/',1)[1]+' {public static boolean captureMouse(double y,double p){return false;}}')
stub(P+'client/observer/ObserverController','public class ObserverController {public static boolean active(){return false;}public static boolean captureMouse(double y,double p){return false;}}')
stub(P+'vs2/VsPhysics','''public class VsPhysics {public static final Object SHIP=new Object();public static double yaw;public static net.minecraft.world.phys.Vec3 origin=new net.minecraft.world.phys.Vec3(100,500,-200);public static Object shipAt(Object level,Object pos){return SHIP;}public static Object seatedShip(Object player){return SHIP;}public static net.minecraft.world.phys.Vec3 directionToWorld(Object ship,net.minecraft.world.phys.Vec3 v,boolean r){double c=Math.cos(Math.toRadians(yaw)),s=Math.sin(Math.toRadians(yaw));return new net.minecraft.world.phys.Vec3(c*v.x-s*v.z,v.y,s*v.x+c*v.z);}public static net.minecraft.world.phys.Vec3 pointToWorld(Object ship,net.minecraft.world.phys.Vec3 p,boolean r){return directionToWorld(ship,p,r).add(origin);}public static net.minecraft.world.phys.AABB localBounds(Object ship){return new net.minecraft.world.phys.AABB();}public static boolean isShipyardBlock(Object l,Object p){return false;}public static long shipId(Object s){return 1;}}''')
stub(P+'eo/OpticalTargetKind','public enum OpticalTargetKind {WORLD_POINT,SHIP,ENTITY,MUNITION}')
stub(P+'eo/OpticalTargetRef','public record OpticalTargetRef(OpticalTargetKind kind){}')
stub(P+'eo/net/EoAction','public enum EoAction {BEGIN,EXIT,ENTER,AIM,AIM_WORLD,TRACK,UNTRACK,FIRE,ACQUIRE_WEAPON,CONFIG}')
stub(P+'eo/net/EoNetwork','public class EoNetwork {public static final java.util.List<Object> sent=new java.util.ArrayList<>();public static void send(Object p){sent.add(p);}}')
stub(P+'eo/net/EoIntentPacket','''public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3 point){public static final int BEGIN_SUBVIEW=1,AIM_SLEWING=1;public EoIntentPacket(net.minecraft.core.BlockPos p,java.util.UUID s,long q,EoAction a,float y,float pi,float z,int m,int c,int g,java.util.UUID src){this(p,s,q,a,y,pi,z,m,c,g,src,null);}}''')
stub(P+'eo/net/EoStatePacket','''public class EoStatePacket {public net.minecraft.core.BlockPos pos;public java.util.UUID session,selectedSource;public long ackSeq,tick;public int seekerMode,laserCode=1688,group;public String trackState="SEARCHING",weaponState="",reason="";public net.minecraft.world.phys.Vec3 aim;public com.yourname.radaraddon.eo.OpticalTargetRef target;public EoStatePacket(net.minecraft.core.BlockPos p,java.util.UUID s,long seq,long tick){pos=p;session=s;ackSeq=seq;this.tick=tick;}}''')
stub(P+'eo/net/EoFlightPacket','public record EoFlightPacket(java.util.UUID missile,int mode){}')
stub(P+'eo/net/EoTvIntentPacket','public record EoTvIntentPacket(java.util.UUID missile,java.util.UUID session,long sequence,boolean begin,boolean clear,net.minecraft.world.phys.Vec3 direction){}')
stub(P+'client/eo/EoTgpHud','''public class EoTgpHud {public static final int SYM=1,SYM_DIM=2,CAUTION=3;public static void text(Object...o){}public static void centered(Object...o){}public static void tileH(Object...o){}public static void tileV(Object...o){}public static void hLine(Object...o){}public static void vLine(Object...o){}public static void dashedRect(Object...o){}public static void box(Object...o){}public static void cautionBadge(Object...o){}public static void invertText(Object...o){}public static void brackets(Object...o){}public static String key(net.minecraft.client.KeyMapping k){return "K"+k.getKey().getValue();}}''')
stub(P+'client/eo/FlightPhotoFrame','public class FlightPhotoFrame {public static void draw(Object...o){}}')
stub(P+'testflight/craft/CraftStatePacket','public record CraftStatePacket(long token,int mode,double speed,double throttle){}')
stub(P+'testflight/craft/CraftInputPacket','public record CraftInputPacket(long token,int keys,int steps,float yaw,float pitch){}')
stub(P+'testflight/craft/CraftNetwork','public class CraftNetwork {public static final Channel CHANNEL=new Channel();public static class Channel{public final java.util.List<Object> sent=new java.util.ArrayList<>();public void sendToServer(Object o){sent.add(o);}}}')
stub(P+'testflight/craft/CraftFrame','public record CraftFrame(boolean live,boolean manual,double throttle,double yaw,double pitch,double roll){}')
stub(P+'testflight/craft/client/CraftKeys','public class CraftKeys {public static final net.minecraft.client.KeyMapping LEVEL=k(72),MODE=k(82),UP=k(266),DOWN=k(267),PITCH_UP=k(265),PITCH_DOWN=k(264),LEFT=k(263),RIGHT=k(262);static net.minecraft.client.KeyMapping k(int i){return com.yourname.radaraddon.client.KeyBindings.key(i);}}')

ACTUAL = [P+'client/eo/'+n+'.java' for n in ('RackSeekerTile','RackSeekerMath','EoClientSession','EoMouseInput','EoInputBuffer','EoKeyLatch','EoKeys','EoCameraMath','EoAngles','EoTgpText')]
ACTUAL += [P+'testflight/craft/'+n+'.java' for n in ('CraftAim','CraftMix')]
ACTUAL += [P+'testflight/craft/client/'+n+'.java' for n in ('CraftClient','FlightPhotoView','FlightPhotoMotion')]

SUPPORT = r'''import java.util.*;
import java.lang.reflect.*;
import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;import net.minecraftforge.client.event.*;
import com.yourname.radaraddon.client.*;import com.yourname.radaraddon.client.eo.*;import com.yourname.radaraddon.client.hmd.*;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.eo.net.*;import com.yourname.radaraddon.testflight.craft.*;import com.yourname.radaraddon.testflight.craft.client.*;
class Env {
 static final Minecraft mc=Minecraft.MC;static final BlockPos RACK=new BlockPos(10,3,9);static long tick=1;static int checks,failures;
 static void ok(boolean b,String m){checks++;if(!b){failures++;System.out.println("FAIL "+m);}}
 static void near(double a,double b,double e,String m){ok(Double.isFinite(a)&&Math.abs(a-b)<=e,m+" got="+a+" expected="+b);}
 static Object field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f.get(null);}
 static void setField(Class<?> c,String n,Object v)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);f.set(null,v);}
 static void init()throws Exception{
  mc.level=null;RackSeekerTile.onClientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));EoClientSession.resetLocal();
  EoNetwork.sent.clear();org.lwjgl.glfw.GLFW.DOWN.clear();EoKeyLatch.clear();mc.screen=null;mc.connection=new Object();mc.windowActive=true;mc.options.hideGui=false;
  mc.level=new net.minecraft.client.multiplayer.ClientLevel();mc.player=new net.minecraft.client.player.LocalPlayer();
  LaserPodClientController.active=MissileChaseCamController.active=CameraOwnership.blocked=MissileChaseFeedCapture.capturing=false;
  HeadTrackRenderer.activeFcrPos=null;HeadTrackRenderer.activeRadarPos=new BlockPos(1,2,3);HeadTrackRenderer.alt=HeadTrackRenderer.cursor=false;
  HudRadarScope.selected=new AirbornePylonSnap(RACK,"Test seeker",(byte)1,(byte)1,(byte)1,true);
  com.yourname.radaraddon.vs2.VsPhysics.yaw=0;ControlCraftCameraCompat.initial=new Vec3(0,0,1);
  CraftClient.receive(new CraftStatePacket(++tick,1,100,.6));
  RackSeekerTile.onClientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));
  while(KeyBindings.HUD_EO.consumeClick()){};while(EoKeys.TRACK.consumeClick()){};while(EoKeys.UNTRACK.consumeClick()){}
 }
 static void press(KeyMapping k){k.clicks++;org.lwjgl.glfw.GLFW.DOWN.add(k.getKey().getValue());EoKeyLatch.onKey(new InputEvent.Key(k.getKey().getValue(),1));}
 static void release(KeyMapping k){org.lwjgl.glfw.GLFW.DOWN.remove(k.getKey().getValue());}
 static void tapT(){press(KeyBindings.HUD_EO);ok(!FlightPhotoView.routeKey(),"short T press does not enter full pod");release(KeyBindings.HUD_EO);ok(!FlightPhotoView.routeKey(),"short T release does not enter full pod");}
 static void rackTick(){RackSeekerTile.onClientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));}
 static void craftTick(){CraftClient.tick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));}
 static void due()throws Exception{setField(RackSeekerTile.class,"lastAimMs",0L);}
 static EoStatePacket ack(long seq,String state,Vec3 target){var p=new EoStatePacket(EoClientSession.position(),EoClientSession.sessionId(),seq,++tick);p.trackState=state;p.aim=target;EoClientSession.receive(p);return p;}
 static long count(EoAction a){return EoNetwork.sent.stream().filter(x->x instanceof EoIntentPacket p&&p.action()==a).count();}
 static EoIntentPacket last(EoAction a){EoIntentPacket found=null;for(Object x:EoNetwork.sent)if(x instanceof EoIntentPacket p&&p.action()==a)found=p;return found;}
 static CraftAim aim()throws Exception{return (CraftAim)field(CraftClient.class,"aim");}
 static void shortTContract()throws Exception{
  init();tapT();ok(RackSeekerTile.controlling(),"T automatically gains the selected rack seeker session");
  ok(count(EoAction.BEGIN)==1&&last(EoAction.BEGIN).mode()==EoIntentPacket.BEGIN_SUBVIEW,"T begins exactly one subview");
  ok(count(EoAction.ENTER)==0&&!LaserPodClientController.isActive(),"T does not replace the main aircraft camera");
  double before=aim().yaw();EoMouseInput.capture(80,20);near(aim().yaw()-before,12,1e-9,"mouse still steers aircraft by the original sensitivity");
  GuiGraphics g=new GuiGraphics();RackSeekerTile.onRenderGui(new RenderGuiEvent.Post(g));
  ok(!g.scissors.isEmpty(),"rack video drawn");if(!g.scissors.isEmpty()){int[] r=g.scissors.get(0);ok((r[0]+r[2])/2==g.guiWidth()/2&&(r[1]+r[3])/2==g.guiHeight()/2,"video centered on the aircraft pointer");ok(r[2]-r[0]>112,"center video enlarged from old corner tile");}
 }
 static void finish(){System.out.println("Production EO flight behavior: "+checks+" checks, "+failures+" failed");if(failures>0)System.exit(1);}
}
'''
SHORT = 'public class ShortTContract {public static void main(String[] a)throws Exception{Env.shortTContract();Env.finish();}}'

FULL = r'''public class OverlayBehavior {
 public static void main(String[] a)throws Exception{
  Env.shortTContract();
  Env.ok(RackSeekerTile.flightFollowing(),"central flight-follow mode active");
  Env.ack(-1,"SEARCHING",new Vec3(100,500,800));Env.due();Env.rackTick();
  EoIntentPacket world=Env.last(EoAction.AIM_WORLD);Env.ok(world!=null,"free mode uses world-space aim packet");
  Env.near(world.yaw(),Env.aim().yaw(),1e-5,"wire yaw is the same aircraft aim");Env.near(world.pitch(),Env.aim().pitch(),1e-5,"wire pitch is the same aircraft aim");
  Env.ok(Env.count(EoAction.AIM)==0,"central mode never sends stale rack-local AIM");
  com.yourname.radaraddon.vs2.VsPhysics.yaw=37;Env.due();Env.rackTick();world=Env.last(EoAction.AIM_WORLD);
  Env.near(world.yaw(),Env.aim().yaw(),1e-5,"rendered carrier rotation does not alter wire world yaw");
  Env.near(MissileChaseFeedCapture.look.normalize().dot(Vec3.directionFromRotation(world.pitch(),world.yaw())),1,1e-5,"rack frame inverse matches world pointer within the gimbal gate");
  Env.ok(RackSeekerTile.ownsBinding(KeyBindings.HUD_CUE_LOCK),"F belongs to central seeker");
  Env.ok(RackSeekerTile.ownsBinding(KeyBindings.HUD_RADAR_MODE),"G belongs to central seeker");
  Env.ok(!RackSeekerTile.ownsBinding(KeyBindings.HEADTRACK_LOCK),"separate B headtrack binding remains free");
  long aims=Env.count(EoAction.AIM_WORLD);Env.press(EoKeys.TRACK);Env.rackTick();Env.release(EoKeys.TRACK);
  EoIntentPacket track=Env.last(EoAction.TRACK);Env.ok(track!=null,"F requests real TRACK action");
  long afterTrackAims=Env.count(EoAction.AIM_WORLD);EoMouseInput.capture(60,0);Env.due();Env.rackTick();
  Env.ok(Env.count(EoAction.AIM_WORLD)==afterTrackAims,"old SEARCHING ack cannot cause AIM after local TRACK");
  Env.ack(track.sequence(),"ACQUIRING",new Vec3(200,480,600));Env.due();Env.rackTick();Env.ok(Env.count(EoAction.AIM_WORLD)==afterTrackAims,"acquiring stays pinned without repeated manual AIM");
  Env.ack(EoClientSession.lastSentSequence(),"TRACKING",new Vec3(220,480,600));Env.due();Env.rackTick();Env.ok(Env.count(EoAction.AIM_WORLD)==afterTrackAims,"TRACKING does not get overridden by pilot mouse");
  RackSeekerTile.fire();Env.ok(Env.count(EoAction.FIRE)==1,"fire routes through owned EO session");
  Env.press(EoKeys.UNTRACK);Env.release(EoKeys.UNTRACK);Env.rackTick();
  EoIntentPacket untrack=Env.last(EoAction.UNTRACK);Env.ok(untrack!=null,"sub-tick G release reaches UNTRACK through latch");
  Env.due();Env.rackTick();Env.ok(Env.count(EoAction.AIM_WORLD)>afterTrackAims,"old TRACKING ack does not re-pin after local G");
  java.util.UUID old=EoClientSession.sessionId();EoClientSession.beginSubview(Env.RACK);java.util.UUID replacement=EoClientSession.sessionId();long exits=Env.count(EoAction.EXIT);
  RackSeekerTile.stopFlightFollow();Env.ok(replacement.equals(EoClientSession.sessionId())&&Env.count(EoAction.EXIT)==exits,"stopping old tile cannot close a new nonce at the same block");
  Env.ok(!old.equals(replacement),"replacement has distinct nonce");
  Env.init();Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,800));Env.tapT();Env.ok(!RackSeekerTile.flightFollowing()&&!RackSeekerTile.controlling()&&!EoClientSession.ready(),"second T exits central session and releases its ownership");
  Env.init();Env.tapT();RackSeekerTile.toggleControl();Env.ok(!RackSeekerTile.flightFollowing()&&!RackSeekerTile.controlling(),"I from central exits without entering mouse-stealing state");
  double y=Env.aim().yaw();EoMouseInput.capture(20,0);Env.near(Env.aim().yaw()-y,3,1e-9,"flight controls remain after I exits central");
  Env.init();RackSeekerTile.toggleControl();double before=Env.aim().yaw();EoMouseInput.capture(20,0);Env.near(Env.aim().yaw(),before,0,"standalone I retains original manual seeker control");
  Env.init();Env.tapT();Env.mc.windowActive=false;Env.craftTick();Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"loss of focus clears central ownership");
  Env.init();Env.tapT();Env.mc.player.vehicle=null;Env.craftTick();Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"dismount closes central session");
  Env.init();Env.tapT();Env.mc.level=new net.minecraft.client.multiplayer.ClientLevel();Env.craftTick();Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"world identity change clears same-coordinate rack session");
  Env.init();Env.tapT();Env.mc.player.alive=false;Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"death closes central session");
  Env.init();Env.tapT();HudRadarScope.selected=new AirbornePylonSnap(Env.RACK,"empty",(byte)1,(byte)0,(byte)1,false);Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"empty selected rack ends central session");
  Env.init();Env.tapT();RackSeekerTile.onServerExit(Env.RACK);Env.rackTick();Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"server exit remains closed without automatic reopen");
  Env.init();Env.tapT();long sends=EoNetwork.sent.size();MissileChaseFeedCapture.capturing=true;
  Env.ok(RackSeekerTile.flightFollowing(),"nested capture does not mutate selected follow mode");
  MissileChaseFeedCapture.capturing=false;Env.ok(EoNetwork.sent.size()==sends,"render-state getter sends no packets");
  Env.init();Env.tapT();CraftClient.receive(new CraftStatePacket(999,1,100,.6));Env.ok(!RackSeekerTile.flightFollowing()&&!EoClientSession.ready(),"new flight control token clears old central session");
  // Use the same key dispatcher, but move its monotonic press time instead of sleeping.
  Env.init();Env.tapT();Env.press(KeyBindings.HUD_EO);FlightPhotoView.routeKey();Object motion=Env.field(FlightPhotoView.class,"motion");Field held=motion.getClass().getDeclaredField("pressed");held.setAccessible(true);held.setLong(motion,System.nanoTime()-1600000000L);
  Env.ok(FlightPhotoView.routeKey(),"long T still requests original full pod route");Env.ok(!RackSeekerTile.flightFollowing(),"long T releases central ownership before full pod");Env.release(KeyBindings.HUD_EO);
  Env.init();HudRadarScope.selected=null;Env.rackTick();Env.tapT();Env.ok(!RackSeekerTile.controlling(),"no optical rack does not forge a session");
  Field selected=motion.getClass().getDeclaredField("selected");selected.setAccessible(true);Env.ok(selected.getBoolean(motion),"no-rack short T preserves wing-side observation fallback");
  Env.finish();
 }
}'''

STATE = r'''package com.yourname.radaraddon.client.eo;
public class FollowStateChecks {
 static int n;static void ok(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 public static void main(String[] a){
  RackFlightFollowState state=new RackFlightFollowState();
  ok(!state.holdsAim("SEARCHING",-1),"search follows pointer");state.command(true,12);
  for(long ack=-1;ack<12;ack++){ok(state.holdsAim("SEARCHING",ack),"track pending pins despite old ack");ok(state.awaitingTrackAck(ack),"track ack barrier");}
  ok(state.holdsAim("ACQUIRING",12),"capture pins");ok(!state.awaitingTrackAck(12),"matching ack resolves barrier");
  ok(state.holdsAim("TRACKING",14),"lock pins");ok(state.holdsAim("MEMORY",15),"memory pins");
  state.command(false,16);for(long ack=12;ack<16;ack++)ok(!state.holdsAim("TRACKING",ack),"release overrides old lock");
  ok(!state.holdsAim("SEARCHING",16),"release ack remains free");ok(!state.holdsAim("LOST",17),"lost restores follow");
  state.command(true,18);state.reset();ok(!state.holdsAim("SEARCHING",-1),"reset clears pending");
  for(int w=0;w<=2200;w+=17)for(int h=0;h<=1400;h+=13){int s=RackFlightFollowState.size(w,h);ok(s>=0&&s<=Math.min(w,h),"fits screen "+w+"x"+h);ok((s&1)==0,"even size exact center");}
  for(int[] wh:new int[][]{{960,540},{480,270},{854,480},{1920,1080}}){int size=RackFlightFollowState.size(wh[0],wh[1]);ok(size>Math.min(112,wh[1]/3),"larger than corner at normal GUI sizes");}
  double[] f={0,0,1},r={-1,0,0},u={0,1,0};
  for(int yaw=-55;yaw<=55;yaw+=11)for(int pitch=-44;pitch<=44;pitch+=11){double[] d=RackSeekerMath.direction(f,r,u,yaw,pitch);float[] back=RackSeekerMath.angles(f,r,u,d);ok(Math.abs(back[0]-yaw)<1e-4&&Math.abs(back[1]-pitch)<1e-4,"rack direction round trip");}
  System.out.println("Production flight follow state/layout/math: "+n+" checks passed");
 }
}'''

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--negative',action='store_true');parser.add_argument('--baseline-ref');parser.add_argument('--keep',type=Path)
    args=parser.parse_args()
    if args.negative and not args.baseline_ref: parser.error('--negative requires --baseline-ref')
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac')
    if not javac and os.environ.get('JAVA_HOME'):
        candidate=Path(os.environ['JAVA_HOME'])/'bin'/('javac.exe' if os.name=='nt' else 'javac')
        if candidate.is_file():javac=str(candidate)
    if not javac:raise SystemExit('JDK required: set RADAR_JAVAC or JAVA_HOME')
    java=str(Path(javac).with_name('java.exe' if os.name=='nt' else 'java'))
    outlog=[]
    with tempfile.TemporaryDirectory(prefix='eo-flight-behavior-') as temp:
        work=Path(temp);files=[]
        for path,body in S.items():
            p=work/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');files.append(str(p))
        paths=ACTUAL.copy()
        if not args.negative:paths.append(P+'client/eo/RackFlightFollowState.java')
        for path in paths:
            if args.negative:
                body=subprocess.check_output(['git','show',args.baseline_ref+':src/main/java/'+path],cwd=ROOT,text=True)
                p=work/'production'/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8')
            else:p=JAVA/path
            files.append(str(p))
        (work/'Env.java').write_text(SUPPORT,encoding='utf-8');files.append(str(work/'Env.java'))
        name='ShortTContract' if args.negative else 'OverlayBehavior'
        (work/(name+'.java')).write_text(SUPPORT.split('class Env {')[0]+(SHORT if args.negative else FULL),encoding='utf-8');files.append(str(work/(name+'.java')))
        if not args.negative:(work/'FollowStateChecks.java').write_text(STATE,encoding='utf-8');files.append(str(work/'FollowStateChecks.java'))
        compile=subprocess.run([javac,'--release','17','-encoding','UTF-8','-d',str(work/'out'),*files],capture_output=True,text=True)
        print(compile.stdout+compile.stderr,end='');outlog.append(compile.stdout+compile.stderr)
        if compile.returncode:raise SystemExit(compile.returncode)
        print('Compiled actual EO/flight Java classes with --release 17 (external environment fixtures).')
        tests=[name] if args.negative else ['com.yourname.radaraddon.client.eo.FollowStateChecks',name]
        failed=False
        for test in tests:
            run=subprocess.run([java,'-cp',str(work/'out'),test],capture_output=True,text=True,timeout=30)
            print(run.stdout+run.stderr,end='');outlog.append(run.stdout+run.stderr)
            if args.negative:
                if run.returncode==0:raise SystemExit('Old production code unexpectedly satisfied the new short-T contract')
                print('EXPECTED OLD-CODE FAILURE: old classes compiled and ran; the new behavioral contract failed.')
            elif run.returncode:failed=True
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True);(args.keep/'output.log').write_text('\n'.join(outlog),encoding='utf-8')
        if failed:raise SystemExit(1)

if __name__=='__main__':main()
