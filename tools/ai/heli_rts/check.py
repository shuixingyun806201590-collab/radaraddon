"""Exercise production timing and verify registry/model coverage from the current worktree."""
import json
from pathlib import Path
import subprocess,sys,tempfile

root=Path(__file__).resolve().parents[3]
src=root/"src/main/java/com/yourname/radaraddon"
assets=root/"src/main/resources/assets/radaraddon"
a=src/"ai/tac"

def data(p):
    return json.loads(p.read_text(encoding="utf-8-sig"))
def read(p):
    return p.read_text(encoding="utf-8")

variants=data(assets/"blockstates/weapon_hardpoint_placeholder.json")["variants"]
for facing in ("north","east","south","west","up","down"):
    for slot in ("primary","secondary","wingtip"):
        k="facing="+facing+",type="+slot
        model=variants[k]["model"].split(":")[1]
        assert (assets/"models"/(model+".json")).is_file(), k
for lang in ("zh_cn","en_us"):
    assert data(assets/"lang"/(lang+".json"))["block.radaraddon.weapon_hardpoint_placeholder"]
reg=read(src/"bread/init/MianbaosModernwarfareModBlocks.java")
for id in ["rack","mixedrack","close_missile_1rack","rocketpod"]+["rocketpod_"+str(i) for i in range(1,15)]+["mixedracklasermissile_"+str(i) for i in range(1,5)]:
    assert '"'+id+'"' in reg, id
for id in ("spike_nlos_box","kh38mt_rack"):
    assert '"'+id+'"' in read(src/"fleet/FleetLauncherKind.java")
op=read(src/"campaign/client/OperationScreen.java").split("boolean mouseClicked(")[1]
assert op.index("supply.picking()")<op.index("heli.click(")<op.index("new com.yourname.radaraddon.client.worldmap.RegionMapMenu")
assert "AAM_REFILL" not in read(a/"HeliPilot.java")
assert "HeliPilot.AGM_ROUNDS" not in read(a/"GaSupport.java")
assert "gun.virtual(true)" in read(a/"HeliPilot.java")
assert "ai_controlled" in read(a/"HeliWeapons.java")
print("PASS 18 directional hardpoint variants, 24 racks, language, UI and reload wiring")
if "--resources" not in sys.argv:
    with tempfile.TemporaryDirectory() as tmp:
        t=Path(tmp)/"TriggerChecks.java"
        t.write_text(read(Path(__file__).with_name("TriggerChecks.java.txt")),encoding="utf-8")
        subprocess.run(["javac","-J-Xmx128m","-proc:none","-encoding","UTF-8","-d",tmp,str(t),str(a/"HeliRules.java"),str(a/"HeliTrigger.java")],check=True)
        subprocess.run(["java","-Xmx64m","-ea","-cp",tmp,"com.yourname.radaraddon.ai.tac.TriggerChecks"],check=True)
