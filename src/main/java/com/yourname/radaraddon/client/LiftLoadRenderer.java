package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.campaign.LiftLoadEntity;
import com.yourname.radaraddon.campaign.client.VehicleModels;
import com.yourname.radaraddon.campaign.client.VehiclePose;
import com.yourname.radaraddon.para.client.ParatrooperModel;
import com.yourname.radaraddon.parachute.RoundShape;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reuses the existing T-5, cluster and campaign vehicle meshes while the cargo is aloft. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class LiftLoadRenderer extends EntityRenderer<LiftLoadEntity> {
    private static final ResourceLocation CLOTH=new ResourceLocation("radaraddon","textures/entity/paratrooper.png");
    private static final ResourceLocation HEAD=new ResourceLocation("minecraft","textures/entity/villager/villager.png");
    private final ParatrooperModel jumper;
    private final ModelPart face;
    public LiftLoadRenderer(EntityRendererProvider.Context context){
        super(context);
        jumper=new ParatrooperModel(context.bakeLayer(ParatrooperModel.LAYER));
        face=context.bakeLayer(ParatrooperModel.VILLAGER_HEAD).getChild("head");
    }
    @SubscribeEvent public static void setup(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(LiftLoadEntity.ARMOR,LiftLoadRenderer::new);
        e.registerEntityRenderer(LiftLoadEntity.PARA,LiftLoadRenderer::new);
    }
    @Override public ResourceLocation getTextureLocation(LiftLoadEntity e){return RoundCanopyDraw.TEX;}
    @Override public void render(LiftLoadEntity e,float yaw,float pt,PoseStack pose,MultiBufferSource buffers,int light){
        double age=e.tickCount+pt;
        int overlay=OverlayTexture.NO_OVERLAY;
        pose.pushPose();
        if(e.getType()==LiftLoadEntity.ARMOR){
            VehicleModels.draw("t72_lod2",VehiclePose.REST,pose,buffers,light,overlay);
            pose.translate(0,2,0);
            RetroCanopyRenderer.draw(pose,buffers,light,light,e.position(),null,null,0x727753,age,false,0,0);
        }else{
            pose.pushPose();
            pose.translate(0,1.5,0);pose.scale(-1,-1,1);
            jumper.leftArm.xRot=jumper.rightArm.xRot=-2.5f;
            jumper.leftArm.zRot=.18f;jumper.rightArm.zRot=-.18f;
            jumper.leftLeg.xRot=-.27f;jumper.rightLeg.xRot=-.34f;
            jumper.renderToBuffer(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(CLOTH)),light,overlay,1,1,1,1);
            face.render(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(HEAD)),light,overlay);
            pose.popPose();
            pose.translate(0,1.45,0);
            double[][][] lines={{{-.24,0,-.1},{-.24,0,.1}},{{.24,0,-.1},{.24,0,.1}}};
            RoundCanopyDraw.draw(buffers.getBuffer(RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX)),
                    pose.last().pose(),pose.last().normal(),RoundShape.t5Clock(age),age,.025*Math.sin(age/15),
                    .04*Math.cos(age/22),0,0,Double.NEGATIVE_INFINITY,0x9c9a76,light,light,lines,true);
        }
        pose.popPose();
        super.render(e,yaw,pt,pose,buffers,light);
    }
}
