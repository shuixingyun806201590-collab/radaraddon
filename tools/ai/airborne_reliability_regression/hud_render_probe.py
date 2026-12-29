#!/usr/bin/env python3
"""Execute actual HMD/scope render methods with recorded external drawing boundaries.

The real render, filtering, display text, layout/hit creation and numerical helper
bodies are extracted without replacing their decisions. Minecraft/world/font/GL
services and unrelated HUD components are explicit fixtures. Entry counters added
to selected actual methods count logical work, not GPU time or game FPS.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import tempfile

from track_probe import compile_probe, run
from contact_adapter_probe import java_block, STUBS as CONTACT_STUBS

ROOT = Path(__file__).resolve().parents[3]
PKG = 'com/yourname/radaraddon/'
HMD = PKG+'client/hmd/'


def method_bodies(source, names):
    found = []
    pattern = r'(?m)^    (?:(?:public|private|protected)\s+)?static\s+[^;{\n]+?\s+(\w+)\s*\('
    for match in re.finditer(pattern, source):
        if match.group(1) in names:
            found.append((match.group(1), java_block(source, source[match.start():source.index('{', match.end())])))
    return found


HEADER = '''package com.yourname.radaraddon.client.hmd;
import java.util.*;import net.minecraft.client.*;import net.minecraft.client.gui.*;
import net.minecraft.core.*;import net.minecraft.util.*;import net.minecraft.world.phys.*;
import net.minecraft.world.level.*;import net.minecraft.network.chat.*;
import org.jetbrains.annotations.Nullable;
import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.client.display.*;
import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.combat.CombatRangeConfig;import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
'''

STUBS = {
 'probe/Clock.java': 'package probe;public class Clock {public static long millis(){return 1760000000000L;}}',
 'probe/Record.java': r'''package probe;
import java.util.*;
public class Record {
 public static final List<Map<String,Object>> calls=new ArrayList<>();
 public static final Map<String,Integer> counts=new TreeMap<>();
 public static String layer="";
 public static final Map<String,List<Integer>> boxes=new TreeMap<>();
 public static final List<Object> commands=new ArrayList<>();
 public static void clear(){calls.clear();counts.clear();boxes.clear();commands.clear();layer="";}
 public static void count(String k){counts.merge(k,1,Integer::sum);}
 public static void draw(String type,String text,int x,int y,int a,int b){
  Map<String,Object> m=new LinkedHashMap<>();m.put("type",type);m.put("text",text);m.put("x",x);m.put("y",y);m.put("a",a);m.put("b",b);m.put("layer",layer);calls.add(m);count(type);
 }
 public static String json(Object v){
  if(v==null)return "null";if(v instanceof String s)return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r")+"\"";
  if(v instanceof Map<?,?> m){List<String> a=new ArrayList<>();for(var e:m.entrySet())a.add(json(e.getKey().toString())+":"+json(e.getValue()));return "{"+String.join(",",a)+"}";}
  if(v instanceof Iterable<?> a){List<String> s=new ArrayList<>();for(Object e:a)s.add(json(e));return "["+String.join(",",s)+"]";}
  return String.valueOf(v);
 }
}''',
 'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}
 public double distanceTo(Vec3 v){return subtract(v).length();}public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}
 public Vec3 normalize(){double n=length();return n<1e-12?ZERO:scale(1/n);}public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
}''',
 'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable(){return this;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public long asLong(){return x+1000L*y+1000000L*z;}public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)v.x,(int)v.y,(int)v.z);}}''',
 'net/minecraft/util/Mth.java': '''package net.minecraft.util;public class Mth {
 public static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));}public static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}public static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
 public static int floor(double x){return (int)Math.floor(x);}public static float lerp(float u,float a,float b){return a+u*(b-a);}public static float wrapDegrees(float a){return (float)(((a+180)%360+360)%360-180);}
}''',
 'net/minecraft/client/Window.java': '''package net.minecraft.client;public class Window {public int width=960,height=540;public int getGuiScaledWidth(){return width;}public int getGuiScaledHeight(){return height;}}''',
 'net/minecraft/client/player/LocalPlayer.java': '''package net.minecraft.client.player;import net.minecraft.world.phys.Vec3;public class LocalPlayer {public float getYRot(){return -90;}public Vec3 position(){return Vec3.ZERO;}public Vec3 getDeltaMovement(){probe.Record.count("player_velocity");return new Vec3(.2,0,0);}public float getXRot(){return 0;}}''',
 'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;public class Level {public long getGameTime(){return 1000;}}''',
 'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;public class Minecraft {
 private static final Minecraft INSTANCE=new Minecraft();public net.minecraft.client.player.LocalPlayer player=new net.minecraft.client.player.LocalPlayer();public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();public net.minecraft.client.gui.Font font=new net.minecraft.client.gui.Font();private final Window w=new Window();public Window getWindow(){return w;}public static Minecraft getInstance(){return INSTANCE;}
}''',
 'net/minecraft/client/gui/Font.java': '''package net.minecraft.client.gui;import java.util.*;import net.minecraft.network.chat.Component;
public class Font {public int lineHeight=9;public int width(String s){int n=0;for(int c:s.codePoints().toArray())n+=c<128?6:9;return n;}public String plainSubstrByWidth(String s,int w){StringBuilder b=new StringBuilder();int n=0;for(int c:s.codePoints().toArray()){n+=c<128?6:9;if(n>w)break;b.appendCodePoint(c);}return b.toString();}public List<Component> split(Component c,int w){return List.of(c);}}
''',
 'net/minecraft/client/gui/GuiGraphics.java': '''package net.minecraft.client.gui;public class GuiGraphics {
 public void drawManaged(Runnable batch){batch.run();}
 public final Pose pose=new Pose();public Pose pose(){return pose;}public static class Pose {public void pushPose(){}public void popPose(){}public void translate(double x,double y,double z){}public void scale(float x,float y,float z){}}
 public void fill(int x,int y,int a,int b,int c){probe.Record.draw("fill","",x,y,a,b);}public void flush(){probe.Record.count("flush");}
 public void renderTooltip(Font f,java.util.List<?> s,int x,int y){probe.Record.draw("tooltip",s.toString(),x,y,0,0);}
}''',
 'net/minecraft/network/chat/Component.java': '''package net.minecraft.network.chat;public record Component(String text){public static Component literal(String s){return new Component(s);}public String getString(){return text;}public String toString(){return text;}}''',
 'net/minecraft/client/resources/language/I18n.java': '''package net.minecraft.client.resources.language;import java.util.*;public class I18n {public static Map<String,String> values=new HashMap<>();public static String get(String key,Object...args){return String.format(java.util.Locale.ROOT,values.getOrDefault(key,key),args);}public static boolean exists(String key){return values.containsKey(key);}}''',
 PKG+'client/ControlCraftCameraCompat.java': '''package com.yourname.radaraddon.client;import net.minecraft.client.Minecraft;import net.minecraft.world.phys.Vec3;public class ControlCraftCameraCompat {public static Vec3 eyePos(Minecraft m){return Vec3.ZERO;}public static Vec3 lookVec(Minecraft m){return new Vec3(1,0,0);}}''',
 PKG+'client/CrewBusClient.java': '''package com.yourname.radaraddon.client;import net.minecraft.core.BlockPos;public class CrewBusClient {public static long wsoCue;public static BlockPos radarPos,fcrPos;public static boolean cueBoosted(){return false;}public static boolean fresh(){return false;}}''',
 PKG+'client/HeadTrackRenderer.java': '''package com.yourname.radaraddon.client;import net.minecraft.core.BlockPos;public class HeadTrackRenderer {public static BlockPos activeFcrPos;public static int rejLevel;public static String rejLabel(){return "NORM";}}''',
 PKG+'client/KeyBindings.java': '''package com.yourname.radaraddon.client;import net.minecraft.network.chat.Component;public class KeyBindings {public static class Key {private final String s;Key(String x){s=x;}public Component getTranslatedKeyMessage(){return Component.literal(s);}}public static Key HUD_CUE_LOCK=new Key("F"),HUD_EO=new Key("T"),HUD_STORE_PREV=new Key(","),HUD_STORE_NEXT=new Key(".");}''',
 PKG+'client/screen/HudScaleScreen.java': '''package com.yourname.radaraddon.client.screen;public class HudScaleScreen {public static boolean OPEN;public static boolean isOpen(net.minecraft.client.Minecraft m){return OPEN;}}''',
 PKG+'GuidanceMode.java': '''package com.yourname.radaraddon;public class GuidanceMode {public static GuidanceMode fromString(String s){return new GuidanceMode();}public String shortLabel(){return "PN";}}''',
 PKG+'vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;public class VS2ReflectionHelper {public static boolean isVS2Present(){return true;}public static Object getShipManagingPos(Level l,BlockPos p){probe.Record.count("ownship_lookup");return new Object();}public static Vec3 getShipVelocity(Object s){probe.Record.count("ship_velocity");return new Vec3(4,0,0);}public static Vec3 getShipForward(Object s){return new Vec3(1,0,0);}public static double getShipYawRadians(Object s){probe.Record.count("ship_heading");return -Math.PI/2;}}''',
 PKG+'block/entity/AirborneRadarBlockEntity.java': '''package com.yourname.radaraddon.block.entity;public class AirborneRadarBlockEntity {public enum AirborneMode{TWS,SCR,STT,HMS}public static final double HMS_RANGE=500;}''',
 PKG+'block/entity/AirborneMissileTrack.java': '''package com.yourname.radaraddon.block.entity;import net.minecraft.world.phys.Vec3;public record AirborneMissileTrack(Vec3 pos,Vec3 vel,double distance,boolean friendly,boolean guided,Vec3 aim,boolean seekerActive,long targetId){public boolean inertial(){return !seekerActive;}}''',
 PKG+'network/AirborneScanWire.java': '''package com.yourname.radaraddon.network;public class AirborneScanWire {public float volAzWorld=Float.NaN,volElWorld,volAzHalf=60,volElHalf=20,userAzWorld=Float.NaN,userElWorld,userAzHalf=60,userElHalf=20,queryEnvelopeMeters;public boolean interleaved,following,rfReady=true,eoAim;public long eoLockId;public int profileId=2;public static final AirborneScanWire EMPTY=new AirborneScanWire();}''',
 PKG+'network/AirbornePylonSnap.java': '''package com.yourname.radaraddon.network;public record AirbornePylonSnap(byte kind,boolean loaded,boolean aamFamily,int aamKind){}''',
 PKG+'sensor/ClutterSample.java': '''package com.yourname.radaraddon.sensor;public record ClutterSample(int az,int rng,int pwr){public static final int AZ_BINS=72,RNG_BINS=32;}''',
 PKG+'guidance/aam/AamSeekerLogic.java': '''package com.yourname.radaraddon.guidance.aam;public class AamSeekerLogic {public static final double NOTCH_CLOSING_MAX=1;}''',
 PKG+'guidance/aam/AamProfile.java': '''package com.yourname.radaraddon.guidance.aam;public class AamProfile {public static AamProfile of(int i){probe.Record.count("weapon_profile");return new AamProfile();}public double pitbullRange(){return 1500;}public double seekerRange(){return 7000;}}''',
 PKG+'debug/CombatPerfProbe.java': '''package com.yourname.radaraddon.debug;public class CombatPerfProbe {
 public static final int HMD_NS=0;public static long start(){return 0;}public static void end(int key,long start){}
}''',
 PKG+'testflight/craft/client/FlightPhotoView.java': '''package com.yourname.radaraddon.testflight.craft.client;
public class FlightPhotoView {public static float hmdOpacity(){return 1f;}}''',
 HMD+'HudRadarDashBatch.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.gui.GuiGraphics;
public class HudRadarDashBatch {
 public static void vertical(GuiGraphics g,int x,int y0,int y1,int color){HmdSymbology.dashedLine(g,x,y0,x,y1,color);}
 public static void horizontal(GuiGraphics g,int x0,int x1,int y,int color){HmdSymbology.dashedLine(g,x0,y,x1,y,color);}
}''',
 PKG+'fleet/FleetRackKinds.java': '''package com.yourname.radaraddon.fleet;public class FleetRackKinds {public static final byte MEDIUM_RADAR_A=83,MEDIUM_RADAR_D=87;public static boolean isFleet(byte b){return b==100;}public static double maxRange(byte b){return 25000;}public static byte base(byte b){return b;}}''',
 PKG+'vehicle/wheel/LandingGearClientIndex.java': '''package com.yourname.radaraddon.vehicle.wheel;public class LandingGearClientIndex {public static final int NONE=0,DOWN=1;}''',
 PKG+'vehicle/wheel/WheelBlockEntityBase.java': '''package com.yourname.radaraddon.vehicle.wheel;public class WheelBlockEntityBase {public static final int CAT_NONE=0,CAT_HOOKED=1,CAT_ALIGN=2;}''',
 PKG+'vehicle/arrest/TailhookBlockEntity.java': '''package com.yourname.radaraddon.vehicle.arrest;public class TailhookBlockEntity {public boolean lowered(){return false;}public boolean engaged(){return false;}}''',
 HMD+'HudGearClient.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity;public class HudGearClient {public static int state(BlockPos p){probe.Record.count("gear_query");return 0;}public static String label(int i){return "GEAR";}public static String brakeLabel(){return "BRK";}public static boolean brakeOn(){return false;}public static TailhookBlockEntity tailhookOf(BlockPos p){return null;}public static String tailhookLabel(TailhookBlockEntity h){return "HOOK";}public static int[] catapultState(BlockPos p){return new int[]{0,0};}public static String catapultLabel(int i){return "CAT";}}''',
 HMD+'HudWeaponClassSync.java': '''package com.yourname.radaraddon.client.hmd;public class HudWeaponClassSync {public static void tick(net.minecraft.core.BlockPos p){probe.Record.count("weapon_sync");}}''',
 HMD+'HudLayoutPrefs.java': '''package com.yourname.radaraddon.client.hmd;
public class HudLayoutPrefs {public enum Piece {CROSS,HMSGATE,LADDER,INFO,RADAR,WSOMAP,STORES,RWR,TDBOX,FOOTER}public static float cross(){return 1;}public static float ladder(){return 1;}public static float info(){return 1;}public static float rwr(){return 1;}public static float tdBox(){return 1;}public static float hmsGate(){return 1;}public static int colorOf(Piece p){return 0xff44ff66;}public static boolean placed(Piece p){return false;}public static int posX(Piece p){return 0;}public static int posY(Piece p){return 0;}public static float radar(){return 1;}public static int scopeW=220,scopeH=190;public static int radarWidth(){return scopeW;}public static int radarHeight(){return scopeH;}public static int radarX(){return -1;}public static int radarY(){return -1;}}
''',
 HMD+'HudLayoutEditor.java': '''package com.yourname.radaraddon.client.hmd;public class HudLayoutEditor {public static void clearBoxes(){}public static void record(HudLayoutPrefs.Piece p,int x,int y,int w,int h){probe.Record.count("layout_"+p);}public static void recordCenter(HudLayoutPrefs.Piece p,int x,int y,int r){probe.Record.count("layout_"+p);}public static void drawOverlay(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.gui.Font f,int x,int y){}}''',
 HMD+'HmdSymbology.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.gui.*;public class HmdSymbology {
 public static void fillMark(GuiGraphics g,int x,int y,int a,int b,int c){g.fill(x,y,a,b,c);}
 public static int PHOS=0xff44ff66,AMBER=0xffffaa22,DIM=0xff226633,WHITE=-1,MISSILE=0xffff3333,FRIEND=0xff4488ff,CUE=0xffffff33;
 public static void applyHudPalette(){}public static void restoreHudPalette(){}public static int pushPhos(int c){int o=PHOS;PHOS=c;return o;}public static int withAlpha(int c,float a){return (c&0xffffff)|((int)(255*Math.max(0,Math.min(1,a)))<<24);}public static float wrap180(float a){return (a%360+540)%360-180;}public static float wrap360(float a){return (a%360+360)%360;}
 public static void text(GuiGraphics g,Font f,String s,int x,int y,int c){probe.Record.draw("text",s,x,y,c,0);}public static void textCentered(GuiGraphics g,Font f,String s,int x,int y,int c){text(g,f,s,x-f.width(s)/2,y,c);}public static void textScaled(GuiGraphics g,Font f,String s,int x,int y,int c,float z){text(g,f,s,x,y,c);}
 public static void line(GuiGraphics g,int x,int y,int a,int b,int c){probe.Record.draw("line","",x,y,a,b);}public static void hLine(GuiGraphics g,int x,int a,int y,int c){line(g,x,y,a,y,c);}public static void vLine(GuiGraphics g,int x,int y,int b,int c){line(g,x,y,x,b,c);}public static void dashedLine(GuiGraphics g,int x,int y,int a,int b,int c){probe.Record.draw("dash","",x,y,a,b);}
 public static void drawBox(GuiGraphics g,int x,int y,int h,int c,boolean o){probe.Record.draw("box","",x,y,h,o?1:0);}public static void drawTdBox(GuiGraphics g,int x,int y,int h,int c,boolean locked,boolean friend){probe.Record.draw("tdbox",locked?"stable":"open",x,y,h,c);}public static void drawHudRing(GuiGraphics g,int x,int y,int r,int c){probe.Record.draw("hudring","",x,y,r,c);}
 public static void drawCaret(GuiGraphics g,int x,int y,int a,int b,int c){probe.Record.draw("caret","",x,y,a,b);}public static void drawTriangle(GuiGraphics g,int x,int y,int r,int c){probe.Record.draw("triangle","",x,y,r,c);}public static void drawArc(GuiGraphics g,int x,int y,int r,float start,float sweep,int c){probe.Record.draw("arc","",x,y,r,c);}public static void drawCircle(GuiGraphics g,int x,int y,int r,int c,int n){probe.Record.draw("circle","",x,y,r,n);}public static void lineRot(GuiGraphics g,int x,int y,float a,int x0,int y0,int x1,int y1,int c){probe.Record.draw("headingline","",x0,y0,x1,y1);}public static void drawLosCross(GuiGraphics g,int x,int y,int r,boolean w,boolean l,float a){probe.Record.draw("cross","",x,y,r,l?1:0);}
}''',
 HMD+'EoHeadAimClient.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.*;import net.minecraft.client.gui.*;import com.yourname.radaraddon.client.display.SensorFeedCache;public class EoHeadAimClient {public static boolean active(SensorFeedCache.AirborneFeed f){return f!=null&&f.scan!=null&&f.scan.eoAim;}public static void draw(GuiGraphics g,Font f,Minecraft m,SensorFeedCache.AirborneFeed s,int x,int y,int w,int h,float a){probe.Record.count("eo_draw");}}''',
 HMD+'AamWarmupClient.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;import com.yourname.radaraddon.client.display.SensorFeedCache;public class AamWarmupClient {public static void tickAndDraw(GuiGraphics g,Font f,Minecraft m,BlockPos p,SensorFeedCache.AirborneFeed s,float a,boolean show){probe.Record.count("warmup_tick");}public static boolean isWarm(){return false;}public static boolean isLocked(){return false;}}''',
 HMD+'ArmSeekerClient.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;import com.yourname.radaraddon.client.display.SensorFeedCache;public class ArmSeekerClient {public static void tickAndDraw(GuiGraphics g,Font f,Minecraft m,BlockPos p,SensorFeedCache.AirborneFeed s,float a,boolean show){probe.Record.count("arm_tick");}}''',
 HMD+'CcipHud.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;public class CcipHud {public static void draw(GuiGraphics g,Font f,Minecraft m,BlockPos p,int x,int y,int w,int h,float a){probe.Record.count("ccip");}}''',
 HMD+'HudFcrMapPanel.java': '''package com.yourname.radaraddon.client.hmd;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;public class HudFcrMapPanel {public static void render(GuiGraphics g,Font f,Minecraft m,BlockPos p,float a,boolean alt,boolean fcr,int x,int y){}public static HudFcrMapLayout lastLayout(){return null;}}''',
 HMD+'HudStoresBar.java': '''package com.yourname.radaraddon.client.hmd;import java.util.*;import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;import com.yourname.radaraddon.client.display.SensorFeedCache;import com.yourname.radaraddon.network.AirbornePylonSnap;public class HudStoresBar {public static void render(GuiGraphics g,Font f,Minecraft m,BlockPos p,SensorFeedCache.AirborneFeed s,float a,boolean alt,int x,int y){probe.Record.count("stores");}public static HudStoresLayout lastLayout(){return null;}public static int indexIn(List<AirbornePylonSnap> p){probe.Record.count("pylon_index");return p.isEmpty()?-1:0;}}''',
 HMD+'EwHudStrip.java': '''package com.yourname.radaraddon.client.hmd;public class EwHudStrip {public static void draw(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.gui.Font f,com.yourname.radaraddon.ew.EwPodSnap e,int x,int y,float a){}}''',
 HMD+'AirborneFcrHud.java': '''package com.yourname.radaraddon.client.hmd;public class AirborneFcrHud {public static void drawPilotOverlay(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.Minecraft m,int w,int h,float a){}}''',
 HMD+'CrewLookHud.java': '''package com.yourname.radaraddon.client.hmd;public class CrewLookHud {public static void drawVisor(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.gui.Font f,net.minecraft.client.Minecraft m,int x,int y,int w,int h,float a,boolean b){}public static void drawOnScope(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.gui.Font f,HudRadarLayout l,float a,int b,int c,float d,boolean e){}}''',
}

HMD_METHODS = {'render','renderMeasured','hitHudToggle','drawHudToggle','drawTargets','drawTargetLabel','drawTargetInfo','targetInfoLines','drawTargetInfoLines','drawCaptureCue','aseRadius','drawRwrRing','drawFooter','modeOf','acHeading','acHeadingPpi','relSector','ownVelocity','shipForward','closingMs','velHeading','aspectDeg','closestInCone','lookYaw','relBearing','radarPin','hmsGateHalf','heading000'}
SCOPE_METHODS = {'render','renderScope','hardwareStatus','compactHardwareStatus','isCue','cues','lastLayout','place','isResizing','drawResizeGrips','hitCorner','inCorner','addBtn','rangeToY','vcToY','clutterBars','paintClutter','selectedProfile','selectedFly','dashedV','dashedH','azHalf','sweepAzimuth','azToX','elToY','selectedAam','selectedPylon','pylonFeed','drawRaster'}
SCOPE_METHODS.update({'drawClutterBatch','inFeed','click','cycleMode','cycleRange','setRange','resetSearch','toggleScanAuto','cycleVolume','slewTo','slewScan','slewScanEl','endDragScan','contains','hudRangeMeters','markArm','autoDatalink'})

HMD_BOUNDARIES = '''
 private static float ambientAlpha(Minecraft mc){return 1;}
 private static void drawOwnshipTapes(GuiGraphics g,Font f,Minecraft m,BlockPos p,int cx,int w,int h,float a,int rej){probe.Record.count("ownship_tapes");}
 private static void tickForwardFade(Minecraft m,BlockPos p){vHudAlpha=0;}
 private static void drawVirtualHud(GuiGraphics g,Font f,Minecraft m,BlockPos p,int x,int y,int c){probe.Record.count("ladder");}
 private static void paintIffFriend(GuiGraphics g,Font f,int x,int y,int cx,int cy,double d,boolean on,float a){probe.Record.draw("friend","",x,y,0,0);}
 private static boolean nlos(Minecraft m,Vec3 a,Vec3 b){probe.Record.count("occlusion_query");return false;}
 static Vec3 visorPin(Minecraft m,long id,Vec3 p,Vec3 v,long t){probe.Record.count("direct_pin");return p;}
 private static AirborneHmdHudPos projectHud(Minecraft m,Vec3 p,int cx,int cy,int w,int h){boolean on=Math.abs(p.z)<10000;return new AirborneHmdHudPos(on?cx+(int)(p.z/100):w-10,cy+(int)(p.y/100),on);}
 public static long pickHmsShip(Minecraft m,BlockPos p,int x,int y,int h){return 0;}
 public static BlockPos mapFcrPos(){return null;}
 public static Vec3 radarWorldPos(Level l,BlockPos p){return Vec3.ZERO;}
'''
SCOPE_BOUNDARIES = '''
 public static void tickCues(Minecraft m,BlockPos p,boolean sync){probe.Record.count("cue_tick");}
 public static boolean selectedStoreIsAam(BlockPos p){return true;}
 public static void fireSelected(BlockPos p){probe.Record.commands.add("fireSelected");}
 public static void enterEo(BlockPos p){probe.Record.commands.add("enterEo");}
'''


def build_sources(root, work):
    source = root/'src/main/java'
    stubs = dict(CONTACT_STUBS)
    # The new probe uses the real feed declaration, without unrelated packet updates.
    for p in list(stubs):
        if p.endswith(('AirborneRadarDataPacket.java','AirborneFcrDataPacket.java')):
            del stubs[p]
    stubs.update(STUBS)
    symbols = (source/HMD/'HmdSymbology.java').read_text(encoding='utf-8')
    for _, body in method_bodies(symbols, {'corners'}):
        stubs[HMD+'HmdSymbology.java'] = stubs[HMD+'HmdSymbology.java'][:-1] + body + '}'
    # Retain the actual travel budgets and selector without importing VLS entity wiring.
    ranges = (source/PKG/'combat/CombatRangeConfig.java').read_text(encoding='utf-8')
    constants = re.findall(r'public static final (?:int|float|double) (?:SEARCH_MIN_EFFECTIVE|CLOSE_AAM(?:_\d+)?_FLY|MEDIUM_AAM_FLY|MEDIUM_RADAR_[AD]_FLY|FAR_AAM_FLY|VLS_SAM_FLY)\s*=[^;]+;', ranges)
    stubs[PKG+'combat/CombatRangeConfig.java'] = ('package com.yourname.radaraddon.combat;public class CombatRangeConfig {'
        + '\n'.join(constants) + '\n'.join(b for _, b in method_bodies(ranges, {'closeAamFly'})) + '}')
    stubs['net/minecraft/client/Minecraft.java']=stubs['net/minecraft/client/Minecraft.java'].replace('public Window getWindow()', 'public float getFrameTime(){return 0;}public Window getWindow()')
    stubs[PKG+'block/entity/AirborneMissileTrack.java']=stubs[PKG+'block/entity/AirborneMissileTrack.java'].replace('public boolean inertial()', 'public long targetShip(){return targetId;}public boolean inertial()')
    stubs[PKG+'network/AirborneScanWire.java']=stubs[PKG+'network/AirborneScanWire.java'].replace('public int profileId=2;', 'public int stagger,profileId=2;')
    prefs=(source/HMD/'HudLayoutPrefs.java').read_text()
    data=java_block(prefs,'public static final class Data')
    stubs[HMD+'HudLayoutPrefs.java']=stubs[HMD+'HudLayoutPrefs.java'].replace('public class HudLayoutPrefs {','public class HudLayoutPrefs {'+data+'public static Data DATA=new Data();public static Data get(){return DATA;}public static void save(){}public static final int MIN_RADAR_W=120,MAX_RADAR_W=640,MIN_RADAR_H=116,MAX_RADAR_H=480;').replace('FOOTER}', 'FOOTER,WSOSLAVE}')
    stubs[HMD+'HudLayoutEditor.java']=stubs[HMD+'HudLayoutEditor.java'].replace('public static void clearBoxes(){}','public static void clearBoxes(){probe.Record.boxes.clear();}').replace('probe.Record.count("layout_"+p);}', 'probe.Record.count("layout_"+p);probe.Record.boxes.put(p.name(),java.util.List.of(x,y,w,h));}',1)
    stubs[HMD+'HudLayoutEditor.java']=stubs[HMD+'HudLayoutEditor.java'].replace('probe.Record.count("layout_"+p);}', 'probe.Record.count("layout_"+p);probe.Record.boxes.put(p.name(),java.util.List.of(x-r,y-r,r*2,r*2));}',1)
    stubs[PKG+'block/entity/AirborneRadarBlockEntity.java']=stubs[PKG+'block/entity/AirborneRadarBlockEntity.java'].replace('TWS,SCR,STT,HMS}', 'TWS,SCR,STT,HMS;public AirborneMode next(){return values()[(ordinal()+1)%4];}public static AirborneMode parse(String s){return valueOf(s);}}')
    stubs[PKG+'client/HeadTrackRenderer.java']=stubs[PKG+'client/HeadTrackRenderer.java'].replace('public static String rejLabel()', 'public static void cycleRej(){rejLevel=(rejLevel+1)%3;}public static String rejLabel()')
    stubs[HMD+'HudGearClient.java']=stubs[HMD+'HudGearClient.java'].replace('public class HudGearClient {','public class HudGearClient {'+''.join('public static void '+n+'(BlockPos p){probe.Record.commands.add("'+n+'");}' for n in ['toggle','togglePark','catapult','tailhook','catapultSpeed','catapultUnhook']))
    stubs[HMD+'EoHeadAimClient.java']=stubs[HMD+'EoHeadAimClient.java'].replace('public class EoHeadAimClient {','public class EoHeadAimClient {public static void toggle(Minecraft m,net.minecraft.core.BlockPos p){probe.Record.commands.add("headAimToggle");}')
    packets={'SetAirborneModePacket':'net.minecraft.core.BlockPos pos,String mode,float az,float el,boolean sync','LockAirborneTargetPacket':'net.minecraft.core.BlockPos pos,long id,boolean toggle','SetAirborneChannelPacket':'net.minecraft.core.BlockPos pos,String channel','AirborneMarkSourcePacket':'net.minecraft.core.BlockPos pos','CrewHandoffPacket':'net.minecraft.core.BlockPos pos,int kind,long id'}
    for name,fields in packets.items():
        stubs[PKG+'network/'+name+'.java']='package com.yourname.radaraddon.network;public record '+name+'('+fields+'){public static final int CUE=1;}'
    stubs[PKG+'network/RadarAddonNetwork.java']='package com.yourname.radaraddon.network;public class RadarAddonNetwork {public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();public void sendToServer(Object p){probe.Record.commands.add(p.toString());}}'
    cache = (source/PKG/'client/display/SensorFeedCache.java').read_text()
    feed = java_block(cache, 'public static final class AirborneFeed')
    stubs[PKG+'client/display/SensorFeedCache.java'] = '''package com.yourname.radaraddon.client.display;
import java.util.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.network.*;
public class SensorFeedCache {'''+feed+'''
 public static boolean sameAirframe(BlockPos view,BlockPos source){return view!=null && view.equals(source);}
 public static AirborneFeed CURRENT;public static void bindSoleRecent(BlockPos p,long age){}public static AirborneFeed getAirborne(BlockPos p){probe.Record.count("feed_lookup");return CURRENT;}}
'''
    marks = (source/PKG/'client/display/AirborneScopeMarks.java').read_text()
    mark_methods=method_bodies(marks,{'kind','eo','inertialOn','rangeText','vcText'})
    constants='\n'.join(re.findall(r'    public static final int [A-Z_]+ = \d+;',marks))
    stubs[PKG+'client/display/AirborneScopeMarks.java']='''package com.yourname.radaraddon.client.display;
import java.util.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.*;import net.minecraft.core.*;import net.minecraft.client.gui.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.radar.AirborneCaptureState;import com.yourname.radaraddon.client.hmd.AirborneHmdHud;
public class AirborneScopeMarks {'''+constants+'\n'+'\n'.join(b for _,b in mark_methods)+'''
 public static Vec3 ownVel(Level l,BlockPos p){probe.Record.count("scope_own_velocity");return new Vec3(4,0,0);}
 public static void gui(GuiGraphics g,int x,int y,int mark,int c){probe.Record.draw("scope_mark",""+mark,x,y,0,0);}
 public static void guiIog(GuiGraphics g,int x,int y,int c){probe.Record.draw("iog","",x,y,0,0);}
 public static void guiLockReadout(GuiGraphics g,Font f,int x,int y,String range,String vc,int c){probe.Record.draw("scope_readout",range+" / "+vc,x,y,0,0);}
 public static void guiTriangle(GuiGraphics g,int x,int y,double vx,double vy,int c){probe.Record.draw("scope_missile","",x,y,0,0);}}
'''
    extracted={}
    for name,names,boundaries in [('AirborneHmdHud',HMD_METHODS,HMD_BOUNDARIES),('HudRadarScope',SCOPE_METHODS,SCOPE_BOUNDARIES)]:
        original=(source/HMD/(name+'.java')).read_text()
        methods=method_bodies(original,names)
        first=re.search(r'(?m)^    (?:(?:public|private|protected)\s+)?static\s+[^;{\n]+?\s+\w+\s*\(',original).start()
        first=min(first,original.find('    private '+name+'()') if '    private '+name+'()' in original else first)
        fields=original[original.index('{',original.index('public final class'))+1:first]
        bodies=[]
        for method,body in methods:
            extracted[name+'.'+method+':'+str(len(bodies))]=hashlib.sha256(body.encode()).hexdigest()
            if method in {'closingMs','drawTargets','drawRwrRing','drawTargetInfoLines','selectedFly','drawCaptureCue','ownVelocity','acHeading','selectedAam','targetInfoLines'}:
                at=body.index('{')+1
                body=body[:at]+'probe.Record.count("method_'+method+'");'+body[at:]
            if method in {'drawTargets','drawTargetInfoLines','drawRwrRing','drawCaptureCue','drawFooter','drawHudToggle'} or name=='HudRadarScope' and method in {'render','renderScope'}:
                at=body.index('{')+1
                label='scope' if name=='HudRadarScope' else method
                body=body[:at]+'String probeLayer=probe.Record.layer;probe.Record.layer="'+label+'";try{'+body[at:-1]+'}finally{probe.Record.layer=probeLayer;}}'
            bodies.append(body.replace('System.currentTimeMillis()', 'probe.Clock.millis()'))
        stubs[HMD+name+'.java']=HEADER+'public final class '+name+' {\n'+fields+'\n'+'\n'.join(bodies)+boundaries+'\n}'
    paths=[]
    for name,text in stubs.items():
        p=work/'stubs'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);paths.append(p)
    real=[PKG+'radar/'+x+'.java' for x in ['AirborneTrackSlot','AirborneTrackFile','AirborneTrackQuality','AirborneRadarProfile','AirborneScanRaster','AirborneScanSchedule','AirborneCaptureState','RadarObservation']]
    real += [PKG+'block/entity/AirborneRadarTarget.java']
    if (source/PKG/'client/AirborneBeam.java').exists():real.append(PKG+'client/AirborneBeam.java')
    real += [PKG+'client/display/'+x+'.java' for x in ['AirborneContactStyle','AirborneContactView','AirborneDisplayRange','AirborneHudControls','AirbornePpiGeom']]
    real += [HMD+x+'.java' for x in ['AirborneHmdTdResult','AirborneHmdHudPos','HudRadarLayout','HudRadarHit','HudStoresLayout','HudStoresHit','HudFcrMapLayout','HudFcrMapHit']]
    if (source/HMD/'AirborneHudText.java').exists():real.append(HMD+'AirborneHudText.java')
    if (source/HMD/'HudTargetFilter.java').exists():
        real += [HMD+'HudTargetFilter.java', PKG+'sensor/RadarTargetClass.java', PKG+'sensor/RadarAltitudeGain.java']
    fingerprints={}
    for name in real:
        data=(source/name).read_bytes();fingerprints[name]=hashlib.sha256(data).hexdigest()
        dest=work/'actual'/name;dest.parent.mkdir(parents=True,exist_ok=True)
        # Deterministic time is the only edit to these otherwise complete real classes.
        dest.write_text(data.decode('utf-8').replace('System.currentTimeMillis()', 'probe.Clock.millis()'),encoding='utf-8');paths.append(dest)
    fingerprints[PKG+'combat/CombatRangeConfig.java']=hashlib.sha256((source/PKG/'combat/CombatRangeConfig.java').read_bytes()).hexdigest()
    for name in ['AirborneHmdHud','HudRadarScope','HudLayoutPrefs','HmdSymbology']:
        fingerprints[HMD+name+'.java']=hashlib.sha256((source/HMD/(name+'.java')).read_bytes()).hexdigest()
    return paths,extracted,fingerprints


HARNESS = r'''package com.yourname.radaraddon.client.hmd;
import java.util.*;import java.lang.reflect.*;import probe.Record;
import net.minecraft.client.*;import net.minecraft.client.gui.*;import net.minecraft.core.*;import net.minecraft.world.phys.*;
import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.client.display.*;
public class HudRenderProbe {
 static final BlockPos POS=new BlockPos(1,2,3);
 static final Minecraft MC=Minecraft.getInstance();
 static final List<Object> RESULTS=new ArrayList<>();
 static Method modernScope;
 static void set(Class<?> type,String name,Object value)throws Exception {Field field=type.getDeclaredField(name);field.setAccessible(true);field.set(null,value);}
 static Object get(Class<?> type,String name)throws Exception {Field field=type.getDeclaredField(name);field.setAccessible(true);return field.get(null);}
 static AirborneRadarTarget target(long id,Vec3 pos,Vec3 vel,double distance,int capture,int state,boolean jam,boolean friend){return new AirborneRadarTarget(id,pos,vel,distance,jam,friend,0,1,state,capture,.37f,1,1);}
 static AirborneRadarTarget target(long id,int capture){return target(id,new Vec3(1500+id*2,100,(id-7)*20),new Vec3(-20,0,0),1500+id*2,capture,0,false,false);}
 static SensorFeedCache.AirborneFeed reset(int n)throws Exception {
  MC.getWindow().width=960;MC.getWindow().height=540;HudLayoutPrefs.DATA=new HudLayoutPrefs.Data();
  com.yourname.radaraddon.client.screen.HudScaleScreen.OPEN=false;
  com.yourname.radaraddon.client.HeadTrackRenderer.activeFcrPos=null;com.yourname.radaraddon.client.HeadTrackRenderer.rejLevel=0;
  com.yourname.radaraddon.client.CrewBusClient.wsoCue=0;com.yourname.radaraddon.client.CrewBusClient.radarPos=null;com.yourname.radaraddon.client.CrewBusClient.fcrPos=null;
  HudRadarScope.cues().clear();HudRadarScope.selectedShipId=n==0?0:7;
  set(HudRadarScope.class,"viewMode",1);set(HudRadarScope.class,"doppler",0);set(HudRadarScope.class,"chrome",1);set(HudRadarScope.class,"last",null);set(HudRadarScope.class,"dragCorner",-1);
  set(HudRadarScope.class,"hudRangeM",8000);set(AirborneHmdHud.class,"vHudAlpha",0f);
  SensorFeedCache.AirborneFeed f=new SensorFeedCache.AirborneFeed(POS);f.fromRadar=true;f.scan=new AirborneScanWire();f.scan.queryEnvelopeMeters=40000;
  f.updatedAtMs=f.observationUpdatedAtMs=System.currentTimeMillis();
  for(int i=0;i<n;i++)f.targets.add(target(7+i,2));
  f.primaryLockedId=n==0?0:7;if(n>0)f.lockedShipIds.add(7L);
  f.pylons.add(new AirbornePylonSnap((byte)20,true,true,1));SensorFeedCache.CURRENT=f;return f;
 }
 static SensorFeedCache.AirborneFeed variant(SensorFeedCache.AirborneFeed f,String variant)throws Exception {
  AirborneRadarTarget t=f.targets.isEmpty()?target(7,2):f.targets.get(0);
  switch(variant){
   case "selected_only" -> {f.primaryLockedId=0;f.lockedShipIds.clear();f.targets.set(0,target(7,0));}
   case "no_current" -> {f.primaryLockedId=0;f.lockedShipIds.clear();HudRadarScope.selectedShipId=0;}
   case "different" -> {HudRadarScope.selectedShipId=8;}
   case "selected_missing" -> {HudRadarScope.selectedShipId=999;}
   case "all_locked" -> {f.lockedShipIds.clear();for(var c:f.targets)f.lockedShipIds.add(c.shipId());}
   case "offscreen_selected" -> {f.primaryLockedId=0;f.lockedShipIds.clear();f.targets.set(0,target(7,new Vec3(1500,100,20000),t.vel(),20056,0,0,false,false));f.displayRange=40000;}
   case "offscreen_primary" -> {HudRadarScope.selectedShipId=0;f.targets.set(0,target(7,new Vec3(1500,100,20000),t.vel(),20056,2,0,false,false));f.displayRange=40000;}
   case "weak" -> f.targets.set(0,t.withObservation(0,.2f,1,2,1,1,1));
   case "jam_coast_acq" -> f.targets.set(0,target(7,t.pos(),t.vel(),t.distance(),1,2,true,false));
   case "stale" -> f.observationUpdatedAtMs=System.currentTimeMillis()-4000;
   case "expired" -> f.observationUpdatedAtMs=System.currentTimeMillis()-120000;
   case "eo" -> {f.scan.eoLockId=7;f.scan.eoAim=true;f.targets.set(0,target(7,t.pos(),new Vec3(100,0,0),t.distance(),0,0,false,false));}
   case "hms" -> {f.mode=AirborneRadarBlockEntity.AirborneMode.HMS;f.hmsLockId=7;f.targets.set(0,target(7,new Vec3(100,10,0),new Vec3(100,0,0),100,0,0,false,false));}
   case "wso" -> {f.primaryLockedId=0;f.lockedShipIds.clear();HudRadarScope.selectedShipId=0;com.yourname.radaraddon.client.CrewBusClient.wsoCue=7;}
   case "friend" -> f.targets.set(0,target(7,t.pos(),t.vel(),t.distance(),0,0,false,true));
   case "no_scan" -> f.scan=null;
   case "null_feed" -> {SensorFeedCache.CURRENT=null;return null;}
   case "off" -> f.powered=false;
   case "rwr_search" -> f.threatDirection=3;
   case "rwr_ai" -> {f.illuminated=true;f.threatDirection=3;}
   case "rwr_missile" -> {f.missileThreatActive=true;f.missileThreatDir=3;}
   case "rwr_invalid" -> {f.illuminated=true;f.missileThreatActive=true;}
   case "rwr_tracks" -> {f.missiles.add(new AirborneMissileTrack(new Vec3(1000,0,0),new Vec3(-50,0,0),1000,false,true,null,true,0));f.missiles.add(new AirborneMissileTrack(new Vec3(1000,0,20000),new Vec3(-50,0,0),20000,false,false,null,false,0));}
   case "overload_edge" -> {f.budgetExhausted=true;f.lookDown=true;f.targets.set(0,target(7,new Vec3(1500,0,2400),t.vel(),2800,1,2,true,false));}
   case "receding" -> f.targets.set(0,target(7,t.pos(),new Vec3(100,0,0),t.distance(),2,0,false,false));
   case "notch" -> f.targets.set(0,target(7,t.pos(),new Vec3(3,0,0),t.distance(),2,0,false,false));
   case "near_reference" -> f.targets.set(0,target(7,new Vec3(50,0,0),t.vel(),50,2,0,false,false));
   case "close3_in","close3_out" -> {
    int distance = variant.equals("close3_in") ? 2400 : 2401;
    f.pylons.set(0,new AirbornePylonSnap((byte)88,true,true,1));
    f.targets.set(0,target(7,new Vec3(distance,0,0),t.vel(),distance,2,0,false,false));
   }
   case "no_antenna" -> f.scan.rfReady=false;
   case "hms_no_rf" -> {f.mode=AirborneRadarBlockEntity.AirborneMode.HMS;f.scan.rfReady=false;}
   case "wso_feed" -> {f.fromRadar=false;f.scan.profileId=0;}
   case "wso_off" -> {f.fromRadar=false;f.scan.profileId=0;f.powered=false;}
   default -> {if(variant.startsWith("capture"))f.targets.set(0,target(7,Integer.parseInt(variant.substring(7))));}
  }return f;
 }
 static Map<String,Object> snapshot(String name,String language,Throwable failure)throws Exception {
  Map<String,Object> r=new LinkedHashMap<>();r.put("name",name);r.put("language",language);r.put("counts",new TreeMap<>(Record.counts));
  List<Object> useful=new ArrayList<>();for(var c:Record.calls)if(!Set.of("fill","line","dash").contains(c.get("type")))useful.add(c);
  r.put("drawing",useful);r.put("boxes",new TreeMap<>(Record.boxes));r.put("commands",new ArrayList<>(Record.commands));
  Map<String,Integer> layerCounts=new TreeMap<>();for(var c:Record.calls)layerCounts.merge(c.get("layer")+":"+c.get("type"),1,Integer::sum);r.put("layer_counts",layerCounts);
  HudRadarLayout l=HudRadarScope.lastLayout();List<Object> hits=new ArrayList<>();
  if(l!=null){r.put("scope_frame",List.of(l.x,l.y,l.w,l.h));r.put("scope_plot",List.of(l.gx,l.gy,l.gw,l.gh));for(var hit:l.hits)hits.add(List.of(hit.id(),hit.x0(),hit.y0(),hit.x1(),hit.y1(),hit.shipId()));}
  r.put("hits",hits);r.put("view",get(HudRadarScope.class,"viewMode"));r.put("doppler",get(HudRadarScope.class,"doppler"));r.put("range",get(HudRadarScope.class,"hudRangeM"));r.put("selected",HudRadarScope.selectedShipId);
  if(failure!=null){if(failure instanceof InvocationTargetException)failure=((InvocationTargetException)failure).getCause();r.put("error",failure.getClass().getName()+": "+failure.getMessage());}
  RESULTS.add(r);return r;
 }
 static void hmd(String name,String lang,int rej,boolean alt,boolean edit,int n,String variant,int w,int h,boolean move)throws Exception {
  language(lang);SensorFeedCache.AirborneFeed f=reset(n);f=variant(f,variant);MC.getWindow().width=w;MC.getWindow().height=h;
  if(move){HudLayoutPrefs.DATA.radarW=120;HudLayoutPrefs.DATA.radarH=100;HudLayoutPrefs.DATA.radarPlaced=true;HudLayoutPrefs.DATA.radarX=0;HudLayoutPrefs.DATA.radarY=0;}
  com.yourname.radaraddon.client.screen.HudScaleScreen.OPEN=edit;com.yourname.radaraddon.client.HeadTrackRenderer.rejLevel=rej;
  Record.clear();Throwable error=null;try{AirborneHmdHud.render(new GuiGraphics(),MC,POS,0,rej,0,alt,-100,-100);}catch(Throwable e){error=e;}
  snapshot(name,lang,error);
 }
 static void drawScope(SensorFeedCache.AirborneFeed f,boolean alt,boolean detailed,boolean legacy)throws Exception {
  if(modernScope==null||legacy)HudRadarScope.render(new GuiGraphics(),MC.font,MC,POS,f,1,alt,-100,-100);
  else modernScope.invoke(null,new GuiGraphics(),MC.font,MC,POS,f,1f,alt,-100,-100,detailed);
 }
 static void scope(String name,String lang,int view,int filter,boolean detailed,boolean alt,boolean legacy,int n,String variant,int width,int height,boolean raster)throws Exception {
  language(lang);SensorFeedCache.AirborneFeed f=reset(n);f=variant(f,variant);set(HudRadarScope.class,"viewMode",view);set(HudRadarScope.class,"doppler",filter);
  HudLayoutPrefs.DATA.radarW=width;HudLayoutPrefs.DATA.radarH=height;
  if(raster&&f!=null&&f.scan!=null){f.scan.volAzWorld=0;f.scan.userAzWorld=0;}
  Record.clear();Throwable error=null;try{drawScope(f,alt,detailed,legacy);}catch(Throwable e){error=e;}
  snapshot(name,lang,error);
 }
 static void click(String id,int width)throws Exception {
  language("en_us");SensorFeedCache.AirborneFeed f=reset(1);HudLayoutPrefs.DATA.radarW=width;HudLayoutPrefs.DATA.radarH=220;
  f.scan.volAzWorld=0;f.scan.userAzWorld=0;drawScope(f,true,true,false);
  HudRadarHit target=null;for(var hit:HudRadarScope.lastLayout().hits)if(hit.id().equals(id))target=hit;
  Record.clear();Throwable error=null;boolean handled=false;try{if(target==null)throw new IllegalStateException("missing hit "+id);int x=id.equals("DOP")?target.x1()-2:(target.x0()+target.x1())/2;int y=id.equals("DOP")?target.y1()-2:(target.y0()+target.y1())/2;handled=HudRadarScope.click(MC,POS,x,y,0);}catch(Throwable e){error=e;}
  Map<String,Object> r=snapshot("click_"+id+"_"+width,"en_us",error);r.put("handled",handled);r.put("feed_mode",f.mode.name());r.put("scan_auto",f.scanAuto);
 }
 static Map<String,Object> languageTests()throws Exception {
  Map<String,Object> results=new LinkedHashMap<>();Class<?> c;try{c=Class.forName("com.yourname.radaraddon.client.hmd.AirborneHudText");}catch(ClassNotFoundException e){results.put("available",false);return results;}
  results.put("available",true);Method contact=c.getMethod("contact",String.class),view=c.getMethod("view",int.class),text=c.getMethod("text",String.class,Object[].class);
  String[] raw={"NO CONTACT","SEARCH","IFF","EO","HMS LOK","HMS LOST","CAND","TRACK","STALE","WEAK","JAM","COAST","MEM","LOST","JAM COAST","JAM MEM","ACQ 0%","ACQ 37%","ACQ 100%","JAM COAST ACQ 100%","JAM CAND","WEAK ACQ 37%","COAST CAND","FUTURE STATE","JAM FUTURE STATE","",null};
  for(String lang:List.of("en_us","zh_cn")){language(lang);Map<String,Object> m=new LinkedHashMap<>();for(String s:raw)m.put(s==null?"<null>":s,contact.invoke(null,new Object[]{s}));for(int i=0;i<3;i++)m.put("view"+i,view.invoke(null,i));m.put("target_range",text.invoke(null,"target_range",new Object[]{"1.5"}));results.put(lang,m);}return results;
 }
 static void language(String code){net.minecraft.client.resources.language.I18n.values.clear();__LANG_SETUP__}
 public static void main(String[] args)throws Exception {
  try{modernScope=HudRadarScope.class.getMethod("render",GuiGraphics.class,Font.class,Minecraft.class,BlockPos.class,SensorFeedCache.AirborneFeed.class,float.class,boolean.class,int.class,int.class,boolean.class);}catch(NoSuchMethodException e){modernScope=null;}
  for(int rej=0;rej<3;rej++){
   for(String variant:List.of("stable","selected_only","offscreen_selected","offscreen_primary","rwr_search","rwr_ai","rwr_missile","rwr_tracks","rwr_invalid","null_feed","off"))hmd("hmd_r"+rej+"_"+variant,"en_us",rej,false,false,1,variant,960,540,false);
   hmd("hmd_r"+rej+"_alt","en_us",rej,true,false,1,"stable",960,540,false);
   hmd("hmd_r"+rej+"_editor","en_us",rej,false,true,1,"stable",960,540,false);
   hmd("hmd_r"+rej+"_editor_empty","en_us",rej,false,true,0,"null_feed",960,540,false);
  }
  for(String v:List.of("capture0","capture1","capture2","capture3","capture4","weak","jam_coast_acq","stale","expired","eo","hms","wso","friend","no_current","no_scan"))hmd("state_"+v,"en_us",0,false,false,1,v,960,540,false);
  hmd("hmd_different","en_us",0,false,false,2,"different",960,540,false);
  hmd("hmd_many","en_us",0,false,false,32,"all_locked",960,540,false);
  hmd("hmd_selected_missing_alt","en_us",0,true,false,1,"selected_missing",960,540,false);
  for(String lang:List.of("en_us","zh_cn"))for(boolean alt:List.of(false,true)){
   hmd("layout_"+lang+"_"+alt,lang,0,alt,false,1,"jam_coast_acq",320,180,true);
   hmd("normal_"+lang+"_"+alt,lang,0,alt,false,1,"stable",960,540,false);
  }
  for(int view=0;view<3;view++)for(int filter=0;filter<3;filter++)for(int n:List.of(1,32,128))scope("work_v"+view+"_f"+filter+"_n"+n,"en_us",view,filter,false,false,false,n,"stable",220,200,false);
  for(int view=0;view<3;view++){
   scope("detail_v"+view,"en_us",view,0,true,true,false,1,"stable",220,200,false);
   scope("legacy_v"+view,"en_us",view,0,true,true,true,1,"stable",220,200,false);
   scope("empty_v"+view,"en_us",view,0,false,false,false,0,"stable",220,200,false);
  }
  for(String v:List.of("receding","notch","eo","hms"))for(int filter=1;filter<3;filter++)scope("filter_"+v+"_"+filter,"en_us",1,filter,false,false,false,1,v,220,200,false);
  for(String v:List.of("no_scan","no_antenna","hms_no_rf","wso_feed","wso_off","null_feed","off","expired"))scope("scope_"+v,"en_us",1,0,false,false,false,1,v,220,200,false);
  for(String lang:List.of("en_us","zh_cn"))for(int width:List.of(120,220,400))for(int view=0;view<3;view++){
   scope("layout_scope_"+lang+"_"+width+"_v"+view,lang,view,1,true,true,false,1,"overload_edge",width,100,true);
   scope("controls_"+lang+"_"+width+"_v"+view,lang,view,0,true,true,false,1,"stable",width,220,true);
  }
  for(String lang:List.of("en_us","zh_cn"))scope("near_reference_"+lang,lang,1,0,true,true,false,1,"near_reference",120,100,false);
  for(String v:List.of("close3_in","close3_out"))scope(v,"en_us",1,0,true,true,false,1,v,220,200,false);
  for(String id:List.of("RESET_SEARCH","MODE_TWS","MODE_SCR","MODE_STT","MODE_HMS","RNG2","RNG4","RNG8","HDR_MODE","SLEW","HDR_RNG","VIEW","DOP","TGT","ULK","VOL_AZ","VOL_EL","SCN_L","SCN_R","SCN_U","SCN_D"))click(id,400);
  System.out.println(Record.json(Map.of("modern_scope",modernScope!=null,"scenarios",RESULTS,"language",languageTests())));
 }
}'''


def execute(root, keep=None):
    with tempfile.TemporaryDirectory(prefix='airborne-hud-render-') as tmp:
        work=Path(tmp) if keep is None else keep
        work.mkdir(parents=True,exist_ok=True)
        paths,extracted,fingerprints=build_sources(root,work)
        shutil.rmtree(work/'classes', ignore_errors=True)
        languages={code:json.loads((root/'src/main/resources/assets/radaraddon/lang'/f'{code}.json').read_text()) for code in ['en_us','zh_cn']}
        setup='\n'.join('if(code.equals('+json.dumps(code)+')){'+''.join('net.minecraft.client.resources.language.I18n.values.put('+json.dumps(k,ensure_ascii=False)+','+json.dumps(v,ensure_ascii=False)+');' for k,v in pairs.items() if k.startswith('gui.radaraddon.airborne.hud.'))+'}' for code,pairs in languages.items())
        output=compile_probe(work,paths,{'HudRenderProbe':HARNESS.replace('__LANG_SETUP__',setup).replace('System.currentTimeMillis()', 'probe.Clock.millis()')})
        result=json.loads(run(['java','-cp',str(output),'com.yourname.radaraddon.client.hmd.HudRenderProbe']).stdout)
        result['extracted_methods_sha256']=extracted
        result['source_files_sha256']=fingerprints
        result['language_resource_sha256']={code:hashlib.sha256((root/'src/main/resources/assets/radaraddon/lang'/f'{code}.json').read_bytes()).hexdigest() for code in languages}
        result['hud_language_resources']={code:{k:v for k,v in values.items() if k.startswith('gui.radaraddon.airborne.hud.')} for code,values in languages.items()}
        return result


def text_calls(row, layer=None):
    return [c for c in row['drawing'] if c['type']=='text' and (layer is None or c['layer']==layer)]


def font_width(value):
    """The explicit fixture metric: ASCII 6 px, other code points 9 px."""
    return sum(6 if ord(c)<128 else 9 for c in value)


def checks_for(recording):
    rows={r['name']:r for r in recording['scenarios']}
    checks=[]
    def check(name, predicate, actual=None):
        item={'id':name,'passed':bool(predicate)}
        if actual is not None:item['actual']=actual
        checks.append(item)
    def count(row,key):return row['counts'].get(key,0)
    def layer_count(row,layer,kind):return row['layer_counts'].get(layer+':'+kind,0)
    def strings(row,layer=None):return [c['text'] for c in text_calls(row,layer)]
    def symbols(row,kind,layer='drawTargets'):return [c for c in row['drawing'] if c['type']==kind and c['layer']==layer]
    def readouts(row):
        values=strings(row)
        return [sum(bool(re.match(r'^(?:R\s+|距离\s+)',s)) for s in values)+count(row,'scope_readout'),sum(bool(re.match(r'^VC\s',s)) for s in values)+count(row,'scope_readout')]
    for name,row in rows.items():check('java:'+name,'error' not in row,row.get('error'))
    check('new_scope_entry',recording['modern_scope'])
    for name, expected in [('close3_in','REF IN'),('close3_out','REF OUT')]:
        row = rows[name]
        check(name+':reference',count(row,'method_selectedFly')==1 and expected in strings(row,'scope'),strings(row,'scope'))
    for rej in range(3):
        row=rows[f'hmd_r{rej}_stable']
        check(f'default_single_range_r{rej}',readouts(row)==[1,0],readouts(row))
        check(f'default_no_info_r{rej}',count(row,'method_drawTargetInfoLines')==0)
        check(f'default_no_capture_circle_r{rej}',layer_count(row,'drawCaptureCue','circle')==0)
        check(f'current_candidate_retained_r{rej}',len(symbols(rows[f'hmd_r{rej}_selected_only'],'tdbox'))==1)
        for role in ['selected','primary']:
            check(f'offscreen_{role}_caret_r{rej}',len(symbols(rows[f'hmd_r{rej}_offscreen_{role}'],'caret'))==1)
        for mode in ['alt','editor']:
            row=rows[f'hmd_r{rej}_{mode}']
            check(f'{mode}_single_readouts_r{rej}',readouts(row)==[1,1],readouts(row))
            check(f'{mode}_seven_info_lines_r{rej}',len(text_calls(row,'drawTargetInfoLines'))==7)
            check(f'{mode}_world_no_r_vc_r{rej}',not any(re.match(r'^(R\s|VC\s|距离\s)',s) for s in strings(row,'drawTargets')))
        for variant,label,n_arcs in [('rwr_search','SRCH',1),('rwr_ai','AI',2),('rwr_missile','MSL',1)]:
            row=rows[f'hmd_r{rej}_{variant}']
            check(f'rwr_kept_{variant}_r{rej}',strings(row,'drawRwrRing')==[label] and layer_count(row,'drawRwrRing','arc')==n_arcs)
            check(f'rwr_ticks_{variant}_r{rej}',layer_count(row,'drawRwrRing','line')==16)
        row=rows[f'hmd_r{rej}_rwr_tracks']
        check(f'rwr_missile_geometry_r{rej}',layer_count(row,'drawRwrRing','triangle')==1 and layer_count(row,'drawRwrRing','caret')==1)
        for variant in ['stable','null_feed','off','rwr_invalid']:
            row=rows[f'hmd_r{rej}_{variant}']
            check(f'rwr_empty_omitted_{variant}_r{rej}',sum(v for k,v in row['layer_counts'].items() if k.startswith('drawRwrRing:'))==0)
        row=rows[f'hmd_r{rej}_editor_empty']
        check(f'rwr_editor_ticks_r{rej}',layer_count(row,'drawRwrRing','line')==16 and not strings(row,'drawRwrRing'))
    check('selected_missing_info_primary',any(s=='#7' for s in strings(rows['hmd_selected_missing_alt'],'drawTargetInfoLines')))
    check('default_two_current_ranges',readouts(rows['hmd_different'])==[2,0],readouts(rows['hmd_different']))
    check('default_many_one_range',readouts(rows['hmd_many'])==[1,0],readouts(rows['hmd_many']))
    check('many_heading_resolved_once',count(rows['hmd_many'],'method_acHeading')==1,count(rows['hmd_many'],'method_acHeading'))
    check('no_current_no_world_numbers',not any(re.match(r'^(?:R\s|VC\s)',s) for s in strings(rows['state_no_current'],'drawTargets')))
    states={'capture0':'Candidate','capture1':'Acquiring 37%','capture2':'Tracking','capture3':'Memory','capture4':'Lost','weak':'Weak','jam_coast_acq':'Jammed coast · Acquiring 37%','stale':'Stale','hms':'HMS designation'}
    for variant,expected in states.items():
        row=rows['state_'+variant]
        check('truthful_world_state:'+variant,expected in strings(row,'drawTargets'),strings(row,'drawTargets'))
        if variant not in ['capture2','hms']:
            check('no_false_stable_box:'+variant,not any(c['text']=='stable' for c in symbols(row,'tdbox')))
    check('expired_rf_not_drawn',not any(c['layer']=='drawTargets' for c in rows['state_expired']['drawing']))
    check('rf_does_not_use_direct_ship_pin',count(rows['hmd_r0_stable'],'direct_pin')==0)
    check('explicit_eo_uses_direct_boundary',count(rows['state_eo'],'direct_pin')==1)
    check('friend_symbol_kept',count(rows['state_friend'],'friend')==1)
    check('wso_symbol_kept',len(symbols(rows['state_wso'],'tdbox'))==1)
    for view in range(3):
        for filt in range(3):
            for n in [1,32,128]:
                row=rows[f'work_v{view}_f{filt}_n{n}'];needs=view==2 or filt!=0
                check(f'closing_work_v{view}_f{filt}_n{n}',count(row,'method_closingMs')==(n if needs else 0),count(row,'method_closingMs'))
                check(f'own_velocity_lazy_v{view}_f{filt}_n{n}',count(row,'scope_own_velocity')==int(needs),count(row,'scope_own_velocity'))
                check(f'no_pylon_default_v{view}_f{filt}_n{n}',count(row,'pylon_index')==0)
        detail=rows[f'detail_v{view}'];legacy=rows[f'legacy_v{view}'];empty=rows[f'empty_v{view}']
        check(f'detailed_one_pylon_v{view}',count(detail,'pylon_index')==1,count(detail,'pylon_index'))
        check(f'new_scope_no_readout_v{view}',count(detail,'scope_readout')==0)
        check(f'legacy_readout_preserved_v{view}',count(legacy,'scope_readout')==1)
        check(f'legacy_closing_reused_v{view}',count(legacy,'method_closingMs')==1,count(legacy,'method_closingMs'))
        check(f'no_targets_no_velocity_v{view}',count(empty,'scope_own_velocity')==0 and count(empty,'method_closingMs')==0)
    for variant,filter_,expected in [('receding',1,0),('receding',2,1),('notch',1,1),('notch',2,0),('eo',1,1),('eo',2,1),('hms',1,1),('hms',2,1)]:
        row=rows[f'filter_{variant}_{filter_}'];check(f'filter_semantics_{variant}_{filter_}',count(row,'scope_mark')==expected)
        if variant in ['eo','hms']:check(f'direct_filter_no_velocity_{variant}_{filter_}',count(row,'scope_own_velocity')==0)
    for variant,expected in [('no_antenna','Antenna not ready'),('hms_no_rf','HMS / no RF'),('wso_feed','WSO data'),('wso_off','WSO offline'),('null_feed','No signal'),('off','Radar off')]:
        check('hardware_warning:'+variant,expected in strings(rows['scope_'+variant],'scope'))
    for lang in ['en_us','zh_cn']:
        for detailed in [False,True]:
            row=rows[f'layout_{lang}_{str(detailed).lower()}'];world=text_calls(row,'drawTargets')
            check(f'world_text_screen_bounds_{lang}_{detailed}',all(0<=c['x'] and c['x']+font_width(c['text'])<=320 for c in world))
            if detailed:
                box=row['boxes'].get('INFO');radar=row['boxes'].get('RADAR')
                check(f'info_box_on_screen_{lang}',box is not None and box[0]>=0 and box[1]>=0 and box[0]+box[2]<=320 and box[1]+box[3]<=180,box)
                check(f'info_scope_separated_{lang}',box is not None and radar is not None and (box[0]+box[2]<=radar[0] or box[0]>=radar[0]+radar[2] or box[1]+box[3]<=radar[1] or box[1]>=radar[1]+radar[3]))
                check(f'info_glyphs_fit_{lang}',box is not None and all(box[0]<=c['x'] and c['x']+font_width(c['text'])<=box[0]+box[2] and box[1]<=c['y'] and c['y']+9<=box[1]+box[3] for c in text_calls(row,'drawTargetInfoLines')))
        for width in [120,220,400]:
            for view in range(3):
                row=rows[f'layout_scope_{lang}_{width}_v{view}'];x,y,w,h=row['scope_plot'];fx,fy,fw,fh=row['scope_frame']
                # Only the changed observation/status rows are checked here. Legacy button
                # rows may extend past a narrow scope and remain a separate layout issue.
                state=[c for c in text_calls(row,'scope') if c['text'].startswith(('Jammed coast','受扰外推'))]
                check(f'state_plot_bounds_{lang}_{width}_v{view}',len(state)==1 and all(x<=c['x'] and c['x']+font_width(c['text'])<=x+w and y<=c['y'] and c['y']+9<=y+h for c in state),state)
                footer=[c for c in text_calls(row,'scope') if c['y']==fy+fh-11]
                check(f'overload_filter_retained_{lang}_{width}_v{view}',len(footer)==1 and footer[0]['text'].startswith('HDN') and any(s in footer[0]['text'] for s in ['Scan overloaded','OVL','扫描繁忙','过载']),footer)
                check(f'overload_footer_bounds_{lang}_{width}_v{view}',all(fx<=c['x'] and c['x']+font_width(c['text'])<=fx+fw for c in footer))
        row=rows['near_reference_'+lang];x,y,w,h=row['scope_plot'];state_text='Tracking' if lang=='en_us' else '稳定跟踪';ref_text='REF IN' if lang=='en_us' else '参考范围内'
        states=[c for c in text_calls(row,'scope') if c['text']==state_text];refs=[c for c in text_calls(row,'scope') if c['text']==ref_text]
        check(f'near_reference_two_rows_{lang}',len(states)==1 and len(refs)==1 and refs[0]['y']-states[0]['y']>=10,states+refs)
        check(f'near_reference_plot_bounds_{lang}',len(states)==1 and len(refs)==1 and all(x<=c['x'] and c['x']+font_width(c['text'])<=x+w and y<=c['y'] and c['y']+9<=y+h for c in states+refs))
    for row in recording['scenarios']:
        if row['name'].startswith('click_'):check(row['name']+':handled',row.get('handled') is True)
    for key,n in [('RNG2',2000),('RNG4',4000),('RNG8',10000),('HDR_RNG',10000)]:
        row=rows[f'click_{key}_400'];check('click_range:'+key,row['range']==n and row['commands']==[],[row['range'],row['commands']])
    check('click_doppler_advances',rows['click_DOP_400']['doppler']==1)
    check('click_view_advances',rows['click_VIEW_400']['view']==2)
    check('click_tgt_command',len(rows['click_TGT_400']['commands'])==1 and 'id=7' in rows['click_TGT_400']['commands'][0])
    check('click_unlock_command',len(rows['click_ULK_400']['commands'])==1 and 'id=0' in rows['click_ULK_400']['commands'][0])
    translations=recording['language'];check('language_helper_available',translations.get('available',False))
    expected={
        'en_us':{'NO CONTACT':'No contact','SEARCH':'Search','IFF':'Friendly','EO':'EO track','HMS LOK':'HMS designation','HMS LOST':'HMS lost','CAND':'Candidate','TRACK':'Tracking','STALE':'Stale','WEAK':'Weak','JAM':'Jammed','COAST':'Coasting','MEM':'Memory','LOST':'Lost','JAM COAST':'Jammed coast','JAM MEM':'Jammed memory','ACQ 0%':'Acquiring 0%','ACQ 37%':'Acquiring 37%','ACQ 100%':'Acquiring 100%','JAM COAST ACQ 100%':'Jammed coast · Acquiring 100%','JAM CAND':'Jammed · Candidate','WEAK ACQ 37%':'Weak · Acquiring 37%','COAST CAND':'Coasting · Candidate','FUTURE STATE':'FUTURE STATE','JAM FUTURE STATE':'Jammed · FUTURE STATE','':'No contact','<null>':'No contact','view0':'Combat','view1':'Reduced','view2':'Minimal','target_range':'R 1.5 km'},
        'zh_cn':{'NO CONTACT':'无目标','SEARCH':'搜索','IFF':'友军','EO':'光电跟踪','HMS LOK':'头盔指定','HMS LOST':'头盔失测','CAND':'待捕获','TRACK':'稳定跟踪','STALE':'数据过期','WEAK':'弱回波','JAM':'受干扰','COAST':'惯性外推','MEM':'记忆跟踪','LOST':'失测','JAM COAST':'受扰外推','JAM MEM':'受扰记忆','ACQ 0%':'捕获中 0%','ACQ 37%':'捕获中 37%','ACQ 100%':'捕获中 100%','JAM COAST ACQ 100%':'受扰外推 · 捕获中 100%','JAM CAND':'受干扰 · 待捕获','WEAK ACQ 37%':'弱回波 · 捕获中 37%','COAST CAND':'惯性外推 · 待捕获','FUTURE STATE':'FUTURE STATE','JAM FUTURE STATE':'受干扰 · FUTURE STATE','':'无目标','<null>':'无目标','view0':'战斗','view1':'简洁','view2':'最简','target_range':'距离 1.5 km'}}
    for language,pairs in expected.items():
        actual=translations.get(language,{})
        for raw,value in pairs.items():check('translation:'+language+':'+raw,actual.get(raw)==value,actual.get(raw))
    resources=recording['hud_language_resources'];en=resources['en_us'];zh=resources['zh_cn']
    check('resource_key_parity',len(en)==33 and en.keys()==zh.keys(),len(en))
    check('resource_placeholder_parity',all(re.findall(r'%(?:\d+\$)?[a-zA-Z%]',v)==re.findall(r'%(?:\d+\$)?[a-zA-Z%]',zh.get(k,'')) for k,v in en.items()))
    return checks


def compare_recordings(before,after):
    old={r['name']:r for r in before['scenarios']};checks=[]
    def check(name,predicate):checks.append({'id':name,'passed':bool(predicate)})
    for new in after['scenarios']:
        name=new['name'];previous=old[name]
        if name.startswith(('work_','filter_')):
            check('target_hits_unchanged:'+name,[h for h in new['hits'] if h[0]=='TGT']==[h for h in previous['hits'] if h[0]=='TGT'])
            a=[(c['text'],c['x'],c['y']) for c in new['drawing'] if c['type']=='scope_mark'];b=[(c['text'],c['x'],c['y']) for c in previous['drawing'] if c['type']=='scope_mark']
            check('target_marks_unchanged:'+name,a==b)
        if name.startswith('controls_'):
            check('alt_controls_unchanged:'+name,[h for h in new['hits'] if h[0]!='DOP']==[h for h in previous['hits'] if h[0]!='DOP'])
        if name.startswith('click_'):
            fields=['commands','handled','feed_mode','view','doppler','range','selected','scan_auto']
            check('click_behavior_unchanged:'+name,all(new.get(k)==previous.get(k) for k in fields))
        if name.startswith('legacy_'):
            check('legacy_readout_numbers_unchanged:'+name,[c['text'] for c in new['drawing'] if c['type']=='scope_readout']==[c['text'] for c in previous['drawing'] if c['type']=='scope_readout'])
    return checks


def result_summary(checks):
    failures=[c for c in checks if not c['passed']]
    return {'assertions':len(checks),'passed':len(checks)-len(failures),'failed':len(failures),'failures':failures}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root',type=Path,default=ROOT)
    parser.add_argument('--report',type=Path)
    parser.add_argument('--keep',type=Path)
    parser.add_argument('--baseline',type=Path,help='Compile and execute the same harness against this checkout as a negative control.')
    parser.add_argument('--recording-only',action='store_true',help='Record execution without enforcing the new optimization contract.')
    args=parser.parse_args()
    report=execute(args.root,args.keep)
    checks=checks_for(report);report['validation']=result_summary(checks);report['checks']=checks
    report['limitations']=['This is offline Java execution of extracted production methods and complete contact/layout helpers, not a Forge build or a GPU/game benchmark.','Only drawing, font/world/VS lookups, packets and unrelated HUD services are fixtures. Logic branches, classification and numeric methods are taken from the source.','Clock calls use a fixed 1760000000000 ms; synthetic projection and 6/9 px font metrics are shared by both builds. No real Minecraft screenshot is claimed.','Counts are logical work per one render, including coarse HmdSymbology calls rather than their internal tessellation or GPU calls. Tick-cue service, ownship tapes, stores, EO painter, warmup and other unrelated HUD costs are outside this probe.','Pose transforms are no-op boundaries; the tested font/layout scale is 1.0. Scaled rendering and visual appearance remain unverified.','Legacy Alt controls may extend beyond a 120 px scope; this probe preserves their command/hit behavior and checks only changed status/reference text bounds.']
    report['probe_sha256']=hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    if args.baseline:
        before=execute(args.baseline,None);before_checks=checks_for(before);comparisons=compare_recordings(before,report)
        report['baseline']={'root':str(args.baseline),'recording':before,'validation':result_summary(before_checks)}
        report['comparison']=result_summary(comparisons);report['comparison_checks']=comparisons
        fail_ids={c['id'] for c in before_checks if not c['passed']}
        required={'default_single_range_r0','current_candidate_retained_r1','offscreen_selected_caret_r2','rwr_kept_rwr_missile_r2','closing_work_v1_f0_n128','java:scope_no_scan'}
        report['negative_control']={'passed':required<=fail_ids,'required_failures':sorted(required),'observed_failures':sorted(required&fail_ids)}
    if args.report:args.report.parent.mkdir(parents=True,exist_ok=True);args.report.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    summary={k:report[k] for k in ['validation','comparison','negative_control'] if k in report};summary['scenarios']=len(report['scenarios']);summary['report']=str(args.report) if args.report else None
    print(json.dumps(summary,ensure_ascii=False,indent=2))
    if not args.recording_only and (report['validation']['failed'] or report.get('comparison',{}).get('failed') or not report.get('negative_control',{'passed':True})['passed']):raise SystemExit(1)


if __name__=='__main__':main()
