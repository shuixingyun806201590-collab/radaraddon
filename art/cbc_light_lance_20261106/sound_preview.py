"""Pre-fire charge, uninterrupted sustain, synchronous shutoff and target audio."""
import copy,json,math,subprocess
import numpy as np
import imageio_ffmpeg
from PIL import Image
import build_lance as b
import thermal_preview as thermal
import sound_sequence as sound

def make_scene():
    fire,stop,total=sound.FIRE,sound.STOP,sound.END;eps=1/sound.RATE
    m=b.model(4,1);d=copy.deepcopy(m.data('lance_sound'));b.motion(d);demo,old=b.with_demo(m,d)
    demo['animations'].remove(old)
    channels={
        'yaw':{'rotation':[(0,[0,-15,0]),(fire-.3,[0,8,0]),(total,[0,8,0])]},
        'pitch':{'rotation':[(0,[0,0,0]),(fire-.3,[12,0,0]),(total,[12,0,0])]},
        'focus':{'position':[(0,[0,0,0]),(sound.CHARGE,[0,0,0]),(fire,[0,0,-.08]),(stop,[0,0,-.08]),(total,[0,0,0])]},
        'focus_lever':{'rotation':[(0,[0,0,0]),(sound.CHARGE,[0,0,0]),(fire,[35,0,0]),(stop,[35,0,0]),(total,[0,0,0])]},
        'cooling_fan':{'rotation':[(0,[0,0,0]),(fire,[0,0,0]),(stop,[0,0,1080]),(total,[0,0,3240])]},
        'charge':{'scale':[(0,[.001]*3),(sound.CHARGE,[.001]*3),(fire,[1]*3),(stop,[1]*3),(stop+.1,[.001]*3),(total,[.001]*3)]},
        'demo_ray':{'scale':[(0,[.001]*3),(fire-eps,[.001]*3),(fire,[1]*3),(stop-eps,[1]*3),(stop,[.001]*3),(total,[.001]*3)]},
        'demo_flash':{'scale':[(0,[.001]*3),(fire-eps,[.001]*3),(fire,[.6]*3),(fire+.2,[.15]*3),(fire+.4,[.001]*3),(total,[.001]*3)]}}
    clip=b.s.rig.clip(demo,'sound_demonstration',total,channels);clip['loop']='hold'
    scene={e['name']:e['_points']/16 for e in b.s.scene(demo,clip,fire+1)}
    beam=scene['demo_beam'];hit=beam[:4].mean(0);forward=hit-beam[4:].mean(0);forward/=np.linalg.norm(forward)
    center=hit+forward*.08
    count=len(m.elements);target=m.group('preview_target',origin=center,rotation=(12,8,0))
    def box(name,lo,hi,style,parent=target):return m.box(name,center+lo,center+hi,parent,style)
    box('preview_target_plate',np.array([-.95,-.95,-.08]),np.array([.95,.95,.08]),'cast')
    for x in [-.88,.88]:box('preview_target_edge_'+str(x),np.array([x-.045,-.95,.08]),np.array([x+.045,.95,.11]),'steel')
    glow=m.group('target_contact',target,origin=hit)
    box('demo_target_glow',np.array([-.25,-.25,.081]),np.array([.25,.25,.088]),'energy',glow)
    demo['elements']+=copy.deepcopy(m.elements[count:]);demo['outliner'].append(copy.deepcopy(target));demo['textures']=m.data('sound')['textures']
    # Target is a fixed world reference; it never follows the aiming turret.
    channels['target_contact']={'scale':[(0,[.001]*3),(fire-eps,[.001]*3),(fire,[1]*3),(sound.HIT,[1.7]*3),
        (sound.HIT+.2,[1]*3),(stop-eps,[1]*3),(stop,[.001]*3),(total,[.001]*3)]}
    demo['animations'].remove(clip);clip=b.s.rig.clip(demo,'sound_demonstration',total,channels);clip['loop']='hold'
    plate=next(e for e in b.s.scene(demo,clip,fire+1) if e['name']=='preview_target_plate')['_points']/16
    assert np.allclose(plate[4:].mean(0),hit,atol=1e-6),'Beam must end on the target face'
    return m,demo,clip,{'cannon':scene['receiver_spine'].mean(0).tolist(),'target':hit.tolist()}

def main():
    m,demo,clip,positions=make_scene();report=sound.build(b.OUT,positions)
    fire,stop,total=sound.FIRE,sound.STOP,sound.END
    b.save(m,demo,'assembly_4coolers_sound_demo')
    packets=thermal.emissions(demo,clip,4,fire_end=stop,first_birth=fire+1.2);sprites,_=thermal.load_smoke()
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,total,41) for e in b.s.scene(demo,clip,t)])
    bounds=np.concatenate([bounds,np.array([[0,7.2,-6],[0,0,2]])*16])
    fps=12;width,height=1280,800;count=math.ceil(total*fps);video=b.OUT/'light_lance_sound_demo.mp4'
    command=[imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-y','-f','rawvideo','-vcodec','rawvideo',
        '-pixel_format','rgb24','-video_size',f'{width}x{height}','-framerate',str(fps),'-i','pipe:0','-i',str(b.OUT/'lance_sound_timeline.wav'),
        '-c:v','libx264','-preset','fast','-crf','19','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-shortest','-movflags','+faststart',str(video)]
    maximum=0;stills={};ray=next(g for g in b.s.rig.groups(demo['outliner']) if g['name']=='demo_ray')
    sample_times=[3.5,4.25,12.5,16.0,16.5,19.5]
    with subprocess.Popen(command,stdin=subprocess.PIPE,stderr=subprocess.PIPE) as encoder:
        for i in range(count):
            t=i/fps;h=float(np.interp(t,[0,fire,fire+1,8,12,stop,stop+1.5,total],[0,0,.35,.8,1,1,.6,0]))
            particles=thermal.particles_at(packets,sprites,t);maximum=max(maximum,len(particles))
            visible=fire<=t<stop
            frame_data=demo if visible else b.subset(demo,lambda e:not e['name'].startswith(('demo_beam','demo_flash_','demo_target_glow')))
            assert visible or not any(e['name']=='demo_beam' for e in frame_data['elements'])
            im=b.render_fx(frame_data,thermal.heated(m.atlas,h),[1,.46,-.3],(width,height-80),clip,t,bounds=bounds,heat=h,particles=particles)
            if t<sound.CHARGE:state='瞄准'
            elif t<fire:state='开火前充能 · 3.5 秒前摇 / 光束未开启'
            elif t<stop:state='持续发射 / 左侧炮声 · 右侧靶面命中声'
            elif t<stop+1.655375:state='光束关闭 + 停火收尾 · 同时触发'
            else:state='余热冷却 / 本轮结束'
            frame=b.prior.caption(im,'方镜筒光矛 · 音画衔接修订',state)
            encoder.stdin.write(frame.convert('RGB').tobytes())
            if any(abs(t-s)<1e-6 for s in sample_times):stills[t]=frame
            if i%48==0:print('VIDEO',i,'/',count,flush=True)
        encoder.stdin.close();error=encoder.stderr.read().decode('utf-8',errors='replace');status=encoder.wait()
    assert status==0,error
    decoded=subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-i',str(video),'-f','null','-'],capture_output=True)
    assert decoded.returncode==0,decoded.stderr.decode(errors='replace')
    report['validation'].update(sound.validate_encoded_audio(video,report))
    assert not thermal.particles_at(packets,sprites,total)
    for boundary in report['timing_seconds']['loop_boundaries']:assert b.s.rig.sample(clip,ray['uuid'],'scale',boundary)[0]>.99
    assert b.s.rig.sample(clip,ray['uuid'],'scale',stop)[0]<.01
    contact=Image.new('RGB',(1440,600))
    for i,t in enumerate(sample_times):contact.paste(stills[t].resize((480,300)),((i%3)*480,(i//3)*300))
    contact.save(b.OUT/'sound_sync_contact_sheet.png');stills[16.0].save(b.OUT/'sound_preview_frame.png')
    report['video']={'file':video.name,'seconds':total,'fps':fps,'rendered_frames':count,'encoded_video_decodes':True,
        'max_live_smoke_sprites':maximum,'smoke_gone_at_end':True,'beam_stays_on_at_sustain_boundaries':True,
        'beam_hidden_before_fire_and_at_stop':True,'target_fixed_world_reference':True,'beam_ends_on_target':True,
        'no_runtime_game_integration':True}
    (b.OUT/'sound_timeline.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    print('SOUND_VIDEO',video,'seconds',total,flush=True)

if __name__=='__main__':main()
