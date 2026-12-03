from pathlib import Path
import subprocess,shutil
ROOT=Path(__file__).resolve().parents[3];BASE=ROOT/'build/ai-perf-live';out=BASE/'analysis-classes';out.mkdir(exist_ok=True)
src=out/'JfrWindowExtract.java';src.write_text(Path(__file__).with_name('JfrWindowExtract.java.txt').read_text(encoding='utf8'),encoding='utf8')
subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(out),str(src)],check=True)
subprocess.run([shutil.which('java'),'-Xmx256m','-cp',str(out),'JfrWindowExtract',str(BASE/'run')],check=True)
