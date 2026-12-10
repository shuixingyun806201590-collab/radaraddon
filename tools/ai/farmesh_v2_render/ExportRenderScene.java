package com.yourname.radaraddon.dhground.client;
import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** Controlled town / forest source, material albedo sampled from the official client textures through production code. */
public final class ExportRenderScene {
    static final int N=64,H=48;
    static final int[][][] voxels=new int[N][N][H];
    static final int[][] tops=new int[N][N];
    static final String[] names={"air","stone","dirt","grass_block","bricks","calcite","oak_log","oak_leaves","deepslate_tiles","glowstone","water"};
    static final int[][] trees={{34,8},{39,30},{44,41},{54,34},{56,50},{35,52},{25,47},{15,48},{8,37}};
    static void fill(int x0,int x1,int z0,int z1,int y0,int y1,int state){for(int x=x0;x<x1;x++)for(int z=z0;z<z1;z++)for(int y=y0;y<y1;y++)if(x>=0&&z>=0&&x<N&&z<N&&y>=0&&y<H)voxels[x][z][y]=state;}
    static int land(int x,int z){return x<33&&z<36?4:4+(int)Math.floor(1.5+1.4*Math.sin(x*.18)*Math.cos(z*.14));}
    static void house(int x,int z,int width,int length,int wall,int roof,int height){
        fill(x,x+width,z,z+length,4,4+height,wall);fill(x+1,x+width-1,z+1,z+length-1,4,4+height,0);
        fill(x+width/2-1,x+width/2+1,z,z+1,4,7,0);
        for(int xx=x+2;xx<x+width-1;xx+=4){fill(xx,xx+2,z,z+1,7,9,0);fill(xx,xx+2,z+length-1,z+length,7,9,0);}
        for(int xx=x-1;xx<=x+width;xx++){int rise=Math.max(0,Math.min(xx-x+1,x+width-xx));fill(xx,xx+1,z-1,z+length+1,4+height+rise,5+height+rise,roof);}
        fill(x+width/2,x+width/2+1,z+length/2,z+length/2+1,6,7,9);
    }
    static float[] average(String texture)throws Exception{try(InputStream in=ExportRenderScene.class.getClassLoader().getResourceAsStream("assets/minecraft/textures/block/"+texture+".png")){
        if(in==null)throw new IOException(texture);java.awt.image.BufferedImage source=javax.imageio.ImageIO.read(in);
        try(NativeImage image=new NativeImage(source.getWidth(),source.getHeight(),false)){
            for(int x=0;x<source.getWidth();x++)for(int y=0;y<source.getHeight();y++){int argb=source.getRGB(x,y);image.setPixelRGBA(x,y,(argb&0xff00ff00)|((argb>>>16)&255)|((argb&255)<<16));}
            return DhGroundObjectMaterials.average(image,Math.min(16,image.getWidth()),Math.min(16,image.getHeight()));}}}
    static DhGroundObjectFaceMaterial material(String name)throws Exception{
        float[][] out=new float[6][6];
        for(int face=0;face<6;face++){
            String tex=name;boolean tinted=name.equals("oak_leaves")||name.equals("water");
            if(name.equals("grass_block")){tex=face==3?"grass_block_top":face==2?"dirt":"grass_block_side";tinted=face==3;}
            if(name.equals("oak_log"))tex=face==2||face==3?"oak_log_top":"oak_log";
            if(name.equals("water"))tex="water_still";
            float[] a=average(tex);int offset=tinted?3:0;for(int c=0;c<3;c++)out[face][c+offset]=a[c];
            if(name.equals("grass_block")&&face!=2&&face!=3){float[] overlay=average("grass_block_side_overlay");for(int c=0;c<3;c++){out[face][c]*=1-overlay[3];out[face][c+3]=overlay[c]*overlay[3];}}
        }return new DhGroundObjectFaceMaterial(out);
    }
    static int sky(int x,int y,int z){return x<0||z<0||x>=N||z>=N||y>=tops[x][z]?15:7;}
    static int lamp(int x,int y,int z){int d=Math.min(Math.abs(x-15)+Math.abs(y-6)+Math.abs(z-16),Math.abs(x-32)+Math.abs(y-6)+Math.abs(z-15));return Math.max(0,14-d);}
    static DhGroundObjectChunk chunk(int cx,int cz){
        int[] offsets=new int[257];List<Integer> bottoms=new ArrayList<>(),ends=new ArrayList<>(),states=new ArrayList<>(),colors=new ArrayList<>(),lights=new ArrayList<>();
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int wx=cx*16+x,wz=cz*16+z;offsets[x*16+z]=states.size();
            for(int y=0;y<H;){int id=voxels[wx][wz][y];if(id==0){y++;continue;}int end=y+1;while(end<H&&voxels[wx][wz][end]==id)end++;
                bottoms.add(y);ends.add(end);states.add(id);colors.add(id==3?0x7cac45:id==7?0x6b9d36:id==10?0x3f76e4:0x888888);
                for(int f=0;f<6;f++){int qx=wx+(f==0?-1:f==1?1:0),qz=wz+(f==4?-1:f==5?1:0),qy=f==2?y-1:f==3?end:(y+end)/2;
                    lights.add((sky(qx,qy,qz)<<4)|lamp(qx,qy,qz));}y=end;
            }}offsets[256]=states.size();int n=states.size();short[] b=new short[n],t=new short[n],m=new short[n];int[] rgb=new int[n];byte[] kind=new byte[n],light=new byte[n*6];
        for(int i=0;i<n;i++){b[i]=bottoms.get(i).shortValue();t[i]=ends.get(i).shortValue();m[i]=states.get(i).shortValue();rgb[i]=colors.get(i);kind[i]=(byte)(m[i]==7?2:m[i]==6?3:m[i]==10?4:1);for(int f=0;f<6;f++)light[i*6+f]=lights.get(i*6+f).byteValue();}
        String[] palette=Arrays.stream(names).map(s->"minecraft:"+s).toArray(String[]::new);byte[] tint=new byte[palette.length];tint[3]=1;tint[7]=2;tint[10]=3;
        return new DhGroundObjectChunk(cx,cz,-64,320,1,offsets,b,t,rgb,kind,palette,tint,m,light);
    }
    static void write(Path file,DhGroundObjectBuilt mesh)throws Exception{try(OutputStream out=Files.newOutputStream(file)){for(DhGroundObjectBufferPart part:mesh.parts){ByteBuffer b=part.rendered.vertexBuffer();byte[] data=new byte[b.remaining()];b.get(data);out.write(data);}}mesh.release();}
    public static void main(String[]args)throws Exception{
        Path output=Path.of(args[0]);Files.createDirectories(output);
        for(int x=0;x<N;x++)for(int z=0;z<N;z++){int h=land(x,z);fill(x,x+1,z,z+1,0,h-2,1);fill(x,x+1,z,z+1,h-2,h-1,2);fill(x,x+1,z,z+1,h-1,h,3);}
        house(8,10,14,13,5,4,8);house(26,10,12,10,5,8,9);house(42,12,9,9,5,8,20);
        for(int[] tr:trees){int x=tr[0],z=tr[1],y=land(x,z);fill(x,x+1,z,z+1,y,y+8,6);
            for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)for(int dy=5;dy<=11;dy++)if(Math.abs(dx)+Math.abs(dz)+Math.abs(dy-8)<7)fill(x+dx,x+dx+1,z+dz,z+dz+1,y+dy,y+dy+1,7);}
        fill(22,31,27,34,2,4,10);fill(22,31,27,34,4,7,0);
        for(int x=0;x<N;x++)for(int z=0;z<N;z++)for(int y=H-1;y>=0;y--)if(voxels[x][z][y]!=0&&voxels[x][z][y]!=10){tops[x][z]=y+1;break;}
        Map<String,DhGroundObjectFaceMaterial> materials=new HashMap<>();for(int i=1;i<names.length;i++)materials.put("minecraft:"+names[i],material(names[i]));
        DhGroundObjectChunk[] chunks=new DhGroundObjectChunk[16];DhGroundObjectCoarseChunk[] coarse=new DhGroundObjectCoarseChunk[256];
        for(int x=0;x<4;x++)for(int z=0;z<4;z++){chunks[x*4+z]=chunk(x,z);coarse[x*16+z]=new DhGroundObjectCoarseChunk(chunks[x*4+z],true);}
        write(output.resolve("town-fine.bin"),DhGroundObjectMeshBuild.build(1,0,1,chunks,()->false,materials));
        write(output.resolve("town-lod8.bin"),DhGroundObjectMeshBuild.coarse(1,0,1,coarse,()->false,materials,8));
        write(output.resolve("town-lod16.bin"),DhGroundObjectMeshBuild.coarse(1,0,1,coarse,()->false,materials,16));
        IntBuffer atlas=ByteBuffer.allocate(512*768*16).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        for(int step:new int[]{2,8})for(int x=0;x<N/step;x++)for(int z=0;z<N/step;z++){int top=0;for(int a=0;a<step;a++)for(int b=0;b<step;b++)top=Math.max(top,tops[x*step+a][z*step+b]);
            int at=((z+(step==2?512:0))*512+x)*4;atlas.put(at,top);atlas.put(at+1,x);atlas.put(at+2,z);atlas.put(at+3,1);}
        ByteBuffer bytes=ByteBuffer.allocate(atlas.capacity()*4).order(ByteOrder.LITTLE_ENDIAN);for(int i=0;i<atlas.capacity();i++)bytes.putInt(atlas.get(i));Files.write(output.resolve("shadow.rgba32i"),bytes.array());
        System.out.println("Exported actual production fine/LOD8/LOD16 geometry and height atlas; official vanilla texture averages, controlled town/forest fixture: "+output);
    }
}
