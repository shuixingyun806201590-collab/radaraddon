package com.yourname.radaraddon.ai.ground.debris.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity;
import com.yourname.radaraddon.ai.ground.debris.TurretDebrisPart;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import com.yourname.radaraddon.client.GiantTrackRenderer;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import org.joml.Quaternionf;

/** Full captured shell, copycat skins, fixed CBC bore elevation and frozen fitting models follow one wreck quaternion. */
public final class ThrownTurretRenderer extends EntityRenderer<ThrownTurretEntity> {
    private static final boolean COMPARE=Boolean.getBoolean("radaraddon.compareFrozenBlocks");
    private static final boolean FAST=!Boolean.getBoolean("radaraddon.disableFrozenBlocks")
            && net.minecraftforge.fml.ModList.get().isLoaded("embeddium")
            && java.nio.ByteOrder.nativeOrder()==java.nio.ByteOrder.LITTLE_ENDIAN;
    private Object generation;
    private final Map<ThrownTurretEntity,List<TurretDebrisRenderPart>> cache=new WeakHashMap<>();
    public ThrownTurretRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(ThrownTurretEntity entity){return TextureAtlas.LOCATION_BLOCKS;}
    @Override public void render(ThrownTurretEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        if(entity.snapshot()==null)return;
        Object atlas=Minecraft.getInstance().getModelManager().getMissingModel();
        if(generation!=atlas){cache.clear();generation=atlas;}
        List<TurretDebrisRenderPart> parts=cache.computeIfAbsent(entity,key->{
            List<TurretDebrisRenderPart> result=new ArrayList<>();
            for(TurretDebrisPart part:key.snapshot().parts())result.add(new TurretDebrisRenderPart(key.level(),part,key.getId()));
            return result;
        });
        // The centre is often inside an opaque block. Sample air above the wreck once per draw.
        BlockPos top=BlockPos.containing(entity.getX(),entity.getY()+entity.snapshot().radius()+1,entity.getZ());
        if(entity.level().hasChunkAt(top)){
            int outside=net.minecraft.client.renderer.LevelRenderer.getLightColor(entity.level(),top);
            light=Math.max(light&0xffff,outside&0xffff) | Math.max(light>>>16,outside>>>16)<<16;
        }
        float[] q=entity.renderQuaternion(partial);
        pose.pushPose();
        try{
            pose.mulPose(new Quaternionf(q[1],q[2],q[3],q[0]));
            boolean fast=FAST && !ShaderPipelineCompat.packInUse() && !ShaderPipelineCompat.shadowPass()
                    && com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY.getVertexSize()==36;
            boolean fittings=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                    .distanceToSqr(entity.getPosition(partial))<=96*96;
            for(TurretDebrisRenderPart data:parts)draw(data,pose,buffers,light,fast,fittings);
        }finally{pose.popPose();}
        super.render(entity,yaw,partial,pose,buffers,light);
    }
    private static void draw(TurretDebrisRenderPart data,PoseStack pose,MultiBufferSource buffers,int light,boolean fast,boolean fittings){
        data.world.externalLight=light;
        TurretDebrisPart p=data.part;
        pose.pushPose();
        try{
            pose.translate(p.origin().x,p.origin().y,p.origin().z);
            pose.mulPose(data.orientation);
            pose.scale(data.sx,data.sy,data.sz);
            boolean eligible=fast && p.cells().size()>=8;
            if(eligible && !data.attempted){
                data.attempted=true;
                long begin=System.nanoTime();
                try{data.mesh=FrozenBlockMesh.bake(data);}
                catch(RuntimeException | LinkageError ex){
                    LogUtils.getLogger().warn("[FrozenMesh] capture unavailable, retaining per-cell drawing",ex);
                }
                data.bakeNs=System.nanoTime()-begin;
                if(data.mesh==null)LogUtils.getLogger().info("[FrozenMesh] id={} cells={} fallback bakeUs={}",
                        data.renderId,p.cells().size(),data.bakeNs/1000);
                else LogUtils.getLogger().info("[FrozenMesh] id={} cells={} cachedModels={} fallbackModels={} liveCells={} vertices={} translucentVertices={} bakeUs={}",
                        data.renderId,p.cells().size(),data.mesh.cachedCells,data.mesh.uncached.size(),data.mesh.live.size(),
                        data.mesh.vertices,data.mesh.sortedVertices,data.bakeNs/1000);
            }
            // Interleave one original draw and one cached draw, never duplicate a scene.
            boolean compare=COMPARE && eligible && data.mesh!=null && data.samples<36;
            boolean use=eligible && data.mesh!=null && (!compare || (data.samples&1)==1);
            long begin=System.nanoTime();
            if(use)data.mesh.draw(pose.last(),buffers,light);
            var cells=use?data.mesh.live:p.cells();
            for(int i=0;i<cells.size();i++){
                var cell=cells.get(i);
                if(!data.failed.isEmpty() && data.failed.contains(cell.pos()))continue;
                pose.pushPose();
                try{
                    pose.translate(cell.pos().getX(),cell.pos().getY(),cell.pos().getZ());
                    if((!use || data.mesh.uncached.contains(cell)) && cell.state().getRenderShape()==RenderShape.MODEL)
                        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(cell.state(),pose,buffers,light,OverlayTexture.NO_OVERLAY,data.models.get(cell.pos()),null);
                    var be=fittings?data.entities.get(cell.pos()):null;
                    if(be!=null){
                        var renderer=Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
                        if(renderer!=null && !(renderer instanceof GiantTrackRenderer<?>))
                            renderer.render(be,0,pose,buffers,light,OverlayTexture.NO_OVERLAY);
                    }
                }catch(RuntimeException failure){
                    data.failed.add(cell.pos());
                    LogUtils.getLogger().warn("[turret-blowoff] render-only cell {} failed",cell.state(),failure);
                }finally{pose.popPose();}
            }
            long elapsed=System.nanoTime()-begin;
            FrameCostLog.blocks(use,elapsed,use?data.mesh.cachedCells:p.cells().size());
            if(use && !data.mesh.uncached.isEmpty())FrameCostLog.blocks(false,0,data.mesh.uncached.size());
            if(compare){
                int draw=data.samples++;
                if(draw>=6)(use?data.cached:data.baseline)[(draw-6)/2]=elapsed;
                if(data.samples==36){
                    java.util.Arrays.sort(data.cached);
                    java.util.Arrays.sort(data.baseline);
                    long base=data.baseline[7],hit=data.cached[7];
                    LogUtils.getLogger().info("[FrozenMesh] id={} cells={} vertices={} bakeUs={} baselineNs={} cachedNs={} speedup={}x pairs=15 gpu={}",
                            data.renderId,p.cells().size(),data.mesh.vertices,data.bakeNs/1000,base,hit,
                            Math.round(base*100.0/Math.max(1,hit))/100.0,data.mesh.usedGpu);
                }
            }
        }finally{pose.popPose();}
    }
}
