"""Visual-only SM-6/Mk41 Minecraft asset set. Reuses the existing project cube exporters."""
from pathlib import Path
import base64,copy,json,math,uuid,zipfile
import numpy as np
from PIL import Image,ImageDraw
import fleet_art_geometry as core
import build_rim162_model as export

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/sm6_set'
REPORT=[]
PIVOTS={}
SIZE=512
PALETTE=dict(export.PALETTE,deck=(108,121,126),lid=(148,160,164),rail=(95,108,114),canister=(89,102,96),booster=(207,213,210),seal=(39,47,49),label=(161,58,44))

def box(name,lo,hi,mat='shell',group='airframe',angle=0):core.box(name,lo,hi,mat,group,angle)
def octa(name,y0,y1,r,mat='shell',group='airframe'):core.octagon(name,y0,y1,r,mat,group)
def normalize():
    for b in core.BOXES:
        before=core.world_points(b);a=math.radians(b['rotation']);c,s=math.cos(a),math.sin(a)
        inv=np.array([[c,0,-s],[0,1,0],[s,0,c]]);o=np.array(b['origin']);shift=inv@o-o
        b['lo']=(np.array(b['lo'])+shift).tolist();b['hi']=(np.array(b['hi'])+shift).tolist();b['origin']=[0,0,0]
        assert np.allclose(before,core.world_points(b),atol=1e-9)

def missile(stowed=False,cruise=False):
    octa('aft_motor',-28,-13,2.744)
    octa('motor',-13,18,2.744)
    octa('forward',18,40.4,2.744)
    for j in range(26):
        t=(j+.5)/26;r=2.744*math.sqrt(1-t*t)
        octa('radome_'+str(j),40.4+12*j/26,40.4+12*(j+1)/26,r,'radome','radome')
    for i,y in enumerate([-26,-8,17.8,30,40.3]):octa('joint_'+str(i),y,y+.065,2.756,'seam','details')
    octa('yellow_band',26,26.6,2.758,'yellow','markings')
    octa('brown_band',-10,-9.4,2.758,'brown','markings')
    for i in range(4):
        angle=i*90
        span=3.2 if stowed else 4.65
        for j in range(10):
            x=2.69+(span-2.69)*j/10;xx=2.69+(span-2.69)*(j+1)/10;t=(j+.5)/10
            box(f'dorsal_{i}_{j}',[x,-22+.6*t,-.09],[xx,23-17*t,.09],'wing',f'dorsal_{i+1}',angle)
        tip=3.45 if stowed else 8.64
        for j in range(16):
            x=2.68+(tip-2.68)*j/16;xx=2.68+(tip-2.68)*(j+1)/16;t=(j+.5)/16
            box(f'tail_{i}_{j}',[x,-27.4+1.1*t,-.11],[xx,-16.7-7*t,.11],'wing',f'tail_fin_{i+1}',angle)
        box('tail_hinge_'+str(i),[2.70,-26.7,-.24],[3.0,-21,.24],'metal',f'tail_fin_{i+1}',angle)
        for j in range(4):box(f'service_fastener_{i}_{j}',[2.746,32+j*.45,-.07],[2.772,32.1+j*.45,.07],'seam','details',angle)
    octa('sustainer_nozzle',-28.12,-28,2.25,'dark','nozzle')
    if not cruise:
        for j in range(8):octa('adapter_'+str(j),-31.5+j*.42,-31.5+(j+1)*.42,4.267-(4.267-2.744)*(j+.5)/8,'metal','booster')
        octa('booster_case',-50.8,-31.5,4.267,'booster','booster')
        octa('booster_ring',-51.6,-50.8,4.27,'metal','booster')
        octa('booster_nozzle',-52.4,-51.6,3.15,'metal','booster')
        octa('booster_recess',-52.402,-52.39,2.55,'dark','booster')
        for i in range(4):box('booster_rail_'+str(i),[4.18,-49.4,-.2],[4.44,-33,.2],'panel','booster',i*90)
    normalize()
    if cruise:
        for b in core.BOXES:
            b['lo'][1]-=12.14;b['hi'][1]-=12.14

def hatch(n,x,y,z,half_x=5.7,half_z=6.9):
    group=f'hatch_{n}';sign=1 if z>=0 else -1
    pivot=[x,y+.3,z+sign*half_z];PIVOTS[group]=(pivot,sign)
    box(f'lid_{n}',[x-half_x,y,z-half_z],[x+half_x,y+.65,z+half_z],'lid',group)
    box(f'non_slip_{n}',[x-half_x+.8,y+.65,z-half_z+1],[x+half_x-.8,y+.72,z+half_z-1],'deck',group)
    box(f'label_{n}',[x-1.6,y+.725,z-.65],[x+1.6,y+.75,z+.65],'label',group)
    for side in [-1,1]:
        box(f'hinge_{n}_{side}',[x+side*3-.5,y-.1,pivot[2]-.35],[x+side*3+.5,y+.7,pivot[2]+.35],'metal','hinges')
        box(f'handle_{n}_{side}',[x+side*3-.35,y+.72,z-.9],[x+side*3+.35,y+1.05,z+.9],'metal',group)

def canister(loaded=False):
    # Approximate transport/launch container exterior; not an engineering cutaway.
    h=113.6;w=6.4;t=.55
    for side in [-1,1]:
        box('side_x_'+str(side),[side*w-(t if side>0 else 0),0,-w],[side*w+(t if side<0 else 0),h,w],'canister','case')
        box('side_z_'+str(side),[-w,0,side*w-(t if side>0 else 0)],[w,h,side*w+(t if side<0 else 0)],'canister','case')
    box('bottom',[-w,0,-w],[w,.8,w],'metal','base')
    for y in [1,29,58,87,112]:
        for x in [-w,w]:box(f'rib_x_{x}_{y}',[x-.2,y,-w-.2],[x+.2,y+.8,w+.2],'rail','bands')
        for z in [-w,w]:box(f'rib_z_{z}_{y}',[-w-.2,y,z-.2],[w+.2,y+.8,z+.2],'rail','bands')
    hatch(1,0,h,0,6.15,6.15)
    if loaded:
        old=core.BOXES;core.BOXES=[];missile(stowed=True);round_boxes=core.BOXES;core.BOXES=old
        for b in round_boxes:
            b['name']='loaded_'+b['name'];b['group']='loaded_sm6';b['lo'][1]+=56;b['hi'][1]+=56
        core.BOXES+=round_boxes

def module(single=False,deck_only=False):
    h=121.6 if not deck_only else 8
    xs=[0] if single else [-19.2,-6.4,6.4,19.2]
    zs=[0] if single else [-12.48,12.48]
    halfx=8 if single else 27.2;halfz=9 if single else 20.32
    # Ground anchor is the bottom, deck hatch plane at h. No floating floor or giant solid cube.
    for x in [-halfx,halfx]:
        for z in [-halfz,halfz]:box(f'post_{x}_{z}',[x-.45,0,z-.45],[x+.45,h,z+.45],'rail','frame')
    for y in ([0,30,60,90,h-1] if not deck_only else [0,h-1]):
        for z in [-halfz,halfz]:box(f'rail_x_{y}_{z}',[-halfx,y,z-.4],[halfx,y+.8,z+.4],'rail','frame')
        for x in [-halfx,halfx]:box(f'rail_z_{y}_{x}',[x-.4,y,-halfz],[x+.4,y+.8,halfz],'rail','frame')
    if not single:
        box('central_uptake',[-25.8,0,-3.7],[25.8,h-1,3.7],'canister','uptake')
        box('uptake_top',[-26,h-1,-3.9],[26,h+.5,3.9],'deck','uptake')
        for x in range(-24,25,3):box('vent_'+str(x),[x,h+.5,-3.2],[x+1.6,h+.58,3.2],'dark','uptake')
    n=0
    for z in zs:
        for x in xs:
            n+=1
            # Four thin real sides, visible cell opening when the separate lid lifts.
            for side in [-1,1]:
                box(f'cell_{n}_x{side}',[x+side*5.75-.25,0,z-6.7],[x+side*5.75+.25,h,z+6.7],'canister','cells')
                box(f'cell_{n}_z{side}',[x-5.75,0,z+side*6.7-.25],[x+5.75,h,z+side*6.7+.25],'canister','cells')
            box(f'floor_{n}',[x-5.7,0,z-6.6],[x+5.7,.5,z+6.6],'dark','cells')
            hatch(n,x,h,z)

def uid(stem,name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:sm6-set/'+stem+'/'+name))

def animation(stem,name,tracks,length):
    animators={}
    for group,channel,values in tracks:
        key=uid(stem,'group/'+group)
        frames=[]
        for t,v in values:
            frames.append({'uuid':uid(stem,name+group+channel+str(t)),'channel':channel,'time':t,'interpolation':'linear','data_points':[dict(zip('xyz',v))]})
        animators[key]={'name':group,'type':'bone','keyframes':frames}
    return {'uuid':uid(stem,name),'name':name,'loop':'hold','override':False,'length':length,'snapping':20,'animators':animators}

def asset(stem,clazz,kind,make):
    core.BOXES=[];PIVOTS.clear();make();normalize()
    folder=OUT/stem;folder.mkdir(parents=True,exist_ok=True)
    export.OUT=folder;export.STEM=stem;export.SIZE=SIZE;core.SIZE=SIZE;export.PALETTE=PALETTE;export.uid=lambda name:uid(stem,name)
    im=export.atlas();export.export_bb();export.export_obj();parts=export.export_java()
    java=folder/'ModelRim162Essm.java';s=java.read_text().replace('ModelRim162Essm',clazz).replace('rim162_essm',stem).replace('mesh, 256, 256','mesh, 512, 512')
    s=s.replace('Unfolded visual candidate. No weapon behavior, folding mechanics, or registration. Nose -Y.', 'Visual model candidate. No registration or weapon behavior. Editor +Y is reflected to Java -Y.')
    if PIVOTS:
        methods=['    public void setHatchOpen(int cell, float amount) {','        float t=Math.max(0,Math.min(1,amount));','        switch(cell) {']
        for name,(pivot,sign) in PIVOTS.items():
            x,y,z=pivot;cell=int(name.split('_')[1]);angle=-sign*math.radians(105)
            methods += [f'            case {cell} -> {{',f'                ModelPart p=root.getChild("{name}");',f'                float a=t*{angle:.7f}F, c=(float)Math.cos(a), s=(float)Math.sin(a);',f'                p.xRot=a; p.y={-y:.7f}F*(1-c)+{z:.7f}F*s; p.z={z:.7f}F*(1-c)-{-y:.7f}F*s;','            }']
        methods+=['            default -> {}','        }','    }']
        s=s.replace('    @Override public void setupAnim','\n'.join(methods)+'\n    @Override public void setupAnim')
    (folder/(clazz+'.java')).write_text(s,encoding='utf-8');java.unlink()
    p=folder/(stem+'.bbmodel');data=json.loads(p.read_text());data['name']=kind
    groups=data['outliner'][0]['children']
    for g in groups:
        if g['name'] in PIVOTS:g['origin']=PIVOTS[g['name']][0]
    p.write_text(json.dumps(data,indent=2)+'\n')
    if PIVOTS or stem=='sm6_launch':
        animated=copy.deepcopy(data);animated['meta']['model_format']='free'
        clips=[]
        for g,(pivot,sign) in PIVOTS.items():
            values=[]
            for i in range(25):
                t=i/24;values.append((i*.05,[105*sign*t*t*(3-2*t),0,0]))
            clips.append(animation(stem,g+'_open',[(g,'rotation',values)],1.2))
            clips.append(animation(stem,g+'_close',[(g,'rotation',[(t,[105*sign-v[0],0,0]) for t,v in values])],1.2))
        if stem=='sm6_launch':clips.append(animation(stem,'booster_separation',[('booster','position',[(0,[0,0,0]),(.2,[0,-1,0]),(.6,[0,-12,0]),(1.2,[0,-38,0])])],1.2))
        group_ids={g['uuid'] for g in groups}
        for clip in clips:
            assert set(clip['animators']).issubset(group_ids)
            assert len(clip['animators'])==1
        animated['animations']=clips;(folder/(stem+'_animated.bbmodel')).write_text(json.dumps(animated,indent=2)+'\n')
    points=np.concatenate([core.world_points(b) for b in core.BOXES]);extent=(points.max(0)-points.min(0))/16
    ids=[e['uuid'] for e in data['elements']];assert len(ids)==len(set(ids))
    children=[x for g in groups for x in g['children']]
    assert len(children)==len(ids) and set(children)==set(ids)
    assert base64.b64decode(data['textures'][0]['source'].split(',',1)[1])==(folder/(stem+'.png')).read_bytes()
    verts=np.array([[float(n) for n in line.split()[1:]] for line in (folder/(stem+'.obj')).read_text().splitlines() if line.startswith('v ')])
    assert np.allclose(verts,points,atol=1e-6)
    for b in core.BOXES:
        assert all(hi>lo for lo,hi in zip(b['lo'],b['hi']))
        for f in b['faces'].values():assert all(0<=v<SIZE for v in f)
        u,v=b['uv_offset'];w,h,d=np.array(b['hi'])-b['lo']
        for yy in range(v,math.ceil(v+h+d)):
            for xx in range(u,math.ceil(u+2*w+2*d)):assert im.getpixel((xx,yy))[3]==255
    assert s.count('.addBox(')==len(ids) and 'rim162' not in s.lower()
    rep={'asset':stem,'cuboids':len(ids),'parts':parts,'size_xyz_m':extent.tolist(),'hatches':len(PIVOTS),'checks':'PASS hierarchy, UV bounds/opacity, PNG embedding, OBJ geometry, Java reflected coordinates/cube count, animation target IDs','runtime':'NOT_RUN'}
    (folder/'validation.json').write_text(json.dumps(rep,indent=2)+'\n');REPORT.append(rep)
    return copy.deepcopy(core.BOXES),im,copy.deepcopy(PIVOTS),data

def posed_render(boxes,im,pivots=None,opens=None,view=(.8,.3,1),size=(1300,500),upright=False,framing_points=None):
    old=core.world_points;core.BOXES=boxes
    def posed(b):
        pts=old(b)
        if pivots and b['group'] in pivots and b['group'] in (opens or {}):
            o,sign=pivots[b['group']];a=math.radians(sign*105*opens[b['group']]);c,s=math.cos(a),math.sin(a)
            m=np.array([[1,0,0],[0,c,-s],[0,s,c]]);pts=(pts-o)@m.T+o
        return pts
    core.world_points=posed
    try:return core.render(im,view,*size,horizontal=not upright,framing_points=framing_points)
    finally:core.world_points=old

def main():
    OUT.mkdir(parents=True,exist_ok=True)
    launch=asset('sm6_launch','ModelSm6Launch','SM-6 / launch configuration',lambda:missile())
    cruise=asset('sm6_flight','ModelSm6Flight','SM-6 / booster removed',lambda:missile(cruise=True))
    stowed=asset('sm6_stowed','ModelSm6Stowed','SM-6 / stowed visual approximation',lambda:missile(stowed=True))
    booster=asset('sm6_booster','ModelSm6Booster','SM-6 / detached booster',lambda:booster_only())
    tube=asset('sm6_canister','ModelSm6Canister','SM-6 compatible canister / visual exterior',lambda:canister())
    cell=asset('mk41_single','ModelMk41Single','Mk41-style single cell display',lambda:module(single=True))
    full=asset('mk41_eight','ModelMk41Eight','Mk41 / eight-cell strike-length module',lambda:module())
    deck=asset('mk41_deck','ModelMk41Deck','Mk41 / deck display',lambda:module(deck_only=True))
    sheet=Image.new('RGB',(1500,1250),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((45,25),'SM-6  /  STANDARD MISSILE 6',font=core.font(36),fill='#edf1f1')
    d.text((47,78),'EDITABLE MC ASSET SET  |  BOOSTER + CANISTER + 8-CELL Mk41',font=core.font(19),fill='#9fc1cc')
    sheet.paste(posed_render(*launch[:2],size=(1500,320)),(0,120))
    sheet.paste(posed_render(*cruise[:2],size=(1080,230)),(0,450))
    sheet.paste(posed_render(*booster[:2],size=(400,230)),(1090,450))
    sheet.paste(posed_render(*deck[:3],opens={'hatch_1':1},view=(.65,1,.85),size=(950,460)),(0,720))
    sheet.paste(posed_render(*tube[:3],opens={'hatch_1':1},view=(.8,.2,1),size=(210,460),upright=True),(950,750))
    sheet.paste(posed_render(*full[:2],view=(.7,.3,1),size=(340,460),upright=True),(1160,750))
    for xy,text in [((45,447),'BOOSTER REMOVED'),((1120,447),'BOOSTER'),((45,700),'Mk41 / ONE HATCH OPEN'),((960,720),'CANISTER'),((1180,720),'FULL MODULE')]:d.text(xy,text,font=core.font(17),fill='#a7c5ce')
    sheet.save(OUT/'overview.png')
    # Give the tall launcher a conventional upright view by rotating the wide-axis preview.
    for name,data in [('sm6_launch',launch),('sm6_flight',cruise),('sm6_canister',tube),('mk41_eight',full),('mk41_deck',deck)]:
        upright=name in ('sm6_canister','mk41_eight')
        posed_render(*data[:2],size=(700,1200) if upright else (1500,600),upright=upright).save(OUT/name/'preview.png')
    hatch_sheet=Image.new('RGB',(1400,700),(18,28,37));d=ImageDraw.Draw(hatch_sheet)
    hatch_sheet.paste(posed_render(*deck[:2],view=(.65,1,.85),size=(700,620)),(0,50))
    hatch_sheet.paste(posed_render(*deck[:3],opens={'hatch_1':1},view=(.65,1,.85),size=(700,620)),(700,50))
    d.text((35,15),'ALL CLOSED',font=core.font(24),fill='#d7e6eb');d.text((735,15),'CELL 1 OPEN / OTHERS CLOSED',font=core.font(24),fill='#d7e6eb');hatch_sheet.save(OUT/'hatch_states.png')
    frames=[]
    # Stable camera framing across the complete hinge arc, including the upright midpoint.
    framing=[]
    for b in deck[0]:
        pts=core.world_points(b);framing.extend(pts)
        if b['group']=='hatch_1':
            o,sign=deck[2]['hatch_1']
            for a in np.linspace(0,math.radians(sign*105),25):
                c,s=math.cos(a),math.sin(a);m=np.array([[1,0,0],[0,c,-s],[0,s,c]])
                framing.extend((pts-o)@m.T+o)
    for t in np.linspace(0,1,25):
        a=float(t*t*(3-2*t));frames.append(posed_render(*deck[:3],opens={'hatch_1':a},view=(.65,1,.85),size=(600,440),framing_points=framing))
    frames+=list(reversed(frames));frames[0].save(OUT/'hatch_cycle.gif',save_all=True,append_images=frames[1:],duration=50,loop=0)
    validate_hinges(deck[2])
    (OUT/'manifest.json').write_text(json.dumps(REPORT,indent=2)+'\n')
    with zipfile.ZipFile(OUT/'SM6_Mk41_MC_set.zip','w',zipfile.ZIP_DEFLATED) as z:
        for p in sorted(OUT.rglob('*')):
            if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))
    print(json.dumps(REPORT))

def booster_only():
    missile();core.BOXES=[b for b in core.BOXES if b['group']=='booster']
    for b in core.BOXES:b['lo'][1]+=40.2;b['hi'][1]+=40.2

def validate_hinges(pivots):
    # Java Y-reflected compensation and editor group pivot must produce identical world geometry.
    for name,(o,sign) in pivots.items():
        for t in np.linspace(0,1,31):
            a=math.radians(sign*105*t);c,s=math.cos(a),math.sin(a);m=np.array([[1,0,0],[0,c,-s],[0,s,c]])
            p=np.array(o)+[1,0,-sign*6];bb=(p-o)@m.T+o
            h=np.array(o)*[1,-1,1];j=p*[1,-1,1];mj=np.array([[1,0,0],[0,c,s],[0,-s,c]])
            result=mj@j+h-mj@h
            assert np.allclose(result,bb*[1,-1,1],atol=1e-8)

if __name__=='__main__':main()
