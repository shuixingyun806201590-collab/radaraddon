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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/** Full captured shell, copycat skins, fixed CBC bore elevation and frozen fitting models follow one wreck quaternion. */
public final class ThrownTurretRenderer extends EntityRenderer<ThrownTurretEntity> {
    private final Map<ThrownTurretEntity,List<TurretDebrisRenderPart>> cache=new WeakHashMap<>();
    public ThrownTurretRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(ThrownTurretEntity entity){return TextureAtlas.LOCATION_BLOCKS;}
    @Override public void render(ThrownTurretEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        if(entity.snapshot()==null)return;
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
            for(TurretDebrisRenderPart data:parts)draw(data,pose,buffers,light);
        }finally{pose.popPose();}
        super.render(entity,yaw,partial,pose,buffers,light);
    }
    private static void draw(TurretDebrisRenderPart data,PoseStack pose,MultiBufferSource buffers,int light){
        data.world.externalLight=light;
        TurretDebrisPart p=data.part;
        Vec3 x=p.x().normalize(),y=p.y().normalize(),z=p.z().normalize();
        Matrix3f rotation=new Matrix3f().m00((float)x.x).m01((float)x.y).m02((float)x.z)
                .m10((float)y.x).m11((float)y.y).m12((float)y.z).m20((float)z.x).m21((float)z.y).m22((float)z.z);
        pose.pushPose();
        try{
            pose.translate(p.origin().x,p.origin().y,p.origin().z);
            pose.mulPose(new Quaternionf().setFromNormalized(rotation));
            pose.scale((float)p.x().length(),(float)p.y().length(),(float)p.z().length());
            for(var cell:p.cells()){
                if(data.failed.contains(cell.pos()))continue;
                pose.pushPose();
                try{
                    pose.translate(cell.pos().getX(),cell.pos().getY(),cell.pos().getZ());
                    if(cell.state().getRenderShape()==RenderShape.MODEL)
                        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(cell.state(),pose,buffers,light,OverlayTexture.NO_OVERLAY,data.models.get(cell.pos()),null);
                    var be=data.entities.get(cell.pos());
                    if(be!=null){
                        var renderer=Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
                        if(renderer!=null)renderer.render(be,0,pose,buffers,light,OverlayTexture.NO_OVERLAY);
                    }
                }catch(RuntimeException failure){
                    data.failed.add(cell.pos());
                    LogUtils.getLogger().warn("[turret-blowoff] render-only cell {} failed",cell.state(),failure);
                }finally{pose.popPose();}
            }
        }finally{pose.popPose();}
    }
}
