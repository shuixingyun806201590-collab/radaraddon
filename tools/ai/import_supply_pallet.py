"""Bake the approved cargo pallet into a normal Forge OBJ block. Python stdlib only."""
from pathlib import Path
import json
import struct
import shutil
import math

ROOT=Path(__file__).resolve().parents[2]
SOURCE=ROOT/'art/supply_pallet/models/supply_pallet'
RES=ROOT/'src/main/resources'
A=RES/'assets/radaraddon'
J=ROOT/'src/main/java/com/yourname/radaraddon/bread/deco'
SCALE=.4

def write(p,data):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf8')

def main():
    d=json.loads((SOURCE/'model.gltf').read_text())
    blobs=[(SOURCE/b['uri']).read_bytes() for b in d['buffers']]
    def acc(i):
        a=d['accessors'][i];v=d['bufferViews'][a['bufferView']]
        n={'SCALAR':1,'VEC2':2,'VEC3':3}[a['type']]
        f={5126:'f',5125:'I',5123:'H'}[a['componentType']]
        fmt='<'+f*n;size=struct.calcsize(fmt);stride=v.get('byteStride',size)
        start=v.get('byteOffset',0)+a.get('byteOffset',0)
        return [struct.unpack_from(fmt,blobs[v['buffer']],start+k*stride) for k in range(a['count'])]
    obj=['# Approved supply pallet; uniform 0.4 scale, centered on a single block.',
         'mtllib radaraddon:models/block/supply_pallet.mtl','usemtl pallet']
    bounds={};index=1;triangles=0
    def visit(i,shift=(0,0,0),group='chassis'):
        nonlocal index,triangles
        node=d['nodes'][i]
        assert 'matrix' not in node and node.get('rotation',[0,0,0,1])==[0,0,0,1]
        assert node.get('scale',[1,1,1])==[1,1,1], 'Authored source now needs a full transform importer'
        shift=tuple(a+b for a,b in zip(shift,node.get('translation',[0,0,0])))
        if 'mesh' not in node:group=node.get('name',group)
        else:
            obj.append('g '+node['name'])
            for primitive in d['meshes'][node['mesh']]['primitives']:
                assert primitive.get('mode',4)==4
                at=primitive['attributes'];pos=acc(at['POSITION']);uv=acc(at['TEXCOORD_0']);norm=acc(at['NORMAL'])
                ids=[v[0] for v in acc(primitive['indices'])] if 'indices' in primitive else list(range(len(pos)))
                assert len(pos)==len(uv)==len(norm) and len(ids)%3==0
                for p,t,n in zip(pos,uv,norm):
                    v=[(p[k]+shift[k])*SCALE+(.5 if k!=1 else 0) for k in range(3)]
                    bounds.setdefault(group,[]).append(v)
                    obj.append('v '+' '.join(f'{x:.7f}' for x in v))
                    # glTF UV is already top-left, Forge flip_v=false preserves it.
                    obj.append('vt '+' '.join(f'{x:.7f}' for x in t))
                    obj.append('vn '+' '.join(f'{x:.7f}' for x in n))
                for start in range(0,len(ids),3):
                    face=ids[start:start+3];assert all(0<=v<len(pos) for v in face)
                    def f(seq,back=False):return 'f '+' '.join(f'{index+v}/{index+v}'+('' if back else f'/{index+v}') for v in seq)
                    obj.append(f(face));triangles+=1
                    # The source is double-sided; only canvas is an open sheet requiring back faces.
                    if group=='canvas':obj.append(f(list(reversed(face)),True))
                index+=len(pos)
        for child in node.get('children',[]):visit(child,shift,group)
    for i in d['scenes'][d.get('scene',0)]['nodes']:visit(i)
    allv=[v for group in bounds.values() for v in group]
    assert all(-1e-6<=x<=1.000001 for v in allv for x in v)
    out=A/'models/block';out.mkdir(parents=True,exist_ok=True)
    (out/'supply_pallet.obj').write_text('\n'.join(obj)+'\n',encoding='utf8')
    (out/'supply_pallet.mtl').write_text('newmtl pallet\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/supply_pallet\n',encoding='utf8')
    (A/'textures/block').mkdir(parents=True,exist_ok=True)
    shutil.copyfile(SOURCE/'palette.png',A/'textures/block/supply_pallet.png')
    write(out/'supply_pallet.json',{'parent':'minecraft:block/block','loader':'forge:obj','model':'radaraddon:models/block/supply_pallet.obj','automatic_culling':False,'flip_v':False,'shade_quads':True,'render_type':'minecraft:cutout','textures':{'particle':'radaraddon:block/supply_pallet'}})
    write(A/'models/item/supply_pallet.json',{'parent':'radaraddon:block/supply_pallet','display':{
        'gui':{'rotation':[30,225,0],'translation':[0,1,0],'scale':[.85,.85,.85]},
        'ground':{'translation':[0,3,0],'scale':[.5,.5,.5]},
        'fixed':{'scale':[.8,.8,.8]}}})
    write(A/'blockstates/supply_pallet.json',{'variants':{f'facing={direction}':{'model':'radaraddon:block/supply_pallet','y':angle} for direction,angle in [('north',0),('east',90),('south',180),('west',270)]}})
    # Boxes per authored rigid group, not a full opaque cube. Canvas/straps are cosmetic.
    boxes=[]
    for group in ('chassis','lower_left','lower_right','upper_left','upper_right'):
        ps=bounds[group];boxes.append([min(p[k] for p in ps)*16 for k in range(3)]+[max(p[k] for p in ps)*16 for k in range(3)])
    arrays={}
    for name,angle in [('NORTH',0),('EAST',90),('SOUTH',180),('WEST',270)]:
        c,s=math.cos(math.radians(angle)),math.sin(math.radians(angle));rot=[]
        for x0,y0,z0,x1,y1,z1 in boxes:
            corners=[(8+c*(x-8)-s*(z-8),8+s*(x-8)+c*(z-8)) for x in (x0,x1) for z in (z0,z1)]
            rot.extend([min(p[0] for p in corners),y0,min(p[1] for p in corners),max(p[0] for p in corners),y1,max(p[1] for p in corners)])
        arrays[name]=rot
    J.mkdir(parents=True,exist_ok=True)
    (J/'SupplyPalletShape.java').write_text('package com.yourname.radaraddon.bread.deco;\n\n/** Generated from the approved cargo mesh; block pixels, no neighbouring-block collision. */\npublic final class SupplyPalletShape {\n private SupplyPalletShape() {}\n'+''.join(' public static final double[] '+k+' = {'+','.join(f'{x:.5f}' for x in v)+'};\n' for k,v in arrays.items())+'}\n',encoding='utf8')
    write(RES/'data/radaraddon/loot_tables/blocks/supply_pallet.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'radaraddon:supply_pallet'}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    write(RES/'data/radaraddon/recipes/supply_pallet.json',{'type':'minecraft:crafting_shaped','pattern':['SWS','PCP','PPP'],'key':{'S':{'item':'minecraft:string'},'W':{'tag':'minecraft:wool'},'P':{'tag':'minecraft:planks'},'C':{'item':'minecraft:chest'}},'result':{'item':'radaraddon:supply_pallet'}})
    tag=RES/'data/minecraft/tags/blocks/mineable/axe.json'
    data=json.loads(tag.read_text()) if tag.exists() else {'replace':False,'values':[]}
    if 'radaraddon:supply_pallet' not in data['values']:data['values'].append('radaraddon:supply_pallet')
    write(tag,data)
    for lang,name in [('zh_cn','物资托盘（带货物）'),('en_us','Loaded Supply Pallet')]:
        p=A/'lang'/f'{lang}.json';data=json.loads(p.read_text(encoding='utf8'));data['block.radaraddon.supply_pallet']=name;write(p,data)
    print(f'Imported {triangles} source triangles, {len(bounds)} groups; bbox',[[min(p[k] for p in allv),max(p[k] for p in allv)] for k in range(3)])

if __name__=='__main__':main()
