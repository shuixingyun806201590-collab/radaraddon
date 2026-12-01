from pathlib import Path
import subprocess,os,json,zipfile,sys
P=Path(__file__).resolve().parent;B=P.parent
with zipfile.ZipFile(B/'chunk-r1-1201/candidate-b5815e93e.jar') as jar:
 for name in ('cumulus.frag','composite.frag'):
  (P/('base-'+name)).write_bytes(jar.read('assets/radaraddon/shaders/cloud/'+name))
cfg=json.loads((B/'isolated-launch.json').read_text())
cp=os.pathsep.join(map(str,[P,*cfg['classpath']]))
subprocess.run(['javac','-proc:none','--release','17','-cp',cp,str(P/'CloudTemporalCheck.java')],check=True)
raise SystemExit(subprocess.run([cfg['java'],'-Xmx1g','-Djava.library.path='+str(B/'isolated-flight-instance/forge-natives'),'-cp',cp,'CloudTemporalCheck',*sys.argv[1:]]).returncode)
