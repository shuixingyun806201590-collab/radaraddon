#!/usr/bin/env python3
"""Real official mapped Minecraft client API compile plus real BufferBuilder / NativeImage regression checks.
Forge, optional DH worker, config and the unrelated outer renderer remain explicit module boundaries.
"""
from pathlib import Path
import argparse, importlib.util, os, subprocess
ROOT=Path(__file__).resolve().parents[3]
D='com/yourname/radaraddon/dhground/'
C=D+'client/'

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--output',required=True,type=Path)
    p.add_argument('--classpath',required=True,type=Path)
    p.add_argument('--scene',type=Path)
    p.add_argument('--stress',action='store_true')
    a=p.parse_args(); a.output.mkdir(parents=True,exist_ok=True)
    spec=importlib.util.spec_from_file_location('boundaries',ROOT/'tools/ai/farmesh_objects_review/run_client_review.py')
    b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b)
    stubs={n:s for n,s in b.STUBS.items() if not n.startswith(('net/minecraft/','com/mojang/','org/lwjgl/'))}
    stubs[C+'DhGroundMeshShader.java']='''package com.yourname.radaraddon.dhground.client;
import com.mojang.blaze3d.vertex.*;
public final class DhGroundMeshShader {public static final VertexFormat FORMAT=new VertexFormat(com.google.common.collect.ImmutableMap.<String,VertexFormatElement>builder()
 .put("Position",DefaultVertexFormat.ELEMENT_POSITION).put("UV0",DefaultVertexFormat.ELEMENT_UV0).put("Color",DefaultVertexFormat.ELEMENT_COLOR)
 .put("Normal",DefaultVertexFormat.ELEMENT_NORMAL).put("Padding",DefaultVertexFormat.ELEMENT_PADDING).put("UV2",DefaultVertexFormat.ELEMENT_UV2).build());}'''
    stubs[C+'DhGroundFrameClock.java']=stubs[C+'DhGroundFrameClock.java'].replace('public static final int UPLOAD=', 'static long frameStamp(){return 0;} static long lastWhole(){return 0;} static long wholeMedian(){return 0;} public static final int UPLOAD=')
    stubs[C+'DhGroundObjectDhSource.java']='''package com.yourname.radaraddon.dhground.client;
public final class DhGroundObjectDhSource {public static void tick(net.minecraft.client.multiplayer.ClientLevel w,Object c,net.minecraft.world.phys.Vec3 p,int r){}public static void clear(){}public static String status(){return "source boundary";}}'''
    stubs[C+'DhGroundNearCoverage.java']='''package com.yourname.radaraddon.dhground.client;
public final class DhGroundNearCoverage {static boolean sample(net.minecraft.world.phys.Vec3 c){return true;}static void bind(net.minecraft.client.renderer.ShaderInstance s,net.minecraft.world.phys.Vec3 c){}static int count(){return 0;}static void copyRectangles(int[]t,int o){}static String status(){return "boundary";}}'''
    stubs[C+'DhGroundMeshDh.java']='''package com.yourname.radaraddon.dhground.client;public final class DhGroundMeshDh {static boolean ownershipRequired(){return false;}}'''
    stubs[C+'DhGroundDhRange.java']='''package com.yourname.radaraddon.dhground.client;public final class DhGroundDhRange {static float blocks(){return 0;}}'''
    stubs[C+'DhGroundDhCoverage.java']='''package com.yourname.radaraddon.dhground.client;public final class DhGroundDhCoverage {static boolean ready(){return false;}static int count(){return 0;}static int minX(int n){return 0;}static int minZ(int n){return 0;}static int width(int n){return 16;}}'''
    files=[ROOT/'src/main/java'/D/('DhGroundObject'+name+'.java') for name in ('Chunk','Scan','FlightScan','Material','BiomeTint')]
    files+=sorted(p for p in (ROOT/'src/main/java'/C).glob('DhGroundObject*.java') if p.name not in ('DhGroundObjectDhSource.java','DhGroundObjectDhWork.java'))
    files += [ROOT/'src/main/java'/C/(n+'.java') for n in ['DhGroundPartBounds','DhGroundDhCoverageAtlas','DhGroundDhCoverageTexture','DhGroundGlState','DhGroundUploadPacer','FarObjectUploadErrors']]
    for n,s in stubs.items():
        f=a.output/'fixtures'/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);files.append(f)
    test=Path(__file__).with_name('RenderV2Checks.java')
    if test.exists():files.append(test)
    files.append(Path(__file__).with_name('ExportRenderScene.java'))
    files.append(Path(__file__).with_name('RenderV2Stress.java'))
    cp=a.classpath.read_text().strip();classes=a.output/'classes';classes.mkdir(exist_ok=True)
    cmd=['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,files)]
    r=subprocess.run(cmd,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (a.output/'compile.log').write_text(f'compiler_exit_code={r.returncode}\n'+r.stdout);print(r.stdout,end='')
    if r.returncode:return r.returncode
    print('Official mapped client 1.20.1 API compile: PASS (Forge / outer renderer / DH worker are explicit boundaries)',flush=True)
    if test.exists():
        r=subprocess.run(['java','-ea','-Xmx768m','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.RenderV2Checks'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (a.output/'checks.log').write_text(r.stdout);print(r.stdout,end='')
        if r.returncode:return r.returncode
    if a.stress:
        r=subprocess.run(['java','-ea','-Xmx1024m','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.RenderV2Stress'],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (a.output/'stress.log').write_text(r.stdout);print(r.stdout,end='')
        if r.returncode:return r.returncode
    if a.scene:
        r=subprocess.run(['java','-ea','-Xmx768m','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.ExportRenderScene',str(a.scene)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (a.output/'scene-export.log').write_text(r.stdout);print(r.stdout,end='');return r.returncode
    return 0
if __name__=='__main__':raise SystemExit(main())
