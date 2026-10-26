"""Destruction presentation and persistent wreck; no game damage/physics code."""
from pathlib import Path
import base64, copy, io, json, math
import numpy as np
from PIL import Image, ImageDraw
import build as art
import rig_support as rig

OUT=art.OUT

def blob(im,name):
    b=io.BytesIO();im.save(b,format='PNG')
    return dict(name=name,path=name,relative_path=name,uuid=art.uid(name),id='0',width=1024,height=1024,
                uv_width=1024,uv_height=1024,mode='bitmap',saved=True,source='data:image/png;base64,'+base64.b64encode(b.getvalue()).decode())

def clone(d,prefix,small=False,burn=False):
    d=copy.deepcopy(d);nodes=d['elements']+list(rig.groups(d['outliner']))
    mapping={n['uuid']:art.uid(prefix+n['uuid']) for n in nodes}
    for n in nodes:
        n['uuid']=mapping[n['uuid']];n['name']=prefix+n['name']
    for g in rig.groups(d['outliner']):
        g['children']=[mapping[v] if isinstance(v,str) else v for v in g['children']]
    if small:
        for e in d['elements']:
            for k in ['from','to','origin']:e[k]=(np.array(e[k])*.001).tolist()
        for g in rig.groups(d['outliner']):g['origin']=(np.array(g['origin'])*.001).tolist()
    if burn:
        for e in d['elements']:
            for f in e['faces'].values():f['uv'][0]+=512;f['uv'][2]+=512
    root=dict(name=prefix.rstrip('_'),uuid=art.uid(prefix+'root'),origin=[0,0,0],rotation=[0,0,0],children=d['outliner'],visibility=True,export=True,isOpen=False)
    return d['elements'],root

def detach_element(d,root,name,part):
    e=next(e for e in d['elements'] if e['name']==name)
    for g in rig.groups([root]):
        if e['uuid'] in g['children']:g['children'].remove(e['uuid']);break
    center=((np.array(e['from'])+e['to'])/2).tolist()
    g=dict(name=part,uuid=art.uid(part),origin=center,rotation=[0,0,0],children=[e['uuid']],visibility=True,export=True,isOpen=False)
    root['children'].append(g)
    return g

def make():
    source=json.loads((OUT/'smerch_complete.bbmodel').read_text(encoding='utf-8'))
    regular=Image.open(OUT/'smerch.png').convert('RGBA');arr=np.asarray(regular).copy()
    # A deliberate small soot palette preserves the original pixel boundaries.
    colors={}
    for pixel in np.unique(arr.reshape(-1,4),axis=0):
        if not pixel[3]:continue
        lum=float(pixel[:3].mean())
        colors[tuple(pixel)]=(29,32,29,255) if lum<48 else ((45,47,40,255) if lum<95 else (76,75,60,255))
    burnt=Image.new('RGBA',regular.size)
    burnarray=np.zeros_like(arr)
    for old,new in colors.items():burnarray[np.all(arr==old,axis=2)]=new
    burnt=Image.fromarray(burnarray);draw=ImageDraw.Draw(burnt)
    for region in json.loads((OUT/'uv_regions.json').read_text()):
        x,y,X,Y=region['uv'];w=X-x;h=Y-y
        if region['style'] in ['windshield','cab_windows','crew_side','crew_front'] and w>7 and h>6:
            draw.line((x+2,y+2,X-3,Y-3),fill='#141b18',width=1)
            draw.line((x+w//2,y+2,x+w//2-2,Y-3),fill='#636353',width=1)
        if region['style'] in ['body','deck','tube'] and w>10 and h>7:
            draw.rectangle((x+2,y+h//2,x+max(3,w//3),Y-3),fill='#1d201d')
    atlas=Image.new('RGBA',(1024,1024));atlas.paste(regular,(0,0));atlas.paste(burnt,(512,0))
    intact,iroot=clone(source,'intact_',small=True)
    wreck,wroot=clone(source,'wreck_',burn=True)
    d=copy.deepcopy(source);d['name']=d['model_identifier']='smerch_destruction';d['animations']=[]
    d['elements']=intact+wreck;d['outliner']=[iroot,wroot];d['resolution']={'width':1024,'height':1024}
    gs={g['name']:g for g in rig.groups(d['outliner'])}
    gs['wreck_driver_cab']['origin']=[14.4,28.8,-70.4]
    gs['wreck_crew_cabin']['origin']=[0,25.6,-36.8]
    # Independent debris gets world-space pivots so it can land and stay on the ground.
    roof=detach_element(d,wroot,'wreck_cab_roof','debris_roof')
    mirror=detach_element(d,wroot,'wreck_mirror','debris_mirror')
    wheel=gs['wreck_wheel_1_left']
    gs['wreck_steer_1_left']['children'].remove(wheel)
    wheel['name']='debris_wheel';wroot['children'].append(wheel)
    fx=art.Model()
    flash=fx.group('impact_flash',origin=(0,2.6,.1))
    for axis in ['x','y','z']:
        fx.octagon('burst_'+axis,(0,2.6,.1),1.65,.9,axis,flash,'amber','amber')
    core=fx.group('impact_core',origin=(0,2.6,.1))
    for axis in ['x','y','z']:
        fx.octagon('core_'+axis,(0,2.6,.1),.95,.8,axis,core,'cream','cream')
    for i,(x,y,z) in enumerate([(-.65,1.65,-4.3),(.1,1.7,3.2)]):
        f=fx.group(f'fire_{i}',origin=(x,y,z))
        for side in range(2):
            lo=(x-.55,y,z-.03125) if side==0 else (x-.03125,y,z-.55)
            hi=(x+.55,y+2.7,z+.03125) if side==0 else (x+.03125,y+2.7,z+.55)
            faces={'north':'flame','south':'flame'} if side==0 else {'east':'flame','west':'flame'}
            e=fx.box(f'fire_card_{i}_{side}',lo,hi,f,'empty',faces=faces)
            for key in faces:
                uv=list(e['faces'][key]['uv']);uv[1],uv[3]=uv[3],uv[1];e['faces'][key]['uv']=uv
        for j in range(3):
            center=(x+(j-1)*.22,y+2.1+j*.6,z+j*.15)
            s=fx.group(f'soot_{i}_{j}',origin=center);r=.7+j*.22
            x1,y1,z1=center
            fx.box(f'soot_front_{i}_{j}',(x1-r,y1-r,z1-.03125),(x1+r,y1+r,z1+.03125),s,'empty',faces={'north':'smoke_dark','south':'smoke_dark'})
            fx.box(f'soot_side_{i}_{j}',(x1-.03125,y1-r,z1-r),(x1+.03125,y1+r,z1+r),s,'empty',faces={'east':'smoke_dark','west':'smoke_dark'})
    # Only these FX occupy the lower atlas; the original healthy atlas stays untouched.
    fxpixels=np.asarray(fx.atlas.image).copy()
    fxpixels[np.all(fxpixels[:,:,:3]==[126,135,124],axis=2),:3]=[58,61,54]
    atlas.paste(Image.fromarray(fxpixels).crop((0,0,512,512)),(0,512))
    for g in rig.groups(fx.roots):
        center=np.array(g['origin'])
        for e in fx.elements:
            if e['uuid'] not in g['children']:continue
            for key in ['from','to','origin']:e[key]=(center+(np.array(e[key])-center)*.002).tolist()
            for f in e['faces'].values():
                uv=list(f['uv']);uv[1]+=512;uv[3]+=512;f['uv']=uv
    d['elements']+=fx.elements;d['outliner']+=fx.roots
    d['textures']=[blob(atlas,'smerch_destruction.png')]
    animations(d)
    return d,atlas

def animations(d):
    channels={
      'intact':{'scale':[(0,[1000]*3),(.18,[1000]*3),(.19,[.001]*3),(6,[.001]*3)]},
      'wreck':{'scale':[(0,[.001]*3),(.18,[.001]*3),(.19,[1]*3),(6,[1]*3)]},
      'wreck_driver_cab':{'rotation':[(0,[0,0,0]),(.2,[0,0,0]),(.55,[8,0,-12]),(1.5,[5,0,-7]),(6,[5,0,-7])]},
      'wreck_crew_cabin':{'rotation':[(0,[0,0,0]),(.3,[0,0,0]),(.7,[-7,0,5]),(1.5,[-3,0,3]),(6,[-3,0,3])]},
      'wreck_turntable':{'position':[(0,[0,0,0]),(.3,[0,0,0]),(.75,[0,-2,0]),(1.3,[0,-4,0]),(6,[0,-4,0])]},
      'wreck_elevation':{'rotation':[(0,[0,0,0]),(.25,[0,0,0]),(.5,[12,0,-5]),(1.2,[-4,0,7]),(1.6,[-2,0,5]),(6,[-2,0,5])]},
      'wreck_tube_01':{'rotation':[(0,[0,0,0]),(.35,[0,0,0]),(1.2,[0,-7,3]),(6,[0,-7,3])]},
      'wreck_tube_04':{'rotation':[(0,[0,0,0]),(.4,[0,0,0]),(1.2,[0,9,-2]),(6,[0,9,-2])]},
      'wreck_ram_left':{'rotation':[(0,[0,0,0]),(.4,[0,0,0]),(1.1,[22,0,0]),(6,[22,0,0])]},
      'wreck_ram_right':{'rotation':[(0,[0,0,0]),(.4,[0,0,0]),(1.2,[13,0,0]),(6,[13,0,0])]},
      'debris_wheel':{'position':[(0,[0,0,0]),(.25,[0,0,0]),(.65,[20,19,8]),(1.25,[31,0,17]),(1.65,[34,-8.16,19]),(6,[34,-8.16,19])],
                      'rotation':[(0,[0,0,0]),(.25,[0,0,0]),(.65,[0,0,45]),(1.25,[0,0,120]),(1.65,[0,0,90]),(6,[0,0,90])]},
      'debris_roof':{'position':[(0,[0,0,0]),(.22,[0,0,0]),(.7,[24,26,-8]),(1.6,[44,-32,-15]),(2,[47,-43,-18]),(6,[47,-43,-18])],
                     'rotation':[(0,[0,0,0]),(.22,[0,0,0]),(.7,[60,20,35]),(1.6,[160,55,5]),(2,[180,55,0]),(6,[180,55,0])]},
      'debris_mirror':{'position':[(0,[0,0,0]),(.2,[0,0,0]),(.5,[18,17,-8]),(1.2,[34,-28,-20]),(1.6,[38,-32,-24]),(6,[38,-32,-24])],
                      'rotation':[(0,[0,0,0]),(.2,[0,0,0]),(1.2,[130,40,60]),(1.6,[90,0,0]),(6,[90,0,0])]}}
    for name,peak in [('impact_flash',500),('impact_core',500)]:
        channels[name]={'scale':[(0,[.001]*3),(.16,[.001]*3),(.24,[peak]*3),(.36,[peak*1.3]*3),(.58,[.001]*3),(6,[.001]*3)]}
    effects(channels,np.linspace(0,6,73),False)
    hit=rig.clip(d,'destroy',6,channels)
    # Ground the settled detached objects using their actual transformed bounds.
    names={g['name']:g for g in rig.groups(d['outliner'])}
    for part in ['debris_wheel','debris_roof','debris_mirror']:
        ids=set(names[part]['children'])
        pts=np.concatenate([b['_points'] for b in rig.scene(d,hit,6) if b['uuid'] in ids])
        correction=.02*16-float(pts[:,1].min())
        for k in hit['animators'][names[part]['uuid']]['keyframes']:
            if k['channel']=='position' and k['time']>=1.6:k['data_points'][0]['y']+=correction
    # Freeze damage poses, then separately loop the fire/smoke state.
    idle={}
    for name,streams in channels.items():
        if name.startswith(('fire_','soot_','impact_')):continue
        idle[name]={channel:[(0,rig.sample(hit,names[name]['uuid'],channel,6).tolist())] for channel in streams}
    for n in ['impact_core','impact_flash']:idle[n]={'scale':[(0,[.001]*3)]}
    effects(idle,np.linspace(0,5,61),True)
    rig.clip(d,'wreck_burning',5,idle)['loop']='loop'
    cold=copy.deepcopy(idle)
    for name in list(cold):
        if name.startswith(('fire_','soot_','impact_')):cold[name]={'scale':[(0,[.001]*3)]}
    rig.clip(d,'wreck_cold',1,cold)
    rig.clip(d,'reset_intact',.1,{'intact':{'scale':[(0,[1000]*3)]},'wreck':{'scale':[(0,[.001]*3)]},
         **{g['name']:{'scale':[(0,[.001]*3)]} for g in rig.groups(d['outliner']) if g['name'].startswith(('fire_','soot_','impact_'))}})

def effects(channels,times,idle):
    for i in range(2):
        scales=[]
        for t in times:
            t=float(t);burn=t+5.3 if idle else t-.7
            amount=.001 if burn<0 else 500*(.9+.12*math.sin(burn*7+i*2))
            scales.append((round(t,6),[amount,amount*(1+.1*math.sin(burn*5)),amount]))
        channels[f'fire_{i}']={'scale':scales}
        for j in range(3):
            scales=[];positions=[]
            for t in times:
                t=float(t);burn=t+5.3 if idle else t-.7
                q=((burn+j*.8+i*.3)%5)/5
                amount=.001 if burn<0 else max(.001,500*math.sin(q*math.pi))
                scales.append((round(t,6),[amount]*3))
                positions.append((round(t,6),[q*7,q*30,0]))
            channels[f'soot_{i}_{j}']={'scale':scales,'position':positions}

def bake_wreck(d):
    clip=next(a for a in d['animations'] if a['name']=='wreck_cold')
    root=next(g for g in d['outliner'] if g['name']=='wreck')
    ids={v for g in rig.groups([root]) for v in g['children'] if isinstance(v,str)}
    out=copy.deepcopy(d);out['name']=out['model_identifier']='smerch_wreck';out['animations']=[];out['elements']=[]
    root=dict(name='wreck_static',uuid=art.uid('wreck_static'),origin=[0,0,0],rotation=[0,0,0],children=[],visibility=True,export=True,isOpen=False)
    out['outliner']=[root]
    for b in rig.scene(d,clip,0):
        if b['uuid'] not in ids:continue
        pts=b['_points'];center=pts.mean(0)
        vectors=np.stack([pts[1]-pts[0],pts[3]-pts[0],pts[4]-pts[0]],axis=1)
        size=np.linalg.norm(vectors,axis=0);r=vectors/size
        ry=math.asin(float(np.clip(-r[2,0],-1,1)))
        rx=math.atan2(r[2,1],r[2,2]);rz=math.atan2(r[1,0],r[0,0])
        e=dict(name=b['name'],uuid=b['uuid'],type='cube',box_uv=False,origin=center.tolist(),rotation=np.degrees([rx,ry,rz]).tolist(),
               to=(center+size/2).tolist(),visibility=True,export=True,faces={k:dict(uv=v,texture=0) for k,v in b['faces'].items()})
        e['from']=(center-size/2).tolist();out['elements'].append(e);root['children'].append(e['uuid'])
    return out

def main():
    d,atlas=make();atlas.save(OUT/'smerch_destruction.png')
    for name,model in [('smerch_destruction',d),('smerch_wreck',bake_wreck(d))]:
        (OUT/(name+'.bbmodel')).write_text(json.dumps(model,indent=2),encoding='utf-8')
    d=json.loads((OUT/'smerch_destruction.bbmodel').read_text());wreck=json.loads((OUT/'smerch_wreck.bbmodel').read_text())
    art.SIZE=1024
    art.export_obj(wreck,OUT/'smerch_wreck.obj')
    p=OUT/'smerch_wreck.obj';p.write_text(p.read_text().replace('mtllib smerch.mtl','mtllib smerch_destruction.mtl'),encoding='utf-8')
    (OUT/'smerch_destruction.mtl').write_text('newmtl smerch\nKd 1 1 1\nd 1\nillum 1\nmap_Kd smerch_destruction.png\n',encoding='utf-8')
    clip=next(a for a in d['animations'] if a['name']=='destroy')
    names={g['name']:g for g in rig.groups(d['outliner'])}
    report={'animated_cubes':len(d['elements']),'wreck_cubes':len(wreck['elements']),'clips':[a['name'] for a in d['animations']],
            'minecraft_tested':False,'blockbench_gui_tested':False,'settled_debris_min_y_blocks':{}}
    gs=list(names.values());leaves=[v for g in gs for v in g['children'] if isinstance(v,str)]
    assert len(leaves)==len(set(leaves))==len(d['elements'])
    for e in d['elements']:
        for face in e['faces'].values():assert all(0<=v<=1024 for v in face['uv']),e['name']
    for e in d['elements']:
        if e['name'].startswith('fire_card'):
            face=e['faces']['north' if e['name'].endswith('_0') else 'east']['uv']
            x,y,X,Y=map(int,face);crop=np.asarray(atlas)[min(y,Y):max(y,Y),min(x,X):max(x,X)]
            assert np.any(crop[:,:,3]>0),e['name']
    for name in ['debris_wheel','debris_roof','debris_mirror']:
        ids=set(names[name]['children']);pts=np.concatenate([b['_points'] for b in rig.scene(d,clip,6) if b['uuid'] in ids])
        y=float(pts[:,1].min()/16);assert abs(y-.02)<1e-6
        report['settled_debris_min_y_blocks'][name]=y
    for t in np.linspace(0,6,25):
        for b in rig.scene(d,clip,float(t)):assert np.all(np.isfinite(b['_points']))
    cold=next(a for a in d['animations'] if a['name']=='wreck_cold')
    before={b['uuid']:b['_points'] for b in rig.scene(d,cold,0)}
    for b in rig.scene(wreck,{},0):assert np.allclose(before[b['uuid']],b['_points'],atol=1e-5)
    (OUT/'destruction_validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps(report),flush=True)
    im=art.render(wreck,atlas,[1,.6,-1.1],(1400,900))
    art.annotate(im,'SMERCH / DESTROYED','Persistent charred wreck  |  Detached wheel + roof + mirror').save(OUT/'preview_wreck.png')
    # Fixed framing accommodates flying debris and rising smoke.
    bounds=np.array([[x,y,z] for x in [-40,90] for y in [0,135] for z in [-110,105]])
    frames=[];story=[]
    for i,t in enumerate(np.linspace(0,6,61)):
        im=art.render(d,atlas,[1,.5,-1.1],(1000,760),clip,float(t),bounds)
        im=art.annotate(im,'SMERCH / DESTRUCTION','Impact > damaged launcher > burning wreck  |  Art animation')
        frames.append(im)
        if i in [0,3,7,13,24,56]:story.append(im)
        if i==24:im.save(OUT/'preview_destroyed_burning.png')
        if i%15==0:print(f'destruction frame {i}/60',flush=True)
    frames[0].save(OUT/'destruction.gif',save_all=True,append_images=frames[1:],duration=100,loop=0,optimize=False)
    sheet=Image.new('RGB',(1500,870),'#d5dbd9')
    for i,im in enumerate(story):sheet.paste(im.resize((500,435)),((i%3)*500,(i//3)*435))
    sheet.save(OUT/'destruction_storyboard.png')
    print('Destruction assets complete',flush=True)

if __name__=='__main__':main()
