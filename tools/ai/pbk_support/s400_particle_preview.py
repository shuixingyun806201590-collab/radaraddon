"""Preview-only billboard particles using existing radaraddon sprites, unchanged.

No Minecraft registration or gameplay code. Position/size/fade are art choices;
source Java remains authoritative for actual runtime physics and water lighting.
"""
from functools import lru_cache
from pathlib import Path
import hashlib
import json
import math
import shutil
import numpy as np
from PIL import Image
import build_oniks_launch_animations as animlib

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/s400'
ASSETS=ROOT/'src/main/resources/assets/radaraddon'
KINDS=('newsmoke_4','newsmoke_3','rocketmissiletrail_4')
IGNITION=1.96


def prepare():
    files={};counts={}
    for kind in KINDS:
        source=ASSETS/'particles'/f'{kind}.json'
        target=OUT/'fx/particles'/source.name
        target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source,target)
        textures=json.loads(source.read_text())['textures'];counts[kind]=len(textures)
        for resource in textures:
            namespace,name=resource.split(':');assert namespace=='radaraddon'
            source=ASSETS/'textures/particle'/f'{name}.png'
            target=OUT/'fx/textures/particle'/source.name
            target.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(source,target)
            files[str(target.relative_to(OUT)).replace('\\','/')]=hashlib.sha256(source.read_bytes()).hexdigest()
    profile={
        'purpose':'offline visual preview; not a Minecraft loader or particle registration',
        'resource_namespace':'radaraddon','texture_counts':counts,'source_sha256':files,
        'preview':{'cold_smoke_seconds':[.58,1.08],'ignition_seconds':IGNITION,
            'burn_end_seconds':4.1,'sequence_delay_seconds':3.0,
            'smoke_lifetime_seconds':3.2,'flame_lifetime_seconds':.5,
            'particle_coordinates':'world-space snapshot at emission; never parent old particles to missile',
            'art_overrides':['billboard size','drift','smoke lifetime/fade','emission count',
                             'lighting; no Minecraft water-depth render or terrain collision']},
        'source_classes':{
            'newsmoke_4':{'class':'bread/client/particle/Newsmoke4Particle.java','lifetime_ticks':'180 + random.nextInt(40) - 20','sprite_step_ticks':3,'sprite_denominator':67,'velocity_multiplier':.05},
            'newsmoke_3':{'class':'bread/client/particle/Newsmoke3Particle.java','lifetime_ticks':134,'sprite_step_ticks':5,'sprite_denominator':67,'velocity_multiplier':.05},
            'rocketmissiletrail_4':{'class':'bread/client/particle/Rocketmissiletrail4Particle.java','lifetime_ticks':10,'sprite_step_ticks':2,'sprite_denominator':40,'velocity_multiplier':0,'fullbright':True}},
        'integration_status':'NOT_IMPLEMENTED; BBModel contains mechanical animation and empty flame_XX anchors only'}
    (OUT/'fx/profile.json').write_text(json.dumps(profile,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


@lru_cache(maxsize=None)
def sprite(kind,frame):
    # Preserve the resource-list order (NEWSMOKE_3 has 64 PNGs, despite denominator 67).
    resources=json.loads((OUT/'fx/particles'/f'{kind}.json').read_text())['textures']
    name=resources[min(frame,len(resources)-1)].split(':')[1]
    return Image.open(OUT/'fx/textures/particle'/f'{name}.png').convert('RGBA')


def frame_index(kind,age):
    ticks=max(0,int(age*20+1e-7))
    count,step,denom={'newsmoke_4':(67,3,67),'newsmoke_3':(64,5,67),
                     'rocketmissiletrail_4':(40,2,40)}[kind]
    return 0 if ticks==0 else ((ticks//step)%denom+1)*(count-1)//denom


def emitters(d,a):
    if not a.get('name','').startswith('launch_'):return []
    groups={g['name']:g for g in animlib.groups(d['outliner'])}
    result=[]
    for name,g in groups.items():
        if not name.startswith('flame_'):continue
        idx=int(name.split('_')[1]);root=groups[f'missile_{idx:02}']
        if a['name']!='launch_sequence_4' and a['name']!=f'launch_{idx:02}':continue
        result.append((idx,root,(idx-1)*3.0 if a['name']=='launch_sequence_4' else 0))
    return result


def nozzle(root,a,t):
    p=np.array(root['origin'])/16+animlib.sample(a,root['uuid'],'position',t)/16
    rotation=animlib.rot(animlib.sample(a,root['uuid'],'rotation',t))
    return p,rotation@np.array([0.,1.,0.])


def at_time(d,a,t):
    result=[]
    small='9m96' in d['name'];top=6.55 if small else 9.25
    for idx,root,delay in emitters(d,a):
        local=t-delay
        if local<.58:continue
        cx,_,cz=np.array(root['origin'])/16
        rng=np.random.default_rng(400+idx)
        # Irregular disk around the tube mouth, not a rigid ring or moving column.
        for j in range(22):
            born=delay+.58+j*.5/21;age=t-born
            angle=rng.uniform(0,2*math.pi);rad=math.sqrt(rng.random())*(.23 if small else .44)
            direction=np.array([math.cos(angle),0,math.sin(angle)])
            velocity=direction*rng.uniform(.35,.9)+[.08,rng.uniform(.15,.38),0]
            origin=np.array([cx,top+.08,cz])+direction*rad
            diameter=rng.uniform(.8,1.3)*(.75 if small else 1)
            if 0<=age<3.2:
                drift=(1-math.exp(-age*.85))/.85
                result.append(dict(kind='newsmoke_4',pos=origin+velocity*drift,
                    diameter=diameter*(1+age*.30),age=age,opacity=min(1,(3.2-age)/1.1),
                    born=born,cell=idx,role='cold'))
        # Particle position is frozen at emission. Short-lived hot sprites follow
        # through successive emissions; old smoke remains behind as the body turns.
        for tick in range(44):
            born=delay+IGNITION+tick*.05
            if born>delay+4.1:break
            age=t-born
            if age<0:break
            p,axis=nozzle(root,a,born)
            if age<.5:
                result.append(dict(kind='rocketmissiletrail_4',pos=p-axis*.32+[0,-.08*age,0],
                    diameter=(.64 if small else 1.05),age=age,opacity=1,
                    born=born,cell=idx,role='flame'))
            # 20/s dense smoke plus a more restrained scattered layer every other tick.
            for layer,kind in enumerate(['newsmoke_4','newsmoke_3']):
                random=rng.uniform(-1,1,3)
                if layer and tick%2:continue
                if age>=3.2:continue
                vel=-axis*.8+random*.18+np.array([.16,.12,0])
                drift=(1-math.exp(-age*.7))/.7
                origin=p-axis*(.58+.35*layer)
                result.append(dict(kind=kind,pos=origin+vel*drift,
                    diameter=(.8 if small else 1.25)*(1+age*.32)*(1-.24*layer),
                    age=age,opacity=min(1,(3.2-age)/1.0),born=born,cell=idx,role='trail'))
    return result


def composite(pixels,depth,basis,center,scale,particles):
    height,width=pixels.shape[:2]
    projected=[]
    for part in particles:
        p=part['pos']*16@basis.T
        projected.append((p[2],p,part))
    # Back-to-front alpha composition, with the model depth buffer respected.
    for z,p,part in sorted(projected,key=lambda item:item[0]):
        xy=(p[:2]-center[:2])*[scale,-scale]+[width/2,height/2]
        side=max(1,round(part['diameter']*16*scale))
        left=round(xy[0]-side/2);top=round(xy[1]-side/2)
        x0=max(0,left);y0=max(0,top);x1=min(width,left+side);y1=min(height,top+side)
        if x0>=x1 or y0>=y1:continue
        im=sprite(part['kind'],frame_index(part['kind'],part['age']))
        tex=np.asarray(im.resize((side,side),Image.Resampling.NEAREST))[y0-top:y1-top,x0-left:x1-left]
        alpha=tex[:,:,3].astype(float)/255*part['opacity']
        alpha*=z>depth[y0:y1,x0:x1]+1e-7
        alpha=alpha[:,:,None]
        region=pixels[y0:y1,x0:x1]
        region[:]=(region*(1-alpha)+tex[:,:,:3]*alpha).clip(0,255).astype(np.uint8)
    return Image.fromarray(pixels)


def validate_preview():
    records=[]
    for path in OUT.glob('*/*.bbmodel'):
        d=json.loads(path.read_text(encoding='utf-8'))
        assert not any(e['name'].startswith(('puff','flame')) for e in d['elements'])
        for a in d['animations']:
            sources=emitters(d,a)
            if not sources:
                assert at_time(d,a,3)==[];continue
            for idx,root,delay in sources:
                for local in [.57,.8,1.9,1.959]:
                    assert not any(p['role']=='flame' and p['cell']==idx for p in at_time(d,a,delay+local))
                hot=[p for p in at_time(d,a,delay+2.1) if p['role']=='flame' and p['cell']==idx]
                assert hot and min(p['pos'][1] for p in hot)>(6.55 if '9m96' in d['name'] else 9.25)
                p1=next(p for p in at_time(d,a,delay+2.2) if p['role']=='trail' and p['cell']==idx)
                p2=next(p for p in at_time(d,a,delay+3.0) if p['role']=='trail' and p['cell']==idx)
                assert p1['born']==p2['born'] and np.linalg.norm(p2['pos']-p1['pos'])<1
                assert set(p['cell'] for p in at_time(d,a,delay+2.1))<=set(s[0] for s in sources)
            records.append({'model':d['name'],'clip':a['name'],'checks':'cold/no flame; ignition clearance; world-space smoke; selected emitter scope PASS'})
    profile=json.loads((OUT/'fx/profile.json').read_text())
    for relative,digest in profile['source_sha256'].items():
        assert hashlib.sha256((OUT/relative).read_bytes()).hexdigest()==digest
        original=ASSETS/'textures/particle'/Path(relative).name
        assert hashlib.sha256(original.read_bytes()).hexdigest()==digest
    # Exercise alpha/depth: a sprite behind geometry cannot paint over it.
    sample=dict(kind='rocketmissiletrail_4',pos=np.zeros(3),diameter=1,age=0,opacity=1)
    pixels=np.zeros((64,64,3),dtype=np.uint8)
    assert not np.asarray(composite(pixels.copy(),np.ones((64,64)),np.eye(3),np.zeros(3),2,[sample])).any()
    assert np.asarray(composite(pixels.copy(),np.full((64,64),-1.),np.eye(3),np.zeros(3),2,[sample])).any()
    report={'clips':records,'original_sprite_sha256':'PASS: 171 unchanged source PNGs',
            'geometry_depth_occlusion':'PASS','runtime':'NOT_RUN: offline art preview only'}
    (OUT/'fx/validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print('particle validation PASS',len(records),'clips; 171 source sprites')


if __name__=='__main__':validate_preview()
