"""Original AK-630M / Type 1130-inspired game art, not engineering geometry.
Run from any cwd. Shared pixel/BB/OBJ tooling lives beside this source.
"""
from pathlib import Path
import sys, math, json, uuid, base64, io, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageFont
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
import build as shared
import structure_parts as parts
from texture_paint import paint as original_paint, RAMPS
OUT=HERE.parents[1]/'docs/ai/assets/ciws_study_20261104'
shared.SIZE=512

def paint(style,w,h,p):
    if style=='sleeve':
        im=Image.new('RGBA',(w,h),'#30424a');dr=ImageDraw.Draw(im)
        if w>=8 and h>=3:
            dr.line((1,h-1,w-2,h-1),fill='#293a42')
        return im
    if style.startswith('naval_'):
        im=original_paint(style[6:],w,h,p)
        old=[tuple(bytes.fromhex(c[1:])) for c in RAMPS['paint']]
        new=[tuple(bytes.fromhex(c[1:])) for c in ['#788886','#9ca9a4','#b8c2b9','#cbd3c8','#dfe3d6','#eceddf']]
        data=np.asarray(im).copy();src=data.copy()
        for a,b in zip(old,new):data[np.all(src[:,:,:3]==a,axis=2),:3]=b
        return Image.fromarray(data)
    return original_paint(style,w,h,p)
shared.paint=paint

def rod(m,name,a,b,width,parent,style='white_dark'):
    a=np.array(a,float);b=np.array(b,float);v=b-a;v/=np.linalg.norm(v)
    n=np.cross(v,[0,1,0] if abs(v[1])<.9 else [1,0,0]);n/=np.linalg.norm(n);k=np.cross(v,n)
    verts=[p+(s*n+t*k)*width/2 for p in [a,b] for s,t in [(-1,-1),(1,-1),(1,1),(-1,1)]]
    return parts.mesh(m,name,verts,[[3,2,1,0],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]],parent,style)

def ring(m,name,y,z,r,thickness,depth,parent,style='steel',n=12):
    # Separate convex sectors preserve the actual bore (no dark disk fake hole).
    for i in range(n):
        a,b=2*math.pi*i/n,2*math.pi*(i+1)/n
        poly=[(rad*math.cos(t),y+rad*math.sin(t)) for rad,t in [(r,a),(r,b),(r-thickness,b),(r-thickness,a)]]
        parts.prism(m,f'{name}_{i}',poly,[z-depth/2,z+depth/2],2,parent,style)

def barrelset(m,parent,count,y,z0,z1,radius,tube):
    rotor=m.group('barrel_rotor',parent,(0,y,0))
    for i in range(count):
        a=2*math.pi*i/count;x=radius*math.cos(a);Y=y+radius*math.sin(a)
        m.octagon(f'barrel_{i+1:02}',(x,Y,(z0+z1)/2),tube,z1-z0,'z',rotor,'steel_dark','black')
        m.octagon(f'muzzle_rim_{i+1:02}',(x,Y,z0-.014),tube*1.12,.045,'z',rotor,'steel','steel')
        # Recessed bore behind rim face; tiny low-poly bores intentionally use texture-size budget.
        m.octagon(f'bore_{i+1:02}',(x,Y,z0-.039),tube*.66,.006,'z',rotor,'black','black')
    return rotor

def ak630():
    m=shared.Model();base=m.group('deck_mount')
    m.octagon('deck_flange',(0,.10,0),1.04,.20,'y',base,'naval_panel')
    shared.oct_mesh(m,'fixed_pedestal',[(.19,1.08,0),(.88,.79,0)],base,'radome_shell','white_dark')
    # Service hatch follows the tapered plinth; fittings are texture, not floating blocks.
    m.box('pedestal_hatch',(-.30,.27,-.985),(.30,.73,-.951),base,'naval_access',rotation=(22.5,0,0),origin=(0,.27,-.969))
    m.octagon('azimuth_bearing',(0,.91,0),.84,.13,'y',base,'steel')
    az=m.group('azimuth',base,(0,.98,0))
    shared.oct_mesh(m,'rotating_flange',[(.97,.91,0),(1.09,.91,0)],az,'radome_band')
    shared.oct_mesh(m,'turret_shell',[(1.07,.88,0),(1.34,.88,0),(1.59,.88,0),(1.86,.74,0),(2.03,.40,0)],az,'radome_roof','radome_cap')
    shell=m.elements[-1]
    # Split the forward shell facet around a narrow real elevation slot.
    for band in [1,2]:
        f=shell['faces'].pop(f'side_{band}_5')
        v=[np.array(shell['vertices'][f'{j}_{k}'])/16 for j,k in [(band,5),(band,6),(band+1,6),(band+1,5)]]
        l0,r0,r1,l1=v
        for side in [-1,1]:
            a,b=(l0,l1) if side<0 else (r0,r1)
            aa=a.copy();bb=b.copy();aa[0]=side*.215;bb[0]=side*.215
            e=parts.mesh(m,f'port_cheek_{band}_{side}',[a,aa,bb,b],[[0,1,2,3]],az,'radome_cap')
            face=e['faces']['0'];p=np.array([e['vertices'][k] for k in face['vertices']])
            if np.cross(p[1]-p[0],p[2]-p[0])[2]>0:face['vertices'].reverse()
            e=parts.mesh(m,f'port_inner_{band}_{side}',[aa,bb,[bb[0],bb[1],-.58],[aa[0],aa[1],-.58]],[[0,1,2,3]],az,'steel_dark')
            face=e['faces']['0'];p=np.array([e['vertices'][k] for k in face['vertices']])
            if np.cross(p[1]-p[0],p[2]-p[0])[0]*side>0:face['vertices'].reverse()
    m.box('gun_port_back',(-.30,1.29,-.59),(.30,1.87,-.49),az,'black')
    elev=m.group('elevation',az,(0,1.62,-.60))
    m.octagon('gun_sleeve',(0,1.62,-1.62),.155,2.20,'z',elev,'sleeve','steel_dark')
    m.octagon('sleeve_root',(0,1.62,-.61),.185,.24,'z',elev,'steel_dark')
    m.octagon('sleeve_end_band',(0,1.62,-2.65),.173,.12,'z',elev,'steel_dark')
    rotor=barrelset(m,elev,6,1.62,-2.84,-2.69,.086,.033)
    ring(m,'muzzle_retainer',1.62,-2.79,.166,.035,.10,rotor)
    # Low rear inspection hatch and captive handles lie directly against shell.
    m.box('rear_service',(-.32,1.15,.80),(.32,1.55,.88),az,'naval_access')
    for x in [-.23,.23]:m.box('rear_hinge_'+str(x),(x-.04,1.24,.875),(x+.04,1.42,.925),az,'white_dark')
    return m

def type1130():
    m=shared.Model();base=m.group('deck_mount')
    m.octagon('deck_flange',(0,.12,.1),1.13,.24,'y',base,'naval_panel')
    m.octagon('pedestal',(0,.32,.1),.94,.21,'y',base,'white_dark')
    m.octagon('azimuth_bearing',(0,.46,.1),1.03,.13,'y',base,'steel')
    az=m.group('azimuth',base,(0,.52,.1))
    m.box('turntable',(-1.15,.51,-.80),(1.15,.68,1.02),az,'naval_panel')
    # Sloping rear equipment casing is one closed tapered prism.
    parts.prism(m,'rear_casing',[(.68,.20),(.68,1.02),(1.73,1.02),(2.0,.47),(2.0,.20)],[-.91,.91],0,az,'naval_panel')
    for s in [-1,1]:
        x=s*.92
        # The side cheeks carry the gun's trunnions, sensor towers and magazines.
        parts.prism(m,f'cheek_{s}',[(.66,-.72),(.66,.64),(1.93,.64),(2.19,.29),(2.19,-.43),(1.89,-.72)],[x-.23,x+.23],0,az,'naval_panel')
        m.octagon(f'drum_housing_{s}',(s*1.16,1.50,-.08),.57,.35,'x',az,'white_dark','radome_cap')
        m.octagon(f'drum_lid_{s}',(s*1.35,1.50,-.08),.52,.07,'x',az,'radome_band','radome_cap')
        m.box(f'drum_latch_{s}',(s*1.40-.035,1.38,-.18),(s*1.40+.035,1.62,.02),az,'naval_access')
        m.box(f'lower_access_{s}',(x-.24,.76,-.73),(x+.24,1.13,-.68),az,'naval_access')
    # A low receiver between both continuous side cheeks; elevation pivot is X.
    elev=m.group('elevation',az,(0,1.67,-.18))
    m.box('receiver',(-.52,1.36,-.61),(.52,2.00,.48),elev,'naval_panel',faces={'south':'naval_vents'})
    for s in [-1,1]:m.octagon(f'trunnion_{s}',(s*.65,1.67,-.18),.32,.34,'x',elev,'steel','white_dark')
    rotor=barrelset(m,elev,11,1.74,-2.55,-.52,.235,.045)
    ring(m,'front_rotor',1.74,-2.41,.325,.035,.12,rotor)
    ring(m,'rear_rotor',1.74,-.84,.33,.04,.15,rotor)
    # Open triangular shroud: four longitudinal chords + diagonals on all sides.
    # Kept on elevation, not on spinning barrels. Real holes remain open.
    corners=[(-.39,-.39),(.39,-.39),(.39,.39),(-.39,.39)]
    zs=[-.64,-1.20,-1.76]
    for i,(x,dy) in enumerate(corners):
        rod(m,f'shroud_chord_{i}',(x,1.74+dy,zs[0]),(x*.86,1.74+dy*.86,zs[-1]),.065,elev)
    for j,z in enumerate(zs):
        sc=1-.14*j/2
        for i,(x,dy) in enumerate(corners):
            X,D=corners[(i+1)%4]
            rod(m,f'shroud_ring_{j}_{i}',(x*sc,1.74+dy*sc,z),(X*sc,1.74+D*sc,z),.062,elev)
    for j in range(2):
        for i,(x,dy) in enumerate(corners):
            X,D=corners[(i+1)%4];a=1-.14*j/2;b=1-.14*(j+1)/2
            rod(m,f'shroud_diagonal_{j}_{i}',(x*a,1.74+dy*a,zs[j]),(X*b,1.74+D*b,zs[j+1]),.055,elev)
    # Radar and electro-optic heads stand on the rear cheeks, not the gun.
    m.box('radar_foot',(.34,2.0,.10),(.83,2.22,.61),az,'naval_panel')
    parts.prism(m,'radar_pedestal',[(2.20,.12),(2.20,.60),(2.81,.45),(2.81,.23)],[.43,.75],0,az,'white')
    radar=m.group('radar_head',az,(.59,2.90,.31))
    m.octagon('radar_back',(.59,2.90,.36),.45,.31,'z',radar,'white_dark','radome_cap')
    m.octagon('radar_face',(.59,2.90,.18),.47,.12,'z',radar,'radome_band','radome_cap')
    m.box('optical_foot',(-.98,2.0,.10),(-.52,2.22,.60),az,'naval_panel')
    parts.prism(m,'optical_pedestal',[(2.18,.14),(2.18,.56),(2.68,.45),(2.68,.25)],[-.88,-.62],0,az,'white')
    optical=m.group('optical_head',az,(-.75,2.78,.33))
    m.octagon('optical_housing',(-.75,2.78,.33),.25,.43,'z',optical,'white','white_dark')
    m.box('optical_lens',(-.91,2.63,.104),(-.59,2.93,.12),optical,'lens_face')
    return m

def animations(d):
    upper=18 if d['name']=='ak630m' else 30
    a=shared.rig.clip(d,'tracking_demo',4,{
        'azimuth':{'rotation':[(0,[0,-22,0]),(2,[0,22,0]),(4,[0,-22,0])]},
        'elevation':{'rotation':[(0,[8,0,0]),(2,[upper,0,0]),(4,[8,0,0])]},
        'barrel_rotor':{'rotation':[(0,[0,0,0]),(4,[0,0,720])]}})
    a['loop']='loop'
    spin=shared.rig.clip(d,'barrel_spin',1,{'barrel_rotor':{'rotation':[(0,[0,0,0]),(1,[0,0,360])]}});spin['loop']='loop'
    # Mechanical firing presentation only; muzzle particles require game integration.
    burst=shared.rig.clip(d,'firing_motion',2,{'barrel_rotor':{'rotation':[(0,[0,0,0]),(.4,[0,0,40]),(1.6,[0,0,680]),(2,[0,0,720])]}})
    return a

def title(im,name,sub):
    out=Image.new('RGB',(im.width,im.height+74),'#dce3e6');out.paste(im,(0,74));dr=ImageDraw.Draw(out)
    font=lambda n:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',n)
    dr.text((22,9),name,font=font(24),fill='#293f4a');dr.text((24,44),sub,font=font(15),fill='#546b72');return out

def check(d,n):
    ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
    groups=list(shared.rig.groups(d['outliner']));assert len({g['uuid'] for g in groups})==len(groups)
    leaves=[]
    for g in groups:leaves.extend(c for c in g['children'] if isinstance(c,str))
    assert sorted(leaves)==sorted(ids)
    assert len([e for e in d['elements'] if e['name'].startswith('barrel_')])==n
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else f['uv'])
            assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=shared.SIZE
    a=d['animations'][0];first=shared.scene(d,a,0);last=shared.scene(d,a,4)
    assert all(np.allclose(x['_points'],y['_points'],atol=1e-5) for x,y in zip(first,last))
    base={x['name']:x['_points'] for x in shared.scene(d) if x['name'] in ('deck_flange','pedestal','fixed_pedestal')}
    for t in np.linspace(0,4,81):
        for e in shared.scene(d,a,t):
            assert np.isfinite(e['_points']).all()
            if e['name'] in base:assert np.allclose(base[e['name']],e['_points'])
    pts=np.concatenate([x['_points'] for x in shared.scene(d)])/16
    return {'elements':len(ids),'barrels':n,'bounds_blocks':(pts.max(0)-pts.min(0)).round(4).tolist(),'checks':'UV, unique UUIDs, hierarchy, barrel count, 81 poses, fixed deck, loop seam passed','GUI_game':'NOT_RUN','visual_approval':'PENDING'}

def main():
    OUT.mkdir(parents=True,exist_ok=True);result={};previews=[];datasets=[]
    for ident,label,fn,n in [('ak630m','AK-630M · 苏联',ak630,6),('type1130','1130 型 · 中国',type1130,11)]:
        shared.uid=lambda s:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:'+ident+':20261104:'+s))
        m=fn();d=m.data(ident)
        for k in ['name','path','relative_path']:d['textures'][0][k]=ident+'.png'
        a=animations(d);m.atlas.image.save(OUT/(ident+'.png'))
        (OUT/(ident+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,indent=2),encoding='utf-8')
        shared.OUT=OUT;shared.export_obj(d)
        for ext in ['obj','mtl']:
            p=OUT/('phalanx.'+ext);(OUT/(ident+'.'+ext)).write_text(p.read_text().replace('phalanx',ident),encoding='utf-8');p.unlink()
        result[ident]=check(json.loads((OUT/(ident+'.bbmodel')).read_text(encoding='utf-8')),n)
        assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/(ident+'.png')).read_bytes()
        # Beauty pose is elevated, neutral orientation; static source remains level.
        pose=shared.rig.clip(d,'display_pose',0,{'elevation':{'rotation':[(0,[12,0,0])]}})
        preview=title(shared.render(d,m.atlas.image,(5,3,-7),(820,700),pose),label,'原创像素模型 · 炮座 / 俯仰 / 炮管独立分组')
        preview.save(OUT/(ident+'_preview.png'));previews.append(preview)
        sheet=Image.new('RGB',(1440,1050),'#dce3e6')
        for i,(view,text_) in enumerate([((0,0,-1),'正视'),((1,0,0),'侧视'),((0,1,.001),'俯视'),((-4,2,5),'背面')]):
            im=title(shared.render(d,m.atlas.image,view,(720,450)),label+' / '+text_,'静态水平姿态 · 1 格 = 16 模型单位')
            sheet.paste(im,((i%2)*720,(i//2)*525))
        sheet.save(OUT/(ident+'_views.png'));datasets.append((ident,label,d,m.atlas.image,a))
        print(ident,result[ident],flush=True)
    both=Image.new('RGB',(1640,774));both.paste(previews[0],(0,0));both.paste(previews[1],(820,0));both.save(OUT/'comparison.png')
    (OUT/'validation.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    if '--still' not in sys.argv:
        for ident,label,d,tex,a in datasets:
            bounds=np.concatenate([b['_points'] for t in np.linspace(0,4,17) for b in shared.scene(d,a,t)])
            frames=[title(shared.render(d,tex,(4,2.7,-7),(640,530),a,float(t),bounds=bounds),label,'动作示意：转向 / 俯仰 / 炮管转动').convert('P',palette=Image.Palette.ADAPTIVE,colors=128) for t in np.linspace(0,4,49)[:-1]]
            frames[0].save(OUT/(ident+'_motion.gif'),save_all=True,append_images=frames[1:],duration=83,loop=0,disposal=2)
            print(ident,'animation rendered',flush=True)

if __name__=='__main__':main()
