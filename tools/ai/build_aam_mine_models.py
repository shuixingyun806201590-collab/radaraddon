"""Editable Minecraft exterior art only; never writes runtime assets or game jars."""
from pathlib import Path
import base64, copy, json, math, uuid, zipfile
import numpy as np
from PIL import Image, ImageDraw
import fleet_art_geometry as core
import build_rim162_model as exporter
import build_arm_models as arm
import build_naval_mines as mines

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/aam_mine_set'
PALETTE={**arm.PALETTE, **{'shell':(180,190,194),'radome':(233,231,217),
    'wing':(172,183,189),'brown':(117,65,43),'rail':(71,87,91),
    'edge':(106,122,124),'mine_shell':(66,76,77),'horn':(112,120,114),
    'rust':(99,76,56),'cable':(99,109,106),'mine_steel':(71,83,85)}}
PALETTE.update(jatm_shell=(166,168,155),jatm_edge=(144,149,136),jatm_inset=(70,76,68),jatm_nose=(235,232,210))
SPECS={
 'aim54c':dict(title='AIM-54C / PHOENIX',java='ModelAim54c',length=3.96,diameter=.38,span=.92,
    variant='Museum exterior / blue inert-round bands',size_status='Overall envelope: NAVAIR; small details estimated from photographs'),
 'aim260a':dict(title='AIM-260A / JATM',java='ModelAim260a',length=3.65,diameter=.178,span=.44,
    variant='NAVAIR 2025 public rendering / provisional art scale',size_status='All dimensions are provisional game-art estimates, not verified real dimensions'),
 'r37m':dict(title='R-37M / RVV-BD REFERENCE',java='ModelR37m',length=4.06,diameter=.38,span=1.02,
    variant='RVV-BD exhibition exterior used as family reference',size_status='Family art envelope; not verified variant-exact R-37M dimensions'),
}
SPECS['aim260a_public']={**SPECS['aim260a'],'java':'ModelAim260aPublic','title':'AIM-260A / PUBLIC RENDER ALTERNATE'}
SPECS['aim260a'].update(diameter=.30,span=.58,variant='User reference / stepped long-strake exhibit concept',
    size_status='User-supplied image interpretation; all dimensions provisional, not a verified production configuration')
box,tube,cone,band,fins=arm.box,arm.tube,arm.cone,arm.band,arm.fins

def aim54c():
    tube('shell',-1.90,1.25,.19)
    cone('ivory_radome',1.25,1.98,.19,steps=26)
    tube('aft_shell',-1.98,-1.90,.185,'metal','nozzle')
    tube('nozzle_dark',-1.981,-1.976,.135,'dark','nozzle')
    for i,y in enumerate([1.25,.72,.18,-1.26,-1.68]):band('body_joint_'+str(i),y,.005,.19)
    for i,y in enumerate([.67,.20,-.12,-1.12]):band('inert_blue_'+str(i),y,.044,.19,'blue')
    # Long low trapezoidal mid-body wings; rear fins are short and broad.
    fins('mainwing',.186,.46,-1.22,.27,-1.16,-.03,steps=20)
    fins('tail',.183,.46,-1.93,-1.39,-1.88,-1.46,steps=16)
    for i in range(4):
        box('fairing_'+str(i),[.184,-1.21,-.018],[.204,.14,.018],'panel','details',i*90)
        box('guidance_panel_'+str(i),[.1905,.83,-.040],[.193,1.04,.040],'panel','details',i*90)
    arm.dorsal(.19,-1.16,.76)

def aim260a_public():
    tube('slim_body',-1.78,1.24,.089)
    cone('nose',1.24,1.825,.089,steps=25)
    tube('aft_ring',-1.825,-1.78,.086,'metal','nozzle')
    tube('nozzle_recess',-1.826,-1.822,.059,'dark','nozzle')
    # Public NAVAIR drawing has only aft fins; do not invent AMRAAM centre wings.
    fins('tail',.086,.22,-1.76,-1.37,-1.78,-1.52,steps=16)
    for i,(y,mat) in enumerate([(1.14,'seam'),(.55,'yellow'),(.43,'dark'),(.29,'seam'),(-.02,'brown'),(-1.36,'brown')]):
        band('identification_'+str(i),y,.028 if mat!='dark' else .042,.089,mat)
    for i in range(4):
        for j in range(2):
            y=.79+j*.16
            box(f'forward_panel_border_{i}_{j}',[.0885,y,-.023],[.091,y+.10,.023],'seam','forward_panels',i*90)
            box(f'forward_panel_inset_{i}_{j}',[.0911,y+.014,-.015],[.092,y+.086,.015],'panel','forward_panels',i*90)
    for i,y in enumerate([.08,-.62]):
        box('mount_'+str(i),[-.012,y-.025,.085],[.012,y+.025,.119],'metal','mounts')

def aim260a():
    # User supplied exhibition photograph: broad forward body, long low fins,
    # a narrower aft body and small end fins. This is an image-matched art variant.
    tube('forward_shell',-.87,.93,.15,'jatm_shell')
    # Rounder ivory nose and a visibly narrower aft section match the second user view.
    for j in range(28):
        t=(j+.5)/28;r=.15*math.sqrt(max(.0001,1-t**1.35))
        tube('rounded_nose_'+str(j),.93+.895*j/28,.93+.895*(j+1)/28,r,'jatm_nose','radome')
    tube('aft_body',-1.78,-.99,.10,'jatm_shell')
    tube('neck_ring',-.99,-.94,.108,'jatm_edge','details')
    for j in range(6):tube('shoulder_'+str(j),-.94+.07*j/6,-.94+.07*(j+1)/6,.108+.042*(j+.5)/6,'jatm_shell')
    tube('nozzle_lip',-1.825,-1.78,.098,'metal','nozzle')
    tube('nozzle_recess',-1.826,-1.822,.069,'dark','nozzle')
    for i in range(4):
        a=i*90;group='long_forward_strake_'+str(i)
        # Two-height leading profile, thick gray perimeter and charcoal face inserts.
        # The earlier single thin black trapezoid lost the photographed stepped silhouette.
        for j in range(18):
            t=(j+.5)/18;r0=.146+.144*j/18;r1=.146+.144*(j+1)/18
            front=.72-.10*t if t<.34 else .32-.14*(t-.34)/.66
            aft=-.71+.08*t
            box(f'fore_edge_{i}_{j}',[r0,aft,-.013],[r1,front,.013],'jatm_edge',group,a)
            if j not in (0,17):
                for side in [-1,1]:
                    z=.0133*side
                    box(f'fore_inset_{i}_{j}_{side}',[r0,aft+.028,z-.0004],[r1,front-.028,z+.0004],
                        'jatm_inset',group,a)
        for j in range(12):
            t=(j+.5)/12;r0=.097+.113*j/12;r1=.097+.113*(j+1)/12
            aft=-1.72+.025*t;front=-1.005-.13*t
            box(f'aft_edge_{i}_{j}',[r0,aft,-.011],[r1,front,.011],'jatm_edge','aft_strake_'+str(i),a)
            if j not in (0,11):
                for side in [-1,1]:
                    z=.0113*side
                    box(f'aft_inset_{i}_{j}_{side}',[r0,aft+.025,z-.0004],[r1,front-.025,z+.0004],
                        'jatm_inset','aft_strake_'+str(i),a)
        box('forward_root_strip_'+str(i),[.146,-.73,-.026],[.161,.74,.026],'jatm_edge','details',a)
    fins('shoulder_fin',.142,.257,-.905,-.665,-.94,-.88,'jatm_edge',steps=10)
    fins('end_fin',.097,.218,-1.80,-1.57,-1.82,-1.71,'jatm_edge',steps=10)
    # Small display-model lugs only; the external museum support loops are not missile parts.
    for i,y in enumerate([-.27,.49]):
        box('mount_'+str(i),[-.018,y-.035,.149],[.018,y+.035,.182],'jatm_edge','mounts')

def r37m():
    tube('main_body',-1.94,1.00,.19,'radome')
    cone('long_radome',1.00,2.03,.19,steps=28)
    tube('aft_ring',-2.03,-1.94,.18,'metal','nozzle')
    tube('nozzle_recess',-2.031,-2.027,.128,'dark','nozzle')
    # Exhibition photographs: small mid wings, substantially larger aft control fins.
    fins('midwing',.187,.355,-.76,-.16,-.80,-.52,'radome',steps=16)
    fins('tail',.185,.51,-1.99,-1.40,-1.96,-1.71,'radome',steps=20)
    for i,y in enumerate([1.0,.45,-.96,-1.45]):band('joint_'+str(i),y,.004,.19)
    for i in range(2):
        box('exhibit_blue_stripe_'+str(i),[.1901,-1.91,-.014],[.191,1.0,.014],'blue','markings',i*180)
        box('rectangular_panel_'+str(i),[.1902,.31,-.036],[.194,.58,.036],'metal','details',i*180)
    arm.dorsal(.19,-1.30,.63)

def b(name,lo,hi,mat='rail',group='rail',angles=(0,0,0),origin=(0,0,0)):
    mines.box(name,[n*16 for n in lo],[n*16 for n in hi],mat,group,angles,[n*16 for n in origin])

def translate(start,delta):
    for part in core.BOXES[start:]:
        for key in ('lo','hi','origin'):part[key]=(np.array(part[key])+np.array(delta)*16).tolist()

def wheel(name,x,z):
    # Game-art octagonal wheels, axis X. No simulated mechanical mechanism.
    r=.12;a=r*(math.sqrt(2)-1);cy=.40
    b(name+'_cross_y',[x-.05,cy-r,z-a],[x+.05,cy+r,z+a],'metal','wheels')
    b(name+'_cross_z',[x-.05,cy-a,z-r],[x+.05,cy+a,z+r],'metal','wheels')
    h=(r-a)/math.sqrt(2)
    for i,(sy,sz) in enumerate([(1,1),(1,-1),(-1,1),(-1,-1)]):
        yy=cy+sy*a;zz=z+sz*a
        b(name+'_corner_'+str(i),[x-.05,yy-h,zz-h],[x+.05,yy+h,zz+h],
          'metal','wheels',(45,0,0),(x,yy,zz))
    b(name+'_hub',[x-.058,cy-.034,z-.034],[x+.058,cy+.034,z+.034],'edge','wheels')

def cart(loaded=False):
    b('cart_floor',[-.44,.43,-.52],[.44,.54,.52],'rail','cart')
    for x in [-.47,.47]:
        for z in [-.36,.36]:wheel('wheel_'+str(x)+'_'+str(z),x,z)
    for z in [-.36,.36]:b('axle_'+str(z),[-.51,.375,z-.023],[.51,.425,z+.023],'metal','cart')
    for x in [-.40,.40]:b('cart_side_'+str(x),[x-.025,.54,-.5],[x+.025,.61,.5],'edge','cart')
    for z in [-.50,.50]:b('cart_end_'+str(z),[-.42,.54,z-.025],[.42,.61,z+.025],'edge','cart')
    if loaded:
        start=len(core.BOXES);mines.anchor();translate(start,(0,.54,0))
        start=len(core.BOXES);mines.sphere();translate(start,(0,1.33,0))
        # Keep the existing mine's horn/eye transforms and all its original dimensions.
        for part in core.BOXES:
            if part['material']=='shell':part['material']='mine_shell'
            if part['material']=='steel':part['material']='mine_steel'

def rail():
    for z in [-1.65,-.82,0,.82,1.65]:
        b('foot_'+str(z),[-.64,0,z-.08],[.64,.07,z+.08],'rail','feet')
        b('sleeper_'+str(z),[-.61,.07,z-.05],[.61,.14,z+.05],'edge','feet')
        for x in [-.56,.56]:b('foot_bolt_'+str(x)+'_'+str(z),[x-.025,.07,z-.025],[x+.025,.10,z+.025],'metal','feet')
    for x in [-.47,.47]:
        b('rail_bottom_'+str(x),[x-.075,.14,-1.80],[x+.075,.18,1.80],'rail','rail')
        b('rail_web_'+str(x),[x-.021,.18,-1.80],[x+.021,.24,1.80],'rail','rail')
        b('rail_top_'+str(x),[x-.057,.24,-1.80],[x+.057,.28,1.80],'metal','rail')
    b('rear_stop',[-.58,.28,-1.78],[.58,.41,-1.68],'edge','rear_stop')
    for x in [-.58,.58]:
        b('gate_post_'+str(x),[x-.035,.14,1.54],[x+.035,.50,1.63],'rail','gate_mount')
        b('hinge_pin_'+str(x),[x-.05,.42,1.55],[x+.05,.48,1.62],'metal','gate_mount')
    b('stop_gate',[-.57,.42,1.55],[.57,.49,1.62],'yellow','stop_gate')
    # Separate hinge group; static loaded/empty model, no operational animation claimed.
    b('side_box',[-.76,.14,1.02],[-.58,.42,1.40],'rail','control_box')
    b('side_box_lid',[-.77,.42,1.01],[-.57,.45,1.41],'edge','control_box')
    b('handle',[-.80,.28,1.17],[-.76,.32,1.30],'metal','control_box')

def mine_rail_empty():rail()
def mine_cart_empty():
    cart();translate(0,(0,-.28,0))
def mine_cart_loaded():
    cart(True);translate(0,(0,-.28,0))
def mine_rail_loaded():
    rail()
    for i,z in enumerate([-.78,.72]):
        start=len(core.BOXES);cart(True);translate(start,(0,0,z))
        for part in core.BOXES[start:]:
            part['name']='load_'+str(i)+'_'+part['name'];part['group']='load_'+str(i)+'_'+part['group']

EXTRA={
 'mine_rail_empty':('MINE RAIL / EMPTY','ModelMineRailEmpty'),
 'mine_rail_loaded':('MINE RAIL / TWO LOADED CARTS','ModelMineRailLoaded'),
 'mine_cart_empty':('MINE CART / EMPTY','ModelMineCartEmpty'),
 'mine_cart_loaded':('MINE CART / EXISTING CONTACT MINE','ModelMineCartLoaded'),
}

def build(stem):
    folder=OUT/stem;folder.mkdir(parents=True,exist_ok=True);core.BOXES.clear();globals()[stem]()
    exporter.OUT=folder;exporter.STEM=stem;exporter.SIZE=core.SIZE=512
    exporter.uid=lambda name:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:aam-mine-art-v1/'+stem+'/'+name))
    arm.PALETTE=PALETTE;im=arm.atlas(folder,stem)
    exporter.export_bb();exporter.export_obj()
    p=folder/(stem+'.bbmodel');data=json.loads(p.read_text())
    for e,part in zip(data['elements'],core.BOXES):e['rotation']=part.get('euler',[0,part['rotation'],0])
    title=SPECS[stem]['title'] if stem in SPECS else EXTRA[stem][0]
    data['name']=title
    p.write_text(json.dumps(data,indent=2)+'\n',encoding='utf8')
    clazz=SPECS[stem]['java'] if stem in SPECS else EXTRA[stem][1]
    mines.java_export(folder,stem,clazz)
    if len(core.BOXES)>850:
        # Java's 64 KiB method limit applies even to model-only export candidates.
        # Preserve every box/pose but emit one helper per group for large assemblies.
        jp=folder/(clazz+'.java');lines=jp.read_text().splitlines()
        declarations=[(i,ln) for i,ln in enumerate(lines) if ln.startswith('  PartDefinition ') and 'root=mesh.' not in ln]
        begin=declarations[0][0];end=next(i for i,ln in enumerate(lines) if ln.startswith('  return LayerDefinition'))
        helpers=[];calls=[]
        for index,(_,decl) in enumerate(declarations):
            group=decl.split('PartDefinition ',1)[1].split('=',1)[0]
            children=[ln for ln in lines[begin:end] if ln.startswith('  '+group+'.addOrReplaceChild')]
            helpers += [f' private static void addGroup{index}(PartDefinition root) {{',decl,*children,' }']
            calls.append(f'  addGroup{index}(root);')
        old_boxes=sum('.addBox(' in ln for ln in lines)
        lines=lines[:begin]+calls+lines[end:]
        point=next(i for i,ln in enumerate(lines) if ln.startswith(' @Override public void setupAnim'))
        lines[point:point]=helpers
        assert sum('.addBox(' in ln for ln in lines)==old_boxes==len(core.BOXES)
        jp.write_text('\n'.join(lines)+'\n',encoding='utf8')
    points=np.concatenate([core.world_points(part) for part in core.BOXES]);dims=(points.max(0)-points.min(0))/16
    ids=[e['uuid'] for e in data['elements']];children=[c for g in data['outliner'][0]['children'] for c in g['children']]
    assert len(ids)==len(set(ids))==len(children) and set(ids)==set(children)
    assert base64.b64decode(data['textures'][0]['source'].split(',',1)[1])==(folder/(stem+'.png')).read_bytes()
    verts=np.array([[float(v) for v in ln.split()[1:]] for ln in (folder/(stem+'.obj')).read_text().splitlines() if ln.startswith('v ')])
    assert np.allclose(verts,points,atol=1e-6)
    for part in core.BOXES:
        assert all(y>x for x,y in zip(part['lo'],part['hi']))
        for uv in part['faces'].values():
            assert all(0<=v<512 for v in uv)
            x,y,xx,yy=uv;assert im.crop((math.floor(x),math.floor(y),math.ceil(xx),math.ceil(yy))).getextrema()[3]==(255,255)
    if stem in ('mine_rail_loaded','mine_cart_loaded'):
        old=json.loads((ROOT/'docs/ai/assets/naval_mines/ww2_contact_mine/ww2_contact_mine.bbmodel').read_text())
        by_name={e['name']:e for e in data['elements']}
        positions=[('load_0_',(-.78,1.33)),('load_1_',(.72,1.33))] if stem=='mine_rail_loaded' else [('',(0,1.05))]
        for prefix,(z,y) in positions:
            delta=np.array([0,y,z])*16
            for e in old['elements']:
                new=by_name[prefix+e['name']]
                for key in ('from','to','origin'):assert np.allclose(new[key],np.array(e[key])+delta)
                assert np.allclose(new['rotation'],e.get('rotation',[0,0,0]))
    if stem in SPECS:
        spec=SPECS[stem];assert abs(dims[1]-spec['length'])<.002
        assert abs(dims[0]-spec['span'])<.002 and abs(dims[2]-spec['span'])<.002
        arm.preview(folder,stem,spec,im)
    else:
        assert points[:,1].min()>=-1e-7
        sheet=Image.new('RGB',(1500,1120),(18,28,37));d=ImageDraw.Draw(sheet)
        d.text((40,25),title,font=core.font(30),fill='#e2edef')
        sheet.paste(core.render(im,[1,.65,1.3],1500,680,horizontal=False),(0,85))
        sheet.paste(core.render(im,[1,0,0],900,280,horizontal=False),(0,785))
        sheet.paste(core.render(im,[0,1,0],570,280,horizontal=False),(910,785))
        d.text((40,1080),'ORIGINAL MC DECK FITTING / STATIC ART / SAME-SCALE EXISTING MINE',font=core.font(19),fill='#9fc1cc')
        sheet.save(folder/'preview.png')
    result=dict(cubes=len(ids),dimensions_xyz_blocks=dims.tolist(),positive_volume='PASS',uv_opaque='PASS',
                hierarchy='PASS',embedded_texture='PASS',obj_vertices='PASS',java_transform_roundtrip='PASS',runtime='NOT_RUN')
    (folder/'validation.json').write_text(json.dumps(result,indent=2)+'\n')
    (folder/'geometry.json').write_text(json.dumps(core.BOXES,indent=2)+'\n')
    print(stem,len(ids),dims)
    return copy.deepcopy(core.BOXES),im,result

def main():
    OUT.mkdir(parents=True,exist_ok=True);core.world_points=mines.world_points
    assets={stem:build(stem) for stem in [*SPECS,*EXTRA]}
    sheet=Image.new('RGB',(1600,1550),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((40,25),'AIR-TO-AIR MISSILES / MINECRAFT EXTERIOR MODELS',font=core.font(31),fill='#e2edef')
    d.text((40,78),'SHARED ART SCALE  /  AIM-260 DIMENSIONS PROVISIONAL  /  NO GAMEPLAY INTEGRATION',font=core.font(18),fill='#9fc1cc')
    frame=np.concatenate([core.world_points(b) for stem in SPECS for b in assets[stem][0]])
    for i,(stem,spec) in enumerate((k,v) for k,v in SPECS.items() if k!='aim260a_public'):
        core.BOXES[:]=assets[stem][0];y=130+i*465
        sheet.paste(core.render(assets[stem][1],[.65,.22,1],1600,395,framing_points=frame),(0,y+40))
        d.text((40,y),spec['title'],font=core.font(26),fill='#e2edef')
    sheet.save(OUT/'missiles.png')
    (OUT/'manifest.json').write_text(json.dumps(dict(scope='MODEL_ONLY',units_per_block=16,specifications=SPECS,
        mine_device='Original rail/carriage fitting; not a real-device engineering reproduction',
        validation={k:v[2] for k,v in assets.items()}),ensure_ascii=False,indent=2)+'\n',encoding='utf8')
    with zipfile.ZipFile(OUT/'aam_mine_models.zip','w',zipfile.ZIP_DEFLATED) as z:
        for p in sorted(OUT.rglob('*')):
            if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))

if __name__=='__main__':main()
