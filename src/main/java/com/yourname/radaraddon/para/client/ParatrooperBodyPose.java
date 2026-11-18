package com.yourname.radaraddon.para.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.para.ParatrooperEntity;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * PA-3 card 3.7, client: the paratrooper's whole-body part of his jump pose (ParatrooperPoses.body) - leaning out of the
 * door and out of it, the opening shock's sway, the landing roll, down on his knees. Before he is drawn the pose stack is
 * let down by the drop, leant forward about his feet, rolled over onto his right side about the pivot (as PC-6's
 * LandingRollRender does for a player); after, put back - only if it was pushed for that draw (a stack, so nested draws
 * pair up; a new frame forgets what a cancelled draw left). CREW's renderer is not touched. Forge bus, client. Top-level.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ParatrooperBodyPose {
    private ParatrooperBodyPose() {}

    private static final Deque<Boolean> PUSHED = new ArrayDeque<>();

    @SubscribeEvent
    public static void frame(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            PUSHED.clear();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        if (!(e.getEntity() instanceof ParatrooperEntity t)) {
            return;
        }
        float pt = e.getPartialTick();
        float[] b = ParatrooperPoses.body(t, pt);
        boolean did = false;
        if (b != null && (b[0] != 0.0F || b[1] != 0.0F || b[2] != 0.0F)) {
            PoseStack ms = e.getPoseStack();
            float yaw = Mth.rotLerp(pt, t.yBodyRotO, t.yBodyRot);
            ms.pushPose();
            ms.translate(0.0, -b[2], 0.0);
            ms.mulPose(Axis.YP.rotationDegrees(-yaw));      // z: his forward
            ms.mulPose(Axis.XP.rotation(b[0]));             // leaning forward about his feet
            ms.translate(0.0, b[3], 0.0);
            ms.mulPose(Axis.ZP.rotation(b[1]));             // over onto his right side about the pivot
            ms.translate(0.0, -b[3], 0.0);
            ms.mulPose(Axis.YP.rotationDegrees(yaw));
            did = true;
        }
        PUSHED.push(did);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (!(e.getEntity() instanceof ParatrooperEntity)) {
            return;
        }
        Boolean did = PUSHED.poll();
        if (did != null && did) {
            e.getPoseStack().popPose();
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ParatrooperPoses.clear();
        PUSHED.clear();
    }
}
