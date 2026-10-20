"""Copy the exact existing shell-rack assets and record the runtime contract."""
from pathlib import Path
import json, shutil, hashlib, zipfile
ROOT=Path(__file__).resolve().parent
SRC=Path('D:/5/src/main/resources/assets/radaraddon')
dest=ROOT/'fx';dest.mkdir(exist_ok=True)
kinds=['shellrackexplodepraticle'+k for k in ('red','orange','yellow','black','redsmall','orangesmall','yellowsmall','gray','blacksmall')]
sequences={};hashes={}
for kind in kinds:
    refs=json.loads((SRC/'particles'/f'{kind}.json').read_text())['textures']
    sequences[kind]=[]
    for ref in refs:
        file=ref.split(':',1)[1]+'.png';source=SRC/'textures/particle'/file
        target=dest/Path(file).name;shutil.copy2(source,target)
        hashes[target.name]=hashlib.sha256(source.read_bytes()).hexdigest()
        sequences[kind].append(target.name)
sounds=json.loads((SRC/'sounds.json').read_text(encoding='utf-8'))
audio={};audio_origins={}
for name in ('shell_rack_explode','missile_explode','explode_far_sound3'):
    refs=sounds[name]['sounds'];ref=refs[0] if isinstance(refs[0],str) else refs[0]['name']
    source=SRC/'sounds'/(ref.split(':')[-1]+'.ogg')
    target=dest/(name+'.ogg')
    data=source.read_bytes();audio_origins[name]=str(source)
    if not data:
        original=Path("C:/Users/3k9s/Downloads/mianbao's modernwarfare-2.6.0-forge-1.20.1 (3).jar")
        with zipfile.ZipFile(original) as jar:
            entry=json.loads(jar.read('assets/mianbaos_modernwarfare/sounds.json'))[name]['sounds'][0]
            original_ref=entry if isinstance(entry,str) else entry['name']
            asset='assets/mianbaos_modernwarfare/sounds/'+original_ref.split(':')[-1]+'.ogg'
            data=jar.read(asset);audio_origins[name]=str(original)+'!/'+asset
    if not data: raise ValueError(f'Empty sound: {name}')
    target.write_bytes(data)
    hashes[target.name]=hashlib.sha256(data).hexdigest();audio[name]=target.name
manifest={
 'origin':'Existing radaraddon Bread shell-rack port; retained original assets',
 'runtime_entry':'com.yourname.radaraddon.magazine.ShellRackSpectacle.play(ServerLevel, Vec3, Scale.TINY)',
 'game_hook_status':'NOT_CONNECTED: original Tor/Gepard/T72 are currently art assets without registered game vehicle/death entry',
 'behavior_note':'Runtime procedure includes server explosions, living-entity fire and fragment entities. Invoke once server-side; do not also repeat the damage pipeline.',
 'sequences':sequences,'audio':audio,'audio_origins':audio_origins,'sha256':hashes,
 'source_schedule_seconds':{'blast':[0,5,10],'rack_sound':[0,3.75,7.5,11.25],'flame_interval':.1,'flame_stop':15,'embers_start':15,'embers_stop':45,'smoke_stop':60},
 'preview_note':'Same sprite/audio files and phase timing; browser particle motion and sizes are a presentation adaptation, not Minecraft execution.',
 'preview_blast_offset':.8,'turret_lift':.8,'first_ground_contact':3.6,'turret_settled':5.3
}
(dest/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf-8')
for name,rel in {'tor':'tor/model-original/tor_9k330.glb','gepard':'gepard/model-original/gepard.glb','t72':'t72/model-original/t72.glb'}.items():
    out=ROOT/'intact';out.mkdir(exist_ok=True);shutil.copy2(ROOT.parent/rel,out/(name+'.glb'))
print(json.dumps({'sprite_files':sum(len(s) for s in sequences.values()),'sounds':list(audio),'game_death_hook':False}))
