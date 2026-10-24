"""Copy exact current radaraddon FX assets for the standalone art preview."""
import argparse, hashlib, json, shutil, subprocess
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--source',default='D:/5-deploy');args=p.parse_args()
root=Path(args.source); dest=Path(__file__).resolve().parent/'preview/fx';dest.mkdir(exist_ok=True)
names=['textures/particle/explosionlarge_atlas.png','textures/particle/explosionsmall_atlas.png',
       *[f'textures/particle/warium_shock_ring_{i}.png' for i in range(1,5)],
       'textures/particle/warium_frag.png','sounds/jdam_explode_near.ogg','sounds/jdam_explode_far.ogg']
assets=[]
for name in names:
 src=root/'src/main/resources/assets/radaraddon'/name;target=dest/src.name
 if src.stat().st_size==0: raise ValueError(f'Empty source asset: {src}')
 shutil.copy2(src,target)
 assets.append({'source':'src/main/resources/assets/radaraddon/'+name,'file':target.name,
                'sha256':hashlib.sha256(target.read_bytes()).hexdigest(),'bytes':target.stat().st_size})
manifest={'source_commit':subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip(),
 'source_branch':subprocess.check_output(['git','branch','--show-current'],cwd=root,text=True).strip(),
 'copied_unchanged':True,'assets':assets,
 'runtime_reference':['client/NukeSpectacleRenderer.java','client/WariumBlastClient.java',
 'bread/client/particle/ExplosionlargeParticle.java','bread/client/particle/ExplosionsmallParticle.java'],
 'scope':'Same existing texture pixels and sound files; browser rendering and line-density timing are adapted. Not a Minecraft runtime capture.'}
(dest/'sources.json').write_text(json.dumps(manifest,indent=2),encoding='utf8')
print(json.dumps({'copied':len(assets),'source':manifest['source_commit']}))
