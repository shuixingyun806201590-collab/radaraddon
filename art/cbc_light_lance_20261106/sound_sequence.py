"""Art audio handoff: one-shot attack, exact four-second sustain, stop/reload/hit."""
from pathlib import Path
import hashlib,json,shutil,wave
import numpy as np

SOURCE=Path('C:/Users/3k9s/Downloads/laser-sfx-reference/Forts-extracted/laser-verified')
RATE=48000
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

def edge_ramp(data):
    # Five milliseconds at each edge suppress the measured source boundary jump.
    out=data.copy();n=round(.005*RATE);ramp=np.linspace(0,1,n)[:,None]
    out[:n]*=ramp;out[-n:]*=ramp[::-1]
    return out

def build(out,loops=3):
    assert isinstance(loops,int) and loops>=1
    assets={name:read(SOURCE/name) for name in FILES}
    for name in FILES:shutil.copyfile(SOURCE/name,out/name)
    fire=assets[FILES[0]];split=len(fire)-4*RATE
    raw_start,raw_loop=fire[:split],fire[split:]
    start_clip,loop_clip=edge_ramp(raw_start),edge_ramp(raw_loop)
    write(out/'laser_fire_start.wav',start_clip);write(out/'laser_fire_loop.wav',loop_clip)
    write(out/'laser_fire_loop_raw.wav',raw_loop)
    aim=1.0;loop_start=aim+len(start_clip)/RATE;stop=loop_start+loops*4
    reload=stop+len(assets['laser_post_fire_01.wav'])/RATE
    ready=reload+len(assets['laser_reload_01.wav'])/RATE;end=ready+.6;hit=loop_start+1.1
    events=[]
    def event(kind,file,time,data,gain):events.append(dict(kind=kind,file=file,time=time,data=data,gain=gain))
    event('start','laser_fire_start.wav',aim,start_clip,.72)
    for i in range(loops):event('sustain','laser_fire_loop.wav',loop_start+i*4,loop_clip,.72)
    event('stop','laser_post_fire_01.wav',stop,edge_ramp(assets['laser_post_fire_01.wav']),.9)
    event('reload','laser_reload_01.wav',reload,edge_ramp(assets['laser_reload_01.wav']),.9)
    event('impact_demo','laser_impact_01.wav',hit,edge_ramp(assets['laser_impact_01.wav']),.85)
    mix=np.zeros((round(end*RATE),2))
    for e in events:
        a=e['data'];a=np.repeat(a,2,axis=1) if a.shape[1]==1 else a
        offset=round(e['time']*RATE);mix[offset:offset+len(a)]+=a*e['gain']
    peak=float(np.abs(mix).max());master=min(1,.95/max(peak,1e-9));mix*=master
    write(out/'lance_sound_timeline.wav',mix)
    assert len([e for e in events if e['kind']=='start'])==1
    sustain=[e for e in events if e['kind']=='sustain'];assert len(sustain)==loops
    for i,e in enumerate(sustain):
        assert len(e['data'])==4*RATE and e['time']==loop_start+4*i
        assert np.array_equal(e['data'],loop_clip)
    assert np.isclose(sustain[-1]['time']+4,stop)
    assert np.all(start_clip[-1]==0) and np.all(loop_clip[[0,-1]]==0)
    assert len([e for e in events if e['kind']=='stop'])==len([e for e in events if e['kind']=='reload'])==1
    assert sum(e['kind']=='impact_demo' for e in events)==1
    assert np.abs(mix).max()<=.950001 and np.isfinite(mix).all()
    source_info={name:{'path':str(SOURCE/name),'sha256':hashlib.sha256((SOURCE/name).read_bytes()).hexdigest(),
        'seconds':len(assets[name])/RATE,'channels':assets[name].shape[1]} for name in FILES}
    report={'status':'ART_AUDIO_HANDOFF; game playback NOT_IMPLEMENTED','sources':source_info,
        'fire_split':{'intro_seconds':len(start_clip)/RATE,'sustain_source_seconds':[split/RATE,len(fire)/RATE],
            'sustain_length_seconds':4,'loop_sample_count':4*RATE,'sample_rate':RATE,
            'start_asset':'laser_fire_start.wav','loop_asset':'laser_fire_loop.wav','raw_loop_asset':'laser_fire_loop_raw.wav'},
        'transition_processing':{'edge_ramp_ms':5,'duration_or_pitch_change':False,
            'raw_loop_boundary_jump_peak':float(np.max(np.abs(raw_loop[0]-raw_loop[-1]))),'processed_loop_boundary_jump_peak':0},
        'playback_contract':{'start':'Once on entering fire; never restart at sustain boundaries.',
            'sustain':'Repeat final four seconds while firing; three passes here are only a demo, no gameplay limit.',
            'stop':'Stop sustain immediately on leaving fire, then play laser_post_fire_01 once; do not wait for loop end.',
            'reload':'Play laser_reload_01 once on starting reload/recharge; do not repeat for each sustain pass.',
            'impact':'Play laser_impact_01 at the hit location on a hit event; independent of the firing emitter and sustain phase.'},
        'demo':{'loop_passes':loops,'timing_seconds':{'aim_end':aim,'loop_start':loop_start,'stop':stop,'reload_start':reload,'ready':ready,'end':end,'impact':hit},
            'events':[{k:v for k,v in e.items() if k!='data'} for e in events],
            'mix':'lance_sound_timeline.wav','master_gain':master,'peak':float(np.abs(mix).max()),
            'spatial_note':'Stereo preview only; impact is an annotated audition event, not a simulated target hit or game spatial audio.'},
        'validation':{'intro_once':True,'sustain_4_seconds_each':True,'sample_contiguous_repeats':True,
            'stop_and_reload_once':True,'impact_independent':True,'no_clipping':True,'source_files_copied_unchanged':True,
            'subjective_listening':'NOT_VERIFIED_BY_AGENT; user listening pending'}}
    for name in FILES:assert (out/name).read_bytes()==(SOURCE/name).read_bytes()
    (out/'sound_events.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    return report
