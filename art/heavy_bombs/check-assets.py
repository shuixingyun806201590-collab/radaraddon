"""Cross-format checks on generated art, including the existing SamNode input contract."""
import json, math, struct, hashlib
from collections import Counter
from pathlib import Path
import numpy as np
from PIL import Image
ROOT=Path(__file__).resolve().parent
reports=[]
for spec in json.loads((ROOT/'manifest.json').read_text(encoding='utf8')):
    sets={}
    for state,name in spec['variants'].items():
        folder=ROOT/'models'/name
        gltf=json.loads((folder/'model.gltf').read_text(encoding='utf8'))
        blob=(folder/'model.bin').read_bytes()
        def arr(index):
            a=gltf['accessors'][index];v=gltf['bufferViews'][a['bufferView']]
            width={'VEC2':2,'VEC3':3}[a['type']]
            return np.frombuffer(blob,dtype='<f4',count=a['count']*width,offset=v.get('byteOffset',0)+a.get('byteOffset',0)).reshape(-1,width)
        raw=json.loads((ROOT/'game_ready/assets/radaraddon/sam_models'/f'{name}.json').read_text())
        assert len(raw['nodes'])==len(gltf['meshes'])
        total=0;groups={}
        for node,mesh in zip(raw['nodes'],gltf['meshes']):
            assert node['cell']==-1 and node['children']==[]
            assert node['p']==node['r']==[0,0,0]
            for key in ['ready','launch']:
                assert node[key]=={'p':[],'r':[],'s':[]}
            q=np.array(node['q']);assert q.shape[1]==32 and np.isfinite(q).all()
            verts=q.reshape(-1,4,8)
            assert np.array_equal(verts[:,2],verts[:,3]) # triangle encoded as MC quad
            flat=verts[:,:3].reshape(-1,8)
            attr=mesh['primitives'][0]['attributes']
            # Decode game coordinate convention back to art coordinates.
            assert np.allclose(flat[:,[1,2,0]],arr(attr['POSITION']),atol=5e-7)
            assert np.allclose(flat[:,[6,7,5]],arr(attr['NORMAL']),atol=5e-7)
            assert np.allclose(flat[:,3:5],arr(attr['TEXCOORD_0']),atol=1e-7)
            assert ((flat[:,3:5]>=0)&(flat[:,3:5]<=1)).all()
            p=flat[:,:3].reshape(-1,3,3)
            assert (np.linalg.norm(np.cross(p[:,1]-p[:,0],p[:,2]-p[:,0]),axis=1)>1e-9).all()
            if node['name'] in ['tail_fins','fins','long_fins']:
                assert np.einsum('ij,ij->i',p[:,0],np.cross(p[:,1],p[:,2])).sum()>0,'Inward fin winding'
            if spec['name']=='fab9000' and node['name']=='shell':
                edges=Counter()
                for tri in np.round(p,6):
                    for i in range(3):edges[tuple(sorted((tuple(tri[i]),tuple(tri[(i+1)%3]))))]+=1
                assert set(edges.values())=={2},'Open or nonmanifold shell'
                # Axial planar triangles must only cap the two exterior ends.
                ends=[p[:,:,1].min(),p[:,:,1].max()]
                for tri in p:
                    if np.ptp(tri[:,1])<1e-7:assert min(abs(tri[0,1]-v) for v in ends)<1e-6,'Internal section cap'
            assert np.allclose(np.linalg.norm(flat[:,5:8],axis=1),1,atol=1e-6)
            total+=len(q);groups[node['name']]=q
        assert (ROOT/'game_ready/assets/radaraddon/textures/sam'/f'{name}.png').read_bytes()==(folder/'palette.png').read_bytes()
        sets[state]=groups
        reports.append({'model':name,'triangles':total,'format_parity':'PASS'})
        if name=='fab9000':assert total<=500
    assert set(sets['loaded'])==set(sets['projectile'])|set(sets['empty'])
    for state in ['projectile','empty']:
        for group,quads in sets[state].items():
            assert np.array_equal(quads,sets['loaded'][group]),(spec['name'],state,group)
    mount=json.loads((ROOT/'models'/spec['name']/'mount.json').read_text(encoding='utf8'))
    assert mount['states']==spec['variants']
    assert mount['mount_block_anchor_m']==spec['mount_block_anchor_m']
    source=mount['rack_source'];assert source['scale']==1 and source['elements']==21
    assets=ROOT.parents[1]/'src/main/resources/assets/radaraddon'
    # Source hash was recorded on Windows; Git checkouts may normalize newlines.
    source_bytes=(assets/'models/custom/gua_jia_.json').read_bytes().replace(b'\r\n',b'\n')
    assert source['model_sha256'] in {hashlib.sha256(v).hexdigest() for v in
                                    (source_bytes,source_bytes.replace(b'\n',b'\r\n'))}
    texture=assets/'textures/block/gua_jia_.png'
    assert hashlib.sha256(texture.read_bytes()).hexdigest()==source['texture_sha256']
    original=Image.open(texture).convert('RGBA');packed=Image.open(ROOT/'models'/spec['variants']['empty']/'palette.png')
    assert np.array_equal(np.array(original),np.array(packed.crop((2,446,66,510))))
    q=sets['empty']['existing_rack'].reshape(-1,4,8)[:,:,:3].copy()
    q[:,:,1]-=source['mid'];q[:,:,2]-=source['height']
    if 'rack_reference' in globals():assert np.allclose(q,rack_reference,atol=2e-7)
    else:rack_reference=q
print(json.dumps({'checks':reports,'assembled_coordinates':'PASS','states':'9 assets / 3 weapons','runtime':'NOT_RUN'},indent=2))
