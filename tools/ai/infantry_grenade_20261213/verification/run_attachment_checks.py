#!/usr/bin/env python3
"""Execute actual SamNode/SamMeshVertices with genuine MC PoseStack/VertexConsumer and JOML."""
from pathlib import Path
import hashlib,json,os,subprocess
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3]
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    previous=json.loads((ROOT/'tools/ai/motor_artillery_20261213/api-evidence/api-command.json').read_text())
    javac=Path(previous[0]);java=javac.with_name('java')
    deps=[Path(p) for p in previous[previous.index('-cp')+1].split(os.pathsep) if not p.endswith('forge-entity-interface-only.jar')]
    cp=os.pathsep.join(map(str,deps));build=HERE/'build-attachment';build.mkdir(exist_ok=True)
    sources=[ROOT/'src/main/java/com/yourname/radaraddon/fleet/client'/(n+'.java') for n in ['SamNode','SamTrack','SamMeshVertices']]
    resources=[ROOT/'src/main/resources/assets/radaraddon/sam_models'/(n+'.json') for n in ['soldier_rifle_grenade','soldier_rifle_grenade_rig']]
    before={str(p.relative_to(ROOT)):sha(p) for p in sources+resources}
    cmd=[str(javac),'--release','17','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(build)]+list(map(str,sources))+[str(HERE/'GrenadeAttachmentChecks.java')]
    compile=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True)
    if compile.returncode:
        (evidence/'attachment.log').write_text(compile.stdout);print(compile.stdout);return compile.returncode
    run=subprocess.run([str(java),'-cp',str(build)+os.pathsep+cp,'com.yourname.radaraddon.fleet.client.GrenadeAttachmentChecks']+list(map(str,resources)),text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    record={'scope':'Actual SamNode sampled pose and arbitrary final blend values: attachSoldier coordinates/normals compared to actual drawSoldierArray/SamMeshVertices vertex submission, genuine Minecraft PoseStack/VertexConsumer and JOML','exitCode':run.returncode,'sourcesAndResources':before,'sourceUnchanged':all(sha(ROOT/p)==h for p,h in before.items()),'output':run.stdout,'notValidated':['Actual in-game OpenGL frame','Entity body yaw synchronization','Visible grenade item authored mesh']}
    (evidence/'attachment.log').write_text(run.stdout);(evidence/'attachment-result.json').write_text(json.dumps(record,indent=2)+'\n')
    print(run.stdout,end='');return run.returncode
if __name__=='__main__':raise SystemExit(main())
