"""Check measured geometry, inherited resources, immutable pylons and source scope."""
import io, json, tarfile, subprocess, re
import numpy as np
from inventory import ROOT,A,vertices,resolve
from calibrate import BASE,MODEL_DIR,core,JAVA_DIR
from java_geometry import read_geometry

report=json.loads((ROOT/'docs/ai/reference/bread-mounted-scale.json').read_text(encoding='utf8'))
profiles={p['id']:p for p in report['profiles']}
archive=subprocess.check_output(['git','archive',BASE,MODEL_DIR],cwd=ROOT)
with tarfile.open(fileobj=io.BytesIO(archive)) as t:
    originals={f.name:json.load(t.extractfile(f)) for f in t if f.isfile() and f.name.endswith('.json')}
parts=0;stationary=0;routes=[]
for change in report['models']:
    m=json.loads((ROOT/change['path']).read_text(encoding='utf8'));original=originals[change['path']]
    clean={k:v for k,v in m.items()if k not in ('loader','scale_parts')}
    assert clean==original,(change['path'],'original geometry/UV/texture/display altered')
    used=set()
    for part in m['scale_parts']:
        assert not used.intersection(part['elements']);used.update(part['elements'])
    assert sorted(set(range(len(m['elements'])))-used)==change['stationary_indices']
    stationary+=len(change['stationary_indices'])
    for d in change['parts']:
        p=profiles[d['profile']];matrix=np.array(d['matrix']);els=[m['elements'][i]for i in d['indices']]
        assert np.isfinite(matrix).all() and (matrix.diagonal()>0).all()
        points=np.vstack([vertices(e)for e in els])/16;body=core(els)/16
        transformed=points@matrix[:,:3].T+matrix[:,3];body_after=body@matrix[:,:3].T+matrix[:,3]
        assert abs(np.ptp(transformed,axis=0)[2]-p['applied_length'])<1e-6
        assert np.ptp(matrix[:,:3].diagonal())<1e-9,'nonuniform stretch'
        assert np.allclose(np.ptp(transformed,axis=0)/np.ptp(points,axis=0),matrix[0,0]),'silhouette ratio changed'
        if d['mounted']:
            assert abs(body_after.max(0)[1]-body.max(0)[1])<1e-6,'mount height changed'
        parts+=1
    key='radaraddon:'+change['path'].split('/models/')[1][:-5]
    children=[path for path,obj in originals.items()if obj.get('parent')==key and path not in report['preserved_aliases']]
    assert children,key
    for child in children:
        merged,_=resolve(child.split('/models/')[1][:-5])
        for element in merged['elements']:
            for face in element['faces'].values():
                texture=face['texture'];seen=set()
                while texture.startswith('#'):
                    assert texture not in seen;seen.add(texture);texture=merged['textures'][texture[1:]]
                assert (A/'textures'/(texture.split(':')[1]+'.png')).is_file(),(child,texture)
    routes.append({'model':key,'children':children})
for entity in report['entities']:
    p=profiles[entity['profile']]
    boxes,axis,points,body=read_geometry(JAVA_DIR/'model'/(entity['model']+'.java'))
    source=(ROOT/entity['path']).read_text(encoding='utf8')
    scales=re.findall(r'poseStack.scale\(([^)]+)\)',source)
    assert len(scales)==1,entity['path']
    scale=np.array([float(v.strip().rstrip('f')) for v in scales[0].split(',')])
    after=points/16*scale+entity['offset']
    assert abs(np.ptp(after,axis=0)[axis]-p['applied_length'])<1e-6
    assert np.ptp(scale)<1e-9,'nonuniform flight-model stretch'
    assert np.max(np.abs((after.min(0)+after.max(0))/2-(points.min(0)+points.max(0))/32))<1e-6
    assert source.index('poseStack.pushPose')<source.index('// Exterior scale')<source.index('model.renderToBuffer')<source.index('poseStack.popPose')
    texture=re.search(r'"(textures/[^"\s]+)"|"radaraddon:(textures/[^"\s]+)"',source)
    assert texture and (A/(texture[1] or texture[2])).is_file(),entity['path']
expected={c['path']for c in report['models']}|{e['path']for e in report['entities']}
expected.update(report['preserved_aliases'])
expected.add(report['preserved_parent'])
expected.update('src/main/java/com/yourname/radaraddon/client/model/'+name+'.java' for name in ('MountedOrdnanceGeometry','MountedOrdnanceLoader'))
for path in report['preserved_aliases']:
    merged,_=resolve(path.split('/models/')[1][:-5])
    original=originals[MODEL_DIR+'custom/ning_gu_qi_you_dan_.json']
    assert merged['elements']==original['elements'] and 'scale_parts' not in merged,'air-mine alias changed'
changed=subprocess.check_output(['git','diff','--name-only',BASE,'--','src'],cwd=ROOT).decode().splitlines()
changed+=subprocess.check_output(['git','ls-files','--others','--exclude-standard','--','src'],cwd=ROOT).decode().splitlines()
assert set(changed)==expected,('unexpected production scope',set(changed)^expected)
(ROOT/'build/bread-scale-preview/parent-routes.json').write_text(json.dumps(routes,ensure_ascii=False,indent=2),encoding='utf8')
print(f'PASS: {len(profiles)} profiles; {len(report["models"])} models; {parts} independent ammo transforms; {stationary} unchanged rack elements; {len(report["entities"])} flight renderers; texture inheritance and production diff scope.')
