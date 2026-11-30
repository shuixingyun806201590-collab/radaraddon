package com.yourname.radaraddon.pbk;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class PbkRenderer extends EntityRenderer<PbkBombEntity> {
    public PbkRenderer(EntityRendererProvider.Context c){super(c);shadowRadius=.18f;}
    @Override public ResourceLocation getTextureLocation(PbkBombEntity e){return TextureAtlas.LOCATION_BLOCKS;}
    @Override public void render(PbkBombEntity e,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(partial,e.yRotO,e.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(partial,e.xRotO,e.getXRot())));
        float opening=e.opening(partial);
        if(e.submunition())draw("spbe_k",pose,buffers,light);
        else if (e.getType() == PbkContent.JSOW_ENTITY) draw("agm154a_open", pose, buffers, light);
        else if(opening==0)draw("pbk500",pose,buffers,light);
        else{
            draw("pbk_core",pose,buffers,light);
            for(int i=0;i<4;i++){
                pose.pushPose();double angle=i*Math.PI/2;
                pose.translate(Math.sin(angle)*opening*.8,-Math.cos(angle)*opening*.8,-opening*.25);
                pose.mulPose(Axis.ZP.rotationDegrees((i%2==0?1:-1)*opening*25));
                draw("pbk_panel_"+i,pose,buffers,light);pose.popPose();
            }
        }
        pose.popPose();super.render(e,yaw,partial,pose,buffers,light);
    }
    private static void draw(String name,PoseStack pose,MultiBufferSource buffers,int light){
        var mc=Minecraft.getInstance();var model=mc.getModelManager().getModel(PbkContent.id("custom/"+name));
        pose.pushPose();pose.translate(-.5,-.5,-.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)),null,model,1,1,1,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
