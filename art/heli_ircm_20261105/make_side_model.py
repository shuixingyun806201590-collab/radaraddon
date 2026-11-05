"""Wingtip tank-shaped countermeasure pod: exterior-inspired original game art."""
import base64,copy,json,math
import numpy as np
from PIL import Image,ImageDraw
import make_model as art
from export_glb import export_glb

NAME='heli_ircm_lateral';CENTER=(-.34,.20,0);PAIR_X=1.80
PAINT=['#38443e','#52625b','#78877b','#9ca99a']
OPTIC=['#202a30','#354a4d','#546e6c','#91a8a0']

def paint(style,w,h,p):
    if not style.startswith('ru_'):return art.paint(style,w,h,p)
    ramp=OPTIC if style=='ru_window' else PAINT
    base=1 if style in ('ru_window','ru_cap') else 2
    im=Image.new('RGBA',(w,h),ramp[base]);d=ImageDraw.Draw(im)
    if style=='ru_window' and w>2 and h>2:
        d.rectangle((1,1,w-2,h-2),fill=OPTIC[2]);d.line((1,1,w//2,1),fill=OPTIC[3])
        d.line((w//2,h-2,w-2,h-2),fill=OPTIC[0])
    elif style=='ru_panel' and w>8 and h>4:
        d.line((1,1,w-2,1),fill=PAINT[1]);d.line((1,h-1,w-2,h-1),fill=PAINT[3])
        for x in [2,w-3]:d.point((x,2),fill=PAINT[0])
        for x in range(w//2-2,w//2+3,2):d.line((x,h//2,x,h-2),fill=PAINT[0])
    elif style=='ru_access' and w>6 and h>5:
        d.line((1,1,w-2,1),fill=PAINT[1]);d.line((1,1,1,h-2),fill=PAINT[1]);d.point((w-3,h//2),fill=PAINT[0])
        d.line((1,h-1,w-2,h-1),fill=PAINT[3])
    return im

class Atlas(art.ArtAtlas):
    def tile(self,style,w,h):
        if style in ('ru_window','ru_panel','ru_access'):w*=2;h*=2
        return super().tile(style,w,h)

def section(rx,ry):
    return [(rx*math.cos(math.pi/8+k*math.pi/4)/math.cos(math.pi/8),.20+ry*math.sin(math.pi/8+k*math.pi/4)/math.cos(math.pi/8)) for k in range(8)]

def shell(m,parent):
    levels=[(-1.30,.075,.07),(-1.22,.17,.15),(-.98,.29,.25),(-.78,.32,.28),(.68,.32,.28),(.98,.27,.23),(1.20,.15,.13),(1.28,.075,.065)]
    vs=[[x,y,z] for z,rx,ry in levels for x,y in section(rx,ry)]
    fs=[list(reversed(range(8))),list(range(56,64))]
    fs += [[j*8+k,j*8+(k+1)%8,(j+1)*8+(k+1)%8,(j+1)*8+k] for j in range(7) for k in range(8)]
    e=art.parts.mesh(m,'wingtip_pod_shell',vs,fs,parent,'ru_shell','ru_cap')
    # Dark end covers, restrained center access panels; no random camouflage spots.
    for label,f in e['faces'].items():
        idx=int(label);j=(idx-2)//8
        if idx<2 or j in [0,1,5,6]:style='ru_cap'
        elif j==3 and (idx-2)%8==1:style='ru_access'
        else:continue
        ps=np.array([e['vertices'][k] for k in f['vertices']]);axis=1 if np.ptp(ps[:,1])>.1 else 0
        if np.ptp(ps[:,2])<1e-5:axis=1;uaxis=0
        else:uaxis=2
        u,v,U,V=m.atlas.tile(style,np.ptp(ps[:,uaxis]),np.ptp(ps[:,axis]))
        if np.ptp(ps[:,axis])<1e-5:continue
        f['uv']={k:[u+(p[uaxis]-ps[:,uaxis].min())/max(np.ptp(ps[:,uaxis]),1e-6)*(U-u),v+(ps[:,axis].max()-p[axis])/np.ptp(ps[:,axis])*(V-v)] for k,p in zip(f['vertices'],ps)}

def side_box(m,name,s,a,b,y0,y1,z0,z1,parent,style):
    lo,hi=sorted([s*a,s*b]);return m.box(name,(lo,y0,z0),(hi,y1,z1),parent,style)

def pod(m,parent,side):
    g=m.group('wingtip_fixed',parent);shell(m,g)
    # Outboard panel follows the broad side of the octagonal body.
    side_box(m,'outboard_panel',side,.317,.336,.10,.30,-.71,.64,g,'ru_panel')
    for i,z in enumerate([-.48,.40]):
        side_box(m,f'optic_frame_{i}',side,.336,.35,.126,.274,z-.13,z+.13,g,'rubber')
        side_box(m,f'optic_window_{i}',side,.35,.354,.146,.254,z-.108,z+.108,g,'ru_window')
    # Fixed end windows and shallow inset bezels, not a new external ball turret.
    for end,z in [('front',-1.305),('rear',1.285)]:
        art.parts.octagon(m,end+'_bezel',(0,.20,z),.061,.014,'z',g,'rubber','rubber')
        art.parts.octagon(m,end+'_window',(0,.20,z+(-.009 if end=='front' else .009)),.045,.008,'z',g,'rubber','ru_window')
    # Inboard wingtip interface. A short bracket contacts the body and wing.
    side_box(m,'inboard_shoe',-side,.305,.44,.14,.38,-.30,.30,g,'ru_access')
    side_box(m,'inboard_joint',-side,.44,.51,.185,.335,-.24,.24,g,'steel')
    return g

def wing(m,parent,side):
    # Short plain wing stub: location/attachment study, not a full helicopter model.
    x0,x1=-side*.51,-side*1.34
    vs=[[x0,.185,-.24],[x0,.335,-.24],[x0,.335,.24],[x0,.185,.24],
        [x1,.20,-.56],[x1,.40,-.56],[x1,.40,.56],[x1,.20,.56]]
    art.parts.mesh(m,'example_wing',vs,[[0,3,2,1],[4,5,6,7],[0,1,5,4],[1,2,6,5],[2,3,7,6],[3,0,4,7]],parent,'steel','steel')

def shift_new(m,start,g,dx,prefix):
    # Bake a positive translation into geometry/pivots; never use negative scale.
    for e in m.elements[start:]:
        old=e['uuid'];e['uuid']=art.ident(prefix+e['name']);e['name']=prefix+e['name']
        for k in ['from','to','origin']:
            if k in e:e[k][0]+=dx*16
        for v in e.get('vertices',{}).values():v[0]+=dx*16
        for node in art.rig.groups([g]):node['children']=[e['uuid'] if c==old else c for c in node['children']]
    for node in art.rig.groups([g]):
        node['origin'][0]+=dx*16
        m.named.pop(node['name'],None);node['name']=prefix+node['name'];node['uuid']=art.ident(node['name']);m.named[node['name']]=node

def geometry(kind='left'):
    art.shared.paint=paint;m=art.shared.Model();m.atlas=Atlas();root=m.group('wingtip_assembly')
    if kind=='pair':
        for side,prefix in [(-1,'left_'),(1,'right_')]:
            start=len(m.elements);assembly=m.group('mount',root);pod(m,assembly,side);wing(m,assembly,side)
            shift_new(m,start,assembly,side*PAIR_X,prefix)
        m.box('example_center_mount',(-.46,.20,-.62),(.46,.40,.62),root,'steel')
    else:
        side=1 if kind=='right' else -1;pod(m,root,side)
        if kind=='mounted':wing(m,root,side)
    name=NAME+({'left':'','right':'_right','mounted':'_mounted','pair':'_pair'}[kind])
    d=m.data(name)
    d['credit']='Original game-art wingtip countermeasure pod. Mi-28 wingtip exterior reference only; requested lateral infrared coverage is a fictional game design intent.'
    return m,d

def main():
    art.setup();models=[geometry(k) for k in ['left','mounted','right','pair']]
    # All start with the left pod; pair duplicates only existing islands and adds fixture tiles.
    # Right uses identical symmetric UV dimensions, checked after generation.
    atlas=models[-1][0].atlas;tex=atlas.image;png=NAME+'.png';tex.save(art.OUT/png)
    src='data:image/png;base64,'+base64.b64encode((art.OUT/png).read_bytes()).decode()
    for m,d in models:
        for region in m.atlas.regions:
            assert tuple(region['uv'])==tuple(atlas.cache[(region['style'],region['uv'][2]-region['uv'][0],region['uv'][3]-region['uv'][1])]),'atlas order differs'
        d['textures'][0].update(name=png,path=png,relative_path=png,source=src)
        (art.OUT/(d['name']+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,indent=2));export_glb(d,art.OUT/(d['name']+'.glb'),tex)
    (art.OUT/'lateral_atlas_regions.json').write_text(json.dumps(atlas.regions,indent=2))
    d,dm,dr,dp=[x[1] for x in models]
    art.caption(art.shared.render(d,tex,[-1,.30,-1.4],(1450,900)),'俄式翼尖长舱','副油箱式长椭圆轮廓 · 固定侧向光学窗 · 朝机身外侧').save(art.OUT/'lateral_preview_flat.png')
    art.caption(art.shared.render(dm,tex,[-1,.36,-1.4],(1450,900)),'翼尖安装示意','短连接座直接接入翼尖；机翼仅为安装位置示意').save(art.OUT/'lateral_mounted.png')
    art.caption(art.shared.render(dp,tex,[-.75,.8,-1.6],(1800,1000)),'左右成对挂载','两侧光学窗均向外；同尺寸模型，无负缩放').save(art.OUT/'wing_pair.png')
    bounds=np.array([[x,y,z] for x in [-.56,.56] for y in [-.13,.55] for z in [-1.36,1.36]])*16
    sheet=Image.new('RGB',(1800,1396),'#dce3e6')
    for i,(v,title) in enumerate([([-1,.25,-1.3],'前侧'),([-1,0,0],'外侧'),([1,0,0],'内侧接口'),([0,1,.01],'顶部')]):
        sheet.paste(art.caption(art.shared.render(d,tex,v,(900,600),bounds=bounds),title,'同一份 BB 几何与像素贴图'),((i%2)*900,(i//2)*698))
    sheet.save(art.OUT/'lateral_multiview.png')
    art.caption(tex.resize((1024,1024),Image.Resampling.NEAREST),'翼尖款像素图集 / 256 × 256','灰绿涂漆金属 · 暗色端盖 · 深色光学窗').save(art.OUT/'lateral_texture_sheet.png')
    manifest=json.loads((art.OUT/'manifest.json').read_text())
    manifest.update(concept='rectangular upper housing with original ball head; long paired wingtip pods',revision='R4: user clarified only the upper housing should be squared; original ball head restored',
      variants=[dict(id='heli_ircm',label='方舱球头型',texture='heli_ircm.png',animation='head_sweep',
        intended_coverage=dict(kind='lower_hemisphere',azimuth_degrees=[0,360],elevation_degrees=[-90,0],center=list(art.HEAD))),
        dict(id=NAME,label='翼尖长舱型',texture=png,animation=None,
        intended_coverage=dict(kind='outboard_lateral_sector',azimuth_degrees=[180,360],elevation_degrees=[-40,40],center=list(CENTER)))],
      coverage_note='Game-art intent only: each wingtip pod faces outboard over a 180 degree lateral sector, elevation +/-40 degrees. Paired sectors illustrate a lateral belt; no actual jamming range/logic or airframe occlusion implemented.',
      lateral_reference='Mi-28 wingtip countermeasure container silhouette; original optical panels for user-requested game role, not a claim about the real flare/sensor pod being a DIRCM emitter.',
      lateral_model_pivot=list(CENTER),lateral_demo='Fixed exterior. Video is a camera orbit, not mechanical rotation.',
      lateral_right_model=NAME+'_right',lateral_pair_model=NAME+'_pair',lateral_pair_centers_x=[-PAIR_X,PAIR_X],
      references=['https://www.elbitsystems.com/air-space/airborne-self-protection/dircm-systems/mini-music',
        'https://theaviationist.com/2020/07/08/lets-talk-about-the-vitebsk-l370-the-russian-new-generation-directional-ir-countermeasure-dircm-system/',
        'https://theaviationist.com/wp-content/uploads/2020/07/Vitebks_PresidentS_3.jpg',
        'https://ppt-online.org/665147'])
    (art.OUT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
    print('Wrote 4 wingtip BB/GLB variants: left, mounted, right, paired; fixed exterior, no fake turning')

if __name__=='__main__':main()
