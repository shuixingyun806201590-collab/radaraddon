"""Run actual compiled config, Create transforms, NBT and wire classes against the build classpath."""
from pathlib import Path
import os, subprocess, tempfile

ROOT=Path(__file__).resolve().parents[2]

def main():
    cp=Path(os.environ.get('CREW_PROJECT_CLASSPATH','C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt')).read_text(encoding='utf-8').strip()
    classes=['com.yourname.radaraddon.crew.CrewRackGpsDataTest','CrewWeaponConfigTest','CrewQuadDataTest']
    with tempfile.TemporaryDirectory(prefix='crew-rack-gps-data-') as tmp:
        paths=[str(ROOT/'tools/ai/crew'/(name.rsplit('.',1)[-1]+'.java')) for name in classes]
        subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*paths],check=True)
        for name in classes:
            subprocess.run(['java','-cp',tmp+os.pathsep+cp,name],check=True)

if __name__=='__main__':main()
