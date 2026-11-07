package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.concurrent.*;

/** Per-screen bounded disk worker and incrementally baked terrain. No live-world/GPS engine mutation. */
final class ReplayMapLayer implements AutoCloseable {
    private static final BufferBuilder BUILDER=new BufferBuilder(2*1024*1024);
    private static final int GRID=128, PIXELS_PER_FRAME=65536;
    private volatile Thread ioThread;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"observer-gps-read");ioThread=t;t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
    private final Path game;
    private final String dimension, mapKey;
    private Future<Boolean> sourceLookup;
    private Future<ReplayMapPatch> pending;
    private final ReplayMapCache decoded=new ReplayMapCache();
    private final ReplayMapDetail detail;
    private boolean available, visible=true;
    private int generation,pendingGeneration;
    private double requestedX=Double.NaN,requestedZ,requestedSpan;
    private ReplayMapPatch patch,building;private VertexBuffer mesh;private int cell,vertices,pixel;
    private NativeImage stagingImage;private DynamicTexture texture;
    private volatile boolean closed;
    private String status;

    ReplayMapLayer(Path game,ReplayClip clip) {
        this.game=game;
        dimension=clip.dimension();
        mapKey=clip.mapKey();
        detail=new ReplayMapDetail(game,dimension,io,decoded);
        if(mapKey.isEmpty()||mapKey.equals("session")) {
            status="这段录像没有可识别的世界标识，使用参考网格";
        } else {
            status="正在查找录像世界的GPS地图";
            sourceLookup=io.submit(()->ReplayMapArchive.hasMap(game,mapKey,dimension));
        }
    }
    String label(){
        if(sourceLookup!=null)return "地图：查找中";
        if(!available)return "地图：无图";
        return visible?"地图：开":"地图：关";
    }
    String status(){return enabled()?status+" · "+detail.status():status;}
    boolean canToggle(){return available&&!closed;}
    boolean enabled(){return canToggle()&&visible;}
    void toggle() {
        if(!canToggle())return;
        visible=!visible;
        generation++;if(pending!=null){pending.cancel(true);pending=null;}
        requestedX=Double.NaN;detail.reset();clearGeometry();
        status=visible?"正在读取录像世界的GPS底图":"GPS底图已隐藏";
    }
    void pollSource() {
        if(sourceLookup==null||!sourceLookup.isDone())return;
        try {
            available=sourceLookup.get();
            status=available?"正在读取录像世界的GPS底图":"本机没有这段录像在 "+dimension+" 的GPS底图，使用参考网格";
        } catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            status="GPS地图读取中断，使用参考网格";
        } catch(ExecutionException | CancellationException failure){
            status="GPS地图读取失败："+cause(failure);
        } finally {sourceLookup=null;}
    }
    void update(double cx,double cz,double radius) {
        update(cx,cz,radius,cx,cz,radius);
    }
    void updatePair(double x,double z,double otherX,double otherZ,double nearRadius) {
        double extent=Math.max(Math.abs(otherX-x),Math.abs(otherZ-z));
        update((x+otherX)*.5,(z+otherZ)*.5,Math.max(nearRadius,extent*.64),x,z,nearRadius);
    }
    private void update(double cx,double cz,double radius,double detailX,double detailZ,double detailRadius) {
        if(closed)return;
        pollSource();
        if(pending!=null&&pending.isDone()) {
            try {
                ReplayMapPatch result=pending.get();
                if(pendingGeneration==generation&&enabled()) { clearBuild();building=result;cell=vertices=pixel=0;
                    stagingImage=new NativeImage(result.side()-1,result.side()-1,false);
                    BUILDER.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);status=overviewNote(result)+" · 正在准备地图"; }
            } catch(Exception e){if(pendingGeneration==generation)status="地图读取失败："+cause(e);}
            pending=null;
        }
        if(!enabled())return;
        if(!Double.isFinite(cx)||!Double.isFinite(cz)||!Double.isFinite(radius))return;
        // Zooming in must not throw away the explored background. Keep at least 8 km,
        // and retain the widest window visited while the map is visible.
        double span=8192;while(span<Math.min(32768,Math.max(8192,radius*2.6)))span*=2;
        if(Double.isFinite(requestedX))span=Math.max(span,requestedSpan);
        // Keep a border beyond the visible radius, and use hysteresis instead of rebaking every
        // time the camera jitters across a quantisation boundary.
        double q=span/8,x=Math.rint(cx/q)*q,z=Math.rint(cz/q)*q;
        boolean outside=!Double.isFinite(requestedX)||Math.abs(cx-requestedX)>span*.16||Math.abs(cz-requestedZ)>span*.16;
        if(pending==null&&building==null&&(outside||span!=requestedSpan)) {
            requestedX=x;requestedZ=z;requestedSpan=span;pendingGeneration=generation;
            double size=span;
            pending=io.submit(()->{
                if(closed)return null;
                try{return ReplayMapArchive.load(game,mapKey,dimension,x,z,size,decoded,2048);}
                finally{if(closed)decoded.clear();}
            });
        }
        advance();
        detail.update(mapKey,detailX,detailZ,detailRadius);
    }
    private void advance() {
        if(building==null)return;int side=building.side(),textureSide=side-1,total=GRID*GRID,spent=0;
        long until=System.nanoTime()+2_000_000;
        while(pixel<textureSide*textureSide&&spent++<PIXELS_PER_FRAME) {
            int x=pixel%textureSide,z=pixel/textureSide,color=building.displayColor(x,z);pixel++;
            stagingImage.setPixelRGBA(x,z,(color&0xff00ff00)|((color>>>16)&255)|((color&255)<<16));
            if((spent&255)==0&&System.nanoTime()>=until)break;
        }
        if(pixel<textureSide*textureSide)return;
        spent=0;
        while(cell<total&&spent++<1024) {
            int x=cell%GRID,z=cell/GRID;cell++;
            // Colour coverage is in the texture, independent of the coarser height mesh.
            // A missing corner must not erase the other three corners or a thin known coastline.
            vertex(x,z);vertex(x,z+1);vertex(x+1,z);
            vertex(x+1,z);vertex(x,z+1);vertex(x+1,z+1);
            if((spent&63)==0&&System.nanoTime()>=until)break;
        }
        if(cell<total)return;
        BufferBuilder.RenderedBuffer data=BUILDER.end();
        VertexBuffer replacement=null;DynamicTexture[] uploaded={null};NativeImage image=stagingImage;stagingImage=null;
        try {
            ShaderPipelineCompat.aroundTextureUpload(()->{
                uploaded[0]=new DynamicTexture(image);
                uploaded[0].setFilter(false,false);
            });
            replacement=new VertexBuffer(VertexBuffer.Usage.STATIC);replacement.bind();
            BufferBuilder.RenderedBuffer submitted=data;data=null;replacement.upload(submitted);
            if(mesh!=null)mesh.close();if(texture!=null)texture.close();
            mesh=replacement;texture=uploaded[0];replacement=null;uploaded[0]=null;
        } catch(RuntimeException failure) {
            if(replacement!=null)replacement.close();
            if(uploaded[0]!=null)uploaded[0].close();else image.close();
            throw failure;
        } finally {if(data!=null)data.release();VertexBuffer.unbind();}
        patch=building;building=null;status=overviewNote(patch);
    }
    private void vertex(int x,int z) {
        BUILDER.vertex(x*building.span()/GRID,64,z*building.span()/GRID)
                .uv(x/(float)GRID,z/(float)GRID).color(255,255,255,255).endVertex();vertices++;
    }
    void draw(Matrix4f view,Matrix4f projection,Vector3d origin) {
        if(!enabled()||mesh==null||texture==null||patch==null)return;
        RenderSystem.disableCull();RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.setShaderTexture(0,texture.getId());
        RenderSystem.depthMask(false);
        mesh.bind();try {mesh.drawWithShader(new Matrix4f(view).translate((float)(patch.x()-origin.x),
                (float)-origin.y,(float)(patch.z()-origin.z)),projection,GameRenderer.getPositionTexColorShader());}
        finally {VertexBuffer.unbind();RenderSystem.depthMask(true);}
        detail.draw(view,projection,origin);
    }
    private void clearBuild(){if(building!=null&&BUILDER.building())BUILDER.end().release();building=null;if(stagingImage!=null){stagingImage.close();stagingImage=null;}}
    private void clearGeometry(){clearBuild();patch=null;if(mesh!=null){mesh.close();mesh=null;}if(texture!=null){texture.close();texture=null;}}
    private static String overviewNote(ReplayMapPatch p){return p.note().replace("GPS缓存地形（非战时快照）","GPS宽域平面底图（Y=64；非战时快照）").replace("GPS平面底图（高度不全，参考面Y=64；非战时快照）","GPS宽域平面底图（Y=64；非战时快照）");}
    private static String cause(Exception e){Throwable t=e;while(t.getCause()!=null)t=t.getCause();return t.getMessage()==null?t.getClass().getSimpleName():t.getMessage();}
    @Override public void close(){
        if(closed)return;closed=true;generation++;detail.close();
        if(pending!=null)pending.cancel(true);
        if(sourceLookup!=null){sourceLookup.cancel(true);sourceLookup=null;}
        // Cancel reads, then release the LRU on its own worker even when the screen closed idle.
        io.submit(decoded::clear);io.shutdown();Thread worker=ioThread;if(worker!=null)worker.interrupt();
        clearGeometry();
    }
}
