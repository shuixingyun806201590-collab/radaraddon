"""Check actual exported game meshes, stock-rack preservation, sprite provenance and media."""
from pathlib import Path
import json,sys,hashlib,subprocess
import numpy as np
from PIL import Image
sys.path.insert(0,str(Path(__file__).resolve().parent/'pbk_support'))
import build_oniks_launch_animations as anim
ROOT=Path(__file__).resolve().parents[2];RES=ROOT/'src/main/resources/assets/radaraddon';OUT=ROOT/'docs/ai/assets/pbk500'
def read(p):return json.loads(p.read_text(encoding='utf-8'))
def points(e):
 x,y,z=e['from'];X,Y,Z=e['to'];p=np.array([[x,y,z],[X,y,z],[X,Y,z],[x,Y,z],[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]])
 if 'rotation' in e:
  r=e['rotation'];a=[r['angle'] if k==r['axis'] else 0 for k in 'xyz'];o=np.array(r['origin']);p=(p-o)@anim.rot(a).T+o
 return p
def same(a,b):return max(min(np.linalg.norm(v-w) for w in b) for v in a)<2e-5
def main():
 report={'runtime':'NOT_RUN','checks':{}}
 for key in ['pbk500','spbe_k']:
  bb=read(OUT/key/(key+'.bbmodel'));game=read(RES/'models/custom'/f'{key}.json');boxes=anim.scene(bb,{},0)
  assert len(game['elements'])==len(boxes)
  for e,b in zip(game['elements'],boxes):assert same(points(e)-8,b['_points']),(key,b['name'])
  report['checks'][key+'_game_geometry_matches_bb']=len(boxes)
 rack=read(RES/'models/block/pbk500_rack.json');stock=read(RES/'models/custom/gua_jia_.json');assert rack['elements'][:len(stock['elements'])]==stock['elements']
 bb=read(OUT/'pbk500_rack/pbk500_rack.bbmodel');boxes=anim.scene(bb,{},0)
 actual=rack['elements'][len(stock['elements']):]+rack['elements'][:len(stock['elements'])]
 for e,b in zip(actual,boxes):assert same(points(e)-[8,4,8],b['_points']),b['name']
 report['checks']['rack_exact_stock_cubes_and_payload_orientation']=True
 for key in ['pbk500','spbe_k','pbk500_rack','pbk500_sequence']:
  d=read(OUT/key/(key+'.bbmodel'));ids=[e['uuid'] for e in d['elements']];assert len(ids)==len(set(ids))
  for a in d['animations']:
   for t in np.linspace(0,a['length'],11):assert all(np.isfinite(b['_points']).all() for b in anim.scene(d,a,float(t)))
 report['checks']['four_editable_models_animation_transforms']=True
 manifest=read(OUT/'fx/source_manifest.json');hashes=set(manifest['sha256'].values());count=0
 for kind in ['pbk_burst','pbk_smoke']:
  d=read(RES/'particles'/f'{kind}.json')
  for name in d['textures']:
   p=RES/'textures/particle'/f'{name.split(":")[1]}.png';assert hashlib.sha256(p.read_bytes()).hexdigest() in hashes
   with Image.open(p) as im:im.verify()
   count+=1
 report['checks']['unchanged_bread_26_sprite_frames']=count
 with Image.open(OUT/'airburst.gif') as im:
  assert im.n_frames==61
  for i in range(im.n_frames):im.seek(i);im.convert('RGBA').load()
 report['checks']['gif_decoded_frames']=61
 import imageio_ffmpeg
 subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-i',str(OUT/'airburst.mp4'),'-f','null','-'],check=True)
 report['checks']['mp4_complete_decode']=True
 (OUT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(report,ensure_ascii=False))
if __name__=='__main__':main()
