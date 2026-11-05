"""Prepare audible content, a stable crossfaded sustain, and positional preview audio."""
from pathlib import Path
import hashlib,json,shutil,wave
import numpy as np

SOURCE=Path('C:/Users/3k9s/Downloads/laser-sfx-reference/Forts-extracted/laser-verified')
RATE=48000
FIRE=4.0;STOP=16.0;END=20.0;CHARGE=.5;HIT=4.12
FILES=['laser_fire_01.wav','laser_post_fire_01.wav','laser_reload_01.wav','laser_impact_01.wav']

def read(path):
    with wave.open(str(path),'rb') as w:
        assert w.getframerate()==RATE and w.getsampwidth()==2
        return np.frombuffer(w.readframes(w.getnframes()),'<i2').reshape(-1,w.getnchannels()).astype(float)/32768

def write(path,data):
    assert np.isfinite(data).all() and data.min()>=-1 and data.max()<=32767/32768
    with wave.open(str(path),'wb') as w:
        w.setparams((data.shape[1],2,RATE,0,'NONE','not compressed'))
        w.writeframes(np.rint(data*32768).clip(-32768,32767).astype('<i2').tobytes())

def active(data):
    audible=np.flatnonzero(np.max(np.abs(data),axis=1)>.001)
    assert len(audible)
    lo=max(0,int(audible[0])-round(.01*RATE));hi=min(len(data),int(audible[-1])+1+round(.01*RATE))
    return data[lo:hi].copy(),[lo/RATE,hi/RATE]

def taper(data,start=False,end=False):
    out=data.copy();n=round(.005*RATE);ramp=np.linspace(0,1,n)[:,None]
    if start:out[:n]*=ramp
    if end:out[-n:]*=ramp[::-1]
    return out

def rms_windows(data,window=.02):
    n=round(window*RATE);nframes=len(data)//n
    return np.sqrt((data[:nframes*n].reshape(nframes,n,-1)**2).mean(axis=(1,2)))

def sustain(fire):
    split=len(fire)-4*RATE;raw=fire[split:]
    # The source's final ~0.2 s is a fade into silence, not a usable sustain.
    envelope=rms_windows(raw,.01);reference=float(np.median(envelope))
    good=np.flatnonzero(envelope>=reference*.85);cut=int(good[-1]+1)*round(.01*RATE)
    stable=raw[:cut];n=round(.16*RATE)
    # Align a nearby incoming phase before blending, so tonal layers do not cancel.
    head=stable[:n+round(.08*RATE)].mean(axis=1);tail=stable[-n:].mean(axis=1)
    dots=np.correlate(head,tail,'valid');power=np.r_[0,np.cumsum(head*head)]
    correlations=dots/np.sqrt(np.maximum((power[n:]-power[:-n])*np.sum(tail*tail),1e-12))
    offset=int(np.argmax(correlations))
    a,c=stable[-n:],stable[offset:offset+n];phase=np.linspace(0,np.pi/2,n)[:,None]
    joined=a*np.cos(phase)+c*np.sin(phase)
    # Maintain energy through the overlap; silence-free sample joins alone are insufficient.
    def moving_power(x):
        width=round(.02*RATE);p=(x*x).mean(axis=1);pad=np.pad(p,(width//2,width-1-width//2),mode='edge')
        sums=np.r_[0,np.cumsum(pad)];return (sums[width:]-sums[:-width])/width
    expected=moving_power(a)*np.cos(phase[:,0])**2+moving_power(c)*np.sin(phase[:,0])**2
    gain=np.sqrt(expected/np.maximum(moving_power(joined),1e-8)).clip(.7,1.5)
    # Leave endpoint gains at one so the splice follows adjacent source samples.
    blend=np.sin(np.linspace(0,np.pi,n))**2;joined*=((1-blend)+blend*gain)[:,None]
    loop=np.concatenate([stable[offset+n:-n],joined]);intro=taper(fire[:split+offset+n],start=True)
    repeated=np.tile(loop,(4,1));env=rms_windows(repeated)
    ratio=float(env.min()/np.median(env));assert ratio>.72,ratio
    old_ratio=float(rms_windows(np.tile(raw,(4,1))).min()/np.median(rms_windows(raw)))
    assert old_ratio<.1 and ratio>old_ratio*5
    return intro,loop,raw,{'source_tail_range_seconds':[split/RATE,len(fire)/RATE],
        'stable_source_end_seconds':(split+cut)/RATE,'removed_tail_seconds':(len(raw)-cut)/RATE,
        'crossfade_seconds':n/RATE,'phase_alignment_offset_seconds':offset/RATE,'overlap_correlation':float(correlations[offset]),
        'prepared_loop_seconds':len(loop)/RATE,'intro_seconds':len(intro)/RATE,
        'old_min_20ms_RMS_ratio':old_ratio,'new_min_20ms_RMS_ratio':ratio}

def validate_encoded_audio(video,report):
    import subprocess,imageio_ffmpeg
    result=subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-hide_banner','-loglevel','error','-i',str(video),
        '-vn','-ac','2','-ar',str(RATE),'-f','f32le','pipe:1'],capture_output=True,check=True)
    samples=np.frombuffer(result.stdout,'<f4').reshape(-1,2)
    continuous=samples[round(8.5*RATE):round(15.8*RATE),:1]
    energy=rms_windows(continuous);ratio=float(energy.min()/np.median(energy))
    shutdown=samples[round(STOP*RATE):round((STOP+.10)*RATE),:1]
    shutdown_rms=float(np.sqrt((shutdown*shutdown).mean()))
    charge=samples[round((CHARGE+.05)*RATE):round((FIRE-.05)*RATE),:1]
    charge_rms=float(np.sqrt((charge*charge).mean()))
    assert ratio>.70,(ratio,'Encoded loop must not contain the old periodic silence')
    assert shutdown_rms>.01 and charge_rms>.01
    return {'encoded_sustain_min_20ms_RMS_ratio':ratio,'encoded_first_100ms_stop_RMS':shutdown_rms,
        'encoded_prefire_charge_RMS':charge_rms,'decoded_audio_timing_checks_passed':True}

def build(out,positions):
    assets={name:read(SOURCE/name) for name in FILES}
    for name in FILES:shutil.copyfile(SOURCE/name,out/name)
    intro,loop,raw,loopinfo=sustain(assets[FILES[0]])
    write(out/'laser_fire_start.wav',intro);write(out/'laser_fire_loop.wav',loop);write(out/'laser_fire_loop_raw.wav',raw)
    charge,charge_range=active(assets['laser_reload_01.wav'])
    stop,stop_range=active(assets['laser_post_fire_01.wav'])
    impact,impact_range=active(assets['laser_impact_01.wav'])
    assert len(charge)/RATE<=3.5
    charge=np.pad(charge,((0,round(3.5*RATE)-len(charge)),(0,0)))
    for name,data in [('laser_charge_ready.wav',charge),('laser_stop_ready.wav',stop),('laser_impact_ready.wav',impact)]:write(out/name,taper(data,start=True,end=True))
    fire_len=round((STOP-FIRE)*RATE);passes=int(np.ceil((fire_len-len(intro))/len(loop)))
    continuous=np.concatenate([intro,np.tile(loop,(passes,1))])[:fire_len]
    continuous=taper(continuous,end=True);write(out/'laser_firing_continuous.wav',continuous)
    events=[{'kind':'charge','file':'laser_charge_ready.wav','time':CHARGE,'data':taper(charge,start=True,end=True),'gain':.9,'emitter':'cannon'},
        {'kind':'firing','file':'laser_firing_continuous.wav','time':FIRE,'data':continuous,'gain':.72,'emitter':'cannon'},
        {'kind':'stop','file':'laser_stop_ready.wav','time':STOP,'data':taper(stop,start=True,end=True),'gain':.9,'emitter':'cannon'},
        {'kind':'impact','file':'laser_impact_ready.wav','time':HIT,'data':taper(impact,start=True,end=True),'gain':.70,'emitter':'target'}]
    view=np.array([1,.46,-.3]);right=np.cross([0,1,0],view);right/=np.linalg.norm(right)
    center=(np.array(positions['cannon'])+positions['target'])/2
    mix=np.zeros((round(END*RATE),2));pans={}
    for e in events:
        point=np.array(positions[e['emitter']]);pan=float(np.clip(np.dot(point-center,right)/7,-.85,.85));pans[e['emitter']]=pan
        weights=np.array([np.cos((pan+1)*np.pi/4),np.sin((pan+1)*np.pi/4)])
        a=e['data'].mean(axis=1)[:,None]*weights*e['gain'];i=round(e['time']*RATE)
        mix[i:i+len(a)]+=a;e['position_blocks']=point.tolist();e['pan']=pan
    peak=float(np.abs(mix).max());master=min(1,.95/max(peak,1e-9));mix*=master
    write(out/'lance_sound_timeline.wav',mix)
    assert pans['cannon']<-.25 and pans['target']>.25
    assert np.count_nonzero(continuous[-1])==0 and STOP==16
    for data in [stop,impact,charge]:assert np.max(np.abs(data[:round(.03*RATE)]))>.001
    assert len(charge)/RATE==FIRE-CHARGE==3.5
    assert all(e['kind']!='charge' or e['time']<FIRE for e in events)
    boundaries=[FIRE+len(intro)/RATE+k*len(loop)/RATE for k in range(passes+1) if FIRE+len(intro)/RATE+k*len(loop)/RATE<STOP]
    report={'status':'ART_PREVIEW_ONLY; runtime state and spatial sound NOT_IMPLEMENTED',
        'sources':{name:{'path':str(SOURCE/name),'sha256':hashlib.sha256((SOURCE/name).read_bytes()).hexdigest(),'seconds':len(assets[name])/RATE} for name in FILES},
        'loop_processing':loopinfo,'silence_trim_source_ranges':{'reload':charge_range,'stop':stop_range,'impact':impact_range},
        'timing_seconds':{'charge_start':CHARGE,'fire_start':FIRE,'stop':STOP,'end':END,'impact':HIT,'loop_boundaries':boundaries},
        'demo':{'events':[{k:v for k,v in e.items() if k!='data'} for e in events],'master_gain':master,'peak':float(np.abs(mix).max()),
            'positions_blocks':positions,'stereo_note':'Camera-relative equal-power stereo preview. Actual game uses the hit world position for impact and cannon position for firing.'},
        'playback_contract':{'charge':'3.5-second wind-up BEFORE beam, no post-fire recharge in this sequence.',
            'sustain':'Play attack once, then stable crossfaded section from the last four source seconds. Do not loop source fade/silence.',
            'stop':'Cancel firing immediately; beam OFF and trimmed stop sound start on the same timestamp.',
            'impact':'Hit point emitter, separate from cannon; only trigger on beam contact, not arbitrary cannon playback.'},
        'validation':{'old_silent_loop_regression_reproduced':True,'sustain_20ms_energy_ratio_above_072':True,
            'charge_audible_and_before_fire':True,'stop_audible_within_30ms':True,'impact_at_distinct_target_position':True,
            'no_clipping':bool(np.max(np.abs(mix))<=.950001),'original_files_unchanged':True,'pitch_or_tempo_change':False,
            'subjective_listening':'User audition pending; numerical checks are not subjective listening.'}}
    for name in FILES:assert (out/name).read_bytes()==(SOURCE/name).read_bytes()
    (out/'sound_events.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    return report
