"""Collect the take and PNGs from this specific pool client before the pool removes it."""
from pathlib import Path
import hashlib,shutil,json,time,sys

def plan(take):
    def subjects(t):
        return {a["id"]:a for a in take["frames"][t]["actors"] if a["kind"]=="ship"}
    span=take["durationTicks"]
    # VS mass centres migrate while the legs and tail assemble. Allow two seconds for initial sync.
    start=next(i for i in range(45,min(70,span)) if subjects(i))
    sid=max(subjects(start), key=lambda k:subjects(start)[k]["pos"][1])
    p=subjects(start)[sid]["pos"]
    q=subjects(start+199)[sid]["pos"]
    direction=1 if q[2]>=p[2] else -1
    print("patrol",sid,p,q,flush=True)
    plan=dict(schemaVersion=2,takeId=take["takeId"],cameras=[],timeline=[],
              output=dict(width=960,height=540,fps=24,audio=True,subtitles=False))
    def cut(name,i,j,x,y,z,fov,a,b,target,speed=1):
        plan["cameras"].append(dict(camId=name,archetype="lineup_flyby",dollyStart=[x,y,z],
             dollyEnd=[x+a,y+.3,z+b],lookAt=target,fov=fov,smoothTauSec=.04,avoidOcclusion=False))
        plan["timeline"].append(dict(camId=name,startTick=i,endTick=j,speed=speed))
    # Stay within vanilla's 32-block particle radius of the near pads and wreck.
    cut("walk",start,start+200,p[0]+32,p[1]-8,p[2]+4*direction,62,-2,q[2]-p[2]-7*direction,
            [(q[0]+p[0])/2,p[1]+2.2,(p[2]+q[2])/2])
    br=next((e for e in take["events"] if e["type"]=="PART_BREAK"),None)
    die=next((e for e in take["events"] if e["type"]=="COOKOFF"),None)
    if br and die:
        mid=min(br["t"]+18,(br["t"]+die["t"])//2)
        incoming=max(mid,die["t"]-20)
        x,y,z=br["pos"]
        lo=max(start+200,br["t"]-28)
        end=min(span,die["t"]+48)
        speed=(mid-lo+end-incoming)/160
        cut("joint",lo,mid,x+31,max(p[1]-5,y+1),z-8,53,-5,12,[x,y-2,z],speed)
        x,y,z=die["pos"]
        cut("eject",incoming,end,x+27,y+6,z-11,78,-2,10,[x,y+8,z],speed)
    else:
        if span<start+240: raise ValueError('recording too short')
        cut("observe",start+200,start+240,q[0]+46,q[1],q[2]+15,56,-3,-3,q,.25)
    return plan

def anchor_plan(take,uuid):
    actor="living_"+uuid
    run=0
    for frame in take["frames"]:
        seen=next((a for a in frame["actors"] if a["id"]==actor and a["kind"]=="living"
                   and a["type"]=="radaraddon:friendly_soldier"),None)
        if not seen:
            run=0
            continue
        if not run or frame["t"]!=start+run:
            run=0
            start=frame["t"]
            x,y,z=seen["pos"]
        run+=1
        if run>=100:break
    else:raise ValueError("No continuous 100 ticks for "+actor)
    return dict(schemaVersion=2,takeId=take["takeId"],
        output=dict(width=960,height=540,fps=8,audio=False,subtitles=False),
        cameras=[dict(camId="anchor",archetype="lineup_flyby",dollyStart=[x-2,y+1.4,z+5],
            dollyEnd=[x+2,y+1.8,z+5.6],lookAtEntity=actor,fov=52,smoothTauSec=.05,avoidOcclusion=False)],
        timeline=[dict(camId="anchor",startTick=start,endTick=start+100,speed=.25)])

def anchor_report(out,take,item):
    folder=out/"exports"/item["takeId"]
    manifest=json.loads((folder/"manifest.json").read_text())
    segment,=manifest["segments"]
    full=(folder/segment["frames"]).parent
    partial,=[d for d in folder.glob("run_*/shot_001") if d!=full]
    frames=sorted(full.glob("*.png"))
    aborted=len(list(partial.glob("*.png")))
    actor=item["cameras"][0]["lookAtEntity"]
    if not (manifest["complete"] and segment["camId"]=="anchor" and
            segment["frameCount"]==len(frames)==40 and 3<=aborted<len(frames)):
        raise ValueError(f"invalid export counts {aborted=} full={len(frames)}")
    for i,p in enumerate(frames):
        with p.open("rb") as f:header=f.read(24)
        if (p.name!=f"{i:06}.png" or header[:8]!=b"\x89PNG\r\n\x1a\n" or
            [int.from_bytes(header[j:j+4],"big") for j in (16,20)]!=[manifest["width"],manifest["height"]]):
            raise ValueError(f"Invalid PNG {p}")
    for key,i in (("first",0),("middle",len(frames)//2),("last",-1)):
        shutil.copy2(frames[i],out/f"anchor-{key}.png")
    info=dict(takeId=item["takeId"],subject=actor,ticks=take["durationTicks"],
              recordedFrames=sum(any(a["id"]==actor for a in f["actors"]) for f in take["frames"]),
              abortedFrames=aborted,completeFrames=len(frames),width=manifest["width"],height=manifest["height"],
              missingModels=manifest["missingModels"],firstSha256=hashlib.sha256(frames[0].read_bytes()).hexdigest())
    (out/"anchor-report.json").write_text(json.dumps(info,indent=2))
    print(info,flush=True)

def collect(jar,out):
    game=None
    with jar.open("rb") as f:sha=hashlib.file_digest(f,"sha256").digest() if hasattr(hashlib,"file_digest") else hashlib.sha256(f.read()).digest()
    while not game:
        for test in Path("/tmp/tk017_pool/clients").glob("*/mods/tk017-test.jar"):
            if (not test.is_symlink() and not (test.parents[1]/"native.done").exists() and
                    test.stat().st_size==jar.stat().st_size and hashlib.sha256(test.read_bytes()).digest()==sha):
                game=test.parents[1]
                break
        time.sleep(1)
    print("game",game,flush=True)
    anchor=jar.name=="check-anchor.jar"
    try:
        receive(game,out,anchor)
    except Exception as exc:
        if anchor and game.exists():(game/"anchor-error.txt").write_text(str(exc))
        raise
    finally:
        if anchor:
            for name in ("anchor-check.txt","anchor-subject.txt","anchor-error.txt"):
                if (game/name).is_file():shutil.copy2(game/name,out/name)

def receive(game,out,anchor):
    root=game/"config/radaraddon/director"
    while game.exists():
        if anchor and (game/"native.done").exists():return
        file=next((root/"takes").glob("*_native.json"),None)
        if file:break
        time.sleep(.1 if anchor else .5)
    else:return
    shutil.copy2(file,out/file.name)
    take=json.loads(file.read_text())
    item=anchor_plan(take,(game/"anchor-subject.txt").read_text().strip()) if anchor else plan(take)
    tmp=root/"plan.tmp"
    tmp.write_text(json.dumps(item,indent=2))
    tmp.replace(root/"native.json")
    print(item,flush=True)
    folder=root/"exports"/item["takeId"]
    marker=game/"anchor-ready" if anchor else folder/"manifest.json"
    while game.exists() and not marker.exists():
        if anchor and (game/"native.done").exists():return
        time.sleep(.1 if anchor else .5)
    if not game.exists():return
    shutil.copytree(folder,out/"exports"/item["takeId"])
    shutil.copy2(root/"native.json",out/"native.json")
    if anchor:anchor_report(out,take,item)
    (game/"collected").touch()

if __name__=='__main__':
    collect(Path(sys.argv[1]),Path(sys.argv[2]))
