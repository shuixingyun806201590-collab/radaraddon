package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMacroData;
import com.yourname.radaraddon.dhground.DhGroundMacroPlanner;
import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** Opt-in analytical macro surface map: no chunk generation, no terrain packet changes.
 * Worker reads use the existing DH L1 worker and its epoch gate. Render only
 * uploads a 128x128 premultiplied colour/coverage raster, no disk access. */
final class DhGroundMacroLod {
    static final boolean ENABLED=Boolean.getBoolean("radar.farmesh.macroLod");
    private static final DhGroundMacroData DATA=new DhGroundMacroData();
    private static DhGroundMacroPlanner planner; // allocated by worker only when enabled
    private static final int C=DhGroundMacroData.CELL,S=DhGroundMacroData.SIDE;
    private static volatile DhGroundMacroData.Raster raster;
    private static DhGroundMacroData.Raster uploaded;
    private static DynamicTexture texture;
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
        if(texture!=null) texture.close();
        texture=null;uploaded=null;uploadFailed=false;
    }
    static DhGroundMacroData.Raster snapshot(){return raster;}
    static void bind(ShaderInstance sh,DhGroundMacroData.Raster next,double camX,double camZ,double reach,double sea,boolean active){
        if(!ENABLED||!active||uploadFailed||next==null||next.count()==0
                || !Double.isFinite(camX)||!Double.isFinite(camZ)||!Double.isFinite(reach)||!Double.isFinite(sea)
                || Math.abs(camX-((double)next.gx()+S/2)*C)>3.0*C
                || Math.abs(camZ-((double)next.gz()+S/2)*C)>3.0*C){
            sh.safeGetUniform("MacroMapParams").set(0f,0f,0f,0f);
            sh.setSampler("MacroMap",0);return;
        }
        if(next!=uploaded){
            // DynamicTexture uploads can change the current texture binding.
            // Restore the active unit and its binding even on allocation failure.
            int unit=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
            int previous=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
            try {
                if(texture==null)texture=new DynamicTexture(S,S,false);
                for(int z=0;z<S;z++)for(int x=0;x<S;x++)texture.getPixels().setPixelRGBA(x,z,next.rgba()[z*S+x]);
                texture.upload();texture.setFilter(true,false);uploaded=next;
            } catch(RuntimeException | LinkageError ex) {
                releaseTexture();uploadFailed=true;
                sh.safeGetUniform("MacroMapParams").set(0f,0f,0f,0f);
                sh.setSampler("MacroMap",0);
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] macro raster upload failed; using analytic background",ex);
                return;
            } finally {
                org.lwjgl.opengl.GL13.glActiveTexture(unit);
                com.mojang.blaze3d.platform.GlStateManager._activeTexture(unit);
                org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,previous);
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(previous);
            }
        }
        // Camera relative offset avoids subtracting large floats in GLSL.
        sh.setSampler("MacroMap",texture.getId());
        sh.safeGetUniform("MacroSea").set((float)sea);
        sh.safeGetUniform("MacroMapParams").set((float)(camX-(double)next.gx()*C),(float)(camZ-(double)next.gz()*C),
            1f/(S*C),(float)Math.max(DhGroundMacroData.NEAR,Math.sqrt(2)*reach+C));
    }
    static String status(){
        var r=raster;
        return "; macro geography "+(ENABLED?"experimental":"off")+", reads "+reads+", accepted "+hits+", unknown "+misses+", raster cells "+(r==null?0:r.count());
    }
}
