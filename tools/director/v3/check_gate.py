"""Read-only negative controls on an archived real take. No export or file writes."""
import argparse
import json
from pathlib import Path
from audit_take import read, fingerprint, armor_gate, line_gate, wing_gate

def test(folder):
    proof=json.loads((folder/"audit.json").read_text(encoding="utf8"))
    source=folder/proof["take"]
    field=folder/"field.tsv"
    if not proof["ok"] or fingerprint(source)!=proof["sha256"] or fingerprint(field)!=proof["notesSha256"]:
        raise ValueError("expected an accepted archive")
    raw=json.loads(source.read_text(encoding="utf8"))
    rows=read(field)
    for module in (line_gate, armor_gate, wing_gate):
        result=module.audit(rows,raw)
        if not result["ok"]:raise RuntimeError(result["issues"])
        print("PASS",module.__name__,"original")
    for module,kind,match in (
        (line_gate,"LINE_BOARD",""),(line_gate,"INF_FIRE",""),(line_gate,"INF_HIT",""),
        (armor_gate,"ARMOR_MOVE",""),(armor_gate,"S50_AI",""),(armor_gate,"CBC_RAW",""),
        (armor_gate,"ARMOR_LIFE","PART_BREAK"),(armor_gate,"ARMOR_LIFE","COOKOFF"),
        (armor_gate,"ARMOR_LIFE","TURRET_EJECT"),
        (wing_gate,"WING_JOIN","weapon=GUN"),(wing_gate,"WING_JOIN","weapon=BOMB"),
        (wing_gate,"WING_HULL","")):
        filtered=[row for row in rows if row[2]!=kind or match not in row[3]]
        if len(filtered)==len(rows):raise ValueError("no matching observations: "+kind+" "+match)
        result=module.audit(filtered,raw)
        if result["ok"]:raise RuntimeError("accepted absent "+kind+" "+match)
        print("PASS rejected missing",kind,match)

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("folder",type=Path)
    test(p.parse_args().folder)
