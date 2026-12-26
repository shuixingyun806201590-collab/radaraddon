#!/usr/bin/env python3
"""Production fine/coarse lifecycle with explicit fault-injection GL/network/model boundaries."""
from pathlib import Path
import argparse,importlib.util,os,subprocess
ROOT=Path(__file__).resolve().parents[3];D='com/yourname/radaraddon/dhground/';C=D+'client/'

def lifecycle_boundaries(stubs):
    # No live DH repository or shipyard in these tests. Compile the actual preview and
    # GPU classes; any unplanned read of an external DH page fails immediately.
    stubs[D+'DhGroundObjectDhAccess.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundObjectDhAccess {
    public boolean canReadRoofs(){return false;}
    public DhGroundObjectRoof roof(DhGroundObjectDhContext c,long page) throws ReflectiveOperationException {
        throw new AssertionError("unexpected DH repository access");
    }
}'''
    stubs[D+'DhGroundObjectRoof.java']='''package com.yourname.radaraddon.dhground;
public final class DhGroundObjectRoof {
    public int mask,minimum; public short[] y,floor; public int[] material,bed; public byte[] light;
}'''
    stubs['com/yourname/radaraddon/vs2/VS2ReflectionHelper.java']='''package com.yourname.radaraddon.vs2;
public final class VS2ReflectionHelper {
    public static boolean isShipyardClaimChunk(net.minecraft.client.multiplayer.ClientLevel world,int x,int z){return false;}
}'''
    stubs[C+'DhGroundDhCoverageTexture.java']='''package com.yourname.radaraddon.dhground.client;
final class DhGroundDhCoverageTexture {static void invalidatePair(){}}'''
    # The fault-injection harness counts Minecraft VertexBuffer uploads and retirement.
    # No packed shader is loaded. Native declarations deliberately fail on actual GL use.
    stubs['com/mojang/blaze3d/systems/RenderSystem.java']='''package com.mojang.blaze3d.systems;
public final class RenderSystem {
    public static boolean isOnRenderThread(){return net.minecraft.client.Minecraft.getInstance().isSameThread();}
    public static native int getShaderTexture(int unit);
}'''
    shader='net/minecraft/client/renderer/ShaderInstance.java'
    stubs[shader]=stubs[shader].replace('public class ShaderInstance {','''public class ShaderInstance {
    public Uniform MODEL_VIEW_MATRIX,PROJECTION_MATRIX;
    public native int getId(); public native Uniform getUniform(String name);
    public native void setSampler(String name,Object target); public native void apply(); public native void clear();
    ''').replace('class Uniform {','class Uniform {public native void set(org.joml.Matrix4f value);')
    for name,method in [
        ('DhGroundMeshShader','static net.minecraft.client.renderer.ShaderInstance get(){return null;}'),
        ('DhGroundMeshAfterPack','static native void beginTier(org.joml.Matrix4f v,org.joml.Matrix4f p,net.minecraft.client.renderer.ShaderInstance s);'),
        ('DhGroundObjectDhSource','static boolean hasData(){return false;}')]:
        key=C+name+'.java'
        stubs[key]=stubs[key].replace('class '+name+' {','class '+name+' {'+method)
    stubs['org/lwjgl/BufferUtils.java']='''package org.lwjgl;
public class BufferUtils {public static native java.nio.IntBuffer createIntBuffer(int n);}'''
    stubs['org/lwjgl/opengl/GL.java']='''package org.lwjgl.opengl;
public class GL {public boolean OpenGL33; public static native GL getCapabilities();}'''
    stubs['org/lwjgl/opengl/GL33C.java']='''package org.lwjgl.opengl;
import java.nio.IntBuffer;
public class GL33C {
    public static final int GL_NO_ERROR=0,GL_ACTIVE_ATTRIBUTES=35721,GL_INT_VEC4=35669,GL_ARRAY_BUFFER=34962,
        GL_ARRAY_BUFFER_BINDING=34964,GL_VERTEX_ARRAY_BINDING=34229,GL_INT=5124,GL_STATIC_DRAW=35044,GL_TRIANGLE_STRIP=5;
    public static native int glGetProgrami(int p,int k);
    public static native String glGetActiveAttrib(int p,int i,int n,IntBuffer size,IntBuffer type);
    public static native int glGetAttribLocation(int p,String name);
    public static native int glGetInteger(int k); public static native int glGetError();
    public static native int glGenVertexArrays(); public static native int glGenBuffers();
    public static native void glBindVertexArray(int v); public static native void glBindBuffer(int t,int b);
    public static native void glBufferData(int t,int[] data,int usage);
    public static native void glEnableVertexAttribArray(int i);
    public static native void glVertexAttribIPointer(int i,int n,int type,int stride,long offset);
    public static native void glVertexAttribDivisor(int i,int d);
    public static native void glDrawArraysInstanced(int m,int start,int n,int count);
    public static native void glDeleteVertexArrays(int v); public static native void glDeleteBuffers(int b);
}'''

def main():
    p=argparse.ArgumentParser();p.add_argument('--output',required=True,type=Path);p.add_argument('--joml',type=Path,default=ROOT.parent/'continent-real-runtime/bundled/META-INF/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar');p.add_argument('--fastutil',type=Path);a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
    spec=importlib.util.spec_from_file_location('old_boundaries',ROOT/'tools/ai/farmesh_objects_review/run_client_review.py');b=importlib.util.module_from_spec(spec);spec.loader.exec_module(b);stubs=dict(b.STUBS)
    stubs['net/minecraft/client/Minecraft.java']=stubs['net/minecraft/client/Minecraft.java'].replace(' public Object player=', ' public boolean MAIN_THREAD=true;public boolean isSameThread(){return MAIN_THREAD;}\n public Object player=')
    stubs[C+'DhGroundObjectMaterials.java']='''package com.yourname.radaraddon.dhground.client;import java.util.*;import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
final class DhGroundObjectMaterials {static boolean prepare(DhGroundObjectChunk[]c){return true;}static boolean prepare(DhGroundObjectCoarseChunk[]c){return true;}static Map<String,DhGroundObjectFaceMaterial> snapshot(){return Map.of();}static int color(Map<String,DhGroundObjectFaceMaterial>m,String i,int f,int c,int t){return c;}static String canonical(String s){return s;}static long identityBytes(String s){return 0;}static void reset(){}static String status(){return "model boundary";}}'''
    stubs[C+'DhGroundObjectShadows.java']='''package com.yourname.radaraddon.dhground.client;import com.yourname.radaraddon.dhground.DhGroundObjectChunk;import net.minecraft.world.phys.Vec3;
final class DhGroundObjectShadows {static void accept(DhGroundObjectChunk c,DhGroundObjectCoarseChunk d,Vec3 v){}static void revisit(DhGroundObjectChunk c,Vec3 v){}static void tick(Vec3 v){}static boolean uploadStep(){return false;}static void clear(){}static String status(){return "GL boundary";}}'''
    stubs[C+'DhGroundObjectDhSource.java']='''package com.yourname.radaraddon.dhground.client;final class DhGroundObjectDhSource {static void tick(net.minecraft.client.multiplayer.ClientLevel w,Object c,net.minecraft.world.phys.Vec3 v,int r){}static void clear(){}static String status(){return "DH worker boundary";}}'''
    mc='net/minecraft/client/Minecraft.java'
    stubs[mc]=stubs[mc].replace('public Object getConnection(){return connection;}', 'public Listener getConnection(){return this;}public boolean isConnected(){return true;}')
    cp=os.pathsep.join(str(path) for path in [a.joml, a.fastutil] if path)
    stubs[C+'DhGroundFrameClock.java']=stubs[C+'DhGroundFrameClock.java'].replace('public static final int UPLOAD=', 'static long frameStamp(){return 0;} static long lastWhole(){return 0;} static long wholeMedian(){return 0;} public static final int UPLOAD=')
    level='net/minecraft/client/multiplayer/ClientLevel.java'
    stubs[level]=stubs[level].replace('public Dimension dimension()', 'public int getMinBuildHeight(){return -64;}public Dimension dimension()')
    stubs['org/lwjgl/opengl/GL11.java']='package org.lwjgl.opengl;public class GL11 {public static final int GL_NO_ERROR=0,GL_INVALID_OPERATION=1282;public static int glGetError(){return 0;}}'
    lifecycle_boundaries(stubs)
    files=[ROOT/'src/main/java'/D/('DhGroundObject'+n+'.java') for n in ('Chunk','Scan','FlightScan','DhContext')]
    files.append(ROOT/'src/main/java'/D/'DhGroundMemoryGuard.java')
    for path in sorted((ROOT/'src/main/java'/C).glob('DhGroundObject*.java')):
        if path.name in ['DhGroundObjectMaterials.java','DhGroundObjectShadows.java','DhGroundObjectDhSource.java','DhGroundObjectDhWork.java','DhGroundObjectShadowReplay.java','DhGroundObjectShadowStamp.java','DhGroundObjectShadowUpdate.java']:continue
        files.append(path)
    files+=[ROOT/'src/main/java'/C/(n+'.java') for n in ['DhGroundPartBounds','DhGroundDhCoverageAtlas','DhGroundUploadPacer','FarObjectUploadErrors']]
    for name,body in stubs.items():
        file=a.output/'fixtures'/name;file.parent.mkdir(parents=True,exist_ok=True);file.write_text(body);files.append(file)
    files += [Path(__file__).with_name(name+'.java') for name in ['LifecycleV2Checks','RetirementV2Checks','BoundaryWakeChecks','AuthorityPressureRegression']];classes=a.output/'classes';classes.mkdir(exist_ok=True)
    r=subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17','-Xlint:-options','-encoding','UTF-8','-cp',cp,'-d',str(classes),*map(str,files)],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (a.output/'compile.log').write_text('compiler_exit_code='+str(r.returncode)+'\n'+r.stdout);print(r.stdout,end='')
    if r.returncode:return r.returncode
    for name,log in [('LifecycleV2Checks','lifecycle.log'),('RetirementV2Checks','retirement.log'),('BoundaryWakeChecks','boundary-wake.log'),('AuthorityPressureRegression','authority-pressure.log')]:
        r=subprocess.run(['java','-ea','-Xmx768m','-cp',str(classes)+os.pathsep+cp,'com.yourname.radaraddon.dhground.client.'+name],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (a.output/log).write_text(r.stdout);print(r.stdout,end='')
        if r.returncode:return r.returncode
    return 0
if __name__=='__main__':raise SystemExit(main())
