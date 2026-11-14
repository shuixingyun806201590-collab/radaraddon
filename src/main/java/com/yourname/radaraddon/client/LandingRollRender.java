package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.parachute.ParachuteShape;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * PC-6 (user 11-14, the 1943 training film's landing fall): the paratrooper's roll after a round canopy's touchdown, on
 * the third-person model only (the first-person camera never turns; he can move at once). Before a player is drawn the
 * pose stack is turned over onto his right side about the hip (ParachuteShape.landingRoll) and let down so his side
 * rests on the ground; after, put back - only if it was pushed for that draw (a stack, so nested draws pair up). Not
 * in the inventory's preview of oneself (a screen open). Forge bus, client. Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class LandingRollRender {
	private LandingRollRender() {}

	private static final Deque<Boolean> PUSHED = new ArrayDeque<>();

	/** A new frame: forget any pairing a cancelled draw left behind (its stack is gone with its frame; Fable code r1 #6). */
	@SubscribeEvent
	public static void frame(RenderLevelStageEvent e) {
		if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			PUSHED.clear();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void pre(RenderPlayerEvent.Pre e) {
		boolean did = false;
		Player p = e.getEntity();
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.screen != null && p == mc.player)) {
			double t = LandingRoll.ticks(p.getUUID(), p.level().getGameTime(), e.getPartialTick());
			if (t >= 0.0) {
				double[] r = ParachuteShape.landingRoll(t);
				if (r[0] != 0.0 || r[1] != 0.0) {
					PoseStack ms = e.getPoseStack();
					float yaw = Mth.rotLerp(e.getPartialTick(), p.yBodyRotO, p.yBodyRot);
					ms.pushPose();
					ms.translate(0.0, r[2] + r[1], 0.0);
					ms.mulPose(Axis.YP.rotationDegrees(-yaw));            // z: his forward
					ms.mulPose(Axis.ZP.rotationDegrees((float) r[0]));   // over onto his right side
					ms.mulPose(Axis.YP.rotationDegrees(yaw));
					ms.translate(0.0, -r[2], 0.0);
					did = true;
				}
			}
		}
		PUSHED.push(did);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void post(RenderPlayerEvent.Post e) {
		Boolean did = PUSHED.poll();
		if (did != null && did) {
			e.getPoseStack().popPose();
		}
	}
}
