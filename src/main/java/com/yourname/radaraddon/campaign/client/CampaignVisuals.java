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
    private static final java.util.Map<java.util.UUID, CampaignRoundTrack> TRACKS=new java.util.HashMap<>();
    private record Shot(CampaignRoundTrack track, com.yourname.radaraddon.fleet.FleetRound model) {}
    private static final java.util.List<Shot> ACTIVE=new java.util.ArrayList<>();
    private static CompoundTag last;

    public static void clear(){TRACKS.clear();ACTIVE.clear();last=null;}

    private static void accept(CompoundTag state,double now) {
        ACTIVE.clear();
        var seen=new java.util.HashSet<java.util.UUID>();
        for(Tag tag:state.getList("shots",10)) {
            CompoundTag t=(CompoundTag)tag;
            if (!t.hasUUID("id")) continue;
            var id=t.getUUID("id");
            if (!seen.add(id)) continue;
            var track=TRACKS.computeIfAbsent(id,unused -> new CampaignRoundTrack());
            track.update(t.getLong("age"),CampaignUnit.vector(t,"p"),CampaignUnit.vector(t,"v"),now);
            ACTIVE.add(new Shot(track,round(t.getString("round"))));
        }
        TRACKS.keySet().retainAll(seen);
        last=state;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        double now=com.yourname.radaraddon.client.MunitionFrameClock.frameNanos()*2e-8;
        if (last!=CampaignClient.state) accept(CampaignClient.state,now);
        var camera=e.getCamera().getPosition();
        PoseStack pose=e.getPoseStack();
        for (Shot shot:ACTIVE) {
            CampaignRoundTrack p=shot.track();
            if (!p.sample(now)) continue;
            pose.pushPose();
            pose.translate(p.x-camera.x,p.y-camera.y,p.z-camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(p.yaw));
            pose.mulPose(Axis.XP.rotationDegrees(-p.pitch));
            var model=shot.model();
            if (model!=null) {
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                com.yourname.radaraddon.fleet.client.FleetModels.campaignRound(model,p.age,pose,BUFFERS,0x00f000f0,OverlayTexture.NO_OVERLAY);
            } else {
                box(pose,-.15,-.15,-1.5,.3,.3,3,false);
                box(pose,-.35,-.05,-1,.7,.1,.5,true);
            }
            pose.popPose();
        }
        BUFFERS.endBatch();
    }
    /** Server-sent round name; an unknown or missing name (version skew) falls back to the generic shape. */
    private static com.yourname.radaraddon.fleet.FleetRound round(String name){if(name.isEmpty())return null;try{return com.yourname.radaraddon.fleet.FleetRound.valueOf(name);}catch(IllegalArgumentException unknown){return null;}}
    private static void box(PoseStack pose,double x,double y,double z,double w,double h,double d,boolean dark){pose.pushPose();pose.translate(x,y,z);pose.scale((float)w,(float)h,(float)d);Minecraft.getInstance().getBlockRenderer().renderSingleBlock((dark?Blocks.GRAY_CONCRETE:Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState(),pose,BUFFERS,0x00d000d0,OverlayTexture.NO_OVERLAY);pose.popPose();}
}
