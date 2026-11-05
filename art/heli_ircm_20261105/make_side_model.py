"""Compact Russian-inspired lateral-window module; original game geometry only."""
import base64,json,math
import numpy as np
from PIL import Image,ImageDraw
import make_model as art
from export_glb import export_glb

NAME='heli_ircm_lateral';CENTER=(0,.25,0)
SAND=['#454b3a','#636b50','#858b69','#a2a789']
OPTIC=['#202f35','#344c50','#516c6b','#8caaa2']

def paint(style,w,h,p):
    if not style.startswith('ru_'):return art.paint(style,w,h,p)
    ramp=OPTIC if style=='ru_window' else SAND
    im=Image.new('RGBA',(w,h),ramp[2]);d=ImageDraw.Draw(im)
    if style=='ru_window':
        d.rectangle((0,0,w-1,h-1),fill=OPTIC[1])
        if w>3 and h>4:
            d.rectangle((1,1,w-2,h-2),fill=OPTIC[2])
            d.line((1,1,max(1,w//2),1),fill=OPTIC[3])
            d.line((w-2,h//2,w-2,h-2),fill=OPTIC[0])
    elif style=='ru_service' and w>5 and h>4:
        d.line((1,1,w-2,1),fill=SAND[1]);d.line((1,1,1,h-2),fill=SAND[1])
        d.line((1,h-1,w-2,h-1),fill=SAND[3]);d.point((w-3,h//2),fill=SAND[0])
    elif style=='ru_lid' and w>5 and h>5:
        # A few retaining points, rather than a bright outline on every facet.
        for x,y in [(2,2),(w-3,2),(2,h-3),(w-3,h-3)]:d.point((x,y),fill=SAND[0])
    return im

class Atlas(art.ArtAtlas):
    def tile(self,style,w,h):
        if style in ('ru_window','ru_service'):w*=2;h*=2
        return super().tile(style,w,h)

def loft(m,name,levels,parent,style,cap=None):
    vs=[[r*math.cos(math.pi/8+k*math.pi/4),y,r*math.sin(math.pi/8+k*math.pi/4)] for y,r in levels for k in range(8)]
    n=len(levels);fs=[list(reversed(range(8))),list(range((n-1)*8,n*8))]
    fs += [[j*8+k,j*8+(k+1)%8,(j+1)*8+(k+1)%8,(j+1)*8+k] for j in range(n-1) for k in range(8)]
    return art.parts.mesh(m,name,vs,fs,parent,style,cap)

def geometry(mounted=False):
    art.shared.paint=paint
    m=art.shared.Model();m.atlas=Atlas();root=m.group('lateral_fixed')
    # Short upper socket shares the original twin eye interface. Caps are fixed.
    loft(m,'upper_mount_cap',[(.465,.33),(.49,.36),(.515,.36),(.532,.26)],root,'ru_shell','ru_lid')
    m.box('upper_spine',(-.11,.50,-.39),(.11,.544,.39),root,'ru_shell')
    # Keep the established eye hole dimensions and rail compatibility for this art set.
    art.mounts(m,root,foot_y=.544)
    # Center axle joins both covers. Window drum rotates inside, no floating lower cap.
    art.parts.octagon(m,'central_spindle',(0,.245,0),.09,.53,'y',root,'steel','steel')
    loft(m,'lower_guard_cap',[(-.095,.20),(-.065,.32),(-.01,.36),(.025,.36),(.045,.33)],root,'ru_shell','ru_lid')
    art.parts.octagon(m,'upper_rotation_seal',(0,.457,0),.29,.016,'y',root,'rubber','rubber')
    art.parts.octagon(m,'lower_rotation_seal',(0,.053,0),.29,.016,'y',root,'rubber','rubber')
    drum=m.group('lateral_window_drum',root,CENTER)
    loft(m,'window_barrel',[(.061,.295),(.10,.315),(.40,.315),(.449,.295)],drum,'head','head')
    # Eight real shallow, inset window panels. Tangent placement follows each facet.
    # Texture has no transparency sorting and no emissive beam; border is frame geometry.
    radius=.315*math.cos(math.pi/8)
    for i in range(8):
        angle=i*45.0
        g=m.group(f'window_station_{i}',drum,(0,.25,0),rotation=(0,angle,0))
        m.box(f'window_gasket_{i}',(-.108,.114,-radius-.012),(.108,.388,-radius+.003),g,'rubber')
        m.box(f'window_glass_{i}',(-.089,.134,-radius-.017),(.089,.369,-radius-.012),g,'ru_window')
    # Rear fixed connector, supported only by upper cap, clear of rotating drum.
    m.box('rear_connector',(-.105,.49,.31),(.105,.57,.41),root,'ru_service')
    if mounted:art.mounting_example(m,root)
    name=NAME+('_mounted' if mounted else '')
    d=m.data(name)
    art.rig.clip(d,'lateral_sweep',6,{'lateral_window_drum':{'rotation':art.rig.smooth_samples([0,0,0],[0,360,0],0,6,96)}})['loop']='loop'
    d['credit']='Original faceted game-art interpretation of Russian helicopter IRCM exterior. Lateral coverage is user-requested game intent, not measured real equipment capability.'
    return m,d

def main():
    art.setup();m,d=geometry();mm,dm=geometry(True);tex=mm.atlas.image
    png=NAME+'.png';tex.save(art.OUT/png);src='data:image/png;base64,'+base64.b64encode((art.OUT/png).read_bytes()).decode()
    for data in [d,dm]:
        data['textures'][0].update(name=png,path=png,relative_path=png,source=src)
        (art.OUT/(data['name']+'.bbmodel')).write_text(json.dumps(data,ensure_ascii=False,indent=2))
        export_glb(data,art.OUT/(data['name']+'.glb'),tex)
    (art.OUT/'lateral_atlas_regions.json').write_text(json.dumps(mm.atlas.regions,indent=2))
    art.caption(art.shared.render(d,tex,[-1,.28,-1.4],(1200,1000)),'侧向窗带型','上下固定护罩 · 八面光学窗 · 紧凑顶部挂点').save(art.OUT/'lateral_preview_flat.png')
    art.caption(art.shared.render(dm,tex,[-1,.28,-1.4],(1200,1000)),'侧向窗带型 / 挂载示意','短挂点与原球头款共用接口尺寸；未接入游戏').save(art.OUT/'lateral_mounted.png')
    bounds=np.array([[x,y,z] for x in [-.43,.43] for y in [-.12,.85] for z in [-.53,.53]])*16
    sheet=Image.new('RGB',(1800,1396),'#dce3e6')
    for i,(v,title) in enumerate([([-1,.25,-1.3],'前侧'),([-1,0,0],'侧面'),([0,-1,.01],'底部'),([0,1,.01],'顶部')]):
        sheet.paste(art.caption(art.shared.render(d,tex,v,(900,600),bounds=bounds),title,'同一份 BB 几何与像素贴图'),((i%2)*900,(i//2)*698))
    sheet.save(art.OUT/'lateral_multiview.png')
    art.caption(tex.resize((1024,1024),Image.Resampling.NEAREST),'侧向款像素图集 / 256 × 256','灰绿护罩 · 暗青光学窗 · 无随机噪点').save(art.OUT/'lateral_texture_sheet.png')
    manifest=json.loads((art.OUT/'manifest.json').read_text())
    manifest.update(concept='two helicopter IRCM game-art types: lower hemisphere ball and lateral window belt',
      variants=[dict(id='heli_ircm',label='下半球球头型',texture='heli_ircm.png',animation='head_sweep',
        intended_coverage=dict(kind='lower_hemisphere',azimuth_degrees=[0,360],elevation_degrees=[-90,0],center=list(art.HEAD))),
        dict(id=NAME,label='侧向窗带型',texture=png,animation='lateral_sweep',
        intended_coverage=dict(kind='lateral_belt',azimuth_degrees=[0,360],elevation_degrees=[-40,40],center=list(CENTER)))],
      coverage_note='User-requested game-art intent only. Lateral +/-40 degrees is an editable illustration chosen by this session, not a real specification. No game range, jamming logic or airframe-occlusion calculation is implemented.',
      lateral_reference='Mi-28-related Vitebsk exterior family; stylized optical belt and metal covers, not a model-accurate reproduction',
      lateral_model_pivot=list(CENTER),lateral_demo='window drum turns 360 degrees in 6 seconds, covers and lugs fixed')
    manifest['references'] += ['https://theaviationist.com/2020/07/08/lets-talk-about-the-vitebsk-l370-the-russian-new-generation-directional-ir-countermeasure-dircm-system/','https://commons.wikimedia.org/wiki/File:Russian_DIRCM_jammer_head_at_ARMY-2022.jpg']
    manifest['references']=list(dict.fromkeys(manifest['references']))
    (art.OUT/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2))
    print('Wrote lateral standalone / mounted BB and GLB; independent atlas; coverage art metadata')

if __name__=='__main__':main()
