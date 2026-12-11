#!/usr/bin/env python3
"""Execute the unchanged production CloudGroundShadowPlan in bounded flight traces."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import shutil

ROOT = Path(__file__).resolve().parents[4]
REL = 'src/main/java/com/yourname/radaraddon/dhground/client/cloud/CloudGroundShadowPlan.java'
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--root',type=Path,default=ROOT)
parser.add_argument('--jdk',type=Path)
parser.add_argument('--output',type=Path,required=True)
args=parser.parse_args()
args.output.mkdir(parents=True,exist_ok=True)
classes=args.output/'classes'
java=str(args.jdk/'bin/java') if args.jdk else shutil.which('java')
compiler=[str(args.jdk/'bin/javac'),'--release','17'] if args.jdk else [java,'-XX:-UsePerfData','-m','jdk.compiler/com.sun.tools.javac.Main','--release','17']
version=subprocess.run([java,'-version'],capture_output=True,text=True)
compiled=subprocess.run([*compiler,'-d',str(classes),str(args.root/REL),str(Path(__file__).with_name('ShadowScheduleProbe.java'))],capture_output=True,text=True)
(args.output/'compile.txt').write_text(compiled.stdout+compiled.stderr)
ran=subprocess.run([java,'-XX:-UsePerfData','-cp',str(classes),'com.yourname.radaraddon.dhground.client.cloud.ShadowScheduleProbe'],capture_output=True,text=True) if compiled.returncode==0 else None
(args.output/'run.txt').write_text((ran.stdout+ran.stderr) if ran else 'not run\n')
rows=[json.loads(x) for x in ran.stdout.splitlines() if x.startswith('{')] if ran else []
result={'scope':'Actual unmodified production schedule, compiled with --release 17. Toolchain/runtime version is reported; this is not a full Minecraft/Forge project build. No OpenGL, game or hardware FPS claim.','toolchain':version.stdout+version.stderr,'source_commit':'d9bae296ad9dbe427f21bc34760e2275e1f64f1d','source_path':REL,'source_sha256':hashlib.sha256((args.root/REL).read_bytes()).hexdigest(),'compile_exit':compiled.returncode,'run_exit':ran.returncode if ran else None,'records':rows,'passed':compiled.returncode==0 and ran is not None and ran.returncode==0}
(args.output/'results.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result))
raise SystemExit(0 if result['passed'] else 1)
