"""Cold grey/navy heavy game light lance, with CBC mount reference.
All dimensions are visual block units, not a real weapon design.
"""
from pathlib import Path
import sys,json,copy,io,zipfile,hashlib,math
import numpy as np
from PIL import Image,ImageDraw,ImageFont
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'art/compact_laser_20261105'))
import build_laser as prior
from render_lance import render as render_fx
import industrial_parts
s=prior.s;parts=prior.parts
OUT=ROOT/'docs/ai/assets/cbc_light_lance_20261106'
JAR=Path('D:/5/libs/createbigcannons-5.8.3edited.jar')
CREATE_JAR=Path('D:/5/libs/create-1.20.1-0.5.1.j.jar')
SOURCES={};TEXTURES={}
PAL={'armor':('#aab5c0','#d5dce1','#697987'),
 'iron':('#465461','#70818d','#283440'),'dark':('#1c242e','#3a4756','#101820'),
 'navy':('#293d56','#536b82','#18293d'),
 'vent':('#424f5c','#788b99','#202c39'),'energy':('#b7e5f5','#f6fcff','#619ab9'),
 'coil':('#637e91','#a9c3d0','#364f63'),
 'beam':('#f2fbff','#ffffff','#71c9ee'),'flash':('#c8f3ff','#faffff','#75cef0'),
 'cast':('#63717d','#929fa8','#37444f'),'tube':('#25323e','#25323e','#25323e'),
 'fin':('#5b6870','#5b6870','#5b6870'),'steel':('#8c9aa4','#8c9aa4','#8c9aa4'),
 'pipe':('#394958','#394958','#394958'),'knurl':('#3d4b58','#73818b','#27323e'),
 'dial':('#b9c3c3','#e2e5df','#303b44'),'frame':('#727f88','#a3aeb5','#394650')}

def paint(style,w,h,p):
    if style.startswith('cbc:'):return TEXTURES[style].resize((w,h),Image.Resampling.NEAREST)
    if style=='glass':return prior.paint('glass',w,h,p)
    c,hi,lo=PAL[style];im=Image.new('RGBA',(w,h),c);d=ImageDraw.Draw(im)
    if style in ('fin','pipe'):return im
    if style in ('tube','steel'):
        # CBC study: a handful of broad pixel-value bands on a cuboid, not mesh facets.
        bands=['#17222d','#2c3946','#43515d','#53616b'] if style=='tube' else ['#47535e','#697781','#89979e','#a3afb4']
        cross=min(w,h)
        for y in range(h):
            for x in range(w):
                q=x if w<=h else y;edge=min(q,cross-1-q)
                idx=min(3,int(edge/max(1,cross*.13)))
                # Sparse authored patches, repeated at block scale rather than noisy pixels.
                along=y if w<=h else x
                if idx==3 and (along//3)%5==2:idx=2
                im.putpixel((x,y),tuple(int(bands[idx][k:k+2],16) for k in (1,3,5))+(255,))
        return im
    if style=='frame':
        for inset,color in [(0,'#38434e'),(1,'#8d9ca5'),(2,'#65747f')]:
            if min(w,h)>2*inset:d.rectangle((inset,inset,w-1-inset,h-1-inset),outline=color,width=1)
        for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:d.point((x,y),fill='#b4bec4')
        return im
    if style=='dial':
        d.line((w//2,h//2,w-2,2),fill=lo,width=1)
        for x,y in [(w//2,1),(1,h//2),(w-2,h//2),(w//2,h-2)]:d.point((x,y),fill=lo)
        return im
    if style=='knurl':
        for x in range(1,w,3):d.line((x,0,x,h-1),fill=hi)
        return im
    if style in ('beam','flash'):
        # Hard pixel bands: white core with two discrete cool edges, no PBR blur.
        if style=='beam':
            if w<h:
                for x in range(w):
                    edge=min(x,w-1-x);color=lo if edge==0 else '#b7ecff' if edge==1 else c
                    d.line((x,0,x,h-1),fill=color)
            else:
                for y in range(h):
                    edge=min(y,h-1-y);color=lo if edge==0 else '#b7ecff' if edge==1 else c
                    d.line((0,y,w-1,y),fill=color)
        return im
    if min(w,h)>=3:
        d.line((0,0,w-1,0),fill=hi);d.line((0,0,0,h-1),fill=hi)
        d.line((1,h-1,w-1,h-1),fill=lo);d.line((w-1,1,w-1,h-1),fill=lo)
    if style in ('armor','iron','cast') and min(w,h)>7:
        d.line((2,h-3,w-3,h-3),fill=lo)
        for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:
            d.point((x,y),fill=lo);d.point((x,y-1),fill=hi)
        if w>16:d.line((4,2,7,2),fill=hi)
    if style=='vent' and min(w,h)>4:
        for y in range(2,h-2,3):d.line((2,y,w-3,y),fill=lo);d.line((2,y+1,w-3,y+1),fill=hi)
    if style=='coil' and w>3:
        for x in range(2,w-1,3):d.line((x,1,x,h-2),fill=lo);d.line((x+1,1,x+1,h-2),fill=hi)
    return im
s.paint=paint;s.SIZE=512

class Atlas(s.Atlas):
    def tile(self,style,w,h):
        if style=='dial':w,h=max(10,w),max(10,h)
        return super().tile(style,w,h)

def cbc_json(z,name):
    raw=z.read(name);SOURCES[name]=hashlib.sha256(raw).hexdigest();d=json.loads(raw)
    if 'parent' in d and not d['parent'].startswith('minecraft:'):
        ns,path=d['parent'].split(':');parent=cbc_json(z,f'assets/{ns}/models/{path}.json')
        d['textures']={**parent.get('textures',{}),**d.get('textures',{})}
    return d

def import_cbc(m,z,path,group,y):
    d=cbc_json(z,path)
    for i,e in enumerate(d['elements']):
        name='cbc_'+Path(path).stem+'_'+str(i)
        lo=np.array(e['from'])/16+[-.5,y,-.5];hi=np.array(e['to'])/16+[-.5,y,-.5]
        cube=m.box(name,lo,hi,group,'iron');faces={}
        for face,info in e['faces'].items():
            tex=info['texture']
            while tex.startswith('#'):tex=d['textures'][tex[1:]]
            ns,rel=tex.split(':');tp=f'assets/{ns}/textures/{rel}.png';key='cbc:'+tp
            if key not in TEXTURES:
                if ns=='create':
                    with zipfile.ZipFile(CREATE_JAR) as cz:raw=cz.read(tp)
                else:raw=z.read(tp)
                SOURCES[tp]=hashlib.sha256(raw).hexdigest();TEXTURES[key]=Image.open(io.BytesIO(raw)).convert('RGBA')
            im=TEXTURES[key];u,v,U,V=m.atlas.tile(key,*im.size)
            uv=info.get('uv',[0,0,16,16]);faces[face]={'texture':0,'uv':[u+uv[0]/16*im.width,v+uv[1]/16*im.height,u+uv[2]/16*im.width,v+uv[3]/16*im.height]}
            if info.get('rotation'):faces[face]['rotation']=info['rotation']
        x,y0,z0=lo*16;X,Y,Z=hi*16
        cube['type']='mesh';cube['origin']=[0,0,0]
        cube['vertices']={str(k):list(p) for k,p in enumerate([(x,y0,z0),(X,y0,z0),(X,Y,z0),(x,Y,z0),(x,y0,Z),(X,y0,Z),(X,Y,Z),(x,Y,Z)])}
        mapped={}
        for face,info in faces.items():
            keys=list(map(str,s.core.FACES[face]));uv=s.uvcoords({'faces':{face:info['uv']}},face)
            shift=info.get('rotation',0)//90;uv=uv[shift:]+uv[:shift]
            mapped[face]={'vertices':keys,'uv':dict(zip(keys,uv)),'texture':0}
        cube['faces']=mapped

def profile(rx,ry,cy=2.5,cut=.10):
    return [(rx-cut,cy+ry),(-rx+cut,cy+ry),(-rx,cy+ry-cut),(-rx,cy-ry+cut),(-rx+cut,cy-ry),(rx-cut,cy-ry),(rx,cy-ry+cut),(rx,cy+ry-cut)]

def ring(m,name,outer,inner,z0,z1,g,style):
    for i in range(8):parts.prism(m,name+'_'+str(i),[outer[i],outer[(i+1)%8],inner[(i+1)%8],inner[i]],[z0,z1],2,g,style)

def model(radiator_count=1,guide_count=1):
    m=s.Model();m.atlas=Atlas();base=m.group('cbc_fixed_reference');yaw=m.group('yaw',origin=(0,2.5,0));pitch=m.group('pitch',yaw,origin=(0,2.5,0))
    with zipfile.ZipFile(JAR) as z:
        import_cbc(m,z,'assets/createbigcannons/models/block/cannon_mount/cannon_mount.json',base,0)
        import_cbc(m,z,'assets/createbigcannons/models/block/cannon_mount/rotating_mount.json',yaw,1)
        import_cbc(m,z,'assets/createbigcannons/models/block/cannon_carriage/carriage_axle.json',pitch,2)
    industrial_parts.build(m,pitch,radiator_count,guide_count)
    return m

def motion(d):
    return industrial_parts.motion(d)

def subset(d,keep):
    out=copy.deepcopy(d);out['elements']=[e for e in out['elements'] if keep(e)]
    ids={e['uuid'] for e in out['elements']}
    def prune(nodes):
        return [dict(n,children=prune(n['children'])) if isinstance(n,dict) else n for n in nodes if isinstance(n,dict) or n in ids]
    out['outliner']=prune(out['outliner']);return out

def save(m,d,name):
    d['name']=name
    for key in ['name','path','relative_path']:d['textures'][0][key]=name+'.png'
    (OUT/(name+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,indent=2),encoding='utf-8');m.atlas.image.save(OUT/(name+'.png'))

def localize(gun):
    d=copy.deepcopy(gun);delta=np.array([8,-32,8])
    for g in s.rig.groups(d['outliner']):g['origin']=(np.array(g['origin'])+delta).tolist()
    for e in d['elements']:
        e['origin']=(np.array(e['origin'])+delta).tolist()
        if e['type']=='mesh':e['vertices']={k:(np.array(p)+delta).tolist() for k,p in e['vertices'].items()}
        else:
            for key in ['from','to']:e[key]=(np.array(e[key])+delta).tolist()
    return d

def obj(d,name):
    lines=['mtllib '+name+'.mtl','usemtl surface'];idx=1
    for e in s.scene(d):
        lines.append('o '+e['name'])
        for key,face in e.get('face_indices',s.core.FACES).items():
            if key not in e['faces']:continue
            pts=e['_points'][list(face)];uv=s.uvcoords(e,key)
            lines+=['v '+' '.join(f'{v/16:.6f}' for v in p) for p in pts]
            lines += [f'vt {u/512:.7f} {1-v/512:.7f}' for u,v in uv]
            try: tris=prior.triangles(pts.tolist())
            except ValueError as ex:raise ValueError((e['name'],key,pts.tolist())) from ex
            for tri in tris:lines.append('f '+' '.join(f'{idx+j}/{idx+j}' for j in tri))
            idx+=len(face)
    (OUT/(name+'.obj')).write_text('\n'.join(lines)+'\n',encoding='utf-8');(OUT/(name+'.mtl')).write_text(f'newmtl surface\nKd 1 1 1\nmap_Kd {name}.png\n',encoding='utf-8')

def with_demo(m,d):
    """Attach preview-only FX to the translated muzzle of any module layout."""
    preview=copy.deepcopy(d)
    focus=next(g for g in s.rig.groups(preview['outliner']) if g['name']=='focus')
    muzzle=next(g for g in s.rig.groups(preview['outliner']) if g['name']=='muzzle_module')
    dz=muzzle['origin'][2]/16+3.0
    ray=m.group('demo_ray',origin=(0,2.5,-3.40+dz))
    m.box('demo_beam',(-.30,2.20,-9.4+dz),(.30,2.80,-3.40+dz),ray,'beam')
    flash=m.group('demo_flash',origin=(0,2.5,-3.42+dz))
    star=[(0,3.45),(.18,2.72),(.75,2.5),(.18,2.28),(0,1.55),(-.18,2.28),(-.75,2.5),(-.18,2.72)]
    for i in range(8):parts.prism(m,'demo_flash_'+str(i),[(0,2.5),star[i],star[(i+1)%8]],[-3.48+dz,-3.39+dz],2,flash,'flash','flash')
    preview['elements']+=copy.deepcopy(m.elements[len(d['elements']):]);focus['children'] += [ray,flash]
    preview['textures']=m.data('demo')['textures'];a=s.rig.clip(preview,'beam_channel',8,{
        'demo_ray':{'scale':[(0,[.001]*3),(3.22,[.001]*3),(3.3,[1.1,1.1,1]),(3.46,[1,1,1]),(4.25,[1,1,1]),(4.38,[.001,.001,1]),(4.45,[.001]*3),(8,[.001]*3)]},
        'demo_flash':{'scale':[(0,[.001]*3),(3.23,[.001]*3),(3.30,[1]*3),(3.47,[.5]*3),(4.22,[.5]*3),(4.4,[.001]*3),(8,[.001]*3)]}})
    pd=next(a for a in preview['animations'] if a['name']=='demonstration');pd['animators'].update(a['animators']);preview['animations'].remove(a)
    return preview,pd

def main():
    OUT.mkdir(parents=True,exist_ok=True);m=model();d=copy.deepcopy(m.data('light_lance'));demo=motion(d)
    gun=subset(d,lambda e:not e['name'].startswith('cbc_'));local=localize(gun)
    save(m,local,'light_lance');save(m,d,'light_lance_mounted');obj(local,'light_lance')
    (OUT/'cbc_reference.json').write_text(json.dumps({'jar':JAR.name,'files':SOURCES,'mount_block_origin':[0,0,0],'pitch_pivot':[.5,2.5,.5],'asset_origin':'mount block bottom centre; forward -Z','weapon_block_origin':[0,2,0],'mesh_to_weapon_block_translation':[.5,-2,.5]},ensure_ascii=False,indent=2),encoding='utf-8')
    mask=Image.new('RGBA',(512,512))
    for region in m.atlas.regions:
        if region['style']=='energy':
            u,v,U,V=region['uv'];mask.paste(m.atlas.image.crop((u,v,U,V)),(u,v))
    mask.save(OUT/'light_lance_emissive.png')
    prior.caption(s.render(d,m.atlas.image,[1,.65,-1.25],(1280,960),demo,3.2),'方镜筒光矛 · CBC 风格研究版','方柱轮廓 / 像素体积明暗 / 外露散热 / 老式机械调焦').save(OUT/'preview.png')
    sheet=Image.new('RGB',(1600,1240))
    for i,(view,title) in enumerate([([0,.001,-1],'正面 · 镜筒与厚镜框'),([1,.001,0],'侧面 · 散热片与机械调焦'),([0,.001,1],'背面 · 仪表与散热风扇'),([.7,.8,1],'后上方 · 冷却管路与散热器')]):
        sheet.paste(prior.caption(s.render(d,m.atlas.image,view,(800,540)),title,'CBC 原底座参照 / 炮身为独立新模型'),((i%2)*800,(i//2)*620))
    sheet.save(OUT/'multiview.png')
    prior.caption(s.render(gun,m.atlas.image,[1,.6,-1.3],(1280,720)),'方镜筒光矛 · 独立炮身','不包含 CBC 原底座；安装原点与炮轴说明见 README').save(OUT/'weapon_only.png')
    validate(d)
    if '--quick' in sys.argv:return
    preview,pd=with_demo(m,d);save(m,preview,'light_lance_demo')
    fxmask=Image.new('RGBA',(512,512))
    for region in m.atlas.regions:
        if region['style'] in ('energy','beam','flash'):
            u,v,U,V=region['uv'];fxmask.paste(m.atlas.image.crop((u,v,U,V)),(u,v))
    fxmask.save(OUT/'light_lance_demo_emissive.png')
    (OUT/'fx_preview_material.json').write_text(json.dumps({'format':'art handoff metadata, not a game material file','emissive_mesh_prefix':'demo_','emissive_atlas':'light_lance_demo_emissive.png','beam_width_blocks':.6,'beam_peak_width_blocks':.66,'beam_length_blocks':6,'main_weapon_contains_beam':False,'pixel_bloom':'render_lance.py preview only; 4px grid with box blur','game_renderer':'NOT_IMPLEMENTED'},ensure_ascii=False,indent=2),encoding='utf-8')
    camera=copy.deepcopy(preview)
    # Keep the cannon readable while the long beam continues out of the frame.
    for e in camera['elements']:
        if e['name']=='demo_beam':
            e['from'][2]=max(e['from'][2],-6.8*16)
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,8,33) for e in s.scene(camera,pd,t)])
    prior.caption(render_fx(preview,m.atlas.image,[1,.55,-.8],(1440,850),pd,3.34,bounds=bounds),'方镜筒光矛 · 发射演示','光柱直径约 0.6 格 / 白芯蓝边 / 炮口短闪 / 仅为视觉演示').save(OUT/'firing_preview.png')
    frames=[]
    for i in range(96):
        t=i/12;state='转向瞄准' if t<1.5 else '拨杆调焦 / 内镜前移' if t<3.25 else '光矛发射' if t<4.45 else '停止发射 / 风扇散热' if t<6.8 else '复位'
        frames.append(prior.caption(render_fx(preview,m.atlas.image,[1,.55,-.8],(1100,660),pd,t,bounds=bounds),'方镜筒光矛 · 工业机械重构版',state+' / 蓝白光柱仅用于预览'))
    frames[0].save(OUT/'animation.gif',save_all=True,append_images=frames[1:],duration=83,loop=0,optimize=False)
    contact=Image.new('RGB',(1440,646))
    for i,k in enumerate([0,29,41,49,60,89]):contact.paste(frames[k].resize((480,323)),((i%3)*480,(i//3)*323))
    contact.save(OUT/'animation_contact_sheet.png');print('ASSETS',OUT)

def validate(d):
    ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
    fixed={e['name']:e['_points'] for e in s.scene(d) if e['name'].startswith('cbc_cannon_mount_')}
    for a in d['animations']:
        for t in np.linspace(0,a['length'],41):
            for e in s.scene(d,a,t):
                assert np.isfinite(e['_points']).all()
                if e['name'] in fixed:assert np.allclose(e['_points'],fixed[e['name']])
        if a['loop']=='loop':assert all(np.allclose(x['_points'],y['_points']) for x,y in zip(s.scene(d,a,0),s.scene(d,a,a['length'])))
    pts=np.concatenate([e['_points'] for e in s.scene(d) if not e['name'].startswith('cbc_')])/16
    report={'new_parts':sum(not e['name'].startswith('cbc_') for e in d['elements']),'cbc_reference_parts':sum(e['name'].startswith('cbc_') for e in d['elements']),'weapon_bounds':[pts.min(0).tolist(),pts.max(0).tolist()],'weapon_size':(pts.max(0)-pts.min(0)).tolist(),'clips':[a['name'] for a in d['animations']],'sampled_poses':205,'fixed_base_stable':True,'loop_endpoints_match':True,'CBC_game_assembly':'NOT_IMPLEMENTED','GUI_and_game':'NOT_RUN'}
    (OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print(report)

if __name__=='__main__':main()
