package com.yourname.radaraddon.linecharge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlock;
import com.yourname.radaraddon.linecharge.LineChargeLauncherBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

/**
 * Draws the bay from the root cell: stowed, raising to the launch elevation (0-2.2 s), motor lit and the rocket running up its
 * rails (2.5 s), off them at 2.6 s (LineChargeClientLines flies it from there), then the empty raised bay.
 */
public class LineChargeLauncherRenderer implements BlockEntityRenderer<LineChargeLauncherBlockEntity> {
    public LineChargeLauncherRenderer(BlockEntityRendererProvider.Context ctx){}
    @Override public void render(LineChargeLauncherBlockEntity be,float partial,PoseStack p,MultiBufferSource b,int light,int overlay){
        var state=be.getBlockState();
        if(!(state.getBlock() instanceof LineChargeLauncherBlock))return;
        Direction f=state.getValue(LineChargeLauncherBlock.FACING);
        boolean loaded=state.getValue(LineChargeLauncherBlock.LOADED);
        long fire=be.fireTick();
        float seconds=-1;
        var mount=com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.byBE(be);
        var level=mount==null?be.getLevel():mount.level();
        if(fire>=0&&level!=null)seconds=Math.max(0,(level.getGameTime()-fire+partial)/20f);
        boolean rocket=fire<0?loaded:seconds*20<LineChargeGeometry.RELEASE_TICKS;
        p.pushPose();
        p.translate(.5+f.getStepX()*.5,0,.5+f.getStepZ()*.5);
        p.mulPose(Axis.YP.rotationDegrees(180-f.toYRot())); // model front -Z onto FACING; rotation only
        Ur77Model.bay(p,b,light,overlay,seconds,rocket);
        p.popPose();
    }
    @Override public boolean shouldRenderOffScreen(LineChargeLauncherBlockEntity be){return true;}
    @Override public int getViewDistance(){return 96;}
}
