#!/usr/bin/env python3
"""Independent BB production before/after, packed BufferBuilder, installed consumer compatibility evidence."""
from pathlib import Path
import hashlib,os,subprocess,tempfile,re
ROOT=Path(__file__).resolve().parents[3];HERE=Path(__file__).resolve().parent
SRC=ROOT/'src/main/java/com/yourname/radaraddon/client/bb/BBModelRenderer.java'

def run(args):
    p=subprocess.run(args,capture_output=True,text=True,encoding='utf-8',errors='replace')
    if p.returncode:
        print(p.stdout);print(p.stderr);raise SystemExit(p.returncode)
    return p.stdout

def main():
    before=run(['git','-C',str(ROOT),'show','7e8cf3b3e^:src/main/java/com/yourname/radaraddon/client/bb/BBModelRenderer.java'])
    assert '.normal(normalMatrix,' in before and '.endVertex();' in before
    frozen=hashlib.sha256(SRC.read_bytes()).hexdigest()
    emb=ROOT/'libs/embeddium-0.3.31+mc1.20.1.jar'
    oculus=Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/大冒险海权论V2.3 海猴V1.0/mods/oculus-mc1.20.1-1.8.0.jar')
    sodium=run(['javap','-p','-c','-classpath',str(emb),'me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder'])
    full=re.split(r'\n  (?=\S)',sodium[sodium.index('public void m_5954_(float,'):])[0]
    assert 'Method m_5752_:()V' in full,'Installed full vertex must retain endVertex'
    iris=run(['javap','-p','-c','-v','-classpath',str(oculus),'net.irisshaders.iris.compat.sodium.mixin.vertex_format.MixinSodiumBufferBuilder'])
    assert 'method=["endVertex"]' in iris and 'fillExtendedData' in iris and 'iris$extending' in iris
    print('PASS installed Embeddium complete vertex invokes endVertex; Oculus extension hook still targets endVertex, tangent/mid-UV extension retained by dispatch',flush=True)
    cp=(ROOT/'build/ammo-height-review/classpath.txt').read_text(encoding='utf-8').strip()+os.pathsep+str(emb)
    with tempfile.TemporaryDirectory(prefix='bb-vertices-review-') as td:
        work=Path(td);old=work/'BBModelRendererBefore.java';old.write_text(before.replace('BBModelRenderer','BBModelRendererBefore'),encoding='utf-8');classes=work/'classes';classes.mkdir()
        print(run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-proc:none','-encoding','UTF-8','-cp',cp,'-d',str(classes),str(SRC),str(old),str(HERE/'BBVerticesCheck.java')]),end='')
        print(run(['java','-ea','-Xmx1g','-XX:ActiveProcessorCount=2','-cp',str(classes)+os.pathsep+cp,'BBVerticesCheck']),end='')
    assert frozen==hashlib.sha256(SRC.read_bytes()).hexdigest(),'Product source changed during check'

if __name__=='__main__':main()
