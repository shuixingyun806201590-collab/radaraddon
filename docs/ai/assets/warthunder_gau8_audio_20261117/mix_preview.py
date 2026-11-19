from pathlib import Path
import wave,json
import numpy as np
R=Path(__file__).resolve().parent
SR=48000
out=np.zeros((SR*8,2),dtype=np.float64)
events=[]
def read(name):
 with wave.open(str(R/(name+'.wav')),'rb') as w:
  rate=w.getframerate();ch=w.getnchannels();a=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(float).reshape(-1,ch)/32768
 if ch==1:a=np.repeat(a,2,axis=1)
 if rate!=SR:
  t=np.arange(round(len(a)*SR/rate))*rate/SR
  a=np.column_stack([np.interp(t,np.arange(len(a)),a[:,c]) for c in range(2)])
 return a

def fade(a,head=.003,tail=.005):
 a=a.copy();n=min(round(head*SR),len(a));m=min(round(tail*SR),len(a))
 if n:a[:n]*=np.linspace(0,1,n)[:,None]
 if m:a[-m:]*=np.linspace(1,0,m)[:,None]
 return a

def put(a,t,gain=1):
 start=round(t*SR);n=min(len(a),len(out)-start);out[start:start+n]+=a[:n]*gain

def clip(name,t,gain=1):
 a=fade(read(name));put(a,t,gain);events.append({'sample':name,'time':t,'gain':gain})

def loop(name,start,end,gain):
 a=read(name);overlap=round(.035*SR);step=len(a)-overlap;n=round((end-start)*SR);b=np.zeros((n+len(a),2))
 a=fade(a,.035,.035)
 for pos in range(0,n,step):b[pos:pos+len(a)]+=a
 put(fade(b[:n],.025,.035),start,gain);events.append({'sample':name,'start':start,'end':end,'gain':gain,'crossfade_seconds':.035})
clip('gau8a_rotor_start-001',.15,.55)
loop('gau8a_rotor_loop',.40,6.5,.40)
clip('gau8a_start_shot-001',.50,.85)
loop('gau8a_loop_shot',.70,6.5,.85)
clip('gau8a_end_shot-001',6.5,.85)
clip('gau8a_rotor_stop-001',6.5,.55)
peak=float(np.max(np.abs(out)));gain=min(1,.92/peak);out*=gain
p=R/'gau8_combined_preview.wav'
with wave.open(str(p),'wb') as w:
 w.setnchannels(2);w.setsampwidth(2);w.setframerate(SR);w.writeframes(np.round(out*32767).astype('<i2').tobytes())
assert np.isfinite(out).all() and np.max(np.abs(out))<1
(R/'preview_mix.json').write_text(json.dumps({'description':'Editorial preview combining native GAU8 samples, not a reconstruction of the game FMOD event','seconds':8,'sample_rate':SR,'master_gain':gain,'peak':float(np.max(np.abs(out))),'events':events},indent=2))
print(p);print('duration=8s; peak=',np.max(np.abs(out)),'; clipped samples=',np.sum(np.abs(out)>=1))
