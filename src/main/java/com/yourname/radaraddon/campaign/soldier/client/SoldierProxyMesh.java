package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.client.MunitionFrameClock;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteOrder;

/** Sparse keyframes shared by every visible squad. Uniform variants share the same two buffers. */
public final class SoldierProxyMesh {
    private static final SoldierProxyMesh[][] CACHE=new SoldierProxyMesh[SoldierKind.COUNT][SoldierStride.SIZE];
    private static final BufferBuilder body=new BufferBuilder(65536), kit=new BufferBuilder(32768);
    private final SoldierInstances uniform, equipment;
    private static final int[] tried=new int[SoldierKind.COUNT], upcoming=new int[SoldierKind.COUNT];
    private static int builds;
    private static long frameStamp=Long.MIN_VALUE;

    public static void begin(){
        long stamp=MunitionFrameClock.frameNanos();
        if(frameStamp==stamp)return;
        frameStamp=stamp;
        builds=2; // shared by the normal and thermal passes
        java.util.Arrays.fill(tried,0);
        java.util.Arrays.fill(upcoming,0);
    }
    private final ResourceLocation equipmentSkin;
    private final Vector3f muzzle;

    static void reset(){
        if(!RenderSystem.isOnRenderThread()){
            RenderSystem.recordRenderCall(SoldierProxyMesh::reset);
            return;
        }
        frameStamp=Long.MIN_VALUE;
        for(var row:CACHE)for(int i=0;i<row.length;i++)if(row[i]!=null){
            row[i].uniform.close();
            row[i].equipment.close();
            row[i]=null;
        }
    }

    public static SoldierProxyMesh get(int kind,int slice){
        var mesh=resolve(kind,slice);
        if(mesh!=null){
            int next=SoldierStride.next(slice);
            if(CACHE[kind][next]==null)upcoming[kind]|=1<<next;
        }
        return mesh;
    }

    /** Spend only spare uploads on the next step. Visible slices always take priority. */
    public static void prepareNext(){
        for(int kind=0;kind<upcoming.length && builds>0;kind++)
            for(int mask=upcoming[kind];mask!=0 && builds>0;mask&=mask-1)
                resolve(kind,Integer.numberOfTrailingZeros(mask));
    }

    private static SoldierProxyMesh resolve(int kind,int slice){
        var cached=CACHE[kind][slice];
        if(cached!=null)return cached;
        if(builds<=0 || (tried[kind]&(1<<slice))!=0)return null;
        // A background load in progress must not repeat rig lookups for every member of this squad.
        tried[kind]|=1<<slice;
        // The legacy hold clips lack the clothing joints. Use the live renderer's hold rig.
        String id=SoldierRigPlan.model(kind,SoldierRigPlan.LOW_READY);
        String dress=SoldierWardrobe.farMesh();
        if(dress==null || !SamModels.ready(id) || !SamModels.ready(dress))return null;
        int nodes=SamModels.soldierNodes(id);
        if(nodes<=0)return null;
        float[] frame=new float[nodes*9];
        PoseStack pose=new PoseStack();
        if(!SoldierStaticPose.sample(id,kind,slice,frame,pose))return null;
        var skin=SoldierWardrobe.farSkin(0,0);
        if(skin==null)return null;
        body.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        kit.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
        try{
            // drawDressed emits the uniform first, then the original face and held item.
            int[] layer={0};
            if(!SamModels.drawDressed(id,dress,skin,SamModels.soldierNode(id,"weapon"),frame,2,
                    SoldierLod.EDGE,pose,type->layer[0]++==0?body:kit,0,0))return null;
            builds--;
            return CACHE[kind][slice]=new SoldierProxyMesh(SamModels.texture(id),body.end(),kit.end());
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
        uniform=new SoldierInstances(cloth);
        equipment=new SoldierInstances(gear);
    }

    public void muzzle(Vector3f out){out.set(muzzle);}

    public boolean draw(Matrix4f pose,int outfit,int side,int light,boolean heat){
        var skin=SoldierWardrobe.farSkin(outfit,side);
        if(skin==null)return false;
        uniform.append(pose,light,heat?1:0,skin);
        equipment.append(pose,light,heat?1:0,equipmentSkin);
        return true;
    }
}
