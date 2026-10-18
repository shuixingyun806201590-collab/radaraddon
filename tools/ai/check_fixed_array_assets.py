"""Compare actual baked meshes to editable assets and animation end poses, then decode media."""
from pathlib import Path
import json,sys,subprocess
import numpy as np
from PIL import Image
import build_fixed_array_assets as build
import check_pbk500_assets as mesh
ROOT=Path(__file__).resolve().parents[2];OUT=ROOT/'docs/ai/assets/fixed_array';RES=ROOT/'src/main/resources/assets/radaraddon'
def read(p):return json.loads(p.read_text(encoding='utf-8'))
def compare(d,key,scale=1):
 game=read(RES/'models/custom/fixed_array'/f'{key}.json');boxes=build.common.visible_scene(d,{},0)
 assert len(boxes)==len(game['elements']),(key,len(boxes),len(game['elements']))
 for e,b in zip(game['elements'],boxes):assert mesh.same((mesh.points(e)-8)*scale,b['_points']),(key,b['name'])
 return len(boxes)
def main():
 report={'game':'NOT_RUN','mesh_matches':{}}
 for key in ['naval_panel','naval_edge','naval_corner','naval_core']:
  d=read(OUT/key/(key+'.bbmodel'));report['mesh_matches'][key]=compare(d,key)
 d=read(OUT/'patriot_radar/patriot_radar.bbmodel')
 for name,origin in [('base',(0,0,0)),('face',(0,1.15,-2.5)),('turntable',(0,1.15,-2.5)),('carriage',(0,1.15,-2.5)),('legs',(0,0,0))]:
  report['mesh_matches']['patriot_'+name]=compare(build.part(d,name,origin),'patriot_'+name,4)
 for p in OUT.glob('*/*.bbmodel'):
  b=read(p);ids=[e['uuid'] for e in b['elements']];assert len(set(ids))==len(ids),p
  for a in b['animations']:
   for t in np.linspace(0,a['length'],11):assert all(np.isfinite(e['_points']).all() for e in build.anim.scene(b,a,t))
 face=next(g for g in build.anim.groups(d['outliner']) if g['name']=='face')
 for name,t,expected in [('deploy',0,90),('deploy',2,15),('stow',0,15),('stow',2,90)]:
  a=next(a for a in d['animations'] if a['name']==name);sample=build.anim.sample(a,face['uuid'],'rotation',t)
  assert abs(sample[0]+face['rotation'][0]-expected)<1e-6,(name,t,sample)
 report['animation_end_poses']='folded 90 degrees / deployed 15 degrees'
 # Renderer decomposition at deployed pose must reproduce the actual editable model's world points.
 poses={b['name']:b['_points'] for b in build.common.visible_scene(d,{},0)}
 for name,origin in [('base',(0,0,0)),('face',(0,1.15,-2.5)),('turntable',(0,1.15,-2.5)),('carriage',(0,1.15,-2.5)),('legs',(0,0,0))]:
  part=build.part(d,name,origin);rot=build.anim.rot([15,0,0]) if name=='face' else np.eye(3)
  for b in build.common.visible_scene(part,{},0):assert mesh.same(b['_points']@rot.T+np.array(origin)*16,poses[b['name']]),b['name']
 report['renderer_decomposition_matches_editable_model']=True
 base_names={b['name'] for b in build.common.visible_scene(build.part(d,'base',(0,0,0)),{},0)}
 aim=next(a for a in d['animations'] if a['name']=='aim')
 start={b['name']:b['_points'] for b in build.common.visible_scene(d,aim,0)}
 end={b['name']:b['_points'] for b in build.common.visible_scene(d,aim,2)}
 assert all(mesh.same(start[n],end[n]) for n in base_names)
 assert not mesh.same(start['head_housing'],end['head_housing'])
 report['aim_animation_base_fixed_head_moves']=True
 with Image.open(OUT/'deploy.gif') as im:
  assert im.n_frames==33
  for i in range(im.n_frames):im.seek(i);im.convert('RGB').load()
 report['gif_frames']=33
 import imageio_ffmpeg
 subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-i',str(OUT/'deploy.mp4'),'-f','null','-'],check=True)
 report['mp4_decode']='PASS'
 with Image.open(OUT/'aim.gif') as im:
  assert im.n_frames==41
  for i in range(im.n_frames):im.seek(i);im.convert('RGB').load()
 subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-i',str(OUT/'aim.mp4'),'-f','null','-'],check=True)
 report['aim_gif_frames']=41
 (OUT/'validation.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
