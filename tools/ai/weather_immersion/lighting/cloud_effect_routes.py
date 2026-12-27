#!/usr/bin/env python3
"""Run the verbatim Cumulus begin/render/light-field integration methods.

Forge/client frame and GL APIs are explicit controlled boundaries. This catches
the old GL4.3-only gate through the actual event entry, not a copied predicate.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from cloud_resources_probe import method

PACKAGE = 'com/yourname/radaraddon/dhground/client/cloud'
SOURCE = Path('src/main/java') / PACKAGE / 'CumulusRenderer.java'

JAVA = r'''
package com.yourname.radaraddon.dhground.client.cloud;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.dhground.client.DhGroundComposite;
public final class CloudEffectRoutes {
 static Object world; static boolean validHistory,failed,frameActive,cloudReady,effectsDepthReady;
 static CloudProgram march,resolve,composite;static int vao,width=320,height=180,noise=41,shape=43;
 static float skyR,skyG,skyB;static int captures,effects,clouds,volumes,textures,checks;
 static final Matrix INVERSE_PROJECTION=new Matrix(),INVERSE_VIEW=new Matrix(),CURRENT=new Matrix();
 static final State STATE=new State();
 static final boolean ADAPT=false;
 static int quality=1;
 static final Budget FRAME_BUDGET=new Budget();
 static class Budget{void reset(){}int sample(long now,int w,int h,int q,boolean active){return q;}}
 static class CloudTerrain{static void reset(){}}
 static class SoldierSmokeRenderer{
  static int draws;
  static boolean pending;
  static void beginFrame(){draws=0;pending=true;}
  static void drawAfterFog(){if(!pending)return;pending=false;check(!STATE.saved&&clouds==1&&cloudReady,"smoke only after cloud composition and GL restore");draws++;}
 }
 static boolean active(){return frameActive&&march!=null&&!failed;}
 static int glGenVertexArrays(){return 1;}static void createNoise(){}
 static void resize(int w,int h){width=w;height=h;}
 static void captureDepth(int id){captures++;}static void captureDepth(int id,int timer){captures++;}
 static void drawClouds(RenderLevelStageEvent e){clouds++;}static void drawEffects(RenderLevelStageEvent e){effects++;}
 static void failFrame(Exception e){throw new AssertionError(e);}
 static final int GL_TEXTURE_3D=32879;
 static void volumeInputs(CloudProgram p,Vec3 c,long tick,double partial,float sea,double sun,Vec3 light){
  if(c!=CloudGroundShadow.frozen||tick!=12||partial!=.25||sea!=63||sun!=.5)throw new AssertionError("snapshot not frozen");volumes++;
 }
 static void bindTexture(int unit,int type,int texture){if(type!=GL_TEXTURE_3D||!((unit==4&&texture==noise)||(unit==5&&texture==shape)))throw new AssertionError("wrong volume texture");textures++;}
 @@METHODS@@
 static void check(boolean ok,String text){checks++;if(!ok)throw new AssertionError(text);}
 static void fresh(){
  var mc=Minecraft.getInstance();mc.level=new net.minecraft.client.ClientLevel();world=mc.level;
  width=mc.target.width=320;height=mc.target.height=180;
  march=new CloudProgram("warm");validHistory=frameActive=cloudReady=true;failed=effectsDepthReady=false;
  captures=effects=clouds=volumes=textures=0;CloudPrefixVolume.need=false;
  RegionalPrecipitationRenderer.need=false;RegionalPrecipitationRenderer.suspended=0;
  StormWeatherVisual.need=false;StormWeatherVisual.suspended=0;CloudGroundShadow.invalidated=0;
  ShaderPipelineCompat.pack=false;ShaderPipelineCompat.shadow=false;ParticleWaterDepth.skip=false;
  DhGroundConfig.enabled=true;CloudGroundShadow.first=true;CloudGroundShadow.returnProgram=true;CloudGroundShadow.draws=0;
 }
 static void route(){
  fresh();begin(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_SKY));
  Minecraft.getInstance().target.viewWidth=0;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES));
  check(captures==0&&!cloudReady&&!effectsDepthReady,"hidden view skips depth");
  Minecraft.getInstance().target.viewWidth=320;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES));
  check(captures==1&&SoldierSmokeRenderer.draws==0,"one opaque depth snapshot before smoke");
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS));
  check(SoldierSmokeRenderer.draws==1,"draw smoke over water");
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));
  check(SoldierSmokeRenderer.draws==1,"never submit twice");
  fresh();begin(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_SKY));
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES));
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_PARTICLES));
  check(SoldierSmokeRenderer.draws==1,"missing translucent layer callback");
  fresh();begin(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_SKY));
  Minecraft.fabulous=true;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES));
  check(SoldierSmokeRenderer.draws==1,"Fabulous submits on main target");
  Minecraft.fabulous=false;
  for(int mask=0;mask<8;mask++){
   fresh();CloudPrefixVolume.need=(mask&1)!=0;RegionalPrecipitationRenderer.need=(mask&2)!=0;StormWeatherVisual.need=(mask&4)!=0;
   render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_WEATHER));
   check(captures==(mask==0?0:1),"actual AFTER_WEATHER capture includes optional rain/lightning without prefix, mask="+mask);
   render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL));
   check(effects==(mask==0?0:1),"actual AFTER_LEVEL effects execute exactly once, mask="+mask);
  }
  fresh();RegionalPrecipitationRenderer.need=true;Minecraft.getInstance().target.width=321;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_WEATHER));
  check(captures==0&&!effectsDepthReady,"resize never consumes incompatible prior depth");
  fresh();StormWeatherVisual.need=true;ShaderPipelineCompat.shadow=true;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_WEATHER));
  check(captures==0,"shadow-map view does not run world effects");
  fresh();RegionalPrecipitationRenderer.need=true;ParticleWaterDepth.skip=true;
  render(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_WEATHER));
  check(captures==0,"secondary skipped camera does not run world effects");
 }
 static void inactive(){
  for(int reason=0;reason<3;reason++){
   fresh();if(reason==0)DhGroundConfig.enabled=false;if(reason==1)ShaderPipelineCompat.pack=true;if(reason==2)Minecraft.getInstance().level=null;
   begin(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_SKY));
   check(!frameActive&&!validHistory&&!cloudReady&&!effectsDepthReady,"inactive begin invalidates frame");
   check(RegionalPrecipitationRenderer.suspended==1&&StormWeatherVisual.suspended==1,"inactive begin retires weather world owners");
   check(CloudGroundShadow.invalidated==1&&world==null,"inactive begin invalidates ground field and releases world reference");
  }
  fresh();world=new Object();begin(new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_SKY));
  check(frameActive&&world==Minecraft.getInstance().level&&CloudGroundShadow.invalidated==1,"world switch invalidates prior field");
 }
 static void integration(){
  @@INTEGRATION@@
 }
 public static void main(String[] args){route();inactive();integration();System.out.println("PASS actual_cumulus_routes="+checks+" ForgeGL=explicit_boundary");}
}
class Matrix{Matrix set(Object v){return this;}Matrix invert(){return this;}Matrix mul(Object v){return this;}}
class State{boolean saved;void save(){saved=true;}void restore(){saved=false;}}
class CloudProgram{CloudProgram(String x){}}
class CloudPrefixVolume{static boolean need;static void beginFrame(){}static boolean needsDispatch(){return need;}}
class RegionalPrecipitationRenderer{static boolean need;static int suspended;static void begin(){}static void prepare(Object e){}static boolean needsDraw(){return need;}static void suspend(){suspended++;}}
class StormWeatherVisual{static boolean need;static int suspended;static void prepare(Object e){}static boolean needsDraw(){return need;}static void suspend(){suspended++;}}
class CloudGroundShadow{
 static int invalidated,draws;static boolean first,returnProgram;static final Vec3 frozen=new Vec3();
 static void invalidate(){invalidated++;}
 static CloudProgram prepare(Vec3 c,long t,double p,float s,double a){return returnProgram?new CloudProgram("ground"):null;}
 static boolean firstLayer(){return first;}static Vec3 camera(){return frozen;}static long tick(){return 12;}
 static double partial(){return .25;}static float sea(){return 63;}static double sunAngle(){return .5;}static void drawLayer(){draws++;}
}
'''

STUBS = {
 'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;public class Minecraft{public static boolean fabulous;public static boolean useShaderTransparency(){return fabulous;}static final Minecraft I=new Minecraft();public ClientLevel level=new ClientLevel();public final Target target=new Target();public static Minecraft getInstance(){return I;}public Object screen;public boolean isWindowActive(){return true;}public Minecraft getWindow(){return this;}public int getFramerateLimit(){return 120;}public Target getMainRenderTarget(){return target;}public static class Target{public int width=320,height=180,viewWidth=320,viewHeight=180,frameBufferId=7;}}''',
 'net/minecraft/client/ClientLevel.java': 'package net.minecraft.client;public class ClientLevel{public Object dimension(){return net.minecraft.world.level.Level.OVERWORLD;}}',
 'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level;public class Level{public static final Object OVERWORLD=new Object();}',
 'net/minecraft/world/phys/Vec3.java': 'package net.minecraft.world.phys;public class Vec3{}',
 'net/minecraftforge/client/event/RenderLevelStageEvent.java': '''package net.minecraftforge.client.event;public class RenderLevelStageEvent{public enum Stage{AFTER_SKY,AFTER_BLOCK_ENTITIES,AFTER_TRANSLUCENT_BLOCKS,AFTER_PARTICLES,AFTER_WEATHER,AFTER_LEVEL}final Stage s;public RenderLevelStageEvent(Stage s){this.s=s;}public Stage getStage(){return s;}public Object getProjectionMatrix(){return new Object();}public Pose getPoseStack(){return new Pose();}public float getPartialTick(){return 0;}public static class Pose{public Pose last(){return this;}public Object pose(){return this;}}}''',
 'com/mojang/blaze3d/systems/RenderSystem.java': 'package com.mojang.blaze3d.systems;public class RenderSystem{public static float[] getShaderFogColor(){return new float[]{.1f,.2f,.3f};}}',
 'com/mojang/logging/LogUtils.java': 'package com.mojang.logging;public class LogUtils{public static Logger getLogger(){return new Logger();}public static class Logger{public void info(String s,Object... values){}public void error(String s,Exception e){}}}',
 'com/yourname/radaraddon/client/ParticleWaterDepth.java': 'package com.yourname.radaraddon.client;public class ParticleWaterDepth{public static boolean skip;public static boolean skipFrame(){return skip;}}',
 'com/yourname/radaraddon/client/ShaderPipelineCompat.java': 'package com.yourname.radaraddon.client;public class ShaderPipelineCompat{public static boolean pack,shadow;public static boolean packInUse(){return pack;}public static boolean shadowPass(){return shadow;}}',
 'com/yourname/radaraddon/client/WeatherParticlePass.java': 'package com.yourname.radaraddon.client;public class WeatherParticlePass{public static void beginFrame(){}public static void draw(Object e){}}',
 'com/yourname/radaraddon/client/FarTerrainSpriteDraw.java': 'package com.yourname.radaraddon.client;public class FarTerrainSpriteDraw{public static void drawAfterClouds(Object e){}}',
 'com/yourname/radaraddon/dhground/DhGroundConfig.java': 'package com.yourname.radaraddon.dhground;public class DhGroundConfig{public static boolean enabled=true;public static int cloudQuality(){return 1;}public static boolean volumeClouds(){return enabled;}}',
 'com/yourname/radaraddon/dhground/client/FarFxDepth.java': 'package com.yourname.radaraddon.dhground.client;public class FarFxDepth{public static void request(){}public static void captureCloudFallback(float p){}public static void captureDh(float p){}}',
 'com/yourname/radaraddon/dhground/client/DhGroundComposite.java': 'package com.yourname.radaraddon.dhground.client;public class DhGroundComposite{public static final int EFFECT_DEPTH=1;public static void captureCloudBackdrop(Object a,Object b){}}',
}


def execute(root, jdk, before=None):
    source = (before if before else root / SOURCE).read_text()
    methods = [method(source, name) for name in ['begin', 'render']]
    integration = ''
    if 'private static void updateGroundShadow(' in source:
        methods.append(method(source, 'updateGroundShadow'))
        integration = '''fresh();updateGroundShadow(new Vec3(),77,0,63,0,new Vec3());
 check(volumes==1&&textures==0&&CloudGroundShadow.draws==1,"first layer freezes all weather/impulse uniforms once");
 CloudGroundShadow.first=false;updateGroundShadow(new Vec3(),78,0,63,0,new Vec3());
 check(volumes==1&&textures==2&&CloudGroundShadow.draws==2,"later layers only restore noise bindings, do not reread live event lists");
 CloudGroundShadow.returnProgram=false;updateGroundShadow(new Vec3(),79,0,63,0,new Vec3());
 check(volumes==1&&textures==2&&CloudGroundShadow.draws==2,"no due cache work performs no volume binding or draw");'''
    java = JAVA.replace('@@METHODS@@', '\n'.join(methods)).replace('@@INTEGRATION@@', integration)
    # The actual render entry passes this existing private depth texture to the backdrop capture.
    java = java.replace('static int vao,width=320', 'static int sceneDepth,vao,width=320')
    with tempfile.TemporaryDirectory(prefix='cloud-effect-routes-') as work:
        work = Path(work)
        for name, text in {**STUBS, PACKAGE + '/CloudEffectRoutes.java': java}.items():
            p = work / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
        classes = work / 'classes'
        compiled = subprocess.run([str(jdk / 'bin/javac'), '--release', '17', '-d', str(classes),
                                   *map(str, work.rglob('*.java'))], capture_output=True, text=True)
        ran = subprocess.run([str(jdk / 'bin/java'), '-XX:-UsePerfData', '-cp', str(classes),
                              PACKAGE.replace('/', '.') + '.CloudEffectRoutes'], capture_output=True, text=True) if compiled.returncode == 0 else None
    return {'scope': 'Verbatim production Cumulus begin/render/updateGroundShadow methods; client, Forge and GL boundary fixtures. Not full Forge.',
            'source': str(before if before else root / SOURCE), 'source_sha256': hashlib.sha256(source.encode()).hexdigest(),
            'method_sha256': [hashlib.sha256(m.encode()).hexdigest() for m in methods],
            'release17': True, 'compile_exit': compiled.returncode, 'compile_output': compiled.stdout + compiled.stderr,
            'run_exit': ran.returncode if ran else None, 'run_output': ran.stdout + ran.stderr if ran else None}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__); p.add_argument('--root', type=Path, default=ROOT)
    p.add_argument('--jdk', type=Path, required=True); p.add_argument('--before', type=Path); p.add_argument('--report', type=Path, required=True)
    a = p.parse_args(); result = execute(a.root, a.jdk, a.before)
    a.report.parent.mkdir(parents=True, exist_ok=True); a.report.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result, indent=2)); raise SystemExit(result['compile_exit'] or result['run_exit'] or 0)
