package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteOrder;

/** A single frozen frame per kind and stance. Uniform variants share the same two buffers. */
public final class SoldierProxyMesh {
    private static final SoldierProxyMesh[][] CACHE=new SoldierProxyMesh[SoldierKind.COUNT][3];
    private static final BufferBuilder body=new BufferBuilder(65536), kit=new BufferBuilder(32768);
    private final VertexBuffer uniform, equipment;
    private final ResourceLocation equipmentSkin;
    private final Vector3f muzzle;

    static void reset(){
        if(!RenderSystem.isOnRenderThread()){
            RenderSystem.recordRenderCall(SoldierProxyMesh::reset);
            return;
        }
        for(var row:CACHE)for(int i=0;i<row.length;i++)if(row[i]!=null){
            row[i].uniform.close();
            row[i].equipment.close();
            row[i]=null;
        }
    }

    public static SoldierProxyMesh get(int kind,int stance){
        var cached=CACHE[kind][stance];
        if(cached!=null)return cached;
        // The legacy hold clips lack the clothing joints. Use the live renderer's hold rig.
        String id=SoldierRigPlan.model(kind,SoldierRigPlan.LOW_READY);
        String dress=SoldierWardrobe.farMesh();
        if(dress==null || !SamModels.ready(id) || !SamModels.ready(dress))return null;
        int nodes=SamModels.soldierNodes(id);
        if(nodes<=0)return null;
        float[] frame=new float[nodes*9];
        PoseStack pose=new PoseStack();
        if(!SoldierStaticPose.sample(id,kind,stance,frame,pose))return null;
        var skin=SoldierWardrobe.farSkin(0,0);
        if(skin==null)return null;
        body.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        kit.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        try{
            // drawDressed emits the uniform first, then the original face and held item.
            int[] layer={0};
            if(!SamModels.drawDressed(id,dress,skin,SamModels.soldierNode(id,"weapon"),frame,2,
                    SoldierLod.EDGE,pose,type->layer[0]++==0?body:kit,0,0))return null;
            return CACHE[kind][stance]=new SoldierProxyMesh(SamModels.texture(id),body.end(),kit.end());
        }finally{
            if(body.building())body.end().release();
            if(kit.building())kit.end().release();
            VertexBuffer.unbind();
        }
    }

    private SoldierProxyMesh(ResourceLocation skin,BufferBuilder.RenderedBuffer cloth,BufferBuilder.RenderedBuffer gear){
        equipmentSkin=skin;
        // The model faces -Z. Read its forward tip once, after applying the authored pose.
        var bytes=gear.vertexBuffer().order(ByteOrder.nativeOrder());
        muzzle=new Vector3f(0,0,Float.MAX_VALUE);
        for(int i=0;i<bytes.remaining();i+=DefaultVertexFormat.NEW_ENTITY.getVertexSize()){
            float z=bytes.getFloat(i+8);
            if(z<muzzle.z)muzzle.set(bytes.getFloat(i),bytes.getFloat(i+4),z);
        }
        uniform=new VertexBuffer(VertexBuffer.Usage.STATIC);
        equipment=new VertexBuffer(VertexBuffer.Usage.STATIC);
        uniform.bind();
        uniform.upload(cloth);
        equipment.bind();
        equipment.upload(gear);
    }

    public void muzzle(Vector3f out){out.set(muzzle);}

    public boolean draw(ShaderInstance shader,Matrix4f pose,int outfit,int side,int light,boolean heat){
        var skin=SoldierWardrobe.farSkin(outfit,side);
        if(skin==null)return false;
        shader.safeGetUniform("LocalPose").set(pose);
        shader.safeGetUniform("OutsideLight").set(light&65535,light>>>16);
        shader.safeGetUniform("DrawMode").set(heat?1:0);
        drawLayer(uniform,skin,shader);
        drawLayer(equipment,equipmentSkin,shader);
        return true;
    }

    private static void drawLayer(VertexBuffer buffer,ResourceLocation texture,ShaderInstance shader){
        RenderSystem.setShaderTexture(0,texture);
        buffer.bind();
        buffer.drawWithShader(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),shader);
    }
}
