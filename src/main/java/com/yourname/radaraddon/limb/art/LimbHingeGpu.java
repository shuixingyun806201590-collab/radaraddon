package com.yourname.radaraddon.limb.art;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;

/** Render-thread only. Two meshes at most, independent of the number of contraptions. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class LimbHingeGpu extends VertexBuffer {
    private static final boolean OFF=Boolean.getBoolean("radaraddon.disableHingeInstances");
    private static ShaderInstance shader;
    private static boolean failed;
    private static int location=-1, generation=-1;
    private static final LimbHingeGpu[] meshes=new LimbHingeGpu[2];
    private final LimbHingeBaked[] bodies=new LimbHingeBaked[LimbHingePose.COUNT];
    private final float[] rows=new float[LimbJointRows.LIMIT*LimbJointRows.STRIDE];
    private int indices, instances;

    @SubscribeEvent public static void register(RegisterShadersEvent event) {
        shader=null;
        failed=false;
        location=-1;
        retire();
        if(OFF)return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("radaraddon","hinge_instances"),DefaultVertexFormat.NEW_ENTITY), loaded -> {
                int slot=GL20.glGetUniformLocation(loaded.getId(),"JointRows[0]");
                if(slot>=0 && loaded.getUniform("LocalPose")!=null && loaded.getUniform("LocalNormal")!=null
                        && loaded.getUniform("OutsideLight")!=null) {
                    location=slot;
                    shader=loaded;
                    RadarAddonMod.LOGGER.info("[Hinge] instance shader ready");
                } else RadarAddonMod.LOGGER.warn("[Hinge] missing shader uniforms, using CPU vertices");
            });
        } catch(IOException | RuntimeException failure) {
            RadarAddonMod.LOGGER.warn("[Hinge] shader unavailable, using CPU vertices",failure);
        }
    }

    static void retire() {
        for(int i=0;i<meshes.length;i++) {
            if(meshes[i]!=null)meshes[i].close();
            meshes[i]=null;
        }
    }

    static boolean allowed(MultiBufferSource source) {
        return shader!=null && RenderSystem.isOnRenderThread()
                && source==Minecraft.getInstance().renderBuffers().bufferSource();
    }

    static LimbHingeGpu get(boolean wide,LimbHingeArt art,TextureAtlas atlas) {
        if(shader==null || failed)return null;
        if(generation!=LimbHingeArt.generation()) {
            retire();
            generation=LimbHingeArt.generation();
        }
        int slot=wide?1:0;
        if(meshes[slot]!=null)return meshes[slot];
        var mesh=new LimbHingeGpu();
        try {
            mesh.bake(art,atlas);
            meshes[slot]=mesh;
            return mesh;
        } catch(RuntimeException failure) {
            mesh.close();
            failed=true;
            RadarAddonMod.LOGGER.warn("[Hinge] static upload failed, using CPU vertices",failure);
            return null;
        } finally { VertexBuffer.unbind(); }
    }

    private LimbHingeGpu() { super(Usage.STATIC); }

    private void bake(LimbHingeArt art,TextureAtlas atlas) {
        int total=0;
        for(var quads:art.bodies)total=Math.addExact(total,quads.size());
        if(total<=0 || total>16384)throw new IllegalArgumentException("Unexpected joint mesh size "+total);
        BufferBuilder builder=new BufferBuilder(total*36);
        builder.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        for(int id=0;id<bodies.length;id++) {
            var qs=art.bodies.get(id);
            if(qs.isEmpty())continue;
            var b=bodies[id]=LimbHingeBaked.of(qs,atlas);
            for(int v=0;v<4*b.quads;v++) {
                int p=v*3,t=v*2,n=(v/4)*3;
                builder.vertex(b.pos[p],b.pos[p+1],b.pos[p+2],1,1,1,1,b.uv[t],b.uv[t+1],
                        OverlayTexture.NO_OVERLAY,id,b.nrm[n],b.nrm[n+1],b.nrm[n+2]);
            }
        }
        indices=total*6;
        bind();
        upload(builder.end());
    }

    void resetBatch() { instances=0; }

    void append(double[] frame,double[][] rel,double[] scratch,Matrix4f clip,PoseStack.Pose pose,int light) {
        boolean any=false;
        for(int i=0;i<bodies.length;i++) {
            if(bodies[i]==null)continue;
            if(rel[i]!=null) {
                LimbHingePose.mulInto(frame,rel[i],scratch);
                if(bodies[i].faces.visible(clip,scratch)) {
                    LimbJointRows.write(rows,instances,i,scratch);
                    any=true;
                    continue;
                }
            }
            // A missing or clipped body collapses to degenerate triangles.
            int at=instances*LimbJointRows.STRIDE+i*12;
            Arrays.fill(rows,at,at+12,0f);
        }
        if(any && ++instances==LimbJointRows.LIMIT)flush(pose,light);
    }

    void flush(PoseStack.Pose pose,int light) {
        if(instances==0)return;
        var previous=RenderSystem.getShader();
        var layer=RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        layer.setupRenderState();
        try {
            shader.getUniform("LocalPose").set(pose.pose());
            shader.getUniform("LocalNormal").set(pose.normal());
            shader.getUniform("OutsideLight").set(light&65535,light>>>16);
            bind();
            drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
            FrameCostLog.joints(instances,indices/6);
        } finally {
            instances=0;
            VertexBuffer.unbind();
            layer.clearRenderState();
            RenderSystem.setShader(()->previous);
        }
    }

    @Override public void draw() {
        // VertexBuffer has applied this shader and bound the shared vanilla quad index buffer.
        GL20.glUniform4fv(location,rows);
        var type=RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
        GL31.glDrawElementsInstanced(GL31.GL_TRIANGLES,indices,type.asGLType,0L,instances);
    }
}
