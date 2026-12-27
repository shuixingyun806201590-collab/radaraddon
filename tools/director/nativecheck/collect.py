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

def collect(jar,out):
    game=None
    with jar.open("rb") as f:sha=hashlib.file_digest(f,"sha256").digest() if hasattr(hashlib,"file_digest") else hashlib.sha256(f.read()).digest()
    while not game:
        for test in Path("/tmp/tk017_pool/clients").glob("*/mods/tk017-test.jar"):
            if test.stat().st_size==jar.stat().st_size and hashlib.sha256(test.read_bytes()).digest()==sha:
                game=test.parents[1]
                break
        time.sleep(1)
    print("game",game,flush=True)
    root=game/"config/radaraddon/director"
    while game.exists():
        file=next((root/"takes").glob("*_native.json"),None)
        if file:break
        time.sleep(.5)
    else:return
    shutil.copy2(file,out/file.name)
    take=json.loads(file.read_text())
    item=plan(take)
    tmp=root/"plan.tmp"
    tmp.write_text(json.dumps(item,indent=2))
    tmp.replace(root/"native.json")
    print(item,flush=True)
    folder=root/"exports"/item["takeId"]
    while game.exists() and not (folder/"manifest.json").exists():time.sleep(.5)
    if not game.exists():return
    shutil.copytree(folder,out/"exports"/item["takeId"])
    shutil.copy2(root/"native.json",out/"native.json")
    (game/"collected").touch()

if __name__=='__main__':
    collect(Path(sys.argv[1]),Path(sys.argv[2]))
