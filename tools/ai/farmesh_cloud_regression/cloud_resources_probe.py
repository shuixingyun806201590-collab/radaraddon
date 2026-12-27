#!/usr/bin/env python3
"""Compile production cloud resource methods and full state guards as Java.

The GL boundary is an allocation/state recorder with injected failures. This
checks Java ownership and restoration, not native driver behavior or Forge.
Native shader rendering is covered separately by the cloud GL probes.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client/cloud"
PREFIX = "src/main/java/" + PACKAGE + "/"


def method(source, name):
    match = re.search(r"    (?:private|public) static \w+ " + name + r"\(", source)
    if not match:
        raise ValueError("Missing production method: " + name)
    opening = source.index("{", match.start())
    depth, end = 1, opening + 1
    while depth:
        if end >= len(source):
            raise ValueError("Unclosed method: " + name)
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[match.start():end]


GL = r'''
package org.lwjgl.opengl;
import java.nio.*;
import java.util.*;
public final class GL33C {
    @@CONSTANTS@@
    public static final Set<Integer> textures=new HashSet<>(),fbos=new HashSet<>(),vaos=new HashSet<>();
    public static final Map<Integer,int[]> images=new HashMap<>(),drawBuffers=new HashMap<>();
    public static final Map<Integer,Map<Integer,Integer>> parameters=new HashMap<>(),attachments=new HashMap<>();
    public static final int[] texture2=new int[16],texture3=new int[16],samplers=new int[16],viewport=new int[4];
    public static final int[][] masks=new int[8][4];
    public static final Map<Integer,Integer> values=new HashMap<>();
    public static final Set<Integer> enabled=new HashSet<>();
    public static int active,read,draw,program,vao,unpackBuffer,next=100,checks,uploads,failCheck,failUpload;
    public static boolean depthWrite,uploadError;
    public static final RuntimeException UPLOAD_FAILURE=new IllegalStateException("injected texture upload");
    public static final Error UPLOAD_ERROR=new AssertionError("injected native allocation error");
    public static void reset(){
        textures.clear();fbos.clear();vaos.clear();images.clear();drawBuffers.clear();parameters.clear();attachments.clear();
        values.clear();enabled.clear();Arrays.fill(texture2,0);Arrays.fill(texture3,0);Arrays.fill(samplers,0);Arrays.fill(viewport,0);
        for(int[] mask:masks)Arrays.fill(mask,1);
        active=read=draw=program=vao=unpackBuffer=checks=uploads=failCheck=failUpload=0;depthWrite=uploadError=false;
    }
    public static int glGenTextures(){int id=++next;textures.add(id);return id;}
    public static int glGenFramebuffers(){int id=++next;fbos.add(id);attachments.put(id,new HashMap<>());return id;}
    public static int glGenVertexArrays(){int id=++next;vaos.add(id);return id;}
    public static void glDeleteTextures(int id){if(!textures.remove(id))throw new AssertionError("double/foreign texture delete "+id);images.remove(id);parameters.remove(id);}
    public static void glDeleteFramebuffers(int id){if(!fbos.remove(id))throw new AssertionError("double/foreign FBO delete "+id);attachments.remove(id);drawBuffers.remove(id);}
    public static void glDeleteVertexArrays(int id){if(!vaos.remove(id))throw new AssertionError("double/foreign VAO delete "+id);}
    public static void glActiveTexture(int value){active=value-GL_TEXTURE0;}
    public static void glBindTexture(int target,int id){(target==GL_TEXTURE_2D?texture2:texture3)[active]=id;}
    public static void glBindSampler(int unit,int id){samplers[unit]=id;}
    public static void glBindFramebuffer(int target,int id){if(target==GL_FRAMEBUFFER||target==GL_READ_FRAMEBUFFER)read=id;if(target==GL_FRAMEBUFFER||target==GL_DRAW_FRAMEBUFFER)draw=id;}
    public static void glFramebufferTexture2D(int target,int attachment,int textureTarget,int id,int level){attachments.get(draw).put(attachment,id);}
    public static void glDrawBuffers(int[] values){drawBuffers.put(draw,values.clone());}
    public static void glDrawBuffer(int value){drawBuffers.put(draw,new int[]{value});}
    public static void glReadBuffer(int value){}
    public static int glCheckFramebufferStatus(int target){return ++checks==failCheck?-700:GL_FRAMEBUFFER_COMPLETE;}
    public static void glTexImage2D(int target,int level,int format,int w,int h,int border,int components,int type,ByteBuffer data){
        if(++uploads==failUpload){if(uploadError)throw UPLOAD_ERROR;throw UPLOAD_FAILURE;}
        if(unpackBuffer!=0||glGetInteger(GL_UNPACK_ALIGNMENT)!=1||glGetInteger(GL_UNPACK_ROW_LENGTH)!=0)
            throw new AssertionError("upload inherits external unpack layout");
        images.put(texture2[active],new int[]{format,components,w,h});
    }
    public static void glTexParameteri(int target,int key,int value){parameters.computeIfAbsent(texture2[active],k->new HashMap<>()).put(key,value);}
    public static void glBindBuffer(int target,int id){unpackBuffer=id;}
    public static void glPixelStorei(int key,int value){values.put(key,value);}
    public static int glGetInteger(int key){
        if(key==GL_ACTIVE_TEXTURE)return GL_TEXTURE0+active;
        if(key==GL_READ_FRAMEBUFFER_BINDING)return read;if(key==GL_DRAW_FRAMEBUFFER_BINDING)return draw;
        if(key==GL_CURRENT_PROGRAM)return program;if(key==GL_VERTEX_ARRAY_BINDING)return vao;
        if(key==GL_TEXTURE_BINDING_2D)return texture2[active];if(key==GL_TEXTURE_BINDING_3D)return texture3[active];
        if(key==GL_SAMPLER_BINDING)return samplers[active];if(key==GL_PIXEL_UNPACK_BUFFER_BINDING)return unpackBuffer;
        return values.getOrDefault(key,0);
    }
    public static void glGetIntegerv(int key,IntBuffer out){for(int i=0;i<4;i++)out.put(i,viewport[i]);}
    public static void glGetIntegeri_v(int key,int index,IntBuffer out){
        if(key!=GL_COLOR_WRITEMASK)throw new AssertionError("unexpected indexed query");
        for(int i=0;i<4;i++)out.put(i,masks[index][i]);
    }
    public static void glColorMaski(int index,boolean r,boolean g,boolean b,boolean a){
        masks[index]=new int[]{r?1:0,g?1:0,b?1:0,a?1:0};
    }
    public static boolean glGetBoolean(int key){return depthWrite;}
    public static boolean glIsEnabled(int key){return enabled.contains(key);}
    public static void glEnable(int key){enabled.add(key);}public static void glDisable(int key){enabled.remove(key);}
    public static void glDepthMask(boolean value){depthWrite=value;}
    public static void glViewport(int x,int y,int w,int h){viewport[0]=x;viewport[1]=y;viewport[2]=w;viewport[3]=h;}
    public static void glUseProgram(int id){program=id;}public static void glBindVertexArray(int id){vao=id;}
    public static void glBlendFuncSeparate(int a,int b,int c,int d){values.put(GL_BLEND_SRC_RGB,a);values.put(GL_BLEND_DST_RGB,b);values.put(GL_BLEND_SRC_ALPHA,c);values.put(GL_BLEND_DST_ALPHA,d);}
    public static void glBlendEquationSeparate(int a,int b){values.put(GL_BLEND_EQUATION_RGB,a);values.put(GL_BLEND_EQUATION_ALPHA,b);}
    public static String state(){return active+"/"+read+"/"+draw+"/"+program+"/"+vao+"/"+depthWrite+"/"+Arrays.toString(viewport)+
        Arrays.toString(texture2)+Arrays.toString(texture3)+Arrays.toString(samplers)+Arrays.deepToString(masks)+new TreeMap<>(values)+new TreeSet<>(enabled)+"/"+unpackBuffer;}
}
'''

JAVA = r'''
package com.yourname.radaraddon.dhground.client.cloud;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.util.*;
import org.lwjgl.opengl.GL33C;
import static org.lwjgl.opengl.GL33C.*;
public final class CloudResourcesProbe {
    private static final CloudPixelUnpack UNPACK=new CloudPixelUnpack();
    private static final class DepthFormat { void reset() {} }
    private static final DepthFormat DEPTH_BLIT=new DepthFormat();
    private static final int MAX_CLOUD_WIDTH=960,MAX_CLOUD_HEIGHT=600;
    private static final int[] TARGETS=new int[2],COLORS=new int[2],META=new int[2];
    private static CloudProgram march,resolve,composite;
    private static Object world;
    private static int noise,shape,vao,depthTarget,sceneDepth,width,height,halfWidth,halfHeight;
    private static int traceTarget,traceColor,traceMeta,quality=1;
    private static boolean validHistory,cloudReady,effectsDepthReady,failed,frameActive;
    private static int assertions,failures;
    private static String group;
    private static final Map<String,Integer> groups=new LinkedHashMap<>();
    private static final List<String> errors=new ArrayList<>();
    @@METHODS@@
    private static void check(boolean ok,String label){assertions++;groups.merge(group,1,Integer::sum);if(!ok){failures++;errors.add(group+": "+label);}}
    private static void fresh(){
        GL33C.reset();Arrays.fill(TARGETS,0);Arrays.fill(COLORS,0);Arrays.fill(META,0);
        noise=shape=vao=depthTarget=sceneDepth=width=height=halfWidth=halfHeight=traceTarget=traceColor=traceMeta=0;
        march=resolve=composite=null;validHistory=cloudReady=effectsDepthReady=failed=frameActive=false;world=null;
        RenderSystem.pending.clear();CloudProgram.closed=0;
    }
    private static void unpackSeed(){
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER,817);
        glPixelStorei(GL_UNPACK_ALIGNMENT,8);glPixelStorei(GL_UNPACK_ROW_LENGTH,17);glPixelStorei(GL_UNPACK_IMAGE_HEIGHT,23);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS,3);glPixelStorei(GL_UNPACK_SKIP_ROWS,4);glPixelStorei(GL_UNPACK_SKIP_IMAGES,2);
        glPixelStorei(GL_UNPACK_SWAP_BYTES,1);glPixelStorei(GL_UNPACK_LSB_FIRST,1);
    }
    private static String unpackState(){return GL33C.unpackBuffer+":"+new TreeMap<>(GL33C.values);}
    private static void checkReleased(String label){
        check(textures.isEmpty()&&fbos.isEmpty(),label+" all texture/FBO handles released");
        check(width==0&&height==0&&halfWidth==0&&halfHeight==0,label+" all extents cleared");
        check(!validHistory&&!cloudReady&&!effectsDepthReady,label+" old history and scene invalidated");
    }
    private static void image(int id,int format,int w,int h,int filter,String label){
        int[] value=images.get(id);check(value!=null&&value[0]==format&&value[2]==w&&value[3]==h,label+" format and size");
        Map<Integer,Integer> p=parameters.getOrDefault(id,Map.of());
        check(p.getOrDefault(GL_TEXTURE_MIN_FILTER,-1)==filter&&p.getOrDefault(GL_TEXTURE_MAG_FILTER,-1)==filter,label+" filtering");
        check(p.getOrDefault(GL_TEXTURE_WRAP_S,-1)==GL_CLAMP_TO_EDGE&&p.getOrDefault(GL_TEXTURE_WRAP_T,-1)==GL_CLAMP_TO_EDGE,label+" clamped footprint");
    }
    private static void sizes(){
        group="resize_and_reuse";fresh();unpackSeed();String unpack=unpackState();
        int[][] sizes={{2,2},{3,5},{127,65},{1920,1080},{2561,1441},{7680,4320},{2,4096}};
        for(int[] size:sizes){
            Set<Integer> oldTextures=new HashSet<>(textures),oldFbos=new HashSet<>(fbos);
            validHistory=cloudReady=effectsDepthReady=true;resize(size[0],size[1]);
            check(Collections.disjoint(oldTextures,textures)&&Collections.disjoint(oldFbos,fbos),"resize releases prior generation");
            check(textures.size()==7&&fbos.size()==4,"bounded seven textures/four FBOs");
            check(width==size[0]&&height==size[1],"display dimensions retained");
            check(halfWidth>=2&&halfWidth<=960&&halfHeight>=2&&halfHeight<=600&&(halfWidth&1)==0&&(halfHeight&1)==0,"capped even internal extent");
            check(!validHistory&&!cloudReady&&!effectsDepthReady,"resize invalidates both inputs");
            image(sceneDepth,GL_DEPTH_COMPONENT24,width,height,GL_NEAREST,"scene");
            image(traceColor,GL_RGBA16F,halfWidth/2,halfHeight/2,GL_NEAREST,"compact trace");
            image(traceMeta,GL_RG32F,halfWidth/2,halfHeight/2,GL_NEAREST,"compact metadata");
            for(int i=0;i<2;i++){image(COLORS[i],GL_RGBA16F,halfWidth,halfHeight,GL_LINEAR,"history colour");image(META[i],GL_RGBA32F,halfWidth,halfHeight,GL_NEAREST,"history evidence");}
            check(unpack.equals(unpackState()),"all allocations restore external unpack state");
        }
        releaseTargets();checkReleased("release");releaseTargets();checkReleased("idempotent release");
    }
    private static void allocationFailures(){
        group="allocation_failure_cleanup";
        for(int slot=1;slot<=7;slot++){
            fresh();unpackSeed();String unpack=unpackState();GL33C.failUpload=slot;
            try{resize(1920,1080);check(false,"upload "+slot+" must propagate");}
            catch(RuntimeException actual){check(actual==GL33C.UPLOAD_FAILURE,"original upload exception preserved "+slot);}
            checkReleased("upload "+slot);check(unpack.equals(unpackState()),"failed upload restores unpack "+slot);
            releaseTargets();GL33C.failUpload=0;resize(128,64);
            check(textures.size()==7&&fbos.size()==4,"retry after upload failure "+slot);releaseTargets();
        }
        for(int slot=1;slot<=4;slot++){
            fresh();GL33C.failCheck=slot;
            try{resize(127,65);check(false,"incomplete FBO "+slot+" must propagate");}
            catch(IllegalStateException expected){check(expected.getMessage().contains("Cloud framebuffer"),"FBO failure retained "+slot);}
            checkReleased("FBO "+slot);releaseTargets();
        }
        fresh();unpackSeed();String unpack=unpackState();GL33C.failUpload=7;GL33C.uploadError=true;
        try{resize(128,64);check(false,"allocation Error must propagate");}
        catch(Error actual){check(actual==GL33C.UPLOAD_ERROR,"original Error preserved");}
        checkReleased("allocation Error");check(unpack.equals(unpackState()),"Error restores unpack");
    }
    private static void restoration(){
        group="full_state_restore";Random random=new Random(74123);
        for(int n=0;n<64;n++){
            fresh();unpackSeed();
            for(int i=0;i<16;i++){glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,1000+random.nextInt(1000));glBindTexture(GL_TEXTURE_3D,2000+random.nextInt(1000));glBindSampler(i,3000+i);}
            glActiveTexture(GL_TEXTURE0+random.nextInt(16));glBindFramebuffer(GL_READ_FRAMEBUFFER,6001);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,6002);
            glViewport(3,7,1920+n,1080);glUseProgram(617);glBindVertexArray(618);
            glBlendFuncSeparate(4,5,6,7);glBlendEquationSeparate(8,9);glDepthMask((n&1)==0);
            for(int c:new int[]{GL_DEPTH_TEST,GL_BLEND,GL_CULL_FACE,GL_SCISSOR_TEST,GL_STENCIL_TEST})if(random.nextBoolean())glEnable(c);
            for(int i=0;i<masks.length;i++)glColorMaski(i,random.nextBoolean(),random.nextBoolean(),random.nextBoolean(),random.nextBoolean());
            int[] foreign=masks[2].clone();
            String before=GL33C.state();CloudGlState guard=new CloudGlState();guard.save();
            check(!glIsEnabled(GL_STENCIL_TEST),"stencil predicate is suspended for cloud drawing");
            check(Arrays.equals(masks[0],new int[]{1,1,1,1})&&Arrays.equals(masks[1],masks[0]),"cloud color and metadata are writable");
            check(Arrays.equals(masks[2],foreign),"external draw buffer mask remains intact");
            for(int i=0;i<9;i++)check(samplers[i]==0,"all cloud sampler units unbound, including water repair and ground lighting");
            check(samplers[9]==3009,"unit 9 remains foreign-owned");
            glBindFramebuffer(GL_FRAMEBUFFER,123);glViewport(0,0,9,13);glUseProgram(70);glBindVertexArray(71);
            glBlendFuncSeparate(11,12,13,14);glBlendEquationSeparate(15,16);glDepthMask(!GL33C.depthWrite);
            for(int c:new int[]{GL_DEPTH_TEST,GL_BLEND,GL_CULL_FACE,GL_SCISSOR_TEST}){if(glIsEnabled(c))glDisable(c);else glEnable(c);}
            for(int i=0;i<9;i++){glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,8100+i);glBindTexture(GL_TEXTURE_3D,8200+i);glBindSampler(i,8300+i);}
            guard.restore();check(before.equals(GL33C.state()),"all captured state restored exactly, case "+n);
        }
    }
    private static void reloading(){
        group="deferred_reload";fresh();resize(128,64);noise=glGenTextures();shape=glGenTextures();vao=glGenVertexArrays();
        march=new CloudProgram();resolve=new CloudProgram();composite=new CloudProgram();
        world=new Object();failed=frameActive=validHistory=cloudReady=effectsDepthReady=true;reload();
        check(RenderSystem.pending.size()==1,"reload scheduled on render queue");check(!textures.isEmpty()&&CloudProgram.closed==0,"no resource mutation before queued task");
        RenderSystem.runPending();checkReleased("reload");check(vaos.isEmpty(),"reload releases VAO");
        check(CloudProgram.closed==3,"reload closes all three programs");
        check(march==null&&resolve==null&&composite==null&&noise==0&&shape==0&&vao==0,"reload clears handles");
        check(!failed&&!frameActive&&world==null,"reload resets ownership and failure gate");
        reload();RenderSystem.runPending();checkReleased("repeated reload");check(CloudProgram.closed==3,"programs are not closed twice");
        resize(1920,1080);check(textures.size()==7&&fbos.size()==4,"rebuild after reload");releaseTargets();
    }
    private static String quoted(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
    public static void main(String[] args){
        sizes();allocationFailures();restoration();reloading();
        List<String> gs=new ArrayList<>();for(var e:groups.entrySet())gs.add(quoted(e.getKey())+":"+e.getValue());
        List<String> es=new ArrayList<>();for(String e:errors)es.add(quoted(e));
        System.out.println("{\"checks\":"+assertions+",\"failed\":"+failures+",\"groups\":{"+String.join(",",gs)+"},\"failures\":["+String.join(",",es)+"]}");
    }
}
final class CloudProgram{static int closed;void close(){closed++;}}
final class CloudPrefixVolume{static void release(){}}
final class CloudTerrain{static void reset(){}}
final class StormCloudFootprint{static void clear(){}}
final class CloudGroundShadow{static void invalidate(){}static void release(){}}
final class RegionalPrecipitationRenderer{static void release(){}}
final class StormWeatherVisual{static void release(){}}
'''


def execute(root):
    paths = [PREFIX + name for name in ("CumulusRenderer.java", "CloudGlState.java", "CloudPixelUnpack.java")]
    sources = {path: (root / path).read_text() for path in paths}
    extracted = {name: method(sources[paths[0]], name) for name in
                 ("bindTexture", "texture", "resize", "checkFramebuffer", "releaseTargets", "reload")}
    java = JAVA.replace("@@METHODS@@", "\n".join(extracted.values()))
    names = sorted(set(re.findall(r"\bGL_[A-Z0-9_]+\b", java + GL + "".join(sources.values()))))
    constants = "\n".join("public static final int " + name + "=" + str(33984 if name == "GL_TEXTURE0" else i + 1000) + ";"
                          for i, name in enumerate(names))
    stubs = {
        "org/lwjgl/opengl/GL33C.java": GL.replace("@@CONSTANTS@@", constants),
        "org/lwjgl/BufferUtils.java": "package org.lwjgl;public final class BufferUtils {public static java.nio.IntBuffer createIntBuffer(int n){return java.nio.ByteBuffer.allocateDirect(n*4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();}}",
        "com/mojang/blaze3d/systems/RenderSystem.java": "package com.mojang.blaze3d.systems;public final class RenderSystem{public static final java.util.List<Runnable> pending=new java.util.ArrayList<>();public static void recordRenderCall(Runnable r){pending.add(r);}public static void runPending(){while(!pending.isEmpty())pending.remove(0).run();}}",
        "com/yourname/radaraddon/client/WeatherParticlePass.java": "package com.yourname.radaraddon.client;public final class WeatherParticlePass{public static void beginFrame(){}}",
        PACKAGE + "/CloudResourcesProbe.java": java,
        PACKAGE + "/CloudGlState.java": sources[paths[1]],
        PACKAGE + "/CloudPixelUnpack.java": sources[paths[2]],
    }
    with tempfile.TemporaryDirectory(prefix="cloud-resources-") as temp:
        temp = Path(temp)
        for path, text in stubs.items():
            target = temp / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)
        classes = temp / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(classes), *map(str, temp.rglob("*.java"))], check=True)
        ran = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes), PACKAGE.replace("/", ".") + ".CloudResourcesProbe"], text=True, capture_output=True, check=True)
    report = json.loads(ran.stdout)
    report["scope"] = "Production resize/texture/release/reload/bind methods and complete CloudGlState/CloudPixelUnpack compiled as Java 17; recorded GL and render queue boundaries. Not full Forge or native driver validation."
    report["source_sha256"] = {p: hashlib.sha256((root / p).read_bytes()).hexdigest() for p in paths}
    report["extracted_methods_sha256"] = {p: hashlib.sha256(s.encode()).hexdigest() for p, s in extracted.items()}
    report["root"] = str(root.resolve())
    return report


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    report = execute(args.root)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({k: report[k] for k in ("checks", "failed", "groups", "failures")}, indent=2))
    raise SystemExit(bool(report["failed"]))
