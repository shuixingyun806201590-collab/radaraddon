"""Convert the delivered GLTF into existing SamNode data, keeping the authored rigid-part hierarchy.
No art regeneration. Sam space = (art Z, art X, art Y). Drop only the demonstration translation.
"""
from pathlib import Path
import json, math, struct, shutil
ROOT=Path(__file__).resolve().parents[2]
ART=ROOT/'art/fab_glide_kit/models'
RES=ROOT/'src/main/resources'
ASSET=RES/'assets/radaraddon'
# Reuse the bomb's existing clean pixel-painted panel, without changing any texture pixels or body UVs.
# The delivered kit used half-pixel swatches; its large wings consequently appeared completely untextured.
KIT_PANEL_RECTS={'fab3000':(100,2,143,8),'fab9000':(85,2,143,14)}

def kit_uvs(base,name,vertices,normals,original):
    if not name.startswith(('kit_wing_','kit_spine_','kit_rear_cover_')):return original
    lo=[min(v[k] for v in vertices) for k in range(3)]
    span=[max(v[k] for v in vertices)-lo[k] for k in range(3)]
    # Art-space broad faces are in X/Z. The longest direction follows the panel's long texture axis.
    u,v=(2,0) if span[2]>span[0] else (0,2)
    if span[u]<1e-9 or span[v]<1e-9:return original
    x0,y0,x1,y1=KIT_PANEL_RECTS[base]
    mapped=[]
    for p,n,uv in zip(vertices,normals,original):
        if abs(n[1])<.9:mapped.append(uv);continue
        # Half-texel inset keeps the thin atlas gutters from bleeding onto the face.
        mapped.append(((x0+.5+(x1-x0-1)*(p[u]-lo[u])/span[u])/512,
                       (y0+.5+(y1-y0-1)*(p[v]-lo[v])/span[v])/512))
    return mapped

def convert(base):
    folder=ART/(base+'_animated'); doc=json.loads((folder/'model.gltf').read_text()); blob=(folder/'model.bin').read_bytes()
    def data(index):
        a=doc['accessors'][index];view=doc['bufferViews'][a['bufferView']];width={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[a['type']]
        assert a['componentType']==5126 and 'byteStride' not in view
        flat=struct.unpack_from('<'+'f'*(width*a['count']),blob,view.get('byteOffset',0)+a.get('byteOffset',0))
        return [flat[i:i+width] for i in range(0,len(flat),width)]
    def cycle(v):return [round(v[2],7),round(v[0],7),round(v[1],7)]
    animations={}
    for channel in doc['animations'][0]['channels']:
        target=channel['target'];node=doc['nodes'][target['node']]
        if node['name']=='release_motion':continue
        assert target['path']=='rotation'
        axis=0 if node['name']=='bomb_roll' else 1
        sampler=doc['animations'][0]['samplers'][channel['sampler']]
        keys=[]
        for t,q in zip(data(sampler['input']),data(sampler['output'])):
            assert sum(abs(q[i]) for i in range(3) if i!=axis)<1e-6
            e=[0,0,0];e[axis]=math.degrees(2*math.atan2(q[axis],q[3]));keys.append([round(t[0],6),*cycle(e)])
        animations[target['node']]=keys
    def walk(index,parent):
        n=doc['nodes'][index];p=[parent[i]+n.get('translation',[0,0,0])[i] for i in range(3)]
        # Ignore GLTF animated default rotations. ready/launch below own all deployment rotations.
        result={'name':n['name'],'cell':0,'p':cycle(p),'r':[0,0,0],'q':[],'children':[],
                'ready':{'p':[],'r':[],'s':[]},'launch':{'p':[],'r':[],'s':[]}}
        if index in animations:
            result['ready']['r']=[[0,*animations[index][0][1:]]]
            result['launch']['r']=animations[index]
        if 'mesh' in n:
            for prim in doc['meshes'][n['mesh']]['primitives']:
                assert 'indices' not in prim
                a=prim['attributes'];v=data(a['POSITION']);normal=data(a['NORMAL']);uv=data(a['TEXCOORD_0'])
                uv=kit_uvs(base,n['name'],v,normal,uv)
                for t in range(0,len(v),3):
                    row=[]
                    for i in [t,t+1,t+2,t+2]:row.extend([*cycle([v[i][k]+p[k] for k in range(3)]),*uv[i],*cycle(normal[i])])
                    result['q'].append(row)
        for child in n.get('children',[]):result['children'].append(walk(child,p))
        return result
    root=next(i for i,n in enumerate(doc['nodes']) if n['name']=='bomb_roll')
    model={'nodes':[walk(root,[0,0,0])]};name=base+'_umpk'
    (ASSET/'sam_models'/f'{name}.json').write_text(json.dumps(model,separators=(',',':'))+'\n')
    shutil.copy2(folder/'palette.png',ASSET/'textures/sam'/f'{name}.png')
    for relative in [f'assets/radaraddon/blockstates/{base}_rack.json',f'assets/radaraddon/models/item/{base}.json',f'data/radaraddon/loot_tables/blocks/{base}_rack.json']:
        source=RES/relative;dest=RES/relative.replace(base,name)
        dest.write_text(source.read_text().replace(base,name))
    return name

if __name__=='__main__':
    for base in ['fab3000','fab9000']:print('converted',convert(base))
