#!/usr/bin/env python3
"""Compile the complete cooperating weather/render classes against MC/LWJGL/JDK 17.

This checks source/API integration, not a complete Forge build or live GL execution.
Only unchanged external project services, Forge event annotations and the unchanged
network snapshot boundary are fixtures. The renderer, rain, lightning, programs,
prefix, cache, audio and cloud-shadow production classes are never substituted.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[3]
FIXTURES = {
    'net/minecraftforge/api/distmarker/Dist.java': 'package net.minecraftforge.api.distmarker; public enum Dist { CLIENT, DEDICATED_SERVER }',
    'net/minecraftforge/eventbus/api/EventPriority.java': 'package net.minecraftforge.eventbus.api; public enum EventPriority { HIGHEST,HIGH,NORMAL,LOW,LOWEST }',
    'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}',
    'net/minecraftforge/fml/common/Mod.java': 'package net.minecraftforge.fml.common; public @interface Mod {public @interface EventBusSubscriber {String modid();net.minecraftforge.api.distmarker.Dist[] value() default {};}}',
    'net/minecraftforge/event/TickEvent.java': 'package net.minecraftforge.event;public class TickEvent {public enum Phase {START,END}public static class ClientTickEvent{public Phase phase;}}',
    'net/minecraftforge/client/event/ClientPlayerNetworkEvent.java': 'package net.minecraftforge.client.event;public class ClientPlayerNetworkEvent{public static class LoggingOut{}}',
    'net/minecraftforge/client/event/RenderLevelStageEvent.java': '''package net.minecraftforge.client.event;
public class RenderLevelStageEvent {
 public enum Stage { AFTER_SKY,AFTER_BLOCK_ENTITIES,AFTER_WEATHER,AFTER_LEVEL }
 public Stage getStage(){return null;}public float getPartialTick(){return 0;}
 public net.minecraft.client.Camera getCamera(){return null;}
 public org.joml.Matrix4f getProjectionMatrix(){return null;}
 public com.mojang.blaze3d.vertex.PoseStack getPoseStack(){return null;}
}''',
    'com/yourname/radaraddon/client/ParticleWaterDepth.java': 'package com.yourname.radaraddon.client;public final class ParticleWaterDepth {public static boolean skipFrame(){return false;}}',
    'com/yourname/radaraddon/client/ShaderPipelineCompat.java': 'package com.yourname.radaraddon.client;public final class ShaderPipelineCompat {public static boolean shadowPass(){return false;}public static boolean packInUse(){return false;}}',
    'com/yourname/radaraddon/client/WeatherParticlePass.java': 'package com.yourname.radaraddon.client;public final class WeatherParticlePass {public static void beginFrame(){}public static void clear(){}public static void draw(net.minecraftforge.client.event.RenderLevelStageEvent event){}}',
    'com/yourname/radaraddon/client/FarTerrainSpriteDraw.java': 'package com.yourname.radaraddon.client;public final class FarTerrainSpriteDraw {public static void drawAfterClouds(net.minecraftforge.client.event.RenderLevelStageEvent event){}}',
    'com/yourname/radaraddon/dhground/DhGroundConfig.java': 'package com.yourname.radaraddon.dhground;public final class DhGroundConfig {public static boolean volumeClouds(){return true;}}',
    'com/yourname/radaraddon/dhground/client/FarFxDepth.java': '''package com.yourname.radaraddon.dhground.client;
public final class FarFxDepth {
 public static void request(){}public static void captureCloudFallback(float p){}public static void captureDh(float p){}
 public static int cloudGroundTexture(){return 0;}public static float cloudGroundNear(){return 0;}public static float cloudGroundFar(){return 0;}
 public static int texture(){return 0;}public static float nearPlane(){return 0;}public static float farPlane(){return 0;}
 public static int dhTexture(){return 0;}public static float dhNear(){return 0;}public static float dhFar(){return 0;}
}''',
    'com/yourname/radaraddon/dhground/client/DhGroundComposite.java': '''package com.yourname.radaraddon.dhground.client;
public final class DhGroundComposite {
 public static final int CLOUD_DEPTH=2,EFFECT_DEPTH=9,CLOUD_MARCH=3,CLOUD_RESOLVE=5,CLOUD_COMPOSITE=4,CLOUD_WATER_REPAIR=10,CLOUD_PREFIX=6,PRECIPITATION=7,LIGHTNING=8;
 public static void gpuBegin(int n){}public static void gpuEnd(int n){}
 public static void captureCloudBackdrop(com.mojang.blaze3d.pipeline.RenderTarget target,int depth){}
}''',
    'net/minecraftforge/common/ForgeConfigSpec.java': '''package net.minecraftforge.common;
public final class ForgeConfigSpec {
 public static final class BooleanValue {private final boolean value;public BooleanValue(boolean v){value=v;}public boolean get(){return value;}}
 public static final class Builder {public Builder comment(String... c){return this;}public BooleanValue define(String n,boolean v){return new BooleanValue(v);}public ForgeConfigSpec build(){return new ForgeConfigSpec();}}
}''',
    'com/yourname/radaraddon/weather/server/RegionalWeatherServer.java': 'package com.yourname.radaraddon.weather.server;public final class RegionalWeatherServer{public static com.yourname.radaraddon.weather.WeatherTimeline timeline(net.minecraft.server.level.ServerLevel level){return null;}}',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2;public final class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel level){return true;}}',
    'com/yourname/radaraddon/weather/net/WeatherSnapshotPacket.java': 'package com.yourname.radaraddon.weather.net;public record WeatherSnapshotPacket(net.minecraft.resources.ResourceLocation dimension,long serverTick,boolean regional,com.yourname.radaraddon.weather.WeatherImpulse[] impulses){}',
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--root', type=Path, default=ROOT)
    ap.add_argument('--javac', required=True)
    ap.add_argument('--classpath', type=Path, required=True)
    ap.add_argument('--output', type=Path, required=True)
    args = ap.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    stub_dir = args.output / 'fixtures'
    class_dir = args.output / 'classes'
    for directory in (stub_dir, class_dir):
        if directory.exists():
            shutil.rmtree(directory)
    class_dir.mkdir(exist_ok=True)
    for name, content in FIXTURES.items():
        p = stub_dir / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content + '\n')
    base = args.root / 'src/main/java/com/yourname/radaraddon'
    production = sorted(p for p in (base / 'dhground/client/cloud').glob('*.java') if p.name != 'CloudReload.java')
    production += sorted((base / 'weather').glob('*.java'))
    production += sorted((base / 'weather/client').glob('*.java'))
    cp = args.classpath.read_text().strip()
    command = [args.javac, '--release', '17', '-proc:none', '-encoding', 'UTF-8',
               '-cp', cp, '-sourcepath', str(stub_dir), '-d', str(class_dir),
               *map(str, production), *map(str, stub_dir.rglob('*.java'))]
    result = subprocess.run(command, capture_output=True, text=True)
    (args.output / 'compile.txt').write_text(result.stdout + result.stderr)
    identities = []
    for p in production:
        data = p.read_bytes()
        identities.append({'path': str(p.relative_to(args.root)), 'sha256': hashlib.sha256(data).hexdigest(),
                           'git_blob': hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()})
    report = {'exit_code': result.returncode, 'production_count': len(production),
              'command': command, 'production': identities, 'boundary_fixtures': sorted(FIXTURES),
              'minecraft_or_lwjgl_substitutes': False, 'jdk_release': 17,
              'full_forge_mod_build': False, 'live_game': False, 'gl_executed_by_this_compile': False}
    (args.output / 'results.json').write_text(json.dumps(report, indent=2) + '\n')
    print('complete cooperating production sources:', len(production), 'compile exit:', result.returncode)
    if result.stdout or result.stderr:
        print(result.stdout + result.stderr)
    raise SystemExit(result.returncode)


if __name__ == '__main__':
    main()
