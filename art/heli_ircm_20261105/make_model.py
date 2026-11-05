"""Original compact helicopter DIRCM-style game art; 16 BB units per block."""
from pathlib import Path
import base64, copy, io, json, math, sys, uuid
import numpy as np
from PIL import Image, ImageDraw, ImageFont
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
import build as shared
import structure_parts as parts
import rig_support as rig
OUT=ROOT/'docs/ai/assets/heli_ircm_20261105';SIZE=256
HEAD=(0,-.065,-.52);YAW=(0,.19,-.52)
OLIVE=['#343e30','#4b5842','#67745a','#89947a']
STEEL=['#20292d','#354247','#55646a','#849295']
GLASS=['#241c27','#4a3044','#795266','#b6949c']
BASELINE='0ed15eb659c14dcc7d244876af31e40fe4d3685a'

def ident(s):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:heli-ircm-art:'+s))

def paint(style,w,h,_):
    ramp=GLASS if style=='glass' else STEEL if style in ('steel','rubber','head','vent','hanger') else OLIVE
    im=Image.new('RGBA',(w,h),ramp[1] if style=='rubber' else ramp[2]);d=ImageDraw.Draw(im)
    if style=='glass':
        d.rectangle((0,0,w-1,h-1),fill=GLASS[1])
        d.rectangle((1,1,max(1,w-2),max(1,h-2)),fill=GLASS[2])
        if w>3 and h>3:
            d.line((1,1,w//2,1),fill=GLASS[3]);d.point((1,2),fill=GLASS[3])
            d.line((w//2,h-2,w-2,h-2),fill=GLASS[0])
    elif style in ('service','top_panel') and w>=8 and h>=4:
        d.line((2,1,w-3,1),fill=OLIVE[1]);d.line((2,h-1,w-3,h-1),fill=OLIVE[3])
        d.line((2,1,2,h-2),fill=OLIVE[1]);d.line((w-3,1,w-3,h-2),fill=OLIVE[1])
        if w>13:
            d.rectangle((w-6,h//2,w-5,h//2),fill=STEEL[0])
            d.point((3,h-2),fill=OLIVE[0])
    elif style=='side_vent' and w>=8 and h>=4:
        # Slots occupy the rear quarter of this face, not every shell facet.
        for x in range(w-7,w-2,2):
            d.line((x,1,x,h-2),fill=OLIVE[0]);d.point((x+1,h-2),fill=OLIVE[3])
        d.line((2,h-1,w-9,h-1),fill=OLIVE[1])
    elif style in ('steel','hanger'):
        if h>2:d.line((0,0,w-1,0),fill=STEEL[3]);d.line((0,h-1,w-1,h-1),fill=STEEL[1])
    elif style=='vent':
        d.rectangle((0,0,w-1,h-1),fill=STEEL[0])
        for x in range(1,w,2):d.line((x,0,x,h-1),fill=STEEL[2])
    elif style=='rubber':d.rectangle((0,0,w-1,h-1),fill=STEEL[0])
    elif style=='head':
        # Broad flat planes remain quiet; shape shading comes from geometry.
        if h>3:d.line((0,h-1,w-1,h-1),fill=STEEL[1])
    return im

def setup():shared.SIZE=SIZE;shared.paint=paint;shared.uid=ident

class ArtAtlas(shared.Atlas):
    def tile(self,style,w,h):
        # The shallow side panel and tiny optical windows need room for a seam
        # and glass highlight; avoid a one-pixel border consuming half the face.
        density=2 if style in ('service','side_vent','top_panel','glass') else 1
        return super().tile(style,w*density,h*density)

def chamfer(hx,hy,cy):
    c=min(hx,hy)*.29
    return [(-hx+c,cy-hy),(hx-c,cy-hy),(hx,cy-hy+c),(hx,cy+hy-c),
            (hx-c,cy+hy),(-hx+c,cy+hy),(-hx,cy+hy-c),(-hx,cy-hy+c)]

def shell(m,parent):
    levels=[(-.96,.12,.10),(-.75,.25,.18),(.56,.25,.18),(.88,.17,.13),(.96,.11,.09)]
    verts=[[x,y,z] for z,hx,hy in levels for x,y in chamfer(hx,hy,.36)]
    polys=[list(reversed(range(8))),list(range(32,40))]
    polys += [[j*8+k,j*8+(k+1)%8,(j+1)*8+(k+1)%8,(j+1)*8+k] for j in range(4) for k in range(8)]
    e=parts.mesh(m,'pod_shell',verts,polys,parent,'shell')
    # Paint the long side faces using Z/Y rather than arbitrary polygon UV axes.
    for k,style in [(2,'side_vent'),(6,'service'),(4,'top_panel')]:
        f=e['faces'][str(2+8+k)];ps=np.array([e['vertices'][key] for key in f['vertices']])/16
        axis=0 if k==4 else 1
        u0,v0,u1,v1=m.atlas.tile(style,np.ptp(ps[:,2])*16,np.ptp(ps[:,axis])*16)
        us=(ps[:,2]-ps[:,2].min())/np.ptp(ps[:,2]);vs=(ps[:,axis].max()-ps[:,axis])/np.ptp(ps[:,axis])
        if k==6:us=1-us
        f['uv']={key:[u0+u*(u1-u0),v0+v*(v1-v0)] for key,u,v in zip(f['vertices'],us,vs)}
    return e

def ring(cx,cy,r):return [(cx+r*math.cos(math.pi/8+k*math.pi/4),cy+r*math.sin(math.pi/8+k*math.pi/4)) for k in range(8)]

def mounts(m,parent):
    for i,z in enumerate([-.28,.28],1):
        g=m.group(f'mount_eye_{i}',parent,(0,.61,z))
        m.box(f'eye_{i}_foot',(-.11,.532,z-.105),(.11,.585,z+.105),g,'steel')
        # Four bars create the actual through-hole; no dark decal masquerading as a hole.
        m.box(f'eye_{i}_bottom',(-.04,.585,z-.08),(.04,.62,z+.08),g,'steel')
        m.box(f'eye_{i}_top',(-.04,.695,z-.08),(.04,.73,z+.08),g,'steel')
        for s in [-1,1]:
            a,b=sorted([z+s*.035,z+s*.08])
            m.box(f'eye_{i}_end_{s}',(-.04,.62,a),(.04,.695,b),g,'steel')

def head(m,parent):
    yaw=m.group('head_yaw',parent,YAW)
    parts.octagon(m,'yaw_seal',(0,.19,HEAD[2]),.14,.04,'y',yaw,'rubber','steel')
    m.box('yoke_bridge',(-.255,.147,HEAD[2]-.052),(.255,.18,HEAD[2]+.052),yaw,'steel')
    for s in [-1,1]:
        a,b=sorted([s*.205,s*.255])
        m.box(f'yoke_arm_{s}',(a,HEAD[1]-.025,HEAD[2]-.052),(b,.147,HEAD[2]+.052),yaw,'head')
        parts.octagon(m,f'pitch_bearing_{s}',(s*.192,HEAD[1],HEAD[2]),.057,.054,'x',yaw,'rubber','steel')
    pitch=m.group('head_pitch',yaw,HEAD)
    levels=[(-.172,.10),(-.12,.19),(.12,.19),(.172,.10)]
    verts=[[x,HEAD[1]+r*math.cos(math.pi/8+k*math.pi/4),HEAD[2]+r*math.sin(math.pi/8+k*math.pi/4)] for x,r in levels for k in range(8)]
    polys=[list(reversed(range(8))),list(range(24,32))]
    polys += [[j*8+k,j*8+(k+1)%8,(j+1)*8+(k+1)%8,(j+1)*8+k] for j in range(3) for k in range(8)]
    parts.mesh(m,'optic_head',verts,polys,pitch,'head')
    outer=ring(0,HEAD[1],.115);inner=ring(0,HEAD[1],.083)
    for k in range(8):
        j=(k+1)%8
        parts.prism(m,f'window_bezel_{k}',[outer[k],outer[j],inner[j],inner[k]],[-.745,-.675],2,pitch,'rubber','steel')
    window=parts.octagon(m,'infrared_window',(0,HEAD[1],-.729),.075,.014,'z',pitch,'rubber','glass')
    # Keep the optical highlight aligned to the face, not a diagonal gem pattern.
    for label in ['0','1']:
        f=window['faces'][label];ps=np.array([window['vertices'][key] for key in f['vertices']])
        u,v,U,V=m.atlas.tile('glass',np.ptp(ps[:,0]),np.ptp(ps[:,1]))
        f['uv']={key:[u+(p[0]-ps[:,0].min())/np.ptp(ps[:,0])*(U-u),v+(ps[:,1].max()-p[1])/np.ptp(ps[:,1])*(V-v)] for key,p in zip(f['vertices'],ps)}
    return yaw,pitch

def mounting_example(m,parent):
    g=m.group('mounting_example',parent)
    m.box('example_rail',(-.115,.738,-.5),(.115,.82,.5),g,'hanger')
    for i,z in enumerate([-.28,.28],1):
        # Pins cross each true eye hole, without moving the eye or enlarging the pod.
        m.box(f'example_pin_{i}',(-.12,.642,z-.022),(.12,.678,z+.022),g,'steel')
        for s in [-1,1]:
            a,b=sorted([s*.07,s*.11])
            m.box(f'example_fork_{i}_{s}',(a,.642,z-.045),(b,.748,z+.045),g,'hanger')

def geometry(mounted=False):
    m=shared.Model();m.atlas=ArtAtlas();root=m.group('pod_fixed');shell(m,root);mounts(m,root);head(m,root)
    # Two small fixed side windows provide a readable optical-equipment silhouette.
    for s in [-1,1]:
        a,b=sorted([s*.248,s*.266]);m.box(f'fixed_window_frame_{s}',(a,.29,-.65),(b,.43,-.49),root,'rubber')
        a,b=sorted([s*.266,s*.269]);m.box(f'fixed_window_{s}',(a,.312,-.624),(b,.409,-.516),root,'glass')
    if mounted:mounting_example(m,root)
    name='heli_ircm_mounted' if mounted else 'heli_ircm';d=m.data(name)
    yaw=rig.smooth_samples([0,0,0],[0,60,0],0,2)+rig.smooth_samples([0,60,0],[0,-60,0],2,4)[1:]+rig.smooth_samples([0,-60,0],[0,0,0],4,6)[1:]
    pitch=rig.smooth_samples([0,0,0],[-30,0,0],0,2)+rig.smooth_samples([-30,0,0],[18,0,0],2,4)[1:]+rig.smooth_samples([18,0,0],[0,0,0],4,6)[1:]
    rig.clip(d,'head_sweep',6,{'head_yaw':{'rotation':yaw},'head_pitch':{'rotation':pitch}})['loop']='loop'
    d['credit']='Original game-art DIRCM-style pod by this session; public exterior references only; not an exact real-world model.'
    return m,d

def caption(im,title,sub):
    out=Image.new('RGB',(im.width,im.height+98),'#dce3e6');out.paste(im,(0,98));draw=ImageDraw.Draw(out)
    font='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
    draw.text((26,14),title,font=ImageFont.truetype(font,27),fill='#273a43')
    draw.text((27,58),sub,font=ImageFont.truetype(font,16),fill='#526971');return out

def main():
    setup();OUT.mkdir(parents=True,exist_ok=True)
    # Build both models against the same final texture atlas.
    m,d=geometry();mm,dm=geometry(True)
    # Mounted adds texture patches after all shared geometry: identical earlier islands.
    tex=mm.atlas.image;tex.save(OUT/'heli_ircm.png')
    source='data:image/png;base64,'+base64.b64encode((OUT/'heli_ircm.png').read_bytes()).decode()
    from export_glb import export_glb
    for model in [d,dm]:
        for t in model['textures']:
            t.update(name='heli_ircm.png',path='heli_ircm.png',relative_path='heli_ircm.png',source=source)
        (OUT/(model['name']+'.bbmodel')).write_text(json.dumps(model,ensure_ascii=False,indent=2))
        export_glb(model,OUT/(model['name']+'.glb'),tex)
    (OUT/'atlas_regions.json').write_text(json.dumps(mm.atlas.regions,indent=2))
    (OUT/'manifest.json').write_text(json.dumps(dict(baseline=BASELINE,units_per_block=16,forward='-Z',up='+Y',
        art_only=True,concept='generic helicopter DIRCM-style hanging pod',body_length_blocks=1.92,
        body_width_blocks=.5,mounts=[dict(center=[0,.6575,z],hole_axis='X') for z in [-.28,.28]],
        head_pivot=HEAD,yaw_pivot=YAW,animation='head_sweep',duration=6,
        demo_angles=dict(yaw=[-60,60],pitch=[-30,18]),
        references=['https://www.elbitsystems.com/air-space/airborne-self-protection/dircm-systems/mini-music'],
        minecraft_tested=False,blockbench_gui_tested=False),ensure_ascii=False,indent=2))
    print('Wrote 2 BB / GLB models, shared atlas and head animation',flush=True)
    caption(shared.render(d,tex,[-1,.35,-1.4],(1450,900)),'直升机红外对抗吊舱','紧凑双吊耳 · 独立转动光电头 · 游戏美术样稿').save(OUT/'preview_flat.png')
    bounds=np.array([[x,y,z] for x in [-.34,.34] for y in [-.30,.85] for z in [-1.02,1.02]])*16
    views=[([-1,.25,-1.3],'前侧'),([-1,0,0],'侧面'),([0,-1,.01],'底部'),([0,.15,1],'后部')]
    sheet=Image.new('RGB',(1800,1396),'#dce3e6')
    for i,(v,title) in enumerate(views):
        im=shared.render(d,tex,v,(900,600),bounds=bounds)
        sheet.paste(caption(im,title,'同一份 BB 几何与像素贴图'),((i%2)*900,(i//2)*698))
    sheet.save(OUT/'multiview.png')
    caption(shared.render(dm,tex,[-1,.4,-1.4],(1450,900)),'挂载示意','紧凑示意梁与穿过吊耳的横销；未表示已接入游戏挂架').save(OUT/'mounted.png')
    caption(tex.resize((1024,1024),Image.Resampling.NEAREST),'像素图集 / 256 × 256','军绿壳体 · 灰色机械件 · 深色红外窗').save(OUT/'texture_sheet.png')
    print('Rendered pod / mounted / four views',flush=True)

if __name__=='__main__':main()
