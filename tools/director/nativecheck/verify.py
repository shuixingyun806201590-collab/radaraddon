"""Cross-check a completed TK-017 ground trial against the director take and exported PNGs."""
from pathlib import Path
import collections,json,re,sys,wave

def require(ok,what):
    if not ok: raise ValueError(what)

def numbers(row):
    return dict(re.findall(r'(\w+)=([^\s]+)',row))

def verify(directory):
    log=(directory/(directory.name+'.log')).read_text(encoding='utf8',errors='replace')
    def rows(tag):return [line for line in log.splitlines() if tag in line]
    take=json.loads(next(directory.glob('*_native.json')).read_text(encoding='utf8'))
    export=directory/'exports'/take['takeId']
    manifest=json.loads((export/'manifest.json').read_text(encoding='utf8'))
    require(manifest['complete'] and rows('[NativeCheck]') and 'PASS ground' in rows('[NativeCheck]')[-1],'unfinished')
    require(not take['nativeDrops'] and not any(take['summary'][k] for k in
        ['droppedFrames','droppedEvents','droppedSounds']),'recording loss')
    fire=numbers(rows('[WalkerCheck] PASS')[0])
    require(fire['allied']=='true' and fire['held']=='true' and int(fire['confirmedShots'])>0 and
        fire['tank']==fire['TASK_STING'] and fire['tank']!=fire['ship'],'hull contact')
    events=take['events']
    parts=[e for e in events if e['type'] in {'PART_BREAK','PART_DETACH','TURRET_EJECT','COOKOFF'}]
    counts=collections.Counter(e['type'] for e in parts)
    require(len(counts)==4,'incomplete lifecycle')
    shot=next(e for e in parts if e['type']=='PART_BREAK')
    uid=shot['detail'].split('projectile=')[-1]
    require(len(uid)==36 and rows('launch native CBC AP test projectile='+uid+' ') and
        str(shot['shipId'])==fire['ship'],'unrelated fracture')
    confirmation=numbers(rows('[BreakCheck] PASS damage only')[0])
    tracks={b[0]:b for b in take['nativeBodies']}
    for event in parts:
        name=event['type']
        entity=event['entity']
        require(rows(f"[DirectorLife] {name} ship={event['shipId']} tick={event['t']} entity={entity}"),name)
        if name!='PART_BREAK':
            require(tracks[entity][-1][0][0]==event['t'],'debris and event disagree')
        if name=='PART_DETACH':
            source=event['detail'].split('source=')[-1]
            require(tracks[source][-1][-1][0]+1==event['t'],'part and debris handoff')
        for other in events:
            if other.get('serverTick')==event['serverTick'] and other.get('shipId')==event['shipId']:
                require(other['t']==event['t'],'destruction cues spread over multiple ticks')
        if name=='PART_BREAK':require(rows('restored joint '+entity),'lost pre-break mesh')
        if name=='PART_DETACH':require(rows('native limb '+entity),'lost limb')
        if name in ('TURRET_EJECT','COOKOFF'):
            key='turret' if name=='TURRET_EJECT' else 'smokingHull'
            require(entity==confirmation[key] and rows('native wreck '+entity) and
                str(event['shipId'])==fire['tank'],'incorrect wreck')
    cues=collections.Counter(e['detail'].split(';')[0] for e in events if e['type']=='NATIVE_FX_CUE')
    require(all(cues[k] for k in ('s50_pad','limb_break','shellrack_blast','hull_smoke')),'missing native cue')
    for segment in manifest['segments']:
        require(all((export/(segment['frames']%i)).is_file() for i in range(segment['frameCount'])),'PNG sequence')
    walk=manifest['segments'][0]
    a,b=walk['startTick'],walk['endTick']
    require(walk['camId']=='walk' and (b-a)==200 and walk['frameCount']==10*manifest['fps'],'duration')
    steps=sum(1 for e in events if e['type']=='SOUND' and 'servo_step' in e['path'] and a<=e['t']<b)
    require(steps>0,'no stepping sounds recorded')
    with wave.open(str(export/walk['audio']),'rb') as audio:
        require(audio.getnframes()==audio.getframerate()*10 and any(audio.readframes(audio.getnframes())),'silent track')
    # Four three-link walking limbs. The separate tail includes stationary base sections.
    groups=collections.defaultdict(list)
    for obj in tracks.values():
        if obj[1]=='joint' and str(obj[2])==fire['ship']:
            groups[obj[3]].append(len(set(tuple(p[1:]) for p in obj[-1] if a<=p[0]<b)))
    unique=[n for counts in groups.values() if len(counts)==3 for n in counts]
    require(len(unique)==12 and min(unique)>=150,'stale leg samples')
    require(manifest['missingModels']==0 and all(h[7] for h in take['hulls'] if str(h[0]) in
            (fire['ship'],fire['tank'])),'incomplete hull snapshot or missing model')
    return dict(take=take['takeId'],walker=fire['ship'],tank=fire['tank'],gunShots=int(fire['confirmedShots']),
        sting=fire['TASK_STING'],ap=uid,controlledCoreDamage=True,life=counts,cues=cues,
        replay=numbers(rows('[DirectorLife] tracks=')[0]),walkTicks=[a,b],steps=steps,
        rigCoalesced=take['rigCoalesced'],rigHeld=take['rigHeld'],distinctLegPoses=unique,
        missingModels=manifest['missingModels'],unavailableSounds=manifest['unavailableSounds'])

if __name__=='__main__':
    print(json.dumps(verify(Path(sys.argv[1])),indent=2))
