"""Preview all four user-selected effects and repeating four-second sustain audio."""
import copy,json,math,subprocess
import numpy as np
import imageio_ffmpeg
import build_lance as b
import thermal_preview as thermal
import sound_sequence

def main():
    report=sound_sequence.build(b.OUT,loops=3);time=report['demo']['timing_seconds']
    fire=time['aim_end'];loop=time['loop_start'];stop=time['stop'];reload=time['reload_start'];ready=time['ready'];total=time['end']
    m=b.model(4,1);d=copy.deepcopy(m.data('lance_sound'));b.motion(d);demo,old_clip=b.with_demo(m,d)
    demo['animations'].remove(old_clip)
    clip=b.s.rig.clip(demo,'sound_demonstration',total,{
        'yaw':{'rotation':[(0,[0,-15,0]),(fire,[0,8,0]),(total,[0,8,0])]},
        'pitch':{'rotation':[(0,[0,0,0]),(fire,[12,0,0]),(total,[12,0,0])]},
        'focus':{'position':[(0,[0,0,0]),(fire,[0,0,-.08]),(reload,[0,0,-.08]),(reload+2.5,[0,0,0]),(ready,[0,0,-.08]),(total,[0,0,-.08])]},
        'focus_lever':{'rotation':[(0,[0,0,0]),(fire,[35,0,0]),(reload,[35,0,0]),(reload+2.5,[0,0,0]),(ready,[35,0,0]),(total,[35,0,0])]},
        'cooling_fan':{'rotation':[(0,[0,0,0]),(loop,[0,0,0]),(stop,[0,0,1080]),(ready,[0,0,3240]),(total,[0,0,3240])]},
        'charge':{'scale':[(0,[.001]*3),(fire,[1]*3),(stop,[1]*3),(stop+.1,[.001]*3),(reload,[.001]*3),(ready,[.4]*3),(total,[.4]*3)]},
        'demo_ray':{'scale':[(0,[.001]*3),(fire,[.001]*3),(fire+.08,[1.1,1.1,1]),(fire+.3,[1,1,1]),(stop,[1,1,1]),(stop+.06,[.001]*3),(total,[.001]*3)]},
        'demo_flash':{'scale':[(0,[.001]*3),(fire,[.001]*3),(fire+.08,[1]*3),(fire+.3,[.3]*3),(fire+.6,[.001]*3),(total,[.001]*3)]}})
    clip['loop']='hold';b.save(m,demo,'assembly_4coolers_sound_demo')
    packets=thermal.emissions(demo,clip,4,fire_end=stop,first_birth=loop+.2);sprites,_=thermal.load_smoke()
    camera=copy.deepcopy(demo);next(e for e in camera['elements'] if e['name']=='demo_beam')['from'][2]=-9.8*16
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,total,41) for e in b.s.scene(camera,clip,t)])
    bounds=np.concatenate([bounds,np.array([[0,7.2,-6],[0,0,2]])*16])
    fps=12;width,height=1120,760;count=math.ceil(total*fps);video=b.OUT/'light_lance_sound_demo.mp4'
    command=[imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-y','-f','rawvideo','-vcodec','rawvideo',
        '-pixel_format','rgb24','-video_size',f'{width}x{height}','-framerate',str(fps),'-i','pipe:0','-i',str(b.OUT/'lance_sound_timeline.wav'),
        '-c:v','libx264','-preset','fast','-crf','19','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-shortest','-movflags','+faststart',str(video)]
    maximum=0
    with subprocess.Popen(command,stdin=subprocess.PIPE,stderr=subprocess.PIPE) as encoder:
        for i in range(count):
            t=i/fps;h=float(np.interp(t,[0,fire,loop,loop+4,loop+8,stop,reload,ready,total],[0,0,.35,.8,1,1,.45,0,0]))
            particles=thermal.particles_at(packets,sprites,t);maximum=max(maximum,len(particles))
            im=b.render_fx(demo,thermal.heated(m.atlas,h),[1,.46,-.3],(width,height-80),clip,t,bounds=bounds,heat=h,particles=particles)
            if t<fire:state='瞄准'
            elif t<loop:state='启动音 · 只播放一次'
            elif t<stop:state=f'后 4 秒循环 · 第 {min(3,1+int((t-loop)/4))} / 3 轮'
            elif t<reload:state='停火收尾 · laser_post_fire_01'
            elif t<ready:state='重新充能 · laser_reload_01'
            else:state='充能完成'
            if time['impact']<=t<time['impact']+3.3706667:state+=' / 命中音效试听'
            frame=b.prior.caption(im,'方镜筒光矛 · 循环与配套音效',state)
            encoder.stdin.write(frame.convert('RGB').tobytes())
            if i%48==0:print('VIDEO',i,'/',count,flush=True)
        encoder.stdin.close();error=encoder.stderr.read().decode('utf-8',errors='replace');status=encoder.wait()
    assert status==0,error
    decoded=subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-i',str(video),'-f','null','-'],capture_output=True)
    assert decoded.returncode==0,decoded.stderr.decode(errors='replace')
    assert not thermal.particles_at(packets,sprites,total)
    for boundary in [loop,loop+4,loop+8]:
        ray=next(g for g in b.s.rig.groups(demo['outliner']) if g['name']=='demo_ray')
        assert b.s.rig.sample(clip,ray['uuid'],'scale',boundary)[0]>.99
    report['video']={'file':video.name,'seconds':total,'fps':fps,'rendered_frames':count,'encoded_video_decodes':True,
        'max_live_smoke_sprites':maximum,'smoke_gone_at_end':True,'beam_stays_on_at_sustain_boundaries':True,
        'hit_note':'An annotated audio audition event; no target geometry or gameplay hit detection added.'}
    (b.OUT/'sound_timeline.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-y','-ss',str(stop+.65),'-i',str(video),'-frames:v','1',str(b.OUT/'sound_preview_frame.png')],check=True)
    print('SOUND_VIDEO',video,'seconds',total,flush=True)

if __name__=='__main__':main()
