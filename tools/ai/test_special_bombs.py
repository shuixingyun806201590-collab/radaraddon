"""Special ammunition parameters, real exported meshes, full-size bay release clearance and resource wiring."""
from pathlib import Path
import json, subprocess, tempfile, re
import numpy as np
from PIL import Image
from test_model_fit import points, bounds, separate
from import_kg_bombs import ROOT, RES, ASSETS, parse, lug_top
from test_kg_bay_runtime import method

MARKS=[(f'fire{k}',ASSETS/f'incendiary_bomb_20261104/incendiary_{k}') for k in (250,500,1000)]
MARKS += [(f'cluster{k}',ASSETS/f'unguided_cluster_20261104/cluster_{i}') for i,k in enumerate((250,500,1000),1)]

def parameters():
    p='com/yourname/radaraddon/'
    files={p+'munitions/kg/KgBombType.java':(ROOT/'src/main/java'/p/'munitions/kg/KgBombType.java').read_text(encoding='utf-8'),
      'net/minecraft/util/StringRepresentable.java':'package net.minecraft.util;public interface StringRepresentable{String getSerializedName();}',
      p+'munitions/TaovHeBlast.java':'package com.yourname.radaraddon.munitions;public class TaovHeBlast{public static float HEAVY_BOMB_POWER=18,CLUSTER_POWER=10;}',
      'Probe.java':'''import com.yourname.radaraddon.munitions.kg.KgBombType;public class Probe{
      static int n;static void ok(boolean v){n++;if(!v)throw new AssertionError(n);}
      public static void main(String[]a){int[] kg={110,240,540,870};for(int i=0;i<4;i++){var t=KgBombType.values()[i];ok(t.rackKind==23&&t.tntKg==kg[i]);ok(Math.abs(t.power()-18*Math.cbrt(kg[i]/110.0))<1e-5);}
      for(var t:KgBombType.values())if(t.fire()||t.cluster()){ok(t.tntKg==0);ok(t.massClassKg==250||t.massClassKg==500||t.massClassKg==1000);ok(t.effectScale()>0);ok(t.cluster()?t.power()==10:Math.abs(t.power()-6*t.effectScale())<1e-5);}
      ok(KgBombType.FIRE500.power()==6);ok(KgBombType.FIRE250.power()<6&&KgBombType.FIRE1000.power()>6);
      ok(KgBombType.CLUSTER1000.bayLift()==.04);System.out.println("PASS "+n+" production tier assertions");}}'''}
    with tempfile.TemporaryDirectory(prefix='special-tier-') as tmp:
        paths=[]
        for name,body in files.items():
            f=Path(tmp)/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');paths.append(str(f))
        subprocess.run(['javac','-encoding','UTF-8','-d',tmp,*paths],check=True)
        subprocess.run(['java','-cp',tmp,'Probe'],check=True)

def assets():
    alltag=json.loads((RES.parents[1]/'data/radaraddon/tags/entity_types/bomb.json').read_text())['values']
    for mark,source in MARKS:
        original=np.array(parse(source.with_suffix('.obj'))[0]);extent=original.max(0)-original.min(0)
        nodes={n['name']:n for n in json.loads((RES/f'sam_models/{mark}_bomb_bay.json').read_text())['nodes']}
        atlas=Image.open(RES/f'textures/sam/{mark}_bomb_bay.png').convert('RGBA');boxes=[]
        for slot in range(6):
            node=nodes[f'missile_{slot}'];lo,hi=bounds(points(node));boxes.append((lo,hi))
            assert np.max(np.abs(hi-lo-extent))<2e-5,(mark,'scaled')
            assert lo[1]>=0 and hi[1]<=5 and lo[0]>=-3 and hi[0]<=3 and lo[2]>=-2 and hi[2]<=2
            sweep=(lo.copy(),hi.copy());sweep[0][1]=-20
            for lower in range(slot//2*2):
                rail=nodes[f'slide_{lower}'];assert separate(sweep,bounds(points(rail)+np.array(rail['launch']['p'][-1][1:]))),(mark,slot,'rail')
                for k in (0,1):
                    arm=nodes[f'arm_{lower}_{k}'];pivot=np.array(arm['p']);scale=np.array(arm['launch']['s'][-1][1:]);assert separate(sweep,bounds((points(arm)-pivot)*scale+pivot)),(mark,slot,'arm')
            for q in node['q']:
                uv=np.array([q[i+3:i+5] for i in range(0,32,8)]).mean(0)
                assert atlas.getpixel(tuple(np.clip((uv*atlas.width).astype(int),0,atlas.width-1)))[3]>0,(mark,'blank face')
        assert all(separate(a,b) for i,a in enumerate(boxes) for b in boxes[i+1:]),mark
        for kind,name in [('item',mark+'_bomb'),('block',mark+'_bomb_rack')]:
            model=json.loads((RES/f'models/{kind}/{name}.json').read_text());assert model['loader']=='forge:obj'
            obj=(RES/f'models/{kind}/{name}.obj').read_text();assert all(len(l.split())==4 for l in obj.splitlines() if l.startswith('f '))
            mtl=(RES/f'models/{kind}/{name}.mtl').read_text()
            for tex in re.findall(r'map_Kd radaraddon:(\S+)',mtl):assert (RES/f'textures/{tex}.png').is_file()
        loot=json.loads((RES.parents[1]/f'data/radaraddon/loot_tables/blocks/{mark}_bomb_rack.json').read_text())
        assert [e['name'] for pool in loot['pools'] for e in pool['entries']]==['radaraddon:kg_bomb_rack',f'radaraddon:{mark}_bomb']
        assert any(v['id']==f'radaraddon:{mark}_bomb' for v in alltag)
        for lang in ('en_us','zh_cn'):
            text=json.loads((RES/f'lang/{lang}.json').read_text(encoding='utf-8'))
            assert all(k in text for k in (f'item.radaraddon.{mark}_bomb',f'block.radaraddon.{mark}_bomb_rack',f'entity.radaraddon.{mark}_bomb'))
    print('PASS six special bomb resources, 36 full-size bay slots, opaque UV centres and retracted-rail clearance')

def fire_fields():
    body=method('munitions/BreadSpreadFields.java','private static void add(ServerLevel sl, double x, double y, double z, boolean napalm, double scale)')
    body=body.replace('com.yourname.radaraddon.radionet.MiluNoGrief.taggedNear(sl, new net.minecraft.world.phys.Vec3(x, y, z))','sl.noGrief')
    code="""import java.util.*;public class FieldsProbe{
      static List<BreadSpreadSnap> FIELDS=new ArrayList<>();static int MAX_EACH=4;
      static boolean farCoord(double x,double z){return Math.abs(x)>1000000||Math.abs(z)>1000000;}
      static class BreadSpreadSnap{boolean napalm,noGrief;int lastStep;BreadSpreadSnap(String d,double x,double y,double z,boolean n,int last){napalm=n;lastStep=last;}}
      static class ServerLevel{boolean noGrief;Random random=new Random(1);String dimension(){return "overworld";}}
      BODY
      static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError(checks);}
      public static void main(String[]a){var l=new ServerLevel();
       for(int kg:new int[]{250,500,1000}){FIELDS.clear();l.random=new Random(1);add(l,0,80,0,true,Math.cbrt(kg/500.0));int n=FIELDS.get(0).lastStep;
        ok(kg==250?n==12||n==13:kg==500?n==15||n==16:n==19||n==20);}
       l.noGrief=true;add(l,0,80,0,true,1);ok(FIELDS.get(FIELDS.size()-1).noGrief);
       for(int i=0;i<10;i++)add(l,0,80,0,true,Math.cbrt(2));ok(FIELDS.size()==4);
       FIELDS.clear();add(l,0,80,0,false,1);ok(!FIELDS.get(0).napalm&&FIELDS.get(0).lastStep>=15&&FIELDS.get(0).lastStep<=16);
       FIELDS.clear();add(null,0,80,0,true,1);add(l,28000000,80,0,true,1);ok(FIELDS.isEmpty());System.out.println("PASS "+checks+" production spread-field assertions");}}
    """.replace('BODY',body)
    with tempfile.TemporaryDirectory(prefix='special-field-') as tmp:
        p=Path(tmp)/'FieldsProbe.java';p.write_text(code,encoding='utf-8')
        subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],check=True);subprocess.run(['java','-cp',tmp,'FieldsProbe'],check=True)

if __name__=='__main__':parameters();assets();fire_fields()
