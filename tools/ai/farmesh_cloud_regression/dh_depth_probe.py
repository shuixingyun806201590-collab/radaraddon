#!/usr/bin/env python3
"""Run the production DH depth bridge against explicit Java boundary fixtures.

The legacy/modern RenderUtil fixtures model the incompatible signatures verified
in the old source and official DH 3.2.0 jar. Depth readiness never consults them:
actual current-pass planes belong to DhGroundDhCoverage. The independent curve
estimate may read the far plane before capture, without making depth ready.
These tests exercise the real production implementation, not a Python copy.
They do NOT prove a DH/Forge render
hook fires, nor do they run an OpenGL context or Minecraft.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
RELATIVE = 'src/main/java/com/yourname/radaraddon/dhground/client/DhGroundMeshDh.java'

STUBS = {
'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod {public static final Log LOGGER=new Log();
 public static class Log {public int warnings; public void warn(String s,Object... args){warnings++;}}}''',
'net/minecraftforge/fml/ModList.java': '''package net.minecraftforge.fml;
public class ModList {public static boolean loaded=true; private static final ModList INSTANCE=new ModList();
 public static ModList get(){return INSTANCE;} public boolean isLoaded(String id){return loaded;}}''',
'com/mojang/blaze3d/pipeline/RenderTarget.java': '''package com.mojang.blaze3d.pipeline;
public class RenderTarget {public int frameBufferId=1,width=16,height=16;
 public int getColorTextureId(){return 2;} public int getDepthTextureId(){return 3;}}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
import com.mojang.blaze3d.pipeline.RenderTarget;
public class Minecraft {private static final Minecraft INSTANCE=new Minecraft(); public Object level=new Object();
 public static Minecraft getInstance(){return INSTANCE;} public RenderTarget getMainRenderTarget(){return new RenderTarget();}}''',
'com/seibel/distanthorizons/api/DhApi.java': '''package com.seibel.distanthorizons.api;
public class DhApi {public static class Delayed {public static Object renderProxy,configs;}}''',
'com/seibel/distanthorizons/api/interfaces/config/IDhApiConfig.java': '''package com.seibel.distanthorizons.api.interfaces.config;
public interface IDhApiConfig {Object graphics();}''',
'com/seibel/distanthorizons/api/interfaces/config/client/IDhApiGraphicsConfig.java': '''package com.seibel.distanthorizons.api.interfaces.config.client;
public interface IDhApiGraphicsConfig {Object renderingEnabled();}''',
'com/seibel/distanthorizons/api/interfaces/config/IDhApiConfigValue.java': '''package com.seibel.distanthorizons.api.interfaces.config;
public interface IDhApiConfigValue {Object getValue();}''',
'com/yourname/radaraddon/dhground/client/DhGroundDhCoverage.java': '''package com.yourname.radaraddon.dhground.client;
import net.minecraft.client.Minecraft;
public class DhGroundDhCoverage {public static boolean captured; public static Object world; public static float near,far;
 public static boolean hasFrame(){return captured&&world!=null&&world==Minecraft.getInstance().level;}
 public static float nearPlane(){return hasFrame()?near:0;} public static float farPlane(){return hasFrame()?far:0;}
 public static void capture(float n,float f){captured=true;world=Minecraft.getInstance().level;near=n;far=f;}
 public static void beginFrame(){captured=false;near=far=0;} public static String status(){return "fixture capture";}}''',
'com/yourname/radaraddon/dhground/client/DhGroundDhCoverageTexture.java': '''package com.yourname.radaraddon.dhground.client;
public class DhGroundDhCoverageTexture {public static String status(){return "fixture atlas";}}''',
'org/lwjgl/opengl/GL11.java': '''package org.lwjgl.opengl;
public class GL11 {
 public static final int GL_VIEWPORT=1,GL_DEPTH_WRITEMASK=2,GL_SCISSOR_TEST=3,GL_DEPTH_CLEAR_VALUE=4,GL_DEPTH_BUFFER_BIT=5,GL_TEXTURE_2D=6;
 public static int glGetInteger(int p){return 0;} public static void glGetIntegerv(int p,int[] a){}
 public static boolean glGetBoolean(int p){return true;} public static boolean glIsEnabled(int p){return false;}
 public static double glGetDouble(int p){return 1;} public static void glDepthMask(boolean p){}
 public static void glDisable(int p){} public static void glEnable(int p){} public static void glClearDepth(double p){}
 public static void glClear(int p){} public static void glViewport(int x,int y,int w,int h){}
}''',
'org/lwjgl/opengl/GL30.java': '''package org.lwjgl.opengl;
public class GL30 {
 public static final int GL_DRAW_FRAMEBUFFER_BINDING=1,GL_READ_FRAMEBUFFER_BINDING=2,GL_RENDERBUFFER_BINDING=3,
 GL_READ_FRAMEBUFFER=4,GL_DRAW_FRAMEBUFFER=5,GL_RENDERBUFFER=6,GL_DEPTH_COMPONENT24=7,GL_FRAMEBUFFER=8,
 GL_COLOR_ATTACHMENT0=9,GL_DEPTH_ATTACHMENT=10,GL_FRAMEBUFFER_COMPLETE=11;
 public static int glGenFramebuffers(){return 1;} public static int glGenRenderbuffers(){return 2;}
 public static void glBindRenderbuffer(int a,int b){} public static void glRenderbufferStorage(int a,int b,int c,int d){}
 public static void glBindFramebuffer(int a,int b){} public static void glFramebufferTexture2D(int a,int b,int c,int d,int e){}
 public static void glFramebufferRenderbuffer(int a,int b,int c,int d){} public static int glCheckFramebufferStatus(int a){return GL_FRAMEBUFFER_COMPLETE;}
}''',
'com/yourname/radaraddon/dhground/client/DhDepthProbe.java': '''package com.yourname.radaraddon.dhground.client;
import com.seibel.distanthorizons.api.DhApi;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;
import com.seibel.distanthorizons.core.util.RenderUtil;
public class DhDepthProbe {
 static int assertions;
 static void check(boolean b,String m){assertions++;if(!b)throw new AssertionError(m);}
 static boolean owns(){try{return (Boolean)DhGroundMeshDh.class.getDeclaredMethod("ownershipRequired").invoke(null);}
  catch(ReflectiveOperationException e){throw new AssertionError(e);}}
 static float geometry(){try{return (Float)DhGroundMeshDh.class.getDeclaredMethod("geometryReach").invoke(null);}
  catch(ReflectiveOperationException e){throw new AssertionError(e);}}
 static void absent(String reason){check(!DhGroundMeshDh.ready(.5f),reason);check(DhGroundMeshDh.depthTex==0&&DhGroundMeshDh.near==0&&DhGroundMeshDh.far==0,reason+" clears stale values");}
 static void present(int id,float n,float f,String reason){check(DhGroundMeshDh.ready(.5f),reason);check(DhGroundMeshDh.depthTex==id&&DhGroundMeshDh.near==n&&DhGroundMeshDh.far==f,reason+" exact pass parameters");}
 public static class Result {public boolean success; public Object payload; Result(boolean s,Object p){success=s;payload=p;}}
 public static class OtherResult {public boolean success=true;public Object payload=41;}
 public static class Proxy {public int calls;public boolean fail;public Object value=new Result(true,19);
  public Object getDhDepthTextureId(){calls++;if(fail)throw new IllegalStateException("not ready yet");return value;}}
 public static class IntegerProxy {public Integer getDhDepthTextureId(){return 23;}}
 public static class MissingMethod {}
 public static class Config implements com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig {
  public Object value; public boolean fail; public Object graphics(){if(fail)throw new IllegalStateException("not ready");return value;}}
 public static class Graphics implements com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig {
  public Object value; public Object renderingEnabled(){return value;}}
 private static class Value implements com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue {
  public Object value=true; public int writes; public Object getValue(){return value;}
  public void setValue(Object v){writes++;throw new AssertionError("read-only bridge");}}
 public static void main(String[] args){
  Proxy p=new Proxy();DhApi.Delayed.renderProxy=p;DhGroundDhCoverage.beginFrame();
  absent("previous-frame API texture is not a current observation");check(p.calls==0,"do not query stale API before capture");
  float expectedGeometry=args[0].equals("modern")?32768.5f:32768f;
  RenderUtil.far=32768.5;
  check(geometry()==expectedGeometry,"before capture geometry supports the version's numeric return type");
  check(DhGroundMeshDh.depthTex==0&&DhGroundMeshDh.near==0&&DhGroundMeshDh.far==0,"geometric estimate never publishes sampled depth or planes");
  check(!DhGroundDhCoverage.hasFrame()&&p.calls==0,"geometry estimate grants neither ownership capture nor depth API access");
  absent("geometry estimate does not make depth ready");
  DhGroundDhCoverage.capture(37.25f,30000.5f);present(19,37.25f,30000.5f,"observed planes override version-specific guesses");
  check(RenderUtil.calls==1,"depth readiness never reads geometric fallback");
  RenderUtil.fail=true;check(geometry()==30000.5f,"current captured far is the preferred geometric boundary");
  check(RenderUtil.calls==1,"captured geometry does not consult an unavailable helper");RenderUtil.fail=false;
  DhGroundDhCoverage.beginFrame();absent("next frame drops depth even if the texture id survives");
  float[][] invalid={{Float.NaN,100},{1,Float.POSITIVE_INFINITY},{0,100},{10,10},{20,10}};
  for(float[] planes:invalid){DhGroundDhCoverage.capture(planes[0],planes[1]);absent("invalid captured planes");}
  DhGroundDhCoverage.capture(7.5f,32768);DhApi.Delayed.renderProxy=null;absent("late proxy");
  DhApi.Delayed.renderProxy=p;present(19,7.5f,32768,"late proxy recovers");
  p.value=new Result(false,19);absent("API failure rejects payload");
  p.value=null;absent("null result");p.value=new Result(true,"19");absent("wrong payload type");
  p.value=new Result(true,0);absent("zero texture");p.value=new Result(true,-1);absent("negative texture");
  p.value=new Result(true,29);p.fail=true;absent("transient API exception");p.fail=false;
  present(29,7.5f,32768,"exception cannot permanently disable later frames");
  DhApi.Delayed.renderProxy=new IntegerProxy();present(23,7.5f,32768,"replacement and integer result");
  DhApi.Delayed.renderProxy=p;p.value=new OtherResult();present(41,7.5f,32768,"result class replacement refreshes fields");
  DhApi.Delayed.renderProxy=new MissingMethod();absent("unsupported proxy fails safely");
  DhApi.Delayed.renderProxy=p;present(41,7.5f,32768,"supported replacement recovers after missing method");
  ModList.loaded=false;absent("mod disabled");ModList.loaded=true;present(41,7.5f,32768,"mod enabled again");
  Minecraft.getInstance().level=new Object();absent("world replacement rejects old observation");
  DhGroundDhCoverage.capture(0.5f,8192);present(41,0.5f,8192,"new world capture recovers");
  check(owns(),"uninitialized settings retain ownership guard");
  Config config=new Config();Graphics graphics=new Graphics();Value setting=new Value();
  DhApi.Delayed.configs=config;check(owns(),"null graphics retains guard");
  config.value=graphics;check(owns(),"null rendering setting retains guard");
  graphics.value=setting;check(owns(),"explicit enabled retains guard");
  setting.value=false;check(!owns(),"explicit disabled releases FarMesh ownership");absent("disabled skips captured depth");
  check(geometry()==0,"disabled DH does not defer curvature for an old capture");
  setting.value=true;check(owns(),"enabled setting changes immediately");present(41,0.5f,8192,"reenabled current captured depth");
  setting.value=null;check(owns(),"null enabled value is unknown");
  setting.value="false";check(owns(),"wrong enabled type is not explicit disabled");
  setting.value=false;config.fail=true;check(owns(),"setting failure is conservative");
  config.fail=false;check(!owns(),"setting API recovers without stale enabled cache");
  DhApi.Delayed.configs=new Object();check(owns(),"unsupported config adapter is conservative");
  DhApi.Delayed.configs=config;check(!owns(),"supported replacement adapter recovers");
  check(setting.writes==0,"ownership query never writes configuration");
  ModList.loaded=false;check(!owns(),"absent DH never requires ownership");ModList.loaded=true;
  DhGroundDhCoverage.beginFrame();check(!owns(),"disabled DH releases ownership without a depth frame");
  setting.value=true;check(owns(),"enabled DH requires ownership before capture");absent("enabled without capture waits");
  DhGroundDhCoverage.capture(0.5f,8192);present(41,0.5f,8192,"capture after settings toggles");
  check(DhGroundMeshDh.status().contains("fixture capture")&&DhGroundMeshDh.status().contains("fixture atlas"),"status exposes capture and atlas diagnostics");
  DhGroundDhCoverage.beginFrame();absent("geometry failure probe begins without sampled depth");
  int warnings=com.yourname.radaraddon.RadarAddonMod.LOGGER.warnings;
  RenderUtil.fail=true;check(geometry()==0&&geometry()==0,"geometry helper failure is safe and retryable");
  check(com.yourname.radaraddon.RadarAddonMod.LOGGER.warnings==warnings+1,"repeated geometry failure emits one warning");
  RenderUtil.fail=false;RenderUtil.far=4096;check(geometry()==4096,"geometric helper recovers independently");
  RenderUtil.far=0;check(geometry()==0,"zero geometric reach rejected");
  RenderUtil.far=-1;check(geometry()==0,"negative geometric reach rejected");
  if(args[0].equals("modern")){RenderUtil.far=Double.NaN;check(geometry()==0,"NaN geometric reach rejected");
   RenderUtil.far=Double.POSITIVE_INFINITY;check(geometry()==0,"infinite geometric reach rejected");}
  RenderUtil.far=65536;check(geometry()==65536,"valid geometric reach recovers after invalid numbers");
  check(DhGroundMeshDh.depthTex==0&&DhGroundMeshDh.near==0&&DhGroundMeshDh.far==0,"geometry failure and recovery never publish depth");
  int geometryCalls=RenderUtil.calls;ModList.loaded=false;check(geometry()==0&&RenderUtil.calls==geometryCalls,"absent DH never queries geometry helper");ModList.loaded=true;
  DhGroundDhCoverage.capture(2,16384);present(41,2,16384,"geometry failures never poison future depth readiness");
  Minecraft.getInstance().level=null;absent("logout invalidates observation");
  System.out.println(args[0]+": "+assertions+" production depth/geometry checks passed");
 }
}''',
}

RENDER_UTIL = {
 'legacy': '''package com.seibel.distanthorizons.core.util;
public class RenderUtil {
 public static double far=32768.5;public static int calls;public static boolean fail;
 public static float getNearClipPlaneDistanceInBlocks(float t){throw new AssertionError("must use observed projection");}
 public static float getHeightBasedNearClipOverride(){throw new AssertionError("must use observed projection");}
 public static int getFarClipPlaneDistanceInBlocks(){calls++;if(fail)throw new IllegalStateException("geometry not ready");return (int)far;}
}''',
 'modern': '''package com.seibel.distanthorizons.core.util;
public class RenderUtil {
 public static double far=32768.5;public static int calls;public static boolean fail;
 public static float getNearClipPlaneInBlocks(){throw new AssertionError("must use observed projection");}
 public static float getHeightBasedNearClipOverrideBlockDistance(){throw new AssertionError("must use observed projection");}
 public static float getFarClipPlaneDistanceInBlocks(){calls++;if(fail)throw new IllegalStateException("geometry not ready");return (float)far;}
}''',
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-ref', help='Read the production class from this git ref for a baseline run')
    parser.add_argument('--variant', choices=tuple(RENDER_UTIL), help='Run only this API signature fixture')
    args = parser.parse_args()
    source = (subprocess.check_output(['git', 'show', f'{args.source_ref}:{RELATIVE}'], cwd=ROOT, text=True)
              if args.source_ref else (ROOT / RELATIVE).read_text())
    for variant, render_util in RENDER_UTIL.items():
        if args.variant and args.variant != variant:
            continue
        with tempfile.TemporaryDirectory(prefix=f'farmesh-dh-depth-{variant}-') as td:
            root = Path(td)
            files = []
            sources = {**STUBS, 'com/seibel/distanthorizons/core/util/RenderUtil.java': render_util,
                       'com/yourname/radaraddon/dhground/client/DhGroundMeshDh.java': source}
            for path, content in sources.items():
                dest = root / path
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_text(content)
                files.append(str(dest))
            classes = root / 'classes'
            # Host JDK is stripped: Java 17 source/bytecode with explicit fixtures,
            # not a full Forge build or Java 17 library compatibility assertion.
            subprocess.run(['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-source', '17', '-target', '17',
                            '-Xlint:-options', '-d', str(classes), *files], check=True)
            subprocess.run(['java', '-cp', str(classes),
                            'com.yourname.radaraddon.dhground.client.DhDepthProbe', variant], check=True)


if __name__ == '__main__':
    main()
