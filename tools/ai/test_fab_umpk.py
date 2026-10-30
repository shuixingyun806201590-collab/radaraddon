#!/usr/bin/env python3
"""FAB-UMPK production physics/entity adapter + asset conversion regression.
Runs javac on actual Java. Minecraft world/collision/registry boundaries are stand-ins (not a Forge/game test).
Legacy flight compares every coordinate/velocity bit against --baseline under the SAME world stand-ins.
The asset evaluator compares the shipped SamNode hierarchy to delivered GLTF at sampled animation times.
"""
from pathlib import Path
import argparse, collections, hashlib, json, math, os, shutil, struct, subprocess, sys, tempfile
from fab_umpk_test_support import write_stubs, LEGACY_HARNESS
ROOT=Path(__file__).resolve().parents[2]
PREFIX='src/main/java/com/yourname/radaraddon/'
PRODUCTION=['munition/BombBallistics.java','munition/BombDrag.java','munition/BombAero.java',
 'munitions/heavy/HeavyBombType.java','munitions/heavy/HeavyBombEntity.java',
 'guidance/JdamGpsSteer.java','bread/procedures/EarthpenetratorbombtrailProcedure.java',
 # JdamGpsSteer uses GaBombGuide since integrate f835cd48; this is the pure ai/tac closure test_ga_planner compiles
 'ai/tac/GaBombGuide.java','compat/taov/TaovFlightEnvelope.java']+['ai/tac/'+n+'.java' for n in
 ('TacV','TacMode','TacPicture','TacMemory','TacCommand','TacPlanner','GaMode','GaPicture','GaMemory','GaCommand','GaPlanner')]
NEW=['munitions/heavy/'+n+'.java' for n in ['UmpkGlideMath','UmpkDeployment','UmpkFlight']]
HARNESS=r'''
package com.yourname.radaraddon.munitions.heavy;
import java.util.*;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.CompoundTag;
import com.yourname.radaraddon.munition.*;
public class UmpkHarness {
 static int checks;static void check(boolean b,String name){checks++;if(!b)throw new AssertionError(name);}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-9;}
 static double[] run(double h,double speed,boolean target,double tx,double tz){
  Level l=new Level();HeavyBombEntity b=new HeavyBombEntity(null,l);b.setKind(HeavyBombType.FAB3000_UMPK);b.setPos(0,h+63,0);b.setDeltaMovement(speed/20,0,0);
  CompoundTag gps=new CompoundTag();gps.putBoolean("坐标模式",target);gps.putDouble("target_x",tx);gps.putDouble("target_y",63);gps.putDouble("target_z",tz);UmpkFlight.prepare(b,gps);
  int t=0;double landingX=0,landingZ=0;while(b.getY()>63&&t++<24000){
   Vec3 before=b.getDeltaMovement();double oldX=b.getX(),oldY=b.getY(),oldZ=b.getZ();double e=.5*before.lengthSqr()+BombBallistics.G*oldY;boolean open=UmpkDeployment.open(b.glideAge(0));
   b.tick();l.time++;double after=.5*b.getDeltaMovement().lengthSqr()+BombBallistics.G*b.getY();
   if(open){check(after<=e+.5*BombBallistics.G*BombBallistics.G+1e-9,"mechanical energy: only explicit-Euler gravity remainder allowed");check(b.getDeltaMovement().length()*20<=95.000001,"deployed subsonic cap");}
   double f=b.getY()<=63?(63-oldY)/(b.getY()-oldY):1;landingX=oldX+(b.getX()-oldX)*f;landingZ=oldZ+(b.getZ()-oldZ)*f;
  }
  check(t<24000,"finite flight, no powered hover");return new double[]{landingX,landingZ,t*.05,b.getDeltaMovement().length()*20};
 }
 public static void main(String[] a){
  check(HeavyBombType.values().length==5,"five types");check(HeavyBombType.byOrdinal(0)==HeavyBombType.FAB3000&&HeavyBombType.byOrdinal(1)==HeavyBombType.FAB9000&&HeavyBombType.byOrdinal(2)==HeavyBombType.GBU57,"old ordinals");
  check(!HeavyBombType.FAB3000.glide()&&!HeavyBombType.FAB9000.glide()&&!HeavyBombType.GBU57.glide(),"old kind gate");
  check(HeavyBombType.FAB3000_UMPK.glide()&&HeavyBombType.FAB9000_UMPK.glide()&&!HeavyBombType.FAB3000_UMPK.guided,"new kind gate; no laser");
  for(HeavyBombType t:new HeavyBombType[]{HeavyBombType.FAB3000_UMPK,HeavyBombType.FAB9000_UMPK}){HeavyBombType base=t==HeavyBombType.FAB3000_UMPK?HeavyBombType.FAB3000:HeavyBombType.FAB9000;check(t.fillKg==base.fillKg&&t.power()==base.power()&&t.ironLayers==base.ironLayers,"terminal behavior inherited");}
  check(UmpkDeployment.age(100,100,0)==0&&near(UmpkDeployment.age(113,100,.5f),13.5),"clock interpolation");
  check(UmpkDeployment.age(1000,100,0)==36&&!UmpkDeployment.open(35.99f)&&UmpkDeployment.open(36),"late tracking and deployment gate");
  check(UmpkDeployment.age(100,-1,0)==0&&UmpkDeployment.age(99,100,0)==0,"clock fallback and skew");
  Random r=new Random(12);
  for(int i=0;i<1000;i++){double[]v={r.nextDouble()*10-.5,r.nextDouble()*2-1,r.nextDouble()*5};double s=UmpkGlideMath.speed(v);double[]old=v.clone();UmpkGlideMath.turn(v,r.nextDouble(),-r.nextDouble(),r.nextDouble());check(near(UmpkGlideMath.speed(v),s),"turn adds no speed");double dot=(old[0]*v[0]+old[1]*v[1]+old[2]*v[2])/(s*s);check(Math.acos(Math.min(1,Math.max(-1,dot)))<=UmpkGlideMath.maxTurn(s)+1e-7,"limited lateral turn");}
  check(UmpkGlideMath.maxTurn(.1)<UmpkGlideMath.maxTurn(1)&&UmpkGlideMath.maxTurn(0)==0,"low speed loses authority");
  double[]zero={0,0,0};UmpkGlideMath.step(zero,false,0,0,0,1,0);check(UmpkGlideMath.speed(zero)<.1&&zero[1]<0,"no minimum-speed injection");
  double[] no={4,-.5,0},invalid=no.clone();UmpkGlideMath.step(no,false,-500,-100,5000,1,0);UmpkGlideMath.step(invalid,true,Double.NaN,-100,5000,1,0);check(Arrays.equals(no,invalid),"invalid GPS falls back to inertial");
  double[]other={4,-.5,0};UmpkGlideMath.step(other,false,9000,1000,-4000,1,0);check(Arrays.equals(no,other),"no point cannot fly toward origin or stale coordinates");
  double last=-1;for(double h:new double[]{300,1000,3000}){double low=-1;for(double speed:new double[]{60,105,150}){double[]out=run(h,speed,false,0,0);check(Math.abs(out[1])<1e-9,"saved launch heading");check(out[0]>h*6&&out[0]<h*8,"glide ratio 6-8");check(out[0]>low,"release speed affects range");low=out[0];if(h>=1000)check(out[3]>70&&out[3]<90,"cruise speed range");System.out.printf(Locale.ROOT,"RANGE %.0f %.0f %.3f %.2f %.3f%n",h,speed,out[0],out[2],out[3]);}check(low>last,"height increases range");last=low;}
  for(double[]c:new double[][]{{300,105,1200,0},{1000,105,4000,1000},{3000,150,1000,0},{3000,150,5000,0},{3000,150,12000,0},{3000,150,18000,0}}){double[]out=run(c[0],c[1],true,c[2],c[3]);double err=Math.hypot(out[0]-c[2],out[1]-c[3]);check(err<10,"reachable GPS landing error <10 blocks");System.out.printf(Locale.ROOT,"GPS %.0f %.0f %.0f %.0f %.6f%n",c[0],c[1],c[2],c[3],err);}
  double[]behind=run(1000,105,true,-4000,0);check(behind[0]>6000,"passed/behind point never turns into return homing");
  // User repro: actual Y=500 -> sea Y=64, including the rack's downward / forward eject, not 500 AGL.
  for(HeavyBombType type:new HeavyBombType[]{HeavyBombType.FAB3000_UMPK,HeavyBombType.FAB9000_UMPK})
   for(double shipSpeed:new double[]{0,10,20,40,60,80,105,150})for(boolean gps:new boolean[]{false,true}){
    Level world=new Level();HeavyBombEntity bomb=new HeavyBombEntity(null,world);bomb.setKind(type);bomb.setPos(0,500,0);
    bomb.setDeltaMovement(shipSpeed/20+.12,-.32,0);CompoundTag point=new CompoundTag();point.putBoolean("坐标模式",gps);
    point.putDouble("target_x",2500);point.putDouble("target_y",64);point.putDouble("target_z",0);UmpkFlight.prepare(bomb,point);
    int tick=0;double land=0;
    while(bomb.getY()>64&&tick++<12000){
     Vec3 incoming=bomb.getDeltaMovement();double oldX=bomb.getX(),oldY=bomb.getY();
     double energy=.5*incoming.lengthSqr()+BombBallistics.G*oldY;boolean wing=UmpkDeployment.open(bomb.glideAge(0));
     bomb.tick();world.time++;double after=.5*bomb.getDeltaMovement().lengthSqr()+BombBallistics.G*bomb.getY();
     if(wing)check(after<=energy+.5*BombBallistics.G*BombBallistics.G+1e-9,"low-release has no powered lift");
     if(bomb.getY()<=64)land=oldX+(bomb.getX()-oldX)*(oldY-64)/(oldY-bomb.getY());
    }
    check(tick<12000,"low release eventually lands");check(gps?Math.abs(land-2500)<10:land>=2500,"Y500 to Y64 reaches 2500, including stationary rack");
    System.out.printf(Locale.ROOT,"LOW_RELEASE %s %.0f %s %.3f %.2f%n",type,shipSpeed,gps,land,tick/20.0);
   }
  Level l=new Level();HeavyBombEntity b=new HeavyBombEntity(null,l);b.setKind(HeavyBombType.FAB9000_UMPK);b.setPos(0,1000,0);b.setDeltaMovement(4,-.5,0);
  CompoundTag bad=new CompoundTag();bad.putDouble("target_x",1);bad.putDouble("target_y",1);bad.putDouble("target_z",1);UmpkFlight.prepare(b,bad);check(!UmpkFlight.hasGps(b.getPersistentData()),"stale rack values without mode ignored");
  bad.putBoolean("坐标模式",true);bad.putDouble("target_x",0);bad.putDouble("target_y",0);bad.putDouble("target_z",0);UmpkFlight.prepare(b,bad);check(UmpkFlight.hasGps(b.getPersistentData()),"explicit origin is a valid point");bad.putDouble("target_x",Double.NaN);check(!UmpkFlight.hasGps(bad),"NaN point rejected");bad.remove("target_x");check(!UmpkFlight.hasGps(bad),"partial point rejected");
  b.getPersistentData().putDouble(UmpkFlight.HX,Double.NaN);UmpkFlight.before(b);check(Double.isFinite(b.getPersistentData().getDouble(UmpkFlight.HX)),"corrupt heading recovered");
  l.time+=40;check(UmpkFlight.flying(b,false),"deployed airborne owns glide");check(!UmpkFlight.flying(b,true),"ground stops glide");b.water=true;check(!UmpkFlight.flying(b,false),"water stops glide");b.water=false;b.removed=true;check(!UmpkFlight.flying(b,false),"removed stops glide");b.removed=false;
  l.client=true;check(!UmpkFlight.flying(b,false),"client has no flight authority");l.client=false;l.live=false;check(!UmpkFlight.flying(b,false),"fake level has no flight authority");l.live=true;
  Vec3 collision=new Vec3(.11,.12,.13);b.setDeltaMovement(collision);UmpkFlight.after(b,new Vec3(4,-.5,0),false);check(b.getDeltaMovement()==collision,"collision velocity not overwritten");
  b.getPersistentData().putBoolean("radaraddon_ep_last",true);check(!UmpkFlight.flying(b,false),"piercing stops wing control");b.getPersistentData().remove("radaraddon_ep_last");
  b.getPersistentData().putDouble(UmpkFlight.HX,1);b.getPersistentData().putDouble(UmpkFlight.HZ,0);b.getPersistentData().putBoolean("坐标模式",false);Vec3 moved=new Vec3(4,-.5,0);b.setDeltaMovement(moved.x*.99F,moved.y*.99F-.05F,0);double[]expected={4,-.5,0};UmpkGlideMath.step(expected,false,0,0,0,1,0);UmpkFlight.after(b,moved,false);check(near(b.getDeltaMovement().x,expected[0])&&near(b.getDeltaMovement().y,expected[1]),"actual entity adapter invokes production step");
  CompoundTag saved=new CompoundTag();b.addAdditionalSaveData(saved);HeavyBombEntity loaded=new HeavyBombEntity(null,l);loaded.readAdditionalSaveData(saved);check(loaded.kind()==b.kind()&&loaded.glideAge(0)==36,"load retains deployed pose and kind");
  System.out.println("PASS Java gates "+checks);
 }
}
'''

def compile_run(tree,tmp,jdk,harness,mutations=None,baseline=None):
    src=tmp/'src';out=tmp/'out';src.mkdir(parents=True);out.mkdir()
    write_stubs(src)
    files=PRODUCTION+([] if baseline else NEW)
    for name in files:
        if baseline:
            text=subprocess.check_output(['git','show',baseline+':'+PREFIX+name],cwd=tree,text=True)
        else:text=(tree/PREFIX/name).read_text()
        for find,replace in (mutations or {}).get(name,[]):
            assert find in text,('mutation anchor missing',find)
            text=text.replace(find,replace,1)
        p=src/'com/yourname/radaraddon'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text)
    name='LegacyFlightHarness' if harness==LEGACY_HARNESS else 'UmpkHarness'
    p=src/'com/yourname/radaraddon/munitions/heavy'/f'{name}.java';p.write_text(harness)
    result=subprocess.run([str(jdk/'bin/javac'),'-encoding','UTF-8','-d',str(out),*map(str,src.rglob('*.java'))],capture_output=True,text=True)
    if result.returncode:raise AssertionError('javac failed (not a killed mutation):\n'+result.stderr)
    return subprocess.run([str(jdk/'bin/java'),'-cp',str(out),'com.yourname.radaraddon.munitions.heavy.'+name],capture_output=True,text=True,timeout=60)

# Affine matrices in row-major notation; source GLTF and target SamNode evaluated independently.
def ident():return [[float(i==j) for j in range(4)] for i in range(4)]
def mul(a,b):return [[sum(a[i][k]*b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]
def trans(v):
    m=ident()
    for i in range(3):m[i][3]=v[i]
    return m
def point(m,v):return [sum(m[i][k]*v[k] for k in range(3))+m[i][3] for i in range(3)]
def rot(axis,degrees):
    m=ident();a=(axis+1)%3;b=(axis+2)%3;c=math.cos(math.radians(degrees));s=math.sin(math.radians(degrees));m[a][a]=m[b][b]=c;m[a][b]=-s;m[b][a]=s;return m
def sample(keys,t,default):
    if not keys:return default
    if t<=keys[0][0]:return keys[0][1:]
    for a,b in zip(keys,keys[1:]):
        if t<=b[0]:
            f=(t-a[0])/(b[0]-a[0]);return [x+(y-x)*f for x,y in zip(a[1:],b[1:])]
    return keys[-1][1:]
def sam_points(doc,t):
    result={}
    def walk(n,m):
        track=n['ready'] if t is None else n['launch'];tm=0 if t is None else t
        angles=[x+y for x,y in zip(n['r'],sample(track['r'],tm,[0,0,0]))];offset=sample(track['p'],tm,[0,0,0]);p=n['p'];local=trans([x+y for x,y in zip(p,offset)])
        for ax in [2,1,0]:local=mul(local,rot(ax,angles[ax]))
        local=mul(local,trans([-x for x in p]));m=mul(m,local)
        if n['q']:result[n['name']]=[point(m,q[k:k+3]) for q in n['q'] for k in [0,8,16]]
        for child in n['children']:walk(child,m)
    for n in doc['nodes']:walk(n,ident())
    return result

def asset_check(root,overrides=None):
    count=0
    for base in ['fab3000','fab9000']:
        folder=root/'art/fab_glide_kit/models'/(base+'_animated');g=json.loads((folder/'model.gltf').read_text());blob=(folder/'model.bin').read_bytes()
        doc=(overrides or {}).get(base) or json.loads((root/'src/main/resources/assets/radaraddon/sam_models'/(base+'_umpk.json')).read_text())
        def data(index):
            a=g['accessors'][index];view=g['bufferViews'][a['bufferView']];w={'VEC2':2,'VEC3':3,'VEC4':4,'SCALAR':1}[a['type']];v=struct.unpack_from('<'+'f'*(w*a['count']),blob,view.get('byteOffset',0)+a.get('byteOffset',0));return [v[i:i+w] for i in range(0,len(v),w)]
        tracks={}
        for ch in g['animations'][0]['channels']:
            if ch['target']['path']!='rotation':continue
            sam=g['animations'][0]['samplers'][ch['sampler']];axis=0 if g['nodes'][ch['target']['node']]['name']=='bomb_roll' else 1
            tracks[ch['target']['node']]=[[t[0],math.degrees(2*math.atan2(q[axis],q[3]))] for t,q in zip(data(sam['input']),data(sam['output']))],axis
        def source(t):
            points={}
            def walk(index,m):
                n=g['nodes'][index];m=mul(m,trans(n.get('translation',[0,0,0])))
                if index in tracks:
                    keys,ax=tracks[index];m=mul(m,rot(ax,sample(keys,t,[0])[0]))
                if 'mesh' in n:
                    pp=[]
                    for primitive in g['meshes'][n['mesh']]['primitives']:
                        for v in data(primitive['attributes']['POSITION']):
                            p=point(m,v);pp.append([p[2],p[0],p[1]])
                    points[n['name']]=pp
                for child in n.get('children',[]):walk(child,m)
            roll=next(i for i,n in enumerate(g['nodes']) if n['name']=='bomb_roll');walk(roll,ident());return points
        for t in [i*.05 for i in range(37)]:
            expected=source(t);actual=sam_points(doc,t);assert expected.keys()==actual.keys()
            error=max(abs(x-y) for name in actual for a,b in zip(actual[name],expected[name]) for x,y in zip(a,b))
            assert error<3e-6,(base,t,error);count+=1
        folded=sam_points(doc,None);opened=sam_points(doc,1.8)
        spine=next(k for k in folded if k.startswith('kit_spine_surface'))
        assert max(v[2] for v in folded[spine])<0 and min(v[2] for v in opened[spine])>0;count+=1
        assert max(abs(a-b) for name,pts in folded.items() for x,y in zip(pts,sam_points(doc,0)[name]) for a,b in zip(x,y))<1e-8;count+=1
        resource=root/'src/main/resources/assets/radaraddon/textures/sam'/(base+'_umpk.png');assert resource.read_bytes()==(folder/'palette.png').read_bytes();count+=1
        for rel in ['assets/radaraddon/blockstates/%s_rack.json','assets/radaraddon/models/item/%s.json','data/radaraddon/loot_tables/blocks/%s_rack.json']:
            p=root/'src/main/resources'/(rel%(base+'_umpk'));json.loads(p.read_text());count+=1
        assert 'release_motion' not in json.dumps(doc);count+=1
    return count

def kit_texture_check(root,overrides=None):
    # Sample the actual diffuse PNG through the shipped UVs; a file-existing assertion misses single-color swatches.
    from PIL import Image
    checks=0
    for base in ['fab3000','fab9000']:
        doc=(overrides or {}).get(base) or json.loads((root/'src/main/resources/assets/radaraddon/sam_models'/(base+'_umpk.json')).read_text())
        im=Image.open(root/'src/main/resources/assets/radaraddon/textures/sam'/(base+'_umpk.png')).convert('RGBA')
        def walk(n):
            yield n
            for c in n['children']:yield from walk(c)
        for n in walk(doc['nodes'][0]):
            if not n['q'] or not n['name'].startswith(('kit_wing_','kit_spine_','kit_rear_cover_')):continue
            colors=set();us=[];vs=[]
            for q in n['q']:
                if abs(q[7])<.9:continue # art Y -> Sam Z normal (broad faces)
                uv=[q[i+3:i+5] for i in [0,8,16]];us.extend(u*512 for u,v in uv);vs.extend(v*512 for u,v in uv)
                for a in range(65):
                    for b in range(65-a):
                        weights=[a/64,b/64,1-(a+b)/64];u,v=[sum(w*p[k] for w,p in zip(weights,uv)) for k in [0,1]]
                        pixel=im.getpixel((int(u*im.width),int(v*im.height)));assert pixel[3]==255,(base,n['name'],'transparent panel');colors.add(pixel)
            assert us and max(us)-min(us)>20 and max(vs)-min(vs)>=4,(base,n['name'],'single-pixel kit mapping')
            assert len(colors)>=3,(base,n['name'],'flat kit material',colors)
            checks+=1
        # Body and original fittings UVs must remain exactly as imported before this material correction.
        original=json.loads(subprocess.check_output(['git','show','790150fd:src/main/resources/assets/radaraddon/sam_models/'+base+'_umpk.json'],cwd=root,text=True))
        old={n['name']:n for n in walk(original['nodes'][0])}
        for n in walk(doc['nodes'][0]):
            if not n['name'].startswith('kit_'):assert n['q']==old[n['name']]['q'],(base,n['name'],'original body changed')
    return checks

RENDER_HARNESS = 'import com.google.gson.*;import com.mojang.blaze3d.vertex.*;\nimport com.yourname.radaraddon.fleet.client.SamNode;\nimport java.io.*;import java.nio.file.*;import java.util.*;\nclass UmpkVertices implements VertexConsumer {\n final List<Double> xyz=new ArrayList<>();\n public VertexConsumer vertex(double x,double y,double z){xyz.add(x);xyz.add(y);xyz.add(z);return this;}\n public VertexConsumer color(int r,int g,int b,int a){return this;}\n public VertexConsumer uv(float u,float v){return this;}\n public VertexConsumer overlayCoords(int u,int v){return this;}\n public VertexConsumer uv2(int u,int v){return this;}\n public VertexConsumer normal(float x,float y,float z){return this;}\n public void endVertex(){}public void defaultColor(int r,int g,int b,int a){}public void unsetDefaultColor(){}\n}\npublic class UmpkRenderHarness {\n public static void main(String[] args)throws Exception{\n  try(DataOutputStream out=new DataOutputStream(new FileOutputStream(args[1]))){\n   for(String base:new String[]{"fab3000","fab9000"}){\n    var document=JsonParser.parseString(Files.readString(Path.of(args[0],base+"_umpk.json"))).getAsJsonObject();\n    List<SamNode>nodes=new ArrayList<>();for(var node:document.getAsJsonArray("nodes"))nodes.add(new SamNode(node.getAsJsonObject()));\n    for(float t:new float[]{-1,0,.5f,.65f,1,1.4f,1.8f,2.4f}){\n     PoseStack stack=new PoseStack();UmpkVertices vertices=new UmpkVertices();\n     for(SamNode node:nodes)node.draw(stack,vertices,0,0,-1,t<0?null:new float[]{t*20});\n     out.writeInt(vertices.xyz.size());for(double value:vertices.xyz)out.writeDouble(value);\n    }\n   }\n  }\n }\n}\n'

def real_render_check(jdk,classpath):
    with tempfile.TemporaryDirectory(prefix='umpk-render-') as folder:
        work=Path(folder);source=work/'UmpkRenderHarness.java';source.write_text(RENDER_HARNESS)
        inputs=[ROOT/PREFIX/'fleet/client/SamNode.java',ROOT/PREFIX/'fleet/client/SamTrack.java',source]
        cp=classpath.read_text().strip()
        result=subprocess.run([str(jdk/'bin/javac'),'--release','17','-proc:none','-cp',cp,'-d',str(work),*map(str,inputs)],capture_output=True,text=True)
        assert result.returncode==0,result.stderr
        output=work/'vertices.bin'
        result=subprocess.run([str(jdk/'bin/java'),'-cp',str(work)+os.pathsep+cp,'UmpkRenderHarness',str(ROOT/'src/main/resources/assets/radaraddon/sam_models'),str(output)],capture_output=True,text=True)
        assert result.returncode==0,result.stderr
        raw=output.read_bytes();offset=0;frames=0
        for base in ['fab3000','fab9000']:
            doc=json.loads((ROOT/'src/main/resources/assets/radaraddon/sam_models'/(base+'_umpk.json')).read_text())
            for t in [None,0,.5,.65,1,1.4,1.8,2.4]:
                size=struct.unpack_from('>I',raw,offset)[0];offset+=4
                actual=struct.unpack_from('>'+'d'*size,raw,offset);offset+=8*size
                # Runtime emits four vertices per Sam quad; the fourth repeats the third triangle corner.
                actual=[actual[i:i+3] for q in range(0,size,12) for i in [q,q+3,q+6]]
                expected=[v for group in sam_points(doc,t).values() for v in group]
                assert len(actual)==len(expected)
                delta=max(abs(x-y) for a,b in zip(actual,expected) for x,y in zip(a,b))
                assert delta<4e-6,(base,t,delta)
                frames+=1
        assert offset==len(raw)
        return {'frames':frames,'production':'SamNode.draw + SamTrack + actual Forge PoseStack/Axis/JOML','max_tolerance':4e-6}

def main():
    # --baseline: integrate right before the FAB-UMPK merge
    ap=argparse.ArgumentParser();ap.add_argument('--jdk',type=Path);ap.add_argument('--baseline',default='a71bf0d5');ap.add_argument('--report',type=Path);ap.add_argument('--skip-mutations',action='store_true');ap.add_argument('--render-classpath',type=Path);args=ap.parse_args()
    jdk=args.jdk or (Path(os.environ['JAVA_HOME']) if os.environ.get('JAVA_HOME') else Path(shutil.which('javac') or '').resolve().parents[1])
    report={'baseline':args.baseline,'scope':'production Java with world stand-ins; no game runtime','mutations':[]}
    with tempfile.TemporaryDirectory(prefix='fab-umpk-') as folder:
        tmp=Path(folder);r=compile_run(ROOT,tmp/'candidate',jdk,HARNESS);print(r.stdout);assert r.returncode==0,r.stderr
        report['java']=r.stdout
        old=compile_run(ROOT,tmp/'old',jdk,LEGACY_HARNESS,baseline=args.baseline);new=compile_run(ROOT,tmp/'legacy',jdk,LEGACY_HARNESS)
        assert old.returncode==new.returncode==0,(old.stderr,new.stderr);assert old.stdout==new.stdout,(old.stdout,new.stdout)
        report['legacy_bitwise_traces']=new.stdout;print('PASS legacy traces bit-identical (3 types x 2 GPS states)')
        # Old code demonstrably lacks the appended feature while the legacy parity harness is healthy.
        old_type=subprocess.check_output(['git','show',args.baseline+':'+PREFIX+'munitions/heavy/HeavyBombType.java'],cwd=ROOT,text=True)
        assert 'FAB3000_UMPK' not in old_type and 'FAB9000_UMPK' not in old_type
        old_feature=subprocess.run([str(jdk/'bin/java'),'-DrequireUmpk=true','-cp',str(tmp/'old/out'),'com.yourname.radaraddon.munitions.heavy.LegacyFlightHarness'],capture_output=True,text=True)
        new_feature=subprocess.run([str(jdk/'bin/java'),'-DrequireUmpk=true','-cp',str(tmp/'legacy/out'),'com.yourname.radaraddon.munitions.heavy.LegacyFlightHarness'],capture_output=True,text=True)
        assert old_feature.returncode!=0 and 'No enum constant' in old_feature.stderr and new_feature.returncode==0
        report['old_feature']={'baseline_exit':old_feature.returncode,'baseline_error':old_feature.stderr.splitlines()[0],'new_exit':new_feature.returncode}
        print('PASS new type gate fails on actual old enum, passes on new enum')
        if not args.skip_mutations:
            math_file=NEW[0];flight_file=NEW[2]
            mutants={
             'powered-turn':{math_file:[('v[0]=(ax*c+px*sn)*s;','v[0]=(ax*c+px*sn)*s*1.1;')]},
             'wrong-glide-ratio':{math_file:[('GLIDE_RATIO = 7.5','GLIDE_RATIO = 2.0')]},
             'cruise-speed-control-stall':{math_file:[('CONTROL_MPS = 30.0','CONTROL_MPS = 80.0')]},
             'ignore-target-flag':{math_file:[('if (target && finite && forward)','if (finite && forward)')]},
             'unlimited-turn':{math_file:[('double angle=Math.acos(dot), limit=maxTurn(s);','double angle=Math.acos(dot), limit=3.14;')]},
             'folded-has-lift':{NEW[1]:[('return age >= OPEN;','return true;')]},
             'ground-overwrite':{flight_file:[('&& !inGround && !bomb.isInWater()','&& !bomb.isInWater()')]},
             'collision-overwrite':{flight_file:[('if (Math.abs(actual.x-movedBy.x*factor)>1e-7','if (false && (Math.abs(actual.x-movedBy.x*factor)>1e-7'),('factor-gravity)))>1e-7) return;','factor-gravity)))>1e-7)) return;')]},
             'stale-coordinate':{flight_file:[(' || !n.getBoolean("坐标模式")','')]},
            }
            for i,(name,change) in enumerate(mutants.items()):
                killed=compile_run(ROOT,tmp/f'mutation{i}',jdk,HARNESS,mutations=change)
                assert killed.returncode!=0,'mutation escaped '+name
                assert 'AssertionError' in killed.stderr,killed.stderr
                reason=next(s for s in killed.stderr.splitlines() if 'AssertionError' in s)
                report['mutations'].append({'name':name,'caught':reason});print('PASS mutation',name,reason)
    report['asset_gates']=asset_check(ROOT);print('PASS asset gates',report['asset_gates'])
    report['kit_texture_gates']=kit_texture_check(ROOT);print('PASS kit texture gates',report['kit_texture_gates'])
    if not args.skip_mutations:
        import copy
        asset=json.loads((ROOT/'src/main/resources/assets/radaraddon/sam_models/fab3000_umpk.json').read_text())
        def nodes(n):
            yield n
            for c in n['children']:yield from nodes(c)
        for name in ['wrong-roll-axis','wrong-hinge','demo-translation','single-color-kit']:
            changed=copy.deepcopy(asset);roll=changed['nodes'][0]
            if name=='wrong-roll-axis':
                for key in roll['launch']['r']:key[1],key[2]=key[2],key[1]
            elif name=='wrong-hinge':next(n for n in nodes(roll) if n['name']=='kit_wing_left')['p'][0]+=.5
            elif name=='demo-translation':roll['launch']['p']=[[0,0,0,0],[1,0,0,-2]]
            else:
                for n in nodes(roll):
                    if n['name'].startswith('kit_wing_'):
                        for q in n['q']:
                            for i in [0,8,16,24]:q[i+3:i+5]=[101/512,3/512]
            try:
                asset_check(ROOT,{'fab3000':changed})
                if name=='single-color-kit':kit_texture_check(ROOT,{'fab3000':changed})
            except AssertionError:report['mutations'].append({'name':name,'caught':'GLTF/SamNode transform mismatch'});print('PASS mutation',name)
            else:raise AssertionError('asset mutation escaped '+name)
    # Unchanged legacy source/resources (in addition to the actual legacy tick parity above).
    for rel in ['munition/BombAero.java','munition/BombBallistics.java','munition/BombDrag.java','guidance/JdamGpsSteer.java','bread/procedures/EarthpenetratorbombtrailProcedure.java']:
        baseline=subprocess.check_output(['git','show',args.baseline+':'+PREFIX+rel],cwd=ROOT);assert baseline==(ROOT/PREFIX/rel).read_bytes(),rel
    for name in ['fab3000','fab9000','gbu57']:
        for rel in [f'sam_models/{name}.json',f'textures/sam/{name}.png']:
            p='src/main/resources/assets/radaraddon/'+rel;assert subprocess.check_output(['git','show',args.baseline+':'+p],cwd=ROOT)==(ROOT/p).read_bytes(),p
    print('PASS old flight source and model/texture bytes unchanged')
    if args.render_classpath:
        report['real_renderer']=real_render_check(jdk,args.render_classpath);print('PASS production SamNode renderer',report['real_renderer'])
    report['passed']=True
    if args.report:args.report.parent.mkdir(parents=True,exist_ok=True);args.report.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print('PASS FAB-UMPK')

if __name__=='__main__':main()
