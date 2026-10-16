"""Original game art. Reuses the established opaque cuboid/UV exporter, not a real weapon design."""
from pathlib import Path
import json, math, shutil
import numpy as np
from PIL import Image, ImageDraw
import fleet_art_geometry as core
import build_rim162_model as export
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'docs/ai/assets/kh38mt'

def build():
    OUT.mkdir(parents=True,exist_ok=True)
    core.BOXES.clear()
    box,octagon=core.box,core.octagon
    # Overall envelope from public display material. Nose +Y in the editable file.
    for name,a,b in [('motor',-32,0),('charge',0,13.8),('guidance',13.8,25.6)]:
        octagon(name,a,b,2.48)
    for i in range(18):
        t=(i+.5)/18
        r=2.48*math.sqrt(1-t*t)
        octagon('nose_'+str(i),25.6+8*i/18,25.6+8*(i+1)/18,r,
                'dark' if i>=13 else 'radome','radome')
    octagon('exhaust_ring',-33.6,-32,2.16,'metal','nozzle')
    octagon('exhaust_recess',-33.6,-33.56,1.55,'dark','nozzle')
    for i,y in enumerate([-30,-13.8,0,13.8,25.5]):
        octagon('joint_'+str(i),y,y+.09,2.495,'seam','details')
    # Four broad swept main planes, plus four shorter tail controls. Cuboid strips are MC styling.
    for i in range(4):
        angle=i*90
        for j in range(18):
            a=2.42+(9.12-2.42)*j/18;b=2.42+(9.12-2.42)*(j+1)/18;t=(j+.5)/18
            box(f'wing_{i}_{j}',[a,-14.8+1.3*t,-.11],[b,1.2-11.2*t,.11],'wing','wing_'+str(i+1),angle)
        box('wing_hinge_'+str(i),[2.44,-13.6,-.22],[2.65,-2,.22],'metal','details',angle)
        for j in range(12):
            a=2.42+(6.1-2.42)*j/12;b=2.42+(6.1-2.42)*(j+1)/12;t=(j+.5)/12
            box(f'tail_{i}_{j}',[a,-31.5+.8*t,-.12],[b,-23.5-4.5*t,.12],'wing','tail_'+str(i+1),angle)
        box('tail_hinge_'+str(i),[2.45,-30.5,-.23],[2.69,-25,.23],'metal','details',angle)
        box('service_panel_'+str(i),[2.481,17,-.8],[2.51,20.5,.8],'panel','details',angle)
        box('guidance_index_'+str(i),[2.482,21.2,-.055],[2.51,24.5,.055],'seam','details',angle)
    # Dorsal cable fairing and two small mounting lugs join the existing regular pylon.
    box('dorsal_conduit',[-.22,-21,2.4],[.22,14,2.68],'panel','details')
    for i,y in enumerate([-10,10]):
        box('lug_'+str(i),[-.32,y-.6,2.45],[.32,y+.6,3.0],'metal','details')
    # Preserve world geometry when moving each octagonal bevel origin to the root.
    for b in core.BOXES:
        before=core.world_points(b);a=math.radians(b['rotation']);c,s=math.cos(a),math.sin(a)
        inv=np.array([[c,0,-s],[0,1,0],[s,0,c]]);origin=np.array(b['origin']);shift=inv@origin-origin
        b['lo']=(np.array(b['lo'])+shift).tolist();b['hi']=(np.array(b['hi'])+shift).tolist();b['origin']=[0,0,0]
        assert np.allclose(before,core.world_points(b),atol=1e-9)
    export.OUT=OUT;export.STEM='kh38mt'
    export.PALETTE.update(shell=(211,218,216),radome=(193,204,201),wing=(160,175,174),metal=(82,96,100),seam=(103,118,121),panel=(181,193,191),dark=(27,43,47))
    im=export.atlas()
    # The ESSM exporter stamps one-pixel fastener dots on long shell faces. Kh-38 uses
    # clean bands/strips instead: repaint shell UV islands with their base material.
    draw=ImageDraw.Draw(im)
    for b in core.BOXES:
        if b['material']!='shell':continue
        w,h,d=[v-u for u,v in zip(b['lo'],b['hi'])];u,v=b['uv_offset']
        draw.rectangle((u,v,u+math.ceil(2*(w+d)),v+math.ceil(h+d)),fill=(*export.PALETTE['shell'],255))
    im.save(OUT/'kh38mt.png')
    export.export_bb();export.export_obj();export.export_java()
    bb=json.loads((OUT/'kh38mt.bbmodel').read_text())
    bb['name']='Kh-38MT / imaging infrared AGM';(OUT/'kh38mt.bbmodel').write_text(json.dumps(bb,indent=2)+'\n')
    java=(OUT/'ModelRim162Essm.java').read_text()
    java=java.replace('com.yourname.radaraddon.bread.client.model','com.yourname.radaraddon.fleet.client.model')
    java=java.replace('ModelRim162Essm','ModelKh38mt').replace('rim162_essm','kh38mt')
    java=java.replace('"radaraddon", "kh38mt"','"radaraddon", "fleet/kh38mt"')
    java=java.replace('extends EntityModel<T> {','extends EntityModel<T> implements com.yourname.radaraddon.fleet.client.FleetGeometry {')
    java=java.replace('    private final ModelPart root;','    private final ModelPart root;\n    @Override public ModelPart fleetRoot() { return root; }')
    java=java.replace('Unfolded visual candidate. No weapon behavior, folding mechanics, or registration. Nose -Y.','Kh-38MT original Minecraft geometry. 16 units per reference metre; nose -Y.')
    (OUT/'ModelRim162Essm.java').unlink()
    (ROOT/'src/main/java/com/yourname/radaraddon/fleet/client/model/ModelKh38mt.java').write_text(java,encoding='utf-8')
    shutil.copyfile(OUT/'kh38mt.png',ROOT/'src/main/resources/assets/radaraddon/textures/fleet/kh38mt.png')
    points=np.concatenate([core.world_points(b) for b in core.BOXES]);dims=(points.max(0)-points.min(0))/16
    assert np.allclose(dims,[1.14,4.2,1.14],atol=1e-6),dims
    for b in core.BOXES:
        for uv in b['faces'].values():assert all(0<=v<export.SIZE for v in uv)
        for u0,v0,u1,v1 in b['faces'].values():
            for a in [.01,.5,.99]:
                for t in [.01,.5,.99]:assert im.getpixel((int(u0+(u1-u0)*a),int(v0+(v1-v0)*t)))[3]==255
    sheet=Image.new('RGB',(1500,900),(18,28,37));d=ImageDraw.Draw(sheet)
    d.text((45,25),'Kh-38MT  /  IMAGING INFRARED AGM',font=core.font(34),fill='#e7edef')
    d.text((46,77),'ORIGINAL MINECRAFT MODEL  |  REGULAR PYLON COMPATIBLE',font=core.font(18),fill='#9fc1cc')
    sheet.paste(core.render(im,[.75,.3,1],1500,395),(0,130))
    sheet.paste(core.render(im,[0,0,1],1100,235),(10,555));sheet.paste(core.render(im,[0,-1,0],350,260),(1140,530))
    d.text((45,535),'SIDE PROFILE',font=core.font(18),fill='#9fc1cc')
    d.text((45,840),'REFERENCE: LENGTH 4.20 m | BODY 0.31 m | SPAN 1.14 m | 16 MODEL UNITS = 1 BLOCK',font=core.font(18),fill='#d5e0e3')
    sheet.save(OUT/'preview.png')
    (OUT/'geometry.json').write_text(json.dumps(core.BOXES,indent=2)+'\n')
    (OUT/'validation.json').write_text(json.dumps(dict(cuboids=len(core.BOXES),dimensions_xyz=dims.tolist(),uv='six faces opaque',minecraft_runtime='NOT_RUN'),indent=2)+'\n')
    print('PASS Kh-38 geometry / opaque UV:',len(core.BOXES),'cubes;',dims,'blocks')
if __name__=='__main__':build()
