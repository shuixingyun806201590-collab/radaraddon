#!/usr/bin/env python3
"""Execute actual shadow owner and Cumulus composite/water-repair draw methods.

Four complete production owner/plan/guard classes, real MC Vec3 and the verbatim
two Cumulus methods. GL, client target, timer, program and config are explicitly
recorded boundaries. This tests actual call placement, not a source-text count.
"""
from __future__ import annotations
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from cloud_resources_probe import method

PACKAGE = 'com/yourname/radaraddon/dhground/client/cloud'
PREFIX = 'src/main/java/' + PACKAGE + '/'

JAVA = r'''
package com.yourname.radaraddon.dhground.client.cloud;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.DhGroundComposite;
import com.yourname.radaraddon.weather.WeatherConfig;
import org.lwjgl.opengl.GL33C;
import static org.lwjgl.opengl.GL33C.*;
public final class CloudDrawBindingChecks {
 static final CloudGlState STATE=new CloudGlState();
 static CloudProgram composite;
 static boolean active=true,cloudReady=true,effectsDepthReady;
 static int width=1280,height=720,noise=701,shape=703,write=1,checks,failures,depthCalls;
 static final int[] COLORS={711,713},META={721,723};
 static final boolean VOLUME=Boolean.getBoolean("cloudShadow3d");
 static boolean active(){return active;}
 static void setupDraw(){glDepthMask(false);glDisable(GL_DEPTH_TEST);glDisable(GL_CULL_FACE);}
 static void bindTexture(int unit,int target,int id){glActiveTexture(GL_TEXTURE0+unit);glBindTexture(target,id);}
 static void depthInputs(CloudProgram shader,int texture,float near,float far){
  if(texture!=809||near!=7.5f||far!=12000f)throw new AssertionError("repair depth input changed");depthCalls++;
 }
 static void failFrame(RuntimeException failure){failures++;}
 @@METHODS@@
 static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
 static int sampled(){return VOLUME?lastShadow3:lastShadow2;}
 static void foreign(){
  glActiveTexture(GL_TEXTURE8);glBindTexture(GL_TEXTURE_2D,901);glBindTexture(GL_TEXTURE_3D,903);
  glActiveTexture(GL_TEXTURE0+12);glUseProgram(905);glBindVertexArray(907);
  glBindFramebuffer(GL_FRAMEBUFFER,909);glViewport(3,5,1024,768);glDepthMask(true);
  glEnable(GL_DEPTH_TEST);glEnable(GL_CULL_FACE);
 }
 public static void main(String[] args)throws Exception{
  GL33C.reset();WeatherConfig.groundShadows=true;composite=new CloudProgram();
  for(int layer=0;layer<8;layer++){
   check(CloudGroundShadow.prepare(new Vec3(0,100,0),100,layer*.1,63,0)!=null,"complete owner generation");
   CloudGroundShadow.drawLayer();
  }
  int expected=attachments.get(draw).get(GL_COLOR_ATTACHMENT0);
  foreign();int bindings=textureBinds;
  CloudGroundShadow.bind(composite,new Vec3(0,100,0),101,0);
  check(textureBinds==bindings,"uniform preparation has zero GL texture bindings");
  check((int)composite.uniforms.get("GroundShadowReady")==1,"real owner publishes complete front");
  int startDraws=draws,startBindings=shadowBinds;
  compositeCloud(7,0,0);
  check(draws==startDraws+1&&lastShadowBindCount==startBindings+1&&sampled()==expected,
        "actual ordinary composite binds and consumes front exactly once");
  check(lastColor==COLORS[0]&&lastMeta==META[0]&&lastFramebuffer==7,"ordinary draw consumes selected history and target");
  check((int)composite.uniforms.get("RepairWaterOnly")==0,"ordinary composite leaves repair mask off");
  foreign();String before=GL33C.state();startDraws=draws;startBindings=shadowBinds;write=0;
  repairFarWater(new RenderLevelStageEvent(),807,809);
  check(draws==startDraws+1&&lastShadowBindCount==startBindings+1&&sampled()==expected,
        "actual far-water repair restores front despite foreign unit eight binding");
  check(lastColor==COLORS[1]&&lastMeta==META[1]&&lastFramebuffer==7&&lastWater==807,
        "repair uses current resolved history and supplied water coverage");
  check((int)composite.uniforms.get("RepairWaterOnly")==1&&depthCalls==1,"repair owns correct depth and mask uniforms");
  check(before.equals(GL33C.state()),"actual repair guard restores complete caller GL state");
  for(int gate=0;gate<5;gate++){
   active=gate!=0;cloudReady=gate!=1;effectsDepthReady=gate==2;
   startDraws=draws;startBindings=shadowBinds;before=GL33C.state();
   repairFarWater(new RenderLevelStageEvent(),gate==3?0:807,gate==4?0:809);
   check(draws==startDraws&&shadowBinds==startBindings&&before.equals(GL33C.state()),"inactive repair gate "+gate+" has no GL work");
  }
  active=cloudReady=true;effectsDepthReady=false;foreign();before=GL33C.state();throwDraw=true;
  repairFarWater(new RenderLevelStageEvent(),807,809);throwDraw=false;
  check(failures==1&&before.equals(GL33C.state()),"repair draw failure restores caller state");
  check(DhGroundComposite.begins==DhGroundComposite.ends,"both draw paths close timing scope including failure");
  WeatherConfig.groundShadows=false;CloudGroundShadow.bind(composite,Vec3.ZERO,102,0);
  startBindings=shadowBinds;compositeCloud(7,0,0);
  check(sampled()==0&&shadowBinds==startBindings+1&&(int)composite.uniforms.get("GroundShadowReady")==0,
        "disabled real owner binds no stale field at actual draw boundary");
  CloudGroundShadow.release();CloudGroundShadow.release();
  check(textures.isEmpty()&&fbos.isEmpty(),"draw-path exercise leaves no owned targets");
  System.out.println("PASS actual_owner_and_cumulus_draw_bindings="+checks+" realMC=Vec3 GL=recorder fullForge=false");
 }
}
'''


def execute(root, classpath, jdk):
    names = ['CloudGroundShadow.java', 'CloudGroundShadowPlan.java', 'CloudGlState.java', 'CloudPixelUnpack.java']
    source = (root / (PREFIX + 'CumulusRenderer.java')).read_text()
    methods = [method(source, name) for name in ('compositeCloud', 'repairFarWater')]
    java = JAVA.replace('@@METHODS@@', '\n'.join(methods))
    sources = {PACKAGE + '/' + name: (root / (PREFIX + name)).read_text() for name in names}
    # --root is an experimental tree with its matching recorded-GL fixture patch.
    # The delivered production tree deliberately remains at the frozen baseline.
    fixture_path = root / 'tools/ai/farmesh_cloud_regression/cloud_resources_probe.py'
    fixture_spec = importlib.util.spec_from_file_location('weather_perf_recorded_gl', fixture_path)
    fixture = importlib.util.module_from_spec(fixture_spec)
    fixture_spec.loader.exec_module(fixture)
    if 'textureBinds' not in fixture.GL:
        raise ValueError('Apply the matching experimental production and fixture patches before this check; the frozen production tree is intentionally unchanged')
    recorder = fixture.GL.replace('    public static final Set<Integer> textures', '''    public static int draws,shadowBinds,lastShadowBindCount,lastShadow2,lastShadow3,lastColor,lastMeta,lastWater,lastFramebuffer;
    public static boolean throwDraw;
    public static void glDrawArrays(int mode,int first,int count){
        draws++;lastShadowBindCount=shadowBinds;lastShadow2=texture2[8];lastShadow3=texture3[8];lastColor=texture2[2];lastMeta=texture2[3];
        lastWater=texture2[7];lastFramebuffer=draw;if(throwDraw)throw new IllegalStateException("injected draw failure");
    }
    public static final Set<Integer> textures''').replace('textureBinds++;', 'textureBinds++;if(active==8)shadowBinds++;')
    constants = sorted(set(re.findall(r'\bGL_[A-Z0-9_]+\b', recorder + java + ''.join(sources.values()))))
    declarations = '\n'.join('public static final int '+name+'='+str(
        33984 if name == 'GL_TEXTURE0' else 33992 if name == 'GL_TEXTURE8' else index+1000)+';'
        for index, name in enumerate(constants))
    sources.update({
        PACKAGE + '/CloudDrawBindingChecks.java': java,
        'org/lwjgl/opengl/GL33C.java': recorder.replace('@@CONSTANTS@@', declarations),
        'org/lwjgl/BufferUtils.java': 'package org.lwjgl;public final class BufferUtils{public static java.nio.IntBuffer createIntBuffer(int n){return java.nio.ByteBuffer.allocateDirect(n*4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();}}',
        'net/minecraft/client/Minecraft.java': 'package net.minecraft.client;public final class Minecraft{static final Minecraft I=new Minecraft();public static Minecraft getInstance(){return I;}public Target getMainRenderTarget(){return new Target();}public static final class Target{public int frameBufferId=7;}}',
        'net/minecraftforge/client/event/RenderLevelStageEvent.java': 'package net.minecraftforge.client.event;public final class RenderLevelStageEvent{}',
        'com/mojang/logging/LogUtils.java': 'package com.mojang.logging;public final class LogUtils{public static Logger getLogger(){return new Logger();}public static final class Logger{public void error(String text,Throwable failure){throw new AssertionError(text,failure);}}}',
        'com/yourname/radaraddon/weather/WeatherConfig.java': 'package com.yourname.radaraddon.weather;public final class WeatherConfig{public static boolean groundShadows=true;public static boolean cloudGroundShadows(){return groundShadows;}}',
        'com/yourname/radaraddon/dhground/client/FarFxDepth.java': 'package com.yourname.radaraddon.dhground.client;public final class FarFxDepth{public static float cloudGroundNear(){return 7.5f;}public static float cloudGroundFar(){return 12000f;}}',
        'com/yourname/radaraddon/dhground/client/DhGroundComposite.java': 'package com.yourname.radaraddon.dhground.client;public final class DhGroundComposite{public static final int CLOUD_COMPOSITE=1,CLOUD_WATER_REPAIR=2;public static int begins,ends;public static void gpuBegin(int key){begins++;}public static void gpuEnd(int key){ends++;}}',
        PACKAGE + '/CloudProgram.java': '''package com.yourname.radaraddon.dhground.client.cloud;
final class CloudProgram{
 final java.util.Map<String,Object> uniforms=new java.util.HashMap<>();boolean closed;
 CloudProgram(){}CloudProgram(String resource)throws java.io.IOException{}
 void use(){org.lwjgl.opengl.GL33C.glUseProgram(501);}void close(){if(closed)throw new AssertionError("double close");closed=true;}
 void integer(String name,int value){uniforms.put(name,value);}void scalar(String name,float value){uniforms.put(name,value);}
 void pair(String name,float a,float b){uniforms.put(name,new float[]{a,b});}
 void quartet(String name,float a,float b,float c,float d){uniforms.put(name,new float[]{a,b,c,d});}
}''',
    })
    volume = 'sampler3D GroundShadowMap' in (root / 'src/main/resources/assets/radaraddon/shaders/cloud/ground_shadow.glsl').read_text()
    with tempfile.TemporaryDirectory(prefix='cloud-draw-binding-') as work:
        work = Path(work)
        for name, text in sources.items():
            p = work / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
        classes = work / 'classes'
        compiled = subprocess.run([str(jdk / 'bin/javac'), '-J-XX:-UsePerfData', '--release', '17', '-cp', classpath, '-d', str(classes),
                                   *map(str, work.rglob('*.java'))], capture_output=True, text=True)
        ran = subprocess.run([str(jdk / 'bin/java'), '-XX:-UsePerfData', '-DcloudShadow3d='+str(volume).lower(),
                              '-cp', str(classes)+':'+classpath, PACKAGE.replace('/', '.')+'.CloudDrawBindingChecks'],
                             capture_output=True, text=True) if compiled.returncode == 0 else None
    return {'scope': __doc__, 'release17': True, 'jdk': str(jdk), 'shadow_3d': volume,
            'compile_exit': compiled.returncode, 'compile_output': compiled.stdout+compiled.stderr,
            'run_exit': ran.returncode if ran else None, 'run_output': ran.stdout+ran.stderr if ran else None,
            'sources': {PREFIX+name: hashlib.sha256((root/(PREFIX+name)).read_bytes()).hexdigest()
                        for name in names+['CumulusRenderer.java']},
            'method_sha256': {name: hashlib.sha256(text.encode()).hexdigest()
                              for name, text in zip(('compositeCloud', 'repairFarWater'), methods)},
            'resource_fixture_sha256': hashlib.sha256(fixture_path.read_bytes()).hexdigest(),
            'harness_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest()}


if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--root',type=Path,default=ROOT);p.add_argument('--classpath-file',type=Path,required=True)
    p.add_argument('--jdk',type=Path,required=True);p.add_argument('--report',type=Path,required=True)
    a=p.parse_args();result=execute(a.root,a.classpath_file.read_text().strip(),a.jdk)
    a.report.parent.mkdir(parents=True,exist_ok=True);a.report.write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result,indent=2));raise SystemExit(result['compile_exit'] or result['run_exit'] or 0)
