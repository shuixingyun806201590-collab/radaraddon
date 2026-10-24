"""Import the authored S25-O meshes without re-centering or altering their scale."""
from pathlib import Path
import json, math, shutil
import import_obj_mesh as mesh

ROOT=Path(__file__).resolve().parents[2]
ART=ROOT/'art/s25o'
RES=ROOT/'src/main/resources'
OUT=RES/'assets/radaraddon'

def write(path,data):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(data,ensure_ascii=False,separators=(',',':')),encoding='utf8')

def convert(name):
    data=mesh.missile(ART/(name+'.obj'),name,False)[0]
    data['source']='art/s25o/'+name+'.obj (shared origin)'
    return data

folded=convert('s25o_folded')
flight=convert('s25o_flight')
vs,uv,objects=mesh.parse(ART/'s25o_flight.obj')
nodes=[]
for o in objects:
    n=mesh.node(o['name'], -1, mesh.quads(o['faces'],vs,uv,0))
    if o['name'].startswith(('Tail_blade_','Tail_rib_')):
        i=int(o['name'].rsplit('_',1)[1])-1
        phi=i*math.pi/2
        n['p']=[round(-.09*math.cos(phi),6),1.46,round(.09*math.sin(phi),6)]
        axis=2 if i%2==0 else 0
        angle=-math.degrees(math.atan2(.495,.35))*(1 if i<2 else -1)
        n['cell']=0
        n['launch']['r']=[]
        # Remain folded through initial tube clearance, then smoothly unfold at each root.
        for t,u in [(0,0),(.10,0),(.20,.13),(.40,.68),(.60,1)]:
            xyz=[0,0,0];xyz[axis]=angle*(1-u);n['launch']['r'].append([t,*xyz])
    nodes.append(n)
flight['nodes']=nodes
for id,data in [('s25o',flight),('s25o_folded',folded),('o25_tube',convert('o25_launcher'))]:
    write(OUT/'sam_models'/(id+'.json'),data)
    shutil.copyfile(ART/'s25o_atlas.png',OUT/'textures/sam'/(id+'.png'))
for id in ('s25o','o25_launcher'):
    write(OUT/'models/item'/(id+'.json'),{'parent':'builtin/entity','textures':{'particle':'radaraddon:sam/s25o'}})
write(OUT/'models/block/o25_launcher.json',{'textures':{'particle':'radaraddon:sam/o25_tube'},'elements':[]})
write(OUT/'blockstates/o25_launcher.json',{'variants':{'':{'model':'radaraddon:block/o25_launcher'}}})
write(RES/'data/radaraddon/recipes/s25o.json',{'type':'minecraft:crafting_shaped','pattern':['III','TGT','IFI'],
    'key':{'I':{'item':'minecraft:iron_ingot'},'T':{'item':'minecraft:tnt'},'G':{'item':'minecraft:gunpowder'},'F':{'item':'minecraft:fire_charge'}},'result':{'item':'radaraddon:s25o'}})
write(RES/'data/radaraddon/recipes/o25_launcher.json',{'type':'minecraft:crafting_shaped','pattern':[' R ','I I','III'],
    'key':{'I':{'item':'minecraft:iron_ingot'},'R':{'item':'radaraddon:rack'}},'result':{'item':'radaraddon:o25_launcher'}})
write(RES/'data/radaraddon/loot_tables/blocks/o25_launcher.json',{'type':'minecraft:block','pools':[
    {'rolls':1,'entries':[{'type':'minecraft:item','name':'radaraddon:o25_launcher'}],'conditions':[{'condition':'minecraft:survives_explosion'}]},
    {'rolls':1,'entries':[{'type':'minecraft:item','name':'radaraddon:s25o'}],'conditions':[{'condition':'minecraft:survives_explosion'},
     {'condition':'minecraft:block_state_property','block':'radaraddon:o25_launcher','properties':{'ammo':'1'}}]}]})
for lang,labels in {
 'zh_cn':{'item.radaraddon.s25o':'S-25-O 重型航空火箭弹','block.radaraddon.o25_launcher':'O-25 单管火箭发射筒',
          'entity.radaraddon.s25o_rocket':'S-25-O 火箭弹','fleet.radaraddon.s25o_help':'无制导 · 单发 O-25 · 短时点火后弹道飞行；下降至地面约5格空爆，接触备用。'},
 'en_us':{'item.radaraddon.s25o':'S-25-O Heavy Aerial Rocket','block.radaraddon.o25_launcher':'O-25 Single Rocket Launcher',
          'entity.radaraddon.s25o_rocket':'S-25-O Rocket','fleet.radaraddon.s25o_help':'Unguided · Single-shot O-25 · Short boost then ballistic coast; descending airburst at ~5 blocks, contact backup.'}
}.items():
    p=OUT/'lang'/(lang+'.json');data=json.loads(p.read_text(encoding='utf8'));data.update(labels)
    p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
print('S25O: animated flight mesh, folded payload, persistent O25 tube, items, recipes, loot and languages imported')
