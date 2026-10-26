package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/** Per-screen bounded disk worker and incrementally baked terrain. No live-world/GPS engine mutation. */
final class ReplayMapLayer implements AutoCloseable {
    private static final BufferBuilder BUILDER=new BufferBuilder(2*1024*1024);
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"observer-gps-read");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
    private final Path game;private final String dimension,preferred;
    private Future<List<String>> catalog;private Future<ReplayMapPatch> pending;
    private List<String> profiles=List.of();private int choice=-1,generation,pendingGeneration;
    private double requestedX=Double.NaN,requestedZ,requestedSpan;
    private ReplayMapPatch patch,building;private VertexBuffer mesh;private int cell,vertices;
    private boolean closed;private String status="GPS底图关闭";

    ReplayMapLayer(Path game,ReplayClip clip) {
        this.game=game;dimension=clip.dimension();preferred=clip.mapKey();
        catalog=io.submit(()->ReplayMapArchive.profiles(game,dimension));
    }
    String label(){return choice<0?"地图：无":"地图："+(choice+1)+"/"+profiles.size();}
    String status(){return status;}
    boolean enabled(){return choice>=0;}
    void cycle() {
        pollCatalog();
        if(profiles.isEmpty()){status="此维度没有GPS地图缓存；先进入世界让GPS绘图";return;}
        choice=choice<0?0:choice+1;if(choice>=profiles.size())choice=-1;
        generation++;requestedX=Double.NaN;clearGeometry();
        status=choice<0?"GPS底图关闭":"地图分组："+profiles.get(choice)+" · 正在读取";
    }
    private void pollCatalog() {
        if(catalog==null||!catalog.isDone())return;
        try {
            List<String> found=new ArrayList<>(catalog.get());
            if(found.remove(preferred))found.add(0,preferred);
            profiles=List.copyOf(found);
        } catch(Exception e){status="GPS目录读取失败："+cause(e);}
        catalog=null;
    }
    void update(double cx,double cz,double radius) {
        if(closed)return;pollCatalog();
        if(pending!=null&&pending.isDone()) {
            try {
                ReplayMapPatch result=pending.get();
                if(pendingGeneration==generation&&enabled()) { clearBuild();building=result;cell=vertices=0;
                    BUILDER.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);status=result.note()+" · 正在准备地图"; }
            } catch(Exception e){if(pendingGeneration==generation)status="地图读取失败："+cause(e);}
            pending=null;
        }
        if(!enabled())return;
        double span=512;while(span<Math.min(32768,Math.max(512,radius*2)))span*=2;
        double q=span/4,x=Math.floor(cx/q)*q,z=Math.floor(cz/q)*q;
        if(pending==null&&building==null&&(x!=requestedX||z!=requestedZ||span!=requestedSpan)) {
            requestedX=x;requestedZ=z;requestedSpan=span;pendingGeneration=generation;
            String key=profiles.get(choice);double size=span;
            pending=io.submit(()->ReplayMapArchive.load(game,key,dimension,x,z,size));
        }
        advance();
    }
    private void advance() {
        if(building==null)return;int side=building.side(),total=(side-1)*(side-1),spent=0;
        long until=System.nanoTime()+2_000_000;
        while(cell<total&&spent++<1024) {
            int x=cell%(side-1),z=cell/(side-1);cell++;
            int a=z*side+x,b=a+1,c=a+side,d=c+1;
            if((building.colors()[a]>>>24)!=0&&(building.colors()[b]>>>24)!=0
                    &&(building.colors()[c]>>>24)!=0&&(building.colors()[d]>>>24)!=0) {
                vertex(a,x,z);vertex(c,x,z+1);vertex(b,x+1,z);
                vertex(b,x+1,z);vertex(c,x,z+1);vertex(d,x+1,z+1);
            }
            if((spent&63)==0&&System.nanoTime()>=until)break;
        }
        if(cell<total)return;
        BufferBuilder.RenderedBuffer data=BUILDER.end();
        try {
            if(mesh!=null){mesh.close();mesh=null;}
            if(vertices>0) {mesh=new VertexBuffer(VertexBuffer.Usage.STATIC);mesh.bind();mesh.upload(data);}
            else data.release();
        } finally {VertexBuffer.unbind();}
        patch=building;building=null;status=patch.note()+" · "+profiles.get(choice);
    }
    private void vertex(int index,int x,int z) {
        int color=building.colors()[index];
        BUILDER.vertex(x*building.step(),building.heights()[index],z*building.step())
                .color((color>>16)&255,(color>>8)&255,color&255,255).endVertex();vertices++;
    }
    void draw(Matrix4f view,Matrix4f projection,Vector3d origin) {
        if(!enabled()||mesh==null||patch==null)return;
        RenderSystem.disableCull();RenderSystem.setShader(GameRenderer::getPositionColorShader);
        mesh.bind();try {mesh.drawWithShader(new Matrix4f(view).translate((float)(patch.x()-origin.x),
                (float)-origin.y,(float)(patch.z()-origin.z)),projection,GameRenderer.getPositionColorShader());}
        finally {VertexBuffer.unbind();}
    }
    private void clearBuild(){if(building!=null&&BUILDER.building())BUILDER.end().release();building=null;}
    private void clearGeometry(){clearBuild();patch=null;if(mesh!=null){mesh.close();mesh=null;}}
    private static String cause(Exception e){Throwable t=e;while(t.getCause()!=null)t=t.getCause();return t.getMessage()==null?t.getClass().getSimpleName():t.getMessage();}
    @Override public void close(){if(closed)return;closed=true;generation++;io.shutdownNow();clearGeometry();}
}
