#!/usr/bin/env python3
"""Production thunder scheduler/gate checks with real Minecraft sound classes and API compile.

The actual cloud-column implementation is independently checked by the cloud footprint suite.
This scheduler suite controls that project boundary, world/player, Forge and audio device.
The previous thunder assertions are compiled and run verbatim with a valid covered fixture.
"""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
OLD = ROOT / 'tools/ai/weather_immersion/sound_lightning'
spec = importlib.util.spec_from_file_location('previous_sound_fixtures', OLD / 'fixtures.py')
legacy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(legacy)
PRODUCTION = [
    'weather/client/RainAudioSample.java', 'weather/client/RegionalRainAudio.java',
    'weather/client/RegionalRainSound.java', 'weather/client/StormThunderAudio.java',
    'weather/client/StormThunderCoverage.java', 'weather/StormFlash.java',
    'weather/StormFlashField.java', 'weather/WeatherMotion.java', 'weather/WeatherNoise.java',
    'weather/WeatherSample.java', 'weather/RegionalWeatherField.java',
    'weather/PrecipitationLayout.java', 'dhground/client/cloud/StormWeatherVisual.java',
    'dhground/client/cloud/StormBoltVisibility.java',
]
CASES = {
    'outside': 'dry listener cannot register thunder',
    'gap': 'separate storm regions cannot share thunder',
    'pending': 'leaving coverage cancels delayed thunder permanently',
    'active': 'playing thunder stops outside its source cloud and preserves other audio',
    'cloud': 'a regional storm without a cloud overhead is silent',
    'above': 'a player inside or above the storm column is silent',
    'unready': 'missing cloud shape data fails closed',
    'player': 'eligibility follows the player rather than a detached camera',
    'source': 'a dissipated source cannot keep rumbling under a different cloud',
    'absent': 'a missing player immediately retires owned thunder',
    'due': 'coverage is checked at the actual playback tick',
    'world': None,
    'motion': None,
    'below': None,
    'real_field': 'actual regional field stops thunder after the player leaves its storm',
    'native': 'native lightning audio cannot bypass the regional thunder scheduler',
    'vanilla_restore': None,
    'vs_world': 'VS listener follows the transformed world position across storm boundaries',
    'shipyard': 'unresolved shipyard coordinates fail closed',
    'idle': None,
}


def fixtures(root, api):
    legacy.write(root, api)
    replacements = {
        'net/minecraftforge/common/MinecraftForge.java': 'package net.minecraftforge.common;public final class MinecraftForge {}',
        'net/minecraftforge/eventbus/api/Event.java': 'package net.minecraftforge.eventbus.api;public class Event {}',
        'net/minecraftforge/eventbus/api/Cancelable.java': 'package net.minecraftforge.eventbus.api;public @interface Cancelable {}',
        'net/minecraftforge/fml/LogicalSide.java': 'package net.minecraftforge.fml;public enum LogicalSide {CLIENT,SERVER}',
        'org/jetbrains/annotations/ApiStatus.java': 'package org.jetbrains.annotations;public final class ApiStatus {public @interface Internal {}}',
        'org/jetbrains/annotations/Nullable.java': 'package org.jetbrains.annotations;public @interface Nullable {}',
        'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
public final class VsPhysics {
 public static net.minecraft.world.phys.Vec3 worldPosition;public static boolean shipyard,unavailable;public static int viewerQueries;
 public static net.minecraft.world.phys.Vec3 viewerPosition(net.minecraft.world.entity.player.Player player){viewerQueries++;return unavailable?null:worldPosition!=null?worldPosition:player.position();}
 public static boolean isShipyardBlock(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos){return shipyard;}
}''',
        'com/yourname/radaraddon/weather/RegionalWeatherAccess.java': '''package com.yourname.radaraddon.weather;
public final class RegionalWeatherAccess {
 public static boolean enabled=true,realField;public static int samples;
 public static java.util.function.BiPredicate<Double,Double> region=(x,z)->true;
 public static boolean enabled(net.minecraft.world.level.Level level){return enabled&&level!=null;}
 public static void sample(net.minecraft.world.level.Level level,double partial,double x,double z,WeatherSample out){
  samples++;if(realField){RegionalWeatherField.sample(level.getGameTime(),partial,x,z,out);return;}
  boolean covered=region.test(x,z);out.coverage=out.humidity=1;out.storm=covered?1:0;
  out.rain=covered?1:0;out.cloudBase=250;out.variation=.5;out.lowMist=0;
 }
}''',
        'com/yourname/radaraddon/dhground/client/cloud/StormCloudFootprint.java': '''package com.yourname.radaraddon.dhground.client.cloud;
public final class StormCloudFootprint {
 public static boolean ready=true,column=true;public static double bottom=500;public static int calls;
 public static boolean belowCloud(long tick,double x,double y,double z){calls++;return ready&&column&&Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&y<bottom;}
}''',
    }
    if not api:
        replacements.update({
            'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level;public class Level {public long time;public long getGameTime(){return time;}}',
            'net/minecraft/client/multiplayer/ClientLevel.java': 'package net.minecraft.client.multiplayer;public final class ClientLevel extends net.minecraft.world.level.Level {public int flash,writes;public int getSkyFlashTime(){return flash;}public void setSkyFlashTime(int n){flash=n;writes++;}}',
            'net/minecraft/world/entity/player/Player.java': 'package net.minecraft.world.entity.player;public class Player {public net.minecraft.world.phys.Vec3 eye=new net.minecraft.world.phys.Vec3(0,64,0);public net.minecraft.world.phys.Vec3 getEyePosition(){return eye;}public float getEyeHeight(){return 1.62f;}public net.minecraft.world.phys.Vec3 position(){return eye.add(0,-getEyeHeight(),0);}}',
            'net/minecraft/client/player/LocalPlayer.java': 'package net.minecraft.client.player;public final class LocalPlayer extends net.minecraft.world.entity.player.Player {}',
        })
        minecraft = root / 'net/minecraft/client/Minecraft.java'
        content = minecraft.read_text()
        content = content.replace('public net.minecraft.client.multiplayer.ClientLevel level;',
                                  'public net.minecraft.client.multiplayer.ClientLevel level;public net.minecraft.client.player.LocalPlayer player=new net.minecraft.client.player.LocalPlayer();')
        minecraft.write_text(content)
        manager = root / 'net/minecraft/client/sounds/SoundManager.java'
        content = manager.read_text().replace('public boolean detached;', 'public boolean detached,dispatch;')
        content = content.replace('public void play(SoundInstance s){', '''public void play(SoundInstance s){
 if(dispatch){var event=new net.minecraftforge.client.event.sound.PlaySoundEvent(null,s);
  for(var method:com.yourname.radaraddon.weather.client.StormThunderAudio.class.getDeclaredMethods())
   if(method.getParameterCount()==1&&method.getParameterTypes()[0]==net.minecraftforge.client.event.sound.PlaySoundEvent.class)
    try{method.invoke(null,event);}catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
  if(event.getSound()==null)return;s=event.getSound();
 }''')
        content = content.replace('detached=false;now=0;', 'detached=false;dispatch=false;now=0;')
        manager.write_text(content)
    for name, text in replacements.items():
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text+'\n')
    return sorted(root.rglob('*.java'))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--java', required=True)
    parser.add_argument('--client-classpath', type=Path, required=True)
    parser.add_argument('--baseline', action='store_true')
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    cp = args.client_classpath.read_text().strip()
    sources, identity = [], []
    for name in PRODUCTION:
        relative = Path('src/main/java/com/yourname/radaraddon') / name
        path = args.root / relative
        if args.baseline and name == 'weather/client/StormThunderAudio.java':
            path = HERE / 'baseline/StormThunderAudio.java'
        content = path.read_bytes()
        snapshot = args.output / 'production' / relative
        snapshot.parent.mkdir(parents=True, exist_ok=True)
        snapshot.write_bytes(content)
        sources.append(snapshot)
        identity.append({'path': str(relative), 'source': str(path), 'compiled_snapshot': str(snapshot),
                         'sha256': hashlib.sha256(content).hexdigest()})
    report = {'baseline_scheduler': args.baseline, 'real_audio_device': False,
              'real_cloud_column_in_this_suite': False, 'production': identity,
              'retained_checks_sha256': hashlib.sha256((OLD / 'WeatherAudioChecks.java').read_bytes()).hexdigest(),
              'forge_sound_api': json.loads((HERE / 'reference/forge-api.json').read_text()),
              'stages': {}}
    for name in ['PlaySoundEvent.java', 'SoundEvent.java']:
        path = HERE / 'reference' / name
        snapshot = args.output / 'forge-reference' / name
        snapshot.parent.mkdir(parents=True, exist_ok=True)
        snapshot.write_bytes(path.read_bytes())
        sources.append(snapshot)
    failures = []
    for api in [True, False]:
        stage = 'api' if api else 'behavior'
        work = args.output / stage
        work.mkdir(exist_ok=True)
        fixture_sources = fixtures(work / 'fixtures', api)
        classes = work / 'classes'
        classes.mkdir(exist_ok=True)
        command = [args.java, '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-proc:none', '--release', '17',
                   '-encoding', 'UTF-8', '-cp', cp, '-d', str(classes), *map(str, fixture_sources), *map(str, sources)]
        if not api:
            command += [str(OLD / 'WeatherAudioChecks.java'), str(HERE / 'ThunderCoverageChecks.java')]
        run = subprocess.run(command, capture_output=True, text=True)
        (work / 'compile.txt').write_text(run.stdout+run.stderr)
        report['stages'][stage+'_compile'] = {'exit': run.returncode, 'command': command}
        if run.returncode:
            print(run.stdout+run.stderr)
            failures.append(stage+'_compile')
            break
        if api:
            continue
        cases = [('legacy_thunder', None)] + list(CASES.items())
        for case, expected_failure in cases:
            if case == 'legacy_thunder':
                main_class, mode = 'com.yourname.radaraddon.dhground.client.cloud.WeatherAudioChecks', 'thunder'
            else:
                main_class, mode = 'com.yourname.radaraddon.weather.client.ThunderCoverageChecks', case
            command = [args.java, '-cp', str(classes)+os.pathsep+cp, main_class, mode]
            run = subprocess.run(command, capture_output=True, text=True)
            log = run.stdout+run.stderr
            (work / (case+'.txt')).write_text(log)
            expected = args.baseline and expected_failure is not None
            passed = (run.returncode != 0 and 'AssertionError' in log and expected_failure in log) if expected else run.returncode == 0
            report['stages'][case] = {'exit': run.returncode, 'expected_old_failure': expected,
                                     'passed_expectation': passed, 'output': log}
            if not passed:
                failures.append(case)
                print(log)
            else:
                print(('EXPECTED_OLD_FAILURE ' if expected else 'PASS ')+case)
    report['failures'] = failures
    (args.output / 'results.json').write_text(json.dumps(report, indent=2)+'\n')
    if failures:
        raise SystemExit('FAILED: '+', '.join(failures))
    print('PASS real MC API compile, retained thunder assertions and current-source behavioral checks')


if __name__ == '__main__':
    main()
