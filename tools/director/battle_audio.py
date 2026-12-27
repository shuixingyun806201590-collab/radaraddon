"""Compose a local, non-musical sound-effects stem from the pack, cued by the measured firing times."""
import subprocess
from pathlib import Path
from validate_director_plan import duration,require

def effects(ffmpeg,plan,folder):
    sound=Path(__file__).resolve().parents[2]/'src/main/resources/assets/radaraddon/sounds'
    if not sound.is_dir():sound=folder/'sound'
    inputs=[];chains=[];labels=[]
    def layer(name,t,seconds,gain,speed=1,lowpass=12000,loop=False,fade=.35):
        file=sound/(name+'.ogg')
        require(file.is_file() and file.stat().st_size>0,'missing local effect '+str(file))
        i=len(labels)
        if loop:inputs.extend(['-stream_loop','-1'])
        inputs.extend(['-i',str(file)])
        channels='aformat=sample_fmts=fltp:channel_layouts=stereo'
        start=max(.001,seconds-min(seconds*.45,fade))
        filters=['aresample=48000','asetrate='+str(round(speed*48000)),'aresample=48000',channels,
                 f'atrim=duration={seconds:.6f}','asetpts=N/SR/TB',f'lowpass=f={lowpass}',
                 f'volume={gain}dB',f'afade=t=out:st={start:.6f}:d={seconds-start:.6f}']
        if loop:filters+=['afade=t=in:d=0.28']
        filters+=[f'adelay={round(t*48000)}S:all=1']
        chains.append(f'[{i}:a]'+','.join(filters)+f'[e{i}]')
        labels.append(f'[e{i}]')
    layer('fallout/wind',0,8.55,-13,.97,6000,fade=.8)
    layer('engine_loop',.07,8.5,-15,.74,215,True,.85)
    layer('warium_farblast',1.95,4.65,-9,.8,650)
    layer('warium_smallexplosiondistant',6,2.5,-11,.9,1100)
    layer('engine_loop',9.54,8.3,-16,.76,450,True,.65)
    layer('engine_loop',16.19,2.31,-14,1.42,2900,True,.34)
    layer('engine_loop',31.92,4.08,-12,.72,260,True,.72)
    elapsed=0
    emitted=[]
    for clip in plan['timeline']:
        for effect in clip.get('weaponCues',[]):
            offset=effect['offset']
            require(isinstance(offset,(float,int)) and 0<=offset<duration(clip),'invalid cue')
            at=elapsed+offset
            require(len(emitted)<32,'too many cues')
            if effect['type']=='fire':
                layer('naval_cannon_fire',at,min(4.1,37.8-at),-1 if 25.5<=at<29.95 else -5,.88)
                layer('warium_explosionsmall',at,min(1.32,37.8-at),-5 if 25.5<=at<29.95 else -11,.72,1850)
            elif effect['type']=='hit':
                layer('warium_farblast',at,min(4.65,37.8-at),-5 if 29.99<=at<30.1 else -10,.81,4500)
            else:raise ValueError('unrecognised cue')
            emitted.append((round(at,4),effect['type']))
        elapsed+=duration(clip)
    require(any(25.5<=t<30 and k=='fire' for t,k in emitted),'missing slow-motion cannon cue')
    chains.append(''.join(labels)+f'amix=inputs={len(labels)}:duration=longest:normalize=0,'+
                  'alimiter=limit=0.70:level=false:latency=true,apad,atrim=end_sample=1814400,'+
                  'afade=t=out:st=37:d=0.8[bed]')
    output=folder/'frontline_fx.wav'
    subprocess.run([ffmpeg,'-loglevel','error','-nostdin','-y',*inputs,'-filter_complex',';'.join(chains),
                    '-map','[bed]','-ar','48000','-ac','2','-c:a','pcm_s24le',str(output)],check=True,timeout=90)
    print('Source action cues',emitted,flush=True)
    return output
