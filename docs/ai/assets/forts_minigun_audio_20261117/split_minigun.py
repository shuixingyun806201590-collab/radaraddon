from pathlib import Path
import wave,json,hashlib
import numpy as np
ROOT=Path(__file__).resolve().parent
SOURCE=ROOT/'mini_gun_fire_01.wav'
OUT=ROOT/'split';OUT.mkdir(exist_ok=True)
with wave.open(str(SOURCE),'rb') as w:
 rate=w.getframerate();channels=w.getnchannels();raw=w.readframes(w.getnframes())
a=np.frombuffer(raw,'<i2').reshape(-1,channels).astype(float)/32768
lo,hi=round(.36*rate),round(1.28*rate)
stable=a[lo:hi];n=round(.08*rate)
head=stable[:n+round(.03*rate)].mean(1);tail=stable[-n:].mean(1)
dots=np.correlate(head,tail,'valid');power=np.r_[0,np.cumsum(head*head)]
corr=dots/np.sqrt(np.maximum((power[n:]-power[:-n])*np.sum(tail*tail),1e-12));shift=int(np.argmax(corr))
t=np.linspace(0,np.pi/2,n)[:,None]
blend=stable[-n:]*np.cos(t)+stable[shift:shift+n]*np.sin(t)
loop=np.concatenate([stable[shift+n:-n],blend])
start=a[:lo+shift+n].copy();stop=a[hi:round(3.36*rate)].copy()
fade=round(.005*rate);start[:fade]*=np.linspace(0,1,fade)[:,None];stop[-fade:]*=np.linspace(1,0,fade)[:,None]
def save(name,x):
 assert np.isfinite(x).all() and np.abs(x).max()<1
 with wave.open(str(OUT/name),'wb') as w:
  w.setparams((channels,2,rate,0,'NONE','not compressed'));w.writeframes(np.rint(x*32768).clip(-32768,32767).astype('<i2').tobytes())
save('minigun_start.wav',start);save('minigun_sustain_loop.wav',loop);save('minigun_stop.wav',stop)
# Demonstrate five repetitions with no intervening silence; crossfade into the stop tail.
held=np.concatenate([start,np.tile(loop,(5,1))]);overlap=round(.04*rate);f=np.linspace(0,np.pi/2,overlap)[:,None]
preview=np.concatenate([held[:-overlap],held[-overlap:]*np.cos(f)+stop[:overlap]*np.sin(f),stop[overlap:]])
save('minigun_sequence_preview.wav',preview)
repeated=np.tile(loop,(5,1));k=round(.02*rate);rms=np.sqrt((repeated[:len(repeated)//k*k].reshape(-1,k,channels)**2).mean((1,2)))
assert rms.min()>np.median(rms)*.35
report={'source_sha256':hashlib.sha256(SOURCE.read_bytes()).hexdigest(),'sample_rate':rate,'channels':channels,
 'source_regions_seconds':{'start':[0,len(start)/rate],'sustain_candidate':[.36,1.28],'stop':[1.28,3.36]},
 'output_duration_seconds':{'start':len(start)/rate,'sustain_loop':len(loop)/rate,'stop':len(stop)/rate,'preview':len(preview)/rate},
 'loop_processing':{'crossfade_ms':80,'phase_alignment_samples':shift,'correlation':float(corr[shift]),'pitch_or_speed_change':False},
 'preview':{'loop_repetitions':5,'stop_transition_overlap_ms':40},
 'validation':{'no_clipping':True,'loop_min_20ms_RMS_ratio':float(rms.min()/np.median(rms)),'original_retained':True,'subjective_listening':'pending user audition'},
 'note':'Editorial split by waveform/envelope; not separate original game sound events.'}
(OUT/'split_manifest.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))
