package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.concurrent.*;

/** Independent near-detail raster/mesh. Disk work shares the parent's single worker and tile LRU. */
final class ReplayMapDetail implements AutoCloseable {
    private static final int GRID=256, PIXELS=1024;
    // MC 1.20.1 BufferBuilder owns native memory without close. Reuse this render-thread
    // pool across screens; it is separate from the overview builder, so both layers can bake.
    private static final BufferBuilder builder=new BufferBuilder(2*1024*1024);
    private final Path game;private final String dimension;
    private final ExecutorService io;private final ReplayMapCache decoded;
    private Future<ReplayMapPatch> pending;
    private ReplayMapPatch patch,building;
    private NativeImage image;private DynamicTexture texture;private VertexBuffer mesh;
    private double requestedX=Double.NaN,requestedZ,requestedSpan;
    private int pixel,cell;private boolean closed;private String error="";

    ReplayMapDetail(Path game,String dimension,ExecutorService io,ReplayMapCache decoded) {
        this.game=game;this.dimension=dimension;this.io=io;this.decoded=decoded;
    }
    String status(){if(!error.isEmpty())return "近景读取失败："+error;return patch==null?"近景细节准备中":"近景 "+(int)patch.span()+"格 · "+patch.step()+"格/像素（按原图精度）";}
    void update(String key,double cx,double cz,double radius) {
        if(closed)return;
        if(pending!=null&&pending.isDone()) {
            try {
                ReplayMapPatch loaded=pending.get();clearBuild();error="";building=loaded;pixel=cell=0;
                image=new NativeImage(PIXELS,PIXELS,false);
                builder.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);
            } catch(CancellationException cancelled) { /* Source change or screen close. */ }
              catch(Exception failure) { clearBuild();Throwable cause=failure;while(cause.getCause()!=null)cause=cause.getCause();error=String.valueOf(cause.getMessage()); }
            pending=null;
        }
        double span=512;while(span<Math.min(2048,Math.max(512,radius*2.6)))span*=2;
        double q=span/8,x=Math.rint(cx/q)*q,z=Math.rint(cz/q)*q;
        boolean outside=!Double.isFinite(requestedX)||Math.abs(cx-requestedX)>span*.16||Math.abs(cz-requestedZ)>span*.16;
        if(pending==null&&building==null&&(outside||span!=requestedSpan)) {
            requestedX=x;requestedZ=z;requestedSpan=span;double size=span;
            pending=io.submit(()->ReplayMapArchive.load(game,key,dimension,x,z,size,decoded,PIXELS,true));
        }
        advance();
    }
    private void advance() {
        if(building==null)return;long until=System.nanoTime()+2_000_000;int spent=0;
        while(pixel<PIXELS*PIXELS&&spent++<16384) {
            int x=pixel%PIXELS,z=pixel/PIXELS,color=building.colors()[z*building.side()+x];pixel++;
            // Unknown detail is transparent, never an opaque survey grid over the background.
            image.setPixelRGBA(x,z,(color&0xff00ff00)|((color>>>16)&255)|((color&255)<<16));
            if((spent&255)==0&&System.nanoTime()>=until)break;
        }
        if(pixel<PIXELS*PIXELS)return;spent=0;
        while(cell<GRID*GRID&&spent++<512) {
            int x=cell%GRID,z=cell/GRID;cell++;
            // No invented ramps into missing heights. Complete local cells retain real relief
            // even when a distant corner of the wide overview has never been surveyed.
            if(hasColor(x,z)) {
                boolean raised=height(x,z)!=Short.MIN_VALUE&&height(x+1,z)!=Short.MIN_VALUE
                        &&height(x,z+1)!=Short.MIN_VALUE&&height(x+1,z+1)!=Short.MIN_VALUE;
                vertex(x,z,raised);vertex(x,z+1,raised);vertex(x+1,z,raised);
                vertex(x+1,z,raised);vertex(x,z+1,raised);vertex(x+1,z+1,raised);
            }
            if((spent&63)==0&&System.nanoTime()>=until)break;
        }
        if(cell<GRID*GRID)return;
        BufferBuilder.RenderedBuffer data=builder.end();VertexBuffer replacement=null;
        DynamicTexture[] uploaded={null};NativeImage staged=image;image=null;
        try {
            ShaderPipelineCompat.aroundTextureUpload(()->{uploaded[0]=new DynamicTexture(staged);uploaded[0].setFilter(false,false);});
            replacement=new VertexBuffer(VertexBuffer.Usage.STATIC);replacement.bind();
            BufferBuilder.RenderedBuffer submitted=data;data=null;replacement.upload(submitted);
            if(mesh!=null)mesh.close();if(texture!=null)texture.close();
            mesh=replacement;texture=uploaded[0];replacement=null;uploaded[0]=null;
            patch=building;building=null;
        } catch(RuntimeException failure) {
            if(replacement!=null)replacement.close();
            if(uploaded[0]!=null)uploaded[0].close();else staged.close();
            throw failure;
        } finally {if(data!=null)data.release();VertexBuffer.unbind();}
    }
    private short height(int x,int z){int stride=PIXELS/GRID;return building.heights()[z*stride*building.side()+x*stride];}
    /** A missing corner must not drop an entire 4x4 patch of real coastline.
     * Transparent texels are discarded by the position_tex_color shader. */
    private boolean hasColor(int x,int z){
        int stride=PIXELS/GRID,side=building.side(),first=z*stride*side+x*stride;
        int[] colors=building.colors();
        for(int row=0;row<stride;row++)for(int col=0;col<stride;col++)
            if(colors[first+row*side+col]!=0)return true;
        return false;
    }
    private void vertex(int x,int z,boolean raised) {
        builder.vertex(x*building.span()/GRID,raised?height(x,z):64,z*building.span()/GRID)
                .uv(x/(float)GRID,z/(float)GRID).color(255,255,255,255).endVertex();
    }
    void draw(Matrix4f view,Matrix4f projection,Vector3d origin) {
        if(mesh==null||texture==null||patch==null)return;
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.setShaderTexture(0,texture.getId());
        mesh.bind();try {mesh.drawWithShader(new Matrix4f(view).translate((float)(patch.x()-origin.x),
                (float)-origin.y,(float)(patch.z()-origin.z)),projection,GameRenderer.getPositionTexColorShader());}
        finally {VertexBuffer.unbind();}
    }
    private void clearBuild(){if(building!=null&&builder.building())builder.end().release();building=null;if(image!=null){image.close();image=null;}}
    void reset() {
        if(pending!=null){pending.cancel(true);pending=null;}
        requestedX=Double.NaN;error="";clearBuild();patch=null;
        if(mesh!=null){mesh.close();mesh=null;}if(texture!=null){texture.close();texture=null;}
    }
    @Override public void close(){if(closed)return;closed=true;reset();}
}
