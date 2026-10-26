package com.yourname.radaraddon.linecharge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.linecharge.LineChargeAmmoItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Bay item: the stowed loaded bay; charge item: the tow rocket. */
public class LineChargeItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static LineChargeItemRenderer instance;
    public static LineChargeItemRenderer instance(){if(instance==null)instance=new LineChargeItemRenderer();return instance;}
    private LineChargeItemRenderer(){super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),Minecraft.getInstance().getEntityModels());}
    @Override public void renderByItem(ItemStack s,ItemDisplayContext ctx,PoseStack p,MultiBufferSource b,int light,int overlay){
        float scale=ctx==ItemDisplayContext.GUI?.62f:ctx==ItemDisplayContext.GROUND?.4f:.5f;
        p.pushPose();p.translate(.5,.5,.5);
        if(s.getItem() instanceof LineChargeAmmoItem){
            p.mulPose(Axis.YP.rotationDegrees(-45));p.mulPose(Axis.XP.rotationDegrees(30));
            p.scale(scale*1.3f,scale*1.3f,scale*1.3f);
            Ur77Model.rocket(p,b,light,overlay,-1);
        }else{
            p.mulPose(Axis.XP.rotationDegrees(25));p.mulPose(Axis.YP.rotationDegrees(-135));
            p.scale(scale,scale,scale);p.translate(0,-.5,0);
            Ur77Model.bay(p,b,light,overlay,-1,true);
        }
        p.popPose();
    }
}
