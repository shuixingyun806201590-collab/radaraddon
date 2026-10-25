"""Generate client-only Bread model corrections from a pinned, immutable source.

Usage: python tools/ai/bread_scale/calibrate.py [--write]
Needs numpy. No Minecraft world, server physics or jar is modified by this tool.
"""
from pathlib import Path
import json,subprocess,sys,re,copy,hashlib
import numpy as np
from inventory import ROOT,A,OUT,IDS,LANG,vertices,bounds
from catalog import ROWS,SOURCES,EXCLUDED
from java_geometry import read_geometry

BASE='be30e788a4357e44b52a68b312a6bed53cfaca77'
MODEL_DIR='src/main/resources/assets/radaraddon/models/'
JAVA_DIR=ROOT/'src/main/java/com/yourname/radaraddon/bread/client'
WRITE='--write' in sys.argv

def original(path):
    return subprocess.check_output(['git','show',f'{BASE}:{path}'],cwd=ROOT).decode('utf8')

def group_indices(g):
    if isinstance(g,int):return [g]
    return sum((group_indices(c)for c in g.get('children',[])),[])

def texture_values(m,indices):
    values=set()
    for i in indices:
        for f in m['elements'][i]['faces'].values():
            t=f['texture']
            while t.startswith('#'):t=m['textures'][t[1:]]
            values.add(t)
    return values

def core(els):
    length=bounds(els)['size_blocks'][2]*16
    candidates=[e for e in els if min(np.array(e['to'])-e['from'])>.05 and e['to'][2]-e['from'][2]>.3*length]
    assert candidates,'No body candidates'
    points=np.vstack([vertices(e)for e in candidates])
    return points

def transform(els,length,mounted):
    p=np.vstack([vertices(e)for e in els]);c=core(els)
    old_length=np.ptp(p,axis=0)[2]/16
    old_diameter=max(np.ptp(c,axis=0)[:2])/16
    # User correction: preserve the authored silhouette, including fins. The
    # real body diameter is reference information, not an independent axis scale.
    scale=np.full(3,length/old_length)
    anchor=(c.min(0)+c.max(0))/2
    anchor[2]=(p.min(0)[2]+p.max(0)[2])/2
    if mounted: anchor[1]=c.max(0)[1] # keep upper body contact plane, not wing tips
    offset=anchor*(1-scale)/16
    matrix=np.column_stack([np.diag(scale),offset])
    return matrix,{'old_length':old_length,'old_body_width':old_diameter,'anchor_pixels':anchor.tolist(),'scale':scale.tolist()}

def write_json(path,obj):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n',encoding='utf8')

def main():
    # Read all custom model JSON once from a git archive, never mutate/read shared worktrees.
    import tarfile,io
    archive=subprocess.check_output(['git','archive',BASE,MODEL_DIR],cwd=ROOT)
    models={}
    with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
        for f in tar:
            if f.isfile() and f.name.endswith('.json'):
                models[f.name]=json.load(tar.extractfile(f))
    bindings={}
    for path,m in models.items():
        if m.get('parent','').startswith('radaraddon:custom/'):
            target=MODEL_DIR+m['parent'].split(':')[1]+'.json'
            bindings.setdefault(target,[]).append(m.get('textures',{}))
    profiles=[]
    for ident,ref,length,diameter,renderer,note,src in ROWS:
        item=json.loads(original(MODEL_DIR+'item/'+ident+'.json'))
        key=item['parent'].split(':')[1];m=models[MODEL_DIR+key+'.json']
        m={**m,'textures':{**m.get('textures',{}),**item.get('textures',{})}}
        groups=[g['name']for g in m.get('groups',[])if isinstance(g,dict)]
        if ident=='tvguidedmissile':groups+=['光学制导导弹']
        if ident.startswith('farrocket'):groups=[] # generic "octagon" is not a weapon identity
        original_length=bounds(m['elements'])['size_blocks'][2]
        applied_length=min(length,original_length*1.5) if ident in ('cruisemissileitem','nuclearcruisemissileitem') else length
        applied_width=max(np.ptp(core(m['elements']),axis=0)[:2])/16*applied_length/original_length
        profiles.append(dict(id=ident,label=LANG.get('item.radaraddon.'+ident,ident),reference=ref,reference_status='推测，非型号确认',target_length=length,target_body_width=diameter,
            applied_length=applied_length,applied_body_width=applied_width,scale_policy='等比缩放；低置信度巡航弹整体放大上限 1.5 倍' if applied_length!=length else '等比缩放，保持原长宽比；现实弹径仅供参照',
            renderer=renderer,reason=note,source=SOURCES[src],custom=key,
            group_names=groups,textures=sorted(texture_values(m,range(len(m['elements']))))))
    changes=[]
    for path,raw in models.items():
        if '/custom/' not in path:continue
        m={**raw,'textures':raw.get('textures',{}) or next(iter(bindings.get(path,[])),{})}
        if not m.get('elements'):continue
        matches=[]
        def walk(g):
            if isinstance(g,int):return
            indices=group_indices(g)
            candidates=[p for p in profiles if g['name'] in p['group_names']]
            if len(candidates)>1:
                candidates=[p for p in candidates if p['custom'].split('/')[-1].rstrip('_') in path]
            if len(candidates)==1:
                matches.append((candidates[0],indices));return
            for child in g.get('children',[]):walk(child)
        for g in m.get('groups',[]):walk(g)
        for p in profiles:
            if not p['id'].startswith('farrocket'):continue
            stem=p['custom'].split('/')[-1]
            rack=stem.removesuffix('_l').rstrip('_')+'_gua_jia_'
            if Path(path).stem in (stem,rack):
                stationary=set(sum((group_indices(g)for g in m.get('groups',[])if isinstance(g,dict) and g['name']=='挂架'),[]))
                matches=[(p,[i for i in range(len(m['elements']))if i not in stationary])]
        if not matches:
            for p in profiles:
                if path==MODEL_DIR+p['custom']+'.json':matches=[(p,list(range(len(m['elements']))))]
        if not matches:continue
        # Deliberately do not alter unrelated ground/VLS model copies containing shared groups.
        if any(token in path for token in ('di_mian','chui_zhi','fa_she_tong')):continue
        used=set();details=[]
        for n,(p,indices) in enumerate(matches):
            assert not used.intersection(indices),(path,'overlapping groups')
            used.update(indices);els=[m['elements'][i]for i in indices]
            mounted=len(indices)<len(m['elements'])
            matrix,detail=transform(els,p['applied_length'],mounted)
            details.append(dict(profile=p['id'],indices=indices,matrix=matrix.tolist(),mounted=mounted,**detail))
        result={**raw,'loader':'radaraddon:mounted_ordnance',
            'scale_parts':[{'elements':d['indices'],'transform':d['matrix']}for d in details]}
        if WRITE:write_json(ROOT/path,result)
        changes.append(dict(path=path,stationary_indices=[i for i in range(len(m['elements']))if i not in used],parts=details))
    # Static client pose constants are derived independently from each entity's actual mesh.
    entity_changes=[]
    for p in profiles:
        names=[p['renderer']]
        if p['id']=='littlebombitem':names+=['Littlebomb2']
        for name in names:
            path=JAVA_DIR/'renderer'/f'{name}Renderer.java';source=original(str(path.relative_to(ROOT)).replace('\\','/'))
            model=re.search(r'private final (Model\w+)',source)[1]
            boxes,axis,points,cp=read_geometry(JAVA_DIR/'model'/f'{model}.java')
            assert axis==1,(name,'unexpected longitudinal axis')
            length=np.ptp(points,axis=0)[axis]/16
            diameter=max(np.ptp(cp,axis=0)[[0,2]])/16
            sx=sy=p['applied_length']/length
            # Preserve the old mesh's centroid relative to the existing launch origin.
            centre=(points.min(0)+points.max(0))/32
            scale=np.array([sx,sy,sx]);offset=centre*(1-scale)
            call='\t\t// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.\n'
            call+='\t\tposeStack.translate('+', '.join(f'{v:.9f}'for v in offset)+');\n'
            call+='\t\tposeStack.scale('+', '.join(f'{v:.9f}f'for v in scale)+');\n'
            needle='\t\tmodel.renderToBuffer('
            assert source.count(needle)==1,path
            if WRITE:path.write_text(source.replace(needle,call+needle),encoding='utf8')
            entity_changes.append(dict(path=str(path.relative_to(ROOT)).replace('\\','/'),profile=p['id'],model=model,
                old_length=length,old_body_width=diameter,scale=scale.tolist(),offset=offset.tolist()))
    for p in profiles:
        assert any(x['profile']==p['id']for c in changes for x in c['parts']),p['id']
    # New air-mine canisters borrow the old fire-bomb parent: freeze their original
    # geometry instead of silently changing these out-of-scope addon weapons.
    preserved=[]
    frozen=MODEL_DIR+'custom/airmine_canister_unscaled.json'
    if WRITE:write_json(ROOT/frozen,models[MODEL_DIR+'custom/ning_gu_qi_you_dan_.json'])
    for name in ('airmine_ap_item','airmine_at_item','airmine_fire_item'):
        path=MODEL_DIR+'item/'+name+'.json'
        child=copy.deepcopy(models[path]);child['parent']='radaraddon:custom/airmine_canister_unscaled'
        if WRITE:write_json(ROOT/path,child)
        preserved.append(path)
    report=dict(base=BASE,profiles=profiles,excluded=EXCLUDED,models=changes,entities=entity_changes,
        preserved_aliases=preserved,preserved_parent=frozen)
    write_json(OUT/'calibration.json',report)
    if WRITE:write_json(ROOT/'docs/ai/reference/bread-mounted-scale.json',report)
    print(json.dumps({'write':WRITE,'profiles':len(profiles),'model_files':len(changes),'renderers':len(entity_changes),'paths':[c['path'].split('/')[-1]for c in changes]},ensure_ascii=False))

if __name__=='__main__':main()
