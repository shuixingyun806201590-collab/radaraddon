"""Fail closed on incomplete or unattributed gameplay. Does not issue export commands or edit original takes."""
import argparse, collections, hashlib, json, math, re
from pathlib import Path
import wing_gate, armor_gate, line_gate
from shoot_v3 import SHIP, fingerprint

def read(path):
    rows=[]
    with path.open(encoding="utf8") as stream:
        for i,s in enumerate(stream):
            if i>=200000 or len(s)>8300:raise ValueError("event budget")
            age,rec,kind,*payload=s.rstrip("\r\n").split(" ",3)
            rows.append((int(age),int(rec),kind,payload[0] if payload else ""))
    return rows

def gate(game,playback_release=SHIP,*,read_only=False):
    root=game/"config/radaraddon/director"
    take_file,=list((root/"takes").glob("take_*_v3.json"))
    take=json.loads(take_file.read_text(encoding="utf8"))
    events=game/"field.tsv"
    rows=read(events)
    issues=[]
    checks=(game/('capture-checks.txt' if (game/'play-v3m').exists() else 'checks.txt')).read_text(encoding='utf8').splitlines()
    if not any(" sealed " in line for line in checks) or not any("/director rec stop" in line for line in checks):
        issues.append("incomplete recording")
    if any(" FAIL " in line for line in checks):issues.append("field crew error")
    if not any(kind=="OFFICIAL" and rest==SHIP for _,_,kind,rest in rows):issues.append("unauthenticated build")
    if (playback_release!=SHIP and not (game/'play-v3m').is_file()) or fingerprint(game/"mods"/"early-warning-0.1.7.0.jar")!=playback_release:
        issues.append("build changed")
    clocks={int(v.split()[0]):r for a,r,k,v in rows if k=="CLOCK"}
    if not clocks or len(clocks)!=take["durationTicks"] or any(i not in clocks for i in range(take["durationTicks"])):
        issues.append("missing director sample(s)")
    if any(take["summary"][k] for k in ("droppedFrames","droppedEvents","droppedSounds")) or take["nativeDrops"]:
        issues.append("capture stream over budget")
    if len(take["frames"])!=take["durationTicks"]:issues.append("frame loss")
    actual=collections.Counter(e["type"] for e in take["events"])
    if dict(actual)!=take["summary"]["counts"]:issues.append("take counts disagree")
    for name in ("PART_BREAK","PART_DETACH","COOKOFF","TURRET_EJECT","NATIVE_FX_CUE"):
        if not actual[name]:issues.append("missing "+name)
    if not any(e["type"]=="NATIVE_FX_CUE" and e.get("detail")=="shellrack_blast" for e in take["events"]):
        issues.append("no shellrack blast")
    if not any(e["type"]=="NATIVE_FX_CUE" and e.get("detail")=="shellrack_flames" for e in take["events"]):
        issues.append("no shellrack chain")
    result={"take":take_file.name,"sha256":fingerprint(take_file),"notesSha256":fingerprint(events),
            "durationTicks":take["durationTicks"],"nativeDrops":take["nativeDrops"],"events":dict(actual),
            "hulls":{str(v[0]):v[7] for v in take.get("hulls",[])}}
    for label,func in [("trench",line_gate.audit),("armor",armor_gate.audit),("wing",wing_gate.audit)]:
        item=func(rows,take)
        result[label]=item
        if not item["ok"]:issues.append(label+" failed: "+str(item["issues"]))
    for id in (result["wing"].get("leader"),result["wing"].get("wing")):
        if id and not any(str(h[0])==str(id) and h[7] and h[8] for h in take.get("hulls",[])):
            issues.append("missing aircraft model "+str(id))
    result["ok"]=not issues
    result["issues"]=issues
    if read_only:
        return result
    (root/"audit.json").write_text(json.dumps(result,indent=2,ensure_ascii=False,allow_nan=False),encoding="utf8")
    lines=["RAW "+take_file.name+" sha256="+result["sha256"],"COUNTS "+str(actual),
           "HULLS "+str(result["hulls"])]
    for label in ("trench","armor","wing"):
        item=result[label]
        brief={k:v for k,v in item.items() if k in ("ok","span","gaps","moves","fire","hit","volleys","leader","wing","pass","gun","bomb","egressRec","formedRec","gunRec","bombRec","issues") and not(label=="wing" and k=="fire")}
        lines.append(label.upper()+" "+json.dumps(brief,ensure_ascii=False,allow_nan=False))
    armor=result["armor"]
    for field in ("recordedEvents","duel","breaks","cookoffs"):
        lines.append(field.upper()+" "+json.dumps(armor.get(field),ensure_ascii=False,allow_nan=False))
    lines += ["PASS" if not issues else "REJECT "+str(issues)]
    (root/"gate.txt").write_text("\n".join(lines)+"\n",encoding="utf8")
    print(*lines,sep="\n",flush=True)
    return result

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("game",type=Path)
    args=parser.parse_args()
    raise SystemExit(0 if gate(args.game)["ok"] else 2)
