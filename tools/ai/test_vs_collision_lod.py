"""Execute the real voxel governor; Forge/telemetry are fixtures, not a physics simulation."""
import pathlib
import shutil
import subprocess
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
PKG = 'src/main/java/com/yourname/radaraddon/vs2/'
STUBS = {
 'com/google/gson/Gson.java': '''package com.google.gson; public class Gson {
 public <T>T fromJson(java.io.Reader r,Class<T> c){return null;}
 public void toJson(Object v,java.io.Writer w){} }''',
 'com/google/gson/GsonBuilder.java': '''package com.google.gson; public class GsonBuilder {
 public GsonBuilder setPrettyPrinting(){return this;} public Gson create(){return new Gson();}}''',
 'org/apache/logging/log4j/Logger.java': '''package org.apache.logging.log4j; public class Logger {
 public void info(String x,Object... a){} public void warn(String x,Object... a){} }''',
 'org/apache/logging/log4j/LogManager.java': '''package org.apache.logging.log4j; public class LogManager {
 public static Logger getLogger(){return new Logger();}}''',
 'net/minecraftforge/fml/loading/FMLPaths.java': '''package net.minecraftforge.fml.loading;
 public class FMLPaths {public static final FMLPaths CONFIGDIR=new FMLPaths();
 public java.nio.file.Path get(){return java.nio.file.Path.of("config");}}''',
 'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server;
 public class MinecraftServer {public MinecraftServer overworld(){return this;} public long getGameTime(){return 100;}}''',
 'net/minecraftforge/server/ServerLifecycleHooks.java': '''package net.minecraftforge.server;
 public class ServerLifecycleHooks {public static net.minecraft.server.MinecraftServer getCurrentServer(){return new net.minecraft.server.MinecraftServer();}}''',
 'com/yourname/radaraddon/vs2/PhysScoreRunner.java': '''package com.yourname.radaraddon.vs2;
 public class PhysScoreRunner {public static boolean busy(){return false;} public static boolean optsAllowed(){return true;}}''',
 'com/yourname/radaraddon/vs2/PhysicsLoad.java': '''package com.yourname.radaraddon.vs2;
 public enum PhysicsLoad {OK,WARN,CRITICAL}''',
 'com/yourname/radaraddon/vs2/PhysicsLoadGovernor.java': '''package com.yourname.radaraddon.vs2;
 public class PhysicsLoadGovernor {public static PhysicsLoad load=PhysicsLoad.CRITICAL;
 public static boolean isExtremeMode(){return true;} public static double lastPhysTps(){return load==PhysicsLoad.OK?60:20;}
 public static PhysicsLoad rawLoad(){return load;}}''',
 'com/yourname/radaraddon/vs2/VSPhysicsSoftTuner.java': '''package com.yourname.radaraddon.vs2;
 public class VSPhysicsSoftTuner {public static boolean isEnabled(){return true;}}''',
 'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
 public class VS2ReflectionHelper {public static int voxels=20000;
 public static int getLoadedVoxelChunks(net.minecraft.server.MinecraftServer s){return voxels;}}''',
 'org/valkyrienskies/core/impl/config/PhysicsConfig.java': '''package org.valkyrienskies.core.impl.config;
 public class PhysicsConfig {public int lod=4096,writes;public int getLodDetail(){return lod;}
 public void setLodDetail(int n){lod=n;writes++;}}''',
 'org/valkyrienskies/core/impl/config/VSCoreConfig.java': '''package org.valkyrienskies.core.impl.config;
 public class VSCoreConfig {public static final VSCoreConfig INSTANCE=new VSCoreConfig();
 public static final Server SERVER=new Server(); public static class Server {public final PhysicsConfig physics=new PhysicsConfig();
 public PhysicsConfig getPhysics(){return physics;}}}''',
 'LodHarness.java': '''import com.yourname.radaraddon.vs2.*;
 import org.valkyrienskies.core.impl.config.VSCoreConfig;
 public class LodHarness {
 static int n; static void check(boolean v,String s){if(!v)throw new AssertionError(s);n++;}
 static void field(String k,Object v)throws Exception{var f=PhysicsVoxelGovernor.class.getDeclaredField(k);f.setAccessible(true);f.set(null,v);}
 public static void main(String[]a)throws Exception{
 field("loaded",true);field("enabled",true);var server=new net.minecraft.server.MinecraftServer();
 var c=VSCoreConfig.SERVER.physics;
 for(int lod:new int[]{4096,0,1024,16,8192,Integer.MAX_VALUE}){
  c.lod=lod;c.writes=0;PhysicsLoadGovernor.load=PhysicsLoad.CRITICAL;
  for(int tick=100;tick<401;tick+=50)PhysicsVoxelGovernor.tick(tick,server);
  check(c.lod==lod,"critical load must preserve lod="+lod+", actual="+c.lod);
  check(c.writes==0,"no transient mutation even if restored later");
  PhysicsLoadGovernor.load=PhysicsLoad.WARN;PhysicsVoxelGovernor.tick(500,server);
  check(c.lod==lod,"WARN preserves detail");
  PhysicsLoadGovernor.load=PhysicsLoad.OK;PhysicsVoxelGovernor.tick(700,server);
  check(c.lod==lod,"recovery does not restore stale detail");
 }
 c.lod=0;PhysicsVoxelGovernor.setEnabled(false);check(c.lod==0,"disabling preserves explicit user setting");
 PhysicsVoxelGovernor.setEnabled(true);check(c.lod==0,"enabling does not replace explicit user setting");
 PhysicsVoxelGovernor.resetBaseline();VS2ReflectionHelper.voxels=6000;
 for(int i=0;i<50;i++)PhysicsVoxelGovernor.tick(i*5,server);
 check(PhysicsVoxelGovernor.baselineSamples()==50,"healthy observation still learns baseline");
 check(PhysicsVoxelGovernor.baselineVoxels()==6000,"baseline value retained");
 check(!PhysicsVoxelGovernor.isVoxelElevated(),"healthy baseline not elevated");
 VS2ReflectionHelper.voxels=20000;PhysicsLoadGovernor.load=PhysicsLoad.CRITICAL;PhysicsVoxelGovernor.tick(800,server);
 check(PhysicsVoxelGovernor.isVoxelElevated(),"load telemetry still detects spike");
 check(c.lod==0&&c.writes==0,"telemetry never writes native collision setting");
 System.out.println("PASS "+n+" production-governor assertions");
 }}'''
}

def run(source):
    with tempfile.TemporaryDirectory(prefix='vs-lod-') as tmp:
        files=dict(STUBS)
        files['com/yourname/radaraddon/vs2/PhysicsVoxelGovernor.java']=source
        files['com/yourname/radaraddon/vs2/PhysicsVoxelGovernorCfg.java']=(ROOT/PKG/'PhysicsVoxelGovernorCfg.java').read_text(encoding='utf-8')
        paths=[]
        for name,body in files.items():
            p=pathlib.Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
        subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,*paths],check=True,capture_output=True)
        return subprocess.run([shutil.which('java'),'-cp',tmp,'LodHarness'],cwd=tmp,capture_output=True,text=True,encoding='utf-8',timeout=20)

if __name__=='__main__':
    r=run((ROOT/PKG/'PhysicsVoxelGovernor.java').read_text(encoding='utf-8'))
    print(r.stdout,end='');assert r.returncode==0,r.stderr
    old=subprocess.run(['git','show','8f19823c:'+PKG+'PhysicsVoxelGovernor.java'],cwd=ROOT,capture_output=True,text=True,encoding='utf-8',check=True).stdout
    r=run(old)
    assert r.returncode!=0 and 'actual=16' in r.stderr,r.stdout+r.stderr
    print('Old-code counterexample CONFIRMED: 4096 -> 16; same harness fails.')
