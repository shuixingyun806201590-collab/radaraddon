#!/usr/bin/env python3
"""Rebuild four mono Vorbis assets from the user's local Squad 44 archive.
Usage: python art/naval_audio/build_audio.py /path/to/extracted
Needs ffmpeg/ffprobe; original game assets are not redistributed in this folder.
"""
import argparse,array,hashlib,json,math,subprocess,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
DEST=ROOT/'src/main/resources/assets/radaraddon/sounds'
RECIPES={
 'naval_cannon_fire':(['120mm_Cannon_fire_initial_3p_01.ogg','105mm_echo_close_01.ogg'],
 '[0:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=32,bass=g=2:f=90:w=0.6[a];[1:a]aformat=channel_layouts=mono,aresample=44100,lowpass=f=2400,volume=0.3,adelay=110[b];[a][b]amix=inputs=2:normalize=0,acompressor=threshold=0.2:ratio=2:attack=2:release=140',-3.0),
 'naval_cannon_fire_far':(['120mm_Cannon_fire_far_3p_01.ogg','Artillery_fire_distant_01.ogg'],
 '[0:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=35,lowpass=f=1900[a];[1:a]aformat=channel_layouts=mono,aresample=44100,lowpass=f=1000,volume=0.25,adelay=120[b];[a][b]amix=inputs=2:normalize=0',-5.0),
 'naval_shell_explode_near':(['Shell_explosion_large_HE_close_01.ogg','500lb_bomb_explosion_close_01.ogg'],
 '[0:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=30[a];[1:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=30,lowpass=f=650,volume=0.5,adelay=35[b];[a][b]amix=inputs=2:normalize=0,acompressor=threshold=0.22:ratio=2:attack=2:release=160',-3.0),
 'naval_shell_explode_far':(['Shell_explosion_large_HE_far_01.ogg','500lb_bomb_explosion_far_01.ogg'],
 '[0:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=35,lowpass=f=1800[a];[1:a]aformat=channel_layouts=mono,asetrate=43200,aresample=44100,highpass=f=35,lowpass=f=900,volume=0.35,adelay=70[b];[a][b]amix=inputs=2:normalize=0',-5.0)
}
def run(cmd):return subprocess.run(cmd,check=True,capture_output=True,text=True)
def peak(p):
 # Float decoding preserves peaks above 0 dBFS in intermediate mixes.
 raw=subprocess.run(['ffmpeg','-v','error','-i',str(p),'-f','f32le','-c:a','pcm_f32le','-'],check=True,capture_output=True).stdout
 samples=array.array('f');samples.frombytes(raw)
 return round(20*math.log10(max(max(abs(x) for x in samples),1e-12)),3)
def probe(p):return json.loads(run(['ffprobe','-v','error','-show_format','-show_streams','-of','json',str(p)]).stdout)
def main():
 ap=argparse.ArgumentParser();ap.add_argument('source_root',type=Path);args=ap.parse_args();manifest=[]
 for name,(names,filters,target_peak) in RECIPES.items():
  inputs=[]
  for n in names:
   found=list(args.source_root.rglob(n));assert len(found)==1,(n,found);inputs.append(found[0])
  assert all(probe(p)['streams'][0]['sample_rate']=='48000' for p in inputs), 'Pitch recipe expects 48 kHz source'
  with tempfile.TemporaryDirectory() as t:
   wav=Path(t)/'mix.wav';cmd=['ffmpeg','-v','error','-y']
   for p in inputs:cmd+=['-i',str(p)]
   run(cmd+['-filter_complex',filters,'-ac','1','-ar','44100','-c:a','pcm_f32le',str(wav)])
   duration=float(probe(wav)['format']['duration']);gain=target_peak-peak(wav)
   output=DEST/(name+'.ogg')
   run(['ffmpeg','-v','error','-y','-i',str(wav),'-af',f'volume={gain}dB,afade=t=out:st={max(0,duration-0.25)}:d=0.25','-map_metadata','-1','-ac','1','-ar','44100','-c:a','libvorbis','-q:a','6',str(output)])
  run(['ffmpeg','-v','error','-xerror','-i',str(output),'-f','null','-'])
  actual_peak=peak(output);assert actual_peak < -1.0,(name,actual_peak)
  manifest.append(dict(output=str(output.relative_to(ROOT)),duration_s=round(duration,3),sample_rate=44100,channels=1,decoded_peak_dbfs=actual_peak,filter=filters,gain_db=round(gain,3),sha256=hashlib.sha256(output.read_bytes()).hexdigest(),sources=[dict(file=str(p.relative_to(args.source_root)),sha256=hashlib.sha256(p.read_bytes()).hexdigest()) for p in inputs]))
 (ROOT/'art/naval_audio/manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
 print(json.dumps([{k:x[k] for k in ['output','duration_s','decoded_peak_dbfs']} for x in manifest],indent=2))
if __name__=='__main__':main()
