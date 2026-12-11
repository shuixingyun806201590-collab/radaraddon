#!/usr/bin/env python3
"""Compile complete production shadow owner/plan/GL guards, with actual MC Vec3.

The explicit GL/program/logging boundary records allocation, binding and draws.
Shader execution is covered independently by cloud_ground_gpu.py.
"""
from __future__ import annotations
import argparse
import os
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'tools/ai/farmesh_cloud_regression'))
from cloud_resources_probe import GL

PACKAGE = 'com/yourname/radaraddon/dhground/client/cloud'
PREFIX = 'src/main/java/' + PACKAGE + '/'


def execute(root, classpath, before_state=None, jdk=None):
    names = ['CloudGroundShadow.java', 'CloudGroundShadowPlan.java', 'CloudGlState.java', 'CloudPixelUnpack.java']
    sources = {PACKAGE + '/' + n: (root / (PREFIX + n)).read_text(encoding='utf-8') for n in names}
    if before_state:
        sources[PACKAGE + '/CloudGlState.java'] = before_state.read_text(encoding='utf-8')
    test = Path(__file__).with_name('CloudGroundShadowChecks.java').read_text(encoding='utf-8')
    recorder = GL.replace('    public static final Set<Integer> textures', '    public static int draws;\n    public static void glDrawArrays(int mode,int first,int count){draws++;}\n    public static final Set<Integer> textures')
    constants = sorted(set(re.findall(r'\bGL_[A-Z0-9_]+\b', recorder + test + ''.join(sources.values()))))
    declarations = '\n'.join('public static final int ' + name + '=' + str(
        33984 if name == 'GL_TEXTURE0' else 33992 if name == 'GL_TEXTURE8' else index + 1000) + ';'
        for index, name in enumerate(constants))
    sources.update({
        'org/lwjgl/opengl/GL33C.java': recorder.replace('@@CONSTANTS@@', declarations),
        'org/lwjgl/BufferUtils.java': 'package org.lwjgl;public final class BufferUtils{public static java.nio.IntBuffer createIntBuffer(int n){return java.nio.ByteBuffer.allocateDirect(n*4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();}}',
        'com/mojang/logging/LogUtils.java': 'package com.mojang.logging;public final class LogUtils{public static int errors;public static Logger getLogger(){return new Logger();}public static final class Logger{public void error(String text,Throwable failure){if(failure==null)throw new AssertionError("missing exception");errors++;}}}',
        'com/yourname/radaraddon/weather/WeatherConfig.java': 'package com.yourname.radaraddon.weather;public final class WeatherConfig{public static boolean groundShadows=true;public static boolean cloudGroundShadows(){return groundShadows;}}',
        PACKAGE + '/CloudProgram.java': '''package com.yourname.radaraddon.dhground.client.cloud;
final class CloudProgram {
 static int created,closed;static boolean failCreate;boolean done;
 final java.util.Map<String,Object> uniforms=new java.util.HashMap<>();
 CloudProgram(){} CloudProgram(String resource)throws java.io.IOException{created++;if(failCreate)throw new java.io.IOException("injected shader failure");}
 void use(){} void close(){if(done)throw new AssertionError("double program close");done=true;closed++;}
 void integer(String n,int v){uniforms.put(n,v);}void scalar(String n,float v){uniforms.put(n,v);}
 void pair(String n,float a,float b){uniforms.put(n,new float[]{a,b});}
 void quartet(String n,float a,float b,float c,float d){uniforms.put(n,new float[]{a,b,c,d});}
}''',
        PACKAGE + '/CloudGroundShadowChecks.java': test,
    })
    with tempfile.TemporaryDirectory(prefix='cloud-ground-owner-') as work:
        work = Path(work)
        for name, text in sources.items():
            p = work / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
        output = work / 'classes'
        compiler = [str(jdk / 'bin/javac'), '--release', '17'] if jdk else [
            'java', '-XX:-UsePerfData', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-source', '17', '-target', '17', '-Xlint:-options']
        java = str(jdk / 'bin/java') if jdk else 'java'
        command = [*compiler, '-cp', classpath, '-d', str(output), *map(str, work.rglob('*.java'))]
        compiled = subprocess.run(command, capture_output=True, text=True)
        ran = subprocess.run([java, '-XX:-UsePerfData', '-cp', str(output) + os.pathsep + classpath,
                              PACKAGE.replace('/', '.') + '.CloudGroundShadowChecks'], capture_output=True, text=True) if compiled.returncode == 0 else None
    return {'scope': 'Four complete production classes; actual official MC1.20.1 Vec3; GL/program/logging/config recorded boundaries. Not full Forge.',
            'before_state': str(before_state) if before_state else None,
            'toolchain': str(jdk) if jdk else 'host source17/target17 fallback', 'release17': jdk is not None,
            'compile_exit': compiled.returncode, 'compile_output': compiled.stdout + compiled.stderr,
            'run_exit': ran.returncode if ran else None, 'run_output': ran.stdout + ran.stderr if ran else None,
            'source_sha256': {PREFIX + n: hashlib.sha256(sources[PACKAGE + '/' + n].encode()).hexdigest() for n in names}}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--classpath-file', type=Path, required=True)
    parser.add_argument('--before-state', type=Path)
    parser.add_argument('--jdk', type=Path)
    parser.add_argument('--report', type=Path, required=True)
    args = parser.parse_args()
    result = execute(args.root, args.classpath_file.read_text(encoding='utf-8').strip(), args.before_state, args.jdk)
    args.report.parent.mkdir(parents=True, exist_ok=True); args.report.write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps(result, indent=2))
    raise SystemExit(result['compile_exit'] or result['run_exit'] or 0)
