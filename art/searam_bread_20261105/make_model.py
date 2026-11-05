"""SeaRAM art derived from the mod's actual Bread CIWS, isolated comparison entry."""
from pathlib import Path
import base64, copy, io, json, math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
HERE=Path(__file__).resolve().parent; ROOT=HERE.parents[1]
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
sys.path.insert(0,'/tmp/searam-python-deps')
import build as shared
import structure_parts as parts
import rig_support as rig
import mapbox_earcut
import bread_source as bread

OUT=ROOT/'docs/ai/assets/searam_bread_20261105'
SIZE=512; PITCH=(0,24.5/16,0); FRONT=-2.25; BACK=-.82
# R2: reduce the added enclosure around the unchanged original front adapter.
POD_WIDTH=1.36; POD_HEIGHT=.92; TUBE_OUTER=.126; TUBE_INNER=.099; CAP_APOTHEM=.089
CELLS=[(x*.85,PITCH[1]+y*.84) for y,xs in [(.32,[-.525,-.175,.175,.525]),(0,[-.35,0,.35]),(-.32,[-.525,-.175,.175,.525])] for x in xs]
LIGHT=['#7f8588','#9ba1a5','#bac0c3','#d1d5d6']
DARK=['#202224','#292b2d','#36393c','#4b5053']
REMOVED={'pitch_5',*(f'gun_{i}' for i in range(6))}

def paint(style,w,h,_):
    ramp=DARK if style in ('tube','gasket','rear') else LIGHT
    im=Image.new('RGBA',(w,h),ramp[2]);d=ImageDraw.Draw(im)
    if style=='shell':
        if min(w,h)>4:
            d.line((0,0,w-1,0),fill=ramp[3]);d.line((0,h-1,w-1,h-1),fill=ramp[1])
        if w>15 and h>7:
            d.rectangle((3,3,w-4,h-4),outline=ramp[1]);d.line((4,3,w-5,3),fill=ramp[3])
            d.rectangle((w//2-1,h//2,w//2+1,h//2+1),fill=DARK[2])
            for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:d.point((x,y),fill=DARK[3])
    elif style=='frontplate':
        # One panel-wide UV, no line around individual triangles or shell facets.
        d.line((2,0,w-3,0),fill=ramp[3]);d.line((2,h-1,w-3,h-1),fill=ramp[1])
        for x,y in [(1,2),(w-2,2),(1,h-3),(w-2,h-3)]:d.point((x,y),fill=DARK[3])
    elif style=='cap':
        if w>2 and h>2:
            d.line((1,0,w-2,0),fill=ramp[3]);d.line((1,h-1,w-2,h-1),fill=ramp[1])
            d.point((w//2,h//2),fill=ramp[1])
    elif style=='tube':
        if h>5:d.rectangle((0,h-3,w-1,h-1),fill=ramp[0])
    elif style=='rear':
        if w>4 and h>4:
            d.line((1,1,w-2,1),fill=ramp[3]);d.line((1,h-2,w-2,h-2),fill=ramp[0])
    return im

class SplitAtlas:
    """Keep original 256x256 texels/UVs untouched; new islands are in the right half."""
    def __init__(self):
        shared.SIZE=256; self.new=shared.Atlas();shared.SIZE=SIZE
    def tile(self,style,w,h):
        u,v,U,V=self.new.tile(style,w,h);return [u+256,v,U+256,V]
    @property
    def image(self):
        im=Image.new('RGBA',(SIZE,SIZE));im.paste(Image.open(bread.TEXTURE).convert('RGBA'),(0,0));im.paste(self.new.image,(256,0));return im
    @property
    def regions(self):return [dict(style=r['style'],uv=[r['uv'][0]+256,r['uv'][1],r['uv'][2]+256,r['uv'][3]]) for r in self.new.regions]

def setup():shared.SIZE=SIZE;shared.paint=paint;shared.uid=bread.ident
def model(atlas=None):
    m=shared.Model();m.atlas=atlas or SplitAtlas();return m
def remove_elements(m,keys):
    ids={e['uuid'] for e in m.elements if e['name'].removeprefix('bread_') in keys}
    m.elements=[e for e in m.elements if e['uuid'] not in ids]
    for g in rig.groups(m.roots):g['children']=[c for c in g['children'] if not isinstance(c,str) or c not in ids]

def plate(m,name,outer,holes,z0,z1,parent,style):
    """Solid plate with actual octagonal holes, shared planar UV over all triangles."""
    rings=[outer]+holes;points=np.array([p for ring in rings for p in ring],float)
    ends=np.cumsum([len(r) for r in rings]).astype(np.uint32)
    tris=mapbox_earcut.triangulate_float64(points,ends).reshape(-1,3)
    verts=np.array([[x,y,z] for z in (z0,z1) for x,y in points]);n=len(points);faces={}
    lo=points.min(0);span=np.ptp(points,axis=0);u,v,U,V=m.atlas.tile(style,span[0]*16,span[1]*16)
    def planar(label,ids):
        faces[label]={'vertices':list(map(str,ids)),'texture':0,'uv':{str(k):[u+(verts[k,0]-lo[0])/span[0]*(U-u),v+(lo[1]+span[1]-verts[k,1])/span[1]*(V-v)] for k in ids}}
    for i,tri in enumerate(tris):
        a,b,c=points[tri];cross=(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])
        if abs(cross)<1e-12:continue  # Collinear bridge vertices have no surface area.
        ids=tri.tolist() if cross>0 else tri[::-1].tolist()
        planar(f'front_{i}',list(reversed(ids)));planar(f'back_{i}',[k+n for k in ids])
    start=0
    for r,ring in enumerate(rings):
        for k in range(len(ring)):
            a=start+k;b=start+(k+1)%len(ring);ids=[a,b,b+n,a+n]
            edge=np.linalg.norm(points[b]-points[a]);x,y,X,Y=m.atlas.tile('gasket' if r else style,edge*16,(z1-z0)*16)
            faces[f'edge_{r}_{k}']={'vertices':list(map(str,ids)),'texture':0,'uv':dict(zip(map(str,ids),[[x,y],[X,y],[X,Y],[x,Y]]))}
        start+=len(ring)
    e={'name':name,'uuid':bread.ident(name),'type':'mesh','origin':[0,0,0],'rotation':[0,0,0],
       'vertices':{str(k):(p*16).tolist() for k,p in enumerate(verts)},'faces':faces,'visibility':True,'export':True}
    m.elements.append(e);parent['children'].append(e['uuid'])
    # Area check catches an accidental plugged front or missing triangulated strip.
    def cross2(a,b):return a[0]*b[1]-a[1]*b[0]
    tri_area=sum(abs(cross2(points[t[1]]-points[t[0]],points[t[2]]-points[t[0]]))/2 for t in tris)
    def area(poly):return abs(sum(a[0]*b[1]-b[0]*a[1] for a,b in zip(poly,poly[1:]+poly[:1])))/2
    assert abs(tri_area-(area(outer)-sum(area(h) for h in holes)))<1e-8
    return e

def ring(cx,cy,r,clockwise=False):
    result=[(cx+r*math.cos(math.pi/8+k*math.pi/4),cy+r*math.sin(math.pi/8+k*math.pi/4)) for k in range(8)]
    return list(reversed(result)) if clockwise else result

def launcher(m,parent,inspection=False):
    pod=m.group('searam_launcher',parent,PITCH)
    # Compact package placed on the existing front adapter, not a second turret.
    hx=POD_WIDTH/2;hy=POD_HEIGHT/2;c=.085;cy=PITCH[1]
    outer=[(-hx+c,cy-hy),(hx-c,cy-hy),(hx,cy-hy+c),(hx,cy+hy-c),(hx-c,cy+hy),(-hx+c,cy+hy),(-hx,cy+hy-c),(-hx,cy-hy+c)]
    inner=[(x*.95,cy+(y-cy)*.93) for x,y in outer]
    for k in range(8):
        j=(k+1)%8
        parts.prism(m,f'pod_skin_{k}',[outer[k],outer[j],inner[j],inner[k]],[FRONT+.024,BACK],2,pod,'shell')
    plate(m,'eleven_aperture_front',outer,[ring(x,y,TUBE_OUTER,True) for x,y in CELLS],FRONT-.025,FRONT+.024,pod,'frontplate')
    # Rear end closes the tubes before the original front adapter begins.
    parts.prism(m,'pod_rear_bulkhead',inner,[BACK-.06,BACK],2,pod,'rear','shell')
    for i,(x,y) in enumerate(CELLS,1):
        tube=m.group(f'tube_{i:02d}',pod,(x,y,FRONT))
        outside=ring(x,y,TUBE_OUTER);inside=ring(x,y,TUBE_INNER)
        for k in range(8):
            j=(k+1)%8
            parts.prism(m,f'tube_{i:02d}_wall_{k}',[outside[k],outside[j],inside[j],inside[k]],
                        [FRONT-.026,BACK-.061],2,tube,'tube','gasket')
        if not inspection:
            cap=m.group(f'cap_{i:02d}',tube,(x,y,FRONT+.045))
            # Removable sealed covers, not invented swinging doors.
            parts.octagon(m,f'sealed_cap_{i:02d}',(x,y,FRONT+.045),CAP_APOTHEM,.025,'z',cap,'cap','cap')
    return pod

def candidate(atlas,inspection=False):
    m=model(atlas);groups,elems,records=bread.import_source(m);remove_elements(m,REMOVED)
    # The removed rotary gun has no residual group or invisible geometry.
    groups['pitch']['children']=[g for g in groups['pitch']['children'] if not(isinstance(g,dict) and g['name']=='bread_gun')]
    # Retain the source arrangement; R3 aligns adapter/receiver width with the new pod.
    # Pitching it separately from the tower would intersect the tower base.
    sensor=m.group('bread_sensor_station',groups['yaw'],(0,0,0))
    for key in ['pitch_1','pitch_2','pitch_6','pitch_7','pitch_8']:
        ident=elems[key]['uuid'];groups['pitch']['children'].remove(ident);sensor['children'].append(ident)
    launcher(m,groups['pitch'],inspection)
    d=m.data('searam_service' if inspection else 'searam_bread')
    channels={'bread_yaw':{'rotation':rig.smooth_samples([0,0,0],[0,30,0],0,2)+rig.smooth_samples([0,30,0],[0,-30,0],2,4)[1:]+rig.smooth_samples([0,-30,0],[0,0,0],4,6)[1:]},
              'bread_pitch':{'rotation':rig.smooth_samples([0,0,0],[18,0,0],0,3)+rig.smooth_samples([18,0,0],[0,0,0],3,6)[1:]}}
    rig.clip(d,'tracking_demo',6,channels)['loop']='loop'
    from fit_enclosure import fit
    fit(d)
    return m,d,records

def caption(im,title,sub):
    canvas=Image.new('RGB',(im.width,im.height+98),'#dce3e6');canvas.paste(im,(0,98));d=ImageDraw.Draw(canvas)
    font='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
    d.text((26,14),title,font=ImageFont.truetype(font,27),fill='#273a43');d.text((27,58),sub,font=ImageFont.truetype(font,16),fill='#526971');return canvas

def main():
    setup();OUT.mkdir(exist_ok=True,parents=True);atlas=SplitAtlas()
    original=model(atlas);_,_,records=bread.import_source(original);reference=original.data('bread_ciws_reference')
    m,closed,_=candidate(atlas);_,service,_=candidate(atlas,True)
    image=atlas.image;image.save(OUT/'searam_bread.png')
    # Original glow texels are retained in a separate atlas for a renderer's glow pass.
    glow=Image.new('RGBA',(SIZE,SIZE));glow.paste(Image.open(bread.GLOW).convert('RGBA'),(0,0));glow.save(OUT/'searam_bread_glow.png')
    source='data:image/png;base64,'+base64.b64encode((OUT/'searam_bread.png').read_bytes()).decode()
    from export_glb import export_glb
    for name,d in [('bread_ciws_reference',reference),('searam_bread',closed),('searam_service',service)]:
        for t in d['textures']:
            for k in ('name','path','relative_path'):t[k]='searam_bread.png'
            t['source']=source
        d['credit']='Derived from the radaraddon Bread CIWS source and texture; new eleven-cell launcher by this session.'
        (OUT/(name+'.bbmodel')).write_text(json.dumps(d,ensure_ascii=False,indent=2))
        export_glb(d,OUT/(name+'.glb'),image)
    manifest=bread.evidence(records)
    manifest.update(reference_name='SeaRAM',candidate='本会话 / 面包原模型改装',art_only=True,retained_source_keys=sorted(set(e['name'].removeprefix('bread_') for e in m.elements if e.get('source_part'))),
                    removed_source_keys=sorted(REMOVED),cells=11,rows=[4,3,4],source_cube_count=21,retained_cube_count=14,
                    units_per_block=16,forward='-Z',new_geometry_coordinates='blocks in generator; BB x16',
                    source_texture_region=[0,0,256,256],new_texture_region=[256,0,512,256],
                    revision='R3: flush launcher/adapter/receiver cross section; eleven mouths and pivot unchanged',
                    pod_shell_dimensions_blocks=[1.20,.875,round(BACK-.06-FRONT,6)],
                    previous_pod_shell_dimensions_blocks=[1.6,1.1,1.83],
                    demo_only=dict(yaw_degrees=[-30,30],pitch_degrees=[0,18],sensors_follow_yaw=True),
                    reference_urls=['https://www.rtx.com/raytheon/what-we-do/sea/searam-ship-defense-system'],
                    minecraft_tested=False,blockbench_gui_tested=False)
    (OUT/'source_evidence.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
    (OUT/'atlas_regions.json').write_text(json.dumps(atlas.regions,indent=2))
    print('Wrote Bread reference + SeaRAM closed/service BB/GLB; 14 source cubes retained; 11 cells',flush=True)
    caption(shared.render(closed,image,[-1,.5,-1.6],(1350,1050)),'海拉姆 / 面包近防炮改装','本会话样稿 · 原底座与雷达 · 十一联装 4–3–4').save(OUT/'preview_flat.png')
    bounds=np.array([[x,y,z] for x in [-19,19] for y in [0,59] for z in [-44,18]])
    sheet=Image.new('RGB',(1800,1098),'#dce3e6')
    for i,(d,title) in enumerate([(reference,'原版 / 面包近防炮'),(closed,'改装 / 海拉姆')]):
        p=shared.render(d,image,[-1,.5,-1.6],(900,1000),bounds=bounds)
        sheet.paste(caption(p,title,'同一相机、同一尺度、原贴图像素保留'),(i*900,0))
    sheet.save(OUT/'before_after.png')
    print('Rendered same-scale reference comparison',flush=True)

if __name__=='__main__':main()
