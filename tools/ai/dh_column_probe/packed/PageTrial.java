package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import static org.lwjgl.opengl.GL33C.*;
import static java.nio.file.StandardOpenOption.*;

/** Explicitly offline. Path argument is a staged copy with its own index. */
public final class PageTrial {
    static final PackedPage page=new PackedPage();
    static final long ASSETS=1; // One fixed material set for both arms.
    static final class Group {
        final int x,z,mask;
        final long key;
        final Path[] files=new Path[16];
        long revision,at;
        int bytes;
        Group(Path source,String s){
            var fields=s.split(" ");
            x=Integer.parseInt(fields[0]);z=Integer.parseInt(fields[1]);mask=Integer.parseInt(fields[2]);
            key=DhGroundObjectChunk.key(x,z);
            for(int i=0;i<16;i++)if((mask&(1<<i))!=0)
                files[i]=source.resolve("o."+(4*x+i/4)+"."+(4*z+i%4)+".bin");
        }
        DhGroundObjectChunk[] source()throws IOException {
            long hash=0;
            var chunks=new DhGroundObjectChunk[16];
            CRC32 crc=new CRC32();
            for(int i=0;i<16;i++)if(files[i]!=null){
                byte[] data=Files.readAllBytes(files[i]);
                var in=new DataInputStream(new ByteArrayInputStream(data));
                if(in.readInt()!=DhGroundObjectDisk.MAGIC || in.readInt()!=DhGroundObjectDisk.VERSION)
                    throw new IOException("format");
                long stamp=in.readLong();
                int count=in.readInt(), checksum=in.readInt();
                if(count!=data.length-24 || count<0 || count>DhGroundObjectCodec.MAX_BYTES)throw new IOException("size");
                byte[] body=in.readNBytes(count);
                crc.reset();crc.update(body);
                if((int)crc.getValue()!=checksum)throw new IOException("input crc");
                var c=DhGroundObjectCodec.decode(body);
                if(c.chunkX!=4*x+i/4 || c.chunkZ!=4*z+i%4)throw new IOException("position");
                chunks[i]=c;
                hash=Long.rotateLeft(hash,13)*31+stamp+checksum;
            }
            if(revision!=0 && revision!=hash)throw new IOException("source changed");
            revision=hash;
            return chunks;
        }
    }
    static final com.sun.management.ThreadMXBean memory=(com.sun.management.ThreadMXBean)
            java.lang.management.ManagementFactory.getThreadMXBean();
    static PageGpu gl;
    static FileChannel cache;
    static final String[] names={"live32","live16","packedHit","ram32","ram16"};
    static void plain(DhGroundObjectBuilt mesh){
        for(var part:mesh.parts)gl.draw(false,part.rendered.vertexBuffer());
    }
    static void packed(){
        gl.draw(true,page.lane(0));gl.draw(true,page.lane(1));
    }
    static void read(Group g)throws IOException{page.read(cache,g.at,g.key,g.mask,g.revision,ASSETS);}
    static long loadTime, bytesAllocated;
    static void run(Group g,int mode,DhGroundObjectChunk[] warm)throws IOException{
        boolean compact=mode!=0 && mode!=3;
        long startBytes=memory.getCurrentThreadAllocatedBytes();
        long start=System.nanoTime();
        DhGroundObjectBuilt mesh=null;
        if(!compact)mesh=DhGroundObjectMeshBuild.build(1,g.key,1,mode==3?warm:g.source(),()->false);
        else if(mode!=2)page.make(mode==4?warm:g.source());
        else read(g);
        gl.simple(compact,0);
        if(mesh==null)packed();else{plain(mesh);mesh.release();}
        glFinish();
        loadTime=System.nanoTime()-start;
        bytesAllocated=memory.getCurrentThreadAllocatedBytes()-startBytes;
        PageGpu.check();
    }
    static long covered,compared,changed,oldBytes,newBytes;
    static void check(Group g)throws Exception{
        var chunks=g.source();
        var mesh=DhGroundObjectMeshBuild.build(1,g.key,1,chunks,()->false);
        try{
            read(g);
            if(mesh.bytes!=page.bytes()*12L)throw new AssertionError("size "+mesh.bytes+" "+page.bytes());
            oldBytes+=mesh.bytes;newBytes+=page.bytes();
            for(int angle=0;angle<2;angle++){
                gl.simple(false,angle);plain(mesh);int[] a=gl.pixels();
                gl.simple(true,angle);packed();int[] b=gl.pixels();
                for(int i=0;i<a.length;i++){
                    if(a[i]!=0)covered++;
                    if(a[i]!=b[i]){
                        if(changed==0)System.out.printf("first difference %d,%d tilt=%d pixel=%d %08x %08x%n",g.x,g.z,angle,i,a[i],b[i]);
                        changed++;
                    }
                }
                compared+=a.length;
            }
        }finally{mesh.release();}
    }
    static void reject(Group g)throws IOException{
        int rejected=0;
        for(int i=0;i<5;i++){
            try{page.read(cache,i==4?cache.size()-1:g.at,g.key^(i==0?1:0),g.mask^(i==1?1:0),
                            g.revision^(i==2?1:0),ASSETS+(i==3?1:0));}
            catch(IOException expected){rejected++;}
        }
        if(rejected!=5)throw new AssertionError("stale hit");
        // The file is created exclusively by this run. Flip and restore one payload byte.
        if(g.bytes==0)throw new AssertionError("empty test");
        long offset=g.at+PackedPage.HEADER;
        ByteBuffer one=ByteBuffer.allocate(1);
        if(cache.read(one,offset)!=1)throw new EOFException();
        byte saved=one.get(0);
        try {
            cache.write(one.clear().put((byte)(saved^1)).flip(),offset);
            try{read(g);throw new AssertionError("bad CRC accepted");}
            catch(IOException expected){if(!"checksum".equals(expected.getMessage()))throw expected;}
        } finally {cache.write(one.clear().put(saved).flip(),offset);}
        read(g);
        System.out.println("rejected=key,mask,revision,assets,truncated,crc");
    }
    static void report(String name,List<Long> ns){
        long[] sorted=ns.stream().mapToLong(x->x).sorted().toArray();
        System.out.printf(Locale.ROOT,"%s n=%d median=%.4f ms p95=%.4f ms p99=%.4f ms total=%.3f ms%n",
                name,sorted.length,sorted[sorted.length/2]/1e6,sorted[(int)(sorted.length*.95)]/1e6,
                sorted[(int)(sorted.length*.99)]/1e6,Arrays.stream(sorted).sum()/1e6);
    }
    static void test(Path source,Path out,int rounds)throws Exception {
        var groups=new ArrayList<Group>();
        for(String s:Files.readAllLines(source.resolve("index.txt")))groups.add(new Group(source,s));
        Collections.shuffle(groups,new Random(123));
        System.out.println("groups="+groups.size());
        int over=0;
        for(int i=0;i<Math.min(groups.size(),12);i++){
            var g=groups.get(i);
            try{run(g,0,null);run(g,1,null);}catch(IllegalArgumentException x){if(!x.getMessage().contains("budget"))throw x;}
        }
        long begin=System.nanoTime();
        for(var it=groups.iterator();it.hasNext();){
            var g=it.next();
            g.at=cache.position();
            try{page.make(g.source());}
            catch(IllegalArgumentException x){
                if(!x.getMessage().contains("budget"))throw x;
                it.remove();over++;continue;
            }
            g.bytes=page.bytes();
            page.write(cache,g.key,g.mask,g.revision,ASSETS);
        }
        cache.force(true);
        System.out.printf(Locale.ROOT,"prebake=%.3f ms bytes=%d oversize=%d%n",(System.nanoTime()-begin)/1e6,cache.size(),over);
        for(var g:groups) check(g);
        System.out.printf("compared=%d covered=%d differences=%d liveBytes=%d packedBytes=%d%n",
                compared,covered,changed,oldBytes,newBytes);
        reject(groups.stream().filter(g->g.bytes>0).findFirst().orElseThrow());
        if(covered==0 || changed!=0)throw new AssertionError("pixel checks");
        var measures=new ArrayList<List<Long>>();
        for(String ignored:names)measures.add(new ArrayList<>());
        long[] allocations=new long[names.length];
        var rows=new ArrayList<String>();rows.add("round,x,z,mask,bytes,method,ns,thread_alloc");
        for(int turn=0;turn<rounds;turn++){
            Collections.shuffle(groups,new Random(600+turn));
            int i=0;
            for(var g:groups){
                var warm=g.source();
                for(int k=0;k<names.length;k++){
                    int mode=(i+turn+k)%names.length;
                    run(g,mode,warm);
                    measures.get(mode).add(loadTime);
                    allocations[mode]+=bytesAllocated;
                    rows.add(turn+","+g.x+","+g.z+","+g.mask+","+g.bytes+","+names[mode]+","+loadTime+","+bytesAllocated);
                }
                i++;
            }
        }
        Files.write(out.resolve("loads.csv"),rows);
        for(int mode=0;mode<names.length;mode++){
            report(names[mode],measures.get(mode));
            System.out.println("bytesAllocated/page="+allocations[mode]/measures.get(mode).size());
        }
        resident(groups,out);
    }
    record Draw(int buffer,int texture,int vao,int bytes,Group group){}
    static List<Draw> prepare(List<Group> area,boolean packedMode)throws IOException {
        var draws=new ArrayList<Draw>();
        for(var g:area){
            if(packedMode){
                read(g);
                for(int lane=0;lane<2;lane++) add(draws,page.lane(lane),true,g);
            }else{
                var mesh=DhGroundObjectMeshBuild.build(1,g.key,1,g.source(),()->false);
                try{for(var part:mesh.parts)add(draws,part.rendered.vertexBuffer(),false,g);}
                finally{mesh.release();}
            }
        }
        return draws;
    }
    static void add(List<Draw> draws,ByteBuffer data,boolean compact,Group g){
        if(!data.hasRemaining())return;
        int id=glGenBuffers(), tex=0, vao=0;
        glBindBuffer(GL_ARRAY_BUFFER,id);
        glBufferData(GL_ARRAY_BUFFER,data,GL_STATIC_DRAW);
        if(compact){
            tex=glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER,tex);
            glTexBuffer(GL_TEXTURE_BUFFER,GL_RGBA32UI,id);
        } else {
            vao=glGenVertexArrays();
            glBindVertexArray(vao);
            PageGpu.bindPlain(id);
            gl.restoreVao();
        }
        draws.add(new Draw(id,tex,vao,data.remaining(),g));
    }
    static void resident(List<Group> groups,Path out)throws Exception{
        var rows=new ArrayList<String>();
        rows.add("x,z,frame,method,wall_ns,gpu_ns");
        for(String pair:System.getProperty("areas","-337,-26;-318,-37").split(";")){
            String[] xz=pair.split(",");
            int[] origin={Integer.parseInt(xz[0]),Integer.parseInt(xz[1])};
            var area=groups.stream().filter(g->g.x>=origin[0]&&g.x<origin[0]+8&&g.z>=origin[1]&&g.z<origin[1]+8).toList();
            if(area.isEmpty())continue;
            var draws=List.of(prepare(area,false),prepare(area,true));
            System.out.printf("resident origin=%d,%d groups=%d draws=%d/%d%n",origin[0],origin[1],area.size(),draws.get(0).size(),draws.get(1).size());
            var wall=List.of(new ArrayList<Long>(),new ArrayList<Long>());
            var gpu=List.of(new ArrayList<Long>(),new ArrayList<Long>());
            int query=glGenQueries();
            glFinish();
            for(int frame=-16;frame<80;frame++){
                int[] other=null;
                for(int j=0;j<2;j++){
                    int mode=(frame+j)&1;
                    boolean compact=mode==1;
                    long start=System.nanoTime();
                    glBeginQuery(GL_TIME_ELAPSED,query);
                    gl.begin(compact,1,1280,720);
                    for(var draw:draws.get(mode)){
                        var g=draw.group();
                        gl.position(compact,(origin[0]-g.x)*64+256+frame*.4f,(origin[1]-g.z)*64+256+frame*.3f,1f/280);
                        if(compact){
                            glBindTexture(GL_TEXTURE_BUFFER,draw.texture());
                            glDrawElements(GL_TRIANGLES,draw.bytes()/16*6,GL_UNSIGNED_INT,0L);
                        } else {
                            glBindVertexArray(draw.vao());
                            glDrawArrays(GL_TRIANGLES,0,draw.bytes()/32);
                        }
                    }
                    glEndQuery(GL_TIME_ELAPSED);
                    glFinish();
                    long ns=System.nanoTime()-start;
                    long gn=glGetQueryObjectui64(query,GL_QUERY_RESULT);
                    PageGpu.check();
                    if(frame>=0){
                        wall.get(mode).add(ns);gpu.get(mode).add(gn);
                        rows.add(origin[0]+","+origin[1]+","+frame+","+names[mode]+","+ns+","+gn);
                    }
                    if(frame==0||frame==40||frame==79){
                        int[] now=gl.pixels();
                        if(j==1 && !Arrays.equals(other,now))throw new AssertionError("resident pixels "+frame);
                        other=now;
                    }
                }
            }
            for(int i=0;i<2;i++){
                report("wall "+names[i],wall.get(i));report("GPU "+names[i],gpu.get(i));
                gl.restoreVao();
                for(var d:draws.get(i)){
                    glDeleteBuffers(d.buffer());
                    if(d.texture()!=0)glDeleteTextures(d.texture());
                    if(d.vao()!=0)glDeleteVertexArrays(d.vao());
                }
            }
            glDeleteQueries(query);
        }
        Files.write(out.resolve("resident.csv"),rows);
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Path out=Path.of(args[1]);
        try(var device=new PageGpu();var channel=FileChannel.open(out.resolve("tiles.pack"),CREATE_NEW,READ,WRITE)){
            gl=device;cache=channel;
            test(Path.of(args[0]),out,Integer.parseInt(args[2]));
        }
        System.out.println("PASS");
    }
}
