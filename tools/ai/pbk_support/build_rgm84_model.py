"""Build an original, visual-only Minecraft Harpoon asset; never edits game assets.

Python + Pillow + NumPy. Output: docs/ai/assets/rgm84_harpoon/.
Geometry is shared by the Blockbench, OBJ, Java and raster previews.
"""
from pathlib import Path
import base64
import hashlib
import json
import math
import uuid

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/ai/assets/rgm84_harpoon"
SIZE = 256
BOXES = []
PALETTE = {
    "shell": (216, 223, 219), "radome": (235, 235, 220),
    "wing": (207, 215, 212), "seam": (123, 137, 139),
    "black": (36, 43, 46), "metal": (89, 105, 110),
    "dark": (24, 32, 37), "blue": (67, 133, 166),
    "yellow": (204, 175, 77), "booster": (186, 197, 195),
}


def uid(name):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "radaraddon:rgm84/v1/" + name))


def box(name, lo, hi, material="shell", group="airframe", rotation=0, origin=None):
    assert all(b > a for a, b in zip(lo, hi)), name
    BOXES.append(dict(name=name, lo=list(lo), hi=list(hi), material=material,
                      group=group, rotation=rotation, origin=list(origin or [0, 0, 0])))


def octagon(name, y0, y1, r, material="shell", group="airframe"):
    """Six intersecting cuboids yield an octagonal silhouette (no curved meshes)."""
    a = r * (math.sqrt(2) - 1)
    box(name + "_cross_x", [-r, y0, -a], [r, y1, a], material, group)
    box(name + "_cross_z", [-a, y0, -r], [a, y1, r], material, group)
    h = (r - a) / math.sqrt(2)
    for n, (sx, sz) in enumerate([(1, 1), (1, -1), (-1, 1), (-1, -1)]):
        x, z = sx * a, sz * a
        box(name + f"_bevel_{n}", [x-h, y0, z-h], [x+h, y1, z+h],
            material, group, 45, [x, 0, z])


def geometry():
    # Stylized art coordinates only: nose +Y, aft -Y, underside -Z.
    octagon("fuselage_aft", -23, -5, 3)
    octagon("fuselage_forward", -5, 19.5, 3)
    octagon("black_identification_band", 19.5, 22, 3.015, "black")
    octagon("forward_collar", 22, 26.5, 3)
    for n, (y0, y1, r) in enumerate([(26.5,30,2.85),(30,33,2.45),
                                    (33,35.5,1.9),(35.5,37.2,1.25),(37.2,38,0.6)]):
        octagon(f"radome_{n}", y0, y1, r, "radome", "radome")
    # Crossed swept mid-body wings, built as stepped cuboid bands.
    for i in range(4):
        for j, (x0,x1,y0,y1) in enumerate([(2.65,4.0,-7,9), (4,5.5,-7,5),
                                           (5.5,7,-6.5,1), (7,8.2,-6,-2.4)]):
            box(f"main_wing_{i}_{j}", [x0,y0,-0.22],[x1,y1,0.22],
                "wing", "main_wings", i*90)
        for j, (x0,x1,y0,y1) in enumerate([(2.7,4.2,-22,-14), (4.2,5.8,-22,-17),
                                           (5.8,6.6,-21.5,-19)]):
            box(f"tail_fin_{i}_{j}",[x0,y0,-0.2],[x1,y1,0.2],
                "wing","tail_fins",i*90)
    # Ventral inlet: separate dark mouth and surrounding lips, not a hollow engine.
    box("intake_body",[-1.45,-16,-4.05],[1.45,-7,-2.65],"shell","details")
    box("intake_mouth",[-1.05,-7.05,-3.9],[1.05,-6.7,-3.15],"dark","details")
    box("intake_lip",[-1.5,-7.2,-4.15],[1.5,-6.6,-3.9],"metal","details")
    box("ventral_fairing",[-0.65,-20,-3.5],[0.65,-16,-2.8],"shell","details")
    # Very small inspection marks and restrained collars, not photorealistic noise.
    box("port_blue_mark",[3.005,10,-0.6],[3.045,11.7,0.6],"blue","details")
    box("starboard_blue_mark",[-3.045,10,-0.6],[-3.005,11.7,0.6],"blue","details")
    octagon("separation_collar",-24.5,-23,2.8,"metal","booster")
    octagon("booster_shell",-35.5,-24.5,2.65,"booster","booster")
    octagon("booster_aft_collar",-37,-35.5,2.45,"metal","booster")
    octagon("booster_nozzle",-38,-37,1.8,"dark","booster")
    for i in range(4):
        for j,(x0,x1,y0,y1) in enumerate([(2.45,4.2,-36.5,-31),(4.2,5.3,-36.5,-34)]):
            box(f"booster_fin_{i}_{j}",[x0,y0,-0.18],[x1,y1,0.18],
                "booster","booster",i*90)


def uv_faces(u,v,w,h,d):
    return {
        "east":[u,v+d,u+d,v+d+h],
        "north":[u+d,v+d,u+d+w,v+d+h],
        "west":[u+d+w,v+d,u+2*d+w,v+d+h],
        "south":[u+2*d+w,v+d,u+2*d+2*w,v+d+h],
        "up":[u+d,v,u+d+w,v+d],
        "down":[u+d+w,v,u+d+2*w,v+d],
    }


def atlas():
    im=Image.new("RGBA",(SIZE,SIZE),(0,0,0,0));draw=ImageDraw.Draw(im)
    cache={};cx=2;cy=2;rowh=0
    for b in BOXES:
        w,h,d=[round(z-a,5) for a,z in zip(b['lo'],b['hi'])]
        key=(b['material'],w,h,d)
        if key not in cache:
            width=math.ceil(2*(w+d));height=math.ceil(h+d)
            if cx+width+2>SIZE:cx=2;cy+=rowh+3;rowh=0
            if cy+height+2>SIZE:raise ValueError("UV atlas overflow")
            cache[key]=(cx,cy);color=PALETTE[b['material']]
            draw.rectangle([cx,cy,cx+width,cy+height],fill=(*color,255))
            # Sparse one-pixel panel marks; leave radome/black rings clean.
            if b['material'] in ('shell','booster') and h>=10:
                shade=tuple(max(0,c-15) for c in color)
                for face in uv_faces(cx,cy,w,h,d).values():
                    x0,y0,x1,y1=face
                    if x1-x0>=2 and y1-y0>12:
                        draw.line([(math.ceil(x0),round(y0+3)),(math.floor(x1)-1,round(y0+3))],fill=(*shade,255))
            cx+=width+3;rowh=max(rowh,height)
        b['uv_offset']=cache[key];b['faces']=uv_faces(*cache[key],w,h,d)
    im.save(OUT/'rgm84_harpoon.png')
    return im


def world_points(b):
    x0,y0,z0=b['lo'];x1,y1,z1=b['hi']
    points=np.array([[x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],
                     [x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]],float)
    angle=math.radians(b['rotation']);c,s=math.cos(angle),math.sin(angle)
    rot=np.array([[c,0,s],[0,1,0],[-s,0,c]])
    return (points-np.array(b['origin']))@rot.T+np.array(b['origin'])


FACES={"north":[1,0,3,2],"south":[4,5,6,7],"east":[5,1,2,6],
       "west":[0,4,7,3],"up":[3,7,6,2],"down":[0,1,5,4]}


def export_bb():
    elements=[]
    for b in BOXES:
        elements.append(dict(name=b['name'],uuid=uid(b['name']),type="cube",
            **{'from':b['lo'],'to':b['hi']},origin=b['origin'],rotation=[0,b['rotation'],0],
            box_uv=True,uv_offset=list(b['uv_offset']),inflate=0,mirror_uv=False,
            visibility=True,export=True,color=0,
            faces={k:dict(uv=v,texture=0) for k,v in b['faces'].items()}))
    groups=[]
    for g in dict.fromkeys(b['group'] for b in BOXES):
        groups.append(dict(name=g,uuid=uid('group/'+g),origin=[0,0,0],rotation=[0,0,0],
                           export=True,isOpen=True,visibility=True,
                           children=[uid(b['name']) for b in BOXES if b['group']==g]))
    tex=base64.b64encode((OUT/'rgm84_harpoon.png').read_bytes()).decode()
    data=dict(meta=dict(format_version="4.10",model_format="modded_entity",box_uv=True),
        name="RGM-84 Harpoon - launch configuration",model_identifier="rgm84_harpoon",
        modded_entity_version="1.17",box_uv=True,resolution=dict(width=SIZE,height=SIZE),
        elements=elements,outliner=[dict(name="harpoon",uuid=uid('root'),origin=[0,0,0],
                                        rotation=[0,0,0],export=True,visibility=True,children=groups)],
        textures=[dict(path="rgm84_harpoon.png",relative_path="rgm84_harpoon.png",
                       name="rgm84_harpoon.png",uuid=uid('texture'),id="0",folder="entities",
                       namespace="radaraddon",width=SIZE,height=SIZE,uv_width=SIZE,uv_height=SIZE,
                       mode="bitmap",saved=True,source="data:image/png;base64,"+tex)],animations=[])
    (OUT/'rgm84_harpoon.bbmodel').write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


def export_obj():
    lines=['# Original game-art asset. Nose +Y. No real-world engineering scale.',
           'mtllib rgm84_harpoon.mtl','usemtl harpoon'];vi=1;ti=1
    for b in BOXES:
        pts=world_points(b);lines.append('g '+b['group']+'_'+b['name'])
        for v in pts:lines.append('v '+' '.join(f'{x:.6f}' for x in v))
        for name,idx in FACES.items():
            u0,v0,u1,v1=b['faces'][name]
            for u,v in [(u0,v1),(u1,v1),(u1,v0),(u0,v0)]:
                lines.append(f'vt {u/SIZE:.8f} {1-v/SIZE:.8f}')
            lines.append('f '+' '.join(f'{vi+i}/{ti+j}' for j,i in enumerate(idx)))
            ti+=4
        vi+=8
    (OUT/'rgm84_harpoon.obj').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    (OUT/'rgm84_harpoon.mtl').write_text('newmtl harpoon\nKd 1 1 1\nKa 0.2 0.2 0.2\nmap_Kd rgm84_harpoon.png\n',encoding='utf-8')


def f(x):
    return f'{x:.6f}F'


def export_java():
    lines=['package com.yourname.radaraddon.bread.client.model;','',
      'import com.mojang.blaze3d.vertex.PoseStack;', 'import com.mojang.blaze3d.vertex.VertexConsumer;',
      'import net.minecraft.client.model.EntityModel;', 'import net.minecraft.client.model.geom.ModelPart;',
      'import net.minecraft.client.model.geom.ModelLayerLocation;',
      'import net.minecraft.client.model.geom.PartPose;', 'import net.minecraft.client.model.geom.builders.*;',
      'import net.minecraft.resources.ResourceLocation;', 'import net.minecraft.world.entity.Entity;', '',
      '/** Visual-only model candidate; register/bake explicitly before use. Nose is local -Y. */',
      'public class ModelRgm84Harpoon<T extends Entity> extends EntityModel<T> {',
      '    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(',
      '        new ResourceLocation("radaraddon", "rgm84_harpoon"), "main");',
      '    private final ModelPart harpoon;', '    private final ModelPart booster;',
      '    public ModelRgm84Harpoon(ModelPart root) {',
      '        harpoon = root.getChild("harpoon"); booster = harpoon.getChild("booster");','    }',
      '    public void setBoosterVisible(boolean visible) { booster.visible = visible; }',
      '    public static LayerDefinition createBodyLayer() {',
      '        MeshDefinition mesh = new MeshDefinition();',
      '        PartDefinition root = mesh.getRoot().addOrReplaceChild("harpoon", CubeListBuilder.create(), PartPose.ZERO);']
    for g in dict.fromkeys(b['group'] for b in BOXES):
        lines.append(f'        PartDefinition {g} = root.addOrReplaceChild("{g}", CubeListBuilder.create(), PartPose.ZERO);')
    for b in BOXES:
        x,y,z=b['lo'];xx,yy,zz=b['hi'];ox,oy,oz=b['origin'];u,v=b['uv_offset']
        local=[x-ox,-yy+oy,z-oz,xx-x,yy-y,zz-z]
        lines.append(f'        {b["group"]}.addOrReplaceChild("{b["name"]}", CubeListBuilder.create().texOffs({u}, {v})')
        lines.append('            .addBox('+', '.join(f(n) for n in local)+', new CubeDeformation(0F)),')
        lines.append('            PartPose.offsetAndRotation('+', '.join(f(n) for n in [ox,-oy,oz,0,math.radians(b['rotation']),0])+'));')
    lines+=['        return LayerDefinition.create(mesh, 256, 256);','    }',
      '    @Override public void setupAnim(T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {}',
      '    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {',
      '        harpoon.render(pose, buffer, light, overlay, r, g, b, a);','    }','}']
    (OUT/'ModelRgm84Harpoon.java').write_text('\n'.join(lines)+'\n',encoding='utf-8')


def render(im, view, width, height, booster=True):
    # Orthographic z-buffer, actual exported geometry and UV atlas. No generated mockup.
    direction=np.array(view,dtype=float);direction/=np.linalg.norm(direction)
    preferred=np.array([0.,1.,0.])
    if abs(np.dot(preferred,direction))>.95:preferred=np.array([0.,0.,1.])
    right=np.cross(preferred,direction);right/=np.linalg.norm(right)
    up=np.cross(direction,right)
    # Place the long axis left-to-right for side/oblique plates.
    if abs(direction[1])<.95:right,up=up,-right
    basis=np.stack([right,up,direction]);active=[b for b in BOXES if booster or b['group']!='booster']
    pts=np.concatenate([world_points(b)@basis.T for b in active]);lo=pts.min(0);hi=pts.max(0)
    scale=min((width-80)/(hi[0]-lo[0]),(height-75)/(hi[1]-lo[1]));center=(hi+lo)/2
    pixels=np.zeros((height,width,3),dtype=np.uint8)
    for yy in range(height):pixels[yy,:,:]=[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]
    depth=np.full((height,width),-np.inf);tex=np.asarray(im)
    light=np.array([-.45,.7,1.]);light/=np.linalg.norm(light)
    for b in active:
        wp=world_points(b);p=wp@basis.T;p[:,:2]=(p[:,:2]-center[:2])*[scale,-scale]+[width/2,height/2]
        for face,ids in FACES.items():
            verts=p[ids];normal=np.cross(wp[ids[1]]-wp[ids[0]],wp[ids[2]]-wp[ids[0]])
            normal/=np.linalg.norm(normal)
            if np.dot(normal,direction)<=0:continue
            shade=.62+.38*max(0,np.dot(normal,light))
            u0,v0,u1,v1=b['faces'][face];uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])
            for ids3 in [(0,1,2),(0,2,3)]:
                t=verts[list(ids3)];tu=uv[list(ids3)]
                x0=max(0,int(np.floor(t[:,0].min())));x1=min(width-1,int(np.ceil(t[:,0].max())))
                y0=max(0,int(np.floor(t[:,1].min())));y1=min(height-1,int(np.ceil(t[:,1].max())))
                if x0>x1 or y0>y1:continue
                den=(t[1,1]-t[2,1])*(t[0,0]-t[2,0])+(t[2,0]-t[1,0])*(t[0,1]-t[2,1])
                if abs(den)<1e-9:continue
                yy,xx=np.mgrid[y0:y1+1,x0:x1+1];xx=xx+.5;yy=yy+.5
                w0=((t[1,1]-t[2,1])*(xx-t[2,0])+(t[2,0]-t[1,0])*(yy-t[2,1]))/den
                w1=((t[2,1]-t[0,1])*(xx-t[2,0])+(t[0,0]-t[2,0])*(yy-t[2,1]))/den;w2=1-w0-w1
                z=w0*t[0,2]+w1*t[1,2]+w2*t[2,2]
                mask=(w0>=-1e-7)&(w1>=-1e-7)&(w2>=-1e-7)&(z>depth[y0:y1+1,x0:x1+1]+1e-7)
                u=np.clip((w0*tu[0,0]+w1*tu[1,0]+w2*tu[2,0]).astype(int),0,SIZE-1)
                v=np.clip((w0*tu[0,1]+w1*tu[1,1]+w2*tu[2,1]).astype(int),0,SIZE-1)
                color=tex[v,u];mask &=color[:,:,3]>0
                pixels[y0:y1+1,x0:x1+1][mask]=(color[:,:,:3]*shade).astype(np.uint8)[mask]
                depth[y0:y1+1,x0:x1+1][mask]=z[mask]
    return Image.fromarray(pixels)


def font(size):
    for name in ['C:/Windows/Fonts/segoeui.ttf','C:/Windows/Fonts/arial.ttf']:
        if Path(name).exists():return ImageFont.truetype(name,size)
    return ImageFont.load_default()


def previews(im):
    hero=render(im,[.85,.32,1],1500,690)
    canvas=Image.new('RGB',(1500,880),(18,28,37));canvas.paste(hero,(0,115));d=ImageDraw.Draw(canvas)
    d.text((48,28),'RGM-84  /  HARPOON',font=font(38),fill='#e6e9e4')
    d.text((50,80),'MINECRAFT MODEL   •   SHIP-LAUNCH CONFIGURATION',font=font(16),fill='#82b8c9')
    d.line((48,815,1452,815),fill='#30434e',width=1)
    d.text((50,835),f'{len(BOXES)} CUBOIDS    /    256 × 256 PIXEL ATLAS    /    EDITABLE BOOSTER GROUP',font=font(16),fill='#99aab4')
    canvas.save(OUT/'preview.png')
    views=[('PORT',[1,0,0]),('STARBOARD',[-1,0,0]),('TOP',[0,0,1]),
           ('UNDERSIDE',[0,0,-1]),('NOSE',[0,1,0]),('AFT',[0,-1,0])]
    sheet=Image.new('RGB',(1500,1020),(18,28,37));d=ImageDraw.Draw(sheet)
    for i,(name,direction) in enumerate(views):
        x=(i%2)*750;y=(i//2)*340;sheet.paste(render(im,direction,750,300),(x,y+35))
        d.text((x+25,y+8),name,font=font(18),fill='#a5c8d2')
    sheet.save(OUT/'orthographic.png')
    render(im,[.85,.32,1],1500,550,booster=False).save(OUT/'cruise_preview.png')


def validate():
    data=json.loads((OUT/'rgm84_harpoon.bbmodel').read_text(encoding='utf-8'))
    ids={b['uuid'] for b in data['elements']};assert len(ids)==len(BOXES)
    children=[x for g in data['outliner'][0]['children'] for x in g['children']]
    assert len(children)==len(set(children))==len(ids) and set(children)==ids
    assert len([b for b in BOXES if b['group']=='booster'])>0
    assert all(0<=n<=SIZE for b in BOXES for uv in b['faces'].values() for n in uv)
    assert set(Image.open(OUT/'rgm84_harpoon.png').getchannel('A').getextrema())=={0,255}
    java=(OUT/'ModelRgm84Harpoon.java').read_text(encoding='utf-8')
    assert java.count('.addBox(')==len(BOXES)
    assert all(math.isfinite(x) for b in BOXES for x in world_points(b).flat)
    # The +Y editor model is reflected across Y for Minecraft's ModelPart coordinates.
    pts=np.concatenate([world_points(b) for b in BOXES]);bounds=[pts.min(0).tolist(),pts.max(0).tolist()]
    files=['rgm84_harpoon.bbmodel','rgm84_harpoon.png','rgm84_harpoon.obj','rgm84_harpoon.mtl','ModelRgm84Harpoon.java']
    report=dict(date='2026-10-15',cuboids=len(BOXES),texture_size=[SIZE,SIZE],bounds=bounds,
                groups=list(dict.fromkeys(b['group'] for b in BOXES)),
                checks='PASS: unique IDs, hierarchy coverage, finite geometry, UV bounds, binary alpha, Java box count',
                limitations=['Blockbench GUI import not yet verified','Minecraft rendering not yet verified',
                             'Visual interpretation, not an exact reconstruction or physical specification'],
                sha256={n:hashlib.sha256((OUT/n).read_bytes()).hexdigest() for n in files})
    (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(report,indent=2))


def main():
    OUT.mkdir(parents=True,exist_ok=True);geometry();im=atlas()
    export_bb();export_obj();export_java();previews(im);validate()


if __name__=='__main__':main()
