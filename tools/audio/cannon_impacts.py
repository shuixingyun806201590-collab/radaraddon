"""Rebuild the aircraft/CBC shared impact pools from the two supplied effect ZIPs.

python -B tools/audio/cannon_impacts.py PS.zip SQ.zip [--write]
Uses NumPy, FFmpeg, and the archive digests in cannon20.py. No existing hit/ Ogg is changed.
The proof records input SHA-256 hashes and the output-to-input map for every new clip.
"""
import argparse
import hashlib
import json
import re
import subprocess
from concurrent.futures import ThreadPoolExecutor
from functools import lru_cache
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from cannon20 import ARCHIVES, ASSETS, FFMPEG, PS, RATE, ROOT, SQ, decode, ffmpeg, samples
from cannon_bursts import OUT, add, band, cut, taper

PROOF = Path(__file__).with_name("cannon_impacts_provenance.json")
SOUNDS = ASSETS/"sounds.json"
OLD = ROOT/"art/hit_audio/manifest.json"
SHELL = "PS/PostScriptum/Audio/Impacts/Shell_impacts/"
ECHO = "PS/PostScriptum/Audio/Echoes/"
BLAST = "PS/PostScriptum/Audio/Explosion/Shell_explosions/"
SQI = "SQ/Audio/Impacts/"
HIT = SQI+"Bullethits/"
PASS = SQI+"Bulletpassbys/"
CRACK = PASS+"Cracks/"
AP = HIT+"30mm/AP/"
DEBRIS = SQI+"Explosions/Debris/"
PLATE = SHELL+"Hull/3p/"
RICO = HIT+"Vehicle/Rico50cal/"
MATERIALS = ("wood","earth","water","concrete")
WEIGHTS = ("small","medium","large")
VIEWS = ("near","mid","far")
SPECIAL = ("ignite","internal","airburst")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def legacy(ps, sq):
    """Source verification is by bytes. Nine old outputs refer to a renamed source directory."""
    originals = json.loads(OLD.read_bytes())
    retained = {}
    for item in originals:
        path = ROOT/item["output"]
        assert sha(path.read_bytes()) == item["sha256"], path
        matches = []
        for source in item["sources"]:
            rel = source["file"].removeprefix("Game/").replace("/Shell_Debris/", "/Shell_impacts/")
            assert rel.startswith(("Audio/Impacts/", "PostScriptum/Audio/"))
            for archive,prefix,key in ((ps,PS,"PS/"),(sq,SQ,"SQ/")):
                if prefix+rel in archive.NameToInfo and sha(archive.read(prefix+rel)) == source["sha256"]:
                    matches.append(key+rel)
                    break
            else:
                break
        else:
            retained["radaraddon:hit/"+path.stem] = matches
    assert len(originals)==216 and len(retained)==132
    return retained


def plans(events, retained):
    # Existing verified variants keep their order. Some legacy distant pools share a file.
    for ci, size in enumerate(WEIGHTS):
        for vi, zone in enumerate(VIEWS):
            for kind in ("ricochet","nonpen","penetrate",*MATERIALS,"sub","super"):
                if kind in MATERIALS:
                    event = f"hit_surface_{size}_{kind}_{zone}"
                elif kind in ("sub","super"):
                    event = f"flyby_{size}_{kind}_{zone}"
                else:
                    event = f"hit_{kind}_{size}_{zone}"
                keep = [s for s in events[event]["sounds"] if s["name"] in retained]
                events[event]["sounds"] = keep
                for j in range(5-len(keep)):
                    name=f"contact/{event}_{j+1}"
                    keep.append({"name":"radaraddon:cannon_mix/"+name,"stream":False})
                    yield name,kind,ci,vi,j
    for kind in SPECIAL:
        for vi,zone in enumerate(VIEWS[:1] if kind=="ignite" else VIEWS):
            key = kind if kind=="ignite" else kind+"."+zone
            refs=[]
            events["cannon_mix."+key] = {"subtitle":"subtitles.radaraddon.cannon_"+kind,"sounds":refs}
            for j in range(3):
                name=f"payload/{key.replace('.','_')}_{j+1}"
                refs.append({"name":"radaraddon:cannon_mix/"+name,"volume":1,"pitch":1,"stream":False,
                             "attenuation_distance":40 if kind=="ignite" else 640})
                yield name,kind,2,vi,j


def library(ps,sq):
    # Only named non-vocal effects folders are read. Stable lexical ordering is pinned by ZIP hashes.
    @lru_cache(None)
    def bank(directory):
        archive, prefix = (ps,PS) if directory.startswith("PS/") else (sq,SQ)
        folder = prefix + directory[3:]
        names = sorted(name[len(prefix):] for name in archive.namelist()
                       if name.endswith(".ogg") and name.rsplit("/",1)[0]==folder)
        if not names:
            raise KeyError(directory)
        return [directory[:3]+name for name in names]

    @lru_cache(192)
    def get(name):
        archive, prefix = (ps,PS) if name.startswith("PS/") else (sq,SQ)
        raw = archive.read(prefix+name[3:])
        pcm = decode(raw)
        # Gate against the actual transient, not the pre-roll in the source.
        edge = np.argmax(abs(pcm) > np.max(abs(pcm))*.045)
        return pcm[max(0,edge-30):], sha(raw)

    def source(directory, pick):
        names = bank(directory)
        name = names[pick % len(names)]
        return name, *get(name)
    return source


def render(source,kind,c,v,j):
    # Small uses .50 / thin-surface strikes, medium 30 mm, large hull and heavy debris.
    span = (340,483,704)[c] + v*84 + j*9
    rate = (1.10,1.00,.87)[c] * (1.01,.98,.94)[v] * (1.01,.972,1.05,.934,1)[j]
    lo, hi = (110,70,47)[c], (14800,7390,3650)[v]
    transient = (kind in MATERIALS or kind=="super") and c<2 or kind=="nonpen" and c==0
    target = (-23 if transient else -20)-2*v
    uses, clips = [], []
    def layer(folder, gain, delay=0, pace=1, width=None, trim=0):
        k = len(uses)
        name,pcm,digest = source(folder, 6+j+v*5+c*13+k*7)
        uses.append((name,digest))
        x = cut(pcm,trim,min(span-delay,width or span),rate*pace,.24 if not delay else 1.2,.35)
        if not np.all(np.isfinite(x)):
            raise ValueError(name)
        clips.append((delay,gain,x))

    if kind=="ricochet":
        # Metal contact and a separate receding whine. No second strike.
        layer((HIT+"Vehicle/RicoSmall",RICO+"Outside",SHELL+"Ricochet/EXT/"+("Close" if not v else "Mid"))[c],1)
        layer(PASS+"Ricos/Small",.76 if c<2 else .31,12+j*3,.95)
        layer(HIT+"Metal_target",.27,0,1.02,87)
    elif kind=="nonpen":
        # A stopped round rings the outside of the plate, without an interior debris burst.
        layer((HIT+"Metal_target",AP+"Metal",PLATE+"Impact")[c],1)
        layer((HIT+"Metal_Barrel",HIT+"Metal_Container",SQI+"Vehicles/LargeImpact/LightVehicle")[c],.59,4,.88,span*.7)
        layer(ECHO+"Impacts/Shells",(.13,.24,.43)[v],22,.94)
    elif kind=="penetrate":
        layer((HIT+"Metal_Thin_Small",AP+"Metal",PLATE+"Impact")[c],.87)
        layer((HIT+"Vehicle/RicoSmall/Inside",RICO+"Inside",PLATE+"Debris")[c],.82,7+j*2)
        layer((DEBRIS+"Metal_thin/Mono",SQI+"Vehicles/MetalDebris/ArmoredMedium",
               SQI+"Vehicles/Impact_AT_FRAG_Heavy")[c],.49,20+j*4)
    elif kind in MATERIALS:
        small,medium,large,chips = {
            "wood": (HIT+"Wood/Wood_solid/Small",AP+"Wood",AP+"Wood",DEBRIS+"Wood/Mono"),
            "earth": (HIT+"Dirt_Gravel",AP+"Dirt",SHELL+"Dirt/Impact",SHELL+"Dirt/Debris"),
            "water": (HIT+"Water/Medium",AP+"Water",DEBRIS+"Water/Initial",DEBRIS+"Water/Trickle"),
            "concrete": (HIT+"Concrete_50cal",AP+"Concrete",SHELL+"Brick_concrete/Impact",SHELL+"Brick_concrete/Debris")
        }[kind]
        layer((small,medium,large)[c],1)
        layer(chips,.44 if kind!="water" else .63,14+j*4,1.04)
        if c==2 or v>0:
            layer((medium if c==2 else AP+"Distant"),.45 if c==2 else .22,5,.92)
    elif kind in ("super","sub"):
        span=(285,395,561)[c]+45*v+j*7
        whizz=PASS+"Wizzes/"+("9mm/Medium" if c==0 else "40mm/Medium")
        if kind=="super":
            crack = (CRACK+("50cal","50cal/medium","50cal/far")[v] if c==0 else
                     CRACK+"30mm/"+("Close" if not v else "Far"))
            layer(crack,1)
            layer(whizz,.48,8+j*3)
            layer(CRACK+"Crack_Hiss"+("/Far" if v else ""),.37,2)
        else:
            layer(whizz,1)
            layer(SQI+"Shockwaves/Whoosh/Default",.55,3+j*2)
        if c==2:
            layer("PS/PostScriptum/Audio/Impacts/FlyBy/Shell",.42,8,.95,span-12,72*j)
    elif kind=="ignite":
        # The short fuse sizzle is deliberately quieter than the armour strike.
        span,rate,lo,hi,target=245+j*31,1.02+j*.04,850,12800,-33
        layer("SQ/Audio/Ambient/Fires/Vehicles/Large/Sizzling",.82,0,1,None,280+j*458)
        layer(SQI+"Destructibles/FOB/Sparks",.24,8+j*4,1.12,122)
        layer(SQI+"Weapon_cache/Damage/Popping/Ignite",.31,13,1.24,126)
    elif kind=="internal":
        span,rate,lo,hi,target=(390,492,719)[v],1.18-.04*j,58,(5000,3100,1800)[v],-21-v*2
        layer("PS/PostScriptum/Audio/Vehicle_damage/Armour/Ammo_explosion/Explosion/Close",.76)
        layer(RICO+"Inside",.68,3,.82)
        layer(SQI+"Vehicles/MetalDebris/ArmoredMedium",.48,26+j*4)
        layer(BLAST+"Small/"+("Close","Mid","Far")[v],(.28,.49,.77)[v],7,.94)
    elif kind=="airburst":
        # Fragment crack over a short atmospheric tail. No ground/debris contact.
        span,rate,lo,hi,target=(779,933,1320)[v],1.12-.03*j,85,(15500,9500,5330)[v],-20-v*2
        layer(BLAST+"20mm_HE/"+("Close","Mid","Far")[v],.91)
        layer(CRACK+"30mm/"+("Close" if not v else "Far"),.93,1,1.11,182)
        layer(HIT+"23mm/HE/"+("Default/ZU23" if not v else "Mid"),.46,13+j*4)
        layer(ECHO+"Explosion/Shell/"+("Close_stereo" if not v else "Mid"),.42,36+j*6)
    else:
        raise ValueError(kind)
    raw=taper(band(add(span,*clips),lo,hi),.38,span*.20)
    return raw,target,uses

def master(raw,target,limit=.60):
    # Integrated mono loudness in 400 ms windows, advanced in 100 ms hops.
    n=1 << (len(raw)+RATE//2).bit_length()
    f=np.fft.rfftfreq(n,1/RATE)
    highpass=f*f/(f*f+38**2)
    shelf=np.sqrt((1+2.512*(f/1520)**4)/(1+(f/1520)**4))
    weight=highpass*shelf
    def loud(x):
        energy=np.fft.irfft(np.fft.rfft(x,n)*weight,n=n)**2
        d=RATE//10
        p=np.cumsum(np.r_[0.,energy])[::d]
        meters=(p[4:]-p[:-4])/(4*d)
        meters=meters[meters>1e-7]
        return 10*np.log10(np.mean(meters[meters>np.mean(meters)*.1]))-.691
    gain=10**((target-loud(raw))/20)
    for _ in range(4):
        x=raw*gain
        y=x/(1+(x/limit)**6)**(1/6)
        gain*=10**((target-loud(y))/20)
    return y


def encode(y):
    return ffmpeg(y.astype("<f4").tobytes(), "-f","f32le","-ar",str(RATE),"-ac","1","-i","pipe:0",
                  "-map_metadata","-1","-c:a","libvorbis","-q:a","4","-fflags","+bitexact",
                  "-flags:a","+bitexact","-f","ogg")


def check(data):
    fmt=data.index(b"\x01vorbis")+11
    assert data[fmt]==1 and int.from_bytes(data[fmt+1:fmt+5],"little")==RATE
    command=[FFMPEG,"-hide_banner","-nostats","-i","pipe:0","-af","apad=pad_dur=2,ebur128=peak=sample",
             "-f","null","-","-map","0:a","-f","f32le","pipe:1"]
    run=subprocess.run(command,input=data,capture_output=True,check=True)
    text=run.stderr.decode(errors="replace")
    lufs=float(re.findall(r"I:\s+(-?[\d.]+) LUFS",text)[-1])
    x=np.frombuffer(run.stdout,dtype="<f4")
    peak=float(np.max(abs(x)))
    assert .001<np.max(abs(x[:samples(20)])) and np.max(abs(x[-42:]))<.012
    return lufs,peak


def sync(events, keys):
    # Keep all unrelated entries and formatting unchanged. The existing hit entries are single-line.
    lines=SOUNDS.read_text(encoding="utf-8").splitlines()
    seen=set()
    for i,line in enumerate(lines):
        entry=re.match(r'^  "((?:hit_|flyby_|cannon_mix\.(?:ignite|internal|airburst))[^"]*)": ',line)
        if not entry or entry[1] not in keys:
            continue
        key=entry[1]
        assert line.rstrip().endswith(("}", "},"))
        lines[i]='  "'+key+'": '+json.dumps(events[key])+("," if line.endswith(",") else "")
        seen.add(key)
    if seen!=keys:
        assert lines[-1]=="}" and lines[-2].endswith("}")
        lines[-2]+=","
        missing=sorted(keys-seen)
        lines[-1:-1]=['  "'+key+'": '+json.dumps(events[key])+("," if i+1<len(missing) else "")
                       for i,key in enumerate(missing)]
    new="\n".join(lines)+"\n"
    assert json.loads(new)==events
    SOUNDS.write_text(new,encoding="utf-8",newline="\n")


def build(ps,sq,write):
    events=json.loads(SOUNDS.read_bytes())
    kept=legacy(ps,sq)
    work=list(plans(events,kept))
    keys={name.split("/")[1].rsplit("_",1)[0] for name,*_ in work if name.startswith("contact/")}
    assert len(keys)==81 and len(work)==279
    keys.update(k for k in events if k.startswith(("cannon_mix.ignite","cannon_mix.internal.","cannon_mix.airburst.")))
    assert len(keys)==88
    assert {s["name"] for k in keys for s in events[k]["sounds"] if s["name"].startswith("radaraddon:hit/")}==set(kept)
    source=library(ps,sq)
    def process(job):
        name,kind,c,v,j=job
        raw,target,uses=render(source,kind,c,v,j)
        limit=.60
        clip=master(raw,target,limit)
        for attempt in range(4):
            data=encode(clip)
            level,peak=check(data)
            if peak<=.745 and abs(level-target)<=1.4:
                break
            scale=10**((target-level)/20)
            if peak*scale>.72:
                limit*=.66/(peak*scale)
                clip=master(raw,target,limit)
            else:
                clip*=scale
        else:
            raise ValueError((name,peak,level,target))
        return name,data,uses,target,level,peak
    with ThreadPoolExecutor(max_workers=4) as pool:
        batch=list(pool.map(process,work))
    assert len(set(sha(entry[1]) for entry in batch))==len(work)
    # Paths and hashes are indexed once. Retained hashes and original recipes are in art/hit_audio.
    evidence={"archives":dict(zip(("PS","SQ"),ARCHIVES)), "legacy_manifest":sha(OLD.read_bytes()),
              "legacy_sources":kept,"source_hashes":{},"new_effects":{}}
    for name,data,uses,target,level,peak in batch:
        evidence["source_hashes"].update(dict(uses))
        evidence["new_effects"][name]={"inputs":[k for k,_ in uses],"sha256":sha(data),
                                        "target_lufs":target,"lufs":level,"peak":round(peak,5)}
        file=OUT/(name+".ogg")
        if write:
            file.parent.mkdir(exist_ok=True,parents=True)
            file.write_bytes(data)
        assert file.read_bytes()==data,name
    if write:
        PROOF.write_text(json.dumps(evidence,indent=2)+"\n",encoding="utf-8",newline="\n")
        sync(events,keys)
    assert json.loads(SOUNDS.read_bytes())==events
    assert json.loads(PROOF.read_bytes())==evidence
    print(f"81 pools x 5; {len(kept)} unique verified legacy assets; 258 new contacts; 7 x 3 new payloads")
    print(f"{len(evidence['source_hashes'])} inputs, {sum(len(b[1]) for b in batch)} bytes. "
          f"Peak {max(b[5] for b in batch):.4f}. Worst target error {max(abs(b[3]-b[4]) for b in batch):.2f} LU.")


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zips",nargs=2,type=Path)
    parser.add_argument("--write",action="store_true")
    args=parser.parse_args()
    for path,expected in zip(args.zips,ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f,"sha256").hexdigest()!=expected:
                raise ValueError("Wrong archive digest or order")
    with ZipFile(args.zips[0]) as ps, ZipFile(args.zips[1]) as sq:
        build(ps,sq,args.write)


if __name__=="__main__":
    main()
