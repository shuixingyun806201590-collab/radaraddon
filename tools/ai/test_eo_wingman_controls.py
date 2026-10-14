"""Execute panel session ownership/queued user intent without a running Minecraft client."""
from pathlib import Path
import shutil, subprocess, tempfile

ROOT=Path(__file__).resolve().parents[2]
def main():
    sources={
      'net/minecraft/client/KeyMapping.java':'''package net.minecraft.client;public class KeyMapping{public int code;public boolean mouse;public KeyMapping(int code){this.code=code;}public boolean matches(int key,int scan){return !mouse&&key==code;}public boolean matchesMouse(int button){return mouse&&button==code;}}''',
      'com/yourname/radaraddon/client/KeyBindings.java':'package com.yourname.radaraddon.client;public class KeyBindings{public static final net.minecraft.client.KeyMapping HUD_EO=new net.minecraft.client.KeyMapping(84);}',
      'com/yourname/radaraddon/client/eo/EoKeys.java':'''package com.yourname.radaraddon.client.eo;import net.minecraft.client.KeyMapping;public class EoKeys{public static final KeyMapping TRACK=new KeyMapping(70),UNTRACK=new KeyMapping(71),LASER=new KeyMapping(76),CHANNEL=new KeyMapping(78);}''',
      'com/yourname/radaraddon/network/DroneStationActionPacket.java':'''package com.yourname.radaraddon.network;import net.minecraft.core.BlockPos;public record DroneStationActionPacket(BlockPos pos,Action action){public enum Action{OPEN_EO}}''',
      'com/yourname/radaraddon/network/RadarAddonNetwork.java':'''package com.yourname.radaraddon.network;public class RadarAddonNetwork{public static int calls;public static DroneStationActionPacket last;public static void sendToServer(DroneStationActionPacket p){calls++;last=p;}}''',
      'net/minecraft/core/BlockPos.java':'package net.minecraft.core;public record BlockPos(int x,int y,int z){public BlockPos immutable(){return this;}}',
      'net/minecraft/world/phys/Vec3.java':'package net.minecraft.world.phys;public record Vec3(double x,double y,double z){public double lengthSqr(){return x*x+y*y+z*z;}public Vec3 add(Vec3 b){return new Vec3(x+b.x,y+b.y,z+b.z);}public Vec3 scale(double t){return new Vec3(x*t,y*t,z*t);}}',
      'net/minecraft/network/chat/Component.java':'package net.minecraft.network.chat;public record Component(String text){public static Component literal(String s){return new Component(s);}}',
      'net/minecraft/client/Minecraft.java':'''package net.minecraft.client;import net.minecraft.network.chat.Component;
public class Minecraft{public static final Minecraft INSTANCE=new Minecraft();public Player player=new Player();public static Minecraft getInstance(){return INSTANCE;}
public static class Player{public Object containerMenu;public void displayClientMessage(Component c,boolean action){}}}''',
      'com/yourname/radaraddon/wingman/DroneStationMenu.java':'''package com.yourname.radaraddon.wingman;import net.minecraft.core.BlockPos;
public class DroneStationMenu{public int selected,profileOrd;public BlockPos getBlockPos(){return new BlockPos(3,4,5);}}''',
      'com/yourname/radaraddon/wingman/WingmanPodProfile.java':'''package com.yourname.radaraddon.wingman;public class WingmanPodProfile{public static WingmanPodProfile byOrdinal(int i){return new WingmanPodProfile();}public boolean weaponsAllowed(){return true;}}''',
      'com/yourname/radaraddon/LaserPodRackScan.java':'package com.yourname.radaraddon;public class LaserPodRackScan{public static final int FCR_MAX_SLOTS=64;}',
      'com/yourname/radaraddon/client/EoWeapons.java':'''package com.yourname.radaraddon.client;import net.minecraft.core.BlockPos;public class EoWeapons{public static int selected=-1;public static void sendSelect(BlockPos p,int s,int n){selected=s;}}''',
      'com/yourname/radaraddon/client/LaserPodFlirEffects.java':'package com.yourname.radaraddon.client;public class LaserPodFlirEffects{public static void onFlirChanged(boolean b){}}',
      'com/yourname/radaraddon/client/ShaderPipelineCompat.java':'package com.yourname.radaraddon.client;public class ShaderPipelineCompat{public static boolean packInUse(){return false;}}',
      'com/yourname/radaraddon/client/eo/EoClientSession.java':'''package com.yourname.radaraddon.client.eo;
import java.util.*;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.eo.net.EoAction;
public class EoClientSession{
 public static UUID id;public static boolean confirmed;public static int begins,ends;public static List<EoAction> actions=new ArrayList<>();public static State state;
 public static class State{public BlockPos pos=new BlockPos(3,4,5);public boolean laser;public int channel;}
 public static long lastSentSequence(){return actions.size()-1;}public static UUID sessionId(){return id;}public static boolean ready(){return confirmed;}public static State state(){return state;}
 public static void begin(BlockPos p){begins++;id=UUID.randomUUID();confirmed=false;state=null;}public static void end(){ends++;id=null;confirmed=false;state=null;}
 public static void sendAim(float y,float p,float z){actions.add(EoAction.AIM);}public static void action(EoAction a){actions.add(a);}}
''',
      'com/yourname/radaraddon/client/display/WingmanEoFeedCapture.java':'''package com.yourname.radaraddon.client.display;import net.minecraft.world.phys.Vec3;
public class WingmanEoFeedCapture{public static long trackSequence=-100;public static void markTrackRequest(long sequence){trackSequence=sequence;}public static boolean stab;public static void armFollowLock(){}public static void clearStab(){stab=false;}public static void holdLookAsGimbal(){}
 public static float nudgeSlewSens(double d){return 1;}public static float gimbalYaw(){return 10;}public static float gimbalPitch(){return 30;}public static float zoomMul(){return .2f;}
 public static boolean hasStab(){return stab;}public static Vec3 tip(){return new Vec3(1,2,3);}public static Vec3 lookDir(){return new Vec3(1,0,0);}public static void setStab(Vec3 p){stab=true;}}
''',
      'org/lwjgl/glfw/GLFW.java':'''package org.lwjgl.glfw;public class GLFW{public static final int GLFW_KEY_F=70,GLFW_KEY_G=71,GLFW_KEY_L=76,GLFW_KEY_N=78,GLFW_KEY_T=84,GLFW_KEY_1=49,GLFW_KEY_6=54;}''',
      'PanelProbe.java':'''import java.util.*;import com.yourname.radaraddon.client.display.*;import com.yourname.radaraddon.client.eo.*;import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.wingman.*;import net.minecraft.client.Minecraft;import net.minecraft.core.BlockPos;
public class PanelProbe{
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 public static void main(String[]args){
  var menu=new DroneStationMenu();Minecraft.getInstance().player.containerMenu=menu;var pos=menu.getBlockPos();
  for(int i=0;i<100;i++)DroneStationTgpKeys.tickAim(pos);
  ok(EoClientSession.begins==0&&EoClientSession.actions.isEmpty(),"passive monitor cannot claim device");
  DroneStationTgpKeys.keyPressed(menu,70,0,0,0,200,100,null);
  ok(EoClientSession.begins==1,"explicit F opens exactly one session");ok(EoClientSession.actions.isEmpty(),"queued until server handshake");
  for(int i=0;i<5;i++)DroneStationTgpKeys.tickAim(pos);
  ok(EoClientSession.begins==1&&EoClientSession.actions.isEmpty(),"ticks never re-BEGIN");
  EoClientSession.confirmed=true;EoClientSession.state=new EoClientSession.State();
  DroneStationTgpKeys.tickAim(pos);DroneStationTgpKeys.tickAim(pos);
  ok(EoClientSession.actions.equals(List.of(EoAction.AIM,EoAction.TRACK)),"aligned aim then queued track only once");
  ok(WingmanEoFeedCapture.trackSequence==1,"queued track sequence supplied only when sent");
  DroneStationTgpKeys.keyPressed(menu,76,0,0,0,200,100,null);
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.LASER,"laser uses sequenced intent");
  ok(!DroneStationTgpKeys.lasing(),"laser request is not yet confirmed laser");
  EoClientSession.state.laser=true;ok(DroneStationTgpKeys.lasing(),"laser status comes from server");
  DroneStationTgpKeys.fire(menu,3);ok(com.yourname.radaraddon.client.EoWeapons.selected==3,"explicit weapon selection precedes fire");
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.FIRE,"weapon fire shares session");
  int actions=EoClientSession.actions.size();DroneStationTgpKeys.onClosed(pos);
  ok(EoClientSession.ends==1,"close releases manual control");ok(EoClientSession.actions.size()==actions,"close does not disable automatic illumination");
  DroneStationTgpKeys.control(menu);EoClientSession.confirmed=true;int ends=EoClientSession.ends;
  EoClientSession.begin(new BlockPos(9,9,9));UUID replacement=EoClientSession.sessionId();
  DroneStationTgpKeys.onClosed(pos);ok(EoClientSession.ends==ends&&replacement.equals(EoClientSession.sessionId()),"old panel cannot close a replacement main camera session");
  DroneStationTgpKeys.control(menu);EoClientSession.confirmed=true;menu.selected=1;DroneStationTgpKeys.tickAim(pos);
  ok(EoClientSession.ends==ends+1,"changing selected aircraft releases old control");
  int begins=EoClientSession.begins;DroneStationTgpKeys.tickAim(pos);ok(EoClientSession.begins==begins,"selection change does not claim new aircraft");
  DroneStationTgpKeys.control(menu);for(int i=0;i<61;i++)DroneStationTgpKeys.tickAim(pos);
  ok(!EoClientSession.ready(),"denied handshake cannot generate controls");
  EoKeys.TRACK.code=82;begins=EoClientSession.begins;
  ok(!DroneStationTgpKeys.keyPressed(menu,70,0,0,0,200,100,null),"old F no longer controls after rebind");
  ok(EoClientSession.begins==begins,"obsolete key cannot claim panel");
  ok(DroneStationTgpKeys.keyPressed(menu,82,0,0,0,200,100,null),"rebound track key accepted");
  EoClientSession.confirmed=true;DroneStationTgpKeys.tickAim(pos);DroneStationTgpKeys.tickAim(pos);
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.TRACK,"rebound action reaches shared session");
  EoKeys.LASER.code=2;EoKeys.LASER.mouse=true;
  ok(DroneStationTgpKeys.mousePressed(menu,2),"mouse rebound laser accepted");
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.LASER,"mouse bound laser uses same intent");
  EoKeys.CHANNEL.code=90;ok(DroneStationTgpKeys.keyPressed(menu,90,0,0,0,200,100,null),"channel remap");
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.CHANNEL,"channel intent");
  EoKeys.UNTRACK.code=88;ok(DroneStationTgpKeys.keyPressed(menu,88,0,0,0,200,100,null),"untrack remap");
  ok(EoClientSession.actions.get(EoClientSession.actions.size()-1)==EoAction.UNTRACK,"untrack intent");
  DroneStationTgpKeys.onClosed(pos);begins=EoClientSession.begins;
  ok(DroneStationTgpKeys.keyPressed(menu,84,0,0,0,200,100,null),"T opens complete EO");
  ok(com.yourname.radaraddon.network.RadarAddonNetwork.last.action()==com.yourname.radaraddon.network.DroneStationActionPacket.Action.OPEN_EO,"existing server entry route");
  ok(EoClientSession.begins==begins&&!WingmanEoFeedCapture.stab,"T creates neither panel session nor synthetic stabilization target");
  com.yourname.radaraddon.client.KeyBindings.HUD_EO.code=85;
  ok(!DroneStationTgpKeys.keyPressed(menu,84,0,0,0,200,100,null),"old T released after rebind");
  ok(DroneStationTgpKeys.keyPressed(menu,85,0,0,0,200,100,null),"EO entry rebind accepted");
  System.out.println("EO wingman panel assertions: "+n);
 }}'''
    }
    java=Path(r'C:/Program Files/BellSoft/LibericaJDK-17/bin')
    javac=shutil.which('javac') or str(java/'javac.exe');run=shutil.which('java') or str(java/'java.exe')
    with tempfile.TemporaryDirectory(prefix='eo-panel-') as d:
        work=Path(d);files=[]
        for name,source in sources.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');files.append(str(p))
        base=ROOT/'src/main/java/com/yourname/radaraddon'
        files.extend(str(base/name) for name in ['client/display/DroneStationTgpKeys.java','eo/net/EoAction.java','eo/OpticalChannel.java'])
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'out'),*files],check=True)
        subprocess.run([run,'-cp',str(work/'out'),'PanelProbe'],check=True)

if __name__=='__main__':main()
