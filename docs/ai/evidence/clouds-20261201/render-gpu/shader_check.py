"""Hidden GL shader equivalence/perf check; not a Minecraft acceptance run."""
from pathlib import Path
import json,os,subprocess,sys
P=Path(__file__).resolve().parent
B=P.parent
ROOT=Path('D:/CodexBuilds/radar-chunk-r1-1201/src/main/resources/assets/radaraddon')
src=(B/'cloud-1201/CloudPreview.java').read_text()
src=src.replace('public class CloudPreview','public class CloudPerf').replace('D:/CodexBuilds/radar-hse-1129/src/main/resources/assets/radaraddon',ROOT.as_posix())
src=src.replace('W=1280,H=720','W=1600,H=900')
src=src.replace('for(int frame=0;frame<48;frame++){','int[] queries=new int[288*2];glGenQueries(queries);\n  for(int frame=0;frame<288;frame++){')
src=src.replace('f(march,"Frame",frame);','f(march,"Frame",frame);i(march,"SunSamples",5);')
src=src.replace('glDrawArrays(GL_TRIANGLES,0,3);\n  }','glQueryCounter(queries[frame*2],GL_TIMESTAMP);glDrawArrays(GL_TRIANGLES,0,3);glQueryCounter(queries[frame*2+1],GL_TIMESTAMP);\n  }\n  double total=0;for(int n=48;n<288;n++){long end=glGetQueryObjecti64(queries[n*2+1],GL_QUERY_RESULT),start=glGetQueryObjecti64(queries[n*2],GL_QUERY_RESULT);total+=(end-start)/1e6;}System.out.println("marchGpuMeanMs="+total/240+" renderer="+glGetString(GL_RENDERER));')
src=src.replace('sourcePath=ROOT.resolve("shaders/cloud/"+file);','sourcePath=ROOT.resolve("shaders/cloud/"+file);')
(P/'CloudPerf.java').write_text(src)
cfg=json.loads((B/'isolated-launch.json').read_text())
cp=os.pathsep.join(map(str,[P,*cfg['classpath']]))
subprocess.run(['javac','--release','17','-cp',cp,str(P/'CloudPerf.java')],check=True)
env=os.environ.copy();env['CLOUD_SHADER']=str(Path(sys.argv[1]).resolve())
subprocess.run([cfg['java'],'-Djava.library.path='+str(B/'isolated-flight-instance/forge-natives'),'-cp',cp,'CloudPerf',*sys.argv[2:]],env=env,check=True)
