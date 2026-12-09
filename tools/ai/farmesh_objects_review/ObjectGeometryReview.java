package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BiFunction;

/** Scene contracts for the production geometry; no rendering or Minecraft world is simulated. */
public final class ObjectGeometryReview {
    record Run(int bottom, int top, int rgb, int kind) {}
    record Face(int axis,int plane,int u0,int v0,int u1,int v1,int rgb,int kind) {
        int area() { return (u1-u0)*(v1-v0); }
    }
    static int checks;
    static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
        checks++;
    }
    static DhGroundObjectChunk chunk(int cx, int cz, long revision, BiFunction<Integer,Integer,List<Run>> scene) {
        int[] offsets = new int[257];
        List<Run> runs = new ArrayList<>();
        for (int x=0;x<16;x++) for (int z=0;z<16;z++) {
            offsets[x*16+z] = runs.size(); runs.addAll(scene.apply(x,z));
        }
        offsets[256] = runs.size();
        short[] b = new short[runs.size()], t = new short[runs.size()];
        int[] rgb = new int[runs.size()]; byte[] kind = new byte[runs.size()];
        for (int i=0;i<runs.size();i++) {
            Run r=runs.get(i); b[i]=(short)r.bottom; t[i]=(short)r.top; rgb[i]=r.rgb; kind[i]=(byte)r.kind;
        }
        return new DhGroundObjectChunk(cx,cz,-64,320,revision,offsets,b,t,rgb,kind);
    }
    static DhGroundObjectChunk flat(int cx,int cz,long revision,int rgb) {
        return chunk(cx,cz,revision,(x,z)->List.of(new Run(-64,64,rgb,DhGroundObjectChunk.SOLID)));
    }
    static List<Face> faces(DhGroundObjectChunk... chunks) {
        DhGroundObjectChunk[] group = new DhGroundObjectChunk[16];
        for (DhGroundObjectChunk c:chunks) group[Math.floorMod(c.chunkX,4)*4+Math.floorMod(c.chunkZ,4)] = c;
        List<Face> faces = new ArrayList<>();
        DhGroundObjectGeometry.build(group,()->false,(a,p,u0,v0,u1,v1,c,k)->faces.add(new Face(a,p,u0,v0,u1,v1,c,k)));
        return faces;
    }
    public static void main(String[] args) {
        DhGroundObjectChunk[] flat = new DhGroundObjectChunk[16];
        for (int x=0;x<4;x++) for(int z=0;z<4;z++) flat[x*4+z]=flat(x,z,1,0x547A32);
        List<Face> merged=faces(flat);
        check(merged.size()==6,"64x64 homogeneous group greedily becomes six axis faces");
        check(merged.stream().anyMatch(f->f.axis==3 && f.plane==64 && f.area()==4096),"ground top is flat and complete");
        check(merged.stream().noneMatch(f->f.axis<2 && f.plane==16),"internal chunk boundary is culled only with included neighbour");

        DhGroundObjectChunk house=chunk(0,0,2,(x,z)->{
            List<Run> r=new ArrayList<>(); r.add(new Run(0,1,0x547A32,1));
            if(x>=5&&x<=10&&z>=5&&z<=10&&(x==5||x==10||z==5||z==10)) r.add(new Run(1,6,0xDBD6C2,1));
            if(x>=4&&x<=11&&z>=4&&z<=11) r.add(new Run(6,7,0x932B38,1));
            return r;
        });
        List<Face> hf=faces(house);
        check(hf.stream().anyMatch(f->f.axis==3&&f.plane==7&&f.rgb==0x932B38&&f.area()==64),"roof has independent red horizontal face");
        check(hf.stream().anyMatch(f->f.axis==0&&f.plane==5&&f.v0==1&&f.v1==6&&f.rgb==0xDBD6C2),"wall is vertical from ground to roof");
        check(hf.stream().anyMatch(f->f.axis==2&&f.plane==6&&f.rgb==0x932B38),"roof underside preserves air beneath eaves and interior");
        check(hf.stream().filter(f->f.kind==1&&f.rgb==0x547A32).allMatch(f->f.axis==2||f.axis==3||f.v1<=1),"grass does not become a green wall up to the roof");

        DhGroundObjectChunk bridge=chunk(0,0,1,(x,z)->List.of(new Run(0,1,0x547A32,1),new Run(10,12,0x8C7151,1)));
        List<Face> bf=faces(bridge);
        check(bf.stream().anyMatch(f->f.axis==2&&f.plane==10&&f.area()==256),"bridge bottom is a real separate face");
        check(bf.stream().filter(f->f.axis<2||f.axis>3).noneMatch(f->f.v0<10&&f.v1>1),"bridge piers are not fabricated through the air gap");

        DhGroundObjectChunk tree=chunk(0,0,1,(x,z)->{
            List<Run> r=new ArrayList<>();r.add(new Run(0,1,0x547A32,1));
            if(x==5&&z==5) r.add(new Run(1,5,0x725438,3));
            if(x>=4&&x<=6&&z>=4&&z<=6) r.add(new Run(5,8,0x39A253,2));
            return r;
        });
        List<Face> tf=faces(tree);
        check(tf.stream().anyMatch(f->f.kind==3&&f.rgb==0x725438&&f.v0==1&&f.v1==5),"one-block tree trunk survives with bark colour");
        check(tf.stream().anyMatch(f->f.kind==2&&f.axis==3&&f.plane==8&&f.area()==9),"canopy retains a separate leafy top");
        check(tf.stream().filter(f->f.kind==2&&f.axis==2&&f.plane==5).mapToInt(Face::area).sum()==8,"canopy underside has air around the trunk");

        DhGroundObjectChunk wet=chunk(0,0,1,(x,z)->x<8?List.of(new Run(0,1,0x888888,1),new Run(1,4,0x346BCD,4))
                :List.of(new Run(0,1,0x888888,1),new Run(1,4,0xF86712,5)));
        List<Face> wf=faces(wet);
        check(wf.stream().anyMatch(f->f.kind==4&&f.axis==3&&f.plane==4),"water is separately tagged");
        check(wf.stream().anyMatch(f->f.kind==5&&f.axis==3&&f.plane==4),"lava keeps its own material, never a water tag");
        check(wf.stream().anyMatch(f->f.kind==1&&f.axis==3&&f.plane==1),"solid bed under water remains in solid geometry");

        check(faces(flat(0,0,1,1)).stream().anyMatch(f->f.axis==1&&f.plane==16),"unknown neighbouring chunk cannot hide a boundary face");
        check(faces(flat(0,0,1,1),flat(1,0,1,1)).stream().noneMatch(f->(f.axis==0||f.axis==1)&&f.plane==16),"known group neighbour culls shared solid faces");
        DhGroundObjectChunk empty=chunk(1,0,1,(x,z)->List.of());
        check(faces(flat(0,0,1,1),empty).stream().anyMatch(f->f.axis==1&&f.plane==16),"observed empty neighbour exposes actual boundary");
        check(faces(empty).isEmpty(),"complete empty snapshots contain no fabricated geometry");
        check(faces(flat(-1,-1,1,1)).stream().anyMatch(f->f.axis==1&&f.plane==64),"negative chunks occupy their correct floor-divided group cell");

        try { DhGroundObjectGeometry.build(flat,()->true,(a,p,u,v,s,t,c,k)->{}); throw new AssertionError("cancel"); }
        catch (CancellationException expected) { checks++; }
        DhGroundObjectChunk[] stress=new DhGroundObjectChunk[16];
        for(int x=0;x<4;x++) for(int z=0;z<4;z++) stress[x*4+z]=chunk(x,z,1,(u,v)->{
            List<Run> r=new ArrayList<>();
            for(int i=0;i<16;i++) r.add(new Run(i*3+(u+v)%2,i*3+(u+v)%2+1,0x400000+i*97+u*313+v*791,1));
            return r;
        });
        int[] emitted={0};
        try { DhGroundObjectGeometry.build(stress,()->false,(a,p,u,v,s,t,c,k)->emitted[0]++); throw new AssertionError("budget"); }
        catch (IllegalArgumentException expected) { check(emitted[0]==0,"over-budget collection cannot publish partial geometry"); }

        DhGroundObjectChunk[] one=new DhGroundObjectChunk[16]; one[0]=flat(0,0,1,0x123456);
        DhGroundObjectBuilt built=DhGroundObjectMeshBuild.build(1,0,1,one,()->false);
        int triangles=0;
        for(DhGroundObjectBufferPart part:built.parts) {
            ByteBuffer bytes=part.rendered.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            for(int offset=0;offset<bytes.remaining();offset+=96) {
                float ax=bytes.getFloat(offset),ay=bytes.getFloat(offset+4),az=bytes.getFloat(offset+8);
                float bx=bytes.getFloat(offset+32)-ax,by=bytes.getFloat(offset+36)-ay,bz=bytes.getFloat(offset+40)-az;
                float cx=bytes.getFloat(offset+64)-ax,cy=bytes.getFloat(offset+68)-ay,cz=bytes.getFloat(offset+72)-az;
                float dot=(by*cz-bz*cy)*bytes.get(offset+24)+(bz*cx-bx*cz)*bytes.get(offset+25)+(bx*cy-by*cx)*bytes.get(offset+26);
                check(dot>0,"triangle winding agrees with outward normal");
                check((bytes.get(offset+20)&255)==0x12&&(bytes.get(offset+21)&255)==0x34&&(bytes.get(offset+22)&255)==0x56,"actual vertex RGB preserved");
                check(bytes.getShort(offset+28)==0&&bytes.getShort(offset+30)==-1,"object vertices cannot inherit terrain morph");
                triangles++;
            }
        }
        check(triangles==12,"six greedy rectangles produce twelve actual triangles"); built.release();

        DhGroundDhCoverageAtlas atlas=new DhGroundDhCoverageAtlas();
        int[] rectangles={0,0,16, 16,0,16, -16,-16,16};
        atlas.update(rectangles,3,4096,1,1);
        check(owner(atlas,0,0,0)==1&&owner(atlas,0,0,2)==0,"R DH ownership remains distinct");
        check(owner(atlas,1,0,1)==1&&owner(atlas,1,0,2)==0,"G vanilla ownership remains distinct");
        check(owner(atlas,-1,-1,2)==1&&owner(atlas,-1,0,2)==0,"B claims one negative chunk, not the full 64-block group");
        long external=atlas.externalFingerprint();
        atlas.update(new int[]{0,0,16, 16,0,16, -16,-16,16, 32,32,16},4,4096,1,1);
        check(external==atlas.externalFingerprint(),"B-only changes cannot repeatedly wake external-coverage residency retries");
        check(atlas.owners(0,0)==1&&atlas.owners(1,0)==2&&atlas.owners(-1,-1)==4,"CPU ownership priority preserves distinct R/G/B semantics");
        atlas.update(new int[]{0,0,64, 0,0,16},2,4096,1,1);
        check(atlas.owners(0,0)==3&&atlas.owners(1,0)==1,"CPU ownership unions overlapping proof levels without inventing G coverage");
        atlas.update(new int[0],0,4096,0,0);
        check(atlas.levels()==0,"object eviction clears the atlas instead of reusing stale occupancy");
        atlas.update(new int[]{32,0,16},1,4096,0,0);
        check(owner(atlas,2,0,2)==1&&owner(atlas,-1,-1,2)==0,"reused texture slots cannot retain prior chunk ownership");
        try { atlas.update(new int[]{0,0,16,20000000,20000000,16},2,4096,0,0);throw new AssertionError("extent"); }
        catch(IllegalArgumentException expected) {checks++;}
        for(int i=0;i<12;i++) check(DhGroundUploadPacer.next(i%4,4)==(i+1)%4,"four upload lanes rotate fairly");
        System.out.println("ObjectGeometryReview PASS "+checks+" scene/geometry/vertex/ownership assertions; no game or GPU claim");
    }
    static int owner(DhGroundDhCoverageAtlas atlas,int x,int z,int channel) {
        int[] p=atlas.pixels();int width=atlas.width();
        for(int i=0;i<atlas.levels();i++) {
            int h=i*4,dx=x-p[h],dz=z-p[h+1];if(dx<0||dz<0)continue;
            int u=dx>>p[h+2],v=dz>>p[h+2],size=(width+i)*4;
            if(u<p[size]&&v<p[size+1])return p[((v+p[h+3])*width+u)*4+channel];
        }
        return 0;
    }
}
