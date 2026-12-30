"""Offscreen check using the client's shader resources and the real heat curve."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess
import zipfile

here = Path(__file__).resolve().parent
root = here.parents[4]
src = root / 'src/main/java/com/yourname/radaraddon/cannon'
cp = (root / 'build/director.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
assets = next(p for p in cp if Path(p).name == 'client-extra.jar')
with TemporaryDirectory(prefix='heat-gl-') as tmp, zipfile.ZipFile(assets) as jar:
    def read(name):
        return jar.read('assets/minecraft/shaders/'+name).decode()
    fog = read('include/fog.glsl').replace('#version 150', '')
    for ext in ('vsh','fsh'):
        core = read('core/rendertype_text_background.'+ext)
        (Path(tmp)/ext).write_text(core.replace('#moj_import <fog.glsl>', fog), encoding='utf-8')
    libs = [p for p in cp if Path(p).name.startswith('lwjgl')]
    classes = os.pathsep.join([tmp, *libs])
    subprocess.run(['javac','-proc:none','-encoding','UTF-8','-cp',classes,'-d',tmp,
                    src/'CannonAmmo.java',src/'AircraftCannonProfile.java',src/'client/CannonHeatMask.java',
                    here/'BarrelGl.java'],check=True)
    subprocess.run(['java','-cp',classes,'com.yourname.radaraddon.cannon.client.BarrelGl'],cwd=tmp,check=True)
