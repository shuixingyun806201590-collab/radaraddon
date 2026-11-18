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
 * door and out of it, the opening shock's sway, the landing roll, down on his knees. Before he is drawn, the pose stack's
 * top entry (the frame his renderer was called in) is let down by the drop, leant forward about his feet, rolled over
 * onto his right side about the pivot (as PC-6's LandingRollRender does for a player) - in place; after he is drawn (his
 * own Post) it is put back from the copy kept in his track. Nothing is pushed (review 8.8 A2): a listener after this one
 * may cancel Pre, then no Post comes, and an entry pushed here would be left on the stack (LevelRenderer.checkPoseStack:
 * "Pose stack not empty"); changed in place, the change goes with the frame his caller pops. A stack of his draws, so
 * nested draws pair up and a Post puts back only its own entity's (draws above it whose Post never came are dropped); a
 * new frame forgets them. CREW's renderer is not touched. Forge bus, client. Top-level.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ParatrooperBodyPose {
    private ParatrooperBodyPose() {}

    /** The tracks of the troopers being drawn, innermost first (one entry a draw; drawnOn null: nothing changed). */
    private static final Deque<ParatrooperPoseTrack> DRAWN = new ArrayDeque<>();

    @SubscribeEvent
    public static void frame(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            forget();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        if (!(e.getEntity() instanceof ParatrooperEntity t)) {
            return;
        }
        ParatrooperPoseTrack k = ParatrooperPoses.track(t);
        if (k == null) {
            return;                                     // not drawn before: no pose yet (setupAnim makes his track)
        }
        float pt = e.getPartialTick();
        float[] b = ParatrooperPoses.body(t, pt);
        k.drawnOn = null;
        if (b != null && (b[0] != 0.0F || b[1] != 0.0F || b[2] != 0.0F)) {
            PoseStack ms = e.getPoseStack();
            PoseStack.Pose top = ms.last();
            k.drawnPose.set(top.pose());
            k.drawnNormal.set(top.normal());
            k.drawnOn = top;
            float yaw = Mth.rotLerp(pt, t.yBodyRotO, t.yBodyRot);
            ms.translate(0.0, -b[2], 0.0);
            ms.mulPose(Axis.YP.rotationDegrees(-yaw));      // z: his forward
            ms.mulPose(Axis.XP.rotation(b[0]));             // leaning forward about his feet
            ms.translate(0.0, b[3], 0.0);
            ms.mulPose(Axis.ZP.rotation(b[1]));             // over onto his right side about the pivot
            ms.translate(0.0, -b[3], 0.0);
            ms.mulPose(Axis.YP.rotationDegrees(yaw));
        }
        DRAWN.push(k);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (!(e.getEntity() instanceof ParatrooperEntity t)) {
            return;
        }
        ParatrooperPoseTrack k = ParatrooperPoses.track(t);
        if (k == null || !DRAWN.contains(k)) {
            return;                                     // his Pre was not seen (his first draw)
        }
        while (DRAWN.pop() != k) {
            // a draw inside his whose Pre was cancelled after this listener: its change went with its caller's frame
        }
        if (k.drawnOn != null) {
            k.drawnOn.pose().set(k.drawnPose);
            k.drawnOn.normal().set(k.drawnNormal);
            k.drawnOn = null;
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ParatrooperPoses.clear();
        forget();
    }

    static void forget() {
        for (ParatrooperPoseTrack k : DRAWN) {
            k.drawnOn = null;
        }
        DRAWN.clear();
    }
}
