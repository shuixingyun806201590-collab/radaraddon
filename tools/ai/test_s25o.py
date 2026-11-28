"""Production physics + authored/runtime animation and resource invariants; no Minecraft claims."""
from pathlib import Path
import hashlib
import json
import math
import shutil
import subprocess
import tempfile
import import_obj_mesh as mesh

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'
ART = ROOT / 'art/s25o'

with tempfile.TemporaryDirectory(prefix='s25o-physics-') as temp:
    p = Path(temp)
    (p/'Probe.java').write_text('''
import com.yourname.radaraddon.fleet.S25OPhysics;
public class Probe {
 static int n;
 static void ok(boolean b){n++;if(!b)throw new AssertionError(n);}
 public static void main(String[] args){
  double[] v={0,0,S25OPhysics.MUZZLE_SPEED};
  for(int age=0;age<50;age++){v=S25OPhysics.step(v[0],v[1],v[2],age,false);ok(v[0]==0);ok(v[1]<0);}
  ok(Math.hypot(v[1],v[2]) > .97*S25OPhysics.MAX_SPEED && Math.hypot(v[1],v[2]) < 1.01*S25OPhysics.MAX_SPEED);
  double before=v[2];v=S25OPhysics.step(v[0],v[1],v[2],50,false);ok(v[2]<before);
  for(int age=51;age<900;age++){
   double last=v[1];v=S25OPhysics.step(v[0],v[1],v[2],age,false);ok(v[1]<last);ok(Double.isFinite(v[2]));
  }
  double[] fast=S25OPhysics.step(0,0,9,0,false);ok(fast[2]>8.9); // carrier inertia is not cut to motor cap
  double[] wet=S25OPhysics.step(0,0,4,0,true);ok(wet[2]<3.2);
  double[] bad=S25OPhysics.step(Double.NaN,0,0,0,false);ok(Double.isFinite(bad[0]));
  for(int age=0;age<80;age++){
   double[] a=S25OPhysics.step(2,.2,3,age,false), b=S25OPhysics.step(-3,.2,2,age,false);
   ok(Math.abs(a[0]-b[2])<1e-12 && Math.abs(a[2]+b[0])<1e-12); // yaw-independent, no target steering
  }
  System.out.println("PASS S25O production physics: "+n+" assertions");
 }
}''', encoding='utf8')
    subprocess.run([shutil.which('javac'),'-d',temp,str(JAVA/'fleet/S25OPhysics.java'),str(p/'Probe.java')],check=True)
    subprocess.run([shutil.which('java'),'-cp',temp,'Probe'],check=True)

def vertices(node):
    return [tuple(q[i:i+3]) for q in node['q'] for i in range(0,32,8)]

flight=json.loads((ASSETS/'sam_models/s25o.json').read_text())
vs,uv,objects=mesh.parse(ART/'s25o_folded.obj')
folded={o['name']:vertices(mesh.node(o['name'],-1,mesh.quads(o['faces'],vs,uv,0))) for o in objects}
count=0
for node in flight['nodes']:
    if not node['name'].startswith(('Tail_blade_','Tail_rib_')):continue
    count+=1
    track=node['launch']['r']
    assert track[0][0]==0 and track[-1]==[.6,0,0,0]
    ax=next(i for i,a in enumerate(track[0][1:]) if abs(a)>1e-5)
    angle=math.radians(track[0][ax+1]);c,s=math.cos(angle),math.sin(angle)
    actual=[]
    for vertex in vertices(node):
        v=[a-b for a,b in zip(vertex,node['p'])]
        if ax==2:v=[c*v[0]-s*v[1],s*v[0]+c*v[1],v[2]]
        else:v=[v[0],c*v[1]-s*v[2],s*v[1]+c*v[2]]
        actual.append(tuple(a+b for a,b in zip(v,node['p'])))
    expected=folded[node['name']]
    assert len(actual)==len(expected)
    assert max(math.dist(a,b) for a,b in zip(actual,expected))<.00004,node['name']
assert count==8
for id in ('s25o','s25o_folded','o25_tube'):
    data=json.loads((ASSETS/'sam_models'/f'{id}.json').read_text())
    assert data['nodes']
    for n in data['nodes']:
        for q in n['q']:
            assert len(q)==32 and all(math.isfinite(x) for x in q)
            for i in range(0,32,8):
                assert 0<=q[i+3]<=1 and 0<=q[i+4]<=1
                assert abs(sum(q[i+j]**2 for j in (5,6,7))-1)<.001
    assert hashlib.sha256((ASSETS/'textures/sam'/f'{id}.png').read_bytes()).digest()==hashlib.sha256((ART/'s25o_atlas.png').read_bytes()).digest()

# Runtime frame -> north-mounted art: same center, no state-dependent recentering.
vs,_,_=mesh.parse(ART/'s25o_flight.obj')
for x,y,z in vs:
    f=mesh.to_f((x,y,z),0)
    runtime=(.5-f[0],.29+f[2],.5+f[1])
    assert math.dist(runtime,(.5-z,.29+y,.5+x))<1e-9
loot=json.loads((ROOT/'src/main/resources/data/radaraddon/loot_tables/blocks/o25_launcher.json').read_text())
assert len(loot['pools'])==2
assert loot['pools'][1]['conditions'][1]['properties']=={'ammo':'1'}
assert 'if(r==FleetRound.S25O)return null;' in (JAVA/'fleet/FleetLauncherKind.java').read_text()
assert 'kind()!=FleetLauncherKind.O25' in (JAVA/'fleet/FleetLauncherBlockEntity.java').read_text()
print('PASS S25O: all eight fin parts match authored folded pose, meshes/UV/normals/textures, common mount origin, single loaded-ammo loot')
print('NOT_RUN Minecraft client/server launch, impact, save/load and VS collision')
