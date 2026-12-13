#!/usr/bin/env python3
"""Compile exact production model-partition methods, execute with actual Gson and shipped JSON."""
from pathlib import Path
import argparse,hashlib,json,shutil,subprocess
HERE=Path(__file__).resolve().parent;ROOT=HERE.parents[3]

def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def method(source,declaration):
    start=source.index(declaration);begin=source.index('{',start);depth=1;end=begin+1
    while depth:
        if source[end]=='{':depth+=1
        elif source[end]=='}':depth-=1
        end+=1
    return source[start:end]

def main():
    p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);p.add_argument('--gson',type=Path,required=True);args=p.parse_args()
    source=ROOT/'src/main/java/com/yourname/radaraddon/client/RcwsGroupedModel.java'
    resource=ROOT/'src/main/resources/assets/radaraddon/models/custom/yao_kong_wu_qi_zhan__xing_lu_se_.json'
    data=resource.read_bytes();blob=hashlib.sha1(('blob '+str(len(data))+'\0').encode()+data).hexdigest()
    assert blob=='3a6a6a288449d4b928d81bf2b25e8dd7507745b6','Resource is not the immutable shipped original'
    text=source.read_text();parts=[method(text,'static JsonArray[] legacyParts('),method(text,'private static boolean walkLegacy(')]
    before=sha(source);build=HERE/'build/model';build.mkdir(parents=True,exist_ok=True);classes=build/'classes';classes.mkdir(exist_ok=True)
    extracted=build/'RcwsLegacyPartsExtract.java';extracted.write_text('package com.yourname.radaraddon.client;\nimport com.google.gson.*;import java.util.Map;\npublic final class RcwsLegacyPartsExtract {\n'+'\n'.join(parts)+'\n}\n')
    command=[str(args.jdk/'bin/javac'),'--release','17','-proc:none','-encoding','UTF-8','-cp',str(args.gson),'-d',str(classes),str(extracted),str(HERE/'ModelPartitionTest.java')]
    c=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    evidence=HERE/'evidence';evidence.mkdir(exist_ok=True);(evidence/'compile-model.log').write_text(c.stdout)
    if c.returncode:print(c.stdout);raise SystemExit(c.returncode)
    command=[str(args.jdk/'bin/java'),'-cp',str(classes)+':'+str(args.gson),'com.yourname.radaraddon.client.ModelPartitionTest',str(resource)]
    r=subprocess.run(command,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(evidence/'model-result.log').write_text(r.stdout);print(r.stdout,end='')
    record={'status':'PASS' if r.returncode==0 and sha(source)==before else 'FAIL','productionFile':str(source.relative_to(ROOT)),'sourceSha256':before,'extractedMethods':[{'declaration':p.split('{',1)[0].strip(),'sha256':hashlib.sha256(p.encode()).hexdigest()} for p in parts],'sourceUnchangedDuringTest':sha(source)==before,'resource':str(resource.relative_to(ROOT)),'immutableBaseline':'863789e6b86a354ce432184222c224ae12f94d29','resourceGitBlob':blob,'resourceSha256':sha(resource),'gsonSha256':sha(args.gson),'jdk':str(args.jdk),'compileExitCode':c.returncode,'testExitCode':r.returncode,'notValidated':['Minecraft block model baking/OpenGL rendering','Native texture atlas loading']}
    (evidence/'model-result.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n');raise SystemExit(r.returncode)
if __name__=='__main__':main()
