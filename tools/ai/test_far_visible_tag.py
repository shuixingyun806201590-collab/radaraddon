"""Source registration/tag audit for HSE-VIS-2. Fail on missing known projectiles or unresolved entity classes.

Run from a complete checkout: python tools/ai/test_far_visible_tag.py
The runtime audit additionally checks actual Forge RegistryObject/EntityType values (including map registrations).
"""
from pathlib import Path
import json
import re

ROOT=Path(__file__).resolve().parents[2]
JAVA=ROOT/"src/main/java"
TAGS=ROOT/"src/main/resources/data"

def tag(name,chain=()):
    if name in chain: raise ValueError("cyclic tag: "+name)
    ns,local=name.split(":",1)
    data=json.loads((TAGS/ns/"tags/entity_types"/(local+".json")).read_text(encoding="utf-8"))
    out=set()
    for item in data["values"]:
        key=item if isinstance(item,str) else item["id"]
        if key.startswith("#"): out.update(tag(key[1:],(*chain,name)))
        else: out.add(key)
    return out

def clean(s):
    # Preserve line structure and string literals; registry declaration regexes do not inspect comments.
    return re.sub(r"/\*.*?\*/|(?m://[^\n]*)","",s,flags=re.S)

P_ROOTS={"Projectile","AbstractArrow","ThrowableProjectile","ThrowableItemProjectile","ThrownItemProjectile",
         "AbstractHurtingProjectile","Fireball","SmallFireball","LargeFireball","AbstractCannonProjectile",
         "AbstractBigCannonProjectile","FuzedBigCannonProjectile","APShotProjectile","AbstractAutocannonProjectile","AbstractCannonTorpedoProjectile",
         "AbstractCannonShellProjectile","AbstractCannonShell"}
N_ROOTS={"Entity","LivingEntity","Mob","PathfinderMob","Monster","Animal","ArmorStand","Player",
         "FlyingMob","AbstractHorse","TamableAnimal","AgeableMob","ContraptionEntity","AbstractContraptionEntity",
         "ControlledContraptionEntity","OrientedContraptionEntity","ItemEntity","Boat","FallingBlockEntity"}

def simple(t): return t.rsplit(".",1)[-1].split("$")[-1]
sources={}
bases={}
for p in JAVA.rglob("*.java"):
    s=clean(p.read_text(encoding="utf-8"))
    sources[p]=s
    for name,parent in re.findall(r"\bclass\s+(\w+)\s+extends\s+([\w.]+)",s):
        bases.setdefault(name,set()).add(simple(parent))

def projectile(name,seen=()):
    name=simple(name)
    if name in P_ROOTS: return True
    if name in N_ROOTS: return False
    if name in seen or name not in bases: return None
    found={projectile(parent,(*seen,name)) for parent in bases[name]}
    return found.pop() if len(found)==1 else None

def registrations():
    result={}
    conflicts=[]
    def add(id,cls):
        id=id if ":" in id else "radaraddon:"+id
        if not id.startswith("radaraddon:"):return
        cls=simple(cls)
        old=result.setdefault(id,cls)
        if old!=cls:conflicts.append((id,old,cls))
    for p,s in sources.items():
        # Static Forge RegistryObject and literal factory helpers (Fleet cruise/mine).
        for cls,field,id in re.findall(r"\bRegistryObject\s*<\s*EntityType\s*<\s*([\w.]+)\s*>\s*>\s+(\w+)\s*=\s*[\w.]+\s*\(\s*\"([^\"]+)\"",s):
            add(id,cls)
        # Manual RegisterEvent: entity type field + helper.register(id("..."), FIELD).
        fields=dict((field,cls) for cls,field in re.findall(r"\bstatic\s+(?:final\s+)?EntityType\s*<\s*([\w.]+)\s*>\s+(\w+)\s*[;=]",s))
        # RegisterEvent also accepts named ResourceLocation constants, e.g. the squad grenade.
        if fields:
            ids = dict(re.findall(r'\bResourceLocation\s+(\w+)\s*=\s*new ResourceLocation\(\s*"radaraddon"\s*,\s*"([\w./-]+)"\s*\)',s))
            for key,field in re.findall(r'\bregister\s*\(\s*(\w+)\s*,\s*(\w+)\s*\)',s):
                if key in ids and field in fields:add(ids[key],fields[field])
        for id,field in re.findall(r"\bregister\s*\(\s*(?:\w+\.)?id\s*\(\s*\"([^\"]+)\"\s*\)\s*,\s*(\w+)\s*\)",s):
            if field in fields:add(id,fields[field])
        for field,cls,id in re.findall(r"\b(\w+)\s*=\s*EntityType\.Builder\s*\.\s*<([\w.]+)>of\([^;]*?\.build\(\s*\"([^\"]+)\"\s*\)",s,re.S):
            if field in fields:add(id,cls)
    kg=next((s for p,s in sources.items() if p.name=="KgBombType.java"),None)
    if kg is None:raise SystemExit("missing KgBombType")
    for name,id,bay in re.findall(r"\b([A-Z][A-Z0-9_]+)\(\s*\"([^\"]+)\"\s*,\s*\d+\s*,\s*(true|false)",kg):
        cls="KgFireBombtansheEntity" if name.startswith("FIRE") else "KgClusterBombtansheEntity" if name.startswith("CLUSTER") else "KgBombtansheEntity"
        add(id+"_bomb",cls)
        if bay=="true":add(id+"_bomb_compact","KgBombtansheEntity")
    if conflicts:raise SystemExit("conflicting source IDs: "+repr(conflicts))
    return result

def missing(required,visible,exempt):return sorted(required-visible-exempt)

def main():
    registered=registrations()
    visible=tag("radaraddon:far_visible_weapons")
    exempt=tag("radaraddon:far_visible_exempt")
    required={id for id,cls in registered.items() if projectile(cls) is True}
    unknown={id:cls for id,cls in registered.items() if projectile(cls) is None}
    # New factory classes must be classified, even if a literal ID parser didn't recognize their helper.
    builder_types={simple(t) for s in sources.values() for t in re.findall(r"\b(?:EntityType\.)?Builder\s*\.\s*<([\w.]+)>\s*of\(",s)}
    uncovered_builders={c for c in builder_types if projectile(c) is True and c not in registered.values()}
    absent=missing(required,visible,exempt)
    if absent:print("missing:",*absent,sep="\n")
    if unknown:print("unresolved:",unknown)
    if uncovered_builders:print("unmapped projectile factory classes:",sorted(uncovered_builders))
    if not required or absent or unknown or uncovered_builders:raise SystemExit(1)
    chosen=next(iter(required))
    assert chosen in missing(required,visible-{chosen},exempt-{chosen}),"negative mutation not detected"
    print(f"PASS: {len(registered)} source IDs, {len(required)} projectile IDs; removal rejected")

if __name__=="__main__":main()
