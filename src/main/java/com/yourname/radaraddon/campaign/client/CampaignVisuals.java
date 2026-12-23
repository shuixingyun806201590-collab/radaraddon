package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.CampaignUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Campaign logical missiles in flight (low-detail); interpolation is independent of the 1 Hz strategic packet cadence. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CampaignVisuals {
    private static final MultiBufferSource.BufferSource BUFFERS=MultiBufferSource.immediate(new BufferBuilder(32768));
    private CampaignVisuals(){}
    public static void clear(){}
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        double age=mc.level.getGameTime()-CampaignClient.received+e.getPartialTick();if(age>40)return;var camera=e.getCamera().getPosition();PoseStack pose=e.getPoseStack();
        // Virtual aircraft/ships are no longer drawn as block silhouettes: within 1800 blocks they are real TAOV vehicles.
        for(Tag tag:CampaignClient.state.getList("shots",10)){
            CompoundTag t=(CompoundTag)tag;var p=CampaignUnit.vector(t,"p").add(CampaignUnit.vector(t,"v").scale(Math.min(20,age))).subtract(camera);var v=CampaignUnit.vector(t,"v");pose.pushPose();pose.translate(p.x,p.y,p.z);pose.mulPose(Axis.YP.rotation((float)Math.atan2(v.x,v.z)));pose.mulPose(Axis.XP.rotation((float)-Math.atan2(v.y,Math.hypot(v.x,v.z))));var model=round(t.getString("round"));if(model!=null){pose.mulPose(Axis.XP.rotationDegrees(-90));com.yourname.radaraddon.fleet.client.FleetModels.campaignRound(model,t.getLong("age")+(float)age,pose,BUFFERS,0x00f000f0,OverlayTexture.NO_OVERLAY);}else{box(pose,-.15,-.15,-1.5,.3,.3,3,false);box(pose,-.35,-.05,-1,.7,.1,.5,true);}pose.popPose();
        }
        BUFFERS.endBatch();
    }
    /** Server-sent round name; an unknown or missing name (version skew) falls back to the generic shape. */
    private static com.yourname.radaraddon.fleet.FleetRound round(String name){if(name.isEmpty())return null;try{return com.yourname.radaraddon.fleet.FleetRound.valueOf(name);}catch(IllegalArgumentException unknown){return null;}}
    private static void box(PoseStack pose,double x,double y,double z,double w,double h,double d,boolean dark){pose.pushPose();pose.translate(x,y,z);pose.scale((float)w,(float)h,(float)d);Minecraft.getInstance().getBlockRenderer().renderSingleBlock((dark?Blocks.GRAY_CONCRETE:Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState(),pose,BUFFERS,0x00d000d0,OverlayTexture.NO_OVERLAY);pose.popPose();}
}
