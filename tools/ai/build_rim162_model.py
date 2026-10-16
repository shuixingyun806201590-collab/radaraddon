"""RIM-162 visual model, editor file and orthographic preview. No weapon behavior."""
from pathlib import Path
import base64,hashlib,json,math,uuid,zipfile
import numpy as np
from PIL import Image,ImageDraw
import fleet_art_geometry as core
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/rim162_essm'
STEM='rim162_essm'
SIZE=256
PALETTE={'shell':(217,222,221),'radome':(232,230,217),'wing':(174,184,185),'seam':(112,125,130),'metal':(91,103,108),'dark':(29,35,39),'yellow':(215,176,43),'brown':(106,58,38),'panel':(190,199,200)}
def uid(name):return str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:rim162/art-v1/'+name))

def geometry():
    box,octagon=core.box,core.octagon
    # Model units: 16 per metre; public overall length and two body diameters only.
    octagon('aft_shell',-28.3,-18.7,2.032)
    octagon('motor_shell',-18.7,4.8,2.032)
    octagon('warhead_shell',4.8,8.2,2.032)
    for j in range(8):
        r=2.032-(2.032-1.6256)*(j+.5)/8
        octagon('shoulder_'+str(j),8.2+j*.35,8.2+(j+1)*.35,r)
    octagon('guidance_shell',11,20.6,1.6256)
    # Fine stepped ogive; this is game geometry, not a manufactured surface definition.
    end=3.6576*16/2
    for j in range(24):
        t=(j+.5)/24;r=1.6256*math.sqrt(1-t*t)
        octagon('radome_'+str(j),20.6+(end-20.6)*j/24,20.6+(end-20.6)*(j+1)/24,r,'radome','radome')
    octagon('yellow_band',12.1,12.55,1.638,'yellow','markings')
    octagon('brown_band',-18.6,-18.1,2.044,'brown','markings')
    for i,y in enumerate([-25.6,-4.5,4.65,11.1,20.48]):
        radius=2.045 if y<8.2 else 1.639
        octagon('joint_'+str(i),y,y+.055,radius,'seam','details')
    for i in range(4):
        a=i*90
        # Narrow long strakes, not the broad central wings of RIM-7.
        group='strake_'+str(i+1)
        for j in range(8):
            x0=1.98+j*.155;x1=x0+.155;t=(j+.5)/8
            box(f'strake_{i}_{j}',[x0,-25.5+.85*t,-.065],[x1,12.7-9.5*t,.065],'wing',group,a)
        box('strake_root_'+str(i),[1.96,-24.8,-.14],[2.12,8.4,.14],'panel',group,a)
        # Fill the root over the tapered shoulder: no wing strips suspended above the shell.
        for j in range(13):
            y0=8.2+j*.3;y1=y0+.3
            radius=2.032-(2.032-1.6256)*min(1,(y0-8.2)/2.8)
            box(f'shoulder_root_{i}_{j}',[radius-.045,y0,-.065],[2.08,y1,.065],'wing',group,a)
        group='tail_fin_'+str(i+1)
        for j in range(12):
            x0=1.98+(4.88-1.98)*j/12;x1=1.98+(4.88-1.98)*(j+1)/12;t=(j+.5)/12
            box(f'tail_{i}_{j}',[x0,-28.12+.5*t,-.085],[x1,-21.2-4.2*t,.085],'wing',group,a)
        box('fin_hinge_'+str(i),[1.97,-27.6,-.19],[2.2,-23.8,.19],'metal',group,a)
        # Small service-panel and fastener marks raised only enough to avoid z fighting.
        box('panel_'+str(i),[2.033,-12.4,-.42],[2.05,-10.7,.42],'panel','details',a)
        for j in range(3):
            box(f'fastener_{i}_{j}',[1.627,18+j*.42,-.06],[1.654,18.08+j*.42,.06],'seam','details',a)
    # Recessed aft nozzle, without an attached rocket plume in the model.
    octagon('nozzle_outer',-29.2608,-28.3,1.83,'metal','nozzle')
    octagon('nozzle_inner',-29.265,-29.24,1.32,'dark','nozzle')
    # Normalize rotation origins for batched Java export; preserve all world vertices.
    for b in core.BOXES:
        before=core.world_points(b);angle=math.radians(b['rotation']);c,s=math.cos(angle),math.sin(angle)
        inv=np.array([[c,0,-s],[0,1,0],[s,0,c]]);origin=np.array(b['origin']);shift=inv@origin-origin
        b['lo']=(np.array(b['lo'])+shift).tolist();b['hi']=(np.array(b['hi'])+shift).tolist();b['origin']=[0,0,0]
        assert np.allclose(before,core.world_points(b),atol=1e-9)

def atlas():
    im=Image.new('RGBA',(SIZE,SIZE),(0,0,0,0));draw=ImageDraw.Draw(im);cache={};cx=2;cy=2;rowh=0
    for b in core.BOXES:
        w,h,d=[round(v-u,6) for u,v in zip(b['lo'],b['hi'])];key=(b['material'],w,h,d)
        if key not in cache:
            width=math.ceil(2*(w+d));height=math.ceil(h+d)
            if cx+width+2>SIZE:cx=2;cy+=rowh+3;rowh=0
            assert cy+height+2<=SIZE,'UV atlas overflow'
            cache[key]=(cx,cy);col=PALETTE[b['material']]
            draw.rectangle((cx,cy,cx+width,cy+height),fill=(*col,255))
            if b['material']=='shell' and h>6:
                for face,(u0,v0,u1,v1) in core.uv_faces(cx,cy,w,h,d).items():
                    if face in ('up','down') or u1-u0<2:continue
                    for yy in [math.ceil(v0)+2,math.floor(v1)-2]:
                        draw.point((math.ceil(u0)+1,yy),fill=(139,150,153,255))
            cx+=width+3;rowh=max(rowh,height)
        b['uv_offset']=cache[key];b['faces']=core.uv_faces(*cache[key],w,h,d)
    im.save(OUT/f'{STEM}.png');return im


def export_bb():
    elements=[]
    for b in core.BOXES:
        elements.append(dict(name=b['name'],uuid=uid(b['name']),type='cube',
            **{'from':b['lo'],'to':b['hi']},origin=b['origin'],rotation=[0,b['rotation'],0],
            box_uv=True,uv_offset=list(b['uv_offset']),inflate=0,mirror_uv=False,
            visibility=True,export=True,color=0,
            faces={k:dict(uv=v,texture=0) for k,v in b['faces'].items()}))
    groups=[dict(name=g,uuid=uid('group/'+g),origin=[0,0,0],rotation=[0,0,0],
                 export=True,isOpen=True,visibility=True,
                 children=[uid(b['name']) for b in core.BOXES if b['group']==g])
            for g in dict.fromkeys(b['group'] for b in core.BOXES)]
    texture=base64.b64encode((OUT/f'{STEM}.png').read_bytes()).decode()
    data=dict(meta=dict(format_version='4.10',model_format='modded_entity',box_uv=True),
        name='RIM-162 ESSM - Block 1 visual reference',model_identifier=STEM,
        modded_entity_version='1.17',box_uv=True,resolution=dict(width=SIZE,height=SIZE),
        elements=elements,outliner=[dict(name=STEM,uuid=uid('root'),origin=[0,0,0],
            rotation=[0,0,0],export=True,visibility=True,children=groups)],
        textures=[dict(path=f'{STEM}.png',relative_path=f'{STEM}.png',name=f'{STEM}.png',
            uuid=uid('texture'),id='0',folder='entities',namespace='radaraddon',width=SIZE,height=SIZE,
            uv_width=SIZE,uv_height=SIZE,mode='bitmap',saved=True,source='data:image/png;base64,'+texture)],
        animations=[])
    (OUT/f'{STEM}.bbmodel').write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')

def export_obj():
    lines=['# Visual-only original Minecraft asset; nose +Y.',f'mtllib {STEM}.mtl','usemtl essm'];vi=1;ti=1
    for b in core.BOXES:
        lines.append('g '+b['group']+'_'+b['name'])
        lines+=['v '+' '.join(f'{x:.6f}' for x in p) for p in core.world_points(b)]
        for name,ids in core.FACES.items():
            u0,v0,u1,v1=b['faces'][name]
            lines += [f'vt {u/SIZE:.8f} {1-v/SIZE:.8f}' for u,v in [(u0,v1),(u1,v1),(u1,v0),(u0,v0)]]
            lines.append('f '+' '.join(f'{vi+i}/{ti+j}' for j,i in enumerate(ids)));ti+=4
        vi+=8
    (OUT/f'{STEM}.obj').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    (OUT/f'{STEM}.mtl').write_text(f'newmtl essm\nKd 1 1 1\nKa 0.2 0.2 0.2\nmap_Kd {STEM}.png\n',encoding='utf-8')

def export_java():
    lines=['package com.yourname.radaraddon.bread.client.model;','',
        'import com.mojang.blaze3d.vertex.PoseStack;','import com.mojang.blaze3d.vertex.VertexConsumer;',
        'import net.minecraft.client.model.EntityModel;','import net.minecraft.client.model.geom.ModelPart;',
        'import net.minecraft.client.model.geom.ModelLayerLocation;','import net.minecraft.client.model.geom.PartPose;',
        'import net.minecraft.client.model.geom.builders.*;','import net.minecraft.resources.ResourceLocation;',
        'import net.minecraft.world.entity.Entity;','',
        '/** Unfolded visual candidate. No weapon behavior, folding mechanics, or registration. Nose -Y. */',
        'public class ModelRim162Essm<T extends Entity> extends EntityModel<T> {',
        '    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(',
        '        new ResourceLocation("radaraddon", "rim162_essm"), "main");',
        '    private final ModelPart root;',
        '    public ModelRim162Essm(ModelPart bakedRoot) { root = bakedRoot.getChild("rim162_essm"); }',
        '    public static LayerDefinition createBodyLayer() {',
        '        MeshDefinition mesh = new MeshDefinition();',
        '        PartDefinition root = mesh.getRoot().addOrReplaceChild("rim162_essm", CubeListBuilder.create(), PartPose.ZERO);']
    groups=list(dict.fromkeys(b['group'] for b in core.BOXES))
    for group in groups:
        lines.append(f'        PartDefinition {group} = root.addOrReplaceChild("{group}", CubeListBuilder.create(), PartPose.ZERO);')
    batches={}
    for b in core.BOXES:batches.setdefault((b['group'],b['rotation']),[]).append(b)
    for (group,angle),boxes in batches.items():
        lines.append(f'        {group}.addOrReplaceChild("{group}_r{angle}", CubeListBuilder.create()')
        for b in boxes:
            x,y,z=b['lo'];xx,yy,zz=b['hi'];u,v=b['uv_offset']
            values=[x,-yy,z,xx-x,yy-y,zz-z]
            lines.append(f'            .texOffs({u}, {v}).addBox('+', '.join(core.f(n) for n in values)+', new CubeDeformation(0F))')
            # Reconstruct emitted coordinates, including six-decimal quantization.
            jx,jy,jz,w,h,d=[float(core.f(n)[:-1]) for n in values]
            recovered=dict(b,lo=[jx,-jy-h,jz],hi=[jx+w,-jy,jz+d])
            assert np.allclose(core.world_points(b),core.world_points(recovered),atol=2e-6)
        lines.append(f'            , PartPose.offsetAndRotation(0F, 0F, 0F, 0F, {core.f(math.radians(angle))}, 0F));')
    lines += ['        return LayerDefinition.create(mesh, 256, 256);','    }',
        '    @Override public void setupAnim(T entity, float a, float b, float c, float yaw, float pitch) {}',
        '    @Override public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float a) {',
        '        root.render(pose, buffer, light, overlay, r, g, b, a);','    }','}']
    (OUT/'ModelRim162Essm.java').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    return 1+len(groups)+len(batches)

def preview(im):
    sheet=Image.new('RGB',(1500,900),(18,28,37));draw=ImageDraw.Draw(sheet)
    draw.text((48,28),'RIM-162  /  ESSM',font=core.font(38),fill='#e7edef')
    draw.text((50,83),'MINECRAFT ASSET  |  BLOCK 1 VISUAL REFERENCE',font=core.font(18),fill='#9fc1cc')
    sheet.paste(core.render(im,[.8,.3,1],1500,400),(0,138))
    sheet.paste(core.render(im,[0,0,1],1110,200),(20,560))
    sheet.paste(core.render(im,[0,-1,0],310,240),(1150,540))
    draw.text((50,540),'SIDE PROFILE',font=core.font(17),fill='#9fc1cc')
    draw.text((1175,785),'AFT VIEW',font=core.font(17),fill='#9fc1cc')
    draw.line((48,830,1452,830),fill='#354b55')
    draw.text((50,850),'1 BLOCK = 1 m  |  LENGTH 3.66  |  BODY 0.254  |  FIN SPAN ~0.61 (ART ESTIMATE)',font=core.font(18),fill='#c1ced2')
    sheet.save(OUT/'preview.png')
    orth=Image.new('RGB',(1500,1050),(18,28,37));d=ImageDraw.Draw(orth)
    for i,(name,view) in enumerate([('SIDE',[0,0,1]),('TOP',[1,0,0]),('NOSE',[0,1,0]),('TAIL',[0,-1,0])]):
        x=(i%2)*750;y=(i//2)*525
        orth.paste(core.render(im,view,750,450),(x,y+45));d.text((x+25,y+12),name,font=core.font(22),fill='#c1d9e2')
    orth.save(OUT/'orthographic.png')

def validate(parts):
    data=json.loads((OUT/f'{STEM}.bbmodel').read_text())
    elements=data['elements'];ids=[e['uuid'] for e in elements]
    children=[x for g in data['outliner'][0]['children'] for x in g['children']]
    assert len(ids)==len(set(ids))==len(children) and set(ids)==set(children)
    im=Image.open(OUT/f'{STEM}.png')
    for b in core.BOXES:
        for uv in b['faces'].values():assert all(0<=v<SIZE for v in uv)
        w,h,d=np.array(b['hi'])-b['lo'];u,v=b['uv_offset']
        for yy in range(v,math.ceil(v+d+h)):
            for xx in range(u,math.ceil(u+2*w+2*d)):assert im.getpixel((xx,yy))[3]==255
    points=np.concatenate([core.world_points(b) for b in core.BOXES]);bounds=[points.min(0).tolist(),points.max(0).tolist()]
    dims=(points.max(0)-points.min(0))/16
    assert abs(dims[1]-3.6576)<.001 and abs(dims[0]-.61)<.001 and abs(dims[2]-.61)<.001
    verts=np.array([[float(n) for n in l.split()[1:]] for l in (OUT/f'{STEM}.obj').read_text().splitlines() if l.startswith('v ')])
    assert np.allclose(verts,points,atol=1e-6)
    assert base64.b64decode(data['textures'][0]['source'].split(',',1)[1])==(OUT/f'{STEM}.png').read_bytes()
    java=(OUT/'ModelRim162Essm.java').read_text();assert java.count('.addBox(')==len(elements)
    assert 'spike' not in java.lower() and 'harpoon' not in java.lower()
    report={'cuboids':len(elements),'model_parts':parts,'atlas':[SIZE,SIZE],'bounds_units':bounds,'game_metres_xyz':dims.tolist(),
        'public_dimensions':{'length_m':3.6576,'body_diameter_m':.254,'front_diameter_m':.2032},
        'fin_span_m':{'value':.61,'status':'visual art estimate; not verified official dimension'},
        'checks':'PASS: positive volumes, hierarchy, opaque UV footprints, PNG embedding, Java/OBJ geometry, size',
        'runtime':'NOT_RUN: Blockbench GUI, Minecraft, shaders; art-only asset, no registry or weapon behavior'}
    (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(report,ensure_ascii=False))

def main():
    OUT.mkdir(parents=True,exist_ok=True);core.BOXES.clear();geometry();im=atlas()
    export_bb();export_obj();parts=export_java();preview(im);validate(parts)
    (OUT/'README.md').write_text('''# RIM-162 ESSM 模型交付

依据用户发射照片制作，按窄前段的 Block 1 外形取型。保留长边条翼、四片尾舵、黄/棕识别环和尾喷口。未把RIM-7的大中翼套在本模型上；不含发射火焰实体、挂架或弹筒。

文件：rim162_essm.bbmodel（可编辑且内嵌贴图）；rim162_essm.png（256×256像素材质）；ModelRim162Essm.java（1.20.1风格实体模型候选）；OBJ/MTL（通用查看）；preview.png、orthographic.png。Java留在文档资产目录，不自动注册进游戏。

尺寸：公开长度12英尺=3.6576米，主弹体直径10英寸=0.254米，前段8英寸=0.2032米。翼尖总宽/高0.61米仅按图片的美术估值，不声称官方尺寸。外包围尺寸约3.66×0.61×0.61米。建议1格=1米，默认实体缩放1.0；不要再乘前面玛瑙模型的1.6。原始模型单位16=1格，长度约58.52单位。

坐标：Blockbench/OBJ鼻端+Y，Java鼻端-Y，模型中点在原点，四尾舵独立分组。接入时显式注册模型层及贴图，按现有fleet渲染朝向适配；无需负Y缩放。保持有厚度翼面及entityCutoutNoCull，检查双面、物品栏独立缩放和光影；不要用碰撞箱决定显示比例。本次不改气动、射程、伤害或现有jar。

参考：[美国海军ESSM Block 1资料](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168978/evolved-seasparrow-missile-block-1-essm-rim-162d/)；用户提供的发射图。官方资料用于长度/直径及前后段差异，翼面轮廓、识别环位置和尾部细节按照片美术近似，不是制造图。

复现：python tools/ai/build_rim162_model.py；Python需要Pillow/NumPy。生成器复用项目鱼叉的立方体、UV及离线光栅预览流程。验证见validation.json；预览为真实导出几何渲染，不是游戏截图。Blockbench GUI和Minecraft实机尚未验证。
''',encoding='utf-8')
    with zipfile.ZipFile(OUT/'RIM162_ESSM_MC.zip','w',zipfile.ZIP_DEFLATED) as z:
        for p in sorted(OUT.iterdir()):
            if p.suffix in ('.png','.json','.java','.bbmodel','.obj','.mtl','.md'):z.write(p,p.name)

if __name__=='__main__':main()
