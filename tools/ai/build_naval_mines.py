"""Two original Minecraft naval mine visual assets; no weapon behavior or game mutations."""
from pathlib import Path
import base64,copy,json,math,uuid,zipfile
import numpy as np
from PIL import Image,ImageDraw
import fleet_art_geometry as core
import build_rim162_model as exporter

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/naval_mines'
PALETTE={'shell':(66,76,77),'edge':(91,102,101),'horn':(112,120,114),
         'dark':(35,42,43),'metal':(112,123,120),'rust':(99,76,56),
         'olive':(91,103,66),'olive_light':(113,123,81),'yellow':(196,163,53),
         'steel':(71,83,85),'cable':(99,109,106)}

def matrix(angles):
    x,y,z=map(math.radians,angles);cx,sx=math.cos(x),math.sin(x);cy,sy=math.cos(y),math.sin(y);cz,sz=math.cos(z),math.sin(z)
    return np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])

def world_points(b):
    x,y,z=b['lo'];xx,yy,zz=b['hi'];o=np.array(b['origin'])
    p=np.array([[x,y,z],[xx,y,z],[xx,yy,z],[x,yy,z],[x,y,zz],[xx,y,zz],[xx,yy,zz],[x,yy,zz]])
    return (p-o)@matrix(b.get('euler',[0,b['rotation'],0])).T+o

def box(name,lo,hi,mat='shell',group='body',angles=(0,0,0),origin=(0,0,0)):
    core.box(name,lo,hi,mat,group,angles[1],origin);core.BOXES[-1]['euler']=list(angles)

def sphere():
    for j in range(24):
        y=-8+j*2/3;mid=y+1/3;r=math.sqrt(64-mid*mid)
        core.octagon('shell_'+str(j),y,y+2/3,r,'shell','shell')
    core.octagon('equator_flange',-.16,.16,8.12,'edge','seam')
    for i in range(12):
        a=i*30
        box('flange_bolt_'+str(i),[7.96,-.24,-.18],[8.25,.24,.18],'metal','seam',(0,a,0))
    # Eight exterior contact horns, each a separate editor group; no internal mechanism.
    for n,(tilt,azimuth) in enumerate([(48,a) for a in (0,90,180,270)]+[(108,a) for a in (45,135,225,315)],1):
        g='horn_'+str(n);angles=(tilt,azimuth,0)
        box(g+'_socket',[-.84,7.28,-.84],[.84,8.35,.84],'edge',g,angles)
        for j in range(5):
            r=.53-.055*j
            box(g+'_tip_'+str(j),[-r,8.15+j*.48,-r],[r,8.15+(j+1)*.48,r],'horn',g,angles)
        box(g+'_collar',[-.62,8.22,-.62],[.62,8.5,.62],'metal',g,angles)
    core.octagon('top_plate',7.6,8.12,1.65,'metal','lifting_eye')
    for x in [-.9,.9]:box('eye_side_'+str(x),[x-.2,8,-.25],[x+.2,10.15,.25],'edge','lifting_eye')
    box('eye_top',[-1.1,9.8,-.25],[1.1,10.2,.25],'edge','lifting_eye')
    core.octagon('lower_connector',-9.4,-7.5,1.05,'metal','tether_socket')

def anchor():
    box('anchor_base',[-7,0,-6],[7,1.4,6],'steel','anchor')
    box('anchor_weight',[-6.2,1.4,-5.2],[6.2,4.1,5.2],'shell','anchor')
    for x in [-5.6,5.6]:box('anchor_runner_'+str(x),[x-.55,0,-6.6],[x+.55,1,6.6],'edge','anchor')
    for z in [-3.8,3.8]:box('anchor_rib_'+str(z),[-6.5,3.7,z-.35],[6.5,4.4,z+.35],'edge','anchor')
    for x in [-1.1,1.1]:box('anchor_eye_'+str(x),[x-.25,4,-.25],[x+.25,6.6,.25],'metal','anchor_eye')
    box('anchor_eye_top',[-1.35,6.1,-.25],[1.35,6.6,.25],'metal','anchor_eye')

def moored():
    sphere()
    for b in core.BOXES:
        b['lo'][1]+=38;b['hi'][1]+=38;b['origin'][1]+=38
    anchor()
    box('tether',[-.13,6.4,-.13],[.13,28.7,.13],'cable','tether')
    for j in range(12):box('tether_twist_'+str(j),[-.17,7+j*1.7,-.17],[.17,7.28+j*1.7,.17],'edge','tether')

def mk62():
    # Nominal visual envelope 2.20 m; proportions vary with the real tail configuration.
    core.octagon('main_case',-7.8,8.4,2.184,'olive','case')
    for j in range(18):
        t=(j+.5)/18;r=2.184*math.sqrt(1-.95*t*t)
        core.octagon('nose_'+str(j),8.4+9*j/18,8.4+9*(j+1)/18,r,'olive','nose')
    core.octagon('nose_end',17.35,17.6,.46,'metal','nose')
    for j in range(10):
        r=1.35+(.834)*(j+.5)/10
        core.octagon('aft_taper_'+str(j),-12+4.2*j/10,-12+4.2*(j+1)/10,r,'olive','case')
    core.octagon('yellow_mark',8.4,8.82,2.195,'yellow','markings')
    for i,y in enumerate([-7.6,4.8]):core.octagon('case_joint_'+str(i),y,y+.06,2.195,'olive_light','details')
    core.octagon('tail_core',-17.6,-11.8,1.4,'steel','tail_core')
    core.octagon('tail_closed_end',-17.61,-17.3,1.42,'metal','tail_core')
    # Four packed external retarding panels, decorative configuration only.
    for i in range(4):
        a=45+i*90;g='tail_panel_'+str(i+1)
        box(g,[1.25,-17.5,-1.05],[2.3,-11.65,1.05],'olive_light',g,(0,a,0))
        box(g+'_rib',[2.3,-17.2,-.13],[2.43,-12,.13],'metal',g,(0,a,0))
        box(g+'_hinge',[1.2,-12.4,-1.14],[2.48,-11.9,1.14],'steel',g,(0,a,0))
        for j in range(6):
            x=2.28+j*.13
            box(g+'_fin_'+str(j),[x,-17.3,-.08],[x+.13,-14.4-j*.31,.08],'olive',g,(0,a,0))
    # External suspension eyes on the dorsal side. Not mounting instructions.
    for i,y in enumerate([-3.4,3.4]):
        g='suspension_'+str(i+1)
        for dy in [-.48,.48]:box(g+'_side_'+str(dy),[-.17,y+dy-.14,2.1],[.17,y+dy+.14,3.0],'metal',g)
        box(g+'_bar',[-.17,y-.62,2.8],[.17,y+.62,3.05],'metal',g)
    box('service_panel',[-.55,-1.7,2.176],[.55,.1,2.205],'olive_light','details')

def java_export(folder,stem,clazz):
    lines=['package com.yourname.radaraddon.bread.client.model;',
           'import com.mojang.blaze3d.vertex.*;','import net.minecraft.client.model.EntityModel;',
           'import net.minecraft.client.model.geom.*;','import net.minecraft.client.model.geom.builders.*;',
           'import net.minecraft.resources.ResourceLocation;','import net.minecraft.world.entity.Entity;',
           '/** Visual candidate only. No registry, damage, trigger, or deployment behavior. */',
           f'public class {clazz}<T extends Entity> extends EntityModel<T> {{',
           f' public static final ModelLayerLocation LAYER_LOCATION=new ModelLayerLocation(new ResourceLocation("radaraddon","{stem}"),"main");',
           ' private final ModelPart root;',f' public {clazz}(ModelPart baked) {{root=baked.getChild("{stem}");}}',
           ' public static LayerDefinition createBodyLayer() {', '  MeshDefinition mesh=new MeshDefinition();',
           f'  PartDefinition root=mesh.getRoot().addOrReplaceChild("{stem}",CubeListBuilder.create(),PartPose.ZERO);']
    groups=list(dict.fromkeys(b['group'] for b in core.BOXES))
    for g in groups:lines.append(f'  PartDefinition {g}=root.addOrReplaceChild("{g}",CubeListBuilder.create(),PartPose.ZERO);')
    for b in core.BOXES:
        lo=np.array(b['lo']);hi=np.array(b['hi']);o=np.array(b['origin']);angles=b.get('euler',[0,b['rotation'],0]);rx,ry,rz=np.radians(angles)*[-1,1,-1]
        vals=[lo[0]-o[0],o[1]-hi[1],lo[2]-o[2],*(hi-lo)];pose=[o[0],-o[1],o[2],rx,ry,rz];u,v=b['uv_offset']
        lines.append(f'  {b["group"]}.addOrReplaceChild("{b["name"]}",CubeListBuilder.create().texOffs({u},{v}).addBox('+','.join(core.f(n) for n in vals)+'),PartPose.offsetAndRotation('+','.join(core.f(n) for n in pose)+'));')
        # Reconstruct quantized Java transform and compare all 8 vertices with reflected BB geometry.
        q=np.array([float(core.f(n)[:-1]) for n in vals]);p=np.array([float(core.f(n)[:-1]) for n in pose]);x,y,z,w,h,d=q
        verts=np.array([[x,y,z],[x+w,y,z],[x+w,y+h,z],[x,y+h,z],[x,y,z+d],[x+w,y,z+d],[x+w,y+h,z+d],[x,y+h,z+d]])
        result=verts@matrix(np.degrees(p[3:])).T+p[:3]
        expected=core.world_points(b)*[1,-1,1]
        # Y reflection exchanges lower/upper corner indices.
        assert np.allclose(result,expected[[3,2,1,0,7,6,5,4]],atol=2e-5)
    lines+=['  return LayerDefinition.create(mesh,512,512);',' }',' @Override public void setupAnim(T e,float a,float b,float c,float yaw,float pitch) {}',
            ' @Override public void renderToBuffer(PoseStack p,VertexConsumer v,int l,int o,float r,float g,float b,float a) {root.render(p,v,l,o,r,g,b,a);}','}']
    (folder/(clazz+'.java')).write_text('\n'.join(lines)+'\n',encoding='utf-8')
    return 1+len(groups)+len(core.BOXES)

def asset(stem,clazz,make):
    core.BOXES=[];make();folder=OUT/stem;folder.mkdir(parents=True,exist_ok=True)
    exporter.OUT=folder;exporter.STEM=stem;exporter.SIZE=core.SIZE=512;exporter.PALETTE=PALETTE
    exporter.uid=lambda name:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:naval-mine-art/'+stem+'/'+name))
    im=exporter.atlas();exporter.export_bb();exporter.export_obj()
    path=folder/(stem+'.bbmodel');data=json.loads(path.read_text());data['name']=stem
    for e,b in zip(data['elements'],core.BOXES):e['rotation']=b.get('euler',[0,b['rotation'],0])
    path.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
    parts=java_export(folder,stem,clazz)
    points=np.concatenate([core.world_points(b) for b in core.BOXES]);ids=[e['uuid'] for e in data['elements']]
    children=[c for g in data['outliner'][0]['children'] for c in g['children']]
    assert len(ids)==len(set(ids))==len(children) and set(ids)==set(children)
    assert base64.b64decode(data['textures'][0]['source'].split(',',1)[1])==(folder/(stem+'.png')).read_bytes()
    verts=np.array([[float(v) for v in line.split()[1:]] for line in (folder/(stem+'.obj')).read_text().splitlines() if line.startswith('v ')])
    assert np.allclose(verts,points,atol=1e-6)
    for b in core.BOXES:
        assert np.all(np.array(b['hi'])>b['lo'])
        for face in b['faces'].values():assert all(0<=v<512 for v in face)
        w,h,d=np.array(b['hi'])-b['lo'];u,v=b['uv_offset']
        for yy in range(v,math.ceil(v+h+d)):
            for xx in range(u,math.ceil(u+2*w+2*d)):assert im.getpixel((xx,yy))[3]==255
    report={'asset':stem,'cuboids':len(ids),'java_parts':parts,'bounds_m_xyz':((points.max(0)-points.min(0))/16).tolist(),
            'checks':'PASS positive volume, hierarchy, opaque UV, embedded texture, OBJ vertices, Java reflected Euler transforms',
            'runtime':'NOT_RUN Blockbench GUI / Minecraft; visual assets only'}
    (folder/'validation.json').write_text(json.dumps(report,indent=2)+'\n')
    return copy.deepcopy(core.BOXES),im,report

def render(data,view,size,horizontal=False):
    core.BOXES=data[0];return core.render(data[1],view,*size,horizontal=horizontal)

def main():
    original=core.world_points;core.world_points=world_points
    try:
        OUT.mkdir(parents=True,exist_ok=True)
        ball=asset('ww2_contact_mine','ModelWw2ContactMine',sphere)
        base=asset('ww2_mine_anchor','ModelWw2MineAnchor',anchor)
        tether=asset('ww2_mine_moored','ModelWw2MineMoored',moored)
        air=asset('mk62_quickstrike','ModelMk62Quickstrike',mk62)
        sheet=Image.new('RGB',(1600,1200),(18,28,37));d=ImageDraw.Draw(sheet)
        d.text((48,28),'NAVAL MINES / MINECRAFT MODEL SET',font=core.font(35),fill='#e4edef')
        d.text((50,82),'WWII-STYLE CONTACT MINE  +  Mk 62 QUICKSTRIKE',font=core.font(19),fill='#9fc1cc')
        sheet.paste(render(ball,(.8,.4,1),(780,650)),(0,145))
        sheet.paste(render(tether,(.8,.3,1),(420,650)),(780,145))
        sheet.paste(render(base,(.7,.7,1),(400,360)),(1200,300))
        sheet.paste(render(air,(.8,.25,1),(1510,280),True),(45,865))
        for xy,label in [((40,135),'CONTACT / SEPARATE HORNS'),((805,135),'MOORED DISPLAY'),((1220,275),'ANCHOR'),((50,830),'Mk 62 / AIR-DROPPED MINE')]:d.text(xy,label,font=core.font(19),fill='#b2cbd3')
        sheet.save(OUT/'overview.png')
        for data in [ball,base,tether,air]:
            stem=data[2]['asset'];h=stem=='mk62_quickstrike'
            render(data,(.8,.35,1),(1400,550) if h else (900,1000),h).save(OUT/stem/'preview.png')
        orth=Image.new('RGB',(1500,1000),(18,28,37));d=ImageDraw.Draw(orth)
        for i,(label,data,view,h) in enumerate([('CONTACT / FRONT',ball,(0,0,1),False),('CONTACT / TOP',ball,(0,1,0),False),('Mk 62 / SIDE',air,(0,0,1),True),('Mk 62 / TAIL',air,(0,-1,0),False)]):
            x=i%2*750;y=i//2*500;orth.paste(render(data,view,(750,440),h),(x,y+50));d.text((x+30,y+12),label,font=core.font(22),fill='#b2cbd3')
        orth.save(OUT/'orthographic.png')
        (OUT/'manifest.json').write_text(json.dumps([v[2] for v in [ball,base,tether,air]],indent=2)+'\n')
        with zipfile.ZipFile(OUT/'Naval_Mines_MC_set.zip','w',zipfile.ZIP_DEFLATED) as z:
            for p in sorted(OUT.rglob('*')):
                if p.is_file() and p.suffix!='.zip':z.write(p,p.relative_to(OUT))
        print(json.dumps([v[2] for v in [ball,base,tether,air]]))
    finally:core.world_points=original

if __name__=='__main__':main()
