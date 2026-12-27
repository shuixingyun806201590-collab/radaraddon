"""Build an isolated test copy. Never install this jar into a player's profile."""
from pathlib import Path
import argparse,os,subprocess,sys,tempfile,zipfile
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[2]
BUILD=ROOT/'build'
PROBE=BUILD/'nativecheck'
JDK=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'))/'bin'

def build(jar,mode):
    cp=(BUILD/'director.cp').read_text('utf-8-sig').strip()
    renamer=Path.home()/'.gradle/caches/forge_gradle/maven_downloader/net/minecraftforge/renamer/2.0.4/renamer-2.0.4-all.jar'
    PROBE.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=PROBE) as work:
        tmp=Path(work)
        classes=tmp/'out'
        classes.mkdir()
        subprocess.run([JDK/'javac.exe','-J-Xmx620m','-encoding','UTF-8','-proc:none','-cp',
                        str(BUILD/'classes/java/main')+';'+cp,'-d',classes,*HERE.glob('*.java')],check=True)
        with zipfile.ZipFile(tmp/'mod.jar','w') as out:
            for c in classes.rglob('*.class'):out.write(c,c.relative_to(classes).as_posix())
        args=['-Xmx670m','-cp',renamer,'net.minecraftforge.renamer.Main','--input',tmp/'mod.jar',
              '--output',tmp/'mapped.jar','--names',BUILD/'reobfJar/mappings.tsrg']
        for lib in cp.split(';'):
            if Path(lib).is_file() and ('mapped_official' in lib or 'forge-' in lib and '1.20.1' in lib):
                args+=['--lib',lib]
        (tmp/'args').write_text('\n'.join('"'+str(x).replace(chr(92),'/')+'"' for x in args),encoding='utf8')
        with (PROBE/'mapping.log').open('wb') as log:
            subprocess.run([JDK/'java.exe','@args'],cwd=tmp,stdout=log,stderr=subprocess.STDOUT,check=True)
        import shutil
        out=PROBE/('check-'+mode+'.jar')
        shutil.copyfile(jar,out)
        with zipfile.ZipFile(out,'a',compression=zipfile.ZIP_DEFLATED) as dest, zipfile.ZipFile(tmp/'mapped.jar') as src:
            for entry in src.namelist():
                if entry.endswith('.class'):
                    if entry in dest.namelist():raise ValueError(entry)
                    dest.writestr(entry,src.read(entry))
            dest.writestr('native-check-mode.txt',mode)
        print(out)
if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('--jar',type=Path,default=BUILD/'libs/early-warning-0.1.7.0.jar')
    p.add_argument('--mode',choices=('air','ground','both','walk','anchor'),default='both')
    a=p.parse_args()
    build(a.jar,a.mode)
