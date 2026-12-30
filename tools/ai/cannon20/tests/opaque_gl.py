"""Standalone GL regression. Requires JDK 17 and LWJGL from build/director.cp or LWJGL_CP."""
from pathlib import Path
import os
import re
import subprocess
import tempfile

here = Path(__file__).resolve().parent
root = here.parents[3]
build = root / 'build'
sources = root / 'src/main/java/com/yourname/radaraddon/dhground/client/cloud'
cp = os.environ.get('LWJGL_CP') or (build / 'director.cp').read_text('utf-8-sig').strip()
libs = [s for s in cp.split(os.pathsep)
        if re.fullmatch(r'lwjgl(?:-glfw|-opengl)?-[\d.]+(?:-natives-(?:windows|linux|macos))?\.jar', Path(s).name)]
if not libs:
    raise SystemExit('Provide LWJGL, GLFW, OpenGL and their natives in LWJGL_CP')
build.mkdir(exist_ok=True)
with tempfile.TemporaryDirectory(prefix='opaque-gl-', dir=build) as output:
    classes = os.pathsep.join([output, *libs])
    subprocess.run(['javac', '-proc:none', '-encoding', 'UTF-8', '-cp', classes, '-d', output,
                    *(sources / (name + '.java') for name in ('CloudPixelUnpack', 'CloudDepthBlit', 'OpaqueEffectTarget')),
                    here / 'OpaqueEffectTargetTest.java'], check=True, cwd=root)
    subprocess.run(['java', '-cp', classes, 'com.yourname.radaraddon.dhground.client.cloud.OpaqueEffectTargetTest'],
                   check=True, cwd=root)
