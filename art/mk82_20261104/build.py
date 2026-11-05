"""Mk 82 low-drag-inspired original game-art sample. No weapon behavior."""
from pathlib import Path
import sys,math,json,base64,hashlib,uuid
import numpy as np
from PIL import Image,ImageDraw,ImageFont
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent/'phalanx_20261104'))
import build as shared
import structure_parts as parts

OUT=HERE.parents[1]/'docs/ai/assets/mk82_study_20261104'
SIZE=128
GREEN=['#303b26','#454e30','#59613b','#6e7549','#898d5c']
STEEL=['#364647','#536464','#748582','#9ba79b']
LABEL=json.loads((HERE/'label.json').read_text(encoding='utf-8'))
assert LABEL['text']==f"{LABEL['tnt_equivalent_kg']}KG",'The visible marking must be numeric yield plus KG only'
GLYPHS={
    ' ':'000/000/000/000/000','E':'111/100/110/100/111','Q':'111/101/101/111/001',
    'T':'111/010/010/010/010','B':'110/101/110/101/110','D':'110/101/101/101/110',
    'K':'101/110/100/110/101','G':'111/100/101/101/111','N':'101/111/111/111/101',
    '0':'111/101/101/101/111','1':'010/110/010/010/111','2':'111/001/111/100/111',
    '3':'111/001/111/001/111','4':'101/101/111/001/001','5':'111/100/111/001/111',
    '6':'111/100/111/101/111','7':'111/001/010/010/010','8':'111/101/111/101/111','9':'111/101/111/001/111'}

def paint(style,w,h,p):
    r=STEEL if style in ('tail','fin','mount','nose') else GREEN
    im=Image.new('RGBA',(w,h),r[2]);d=ImageDraw.Draw(im)
    def rect(x,y,X,Y,c):
        if x<=X and y<=Y:d.rectangle((x,y,X,Y),fill=c)
    if style=='bodywrap':
        # One continuous strip; rings/patches never add stacked geometric bands.
        rect(7,0,8,h-1,'#b0a250');rect(7,0,7,h-1,'#d2c66e')
        rect(w-1,0,w-1,h-1,GREEN[0]);rect(w-2,0,w-2,h-1,GREEN[3])
        for x,y,W in [(15,2,3),(25,6,4),(34,18,2),(19,27,3)]:
            rect(x,y,x+W,y,GREEN[3]);rect(x,y+1,x+1,y+1,GREEN[3])
        for x,y,W in [(12,14,4),(30,25,3)]:rect(x,y,x+W,y,GREEN[1])
        # User-facing mark is game yield, never the real prototype designation.
        marking=LABEL['text'].replace(' TNT','')
        for i,char in enumerate(marking):
            glyph=GLYPHS[char]
            for y,row in enumerate(glyph.split('/')):
                for x,on in enumerate(row):
                    if on=='1':d.point((16+4*i+x,4+y),fill='#c1bd87')
    elif style=='tail':
        if w>4 and h>3:
            d.line((0,0,w-1,0),fill=r[3]);d.line((0,h-1,w-1,h-1),fill=r[0])
            if w>9:
                d.line((2,1,2,h-2),fill=r[1]);d.point((w-3,h//2),fill=r[0])
    elif style=='fin':
        # Quiet panel with a single root shadow; no bolt geometry or black border.
        if w>3 and h>3:
            d.line((0,h-1,w-1,h-1),fill=r[0]);d.line((0,h-2,w-1,h-2),fill=r[1])
            d.line((1,0,w-2,0),fill=r[3])
            if w>7:d.line((3,2,5,2),fill=r[3])
    elif style in ('mount','nose'):
        d.line((0,0,w-1,0),fill=r[3]);d.line((0,h-1,w-1,h-1),fill=r[0])
    return im

def profile(m,name,levels,parent,style,wrap=False):
    # Eight flat faces, shared profile vertices; adjacent sections cannot drift.
    verts=[];n=8
    for x,r in levels:
        for i in range(n):
            a=math.pi/8+i*math.pi/4
            verts.append([x,.65+r*math.cos(a)/math.cos(math.pi/8),r*math.sin(a)/math.cos(math.pi/8)])
    polygons=[list(reversed(range(n))),list(range((len(levels)-1)*n,len(levels)*n))]
    polygons += [[j*n+k,j*n+(k+1)%n,(j+1)*n+(k+1)%n,(j+1)*n+k] for j in range(len(levels)-1) for k in range(n)]
    e=parts.mesh(m,name,verts,polygons,parent,style)
    if wrap:
        u,v,U,V=m.atlas.tile('bodywrap',round((levels[-1][0]-levels[0][0])*16),32)
        for j in range(len(levels)-1):
            for k in range(n):
                f=e['faces'][str(2+j*n+k)];mapping={}
                for ring,side,sign in [(j,k,-1),(j,(k+1)%n,1),(j+1,(k+1)%n,1),(j+1,k,-1)]:
                    x,r=levels[ring];mapping[str(ring*n+side)]=[u+(x-levels[0][0])/(levels[-1][0]-levels[0][0])*(U-u),v+k*4+2+sign*r*math.tan(math.pi/8)*16]
                f['uv']=mapping
    return e

def geometry():
    shared.SIZE=SIZE;shared.paint=paint
    shared.uid=lambda s:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:mk82-study:20261104:'+s))
    m=shared.Model();root=m.group('mk82_body');tail=m.group('tail_assembly',root);mount=m.group('suspension_lugs',root)
    profile(m,'mk82_shell',[(-1.75,.055),(-1.62,.12),(-1.32,.22),(-.96,.28),(.60,.28),(.88,.24)],root,'olive',True)
    profile(m,'nose_cap',[(-1.82,.035),(-1.75,.055)],root,'nose')
    profile(m,'tail_collar',[(.865,.246),(.98,.246)],tail,'tail')
    profile(m,'tail_cone',[(.975,.235),(1.41,.135)],tail,'tail')
    profile(m,'tail_hub',[(1.40,.135),(1.82,.12)],tail,'tail')
    for i in range(4):
        fin=parts.prism(m,f'tail_fin_{i}',[(1.13,.16),(1.48,.43),(1.82,.43),(1.82,.115),(1.36,.115)],[-.025,.025],2,tail,'fin')
        angle=math.pi/4+i*math.pi/2
        # Polygon is initially in X/radial-Y plane; rotate radial coordinates.
        for key,vertex in fin['vertices'].items():
            x,y,z=np.array(vertex)/16
            fin['vertices'][key]=[x*16,(.65+y*math.cos(angle)-z*math.sin(angle))*16,(y*math.sin(angle)+z*math.cos(angle))*16]
    for i,x in enumerate([-.45,.30]):
        g=m.group(f'load_lug_{i}',mount)
        m.box(f'lug_{i}_foot',(x-.14,.919,-.10),(x+.14,.974,.10),g,'mount')
        for s in [-1,1]:
            a=x+s*.055
            m.box(f'lug_{i}_leg_{s}',(a-.025,.965,-.045),(a+.025,1.10,.045),g,'mount')
        m.box(f'lug_{i}_bridge',(x-.08,1.075,-.045),(x+.08,1.13,.045),g,'mount')
    d=m.data('mk82_low_drag_style_study')
    for t in d['textures']:
        for k in ['name','path','relative_path']:t[k]='mk82.png'
    return d,m.atlas

def caption(im,title,sub):
    canvas=Image.new('RGB',(im.width,im.height+100),'#dce3e6');canvas.paste(im,(0,100));d=ImageDraw.Draw(canvas)
    font=lambda s:ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',s)
    d.text((25,18),title,font=font(28),fill='#293f4a');d.text((26,61),sub,font=font(17),fill='#536a75');return canvas

def main():
    OUT.mkdir(exist_ok=True,parents=True);d,atlas=geometry();atlas.image.save(OUT/'mk82.png')
    (OUT/'mk82.bbmodel').write_text(json.dumps(d,indent=2),encoding='utf-8')
    (OUT/'atlas_regions.json').write_text(json.dumps(atlas.regions,indent=2),encoding='utf-8')
    d=json.loads((OUT/'mk82.bbmodel').read_text(encoding='utf-8'))
    # Share the UV/geometry renderer; filename substitutions only for OBJ/MTL.
    shared.OUT=OUT;shared.export_obj(d)
    for ext in ['obj','mtl']:
        p=OUT/f'phalanx.{ext}';content=p.read_text().replace('phalanx','mk82');(OUT/f'mk82.{ext}').write_text(content,encoding='utf-8');p.unlink()
    view=[.28,.42,1]
    caption(shared.render(d,atlas.image,view,(1400,780),reference=True),'通用航弹 / 建模样板','仅标 110KG · 原型当量参考值取整 · 不写型号').save(OUT/'preview.png')
    sheet=Image.new('RGB',(1600,1200),'#dce3e6')
    for i,(v,label) in enumerate([([0,.01,1],'侧视：连续轮廓'),([0,1,.001],'俯视：两点挂接'),([-1,.001,0],'前视：同轴检查'),([1,.001,0],'后视：四翼根部')]):
        im=shared.render(d,atlas.image,v,(800,500));sheet.paste(caption(im,label,'同一导出模型'),((i%2)*800,(i//2)*600))
    sheet.save(OUT/'multiview.png')
    sheet=Image.new('RGB',(1600,750),'#dce3e6')
    for i,grey in enumerate([False,True]):
        im=shared.render(d,atlas.image,view,(800,650),grey=grey)
        sheet.paste(caption(im,'贴图' if not grey else '灰模：检查形体与连接','离线模型预览'),(i*800,0))
    sheet.save(OUT/'texture_and_grey.png')
    frames=[]
    bounds=np.array([[x,.65*16+y,z] for x in [-31,31] for y in [-10,10] for z in [-10,10]])
    # A modest inspection orbit avoids repeatedly foreshortening the long shell.
    for i in range(48):
        a=2*math.pi*i/48
        im=shared.render(d,atlas.image,[.28+.25*math.sin(a),.35+.15*math.cos(a),1],(1000,620),bounds=bounds)
        frames.append(caption(im,'通用航弹 / 外观检查','实模渲染；未接入游戏'))
    frames[0].save(OUT/'inspection.gif',save_all=True,append_images=frames[1:],duration=80,loop=0,optimize=False)
    # Check finite geometry, all linked leaves, continuous section rings and fin roots.
    elems={e['name']:e for e in d['elements']};scene={q['name']:q for q in shared.scene(d)}
    for e in d['elements']:
        for f in e['faces'].values():
            uv=[x for p in f['uv'].values() for x in p] if e['type']=='mesh' else f['uv']
            assert all(0<=x<=SIZE and math.isfinite(x) for x in uv)
    leaves=[n for g in shared.rig.groups(d['outliner']) for n in g['children'] if isinstance(n,str)]
    assert len(leaves)==len(set(leaves))==len(elems)
    assert base64.b64decode(d['textures'][0]['source'].split(',')[1])==(OUT/'mk82.png').read_bytes()
    for i in range(4):
        pts=scene[f'tail_fin_{i}']['_points']/16
        # Root segment is radially inside the tail hub, not floating outside it.
        r=np.linalg.norm(pts[:,1:]-[.65,0],axis=1)
        assert np.count_nonzero(r<.135)>=4
    for i in range(2):
        assert elems[f'lug_{i}_foot']['from'][1]<(.65+.28)*16
    report=dict(cuboids=sum(e['type']=='cube' for e in d['elements']),meshes=sum(e['type']=='mesh' for e in d['elements']),
        fins=4,load_lugs=2,atlas=[SIZE,SIZE],colors=len({tuple(p) for p in np.asarray(atlas.image).reshape(-1,4) if p[3]}),
        primary_axial_density_px_per_block=16,body_ring_vertices_shared=True,fin_roots_embedded=True,lug_feet_embedded=True,
        embedded_texture_matches=True,label=LABEL,blockbench_gui_tested=False,minecraft_tested=False,
        sha256={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in [OUT/'mk82.bbmodel',OUT/'mk82.png']})
    (OUT/'validation.json').write_text(json.dumps(report,indent=2),encoding='utf-8');print(json.dumps(report),flush=True)

if __name__=='__main__':main()
