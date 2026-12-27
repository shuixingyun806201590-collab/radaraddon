"""Compile/exercise actual rain production classes against official MC 1.20.1 classes."""
from pathlib import Path
import os
import argparse
import hashlib
import json
import subprocess

ROOT = Path(__file__).resolve().parents[4]
parser = argparse.ArgumentParser()
parser.add_argument('--classpath', type=Path, required=True)
parser.add_argument('--javac', required=True)
parser.add_argument('--output', type=Path, required=True)
args = parser.parse_args()
java = str(Path(args.javac).with_name('java')) if Path(args.javac).with_name('java').is_file() else 'java'
out = args.output
out.mkdir(parents=True, exist_ok=True)
fixtures = out / 'fixtures'
classes = out / 'classes'
classes.mkdir(exist_ok=True)
stubs = {
 'com/yourname/radaraddon/client/NukeFalloutClient.java': 'package com.yourname.radaraddon.client; public final class NukeFalloutClient {public static float at(net.minecraft.client.Camera camera){return 0;}}',
 'com/yourname/radaraddon/weather/server/RegionalWeatherServer.java': 'package com.yourname.radaraddon.weather.server; public final class RegionalWeatherServer {public static com.yourname.radaraddon.weather.WeatherTimeline timeline(net.minecraft.server.level.ServerLevel level){return null;}}',
 'com/yourname/radaraddon/weather/WeatherConfig.java': 'package com.yourname.radaraddon.weather; public final class WeatherConfig {public static boolean precipitation=true;public static boolean server(){return true;}public static boolean precipitation(){return precipitation;}}',
 'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2; public final class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel level){return true;}}',
 'com/yourname/radaraddon/weather/client/WeatherClientState.java': 'package com.yourname.radaraddon.weather.client;public final class WeatherClientState{public static boolean ready(){return true;}}',
 'com/yourname/radaraddon/dhground/client/cloud/CumulusRenderer.java': 'package com.yourname.radaraddon.dhground.client.cloud;public final class CumulusRenderer{public static boolean active(){return true;}}',
 'com/yourname/radaraddon/dhground/client/cloud/CloudProgram.java': 'package com.yourname.radaraddon.dhground.client.cloud;public final class CloudProgram{public static int created,closed;public static boolean fail;public CloudProgram(String a,String b)throws java.io.IOException{created++;if(fail)throw new java.io.IOException("injected shader compile failure");}public void close(){closed++;}public void integer(String n,int v){}public void intPair(String n,int a,int b){}public void pair(String n,float a,float b){}public void scalar(String n,float v){}public void matrix(String n,org.joml.Matrix4f v){}}',
 'com/yourname/radaraddon/dhground/client/cloud/CloudGlState.java': 'package com.yourname.radaraddon.dhground.client.cloud;public final class CloudGlState{public static int saved,restored;public void save(){saved++;}public void restore(){restored++;}}',
 'com/yourname/radaraddon/dhground/client/cloud/CloudPrefixVolume.java': 'package com.yourname.radaraddon.dhground.client.cloud;public final class CloudPrefixVolume{public static boolean supported(){return false;}public static void request(double d){}public static void bind(CloudProgram p){}}',
 'com/yourname/radaraddon/dhground/client/DhGroundComposite.java': 'package com.yourname.radaraddon.dhground.client;public final class DhGroundComposite{public static final int PRECIPITATION=1;public static void gpuBegin(int n){}public static void gpuEnd(int n){}}',
 'net/minecraftforge/client/event/RenderLevelStageEvent.java': 'package net.minecraftforge.client.event;public final class RenderLevelStageEvent{private final net.minecraft.client.Camera camera;public RenderLevelStageEvent(net.minecraft.client.Camera c){camera=c;}public net.minecraft.client.Camera getCamera(){return camera;}}',
}
for name, content in stubs.items():
    path = fixtures / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content + '\n')
paths = ['weather/' + name + '.java' for name in ['PrecipitationLayout', 'RainColumn', 'RegionalWeatherAccess', 'RegionalWeatherField', 'WeatherNoise', 'WeatherMotion', 'WeatherSample', 'WeatherImpulse', 'WeatherImpulseSample', 'WeatherTimeline']]
paths += ['weather/client/' + name + '.java' for name in ['PrecipitationCache', 'RainImpactPool', 'RainSurface', 'RainSurfaceView', 'RainAudioSample']]
paths += ['dhground/client/cloud/' + name + '.java' for name in ['RegionalPrecipitationRenderer', 'RainColumnStream','CloudShear']]
production = [ROOT / 'src/main/java/com/yourname/radaraddon' / p for p in paths]
cp = args.classpath.read_text().strip()
command = [args.javac, '--release', '17', '-encoding', 'UTF-8', '-cp', cp, '-d', str(classes), *map(str, production), *map(str, fixtures.rglob('*.java')), str(Path(__file__).with_name('RainBehaviorChecks.java')), str(Path(__file__).with_name('RainRendererLifecycleChecks.java'))]
r = subprocess.run(command, text=True, capture_output=True)
(out / 'compile.txt').write_text(r.stdout + r.stderr)
print('actual MC API compile', r.returncode)
if r.returncode:
    print(r.stdout + r.stderr)
    raise SystemExit(r.returncode)
r = subprocess.run([java, '-cp', str(classes) + os.pathsep + cp, 'com.yourname.radaraddon.weather.client.RainBehaviorChecks'], text=True, capture_output=True, timeout=90)
(out / 'checks.txt').write_text(r.stdout + r.stderr)
print(r.stdout + r.stderr)
behavior_status=r.returncode
if behavior_status:
    raise SystemExit(behavior_status)
# Only the actual renderer entry test uses a controlled Minecraft singleton/options. The production
# compilation above used the real MC classes, and the collision/cache run above has no MC replacements.
engine=out/'engine-boundary';engine.mkdir(exist_ok=True)
engine_classes=out/'engine-classes';engine_classes.mkdir(exist_ok=True)
engine_stubs={
 'net/minecraft/client/Minecraft.java':'package net.minecraft.client;public final class Minecraft{private static final Minecraft INSTANCE=new Minecraft();public net.minecraft.client.multiplayer.ClientLevel level;public final Options options=new Options();public static Minecraft getInstance(){return INSTANCE;}}',
 'net/minecraft/client/Options.java':'package net.minecraft.client;public final class Options{private final OptionInstance<ParticleStatus> particles=new OptionInstance<>(ParticleStatus.ALL);public OptionInstance<ParticleStatus> particles(){return particles;}}',
 'net/minecraft/client/OptionInstance.java':'package net.minecraft.client;public final class OptionInstance<T>{private T value;public OptionInstance(T v){value=v;}public T get(){return value;}public void set(T v){value=v;}}',
}
for name,content in engine_stubs.items():
    p=engine/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content+'\n')
e=subprocess.run([args.javac,'--release','17','-cp',cp,'-d',str(engine_classes),*map(str,engine.rglob('*.java'))],capture_output=True,text=True)
(out/'engine-boundary-compile.txt').write_text(e.stdout+e.stderr)
if e.returncode:
    print(e.stdout+e.stderr);raise SystemExit(e.returncode)
r=subprocess.run([java,'-cp',os.pathsep.join((str(engine_classes),str(classes),cp)),'com.yourname.radaraddon.weather.client.RainRendererLifecycleChecks'],text=True,capture_output=True,timeout=90)
(out/'lifecycle.txt').write_text(r.stdout+r.stderr);print(r.stdout+r.stderr)
result = {'production_sources': [{'path': str(p.relative_to(ROOT)), 'sha256': hashlib.sha256(p.read_bytes()).hexdigest()} for p in production], 'api_compile_exit': 0, 'behavior_exit': behavior_status,'renderer_lifecycle_exit':r.returncode, 'boundary': 'Actual MC classes and actual block/fluid/collision behavior; controlled ClientLevel/ChunkCache/LevelChunk subclasses, Forge config/VS/server adapters. Renderer entry additionally models Minecraft singleton/options and GL program/state. Not a live game', 'java': '--release 17 using supplied JDK; targeted API compile, not whole mod/reobf/seal'}
(out / 'java-results.json').write_text(json.dumps(result, indent=2) + '\n')
raise SystemExit(r.returncode)
