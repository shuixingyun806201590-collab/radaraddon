"""Original RIM-7-inspired Minecraft art. No weapon behavior or engineering internals."""
from pathlib import Path
import base64, copy, hashlib, io, json, math, sys, uuid
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE.parent / 'phalanx_20261104'))
import build as shared
import structure_parts as parts
import rig_support as rig

OUT = ROOT / 'docs/ai/assets/sea_sparrow_quad_20261105'
SIZE = 256
LENGTH = 3.64
CELL = .78
BORE = .68
BOTTOM = .34
TOP = 4.34
PIVOT = (0., 1.62, 0.)
DEFAULT_PITCH = 60.
COLORS = {
    'shell': ['#879491', '#b2beb8', '#d3dbcf', '#edf0de'],
    'navy': ['#465b61', '#62797d', '#829a9b', '#a3b7b1'],
    'steel': ['#273a43', '#435b64', '#647e85', '#8ba2a5'],
    'liner': ['#202e35', '#30424a', '#465d62', '#627d7f'],
    'radome': ['#a09f8b', '#c4c1a6', '#dcd6b7', '#efe4c5'],
}
GLYPHS = {'1':['010','110','010','010','111'], '2':['110','001','010','100','111'],
          '3':['110','001','010','001','110'], '4':['101','101','111','001','001']}

def paint(style, w, h, _):
    family = 'navy'
    if style.startswith(('missile','fin','wing')): family='shell'
    if style.startswith(('hinge','foot','rim','nozzle')): family='steel'
    if style.startswith('inside'): family='liner'
    ramp=COLORS[family]
    im=Image.new('RGBA',(w,h),ramp[2]); d=ImageDraw.Draw(im)
    if style=='missile_wrap':
        # One continuous cylindrical strip: no bright outline on every octagon face.
        for y in range(h):
            axial=LENGTH*(1-y/max(1,h-1))
            col=COLORS['shell'][2]
            if axial>3.05: col=COLORS['radome'][2]
            if 2.50<axial<2.57: col='#b6a24c'
            if .76<axial<.83: col='#795e44'
            if axial<.11: col=COLORS['steel'][1]
            d.line((0,y,w-1,y),fill=col)
        # A few coherent service marks, only on one side of the wrap.
        if w>=12:
            for y in [int(h*.28), int(h*.72)]:
                d.line((w//2,y,w//2+2,y),fill=COLORS['shell'][0])
                d.point((w//2,y+1),fill=COLORS['shell'][1])
            d.line((0,int(h*.15),w-1,int(h*.15)),fill=COLORS['shell'][1])
    elif style.startswith('panel'):
        # Quiet sheet metal. One recessed maintenance seam, not repeated noise.
        if w>=8 and h>=15:
            d.line((1,4,w-2,4),fill=ramp[1]); d.line((1,h-5,w-2,h-5),fill=ramp[1])
            d.line((1,5,1,h-6),fill=ramp[1])
            d.line((2,5,w-3,5),fill=ramp[3])
            if h>30:
                d.rectangle((w//2-1,h//2,w//2+1,h//2+2),fill=ramp[0])
                d.line((w//2-1,h//2,w//2+1,h//2),fill=ramp[3])
        if h>=4: d.line((0,h-1,w-1,h-1),fill=ramp[1])
    elif style.startswith('lid_'):
        d.rectangle((0,0,w-1,h-1),fill=COLORS['navy'][1])
        if w>4 and h>4:
            d.rectangle((1,1,w-2,h-2),fill=COLORS['navy'][2])
            d.line((2,1,w-3,1),fill=COLORS['navy'][3])
            d.line((1,h-2,w-2,h-2),fill=COLORS['navy'][0])
            for row,line in enumerate(GLYPHS[style[-1]]):
                for col,on in enumerate(line):
                    if on=='1': d.point((w//2-1+col,h//2-2+row),fill='#d5d9c7')
    elif style=='inside_wall':
        if w>4:
            d.line((0,0,0,h-1),fill=ramp[0]); d.line((w-1,0,w-1,h-1),fill=ramp[1])
        if h>6: d.rectangle((0,h-4,w-1,h-1),fill=ramp[1])
    elif style in ('wingface','finface'):
        # Root-contact shade and a short broad paint highlight: shared UVs keep
        # the folding seam from stamping another outline onto the same wing.
        d.line((0,0,0,h-1),fill=ramp[1])
        if w>4:
            d.line((1,2,1,h-2),fill=ramp[3])
            d.line((w-2,h-2,w-1,h-2),fill=ramp[1])
        if h>4:d.line((1,h-1,w-1,h-1),fill=ramp[1])
    elif style in ('fin','wing'):
        if min(w,h)>2:
            d.line((0,h-1,w-1,h-1),fill=ramp[1])
            if w>5: d.line((1,0,w-2,0),fill=ramp[3])
    elif style in ('rim','hinge','foot','cradle','rail'):
        if h>2:
            d.line((0,0,w-1,0),fill=ramp[3]); d.line((0,h-1,w-1,h-1),fill=ramp[1])
        if style=='foot' and w>=4 and h>=4:
            d.point((1,1),fill=ramp[0]); d.point((w-2,h-2),fill=ramp[0])
    elif style=='nozzle':
        d.rectangle((0,0,w-1,h-1),fill=COLORS['steel'][1])
        if h>2: d.line((0,h-1,w-1,h-1),fill=COLORS['steel'][0])
    return im

def setup():
    shared.SIZE=SIZE; shared.paint=paint
    shared.uid=lambda s:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:sea-sparrow:20261105:'+s))

def missile(m, name, parent=None, offset=(0,0,0), folded=False):
    """All four loaded missiles are this SAME function at scale 1."""
    off=np.array(offset,float); g=m.group(name,parent,off+[0,LENGTH/2,0])
    levels=[(.085,.1015),(3.05,.1015),(3.30,.079),(3.51,.043),(LENGTH,.002)]
    verts=[]
    for y,r in levels:
        for k in range(8):
            a=math.pi/8+k*math.pi/4
            verts.append((off+[r*math.cos(a)/math.cos(math.pi/8),y,r*math.sin(a)/math.cos(math.pi/8)]).tolist())
    polys=[list(reversed(range(8))),list(range((len(levels)-1)*8,len(levels)*8))]
    polys += [[j*8+k,j*8+(k+1)%8,(j+1)*8+(k+1)%8,(j+1)*8+k]
              for j in range(len(levels)-1) for k in range(8)]
    shell=parts.mesh(m,name+'_shell',verts,polys,g,'missile')
    u,v,U,V=m.atlas.tile('missile_wrap',16,round(LENGTH*16))
    for j in range(len(levels)-1):
        for k in range(8):
            f=shell['faces'][str(2+j*8+k)]; mapping={}
            for ring,side,frac in [(j,k,k/8),(j,(k+1)%8,(k+1)/8),
                                   (j+1,(k+1)%8,(k+1)/8),(j+1,k,k/8)]:
                mapping[str(ring*8+side)]=[u+frac*(U-u),v+(1-levels[ring][0]/LENGTH)*(V-v)]
            f['uv']=mapping
    # An actual recessed nozzle made from eight solid wall sectors.
    for k in range(8):
        a=math.pi/8+k*math.pi/4; b=a+math.pi/4
        pts=[(.1015*math.cos(a)/math.cos(math.pi/8),.1015*math.sin(a)/math.cos(math.pi/8)),
             (.1015*math.cos(b)/math.cos(math.pi/8),.1015*math.sin(b)/math.cos(math.pi/8)),
             (.065*math.cos(b)/math.cos(math.pi/8),.065*math.sin(b)/math.cos(math.pi/8)),
             (.065*math.cos(a)/math.cos(math.pi/8),.065*math.sin(a)/math.cos(math.pi/8))]
        parts.prism(m,f'{name}_nozzle_{k}',[(x+off[0],z+off[2]) for x,z in pts],
                    [off[1],off[1]+.09],1,g,'nozzle')
    for k in range(4):
        a=math.pi*k/2
        # Store each radial wing in a parent rotated about the longitudinal axis.
        radial=m.group(f'{name}_radial_{k+1}',g,off,(0,k*90,0))
        tail=parts.prism(m,f'{name}_fin_{k+1}',[(.096,.07),(.31,.07),(.31,.23),(.096,.60)],[-.014,.014],2,radial,'fin')
        inner=parts.prism(m,f'{name}_wing_root_{k+1}',[(.096,1.45),(.24,1.45),(.24,2.1565),(.096,2.40)],[-.014,.014],2,radial,'wing')
        hinge=off+[.24,1.45,0]
        outer=m.group(f'{name}_wing_fold_{k+1}',radial,hinge,(0,90 if folded else 0,0))
        tip=parts.prism(m,f'{name}_wing_tip_{k+1}',[(.24,1.45),(.51,1.45),(.51,1.70),(.24,2.1565)],[-.014,.014],2,outer,'wing')
        for e in (tail,inner,tip):
            lo,hi=(.07,.60) if e is tail else (1.45,2.40)
            right=.31 if e is tail else .51
            u,v,U,V=m.atlas.tile('finface' if e is tail else 'wingface',(right-.096)*16,(hi-lo)*16)
            for side in ('0','1'):
                f=e['faces'][side]
                f['uv']={key:[u+(e['vertices'][key][0]/16-.096)/(right-.096)*(U-u),v+(hi-e['vertices'][key][1]/16)/(hi-lo)*(V-v)] for key in f['vertices']}
            for key,p in e['vertices'].items(): e['vertices'][key]=(np.array(p)+off*16).tolist()
    return g

def quad(m, loaded=True, tilt=DEFAULT_PITCH, open_lids=False):
    root=m.group('launcher_base')
    m.box('deck_foot',(-1.11,0,-.91),(1.11,.15,.91),root,'foot')
    m.box('mounting_sill',(-.88,.15,-.67),(.88,.30,.67),root,'cradle')
    # A short, wide bearing stand, with triangular cheeks that actually join it.
    for s in [-1,1]:
        x=s*.965
        parts.prism(m,f'stand_{s}',[(.16,-.66),(.16,.66),(1.67,.30),(1.67,-.30)],
                    [x-.105,x+.105],0,root,'cradle')
        m.box(f'stand_foot_{s}',(x-.15,.14,-.72),(x+.15,.28,.72),root,'foot')
        parts.octagon(m,f'bearing_{s}',(s*.98,PIVOT[1],0),.23,.30,'x',root,'hinge')
    elevation=m.group('tube_elevation',root,PIVOT,(tilt,0,0))
    # Structural hoop sits between the pivot bearings, with a real open center.
    for s in [-1,1]:
        m.box(f'cradle_cheek_{s}',(s*.85-.06,1.38,-.845),(s*.85+.06,1.86,.845),elevation,'cradle')
        # Butt joints: overlapping coplanar cheeks/ties flicker in the real GLB viewer.
        m.box(f'cradle_tie_{s}',(-.79,1.38,s*.80-.045),(.79,1.86,s*.80+.045),elevation,'cradle')
    m.box('rear_baseplate',(-.82,BOTTOM-.09,-.82),(.82,BOTTOM,.82),elevation,'foot')
    for i,(x,z) in enumerate([(-CELL/2,-CELL/2),(CELL/2,-CELL/2),(-CELL/2,CELL/2),(CELL/2,CELL/2)],1):
        cell=m.group(f'cell_{i}',elevation,(x,BOTTOM,z))
        inner=BORE/2; outer=.375
        # Four convex walls: visible inner liner and a genuine open channel.
        for s in [-1,1]:
            m.box(f'cell_{i}_wall_x{s}',(x+s*(inner+outer)/2-(outer-inner)/2,BOTTOM,z-outer),
                  (x+s*(inner+outer)/2+(outer-inner)/2,TOP,z+outer),cell,'panel',
                  faces={('west' if s>0 else 'east'):'inside_wall','up':'rim','down':'inside_wall'})
            m.box(f'cell_{i}_wall_z{s}',(x-inner,BOTTOM,z+s*(inner+outer)/2-(outer-inner)/2),
                  (x+inner,TOP,z+s*(inner+outer)/2+(outer-inner)/2),cell,'panel',
                  faces={('north' if s>0 else 'south'):'inside_wall','up':'rim','down':'inside_wall'})
        m.box(f'cell_{i}_floor',(x-inner,BOTTOM,z-inner),(x+inner,BOTTOM+.045,z+inner),cell,'inside_floor')
        # External mouth collar does not shrink the stated clear bore.
        for s in [-1,1]:
            m.box(f'cell_{i}_rim_x{s}',(x+s*.366-.026,TOP-.15,z-.39),(x+s*.366+.026,TOP+.015,z+.39),cell,'rim')
            m.box(f'cell_{i}_rim_z{s}',(x-.34,TOP-.15,z+s*.366-.026),(x+.34,TOP+.015,z+s*.366+.026),cell,'rim')
        s=-1 if x<0 else 1
        pivot=(x+s*.39,TOP+.045,z)
        lid=m.group(f'lid_{i}',elevation,pivot,(0,0,-s*110 if open_lids else 0))
        m.box(f'cell_{i}_lid',(x-.38,TOP+.021,z-.38),(x+.38,TOP+.085,z+.38),lid,'navy',faces={'up':f'lid_{i}','down':'inside_wall'})
        # Two broad knuckles at the actual edge pivot, not isolated decorative rods.
        for j,zz in enumerate([z-.25,z+.25]):
            parts.octagon(m,f'cell_{i}_hinge_{j}',(pivot[0],pivot[1],zz),.052,.16,'z',cell,'hinge')
        if loaded: missile(m,f'round_{i}',elevation,(x,.51,z),folded=True)
    return root

def data(m,name):
    d=m.data(name)
    for t in d['textures']:
        for key in ('name','path','relative_path'): t[key]='sea_sparrow.png'
    d['credit']='Original radaraddon game art; public RIM-7 silhouette reference; launcher is an artistic adaptation.'
    return d

def clips(d):
    channels={}
    for i in range(1,5):
        s=-1 if i%2 else 1
        channels[f'lid_{i}']={'rotation':[(0,[0,0,0])]+rig.smooth_samples([0,0,0],[0,0,-s*110],.25,.95)+[(6,[0,0,-s*110])]}
        start=1.25+(i-1)*.9
        for k in range(1,5):
            channels[f'round_{i}_wing_fold_{k}']={'rotation':[(0,[0,0,0]),(start+.68,[0,0,0])]+rig.smooth_samples([0,0,0],[0,-90,0],start+.68,start+.95)+[(6,[0,-90,0])]}
        channels[f'round_{i}']={'position':[(0,[0,0,0]),(start,[0,0,0])]+
             rig.smooth_samples([0,0,0],[0,7.5*16,0],start,start+1.15)+[(6,[0,7.5*16,0])]}
    rig.clip(d,'open_and_release_demo',6,channels)
    lids={k:v for k,v in channels.items() if k.startswith('lid_')}
    # Keep a separate useful cover-only animation for manual inspection.
    rig.clip(d,'open_covers',1.1,{k:{'rotation':[p for p in v['rotation'] if p[0]<=1.1]} for k,v in lids.items()})

def caption(im,title,sub):
    c=Image.new('RGB',(im.width,im.height+96),'#dce3e6'); c.paste(im,(0,96));dr=ImageDraw.Draw(c)
    font='/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc'
    dr.text((26,14),title,font=ImageFont.truetype(font,27),fill='#263b45')
    dr.text((27,56),sub,font=ImageFont.truetype(font,16),fill='#526b76');return c

def main():
    setup(); OUT.mkdir(parents=True,exist_ok=True)
    # A common atlas is embedded in every file. Freeze after generating all states.
    m=shared.Model(); missile(m,'rim7',offset=(0,-LENGTH/2,0)); single=data(m,'rim7')
    atlas=m.atlas
    states={}
    for name,loaded,tilt,opened in [('quad_loaded',True,DEFAULT_PITCH,False),('quad_open',True,DEFAULT_PITCH,True),
                                  ('quad_empty',False,DEFAULT_PITCH,True),('quad_vertical',True,0,False)]:
        q=shared.Model();q.atlas=atlas;quad(q,loaded,tilt,opened);states[name]=data(q,name)
    # Use a copy for the presentation; production part counts remain unambiguous.
    presentation=shared.Model();presentation.atlas=atlas
    quad(presentation,True,DEFAULT_PITCH,True)
    missile(presentation,'display_rim7',offset=(-1.85,.08,-.2))
    states['display']=data(presentation,'display')
    states={'rim7':single,**states}; clips(states['quad_loaded'])
    atlas.image.save(OUT/'sea_sparrow.png')
    source='data:image/png;base64,'+base64.b64encode((OUT/'sea_sparrow.png').read_bytes()).decode()
    from export_glb import export_glb
    for name,d in states.items():
        d['textures'][0]['source']=source
        (OUT/f'{name}.bbmodel').write_text(json.dumps(d,ensure_ascii=False,indent=2),encoding='utf-8')
        export_glb(d,OUT/f'{name}.glb',atlas.image)
    (OUT/'atlas_regions.json').write_text(json.dumps(atlas.regions,indent=2))
    manifest={'art_only':True,'reference':'RIM-7 Sea Sparrow inspired','units_per_block':16,'missile_axis':'+Y',
        'missile_length_blocks':LENGTH,'body_width_blocks':.203,'tail_span_blocks':.620,'wing_span_blocks':1.020,
        'tail_span_source':'visual art estimate; not an engineering dimension','wing_fold_demo_degrees':90,'four_cell_count':4,'cell_pitch_blocks':CELL,'clear_bore_blocks':BORE,
        'launcher_is_original_adaptation':True,'launcher_pitch_from_vertical_degrees':DEFAULT_PITCH,
        'launcher_pivot_blocks':PIVOT,'lid_axis':'local Z','lid_open_degrees':110,
        'release_demo_only':True,'release_times_seconds':[1.25,2.15,3.05,3.95],
        'cover_open_complete_seconds':.95,'clip_loop':'hold','target_texture_density':16,
        'blockbench_gui_tested':False,'minecraft_tested':False,
        'sources':['https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168965/seasparrow-missile-rim-7/',
          'https://commons.wikimedia.org/wiki/File:RIM-7_Sea_Sparrow_-_ID_070813-N-4166B-041.jpg',
          'https://picryl.com/media/fire-controlmen-load-a-rim-7p-nato-sea-sparrow-missiles-into-a-mk-29-sea-sparrow-93f826']}
    (OUT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
    print('Wrote editable BB + GLB + common pixel atlas:',OUT,flush=True)

if __name__=='__main__': main()
