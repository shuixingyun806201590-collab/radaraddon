"""EO-T1: compile real TGP client classes. B 1-6 plus broken-production demos."""
from pathlib import Path
import os, shutil, subprocess, tempfile, textwrap

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'


def jdk_tools():
    javac = os.environ.get('RADAR_JAVAC') or shutil.which('javac') or r'C:\Program Files\BellSoft\LibericaJDK-17\bin\javac.exe'
    java = str(Path(javac).with_name('java.exe' if str(javac).lower().endswith('.exe') else 'java'))
    return javac, java


def write_tree(work: Path, files: dict):
    out = []
    for rel, text in files.items():
        path = work / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(textwrap.dedent(text).lstrip('\n') if text.startswith('\n') else text, encoding='utf-8')
        out.append(path)
    return out


def compile_run(work: Path, sources: list, main: str, extra=None):
    javac, java = jdk_tools()
    classes = work / 'classes'
    classes.mkdir(exist_ok=True)
    cmd = [javac, '-encoding', 'UTF-8', '-d', str(classes), *map(str, sources)]
    subprocess.run(cmd, check=True, cwd=str(work))
    run = subprocess.run([java, '-Dfile.encoding=UTF-8', '-cp', str(classes), main],
                         cwd=str(work), capture_output=True, text=True, encoding='utf-8')
    if extra is not None:
        extra.append(run)
    if run.returncode != 0:
        raise subprocess.CalledProcessError(run.returncode, [java, main], run.stdout, run.stderr)
    print(run.stdout, end='')
    return run


COMMON = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 p){return new Vec3(x+p.x,y+p.y,z+p.z);}
 public Vec3 subtract(Vec3 p){return new Vec3(x-p.x,y-p.y,z-p.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double distanceTo(Vec3 p){return subtract(p).length();}
 public double distanceToSqr(Vec3 p){return subtract(p).lengthSqr();}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
}''',
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public record BlockPos(int x,int y,int z){
 public static final BlockPos ZERO=new BlockPos(0,0,0);
 public BlockPos immutable(){return this;} public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}
}''',
    'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public record ResourceLocation(String value){
 public ResourceLocation{if(value==null||!value.contains(":"))throw new IllegalArgumentException();}
 public String toString(){return value;}
}''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
 private final Map<String,Object> m=new HashMap<>();
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){return m.get(k) instanceof Number n?n.intValue():0;}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){return m.get(k) instanceof Number n?n.longValue():0;}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){return m.get(k) instanceof Number n?n.doubleValue():0;}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){return m.get(k) instanceof String s?s:"";}
 public void putUUID(String k,UUID v){m.put(k,v);} public UUID getUUID(String k){return (UUID)m.get(k);}
 public boolean hasUUID(String k){return m.get(k) instanceof UUID;} public boolean contains(String k){return m.containsKey(k);}
}''',
    'net/minecraft/network/FriendlyByteBuf.java': '''package net.minecraft.network;
import java.util.*; import net.minecraft.core.BlockPos; import net.minecraft.nbt.CompoundTag; import net.minecraft.world.phys.Vec3;
public class FriendlyByteBuf {
 java.util.ArrayList<Object> q=new java.util.ArrayList<>(); int i;
 public FriendlyByteBuf writeBlockPos(BlockPos p){q.add(p);return this;} public BlockPos readBlockPos(){return (BlockPos)q.get(i++);}
 public FriendlyByteBuf writeUUID(java.util.UUID u){q.add(u);return this;} public java.util.UUID readUUID(){return (java.util.UUID)q.get(i++);}
 public FriendlyByteBuf writeLong(long v){q.add(v);return this;} public long readLong(){return (Long)q.get(i++);}
 public FriendlyByteBuf writeFloat(float v){q.add(v);return this;} public float readFloat(){return (Float)q.get(i++);}
 public FriendlyByteBuf writeDouble(double v){q.add(v);return this;} public double readDouble(){return (Double)q.get(i++);}
 public FriendlyByteBuf writeBoolean(boolean v){q.add(v);return this;} public boolean readBoolean(){return (Boolean)q.get(i++);}
 public FriendlyByteBuf writeVarInt(int v){q.add(v);return this;} public int readVarInt(){return (Integer)q.get(i++);}
 public FriendlyByteBuf writeEnum(Enum<?> e){q.add(e);return this;} public <T extends Enum<T>> T readEnum(Class<T> c){return c.cast(q.get(i++));}
 public FriendlyByteBuf writeUtf(String s,int max){q.add(s);return this;} public String readUtf(int max){return (String)q.get(i++);}
 public FriendlyByteBuf writeNbt(CompoundTag t){q.add(t);return this;} public CompoundTag readNbt(){return (CompoundTag)q.get(i++);}
 public void flip(){i=0;}
}''',
    'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;
public class NetworkEvent {public static class Context {public void enqueueWork(Runnable r){r.run();} public void setPacketHandled(boolean v){}
 public net.minecraft.server.level.ServerPlayer getSender(){return null;}}}''',
    'net/minecraft/server/level/ServerPlayer.java': 'package net.minecraft.server.level; public class ServerPlayer {}',
    'com/yourname/radaraddon/network/SafeClientDispatch.java': '''package com.yourname.radaraddon.network;
public final class SafeClientDispatch {public static void run(String c,String m,Class<?> t,Object a){}}''',
}


def item1_cues(work: Path, cues_src: str | None = None):
    files = {
        **COMMON,
        'net/minecraftforge/api/distmarker/Dist.java': 'package net.minecraftforge.api.distmarker; public enum Dist {CLIENT,DEDICATED_SERVER}',
        'net/minecraftforge/api/distmarker/OnlyIn.java': 'package net.minecraftforge.api.distmarker; public @interface OnlyIn { Dist value(); }',
        'net/minecraft/sounds/SoundSource.java': 'package net.minecraft.sounds; public enum SoundSource {PLAYERS}',
        'net/minecraft/sounds/SoundEvent.java': 'package net.minecraft.sounds; public class SoundEvent {public final String id; public SoundEvent(String id){this.id=id;}}',
        'net/minecraft/core/Holder.java': 'package net.minecraft.core; public class Holder<T>{public final T v; public Holder(T v){this.v=v;} public T get(){return v;}}',
        'net/minecraft/sounds/SoundEvents.java': '''package net.minecraft.sounds;
import net.minecraft.core.Holder;
public class SoundEvents {
 public static final SoundEvent EXPERIENCE_ORB_PICKUP=new SoundEvent("lock");
 public static final Holder<SoundEvent> NOTE_BLOCK_BASS=new Holder<>(new SoundEvent("bass"));
 public static final Holder<SoundEvent> UI_BUTTON_CLICK=new Holder<>(new SoundEvent("click"));
}''',
        'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
import net.minecraft.sounds.*;
public class Minecraft {
 public static final Minecraft MC=new Minecraft(); public Player player=new Player();
 public static Minecraft getInstance(){return MC;}
 public static class Player {
  public static final java.util.List<String> heard=new java.util.ArrayList<>();
  public void playNotifySound(SoundEvent e,SoundSource s,float v,float p){heard.add(e.id+":"+p);}
 }
}''',
        'com/yourname/radaraddon/client/eo/EoClientSession.java': '''package com.yourname.radaraddon.client.eo;
import com.yourname.radaraddon.eo.net.EoStatePacket;
public final class EoClientSession {public static EoStatePacket STATE; public static EoStatePacket state(){return STATE;}}''',
        'com/yourname/radaraddon/client/eo/EoTgpClientConfig.java': '''package com.yourname.radaraddon.client.eo;
public final class EoTgpClientConfig {public static boolean on=true; public static boolean cues(){return on;}}''',
        'com/yourname/radaraddon/eo/net/EoStatePacket.java': '''package com.yourname.radaraddon.eo.net;
public class EoStatePacket {public String trackState; public boolean laser;
 public EoStatePacket(String t,boolean l){trackState=t;laser=l;}}''',
        'CuesProbe.java': '''
import com.yourname.radaraddon.client.eo.*;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import net.minecraft.client.Minecraft;
public class CuesProbe {
 static int n; static void check(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
 static void tick(String track,boolean laser){EoClientSession.STATE=new EoStatePacket(track,laser); EoTgpCues.tick();}
 public static void main(String[] a){
  Minecraft.Player.heard.clear(); EoTgpCues.reset(); EoTgpClientConfig.on=true;
  tick("IDLE",false); tick("TRACKING",false);
  check(Minecraft.Player.heard.size()==1,"IDLE to TRACKING plays once");
  for(int i=0;i<10;i++) tick("TRACKING",false);
  check(Minecraft.Player.heard.size()==1,"TRACKING does not repeat");
  tick("MEMORY",false);
  check(Minecraft.Player.heard.size()==2 && Minecraft.Player.heard.get(1).startsWith("bass"),"TRACKING to MEMORY plays low");
  tick("MEMORY",true); tick("MEMORY",false);
  check(Minecraft.Player.heard.size()==4,"laser on and off each play once");
  Minecraft.Player.heard.clear(); EoTgpCues.reset(); EoTgpClientConfig.on=false;
  tick("IDLE",false); tick("TRACKING",false); tick("MEMORY",false); tick("MEMORY",true); tick("MEMORY",false);
  check(Minecraft.Player.heard.isEmpty(),"cues=false is silent");
  System.out.println("tgp cues: "+n+" checks passed");
 }
}''',
    }
    src = cues_src or (JAVA / (P + 'client/eo/EoTgpCues.java')).read_text(encoding='utf-8')
    cues_path = work / P / 'client/eo/EoTgpCues.java'
    cues_path.parent.mkdir(parents=True, exist_ok=True)
    cues_path.write_text(src, encoding='utf-8')
    written = write_tree(work, files)
    compile_run(work, written + [cues_path], 'CuesProbe')


def item2_config(work: Path, config_src: str | None = None):
    files = {
        'net/minecraftforge/common/ForgeConfigSpec.java': '''package net.minecraftforge.common;
public class ForgeConfigSpec {
 public boolean loaded=true; public boolean isLoaded(){return loaded;}
 public static class Builder {
  public Builder push(String s){return this;} public Builder pop(){return this;} public Builder comment(String c){return this;}
  public BooleanValue define(String k,boolean v){return new BooleanValue(v);}
  public DoubleValue defineInRange(String k,double v,double lo,double hi){return new DoubleValue(v);}
  public ForgeConfigSpec build(){return new ForgeConfigSpec();}
 }
 public static class BooleanValue {boolean v; BooleanValue(boolean v){this.v=v;} public boolean get(){return v;} public void set(boolean x){v=x;}}
 public static class DoubleValue {double v; DoubleValue(double v){this.v=v;} public Double get(){return v;} public void set(double x){v=x;}}
}''',
        'com/yourname/radaraddon/client/eo/EoTgpHud.java': '''package com.yourname.radaraddon.client.eo;
public final class EoTgpHud {static boolean full; public static void setFull(boolean v){full=v;} public static boolean full(){return full;}}''',
        'com/yourname/radaraddon/client/LaserPodFlirEffects.java': '''package com.yourname.radaraddon.client;
public final class LaserPodFlirEffects {static boolean black; public static void setBlackHot(boolean v){black=v;} public static boolean isBlackHot(){return black;}}''',
        'com/yourname/radaraddon/client/LaserPodClientController.java': '''package com.yourname.radaraddon.client;
public final class LaserPodClientController {
 static float slew=1; public static void setSlewSensitivity(float v){slew=v;} public static float getSlewSensitivity(){return slew;}
}''',
        'ConfigProbe.java': '''
import com.yourname.radaraddon.client.eo.*;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
public class ConfigProbe {
 static int n; static void check(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
 static void applyTgpPrefs(){
  EoTgpHud.setFull(EoTgpClientConfig.fullHud());
  LaserPodFlirEffects.setBlackHot(EoTgpClientConfig.blackHot());
  LaserPodClientController.setSlewSensitivity(EoTgpClientConfig.slewSensMul());
 }
 public static void main(String[] a){
  check(!EoTgpClientConfig.fullHud() && !EoTgpClientConfig.blackHot(),"G2 defaults off");
  check(Math.abs(EoTgpClientConfig.slewSensMul()-1.0f)<1e-6 && EoTgpClientConfig.cues(),"G2 slew 1 and cues on");
  EoTgpClientConfig.setFullHud(true); EoTgpClientConfig.setBlackHot(true);
  EoTgpClientConfig.setSlewSensMul(1.75f); EoTgpClientConfig.CUES.set(false);
  check(EoTgpClientConfig.fullHud() && EoTgpClientConfig.blackHot(),"reload full/black");
  check(Math.abs(EoTgpClientConfig.slewSensMul()-1.75f)<1e-5 && !EoTgpClientConfig.cues(),"reload slew/cues");
  applyTgpPrefs();
  check(EoTgpHud.full() && LaserPodFlirEffects.isBlackHot() && Math.abs(LaserPodClientController.getSlewSensitivity()-1.75f)<1e-5,
       "enter applies the stored values");
  System.out.println("tgp config: "+n+" checks passed");
 }
}''',
    }
    src = config_src or (JAVA / (P + 'client/eo/EoTgpClientConfig.java')).read_text(encoding='utf-8')
    cfg_path = work / P / 'client/eo/EoTgpClientConfig.java'
    cfg_path.parent.mkdir(parents=True, exist_ok=True)
    cfg_path.write_text(src, encoding='utf-8')
    written = write_tree(work, files)
    compile_run(work, written + [cfg_path], 'ConfigProbe')


def item3_laser(work: Path, mutate: str | None = None):
    hud = (JAVA / (P + 'client/eo/EoTgpHud.java')).read_text(encoding='utf-8')
    start = hud.index('private static int laserSeconds(')
    depth = 0
    i = hud.index('{', start)
    end = i
    while True:
        if hud[end] == '{':
            depth += 1
        elif hud[end] == '}':
            depth -= 1
            if depth == 0:
                end += 1
                break
        end += 1
    line_start = hud.index("String line = EoTgpText.range(range);")
    line_end = hud.index("centered(g, font, line, L.cx, L.rangeY", line_start)
    range_line = hud[line_start:line_end]
    assert "bottom(g, font, L, track, ballistic);" in hud
    method = hud[start:end].replace('private static int laserSeconds', 'static int laserSeconds')
    if mutate == 'no-reset':
        method = method.replace('laserWasOn = false;', '/* keep was-on */;', 1)
        method = method.replace('laserOnNanos = 0L;', '/* keep nanos */;', 1)
    files = {
        'com/yourname/radaraddon/client/eo/EoTgpText.java': (JAVA / (P + 'client/eo/EoTgpText.java')).read_text(encoding='utf-8'),
        'LaserProbe.java': f'''
import com.yourname.radaraddon.client.eo.EoTgpText;
import java.util.Locale;
public class LaserProbe {{
 static class LaserTargetingPodBlockEntity {{ static final int MAX_LASE_RANGE=5000; }}
 static class EoWeapons {{ static double tofSpeedSelected(Object slots,int sel){{return 70;}} }}
 static String rangeLine(boolean ballistic) {{
  Object slots=null; int sel=0; double range=170;
  {range_line}
  return line;
 }}
 static int n; static void check(boolean c,String m){{n++; if(!c) throw new AssertionError(m);}}
 static long laserOnNanos; static boolean laserWasOn;
 {method}
 public static void main(String[] a){{
  check(!rangeLine(true).contains("TOF") && rangeLine(true).contains("170"),"CCIP and rocket sights own their flight time");
  check(rangeLine(false).contains("TOF 2.4"),"guided sight retains line-of-sight estimate");
  long t0=1_000_000_000L;
  check(laserSeconds(false,t0)==0,"off is zero");
  check(laserSeconds(true,t0)==0,"rising edge starts at 0");
  check(laserSeconds(true,t0+3_000_000_000L)==3,"on for 3s shows 3");
  check(laserSeconds(false,t0+4_000_000_000L)==0,"falling edge clears");
  check(laserSeconds(true,t0+5_000_000_000L)==0,"second on starts at 0");
  check(laserSeconds(true,t0+7_000_000_000L)==2,"second on elapsed");
  System.out.println("tgp laserSeconds: "+n+" checks passed");
 }}
}}
''',
    }
    written = write_tree(work, files)
    compile_run(work, written + [JAVA / (P + 'client/eo/EoCameraMath.java'), JAVA / (P + 'client/eo/EoAngles.java')], 'LaserProbe')


def item4_aim(work: Path, mutate: str | None = None):
    session = (JAVA / (P + 'client/eo/EoClientSession.java')).read_text(encoding='utf-8')
    if mutate == 'old-aim':
        session = session.replace('EoAction.AIM_WORLD', 'EoAction.AIM')
    files = {
        **{k: COMMON[k] for k in (
            'net/minecraft/world/phys/Vec3.java',
            'net/minecraft/core/BlockPos.java',
        )},
        'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
public class Minecraft {public static final Minecraft MC=new Minecraft(); public Object connection=new Object();
 public static Minecraft getInstance(){return MC;} public Object getConnection(){return connection;}}''',
        'com/yourname/radaraddon/eo/net/EoNetwork.java': '''package com.yourname.radaraddon.eo.net;
public class EoNetwork {public static final java.util.List<Object> sent=new java.util.ArrayList<>(); public static void send(Object p){sent.add(p);}}''',
        'com/yourname/radaraddon/eo/net/EoIntentPacket.java': '''package com.yourname.radaraddon.eo.net;
public record EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
 float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source,net.minecraft.world.phys.Vec3 point){
 public static final int BEGIN_SUBVIEW=1,BEGIN_FLIGHT_SUBVIEW=2,AIM_SLEWING=1;
 public EoIntentPacket(net.minecraft.core.BlockPos pos,java.util.UUID session,long sequence,EoAction action,
  float yaw,float pitch,float zoom,int mode,int code,int group,java.util.UUID source){
  this(pos,session,sequence,action,yaw,pitch,zoom,mode,code,group,source,null);}}''',
        'com/yourname/radaraddon/eo/net/EoTvIntentPacket.java': '''package com.yourname.radaraddon.eo.net;
public record EoTvIntentPacket(java.util.UUID missile,java.util.UUID session,long sequence,boolean begin,boolean clear,net.minecraft.world.phys.Vec3 direction){}''',
        'com/yourname/radaraddon/eo/net/EoFlightPacket.java': 'package com.yourname.radaraddon.eo.net; public record EoFlightPacket(java.util.UUID missile,int mode){}',
        'com/yourname/radaraddon/eo/net/EoStatePacket.java': '''package com.yourname.radaraddon.eo.net;
public class EoStatePacket {
 public net.minecraft.core.BlockPos pos; public java.util.UUID session,selectedSource; public long ackSeq,tick;
 public int seekerMode,laserCode=1688,group;
 public EoStatePacket(net.minecraft.core.BlockPos p,java.util.UUID s,long ack,long tick){pos=p;session=s;ackSeq=ack;this.tick=tick;}
}''',
        'AimProbe.java': '''
import com.yourname.radaraddon.client.eo.EoClientSession;
import com.yourname.radaraddon.eo.net.*;
import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3;
public class AimProbe {
 static int n; static void check(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
 static EoIntentPacket last(){return (EoIntentPacket)EoNetwork.sent.get(EoNetwork.sent.size()-1);}
 public static void main(String[] a){
  var pos=new BlockPos(1,2,3);
  EoClientSession.begin(pos); var id=EoClientSession.sessionId();
  EoClientSession.receive(new EoStatePacket(pos,id,-1,1));
  EoClientSession.sendAimWorld(12,-4,.28f,false,new Vec3(8,9,10));
  EoIntentPacket with=last();
  check(with.action()==EoAction.AIM_WORLD && with.point()!=null && with.point().x==8,"held point is AIM_WORLD");
  check((with.mode()&EoIntentPacket.AIM_SLEWING)==0,"not slewing omits AIM_SLEWING");
  EoClientSession.sendAimWorld(12,-4,.28f,true,null);
  EoIntentPacket slew=last();
  check(slew.action()==EoAction.AIM_WORLD && slew.point()==null && (slew.mode()&EoIntentPacket.AIM_SLEWING)!=0,"no point uses world angles and slew bit");
  boolean worldAim=false;
  for(Object o:EoNetwork.sent) if(o instanceof EoIntentPacket p && p.action()==EoAction.AIM) worldAim=true;
  check(!worldAim,"sendAimWorld never emits old AIM");
  System.out.println("tgp aimWorld: "+n+" checks passed");
  System.out.println("AIM_WORLD probe covers world aiming. Relative gimbal input retains AIM.");
 }
}''',
    }
    sess_path = work / P / 'client/eo/EoClientSession.java'
    sess_path.parent.mkdir(parents=True, exist_ok=True)
    sess_path.write_text(session, encoding='utf-8')
    written = write_tree(work, files)
    compile_run(work, written + [sess_path, JAVA / (P + 'eo/net/EoAction.java')], 'AimProbe')


def item5_packets(work: Path, mutate: str | None = None):
    intent = (JAVA / (P + 'eo/net/EoIntentPacket.java')).read_text(encoding='utf-8')
    state = (JAVA / (P + 'eo/net/EoStatePacket.java')).read_text(encoding='utf-8')
    if mutate == 'drop-field':
        intent = intent.replace(
            'b.writeBoolean(p.point != null);\n        if (p.point != null) { b.writeDouble(p.point.x); b.writeDouble(p.point.y); b.writeDouble(p.point.z); }',
            'b.writeBoolean(false);')
    files = {
        **COMMON,
        'com/yourname/radaraddon/eo/EoStations.java': '''package com.yourname.radaraddon.eo;
public final class EoStations {
 public static void handle(net.minecraft.server.level.ServerPlayer p, com.yourname.radaraddon.eo.net.EoIntentPacket i){}
}''',
        'PacketProbe.java': '''
import java.util.*;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
import net.minecraft.core.BlockPos; import net.minecraft.network.FriendlyByteBuf; import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
public class PacketProbe {
 static int n; static void check(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
 static void same(Vec3 a,Vec3 b,String m){check((a==null&&b==null)||(a!=null&&b!=null&&a.x==b.x&&a.y==b.y&&a.z==b.z),m);}
 public static void main(String[] a){
  var pos=new BlockPos(4,5,6); var sid=new UUID(1,2); var src=new UUID(3,4);
  var with=new EoIntentPacket(pos,sid,9,EoAction.AIM_WORLD,1f,2f,.28f,EoIntentPacket.AIM_SLEWING,1688,2,src,new Vec3(7,8,9));
  var buf=new FriendlyByteBuf(); EoIntentPacket.encode(with,buf); buf.flip();
  var back=EoIntentPacket.decode(buf);
  check(back.pos().equals(pos)&&back.session().equals(sid)&&back.sequence()==9&&back.action()==EoAction.AIM_WORLD,"intent meta");
  check(back.yaw()==1f&&back.pitch()==2f&&back.zoom()==.28f&&back.mode()==1&&back.code()==1688&&back.group()==2,"intent numbers");
  check(back.source().equals(src)&&back.point().z==9,"intent source/point");
  var none=new EoIntentPacket(pos,sid,1,EoAction.TRACK,0,0,1,0,1,0,null);
  buf=new FriendlyByteBuf(); EoIntentPacket.encode(none,buf); buf.flip();
  var nback=EoIntentPacket.decode(buf);
  check(nback.point()==null&&nback.source()==null&&nback.action()==EoAction.TRACK,"intent without point");
  var dim=new ResourceLocation("minecraft:overworld");
  var tgt=OpticalTargetRef.ship(dim,8,new Vec3(1,2,3));
  List<UUID> zero=List.of();
  var st=new EoStatePacket(pos,sid,3,40,"TRACKING",true,"可发射","",new Vec3(1,2,3),tgt,0,1,1688,2,src,zero,new Vec3(9,9,9));
  buf=new FriendlyByteBuf(); EoStatePacket.encode(st,buf); buf.flip();
  var sb=EoStatePacket.decode(buf);
  check(sb.trackState.equals("TRACKING")&&sb.laser&&sb.ackSeq==3&&sb.tick==40&&sb.laserCode==1688,"state meta");
  same(sb.aim,st.aim,"aim"); same(sb.gps,st.gps,"gps");
  check(sb.target.shipId()==8&&sb.selectedSource.equals(src)&&sb.sources.isEmpty(),"state target/source");
  var st2=new EoStatePacket(pos,sid,0,1,"SEARCHING",false,"","",Vec3.ZERO,null,0,0,1,0,null,zero,null);
  buf=new FriendlyByteBuf(); EoStatePacket.encode(st2,buf); buf.flip();
  var sb2=EoStatePacket.decode(buf);
  check(sb2.gps==null&&sb2.target==null&&sb2.selectedSource==null,"state without gps");
  List<UUID> many=new ArrayList<>(); for(int i=0;i<32;i++) many.add(new UUID(0,i));
  var st3=new EoStatePacket(pos,sid,0,1,"A",false,"","",Vec3.ZERO,null,0,0,1,0,null,many,null);
  buf=new FriendlyByteBuf(); EoStatePacket.encode(st3,buf); buf.flip();
  check(EoStatePacket.decode(buf).sources.size()==32,"sources 32");
  buf=new FriendlyByteBuf(); buf.writeBlockPos(pos); buf.writeUUID(sid); buf.writeLong(0); buf.writeLong(1);
  buf.writeUtf("A",32); buf.writeBoolean(false); buf.writeUtf("",64); buf.writeUtf("",256);
  buf.writeDouble(0);buf.writeDouble(0);buf.writeDouble(0); buf.writeNbt(new net.minecraft.nbt.CompoundTag());
  buf.writeVarInt(0);buf.writeVarInt(0);buf.writeVarInt(1);buf.writeVarInt(0); buf.writeBoolean(false);
  buf.writeVarInt(33); buf.flip();
  boolean threw=false; try{EoStatePacket.decode(buf);}catch(IllegalArgumentException e){threw=true;}
  check(threw,"sources 33 throws");
  System.out.println("tgp packets: "+n+" checks passed");
 }
}''',
    }
    intent_path = work / P / 'eo/net/EoIntentPacket.java'
    state_path = work / P / 'eo/net/EoStatePacket.java'
    intent_path.parent.mkdir(parents=True, exist_ok=True)
    intent_path.write_text(intent, encoding='utf-8')
    state_path.write_text(state, encoding='utf-8')
    written = write_tree(work, files)
    compile_run(work, written + [
        intent_path, state_path,
        JAVA / (P + 'eo/net/EoAction.java'),
        JAVA / (P + 'eo/OpticalTargetKind.java'),
        JAVA / (P + 'eo/OpticalTargetRef.java'),
        JAVA / (P + 'eo/OpticalTargetCodec.java'),
    ], 'PacketProbe')


def item6_follow(work: Path, mutate: str | None = None):
    follow = (JAVA / (P + 'client/eo/EoTrackFollow.java')).read_text(encoding='utf-8')
    if mutate == 'memory-live':
        guarded = 'fresh && "TRACKING".equals(state.trackState) ? live(mc, state.target, partial, entityNumber, centre) : null'
        if follow.count(guarded) != 1:
            raise RuntimeError('MEMORY mutation no longer matches the production live-point guard')
        follow = follow.replace(guarded, 'live(mc, state.target, partial, entityNumber, centre)')
    files = {
        **{k: COMMON[k] for k in (
            'net/minecraft/world/phys/Vec3.java',
            'net/minecraft/resources/ResourceLocation.java',
            'net/minecraft/nbt/CompoundTag.java',
        )},
        'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
import java.util.UUID; import net.minecraft.world.phys.Vec3;
public class Entity {
 public UUID id; public int nid; public Vec3 pos=Vec3.ZERO;
 public UUID getUUID(){return id;} public int getId(){return nid;} public boolean isAlive(){return true;}
 public Vec3 getPosition(float p){return pos;} public float getBbWidth(){return 2;} public float getBbHeight(){return 2;}
 public Vec3 position(){return pos;}
 public net.minecraft.world.phys.AABB getBoundingBox(){
  return new net.minecraft.world.phys.AABB(pos.add(new Vec3(0,getBbHeight()/2,0)));
 }
}''',
        'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
import net.minecraft.resources.ResourceLocation; import net.minecraft.world.entity.Entity;
public class Level {
 public ResourceLocation dim=new ResourceLocation("minecraft:overworld");
 public java.util.List<Entity> all=new java.util.ArrayList<>();
 public ResourceKey dimension(){return new ResourceKey(dim);}
 public Entity getEntity(int id){for(Entity e:all) if(e.getId()==id) return e; return null;}
 public java.lang.Iterable<Entity> entitiesForRendering(){return all;}
 public static class ResourceKey {ResourceLocation loc; ResourceKey(ResourceLocation l){loc=l;} public ResourceLocation location(){return loc;}}
}''',
        'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
public class Minecraft {public net.minecraft.world.level.Level level=new net.minecraft.world.level.Level();}''',
        'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public record AABB(Vec3 getCenter) {
 public double getXsize(){return 4;} public double getYsize(){return 4;} public double getZsize(){return 4;}
}''',
        'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
public final class VsPhysics {
 public static Object shipById(net.minecraft.world.level.Level l,long id){return id==42?new Object():null;}
 public static net.minecraft.world.phys.AABB worldBounds(Object s){return null;}
 public static net.minecraft.world.phys.AABB localBounds(Object s){
  return s==null?null:new net.minecraft.world.phys.AABB(new net.minecraft.world.phys.Vec3(4,5,6));
 }
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean r){return p;}
}''',
        'com/yourname/radaraddon/eo/net/EoStatePacket.java': '''package com.yourname.radaraddon.eo.net;
import com.yourname.radaraddon.eo.OpticalTargetRef; import net.minecraft.world.phys.Vec3;
public class EoStatePacket {public Vec3 aim; public OpticalTargetRef target; public String trackState;
 public EoStatePacket(String t,Vec3 aim,OpticalTargetRef target){trackState=t;this.aim=aim;this.target=target;}}''',
        'FollowProbe.java': '''
package com.yourname.radaraddon.client.eo;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import net.minecraft.client.Minecraft; import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity; import net.minecraft.world.phys.Vec3;
public class FollowProbe {
 static int n; static void check(boolean c,String m){n++; if(!c) throw new AssertionError(m);}
 public static void main(String[] a){
  var mc=new Minecraft(); var e=new Entity(); e.id=java.util.UUID.randomUUID(); e.nid=7; e.pos=new Vec3(10,20,30); mc.level.all.add(e);
  var tgt=OpticalTargetRef.entity(new ResourceLocation("minecraft:overworld"),e.id,new Vec3(0,1,0));
  var aim=new Vec3(0,0,0);
  EoTrackFollow.reset();
  Vec3 live=EoTrackFollow.point(mc,new EoStatePacket("TRACKING",aim,tgt),true,0);
  check(live!=null && live.x==10 && live.y==21 && live.z==30,"fresh TRACKING uses interpolated entity");
  e.pos=new Vec3(100,0,0);
  Vec3 mem=EoTrackFollow.point(mc,new EoStatePacket("MEMORY",aim,tgt),true,0);
  check(mem!=null && !(mem.x==100 && mem.y==1 && mem.z==0),"MEMORY does not snap to live entity");
  EoTrackFollow.reset();
  Vec3 acq=EoTrackFollow.point(mc,new EoStatePacket("ACQUIRING",aim,tgt),true,0);
  check(acq!=null && acq.x==0 && acq.y==0 && acq.z==0,"ACQUIRING eases to server aim, not live");
  var dim=mc.level.dimension().location();
  var offset=OpticalTargetRef.entity(dim,e.id,new Vec3(1,0,1));
  var entityState=new EoStatePacket("TRACKING",aim,offset);
  Vec3 body=EoTrackFollow.flightPoint(mc,entityState,true,0,e.nid,true);
  check(body!=null && body.x==100 && body.y==1 && body.z==0,"flight camera can follow bounding-box centre");
  var hull=OpticalTargetRef.ship(dim,42,new Vec3(7,8,9));
  var shipState=new EoStatePacket("TRACKING",aim,hull);
  Vec3 centre=EoTrackFollow.flightPoint(mc,shipState,true,0,-1,true);
  check(centre!=null && centre.x==4 && centre.y==5 && centre.z==6,"flight ship centre uses local bounds");
  Vec3 surface=EoTrackFollow.point(mc,shipState,true,0);
  check(surface!=null && surface.x==7 && surface.y==8 && surface.z==9,"native view preserves selected surface");
  System.out.println("tgp follow: "+n+" checks passed");
 }
}''',
    }
    fol_path = work / P / 'client/eo/EoTrackFollow.java'
    fol_path.parent.mkdir(parents=True, exist_ok=True)
    fol_path.write_text(follow, encoding='utf-8')
    written = write_tree(work, files)
    compile_run(work, written + [
        fol_path,
        JAVA / (P + 'client/eo/EoCameraMath.java'),
        JAVA / (P + 'client/eo/EoAngles.java'),
        JAVA / (P + 'eo/OpticalTargetKind.java'),
        JAVA / (P + 'eo/OpticalTargetRef.java'),
    ], 'com.yourname.radaraddon.client.eo.FollowProbe')


def expect_fail(label, fn):
    try:
        fn()
    except subprocess.CalledProcessError as e:
        err = (e.stderr or '') + (e.stdout or '')
        print('demo:', label)
        print(err[-1500:])
        if 'AssertionError' not in err and 'Exception' not in err:
            raise RuntimeError(label + ' failed without assertion: ' + err[-500:])
        return
    raise AssertionError('demo unexpectedly passed: ' + label)


def main():
    with tempfile.TemporaryDirectory(prefix='eo-tgp-cues-') as t:
        item1_cues(Path(t))
    with tempfile.TemporaryDirectory(prefix='eo-tgp-cfg-') as t:
        item2_config(Path(t))
    with tempfile.TemporaryDirectory(prefix='eo-tgp-lsr-') as t:
        item3_laser(Path(t))
    with tempfile.TemporaryDirectory(prefix='eo-tgp-aim-') as t:
        item4_aim(Path(t))
    with tempfile.TemporaryDirectory(prefix='eo-tgp-pkt-') as t:
        item5_packets(Path(t))
    with tempfile.TemporaryDirectory(prefix='eo-tgp-fol-') as t:
        item6_follow(Path(t))
    expect_fail('cues repeat', lambda: item1_cues(Path(tempfile.mkdtemp(prefix='demo-cues-')),
        (JAVA / (P + 'client/eo/EoTgpCues.java')).read_text(encoding='utf-8').replace(
            'if ("TRACKING".equals(track) && !"TRACKING".equals(lastTrack))',
            'if ("TRACKING".equals(track))')))
    expect_fail('config does not save', lambda: item2_config(Path(tempfile.mkdtemp(prefix='demo-cfg-')),
        (JAVA / (P + 'client/eo/EoTgpClientConfig.java')).read_text(encoding='utf-8').replace(
            'if (loaded()) FULL_HUD.set(value);', 'if (loaded()) { /* drop */ }')))
    expect_fail('laser seconds not cleared', lambda: item3_laser(Path(tempfile.mkdtemp(prefix='demo-lsr-')), 'no-reset'))
    expect_fail('sendAimWorld emits AIM', lambda: item4_aim(Path(tempfile.mkdtemp(prefix='demo-aim-')), 'old-aim'))
    expect_fail('encode drops point', lambda: item5_packets(Path(tempfile.mkdtemp(prefix='demo-pkt-')), 'drop-field'))
    expect_fail('MEMORY sticks to live', lambda: item6_follow(Path(tempfile.mkdtemp(prefix='demo-fol-')), 'memory-live'))
    print('EO TGP client: B1-6 passed; six broken-production demos failed as required')


if __name__ == '__main__':
    main()
