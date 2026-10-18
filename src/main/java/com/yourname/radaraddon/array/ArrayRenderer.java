package com.yourname.radaraddon.array;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class ArrayRenderer<T extends BlockEntity & ArrayPart> implements BlockEntityRenderer<T> {
    public ArrayRenderer(BlockEntityRendererProvider.Context context){}
    @Override public void render(T be,float partial,PoseStack p,MultiBufferSource buffers,int light,int overlay){
        ArrayPose a=be.pose();p.pushPose();p.translate(.5+a.x(),.5+a.y(),.5+a.z());
        p.mulPose(Axis.YP.rotationDegrees(a.yaw()));p.mulPose(Axis.XP.rotationDegrees(a.pitch()));p.mulPose(Axis.ZP.rotationDegrees(a.roll()));
        p.scale(a.width(),a.height(),1);
        if(be instanceof ArrayCoreEntity c&&c.patriot()){
            p.translate(0,-.44,0); // Feet meet the block's ground plane at the default pose.
            float progress=c.progress(partial);
            draw("patriot_base",4,p,buffers,light,overlay);
            p.pushPose();p.translate(0,(1-progress)*.65,0);draw("patriot_legs",4,p,buffers,light,overlay);p.popPose();
            p.pushPose();p.translate(0,1.15+c.headLift(partial),-2.5);
            draw("patriot_carriage",4,p,buffers,light,overlay);p.mulPose(Axis.YP.rotationDegrees(c.headYaw(partial)));
            draw("patriot_turntable",4,p,buffers,light,overlay);p.mulPose(Axis.XP.rotationDegrees(c.headPitch(partial)));
            draw("patriot_face",4,p,buffers,light,overlay);p.popPose();
        }else if(be.getBlockState().getBlock() instanceof ArrayBlock b)draw(b.model,1,p,buffers,light,overlay);
        p.popPose();
    }
    private static void draw(String name,float scale,PoseStack p,MultiBufferSource buffers,int light,int overlay){
        var mc=Minecraft.getInstance();var model=mc.getModelManager().getModel(ArrayContent.id("custom/fixed_array/"+name));
        p.pushPose();p.scale(scale,scale,scale);p.translate(-.5,-.5,-.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(p.last(),buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)),null,model,1,1,1,light,overlay);
        p.popPose();
    }
    @Override public int getViewDistance(){return 128;}
}
