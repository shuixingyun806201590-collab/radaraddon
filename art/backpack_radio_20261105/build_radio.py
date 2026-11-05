"""Original Torn.Fu.d2-inspired wearable game prop. 1 block = 16 model units."""
from pathlib import Path
import sys, json, uuid, copy, math
from collections import Counter
import numpy as np
from PIL import Image, ImageDraw, ImageFont
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'art/phalanx_20261104'))
sys.path.insert(0,str(ROOT/'tools/ai'))
import build as s
import structure_parts as parts
from polygon_triangles import triangles
OUT=ROOT/'docs/ai/assets/backpack_radio_20261105'
COLORS={
 'case':('#657064','#8b9581','#424e45'),
 'rim':('#718071','#a1aa91','#47564c'),
 'panel':('#343e36','#626b54','#202b27'),
 'knob':('#303632','#596058','#192521'),
 'leather':('#695540','#947958','#423b31'),
 'pad':('#77795b','#939477','#555c49'),
 'metal':('#8b8d75','#bbbaa0','#535f54'),
 'rubber':('#293332','#47504b','#192321'),
 'cloth':('#667575','#81908a','#4d5e5c'),
 'trousers':('#485957','#63736b','#334745'),
 'skin':('#b99e7f','#c9b08d','#96856d'),
 'boots':('#35403c','#4a5147','#25332f'),
}
def paint(style,w,h,p):
    key='panel' if style in ('meter','dial','label') else style
    base,light,dark=COLORS[key];im=Image.new('RGBA',(w,h),base);d=ImageDraw.Draw(im)
    if min(w,h)>2:
        d.line((0,0,w-1,0),fill=light);d.line((0,1,0,h-1),fill=light)
        d.line((0,h-1,w-1,h-1),fill=dark);d.line((w-1,1,w-1,h-1),fill=dark)
    if style=='case' and min(w,h)>5:
        for x,y in [(2,3),(w-5,h-3),(w-3,2)]:d.line((x,y,x+1,y),fill=light)
    if style=='leather' and w>=4 and h>=5:
        d.line((1,1,1,h-2),fill=light)
    if style in ('meter','dial'):
        d.ellipse((1,1,w-2,h-2),fill='#cbc8a2',outline='#8c937b')
        for f in [.2,.5,.8]:
            x=round(f*(w-1));d.line((x,2,x,3),fill='#4d5b4b')
        d.line((w//2,h-3,w//2-1,max(2,h//3)),fill='#303c32',width=1)
        if style=='dial':d.line((1,h//2,w-2,h//2),fill='#7b866d')
    if style=='label':
        d.rectangle((0,0,w-1,h-1),fill='#a9ad8c')
        for x in range(2,w-2,2):d.point((x,h//2),fill='#3d4b3c')
    return im

class DenseAtlas(s.Atlas):
    def tile(self,style,w,h):
        if style in ('meter','dial'):return super().tile(style,max(12,w*8),max(12,h*8))
        return super().tile(style,w*4,h*4)

def segment(m,name,a,b,width,depth,g,style='rubber'):
    a,b=np.array(a,float),np.array(b,float);v=b-a;v/=np.linalg.norm(v)
    u=np.array([1.,0,0])
    if abs(v@u)>.9:u=np.array([0.,0,1.])
    u-=v*(v@u);u/=np.linalg.norm(u);n=np.cross(v,u)
    verts=[p+u*x*width/2+n*y*depth/2 for p in (a,b) for x,y in [(-1,-1),(1,-1),(1,1),(-1,1)]]
    return parts.mesh(m,name,verts,[[3,2,1,0],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]],g,style)

def strap(m,name,x,g):
    # Shoulder loop is one closed swept strip; shared stations prevent cracks.
    outer=math.copysign(.29,x)
    path=np.array([[x,1.37,.205],[outer,1.46,.17],[outer,1.52,.07],[outer,1.52,-.08],
                   [outer,1.46,-.15],[x,1.34,-.15],[x,1.12,-.15],[x,.85,-.15],[x,.735,-.07],
                   [x,.735,.08],[x,.84,.19],[x,.96,.205]])
    verts=[]
    for i,p in enumerate(path):
        t=path[min(i+1,len(path)-1)]-path[max(0,i-1)];t/=np.linalg.norm(t)
        n=np.cross(t,[1,0,0]);n/=np.linalg.norm(n)
        for xoff,zoff in [(-.031,-.009),(.031,-.009),(.031,.009),(-.031,.009)]:verts.append(p+[xoff,0,0]+n*zoff)
    faces=[[3,2,1,0]]
    centers=[path[0]]
    for i in range(len(path)-1):
        for k in range(4):
            faces.append([4*i+k,4*i+(k+1)%4,4*(i+1)+(k+1)%4,4*(i+1)+k]);centers.append((path[i]+path[i+1])/2)
    faces.append([4*(len(path)-1)+k for k in range(4)]);centers.append(path[-1])
    e=parts.mesh(m,name,verts,faces,g,'leather')
    # Concave sweep: correct against the local section, not global object centre.
    for f,c in zip(e['faces'].values(),centers):
        p=np.array([e['vertices'][k] for k in f['vertices']]);n=np.cross(p[1]-p[0],p[2]-p[0])
        if n@(p.mean(0)-c*16)<0:f['vertices'].reverse()
    return path

def model():
    s.SIZE=256;s.paint=paint;s.uid=lambda n:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:backpack-radio:'+n))
    m=s.Model();m.atlas=DenseAtlas();root=m.group('backpack_radio',origin=(0,.75,0))
    shell=m.group('radio_case',root);controls=m.group('controls',shell);harness=m.group('back_harness',root)
    antenna=m.group('antenna',shell,origin=(.19,1.45,.31));phone=m.group('handset',shell)
    def box(n,a,b,g=shell,st='case',faces=None):return m.box(n,a,b,g,st,faces=faces)
    box('closed_receiver',(-.248,.965,.20),(.248,1.437,.46))
    box('rear_wall',(-.26,.85,.18),(.26,1.45,.215))
    for side in (-1,1):
        x=side*.25
        box(f'side_wall_{side}',(x-.01,.85,.205),(x+.01,1.45,.475))
        box(f'panel_rim_{side}',(x-.012,.96,.46),(x+.012,1.44,.484),st='rim')
        box(f'pad_{side}',(side*.145-.045,.91,.13),(side*.145+.045,1.35,.185),harness,'pad')
        path=strap(m,f'shoulder_strap_{side}',side*.165,harness)
        for j,y in enumerate([.96,1.37]):
            box(f'anchor_{side}_{j}',(side*.165-.043,y-.026,.18),(side*.165+.043,y+.026,.218),harness,'metal')
        box(f'buckle_base_{side}',(side*.165-.037,1.07,-.174),(side*.165+.037,1.135,-.156),harness,'metal')
        box(f'buckle_strap_{side}',(side*.165-.023,1.076,-.18),(side*.165+.023,1.128,-.17),harness,'leather')
    box('top_lid',(-.26,1.428,.19),(.26,1.45,.475),st='rim')
    box('bottom_shelf',(-.26,.85,.19),(.26,.87,.485),st='rim')
    box('control_panel',(-.237,.967,.46),(.237,1.425,.474),controls,'panel')
    box('recess_floor',(-.245,.965,.213),(.245,.98,.475),st='panel')
    for x in [-.216,.216]:
        for y in [.99,1.403]:parts.octagon(m,f'fastener_{x}_{y}',(x,y,.483),.011,.012,'z',controls,'metal')
    for x in [-.153,.153]:
        box(f'meter_frame_{x}',(x-.044,1.322,.473),(x+.044,1.407,.485),controls,'metal')
        box(f'meter_face_{x}',(x-.037,1.329,.484),(x+.037,1.40,.489),controls,'panel',{'south':'meter'})
        parts.octagon(m,f'tuning_dial_{x}',(x*.83,1.261,.487),.047,.025,'z',controls,'metal','dial')
        parts.octagon(m,f'tuning_knob_{x}',(x*.83,1.18,.49),.029,.035,'z',controls,'knob')
    parts.octagon(m,'upper_socket',(0,1.36,.485),.023,.018,'z',controls,'metal','knob')
    box('nameplate',(-.047,1.08,.475),(.047,1.105,.482),controls,'panel',{'south':'label'})
    parts.octagon(m,'lower_selector',(-.135,1.06,.493),.029,.035,'z',controls,'knob')
    box('selector_mark',(-.15,1.058,.511),(-.126,1.063,.514),controls,'metal')
    parts.octagon(m,'cable_socket',(.155,1.07,.493),.034,.035,'z',controls,'metal','rubber')
    box('terminal_strip',(-.18,.99,.475),(.08,1.027,.483),controls,'panel',{'south':'label'})
    # Handle legs visibly enter the cover; the middle is a true opening.
    for x in [-.075,.075]:box(f'handle_foot_{x}',(x-.012,1.44,.28),(x+.012,1.50,.31),st='metal')
    box('carry_handle',(-.087,1.485,.28),(.087,1.509,.31),st='leather')
    for y in [1.0,1.32]:
        box(f'case_latch_base_{y}',(-.272,y-.032,.31),(-.258,y+.032,.37),st='metal')
        box(f'case_latch_{y}',(-.282,y-.02,.325),(-.271,y+.023,.354),st='knob')
    parts.octagon(m,'antenna_foot',(.19,1.458,.31),.035,.035,'y',antenna,'metal')
    parts.octagon(m,'antenna_insulator',(.19,1.505,.31),.022,.07,'y',antenna,'knob')
    segment(m,'whip_lower',(.19,1.53,.31),(.215,1.91,.32),.012,.012,antenna,'metal')
    segment(m,'whip_upper',(.215,1.91,.32),(.235,2.20,.33),.007,.007,antenna,'metal')
    box('handset_bracket',(.255,1.05,.27),(.287,1.30,.35),phone,'metal')
    box('handset_grip',(.282,1.08,.283),(.322,1.275,.337),phone,'rubber')
    for y in [1.075,1.27]:box(f'handset_cap_{y}',(.274,y-.034,.27),(.337,y+.034,.35),phone,'knob')
    box('handset_retaining_band',(.272,1.157,.265),(.342,1.19,.356),phone,'leather')
    cable=[(.155,1.07,.51),(.17,1.035,.54),(.25,.925,.53),(.32,.94,.45),(.346,1.015,.35),(.31,1.045,.31)]
    for i,(a,b) in enumerate(zip(cable,cable[1:])):segment(m,f'handset_cable_{i}',a,b,.012,.012,phone)
    return m

def mannequin(m):
    g=m.group('preview_player_DO_NOT_EQUIP')
    for n,a,b,st in [
        ('torso',(-.25,.75,-.125),(.25,1.5,.125),'cloth'),
        ('head',(-.25,1.5,-.25),(.25,2,.25),'skin'),
        ('left_arm',(-.5,.75,-.125),(-.25,1.5,.125),'cloth'),
        ('right_arm',(.25,.75,-.125),(.5,1.5,.125),'cloth'),
        ('left_leg',(-.25,.125,-.125),(-.006,.75,.125),'trousers'),
        ('right_leg',(.006,.125,-.125),(.25,.75,.125),'trousers'),
        ('left_boot',(-.25,0,-.15),(-.006,.125,.125),'boots'),
        ('right_boot',(.006,0,-.15),(.25,.125,.125),'boots')]:m.box(n,a,b,g,st)

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+92),'#e0e6e8');out.paste(im,(0,92));d=ImageDraw.Draw(out)
    d.text((24,14),title,font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',26),fill='#283a3a')
    d.text((24,54),sub,font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',17),fill='#516463');return out

def save(m,name):
    data=m.data(name)
    for k in ['name','path','relative_path']:data['textures'][0][k]=name+'.png'
    (OUT/(name+'.bbmodel')).write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf8')
    m.atlas.image.save(OUT/(name+'.png'));return data

def validate(d,tex):
    scene=s.scene(d);facecount=0;tri_count=0
    ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
    leaves=[c for g in s.rig.groups(d['outliner']) for c in g['children'] if isinstance(c,str)]
    assert sorted(ids)==sorted(leaves)
    for e in d['elements']:
        if e['type']=='mesh':
            edges=Counter(tuple(sorted((a,b))) for f in e['faces'].values() for a,b in zip(f['vertices'],f['vertices'][1:]+f['vertices'][:1]))
            assert set(edges.values())=={2},e['name']
        for f in e['faces'].values():
            uv=np.array(list(f['uv'].values()) if isinstance(f['uv'],dict) else np.array(f['uv']).reshape(2,2))
            assert np.isfinite(uv).all() and uv.min()>=0 and uv.max()<tex.width
            lo=np.floor(uv.min(0)).astype(int);hi=np.ceil(uv.max(0)).astype(int)
            assert np.array(tex)[lo[1]:hi[1],lo[0]:hi[0],3].min()==255,e['name']
            facecount+=1
    for e in scene:
        for f in e.get('face_indices',s.core.FACES).values():
            tri_count+=len(triangles([e['_points'][i].tolist() for i in f]))
    return {'elements':len(ids),'faces':facecount,'export_triangles':tri_count,'closed_mesh_edges':True,'opaque_uv':True,'unique_hierarchy':True,'GUI_and_game':'NOT_RUN','density_px_per_block':64,'instrument_face_minimum_pixels':12}

def export_obj(d):
    # Triangulate all exported polygons: valid for Forge's three/four-corner loader.
    lines=['mtllib backpack_radio.mtl','usemtl radio'];idx=1
    for e in s.scene(d):
        lines.append('o '+e['name'])
        for key,face in e.get('face_indices',s.core.FACES).items():
            uv=s.uvcoords(e,key)
            points=[e['_points'][i].tolist() for i in face]
            for p in points:lines.append('v '+' '.join(f'{v/16:.7f}' for v in p))
            for u,v in uv:lines.append(f'vt {u/256:.7f} {1-v/256:.7f}')
            for tri in triangles(points):lines.append('f '+' '.join(f'{idx+i}/{idx+i}' for i in tri))
            idx+=len(face)
    (OUT/'backpack_radio.obj').write_text('\n'.join(lines)+'\n',encoding='utf8')
    (OUT/'backpack_radio.mtl').write_text('newmtl radio\nKd 1 1 1\nd 1\nmap_Kd backpack_radio.png\n',encoding='utf8')

def main():
    OUT.mkdir(parents=True,exist_ok=True);m=model();d=copy.deepcopy(save(m,'backpack_radio'));report=validate(d,m.atlas.image);export_obj(d)
    # Detail crop omits whip sections only; the deliverable retains them.
    close=copy.deepcopy(d);remove={e['uuid'] for e in close['elements'] if e['name'].startswith('whip_')}
    close['elements']=[e for e in close['elements'] if e['uuid'] not in remove]
    for g in s.rig.groups(close['outliner']):g['children']=[c for c in g['children'] if not isinstance(c,str) or c not in remove]
    caption(s.render(close,m.atlas.image,[.6,.23,1],(1100,850)), '背负式野战电台 · 机箱细节','Torn.Fu.d2 外观参考 / 原创像素贴图 / 天线局部截短展示').save(OUT/'preview.png')
    mannequin(m);worn=save(m,'backpack_radio_worn_preview')
    sheet=Image.new('RGB',(1440,1000),'#e0e6e8')
    for i,(view,title) in enumerate([([.8,.22,1],'背面'),([-.7,.16,-1],'正面')]):
        p=caption(s.render(worn,m.atlas.image,view,(720,908)),title,'标准玩家尺寸参照 · 背带及腰背接触');sheet.paste(p,(720*i,0))
    sheet.save(OUT/'worn.png')
    sheet=Image.new('RGB',(1440,1092),'#e0e6e8')
    for i,(view,title) in enumerate([([0,.001,1],'面板'),([1,.001,0],'侧面'),([0,.001,-1],'背负面'),([.7,.3,1],'整体')]):
        p=caption(s.render(d,m.atlas.image,view,(720,454)),title,'相同资产 / 同一尺寸');sheet.paste(p,((i%2)*720,(i//2)*546))
    sheet.save(OUT/'multiview.png');(OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf8');print(report)

if __name__=='__main__':main()
