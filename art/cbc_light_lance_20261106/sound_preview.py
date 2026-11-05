"""Sync the user's local laser_fire_01.wav to an extended art-only firing sequence."""
import copy,hashlib,json,math,shutil,subprocess,wave
from pathlib import Path
import numpy as np
import imageio_ffmpeg
import build_lance as b
import thermal_preview as thermal

SOURCE=Path('C:/Users/3k9s/Downloads/laser-sfx-reference/Forts-extracted/laser-verified/laser_fire_01.wav')

def main():
    with wave.open(str(SOURCE),'rb') as w:
        params=w.getparams();pcm=w.readframes(w.getnframes());duration=w.getnframes()/w.getframerate()
    assert params.nchannels==2 and params.sampwidth==2 and params.framerate==48000
    start=3.3;old_end=4.38;end=start+duration;extra=end-old_end;total=8+extra
    def mapped(t):
        if t<=start:return t
        if t<old_end:return start+(t-start)*duration/(old_end-start)
        return t+extra
    def original(t):
        if t<=start:return t
        if t<end:return start+(t-start)*(old_end-start)/duration
        return t-extra
    m=b.model(4,1);d=copy.deepcopy(m.data('lance_sound'));b.motion(d);demo,clip=b.with_demo(m,d)
    clip['length']=total
    for animator in clip['animators'].values():
        for k in animator['keyframes']:k['time']=mapped(k['time'])
    b.save(m,demo,'assembly_4coolers_sound_demo')
    packets=thermal.emissions(demo,clip,4,fire_end=end);sprites,_=thermal.load_smoke()
    out=b.OUT;shutil.copyfile(SOURCE,out/'laser_fire_01.wav')
    sample_count=round(total*params.framerate);mix=bytearray(sample_count*params.nchannels*params.sampwidth)
    offset=round(start*params.framerate)*params.nchannels*params.sampwidth;mix[offset:offset+len(pcm)]=pcm
    audio=out/'lance_sound_timeline.wav'
    with wave.open(str(audio),'wb') as w:w.setparams(params);w.writeframes(mix)
    assert bytes(mix[offset:offset+len(pcm)])==pcm
    camera=copy.deepcopy(demo);next(e for e in camera['elements'] if e['name']=='demo_beam')['from'][2]=-9.8*16
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,total,41) for e in b.s.scene(camera,clip,t)])
    bounds=np.concatenate([bounds,np.array([[0,7.2,-6],[0,0,2]])*16])
    fps=12;width,height=1120,760;count=math.ceil(total*fps);video=out/'light_lance_sound_demo.mp4'
    command=[imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-y','-f','rawvideo','-vcodec','rawvideo',
        '-pixel_format','rgb24','-video_size',f'{width}x{height}','-framerate',str(fps),'-i','pipe:0','-i',str(audio),
        '-c:v','libx264','-preset','fast','-crf','19','-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-shortest','-movflags','+faststart',str(video)]
    maximum=0
    with subprocess.Popen(command,stdin=subprocess.PIPE,stderr=subprocess.PIPE) as encoder:
        for i in range(count):
            t=i/fps;h=thermal.level(original(t));particles=thermal.particles_at(packets,sprites,t);maximum=max(maximum,len(particles))
            im=b.render_fx(demo,thermal.heated(m.atlas,h),[1,.46,-.3],(width,height-80),clip,t,bounds=bounds,heat=h,particles=particles)
            state='瞄准 / 充能' if t<start else '原声持续发射' if t<end else '停火喷烟 / 冷却'
            frame=b.prior.caption(im,'方镜筒光矛 · 有声演示',state+' / laser_fire_01.wav 保持原速')
            assert frame.size==(width,height)
            encoder.stdin.write(frame.convert('RGB').tobytes())
            if i%36==0:print('VIDEO',i,'/',count,flush=True)
        encoder.stdin.close();error=encoder.stderr.read().decode('utf-8',errors='replace');status=encoder.wait()
    assert status==0,error
    # Decode the completed video to ensure both streams are valid and readable.
    decoded=subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-i',str(video),'-f','null','-'],capture_output=True)
    assert decoded.returncode==0,decoded.stderr.decode(errors='replace')
    assert not thermal.particles_at(packets,sprites,total)
    (out/'sound_timeline.json').write_text(json.dumps({
        'status':'LOCAL ART AUDIO/VIDEO PREVIEW; game SoundEvent and playback NOT_IMPLEMENTED',
        'source_path':str(SOURCE),'source_sha256':hashlib.sha256(SOURCE.read_bytes()).hexdigest(),
        'source_context':'Local laser-sfx-reference/Forts-extracted/laser-verified; filename selected by user screenshot.',
        'source_audio':{'seconds':duration,'sample_rate':params.framerate,'channels':params.nchannels,'bits_per_sample':16},
        'source_copy':'laser_fire_01.wav','mix':'lance_sound_timeline.wav','video':'light_lance_sound_demo.mp4',
        'timing_seconds':{'aim_and_charge':[0,start],'original_audio_and_continuous_beam':[start,end],'cooldown_end':total},
        'editing':'Original PCM inserted unchanged after silence; no resampling, speed change, pitch change, cut or extra sounds. MP4 uses AAC encoding.',
        'validation':{'source_PCM_preserved':True,'encoded_video_decodes':True,'rendered_frames':count,'fps':fps,'max_live_smoke_sprites':maximum,
            'smoke_gone_at_end':True,'subjective_listening':'NOT_VERIFIED_BY_AGENT; user listening/approval pending'},
        'scope':'Local preview and handoff only, not game integration. Source duration controls the longer demo; the 8-second silent examples remain unchanged.'},ensure_ascii=False,indent=2),encoding='utf-8')
    print('SOUND_VIDEO',video,'seconds',total,flush=True)

if __name__=='__main__':main()
