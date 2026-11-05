"""Art-only hot radiator material and Bread's actual 30-frame white smoke sprites."""
from pathlib import Path
import copy,hashlib,io,json,zipfile
import numpy as np
from PIL import Image,ImageDraw
import build_lance as b

BREAD=Path('D:/5/libs/mianbaos-modernwarfare-2.4.0b-forge-1.20.1.jar')
PARTICLE='mianbaos_modernwarfare:whitetrailsmoke_1'
CURVE=[(0,0),(2.4,0),(3.25,.28),(4.4,1),(4.8,.95),(5.6,.62),(6.6,.2),(7.6,0),(8,0)]

def level(t):return float(np.interp(t,*zip(*CURVE)))

def load_smoke():
    namespace,name=PARTICLE.split(':');path=f'assets/{namespace}/particles/{name}.json';frames=[];sources={}
    with zipfile.ZipFile(BREAD) as z:
        raw=z.read(path);sources[path]=hashlib.sha256(raw).hexdigest();desc=json.loads(raw)
        for tex in desc['textures']:
            ns,rel=tex.split(':');tp=f'assets/{ns}/textures/particle/{rel}.png';raw=z.read(tp)
            sources[tp]=hashlib.sha256(raw).hexdigest();frames.append(Image.open(io.BytesIO(raw)).convert('RGBA'))
    assert len(frames)==30 and all(im.size==(32,32) for im in frames)
    return frames,sources

def heated(atlas,h):
    """Only fin UV regions change; keep the cold body and fixed supports untouched."""
    out=atlas.image.copy()
    for region in atlas.regions:
        if region['style']!='fin':continue
        u,v,U,V=region['uv'];base=np.array(atlas.image.crop((u,v,U,V)),dtype=float)
        H,W=base.shape[:2];yy,xx=np.mgrid[:H,:W]
        # Discrete pixel bands, with cooler edges, not a smooth photographic gradient.
        dist=np.minimum.reduce([xx,yy,W-1-xx,H-1-yy]);band=np.clip(dist,0,2)/2
        warm=np.array([132,65,49]);hot=np.array([222,82,45])
        target=warm+(hot-warm)*band[:,:,None]
        if h<=.5:color=base[:,:,:3]*(1-2*h)+warm*2*h
        else:color=warm*(2-2*h)+target*(2*h-1)
        base[:,:,:3]=color;out.paste(Image.fromarray(base.astype('uint8')),(u,v))
        # Extrude changed colors into the same one-texel gutters.
        tile=out.crop((u,v,U,V));out.paste(tile.crop((0,0,W,1)),(u,v-1));out.paste(tile.crop((0,H-1,W,H)),(u,V))
        out.paste(tile.crop((0,0,1,H)),(u-1,v));out.paste(tile.crop((W-1,0,W,H)),(U,v))
    return out

def emissions(d,clip,n,fire_end=4.38,first_birth=3.35):
    packets=[]
    for i in range(n):
        count=max(1,1+int(np.floor((fire_end+.72-first_birth)/.25+1e-7)))
        events=[(first_birth+k*.25+(i%3)*.035,k,False) for k in range(count)]
        events += [(fire_end+.10+(i%3)*.025,count,True),(fire_end+.22+(i%3)*.025,count+1,True)]
        for birth,k,burst in events:
            core=next(e for e in b.s.scene(d,clip,birth) if e['name']==f'cooler_{i}_core')['_points']/16
            up=(core[3]-core[0])/.6;forward=(core[4]-core[0])/1
            origin=core.mean(0)+up*.515+forward*(.13 if k%2 else -.13)
            packets.append({'birth':birth,'position':origin,'life':2.3,'module':i,'k':k,'burst':burst})
    return packets

def particles_at(packets,frames,t):
    result=[]
    for p in packets:
        age=t-p['birth'];f=age/p['life']
        if not 0<=f<1:continue
        # Birth position follows the cannon. After birth it rises in WORLD space.
        outward=1 if p['k']%2 else -1
        rise=(1.3 if p['burst'] else .85)+.12*(p['module']%3)
        pos=p['position']+np.array([outward*.17*age,rise*age,(-.12 if p['k']%2 else .12)*age])
        result.append({'position':pos*16,'width':(1.65 if p['burst'] else 1.2)+1.6*f,'alpha':round(.96*min(1,age/.09),2),
            'sprite':frames[min(29,int(f*30))],'age':age,'frame':min(29,int(f*30))})
    return result

def main():
    frames,sources=load_smoke();m=b.model(4,1);d=copy.deepcopy(m.data('thermal_demo'));clip=b.motion(d)
    demo,clip=b.with_demo(m,d);packets=emissions(d,clip,4)
    atlas=m.atlas;hot=heated(atlas,1);warm=heated(atlas,.5)
    hot.save(b.OUT/'assembly_4coolers_heat_hot.png');warm.save(b.OUT/'assembly_4coolers_heat_warm.png')
    # Independent module heat textures have the same UV packing as the base assembly.
    basic=b.model();heated(basic.atlas,1).save(b.OUT/'light_lance_heat_hot.png');heated(basic.atlas,.5).save(b.OUT/'light_lance_heat_warm.png')
    mask=Image.new('RGBA',(512,512))
    for r in basic.atlas.regions:
        if r['style']=='fin':mask.paste((255,255,255,255),tuple(r['uv']))
    mask.save(b.OUT/'light_lance_heat_mask.png')
    strip=Image.new('RGBA',(32*len(frames),32))
    for i,im in enumerate(frames):strip.paste(im,(i*32,0))
    strip.save(b.OUT/'bread_white_smoke_frames.png')
    ref=Image.new('RGB',(900,180),'#33414c');draw=ImageDraw.Draw(ref)
    draw.text((12,8),PARTICLE+' / original 32x32 sprites',fill='white')
    for i,k in enumerate([0,7,15,22,29]):
        im=frames[k].resize((128,128),Image.Resampling.NEAREST);ref.paste(im,(i*180+16,35),im)
    ref.save(b.OUT/'bread_smoke_reference.png')
    camera=copy.deepcopy(demo);next(e for e in camera['elements'] if e['name']=='demo_beam')['from'][2]=-9.8*16
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,8,33) for e in b.s.scene(camera,clip,t)])
    bounds=np.concatenate([bounds,np.array([[0,7.2,-6],[0,0,2]])*16])
    images=[];snapshots=[]
    for i in range(80):
        t=i/10;heat=level(t);particles=particles_at(packets,frames,t)
        im=b.render_fx(demo,heated(atlas,heat),[1,.46,-.3],(1280,800),clip,t,bounds=bounds,heat=heat,particles=particles)
        state='待机' if t<2.4 else '升温' if t<3.25 else '发射 / 积热排烟' if t<4.45 else '停火喷烟 / 余热翻涌' if t<6.8 else '冷却复位'
        images.append(b.prior.caption(im,'模块散热 · 红热与面包白烟',state+' / 白烟采用面包原 30 帧像素贴图 / 美术预览'))
        snapshots.append({'time':t,'heat':heat,'particles':len(particles)})
    images[0].save(b.OUT/'thermal_animation.gif',save_all=True,append_images=images[1:],duration=100,loop=0,optimize=False)
    sheet=Image.new('RGB',(1440,660))
    for i,k in enumerate([0,31,42,51,61,79]):sheet.paste(images[k].resize((480,330)),((i%3)*480,(i//3)*330))
    # Use two larger stages for a close look at the material and source sprites.
    close=Image.new('RGB',(1440,1280))
    for i,t in enumerate([4.25,5.35]):
        im=b.render_fx(demo,heated(atlas,level(t)),[1,.46,-.3],(1440,560),clip,t,bounds=bounds,heat=level(t),particles=particles_at(packets,frames,t))
        close.paste(b.prior.caption(im,'持续发射 · 积热排烟' if i==0 else '停火后 · 大股余热白烟','面包原白烟贴图 / 扩大烟团与上冲速度 / 红热逐渐冷却'),(0,i*640))
    close.save(b.OUT/'thermal_preview.png');sheet.save(b.OUT/'thermal_contact_sheet.png')
    # Invariant checks on the presentation effect, not gameplay heat simulation.
    assert level(0)==level(8)==0 and not particles_at(packets,frames,0) and not particles_at(packets,frames,8)
    unchanged=np.ones((512,512),bool)
    for r in atlas.regions:
        if r['style']=='fin':
            u,v,U,V=r['uv'];unchanged[v-1:V+1,u-1:U+1]=False
    assert np.array_equal(np.array(hot)[unchanged],np.array(atlas.image)[unchanged])
    assert max(s['particles'] for s in snapshots)>0
    (b.OUT/'thermal_fx.json').write_text(json.dumps({
        'status':'ART_PREVIEW_ONLY; no game heat values or spawning implemented',
        'heat_curve_seconds':CURVE,'target_parts':'cooler_*_*fin_* and radiator_fin_*; no body/keel/collar recolor',
        'heat_textures':['light_lance_heat_warm.png','light_lance_heat_hot.png'],'mask':'light_lance_heat_mask.png',
        'particle_id':PARTICLE,'source_jar':BREAD.name,'source_files_sha256':sources,
        'source_note':'User-mentioned Downloads 2.6.0 jar is absent; actual sprites read from the named local 2.4.0b dependency.',
        'frame_strip':'bread_white_smoke_frames.png','frame_count':30,'frame_size':[32,32],
        'emission':'Two top vent positions per module, alternating; birth follows yaw/pitch; detached smoke rises world +Y.',
        'preview_only_timing':{'first_birth':3.35,'spacing':.25,'packets_per_module':10,'life_seconds':2.3,'shutdown_burst_seconds':[4.48,4.60]},
        'preview_only_size':{'normal_width_blocks':[1.2,2.8],'shutdown_width_blocks':[1.65,3.25],'world_rise_blocks_per_second':[.85,1.54]},
        'validation':{'frames_sampled':80,'cold_loop_endpoints':True,'smoke_gone_at_loop_end':True,
            'non_fin_texture_regions_unchanged':True,'max_live_sprites':max(s['particles'] for s in snapshots)},
        'integration':'Reference Bread particle textures/ID at runtime; adapt emission lifetime and budget to heat state. BB keyframes alone do not animate material tint or world-space particles.'},ensure_ascii=False,indent=2),encoding='utf-8')
    print('THERMAL',b.OUT,'peak sprites',max(s['particles'] for s in snapshots))

if __name__=='__main__':main()
