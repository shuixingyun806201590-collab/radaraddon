package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.nio.file.*;
import java.util.*;
import static org.lwjgl.opengl.GL33C.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Staged FarMesh records only. Uses the actual vertex shader and both actual buffer layouts. */
public final class LiveTest {
    static final int N=256;
    static int program, vao, buffer;
    static int shader(int type,String src) {
        int s=glCreateShader(type);
        glShaderSource(s,src); glCompileShader(s);
        if(glGetShaderi(s,GL_COMPILE_STATUS)==GL_FALSE) throw new AssertionError(glGetShaderInfoLog(s));
        return s;
    }
    static void setup(Path dir)throws Exception {
        program=glCreateProgram();
        glAttachShader(program,shader(GL_VERTEX_SHADER, Files.readString(dir.resolve("far_mesh.vsh"))));
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,"""
            #version 150
            in vec4 vertexColor;
            in vec2 objectLight;
            in vec3 objectNormal;
            in vec2 texCoord0;
            in float objectWorldY;
            out vec4 pixel;
            void main(){
              float l=max(objectLight.x,objectLight.y)/15.;
              float shade=(.6+dot(objectNormal,vec3(.1,.3,.15)))*(.4+.6*texCoord0.y)*(.4+.6*l);
              pixel=vec4(vertexColor.rgb*mix(shade,1.,texCoord0.x),vertexColor.a);
            }
            """));
        String[] names={"Position","Color","UV0","Normal","UV2"};
        for(int i=0;i<5;i++)glBindAttribLocation(program,i,names[i]);
        glLinkProgram(program);
        if(glGetProgrami(program,GL_LINK_STATUS)==GL_FALSE)throw new AssertionError(glGetProgramInfoLog(program));
        glUseProgram(program);
        assert glGetAttribLocation(program,"UV2")==4;
        vao=glGenVertexArrays();glBindVertexArray(vao);
        buffer=glGenBuffers();
        PageGpu.bindPlain(buffer);
        glViewport(0,0,N,N);
        glDisable(GL_DITHER);glEnable(GL_DEPTH_TEST);glEnable(GL_CULL_FACE);
        glFrontFace(GL_CW);
        glUniformMatrix4fv(glGetUniformLocation(program,"ModelViewMat"),false,new org.joml.Matrix4f().get(new float[16]));
    }
    static void camera(int tilt) {
        glUniformMatrix4fv(glGetUniformLocation(program,"ProjMat"),false,new float[]{
            1f/32,0,0,0, 0,tilt*.01f,-1f/1024,0, 0,tilt==0?1f/32:.021f,0,0,-1,tilt==0?-1:-1.42f,0,1});
        glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
    }
    static int[] pixels(){
        int[] image=new int[N*N];
        glReadPixels(0,0,N,N,GL_RGBA,GL_UNSIGNED_BYTE,image);
        PageGpu.check();
        return image;
    }
    static void old(DhGroundObjectBuilt mesh) {
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER,buffer);
        for(var part:mesh.parts) {
            glBufferData(GL_ARRAY_BUFFER,part.rendered.vertexBuffer(),GL_STREAM_DRAW);
            glDrawArrays(GL_TRIANGLES,0,part.vertices);
        }
    }

    static void compare(Path data)throws Exception {
        var cache=new DhGroundObjectPageCache();
        long compared=0, occupied=0, changed=0;
        var raw=new ArrayList<Long>();var compact=new ArrayList<Long>();var reuse=new ArrayList<Long>();
        var rows=new ArrayList<>(Files.readAllLines(data.resolve("index.txt")));
        Collections.shuffle(rows,new Random(123));
        int round=0;
        for(String line:rows) {
            var group=new PageTrial.Group(data,line);
            var chunks=group.source();
            var job=new DhGroundObjectJob(1,group.key,1,chunks);
            var mesh=DhGroundObjectMeshBuild.build(1,group.key,1,chunks,()->false);
            var quads=cache.resolve(job,()->false);
            if(mesh.bytes!=12L*quads.bytes()) throw new AssertionError("size");
            try(var gpu=new DhGroundObjectQuadGpu(quads,4)) {
                for(int t=0;t<2;t++){
                    camera(t);old(mesh);int[] a=pixels();
                    camera(t);gpu.draw();int[] b=pixels();
                    for(int i=0;i<a.length;i++){
                        if(a[i]!=0)occupied++;
                        if(a[i]!=b[i])changed++;
                    }
                    compared+=a.length;
                }
            }finally{mesh.release();}
            if(quads.bytes()>0) {
                var copy=group.source();
                var replay=new DhGroundObjectJob(1,group.key,2,copy);
                long start=System.nanoTime();
                var hit=cache.resolve(replay,()->false);
                assert hit==quads;
                try(var gpu=new DhGroundObjectQuadGpu(hit,4)){camera(1);gpu.draw();glFinish();}
                reuse.add(System.nanoTime()-start);
                for(int i=0;i<2;i++){
                    start=System.nanoTime();
                    if(((round+i)&1)==0) {
                        mesh=DhGroundObjectMeshBuild.build(1,group.key,1,chunks,()->false);
                        try{camera(1);old(mesh);glFinish();}finally{mesh.release();}
                        raw.add(System.nanoTime()-start);
                    }else{
                        var fresh=DhGroundObjectQuads.bake(chunks,Map.of(),()->false);
                        try(var gpu=new DhGroundObjectQuadGpu(fresh,4)){camera(1);gpu.draw();glFinish();}
                        compact.add(System.nanoTime()-start);
                    }
                }
                if(Integer.bitCount(group.mask)>1){
                    copy[Integer.numberOfTrailingZeros(group.mask)]=null;
                    assert cache.resolve(replay,()->false)!=hit;
                }
            }
            round++;
        }
        System.out.printf("production vertex pages %d compared %d occupied %d differences %d %s%n",
                rows.size(),compared,occupied,changed,cache.status());
        if(occupied==0||changed!=0) throw new AssertionError("pixels");
        PageTrial.report("ram base",raw);PageTrial.report("ram packed",compact);PageTrial.report("ram reuse",reuse);
    }
    record Draw(int x,int z,int array,int vbo,int vertices,DhGroundObjectQuadGpu gpu){}
    static void resident(Path data,int ox,int oz)throws Exception{
        var plain=new ArrayList<Draw>();
        var packed=new ArrayList<Draw>();
        for(String line:Files.readAllLines(data.resolve("index.txt"))){
            var g=new PageTrial.Group(data,line);
            if(g.x<ox||g.z<oz||g.x>=ox+8||g.z>=oz+8)continue;
            var chunks=g.source();
            var old=DhGroundObjectMeshBuild.build(1,g.key,1,chunks,()->false);
            try{
                for(var part:old.parts){
                    int array=glGenVertexArrays(),vbo=glGenBuffers();
                    glBindVertexArray(array);
                    PageGpu.bindPlain(vbo);
                    glBufferData(GL_ARRAY_BUFFER,part.rendered.vertexBuffer(),GL_STATIC_DRAW);
                    plain.add(new Draw(g.x-ox,g.z-oz,array,vbo,part.vertices,null));
                }
            }finally{old.release();}
            var tiles=DhGroundObjectQuads.bake(chunks,Map.of(),()->false);
            if(tiles.bytes()>0)packed.add(new Draw(g.x-ox,g.z-oz,0,0,0,new DhGroundObjectQuadGpu(tiles,4)));
        }
        if(plain.isEmpty())return;
        glViewport(0,0,1280,720);
        var times=List.of(new ArrayList<Long>(),new ArrayList<Long>());
        int query=glGenQueries();
        int model=glGetUniformLocation(program,"ModelViewMat");
        glUniformMatrix4fv(glGetUniformLocation(program,"ProjMat"),false,new float[]{
             1f/280,0,0,0,0,.52f/280,-1f/1024,0,0,.71f/280,0,0,0,-.14f,0,1});
        var matrix=new org.joml.Matrix4f();
        float[] tmp=new float[16];
        for(int frame=-16;frame<80;frame++){
            int[] reference=null;
            for(int k=0;k<2;k++){
                int mode=(frame+k)&1;
                glBeginQuery(GL_TIME_ELAPSED,query);
                glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
                for(var d:mode==0?plain:packed){
                    glUniformMatrix4fv(model,false,matrix.translation(d.x*64-256-frame*.4f,0,d.z*64-256-frame*.3f).get(tmp));
                    if(d.gpu!=null)d.gpu.draw();
                    else {glBindVertexArray(d.array);glDrawArrays(GL_TRIANGLES,0,d.vertices);}
                }
                glEndQuery(GL_TIME_ELAPSED);
                glFinish();
                long ns=glGetQueryObjectui64(query,GL_QUERY_RESULT);
                if(frame>=0)times.get(mode).add(ns);
                if(frame==0||frame==40||frame==79){
                    int[] rgba=new int[1280*720];
                    glReadPixels(0,0,1280,720,GL_RGBA,GL_UNSIGNED_BYTE,rgba);
                    if(k==1&&!Arrays.equals(reference,rgba))throw new AssertionError("resident "+ox+" frame "+frame);
                    reference=rgba;
                }
                PageGpu.check();
            }
        }
        glDeleteQueries(query);
        PageTrial.report("resident "+ox+" GPU base",times.get(0));
        PageTrial.report("resident "+ox+" GPU packed",times.get(1));
        for(var d:plain){glDeleteVertexArrays(d.array);glDeleteBuffers(d.vbo);}
        for(var d:packed)d.gpu.close();
    }
    static void preview()throws Exception {
        var ctor=DhGroundObjectRoof.class.getDeclaredConstructor(long.class,int.class);
        ctor.setAccessible(true);
        var roof=ctor.newInstance(DhGroundObjectChunk.key(-1,-1),-64);
        for(int i=0;i<4096;i++){
            roof.y[i]=(short)(i/64>30?76:64);
            roof.material[i]=0x01cc7537;
            roof.light[i]=(byte)240;
        }
        for(int mask:new int[]{0xffff,0xfffe,0x8001}){
            roof.mask=mask;
            try(var gpu=new DhGroundObjectQuadGpu(DhGroundObjectRoofMesh.bake(roof),4)){
                camera(0);gpu.draw();
                int[] rgba=pixels();
                for(int i=0;i<rgba.length;i++){
                    int bit=(i%N)/(N/4)*4+(i/N)/(N/4);
                    if((rgba[i]!=0)!=((mask&(1<<bit))!=0))throw new AssertionError("roof coverage "+mask+" "+i);
                }
            }
        }
        System.out.println("PASS production roof mesh complete, missing chunk, isolated corners");
    }
    static void plan(){
        var f=new DhGroundObjectFlightScan();
        var p=new DhGroundObjectRoofPlan();
        Set<Long> covered=new HashSet<>();
        int hit=0,total=0;
        f.position(-21000,-2000,false);
        for(int tick=1;tick<=200;tick++){
            double x=-21000+15*tick;
            f.position(x,-2000,true);
            long[] pages=p.pick(f,x,-2000,2048,4,covered::contains);
            for(long k:pages)assert covered.add(k);
            if(tick>=60)for(int j=-4;j<=4;j++){
                long target=f.sampleChunk(256,j*64);
                long key=DhGroundObjectChunk.key(DhGroundObjectChunk.x(target)>>2,DhGroundObjectChunk.z(target)>>2);
                if(covered.contains(key))hit++; total++;
            }
        }
        System.out.println("300 blocks/s planned at +256 "+hit+"/"+total);
        assert hit==total;
        f.position(-18015,-2000,true);
        long[] reverse=p.pick(f,-18015,-2000,2048,4,v->false);
        assert reverse.length==4;
        for(long key:reverse)assert DhGroundObjectChunk.x(key)*64+32 < -18015;
        f.position(0,0,true);
        assert p.pick(f,0,0,2048,4,v->false).length==0;
        var a=new DhGroundObjectLive(1,new long[]{DhGroundObjectChunk.key(-1,-1),DhGroundObjectChunk.key(-4,-4)},List.of(),0);
        assert DhGroundObjectRoofs.unclaimed(65535,a)==32766;
        assert DhGroundObjectRoofs.unclaimed(65535,null)==65535;
    }
    public static void main(String[] args)throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        plan();
        try(var window=new PageGpu()){
            setup(Path.of(args[1]));
            preview();
            if(args.length==2)compare(Path.of(args[0]));
            resident(Path.of(args[0]),-337,-26);
            resident(Path.of(args[0]),-318,-37);
        }
        System.out.println("PASS");
    }
}
