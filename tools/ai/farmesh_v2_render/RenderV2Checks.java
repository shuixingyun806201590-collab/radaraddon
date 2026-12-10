package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.world.phys.Vec3;

/** Production meshes, actual NativeImage/BufferBuilder, deterministic source scenes. No world or GPU performance claim. */
public final class RenderV2Checks {
    static int checks;
    record Run(int bottom,int top,int color,int kind) {}
    record Face(int axis,int plane,int u0,int v0,int u1,int v1,int rgb,int kind,int light,int ao) {
        int area(){return (u1-u0)*(v1-v0);}
    }
    static final class Capture implements DhGroundObjectFaceSink {
        final List<Face> faces=new ArrayList<>();
        public void quad(int a,int p,int u,int v,int x,int y,int c,int k){quadLit(a,p,u,v,x,y,c,k,0xf0,15);}
        public void quadLit(int a,int p,int u,int v,int x,int y,int c,int k,int l,int o){faces.add(new Face(a,p,u,v,x,y,c,k,l,o));}
    }
    static void check(boolean result,String message){if(!result)throw new AssertionError(message);checks++;}
    static DhGroundObjectChunk chunk(int cx,int cz,long rev,BiFunction<Integer,Integer,List<Run>> scene){
        int[] offsets=new int[257];List<Run> runs=new ArrayList<>();
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){offsets[x*16+z]=runs.size();runs.addAll(scene.apply(x,z));}offsets[256]=runs.size();
        short[] b=new short[runs.size()],t=new short[runs.size()];int[] c=new int[runs.size()];byte[] k=new byte[runs.size()],l=new byte[runs.size()*6];
        for(int i=0;i<runs.size();i++){Run r=runs.get(i);b[i]=(short)r.bottom;t[i]=(short)r.top;c[i]=r.color;k[i]=(byte)r.kind;
            for(int f=0;f<6;f++)l[i*6+f]=(byte)(((15-f)<<4)|f);}
        return new DhGroundObjectChunk(cx,cz,-64,320,rev,offsets,b,t,c,k,new String[]{""},new byte[]{0},new short[runs.size()],l);
    }
    static DhGroundObjectChunk flat(int x,int z,int h){return chunk(x,z,1,(a,b)->List.of(new Run(-64,h,0x607a3d,1)));}
    static Capture fine(DhGroundObjectChunk chunk){DhGroundObjectChunk[] c=new DhGroundObjectChunk[16];c[Math.floorMod(chunk.chunkX,4)*4+Math.floorMod(chunk.chunkZ,4)]=chunk;Capture out=new Capture();DhGroundObjectGeometry.build(c,()->false,out);return out;}
    static Capture coarse(DhGroundObjectCoarseChunk[] chunks,int step){Capture out=new Capture();DhGroundObjectCoarseGeometry.build(chunks,()->false,out,Map.of(),step);return out;}
    @SuppressWarnings("unchecked") static <T>T field(Class<?> owner,String name)throws Exception{Field f=owner.getDeclaredField(name);f.setAccessible(true);return (T)f.get(null);}
    public static void main(String[]args)throws Exception{
        material(); geometry(); atlas(); shadowWindow(); ring();
        System.out.println("RenderV2Checks PASS "+checks+" assertions; real mapped client APIs / CPU meshes only; no game/FPS claim");
    }
    static void material(){
        float[][] faces=new float[6][6];for(int f=0;f<6;f++){faces[f][0]=40+f*10;faces[f][1]=20;faces[f][2]=10;faces[f][3]=80;faces[f][4]=160;faces[f][5]=40;}
        DhGroundObjectFaceMaterial material=new DhGroundObjectFaceMaterial(faces);
        check(material.color(0,0x804020,true)==0x503c0f,"tint multiplies only tinted quad contributions");
        check(material.color(3,0xffffff,false)==0x96b432,"different top/side model sprites retain face albedo");
        check(DhGroundObjectMaterials.color(Map.of("black",new DhGroundObjectFaceMaterial(new float[6][6])),"black",0,0xffffff,0)==0,"legitimate black material is not mistaken for an invalid bake");
        check(DhGroundObjectMaterials.color(Map.of("bad",new DhGroundObjectFaceMaterial(new float[6][6],false)),"bad",0,0x123456,0)==0x123456,"failed model bake preserves supplied fallback");
        try(NativeImage image=new NativeImage(2,2,false)){
            image.setPixelRGBA(0,0,0xff0000ff); image.setPixelRGBA(1,0,0x0000ff00);
            image.setPixelRGBA(0,1,0x80ff0000); image.setPixelRGBA(1,1,0x00000000);
            float[] average=DhGroundObjectMaterials.average(image,2,2);
            check(Math.abs(average[0]-169.78)<.5&&Math.abs(average[2]-85.22)<.5&&average[1]==0,"real NativeImage ABGR and alpha-weighted transparent leaf sampling");
            check(Math.abs(average[3]-.37549)<.002,"sprite alpha coverage weights model overlays");
        }
    }
    static void geometry(){
        DhGroundObjectChunk one=chunk(0,0,1,(x,z)->x==4&&z==4?List.of(new Run(10,11,0x93624a,1)):List.of());
        Capture cube=fine(one);check(cube.faces.size()==6,"detached block has six actual faces");
        for(Face f:cube.faces)check(f.light==((15-f.axis)<<4|f.axis),"per-face sky/block light survives greedy key");
        DhGroundObjectChunk[] source=new DhGroundObjectChunk[16];source[0]=one;
        DhGroundObjectBuilt built=DhGroundObjectMeshBuild.build(1,0,1,source,()->false);
        for(DhGroundObjectBufferPart part:built.parts){ByteBuffer b=part.rendered.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            for(int i=0;i<b.remaining();i+=96){int nx=b.get(i+24),ny=b.get(i+25),nz=b.get(i+26),f=nx!=0?(nx<0?0:1):ny!=0?(ny<0?2:3):(nz<0?4:5);
                check(b.getShort(i+28)==((15-f)<<4|f)&&b.getShort(i+30)==-1,"actual UV2 carries light and remains exempt from height morph");
                check(b.getFloat(i+16)==1f,"actual UV0.y carries unobstructed AO");
                float ax=b.getFloat(i),ay=b.getFloat(i+4),az=b.getFloat(i+8),bx=b.getFloat(i+32)-ax,by=b.getFloat(i+36)-ay,bz=b.getFloat(i+40)-az,cx=b.getFloat(i+64)-ax,cy=b.getFloat(i+68)-ay,cz=b.getFloat(i+72)-az;
                check((by*cz-bz*cy)*nx+(bz*cx-bx*cz)*ny+(bx*cy-by*cx)*nz>0,"triangle winding matches its face normal");
            }}built.release();
        DhGroundObjectChunk wall=chunk(0,0,1,(x,z)->List.of(new Run(0,x==8&&z>=4&&z<=10?9:1,0x607a3d,1)));
        Capture occlusion=fine(wall);check(occlusion.faces.stream().anyMatch(f->f.axis==3&&f.plane==1&&f.ao<15),"wall contacts darken nearby ground with real neighbour occupancy");
        check(occlusion.faces.stream().anyMatch(f->f.axis==3&&f.plane==1&&f.ao==15),"open ground remains unoccluded");
        DhGroundObjectChunk bridge=chunk(-1,-1,1,(x,z)->List.of(new Run(0,1,0x507035,1),new Run(10,12,0x884c2b,1)));
        DhGroundObjectCoarseChunk[] page=new DhGroundObjectCoarseChunk[256];page[255]=new DhGroundObjectCoarseChunk(bridge,true);
        for(int step:new int[]{8,16}){
            Capture mesh=coarse(page,step);
            check(mesh.faces.stream().anyMatch(f->f.axis==2&&f.plane==10&&f.area()==256),"coarse "+step+" bridge underside is retained across negative-coordinate page");
            check(mesh.faces.stream().filter(f->f.axis<2||f.axis>3).noneMatch(f->f.v0<10&&f.v1>1),"coarse "+step+" bridge is never a filled green hill");
            check(mesh.faces.stream().anyMatch(f->f.axis==1&&f.plane==256),"coarse "+step+" negative source occupies page-local final chunk");
        }
        DhGroundObjectChunk tree=chunk(0,0,1,(x,z)->x==4&&z==4?List.of(new Run(0,1,0x607a3d,1),new Run(1,20,0x32642d,2)):List.of(new Run(0,1,0x607a3d,1)));
        DhGroundObjectCoarseChunk t=new DhGroundObjectCoarseChunk(tree,true);
        check(Arrays.stream(t.columns).allMatch(c->c.tops[c.size()-1]==1),"isolated tree does not expand into a whole eight-block roof");
        check(t.occluders[0]==20,"shadow occluder still retains the original tree top");
        DhGroundObjectChunk empty=chunk(0,0,1,(x,z)->List.of());page=new DhGroundObjectCoarseChunk[256];page[0]=new DhGroundObjectCoarseChunk(empty,true);
        DhGroundObjectBuilt zero=DhGroundObjectMeshBuild.coarse(1,0,1,page,()->false,Map.of(),16);
        check(zero.parts.isEmpty()&&zero.chunks.length==1,"complete empty chunk retains truth ownership without fabricated faces");zero.release();
        page=new DhGroundObjectCoarseChunk[256];page[0]=new DhGroundObjectCoarseChunk(flat(0,0,64),true);page[16]=new DhGroundObjectCoarseChunk(chunk(1,0,1,(x,z)->List.of(new Run(-64,x==0?60:64,0x607a3d,1))),true);
        Capture seam=coarse(page,16);
        check(seam.faces.stream().anyMatch(f->f.axis==1&&f.plane==16&&f.v0==60&&f.v1==64),"coarse/fine seam skirt reaches actual neighbour minimum instead of opening a median-height crack");
        try{DhGroundObjectCoarseGeometry.build(page,()->true,new Capture(),Map.of(),16);throw new AssertionError("cancellation");}catch(java.util.concurrent.CancellationException good){checks++;}
    }
    static void atlas(){
        DhGroundDhCoverageAtlas atlas=new DhGroundDhCoverageAtlas();
        int[] rectangles={0,0,16, 16,0,16, -16,-16,16, -16,-16,16, 32,0,16};
        atlas.update(rectangles,5,4096,1,1,1);
        check(atlas.owners(0,0)==1&&atlas.owners(1,0)==2,"external DH/vanilla proofs remain R/G");
        check(atlas.owners(-1,-1)==12&&atlas.owners(2,0)==8,"fine B overlaps retained coarse A atomically and coarse-only regions retain A");
        long external=atlas.externalFingerprint();atlas.update(new int[]{0,0,16,16,0,16,-16,-16,16,32,0,16},4,4096,1,1,0);
        check(atlas.owners(-1,-1)==8&&external==atlas.externalFingerprint(),"fine eviction leaves coarse ownership without changing external residency fingerprint");
        atlas.update(new int[0],0,4096,0,0,0);check(atlas.levels()==0,"world reset removes all four ownership channels");
    }
    static void shadowWindow()throws Exception{
        DhGroundObjectCoarse.clear();DhGroundObjectShadows.clear();
        DhGroundObjectChunk close=flat(-64,0,20),alias=flat(192,0,100);
        DhGroundObjectCoarse.accept(close,true,Vec3.ZERO);DhGroundObjectCoarse.accept(alias,true,Vec3.ZERO);
        Map<Long,DhGroundObjectShadowUpdate[]> pending=field(DhGroundObjectShadows.class,"PENDING");
        check(pending.containsKey(close.key())&&!pending.containsKey(alias.key()),"4km source outside the camera shadow window cannot alias an inner far-cascade caster");
        check(Math.floorMod(close.chunkX*2,512)==Math.floorMod(alias.chunkX*2,512),"counterexample chunks truly collide in the 512-by-eight torus");
        check(pending.get(close.key())[0].pixels()[1]==-128,"negative far cell preserves its absolute identity");
        DhGroundObjectShadows.tick(new Vec3(3072,0,0));
        check(pending.containsKey(alias.key())&&!pending.containsKey(close.key()),"moving window purges stale writes and refills the destination from retained coarse data");
        Method remember=DhGroundObjectShadows.class.getDeclaredMethod("rememberFar",long.class);remember.setAccessible(true);remember.invoke(null,alias.key());
        pending.clear();Map<Long,DhGroundObjectShadowStamp> stamps=field(DhGroundObjectShadows.class,"STAMPS");stamps.clear();
        DhGroundObjectShadows.tick(new Vec3(-1024,0,0));
        check(pending.containsKey(close.key())&&pending.get(close.key())[0].pixels()[1]==-128,"return flight refills the identical source revision after another window replaced its texel");
        check(DhGroundObjectCoarse.cached(-64,0).revision==close.revision,"shadow replay needs neither another server packet nor a newer chunk revision");
        check(((java.util.ArrayDeque<?>)field(DhGroundObjectShadows.class,"REPLAY")).size()<=8&&pending.size()<=256,"shadow replay and pending uploads remain bounded");
        DhGroundObjectCoarse.clear();DhGroundObjectShadows.clear();
    }
    static void ring()throws Exception{
        int expected=0;Set<Long> pages=new HashSet<>();long start=System.nanoTime();
        for(int x=-128;x<128;x++)for(int z=-128;z<128;z++)if(Math.hypot(x*16+8,z*16+8)<=2048){
            check(DhGroundObjectCoarse.accept(flat(x,z,64),true,Vec3.ZERO),"complete two kilometre ring accepts observed coarse source");expected++;pages.add(DhGroundObjectChunk.key(Math.floorDiv(x,16),Math.floorDiv(z,16)));}
        Map<Long,DhGroundObjectCoarseChunk> cache=field(DhGroundObjectCoarse.class,"CACHE");
        long cpu=field(DhGroundObjectCoarse.class,"cpuBytes");
        check(cache.size()==expected&&expected>50000,"two kilometre known disk exceeds 4096 fine-cache slots and retains every coarse chunk");
        check(cpu<=DhGroundObjectCoarse.MAX_CPU_BYTES,"full coarse retained set stays within its explicit CPU cap");
        Method members=DhGroundObjectCoarse.class.getDeclaredMethod("members",long.class);members.setAccessible(true);
        Method level=DhGroundObjectCoarse.class.getDeclaredMethod("step",long.class,int.class);level.setAccessible(true);
        int covered=0,near=0,far=0;long bytes=0;
        for(long key:pages){DhGroundObjectCoarseChunk[] chunks=(DhGroundObjectCoarseChunk[])members.invoke(null,key);int step=(Integer)level.invoke(null,key,8);if(step==8)near++;else far++;
            DhGroundObjectBuilt b=DhGroundObjectMeshBuild.coarse(1,key,1,chunks,()->false,Map.of(),step);covered+=b.chunks.length;bytes+=b.bytes;b.release();}
        check(covered==expected&&pages.size()>192,"actual built pages publish every known source beyond old 192x64x64 area limit");
        check(near>0&&far>0,"actual radius chooses both eight and sixteen block spatial LODs");
        check(bytes<DhGroundObjectCoarse.MAX_GPU_BYTES,"complete radius GPU geometry fits the independent lower-detail budget in this scene");
        DhGroundObjectChunk newer=flat(0,0,70).withRevision(2);check(DhGroundObjectCoarse.accept(newer,true,Vec3.ZERO),"authoritative update replaces coarse source");
        check(!DhGroundObjectCoarse.accept(newer.withRevision(999),false,Vec3.ZERO),"DH revision cannot override a server-authoritative source");
        check(DhGroundObjectCoarse.stale(newer.withRevision(1),true),"server stale content rejected after fine eviction");
        System.out.printf(Locale.ROOT,"2km scene: %d real chunks, %d pages, LOD8=%d LOD16=%d, retained %.2f MiB / mesh %.2f MiB, CPU check %.2fs%n",expected,pages.size(),near,far,cpu/1048576.0,bytes/1048576.0,(System.nanoTime()-start)/1e9);
        DhGroundObjectCoarse.clear();DhGroundObjectShadows.clear();
        check(!DhGroundObjectCoarse.hasData(),"world reset releases retained coarse snapshots");
    }
}
