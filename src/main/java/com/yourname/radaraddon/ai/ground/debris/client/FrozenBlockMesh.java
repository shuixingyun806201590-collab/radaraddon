package com.yourname.radaraddon.ai.ground.debris.client;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.client.perf.FrozenVertices;
import com.yourname.radaraddon.ai.ground.debris.TurretDebrisCell;
import com.yourname.radaraddon.client.perf.FrozenBlockGpu;
import java.nio.ByteBuffer;
import java.util.*;
import me.jellysquid.mods.sodium.client.render.texture.SpriteUtil;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Render-thread only. Snapshot immutable block geometry, not live block entity renderers. */
final class FrozenBlockMesh {
    private record Batch(boolean translucent,FrozenVertices vertices,FrozenBlockGpu gpu) {}
    private static final int CHUNK=1024;
    private static final BufferBuilder opaque=new BufferBuilder(65536);
    private static final BufferBuilder sorted=new BufferBuilder(16384);
    private static final int MAX_VERTICES=131072;
    private static boolean capturing;
    final List<TurretDebrisCell> live=new ArrayList<>();
    final Set<TurretDebrisCell> uncached=Collections.newSetFromMap(new IdentityHashMap<>());
    int cachedCells, sortedVertices;
    private int estimatedVertices;
    private static final ByteBuffer scratch=ByteBuffer.allocateDirect(CHUNK*FrozenVertices.STRIDE);
    private final List<Batch> batches=new ArrayList<>();
    private final Set<TextureAtlasSprite> animated=Collections.newSetFromMap(new IdentityHashMap<>());
    int vertices;
    boolean usedGpu;

    private final class Capture extends BakedModelWrapper<BakedModel> {
        Capture(BakedModel model){super(model);}
        @Override public List<BakedQuad> getQuads(BlockState state,Direction face,RandomSource rng,ModelData data,RenderType layer) {
            var quads=super.getQuads(state,face,rng,data,layer);
            estimatedVertices+=4*quads.size();
            for(var quad:quads) if(SpriteUtil.hasAnimation(quad.getSprite()))animated.add(quad.getSprite());
            return quads;
        }
    }

    private int cursor;
    private boolean exceeded;

    boolean complete() {return !exceeded && vertices>0 && vertices<=MAX_VERTICES;}

    // All builders are flushed and released before returning, even when the next slice is another wreck.
    boolean captureSlice(TurretDebrisRenderPart data,long deadline) {
        if(capturing || System.nanoTime()>=deadline)return false;
        var mc=Minecraft.getInstance();
        var dispatcher=mc.getBlockRenderer();
        var pose=new PoseStack();
        capturing=true;
        try {
            int end=Math.min(cursor+16,data.part.cells().size());
            while(cursor<end && System.nanoTime()<deadline){
                var cell=data.part.cells().get(cursor++);
                BlockState state=cell.state();
                if(data.failed.contains(cell.pos()))continue;
                boolean entity=data.entities.containsKey(cell.pos());
                if(state.getRenderShape()!=RenderShape.MODEL){
                    if(entity)live.add(cell);
                    continue;
                }
                ModelData modelData=data.models.get(cell.pos());
                var model=dispatcher.getBlockModel(state);
                var layers=modelData==null?null:model.getRenderTypes(state,RandomSource.create(42L),modelData);
                // Validate the entire cell before emitting any layer. Otherwise fallback duplicates its earlier faces.
                boolean supported=layers!=null;
                if(supported)for(var layer:layers){
                    if(layer!=RenderType.solid() && layer!=RenderType.cutout() && layer!=RenderType.cutoutMipped()
                            && layer!=RenderType.translucent()){supported=false;break;}
                    var type=RenderTypeHelper.getEntityRenderType(layer,false);
                    if(type.format()!=DefaultVertexFormat.NEW_ENTITY || type.mode()!=VertexFormat.Mode.QUADS){supported=false;break;}
                }
                if(!supported){
                    uncached.add(cell);
                    live.add(cell);
                    continue;
                }
                if(entity)live.add(cell);
                cachedCells++;
                var capture=new Capture(model);
                int tint=mc.getBlockColors().getColor(state,null,null,0);
                pose.pushPose();
                pose.translate(cell.pos().getX(),cell.pos().getY(),cell.pos().getZ());
                for(var layer:layers){
                    // Keep the original order within each Forge sheet. Translucent quads rejoin the sorted buffer.
                    var output=layer==RenderType.translucent()?sorted:opaque;
                    if(!output.building())output.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    dispatcher.getModelRenderer().renderModel(pose.last(),output,state,capture,
                            (tint>>16&255)/255f,(tint>>8&255)/255f,(tint&255)/255f,
                            0,OverlayTexture.NO_OVERLAY,modelData,layer);
                    if(estimatedVertices>MAX_VERTICES){exceeded=true;return true;}
                }
                pose.popPose();
            }
            finish(sorted,true);
            finish(opaque,false);
            return cursor>=data.part.cells().size();
        } finally {
            try { discard(opaque); }
            finally { try { discard(sorted); } finally { capturing=false; } }
        }
    }

    private static void discard(BufferBuilder builder){
        if(!builder.building())return;
        var unused=builder.endOrDiscardIfEmpty();
        if(unused!=null)unused.release();
    }

    private void finish(BufferBuilder builder,boolean translucent){
        if(!builder.building())return;
        var batch=builder.endOrDiscardIfEmpty();
        if(batch==null)return;
        boolean consumed=false;
        try {
            var stream=new FrozenVertices(batch.vertexBuffer());
            vertices+=stream.count();
            FrozenBlockGpu gpu=null;
            if(translucent)sortedVertices+=stream.count();
            else if(vertices<=MAX_VERTICES && FrozenBlockGpu.available(stream.count())){
                consumed=true;
                gpu=FrozenBlockGpu.upload(stream,batch);
            }
            batches.add(new Batch(translucent,stream,gpu));
        } finally {if(!consumed)batch.release();}
    }

    void draw(PoseStack.Pose pose,MultiBufferSource buffers,int light) {
        for(var sprite:animated)SpriteUtil.markSpriteActive(sprite);
        usedGpu=false;
        for(var batch:batches){
            if(batch.gpu!=null && batch.gpu.draw(pose,buffers,light)){
                usedGpu=true;
                continue;
            }
            var out=buffers.getBuffer(batch.translucent ? RenderTypeHelper.getEntityRenderType(RenderType.translucent(),false) : Sheets.cutoutBlockSheet());
            var writer=VertexBufferWriter.tryOf(out);
            var stream=batch.vertices;
            for(int start=0;start<stream.count();start+=CHUNK){
                int n=Math.min(CHUNK,stream.count()-start);
                stream.transform(pose.pose(),pose.normal(),light,start,n,scratch);
                if(writer!=null){
                    try(var stack=MemoryStack.stackPush()){
                        writer.push(stack,MemoryUtil.memAddress(scratch),n,
                                VertexFormatRegistry.instance().get(DefaultVertexFormat.NEW_ENTITY));
                    }
                }else{
                    for(int i=0;i<n;i++){
                        int offset=i*36,rgba=scratch.getInt(offset+12);
                        out.vertex(scratch.getFloat(offset),scratch.getFloat(offset+4),scratch.getFloat(offset+8),
                                (rgba&255)/255f,(rgba>>>8&255)/255f,(rgba>>>16&255)/255f,(rgba>>>24)/255f,
                                scratch.getFloat(offset+16),scratch.getFloat(offset+20),scratch.getInt(offset+24),
                                scratch.getInt(offset+28),scratch.get(offset+32)/127f,scratch.get(offset+33)/127f,scratch.get(offset+34)/127f);
                    }
                }
            }
        }
    }
}
