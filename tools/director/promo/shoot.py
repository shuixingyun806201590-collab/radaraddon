"""Compile the stage driver against the exact mapped build and run it only in a new private world."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import zipfile
import forge

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
WORK=forge.HERE
MINE=Path.home()/'Desktop/mcmc/.minecraft'
PACK='大冒险海权论V2.3 海猴V1.0'
BGM=Path.home()/'Desktop/202612270631.mp4'
JDK=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'))/'bin'

def build():
    WORK.mkdir(exist_ok=True,parents=True)
    cp=(ROOT/'build/director.cp').read_text('utf-8-sig').strip()
    mapped=ROOT/'build/classes/java/main'
    mapping=ROOT/'build/reobfJar/mappings.tsrg'
    renamer=Path.home()/'.gradle/caches/forge_gradle/maven_downloader/net/minecraftforge/renamer/2.0.4/renamer-2.0.4-all.jar'
    with tempfile.TemporaryDirectory(dir=WORK) as tmp:
        base=Path(tmp)
        c=base/'classes'
        c.mkdir()
        subprocess.run([JDK/'javac.exe','-J-Xmx540m','-encoding','UTF-8','-proc:none','-cp',str(mapped)+';'+cp,
                        '-d',c,*HERE.glob('*.java')],check=True,cwd=ROOT)
        with zipfile.ZipFile(base/'driver.jar','w',compression=zipfile.ZIP_DEFLATED) as z:
            for src in c.rglob('*.class'):z.write(src,src.relative_to(c).as_posix())
            z.writestr('META-INF/mods.toml','modLoader="javafml"\nloaderVersion="[47,)"\nlicense="All rights reserved"\n[[mods]]\nmodId="field92probe"\nversion="1.0.0"\ndisplayName="Private director stage"\n')
        args=['-Xmx680m','-cp',renamer,'net.minecraftforge.renamer.Main','--input',base/'driver.jar',
              '--output',base/'srg.jar','--names',mapping]
        for lib in cp.split(';'):
            if Path(lib).is_file() and ('mapped_official' in lib or 'forge-' in lib and '1.20.1' in lib):
                args+=['--lib',lib]
        (base/'args').write_text('\n'.join('"'+str(x).replace(chr(92),'/')+'"' for x in args),encoding='utf8')
        with (WORK/'remap.log').open('wb') as log:
            subprocess.run([JDK/'java.exe','@args'],cwd=base,stdout=log,stderr=subprocess.STDOUT,check=True)
        shutil.copyfile(base/'srg.jar',forge.PROBE)
        print("stage driver",forge.PROBE.stat().st_size,flush=True)

def main():
    a=argparse.ArgumentParser()
    a.add_argument('--label',default=time.strftime('%m%d-%H%M%S'))
    a.add_argument('--bgm',type=Path,default=BGM)
    a.add_argument('--jar',type=Path,default=ROOT/'build/libs'/forge.GAME_JAR)
    a.add_argument('--template',type=Path,default=ROOT/'build/forge-director/template/level.dat')
    a.add_argument('--fixture',type=Path,default=forge.BASE)
    a.add_argument('--build-only',action='store_true')
    a.add_argument('--skip-build',action='store_true')
    a.add_argument('--prepared',action='store_true',help='resume a configured fixture before first boot')
    a.add_argument('--manual',action='store_true',help='pause after recording for external shot list')
    args=a.parse_args()
    if not args.skip_build:build()
    if args.build_only:return
    args.client=MINE/'versions'/PACK/(PACK+'.jar')
    args.assets=MINE/'assets'
    args.libraries=MINE/'libraries'
    args.java=shutil.which('java.exe')
    args.run=True
    if args.prepared:
        out=(WORK/('run-promo'+args.label)).resolve()
        forge.require(args.skip_build and out.parent==WORK and (out/'game/field92-isolated').is_file()
                      and not (out/'bootstrap.log').exists() and (out/'run.args').is_file(),'invalid or used fixture')
    else:out=forge.configure(args)
    root=out/'game/config/radaraddon/director'
    def direct():
        for i in range(1000):
            if next((root/'takes').glob('take_*_promo.json'),None):
                p=subprocess.run([sys.executable,'-B',HERE/'plan.py',root])
                if p.returncode and not (root/'rejected.txt').exists():
                    (root/'rejected.txt').write_text("preflight did not pass")
                return
            time.sleep(.8)
    if not args.manual:threading.Thread(target=direct,daemon=True).start()
    result=forge.launch(args.java,out)
    if result:sys.exit(result)
    movie=out/'final_cut_38s_v2.mp4'
    subprocess.run([sys.executable,'-B',HERE.parent/'assemble_promo.py',root/'director_plan.json',
                    '--bgm',args.bgm,'-o',movie],check=True)
    print(movie)

if __name__=='__main__':
    main()
