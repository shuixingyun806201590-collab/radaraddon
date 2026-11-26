package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMacroData;
import com.yourname.radaraddon.dhground.DhGroundMacroPlanner;
import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL15;
import java.nio.ByteBuffer;

/** Default-on analytical macro surface map: no chunk generation, no terrain packet changes.
 * Worker reads use the existing DH L1 worker and its epoch gate. Render only
 * uploads a 128x128 premultiplied colour/coverage raster, no disk access. */
final class DhGroundMacroLod {
    static final boolean ENABLED=Boolean.parseBoolean(System.getProperty("radar.farmesh.macroLod","true"));
    private static final DhGroundMacroData DATA=new DhGroundMacroData();
    private static DhGroundMacroPlanner planner; // allocated by worker only when enabled
    private static final int C=DhGroundMacroData.CELL,S=DhGroundMacroData.SIDE;
    private static volatile DhGroundMacroData.Raster raster;
    private static DhGroundMacroData.Raster uploaded;
    private static int texture;
    private static ByteBuffer uploadBytes;
    private static final int[] UNPACK={GL11.GL_UNPACK_ALIGNMENT,GL11.GL_UNPACK_ROW_LENGTH,GL11.GL_UNPACK_SKIP_ROWS,GL11.GL_UNPACK_SKIP_PIXELS,GL11.GL_UNPACK_SWAP_BYTES,GL11.GL_UNPACK_LSB_FIRST};
    private static final int[] OLD_UNPACK=new int[UNPACK.length];
    private static boolean uploadFailed;
    // Worker-only cursor; reset by epoch change, never under a disk lock.
    private static int workerEpoch=-1, anchorX,anchorZ,point,gx,gz;
    private static final int[][] samples=new int[5][];
    private static final int[] X={2,1,3,1,3}, Z={2,1,1,3,3};
    private static long lastProbe;
    private static volatile long reads, hits, misses;
    private DhGroundMacroLod(){}
    record Probe(int gx,int gz,int point,int x,int z) {}
    // Called under L1 PUBLISH_GATE. A new epoch invalidates incomplete patches.
    static Probe next(int epoch,int cx,int cz,long now){
        if(!ENABLED) return null;
        if(planner==null)planner=new DhGroundMacroPlanner();
        int ax=Math.floorDiv(cx,C),az=Math.floorDiv(cz,C);
        if(workerEpoch!=epoch || Math.abs((long)ax-anchorX)>2 || Math.abs((long)az-anchorZ)>2){
            workerEpoch=epoch;anchorX=ax;anchorZ=az;point=0;planner.reanchor();
            java.util.Arrays.fill(samples,null);
            raster=DATA.raster(ax,az);
            lastProbe=0;
        }
        if(now-lastProbe<1_500_000_000L) return null;
        // One read per eligible L1 pass, with no unbounded search loop.
        if(point!=0&&!DhGroundMacroPlanner.eligible(gx,gz,cx,cz))point=0;
        if(point==0){
            var cell=planner.next(anchorX,anchorZ,cx,cz,now,key->DATA.contains((int)(key>>32),(int)key));
            if(cell==null)return null;
            gx=cell.x();gz=cell.z();
            java.util.Arrays.fill(samples,null);
        }
        lastProbe=now;
        return new Probe(gx,gz,point,gx*C+X[point]*(C/4),gz*C+Z[point]*(C/4));
    }
    // Same gate as next(); disk read takes place outside the gate.
    static void accept(int epoch,Probe p,int[] result){
        if(epoch!=workerEpoch||p.gx()!=gx||p.gz()!=gz||p.point()!=point) return;
        reads++;
        if(result==null){misses++;planner.miss(new DhGroundMacroPlanner.Cell(gx,gz),System.nanoTime());point=0;return;}
        samples[point++]=result;
        if(point==5){
            var patch=DhGroundMacroData.classify(gx,gz,samples,DhGroundSurfaceRule.NO_WATER);
            if(patch!=null){DATA.put(patch);hits++;raster=DATA.raster(anchorX,anchorZ);}
            else {misses++;planner.miss(new DhGroundMacroPlanner.Cell(gx,gz),System.nanoTime());}
            point=0;
        }
    }
    static void forgetData(){
        DATA.clear();if(planner!=null)planner.clear();workerEpoch=-1;point=0;lastProbe=0;raster=null;
        java.util.Arrays.fill(samples,null);
    }
    // Client/render thread, separate from worker-owned map.
    static void releaseTexture(){
        if(texture!=0) GL11.glDeleteTextures(texture);
        texture=0;uploaded=null;uploadBytes=null;uploadFailed=false;
    }
    static DhGroundMacroData.Raster snapshot(){return raster;}
    static int prepare(DhGroundMacroData.Raster next,double camX,double camZ,double reach,double sea,boolean active){
        if(!ENABLED||!active||uploadFailed||next==null||next.count()==0
                || !Double.isFinite(camX)||!Double.isFinite(camZ)||!Double.isFinite(reach)||!Double.isFinite(sea)
                || Math.abs(camX-((double)next.gx()+S/2)*C)>3.0*C
                || Math.abs(camZ-((double)next.gz()+S/2)*C)>3.0*C){
            return 0;
        }
        if(next!=uploaded){
            // The raster is raw data, not sRGB colour. Avoid NativeImage's
            // upload state and do not depend on another mod's PBO or stride.
            int previous=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int pbo=GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
            for(int i=0;i<UNPACK.length;i++)OLD_UNPACK[i]=GL11.glGetInteger(UNPACK[i]);
            try {
                GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER,0);
                for(int i=0;i<UNPACK.length;i++)GL11.glPixelStorei(UNPACK[i],i==0?1:0);
                if(uploadBytes==null)uploadBytes=BufferUtils.createByteBuffer(S*S*4);
                uploadBytes.clear();
                for(int p:next.rgba())uploadBytes.put((byte)p).put((byte)(p>>>8)).put((byte)(p>>>16)).put((byte)(p>>>24));
                uploadBytes.flip();
                if(texture==0){
                    texture=GL11.glGenTextures();
                    if(texture==0)throw new IllegalStateException("macro texture allocation failed");
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,S,S,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,uploadBytes);
                    if(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH)!=S
                            ||GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_HEIGHT)!=S
                            ||GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_INTERNAL_FORMAT)!=GL11.GL_RGBA8)
                        throw new IllegalStateException("macro texture storage mismatch");
                } else {
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
                    GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,S,S,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,uploadBytes);
                }
                uploaded=next;
            } catch(RuntimeException | LinkageError ex) {
                releaseTexture();uploadFailed=true;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] macro raster upload failed; using analytic background",ex);
                return 0;
            } finally {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D,previous);
                for(int i=0;i<UNPACK.length;i++)GL11.glPixelStorei(UNPACK[i],OLD_UNPACK[i]);
                GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER,pbo);
            }
        }
        return texture;
    }
    static float offsetX(DhGroundMacroData.Raster r,double x){return (float)(x-(double)r.gx()*C);}
    static float offsetZ(DhGroundMacroData.Raster r,double z){return (float)(z-(double)r.gz()*C);}
    static float invExtent(){return 1f/(S*C);}
    static float inner(double reach){return (float)Math.max(DhGroundMacroData.NEAR,Math.sqrt(2)*reach+C);}
    static void bind(ShaderInstance sh,DhGroundMacroData.Raster next,double camX,double camZ,double reach,double sea,boolean active){
        int id=prepare(next,camX,camZ,reach,sea,active);
        sh.setSampler("MacroMap",id);
        if(id==0){sh.safeGetUniform("MacroMapParams").set(0f,0f,0f,0f);return;}
        // Camera relative offset avoids subtracting large floats in GLSL.
        sh.safeGetUniform("MacroSea").set((float)sea);
        sh.safeGetUniform("MacroMapParams").set(offsetX(next,camX),offsetZ(next,camZ),invExtent(),inner(reach));
    }
    static String status(){
        var r=raster;
        return "; macro geography "+(ENABLED?"experimental":"off")+", reads "+reads+", accepted "+hits+", unknown "+misses+", raster cells "+(r==null?0:r.count());
    }
}
