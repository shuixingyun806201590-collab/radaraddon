"""Small fictional game laser turret on the retained bread CIWS yaw/base assembly.
No weapon performance or real optics engineering. One block = 16 model units.
"""
from pathlib import Path
import sys,json,math,copy,uuid,hashlib,base64,io
import numpy as np
from PIL import Image,ImageDraw,ImageFont
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'art/phalanx_20261104'));sys.path.insert(0,str(ROOT/'tools/ai'))
import build as s
import structure_parts as parts
from polygon_triangles import triangles
OUT=ROOT/'docs/ai/assets/compact_laser_20261105'
SOURCE=ROOT/'src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png'
s.SIZE=512
PALETTE={'body':('#7e8c8c','#afbab4','#4f6267'),'plain':('#7e8c8c','#afbab4','#4f6267'),
 'rim':('#606f72','#929fa0','#39494f'),'joint':('#424c50','#687575','#273237'),
 'glass':('#344c54','#b0c7c5','#23343d'),'glow':('#d5eee1','#f1f6df','#88b6ba'),
 'vent':('#657175','#929e9e','#354249'),'cover':('#899799','#b1bfbb','#576b70'),
 'sensor':('#243b42','#83b7bd','#142a30'),'status':('#c3ad69','#e1d69b','#786e4c'),'front':('#7e8c8c','#afbab4','#4f6267'),'frame_dark':('#2a353b','#2a353b','#2a353b'),'frame_light':('#55676b','#55676b','#55676b')}

def paint(style,w,h,p):
    c,hi,lo=PALETTE[style];im=Image.new('RGBA',(w,h),c);d=ImageDraw.Draw(im)
    if style in ('plain','frame_dark','frame_light'):return im
    if style=='front':
        d.line((0,0,w-1,0),fill=hi);d.line((0,0,0,h-1),fill=hi)
        d.line((1,h-1,w-1,h-1),fill=lo);d.line((w-1,1,w-1,h-1),fill=lo)
        for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:
            d.rectangle((x,y,x+1,y+1),fill='#43545b');d.point((x,y),fill='#aebbb8')
        return im
    if style=='glass':
        # Opaque backed lens: sparse staircase reflections, no smooth gradient
        # and no broad luminous overlay that would erase the glass pattern.
        for y in range(1,h-1):
            for x in range(1,w-1):
                diagonal=x+y
                if diagonal in (round(w*.65),round(w*.65)+1):
                    d.point((x,y),fill=hi if x>2 and y>2 else '#617c84')
                elif diagonal in (round(w*1.30),round(w*1.30)+1) and x>=w//2:
                    d.point((x,y),fill='#718e94')
                elif diagonal>round(w*1.55):
                    d.point((x,y),fill='#2b3f49')
        d.line((0,h-1,w-1,h-1),fill=lo);d.line((w-1,0,w-1,h-1),fill=lo)
        d.line((1,0,w-3,0),fill='#617c84');d.line((0,1,0,h-3),fill='#617c84')
        return im
    if style=='glow':
        if min(w,h)>=3:
            d.point((w//2,h//2),fill=hi)
        return im
    if min(w,h)>=3:
        d.line((0,0,w-1,0),fill=hi);d.line((0,0,0,h-1),fill=hi)
        d.line((0,h-1,w-1,h-1),fill=lo);d.line((w-1,0,w-1,h-1),fill=lo)
    if style in ('body','cover') and min(w,h)>7:
        d.line((2,h-3,w-3,h-3),fill=lo)
        for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:d.point((x,y),fill=lo)
        d.line((2,3,min(5,w-3),3),fill=hi)
    if style=='vent' and w>=5 and h>=5:
        for y in range(2,h-2,3):
            d.line((2,y,w-3,y),fill=lo);d.line((2,y+1,w-3,y+1),fill=hi)
    if style in ('glass','sensor','glow') and min(w,h)>3:
        d.rectangle((1,1,w-2,h-2),fill=lo)
        d.rectangle((2,2,w-3,h-3),fill=c)
        d.line((2,2,min(w-3,4),2),fill=hi)
        if h>6:d.line((2,3,2,min(h-3,5)),fill=hi)
    return im
s.paint=paint
class Atlas(s.Atlas):
    def __init__(self):
        super().__init__();self.image.paste(Image.open(SOURCE).convert('RGBA'),(0,0))
        self.free=[(257,1,254,510),(1,257,254,254)]
    def tile(self,style,w,h):
        if style in ('glass','sensor'):w,h=max(w,10),max(h,10)
        return super().tile(style,w,h)

# Extracted from CiwsTurretModel.createBodyLayer; only fixed base and yaw children.
BREAD=[('bread_base_plate',(0,0),(-16,-6,-16),(32,6,32),(0,0,0),(0,0,0),'base'),
 ('bread_base_collar',(0,75),(-11,-12,-11),(22,6,22),(0,0,0),(0,0,0),'base'),
 ('bread_yoke_left',(88,78),(-15,-30,-9),(4,18,18),(0,0,0),(0,0,0),'yaw'),
 ('bread_yoke_right',(0,103),(11,-30,-9),(4,18,18),(0,0,0),(0,0,0),'yaw'),
 ('bread_yoke_brace_left',(88,114),(-2,-2,-9),(4,6,18),(-12.1716,-12,0),(0,0,math.degrees(-.7854)),'yaw'),
 ('bread_yoke_brace_right',(44,103),(-2,-3,-9),(4,6,18),(11.4645,-11.2929,0),(0,0,math.degrees(.7854)),'yaw')]

def bread(m,row,g):
    name,(u,v),lo,sz,offset,rotation,_=row;x,y,z=lo;w,h,d=sz;X,Y,Z=np.array(lo)+sz
    pts=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]],float)
    pts=(pts@s.rig.rot(rotation).T+offset)*[-1,-1,1]
    uv={'west':[u,v+d,u+d,v+d+h],'north':[u+d,v+d,u+d+w,v+d+h],
        'east':[u+d+w,v+d,u+2*d+w,v+d+h],'south':[u+2*d+w,v+d,u+2*d+2*w,v+d+h],
        'down':[u+d,v,u+d+w,v+d],'up':[u+d+w,v,u+d+2*w,v+d]}
    faces={}
    for key,idx in s.core.FACES.items():
        a,b,A,B=uv[key];mapping=[[A,b],[a,b],[a,B],[A,B]]
        faces[key]={'vertices':list(map(str,idx)),'uv':{str(i):mapping[k] for k,i in enumerate(idx)},'texture':0}
    e=dict(name=name,type='mesh',uuid=s.uid(name),origin=[0,0,0],rotation=[0,0,0],vertices={str(i):p.tolist() for i,p in enumerate(pts)},faces=faces,visibility=True,export=True)
    m.elements.append(e);g['children'].append(e['uuid']);return e

def ring(m,name,outer,inner,z0,z1,g,style):
    # Eight closed convex frame segments; shared edges without painted fake panel seams.
    for i in range(8):
        j=(i+1)%8;poly=[outer[i],outer[j],inner[j],inner[i]]
        parts.prism(m,f'{name}_{i}',poly,[z0,z1],2,g,style)

def octpts(cx,cy,r):return [(cx+r/math.cos(math.pi/8)*math.cos(math.pi/8+i*math.pi/4),cy+r/math.cos(math.pi/8)*math.sin(math.pi/8+i*math.pi/4)) for i in range(8)]

def model():
    m=s.Model();m.atlas=Atlas();base=m.group('fixed_base');yaw=m.group('yaw',origin=(0,.75,0))
    for row in BREAD:bread(m,row,base if row[-1]=='base' else yaw)
    pitch=m.group('pitch',yaw,origin=(0,1.53125,0))
    # The original yoke remains the load path; broad shafts join both sides at its original pivot.
    for sign in [-1,1]:parts.octagon(m,'pivot_'+str(sign),(sign*.66,1.53125,0),.18,.20,'x',pitch,'joint','rim')
    outer=[(.58,2.12),(-.58,2.12),(-.64,2.06),(-.64,1.04),(-.58,.98),(.58,.98),(.64,1.04),(.64,2.06)]
    inner=[(x*.94,1.55+(y-1.55)*.94) for x,y in outer]
    ring(m,'shell',outer,inner,-.79,.47,pitch,'plain')
    parts.prism(m,'rear_cover',outer,[.43,.49],2,pitch,'body')
    def square_port(r,cut=.055):
        return [(r-cut,1.55+r),(-r+cut,1.55+r),(-r,1.55+r-cut),(-r,1.55-r+cut),(-r+cut,1.55-r),(r-cut,1.55-r),(r,1.55-r+cut),(r,1.55+r-cut)]
    aperture=square_port(.44)
    ring(m,'front_frame',outer,aperture,-.86,-.79,pitch,'plain')
    # One projected pixel panel across the whole front; no triangular seams from mesh segmentation.
    u,v,U,V=m.atlas.tile('front',21,19)
    for e in m.elements:
        if e['name'].startswith('front_frame'):
            for f in e['faces'].values():
                points=np.array([e['vertices'][k] for k in f['vertices']])/16
                if np.ptp(points[:,2])<1e-7:
                    f['uv']={k:[u+(e['vertices'][k][0]/16+.64)/1.28*(U-u),v+(2.12-e['vertices'][k][1]/16)/1.14*(V-v)] for k in f['vertices']}
    ring(m,'thick_port_surround',square_port(.525),aperture,-.915,-.85,pitch,'frame_light')
    ring(m,'dark_recess',aperture,square_port(.395),-.91,-.78,pitch,'frame_dark')
    parts.prism(m,'large_optical_window',square_port(.394),[-.785,-.773],2,pitch,'glass','glass')
    # Larger aperture cannot fit old sliding travel: short hinged doors stay in front of the yoke.
    left=m.group('shutter_left',pitch,origin=(-.535,1.55,-.935))
    right=m.group('shutter_right',pitch,origin=(.535,1.55,-.935))
    m.box('left_protective_door',(-.535,1.015,-.963),(0,2.085,-.915),left,'cover')
    m.box('right_protective_door',(0,1.015,-.963),(.535,2.085,-.915),right,'cover')
    for sign in [-1,1]:
        for y in [1.16,1.86]:
            m.box(f'door_hinge_{sign}_{y}',(sign*.535-.04,y,-.953),(sign*.535+.04,y+.10,-.82),pitch,'joint')
    m.box('tracking_camera_base',(-.19,2.10,-.49),(.19,2.17,-.16),pitch,'joint')
    m.box('tracking_camera',(-.19,2.15,-.51),(.19,2.35,-.15),pitch,'body')
    m.box('tracking_camera_lens',(-.12,2.19,-.519),(.12,2.31,-.507),pitch,'sensor')
    m.box('status_strip',(-.25,1.003,-.866),(.25,1.033,-.858),pitch,'status')
    m.box('rear_heat_exchanger',(-.45,1.13,.489),(.45,1.96,.53),pitch,'vent')
    for side in [-1,1]:
        m.box('service_panel_'+str(side),(side*.642-.009,1.72,-.35),(side*.642+.009,1.94,.32),pitch,'body')
    glow=m.group('emitter_glow',pitch,origin=(0,1.55,-.791))
    parts.prism(m,'emitter_highlight',square_port(.075,.025),[-.793,-.791],2,glow,'glow','glow')
    return m

def motion(d):
    def add(name,length,streams,loop='hold'):
        a=s.rig.clip(d,name,length,streams);a['loop']=loop;return a
    dark={'emitter_glow':{'scale':[(0,[.001]*3)]}}
    closed={'shutter_left':{'rotation':[(0,[0,0,0])]},'shutter_right':{'rotation':[(0,[0,0,0])]}}
    opened={'shutter_left':{'rotation':[(0,[0,105,0])]},'shutter_right':{'rotation':[(0,[0,-105,0])]}}
    add('scan',6,{'yaw':{'rotation':[(0,[0,-45,0]),(3,[0,45,0]),(6,[0,-45,0])]},'pitch':{'rotation':[(0,[5,0,0]),(3,[18,0,0]),(6,[5,0,0])]},**dark,**closed},'loop')
    add('deploy',.7,{'shutter_left':{'rotation':[(0,[0,0,0]),(.7,[0,105,0])]},'shutter_right':{'rotation':[(0,[0,0,0]),(.7,[0,-105,0])]},**dark})
    add('track_fire',3,{'yaw':{'rotation':[(0,[0,0,0]),(1.5,[0,15,0]),(3,[0,23,0])]},'pitch':{'rotation':[(0,[12,0,0]),(1.5,[23,0,0]),(3,[18,0,0])]},**opened,
        'emitter_glow':{'scale':[(0,[.001]*3),(.2,[1]*3),(2.7,[1]*3),(3,[.001]*3)]}})
    add('stow',1,{'shutter_left':{'rotation':[(0,[0,105,0]),(1,[0,0,0])]},'shutter_right':{'rotation':[(0,[0,-105,0]),(1,[0,0,0])]},**dark})
    return add('demonstration',8,{
      'yaw':{'rotation':[(0,[0,-35,0]),(1.5,[0,30,0]),(2.2,[0,12,0]),(3,[0,8,0]),(5,[0,-8,0]),(6,[0,-8,0]),(8,[0,-35,0])]},
      'pitch':{'rotation':[(0,[0,0,0]),(1.5,[9,0,0]),(2.2,[18,0,0]),(3,[23,0,0]),(5,[28,0,0]),(6,[12,0,0]),(8,[0,0,0])]},
      'shutter_left':{'rotation':[(0,[0,0,0]),(1.7,[0,0,0]),(2.2,[0,105,0]),(5.4,[0,105,0]),(6,[0,0,0]),(8,[0,0,0])]},
      'shutter_right':{'rotation':[(0,[0,0,0]),(1.7,[0,0,0]),(2.2,[0,-105,0]),(5.4,[0,-105,0]),(6,[0,0,0]),(8,[0,0,0])]},
      'emitter_glow':{'scale':[(0,[.001]*3),(2.5,[.001]*3),(2.7,[1]*3),(4.9,[1]*3),(5.1,[.001]*3),(8,[.001]*3)]}},'loop')

def save(m,d,name):
    for k in ['name','path','relative_path']:d['textures'][0][k]=name+'.png'
    m.atlas.image.save(OUT/(name+'.png'));(OUT/(name+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,indent=2),encoding='utf-8')

def export_obj(d):
    lines=['mtllib compact_laser.mtl','usemtl surface'];index=1
    # Parked model: inactive emitter, shutters closed.
    a=next(a for a in d['animations'] if a['name']=='stow')
    for e in s.scene(d,a,1):
        lines.append('o '+e['name'])
        for key,face in e.get('face_indices',s.core.FACES).items():
            points=[e['_points'][i].tolist() for i in face];uv=s.uvcoords(e,key)
            for p in points:lines.append('v '+' '.join(f'{v/16:.7f}' for v in p))
            for u,v in uv:lines.append(f'vt {u/512:.7f} {1-v/512:.7f}')
            for tri in triangles(points):lines.append('f '+' '.join(f'{index+i}/{index+i}' for i in tri))
            index+=len(face)
    (OUT/'compact_laser.obj').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    (OUT/'compact_laser.mtl').write_text('newmtl surface\nKd 1 1 1\nmap_Kd compact_laser.png\n',encoding='utf-8')

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+80),'#dfe6e8');out.paste(im,(0,80));d=ImageDraw.Draw(out)
    d.text((22,9),title,font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',25),fill='#283b42')
    d.text((22,46),sub,font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',16),fill='#536b70');return out

def main():
    OUT.mkdir(parents=True,exist_ok=True);m=model();d=copy.deepcopy(m.data('compact_laser'));demo=motion(d);save(m,d,'compact_laser');export_obj(d)
    (OUT/'animations.json').write_text(json.dumps({'format':'Blockbench generic 4.10 clips','animations':d['animations']},ensure_ascii=False,indent=2),encoding='utf-8')
    tex=m.atlas.image
    emissive=Image.new('RGBA',tex.size)
    for region in m.atlas.regions:
        if region['style'] in ('glow','status'):
            u,v,U,V=region['uv'];emissive.paste(tex.crop((u,v,U,V)),(u,v))
    emissive.save(OUT/'compact_laser_emissive.png')
    # Native model previews, not concept illustrations.
    caption(s.render(d,tex,[.9,.48,-1.25],(1100,880),demo,3.2),'小型激光近程防御系统 · 镜面返修','深色玻璃底 / 阶梯反光 / 小面积发光点 / 保留大开口').save(OUT/'preview.png')
    sheet=Image.new('RGB',(1440,1160),'#dfe6e8')
    for i,(v,title) in enumerate([([0,.001,-1],'正面 · 光学窗口'),([1,.001,0],'侧面 · 支撑与俯仰轴'),([0,.001,1],'背面 · 散热面板'),([.7,.7,-1],'斜上方 · 待机状态')]):
        a=demo if i<3 else next(a for a in d['animations'] if a['name']=='stow');t=3.2 if i<3 else 1
        sheet.paste(caption(s.render(d,tex,v,(720,500),a,t),title,'同一工程 / 原底座 2 × 2 格'),((i%2)*720,(i//2)*580))
    sheet.save(OUT/'multiview.png')
    if '--quick' in sys.argv:
        validate(d,tex);return
    # Fixed camera envelope for all animation frames. Preview beam is separate from the delivered model.
    preview=copy.deepcopy(d);pgroup=next(g for g in s.rig.groups(preview['outliner']) if g['name']=='pitch')
    beam=m.group('preview_beam_only',origin=(0,1.55,-.96))
    parts.octagon(m,'preview_laser_ray',(0,1.55,-2.46),.012,3,'z',beam,'glow','glow')
    preview['elements']+=copy.deepcopy(m.elements[len(d['elements']):]);pgroup['children'].append(beam)
    # Re-embed updated atlas only in the demonstration project.
    dd=m.data('unused');preview['textures']=dd['textures'];pd=next(a for a in preview['animations'] if a['name']=='demonstration')
    a=s.rig.clip(preview,'beam_channel',8,{'preview_beam_only':{'scale':[(0,[.001]*3),(2.6,[.001]*3),(2.7,[1]*3),(4.9,[1]*3),(5,[.001]*3),(8,[.001]*3)]}})
    pd['animators'].update(a['animators']);preview['animations'].remove(a);save(m,preview,'compact_laser_demo')
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,8,33) for e in s.scene(preview,pd,float(t))])
    frames=[]
    for i in range(96):
        t=i/12;im=s.render(preview,m.atlas.image,[1,.46,-1.5],(820,620),pd,t,bounds=bounds)
        state='搜索' if t<1.7 else '开启防护盖' if t<2.6 else '稳定跟踪 / 发射演示' if t<5.1 else '停止发射 / 收纳'
        frames.append(caption(im,'小型激光防御 · 动作演示',state+' · 光束仅为演示图元'))
    frames[0].save(OUT/'animation.gif',save_all=True,append_images=frames[1:],duration=83,loop=0,optimize=False)
    frames[38].save(OUT/'animation_keyframe.png')
    validate(d,m.atlas.image)
    print('ASSETS',OUT,flush=True)

def validate(d,texture):
    ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
    leaves=[c for g in s.rig.groups(d['outliner']) for c in g['children'] if isinstance(c,str)];assert sorted(ids)==sorted(leaves)
    assert np.array_equal(np.array(texture)[:256,:256],np.array(Image.open(SOURCE).convert('RGBA')))
    fixed={e['name']:e['_points'] for e in s.scene(d) if e['name'].startswith('bread_base')}
    for a in d['animations']:
        for t in np.linspace(0,a['length'],41):
            for e in s.scene(d,a,t):
                assert np.isfinite(e['_points']).all()
                if e['name'] in fixed:assert np.allclose(e['_points'],fixed[e['name']])
        if a['loop']=='loop':
            first=s.scene(d,a,0);last=s.scene(d,a,a['length']);assert all(np.allclose(x['_points'],y['_points']) for x,y in zip(first,last))
    for e in d['elements']:
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else np.array(f['uv']).reshape(2,2));assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<=512
    report={'elements':len(ids),'retained_original_parts':6,'clips':[a['name'] for a in d['animations']],
      'sampled_poses':205,'fixed_base_stationary':True,'loop_endpoints_match':True,'original_texture_region_identical':True,
      'source_texture_sha256':hashlib.sha256(SOURCE.read_bytes()).hexdigest(),'GUI_and_game':'NOT_RUN','preview_beam_in_main_asset':False}
    (OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print(report,flush=True)
if __name__=='__main__':main()

